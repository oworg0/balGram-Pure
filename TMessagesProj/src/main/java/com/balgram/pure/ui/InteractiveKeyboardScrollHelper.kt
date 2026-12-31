package com.balgram.pure.ui

import android.graphics.Insets
import android.os.Build
import android.os.CancellationSignal
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import androidx.annotation.RequiresApi
import androidx.recyclerview.widget.RecyclerView
import com.balgram.pure.config.BalgramConfig
import org.telegram.messenger.AndroidUtilities
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive finger-tracking IME dismissal for ChatActivity's chatListView.
 * - API 30+: uses WindowInsetsController.controlWindowInsetsAnimation(WindowInsets.Type.ime(), ...)
 *   so the system keyboard slides smoothly in sync with the finger and settles by offset/velocity.
 * - API < 30: gentle fallback hiding the keyboard on intentional downward scroll drags.
 * Respects BalgramConfig.KEY_INTERACTIVE_KEYBOARD_SCROLL (enabled by default).
 * Never interferes with emoji/sticker/attach panels, multi-touch, or horizontal swipes.
 */
class InteractiveKeyboardScrollHelper private constructor(
    private val chatListView: RecyclerView,
    private val rootView: View,
    private val imeVisibleProvider: () -> Boolean,
    private val inAppPanelVisibleProvider: () -> Boolean,
    private val canControlProvider: () -> Boolean,
    private val fallbackHideTargetProvider: () -> View?
) {

    fun interface BoolProvider {
        fun get(): Boolean
    }

    fun interface ViewProvider {
        fun get(): View?
    }

    companion object {
        private const val DISMISS_OFFSET_FRACTION = 0.34f
        private const val VELOCITY_THRESHOLD_DP = 420f
        private const val IME_ZONE_BUFFER_DP = 28f
        private const val FALLBACK_HIDE_DISTANCE_DP = 64f
        private const val FALLBACK_HIDE_VELOCITY_DP = 380f

        @JvmStatic
        fun attach(
            chatListView: RecyclerView?,
            rootView: View?,
            imeVisibleProvider: BoolProvider,
            inAppPanelVisibleProvider: BoolProvider,
            canControlProvider: BoolProvider,
            fallbackHideTargetProvider: ViewProvider
        ): InteractiveKeyboardScrollHelper? {
            if (chatListView == null || rootView == null) return null
            val helper = InteractiveKeyboardScrollHelper(
                chatListView = chatListView,
                rootView = rootView,
                imeVisibleProvider = { imeVisibleProvider.get() },
                inAppPanelVisibleProvider = { inAppPanelVisibleProvider.get() },
                canControlProvider = { canControlProvider.get() },
                fallbackHideTargetProvider = { fallbackHideTargetProvider.get() }
            )
            chatListView.addOnItemTouchListener(helper.itemTouchListener)
            return helper
        }
    }

    private val touchSlop: Int = ViewConfiguration.get(chatListView.context).scaledTouchSlop
    private val imeZoneBufferPx: Float = AndroidUtilities.dpf2(IME_ZONE_BUFFER_DP)
    private val dismissVelocityPx: Float = AndroidUtilities.dpf2(VELOCITY_THRESHOLD_DP)
    private val fallbackDistancePx: Float = AndroidUtilities.dpf2(FALLBACK_HIDE_DISTANCE_DP)
    private val fallbackVelocityPx: Float = AndroidUtilities.dpf2(FALLBACK_HIDE_VELOCITY_DP)

    private var velocityTracker: VelocityTracker? = null
    private var downRawX: Float = 0f
    private var downRawY: Float = 0f
    private var lastRawY: Float = 0f
    private var imeStartRawY: Float = 0f
    private var imeTopScreenY: Int = Int.MAX_VALUE
    private var downAtBottom: Boolean = false
    private var gestureEligible: Boolean = false
    private var draggingIme: Boolean = false
    private var fallbackHiddenThisGesture: Boolean = false
    private var detached: Boolean = false

    // API 30+ animation session state
    private var cancellationSignal: CancellationSignal? = null
    private var activeController: Any? = null
    private var requestingControl: Boolean = false
    private var pendingFinishOnReady: Boolean = false
    private var pendingShownOnReady: Boolean = true
    private var imeShownBottom: Int = 0
    private var imeHiddenBottom: Int = 0
    private var currentDragOffsetPx: Float = 0f

    private val screenLoc = IntArray(2)

    private val itemTouchListener = object : RecyclerView.OnItemTouchListener {
        override fun onInterceptTouchEvent(rv: RecyclerView, ev: MotionEvent): Boolean {
            if (detached) return false
            return handleTouch(ev, fromIntercept = true)
        }

        override fun onTouchEvent(rv: RecyclerView, ev: MotionEvent) {
            if (detached) return
            handleTouch(ev, fromIntercept = false)
        }

        override fun onRequestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
            if (disallowIntercept && !draggingIme) {
                cancelActiveGesture(keepOpen = true)
            }
        }
    }

    fun isControllingIme(): Boolean = draggingIme || requestingControl

    fun cancelActiveGesture() {
        cancelActiveGesture(keepOpen = true)
    }

    fun detach() {
        if (detached) return
        detached = true
        cancelActiveGesture(keepOpen = true)
        try {
            chatListView.removeOnItemTouchListener(itemTouchListener)
        } catch (_: Throwable) {
        }
    }

    private fun isEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isInteractiveKeyboardScrollEnabled()

    private fun isSystemImeActuallyOpen(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = rootView.rootWindowInsets ?: return imeVisibleProvider()
            return insets.isVisible(WindowInsets.Type.ime()) &&
                insets.getInsets(WindowInsets.Type.ime()).bottom > 0
        }
        return imeVisibleProvider()
    }

    private fun computeImeTopScreenY(): Int {
        rootView.getLocationOnScreen(screenLoc)
        val rootBottom = screenLoc[1] + rootView.height
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = rootView.rootWindowInsets
            if (insets != null) {
                val imeBottom = insets.getInsets(WindowInsets.Type.ime()).bottom
                if (imeBottom > 0) return rootBottom - imeBottom
            }
        }
        return Int.MAX_VALUE
    }

    private fun handleTouch(ev: MotionEvent, fromIntercept: Boolean): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetGestureState(finishActive = true, keepOpen = true)
                if (!isEnabled() || !canControlProvider() || inAppPanelVisibleProvider()) {
                    gestureEligible = false
                    return false
                }
                if (!isSystemImeActuallyOpen()) {
                    gestureEligible = false
                    return false
                }
                gestureEligible = true
                downRawX = ev.rawX
                downRawY = ev.rawY
                lastRawY = ev.rawY
                imeTopScreenY = computeImeTopScreenY()
                downAtBottom = !chatListView.canScrollVertically(1)
                fallbackHiddenThisGesture = false
                obtainVelocityTracker(ev)
                return false
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                // Multi-touch belongs to pinch/selection/system gestures
                if (draggingIme || requestingControl) {
                    finishActiveGesture(keepOpen = true)
                }
                gestureEligible = false
                return false
            }

            MotionEvent.ACTION_MOVE -> {
                if (!gestureEligible || ev.pointerCount > 1) return false
                if (!isEnabled() || !canControlProvider() || inAppPanelVisibleProvider()) {
                    cancelActiveGesture(keepOpen = true)
                    return false
                }

                obtainVelocityTracker(ev)
                val rawX = ev.rawX
                val rawY = ev.rawY
                val totalDx = rawX - downRawX
                val totalDy = rawY - downRawY
                val stepDy = rawY - lastRawY
                lastRawY = rawY

                // API < 30 soft fallback
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
                    if (!fallbackHiddenThisGesture &&
                        totalDy > fallbackDistancePx &&
                        abs(totalDy) > abs(totalDx) * 1.25f &&
                        isSystemImeActuallyOpen()
                    ) {
                        val velY = computeYVelocity()
                        if (downAtBottom || stepDy > 0f && velY > fallbackVelocityPx || totalDy > fallbackDistancePx * 1.4f) {
                            fallbackHiddenThisGesture = true
                            val target = fallbackHideTargetProvider() ?: rootView
                            AndroidUtilities.hideKeyboard(target)
                        }
                    }
                    return false
                }

                // API 30+ true interactive IME animation control
                if (!draggingIme && !requestingControl) {
                    // Only engage on deliberate downward drag when at bottom of chat OR crossing IME top boundary
                    val isDownward = totalDy > touchSlop && abs(totalDy) > abs(totalDx) * 1.2f
                    val enteredImeZone = imeTopScreenY != Int.MAX_VALUE && rawY >= (imeTopScreenY - imeZoneBufferPx)
                    if (isDownward && (downAtBottom || enteredImeZone) && isSystemImeActuallyOpen()) {
                        imeStartRawY = rawY
                        currentDragOffsetPx = 0f
                        draggingIme = true
                        startImeAnimationControl()
                        return fromIntercept
                    }
                    return false
                }

                // Actively tracking finger against the IME
                val offset = (rawY - imeStartRawY).coerceAtLeast(0f)
                currentDragOffsetPx = offset
                applyImeProgressApi30(offset)
                return true
            }

            MotionEvent.ACTION_UP -> {
                if (!gestureEligible && !draggingIme && !requestingControl) {
                    recycleVelocityTracker()
                    return false
                }
                obtainVelocityTracker(ev)
                val wasControlling = draggingIme || requestingControl
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && wasControlling) {
                    val velY = computeYVelocity()
                    val span = (imeShownBottom - imeHiddenBottom).coerceAtLeast(1)
                    val shouldHide = when {
                        velY > dismissVelocityPx -> true
                        velY < -dismissVelocityPx -> false
                        else -> currentDragOffsetPx >= span * DISMISS_OFFSET_FRACTION
                    }
                    finishActiveGesture(keepOpen = !shouldHide)
                } else {
                    recycleVelocityTracker()
                    gestureEligible = false
                }
                return wasControlling && !fromIntercept
            }

            MotionEvent.ACTION_CANCEL -> {
                val wasControlling = draggingIme || requestingControl
                cancelActiveGesture(keepOpen = true)
                return wasControlling && !fromIntercept
            }
        }
        return false
    }

    private fun obtainVelocityTracker(ev: MotionEvent) {
        if (velocityTracker == null) {
            velocityTracker = VelocityTracker.obtain()
        }
        // Track using raw screen coordinates so RecyclerView translations never skew velocity
        val copy = MotionEvent.obtain(ev)
        copy.setLocation(ev.rawX, ev.rawY)
        velocityTracker?.addMovement(copy)
        copy.recycle()
    }

    private fun computeYVelocity(): Float {
        val vt = velocityTracker ?: return 0f
        vt.computeCurrentVelocity(1000)
        return vt.yVelocity
    }

    private fun recycleVelocityTracker() {
        try {
            velocityTracker?.recycle()
        } catch (_: Throwable) {
        }
        velocityTracker = null
    }

    private fun startImeAnimationControl() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val wic = rootView.windowInsetsController ?: run {
            draggingIme = false
            return
        }
        cancelSignalOnly()
        val signal = CancellationSignal()
        cancellationSignal = signal
        requestingControl = true
        pendingFinishOnReady = false
        pendingShownOnReady = true

        try {
            wic.controlWindowInsetsAnimation(
                WindowInsets.Type.ime(),
                -1L,
                null,
                signal,
                createControlListenerApi30()
            )
        } catch (_: Throwable) {
            requestingControl = false
            draggingIme = false
            cancellationSignal = null
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun createControlListenerApi30(): WindowInsetsAnimationControlListener {
        return object : WindowInsetsAnimationControlListener {
            override fun onReady(controller: WindowInsetsAnimationController, types: Int) {
                requestingControl = false
                if (detached || controller.isCancelled || controller.isFinished) {
                    activeController = null
                    draggingIme = false
                    return
                }
                val shown = controller.shownStateInsets.bottom
                val hidden = controller.hiddenStateInsets.bottom
                if (shown <= hidden) {
                    try {
                        controller.finish(shown > 0)
                    } catch (_: Throwable) {
                    }
                    activeController = null
                    draggingIme = false
                    return
                }
                activeController = controller
                imeShownBottom = shown
                imeHiddenBottom = hidden

                if (pendingFinishOnReady) {
                    pendingFinishOnReady = false
                    try {
                        controller.finish(pendingShownOnReady)
                    } catch (_: Throwable) {
                    }
                    activeController = null
                    draggingIme = false
                    return
                }
                applyImeProgressApi30(currentDragOffsetPx)
            }

            override fun onFinished(controller: WindowInsetsAnimationController) {
                if (activeController === controller) {
                    activeController = null
                }
                requestingControl = false
                draggingIme = false
                cancellationSignal = null
                currentDragOffsetPx = 0f
            }

            override fun onCancelled(controller: WindowInsetsAnimationController?) {
                if (controller == null || activeController === controller) {
                    activeController = null
                }
                requestingControl = false
                draggingIme = false
                cancellationSignal = null
                currentDragOffsetPx = 0f
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun applyImeProgressApi30(dragOffsetPx: Float) {
        val controller = activeController as? WindowInsetsAnimationController ?: return
        if (!controller.isReady || controller.isCancelled || controller.isFinished) return
        val span = (imeShownBottom - imeHiddenBottom).coerceAtLeast(1)
        val clamped = dragOffsetPx.coerceIn(0f, span.toFloat())
        val currentBottom = (imeShownBottom - clamped).roundToInt().coerceIn(imeHiddenBottom, imeShownBottom)
        val fraction = (1f - clamped / span.toFloat()).coerceIn(0f, 1f)
        try {
            controller.setInsetsAndAlpha(Insets.of(0, 0, 0, currentBottom), 1f, fraction)
        } catch (_: Throwable) {
            finishActiveGesture(keepOpen = true)
        }
    }

    private fun finishActiveGesture(keepOpen: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val controller = activeController as? WindowInsetsAnimationController
            if (controller != null && controller.isReady && !controller.isCancelled && !controller.isFinished) {
                try {
                    controller.finish(keepOpen)
                } catch (_: Throwable) {
                }
                activeController = null
                draggingIme = false
                requestingControl = false
                cancellationSignal = null
            } else if (requestingControl) {
                pendingFinishOnReady = true
                pendingShownOnReady = keepOpen
            } else {
                cancelSignalOnly()
                draggingIme = false
            }
        } else {
            draggingIme = false
        }
        currentDragOffsetPx = 0f
        gestureEligible = false
        recycleVelocityTracker()
    }

    private fun cancelActiveGesture(keepOpen: Boolean) {
        resetGestureState(finishActive = true, keepOpen = keepOpen)
    }

    private fun cancelSignalOnly() {
        val sig = cancellationSignal
        cancellationSignal = null
        if (sig != null && !sig.isCanceled) {
            try {
                sig.cancel()
            } catch (_: Throwable) {
            }
        }
    }

    private fun resetGestureState(finishActive: Boolean, keepOpen: Boolean) {
        if (finishActive && (activeController != null || requestingControl)) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val controller = activeController as? WindowInsetsAnimationController
                if (controller != null && controller.isReady && !controller.isCancelled && !controller.isFinished) {
                    try {
                        controller.finish(keepOpen)
                    } catch (_: Throwable) {
                    }
                } else {
                    cancelSignalOnly()
                }
            }
            activeController = null
            requestingControl = false
            pendingFinishOnReady = false
        } else {
            cancelSignalOnly()
        }
        draggingIme = false
        gestureEligible = false
        currentDragOffsetPx = 0f
        fallbackHiddenThisGesture = false
        recycleVelocityTracker()
    }
}
