package com.balgram.pure.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import org.telegram.messenger.AndroidUtilities
import java.lang.ref.WeakReference

/**
 * Predictive Back animations & registration helpers for Android 14–16 (API 34+).
 * - Guarantees clean reset of scale = 1f, translation = 0f, alpha = 1f on gesture cancel.
 * - Fully safe no-op / standard OnBackInvokedCallback fallback on Android < 14.
 */
object PredictiveBackHelper {

    fun interface BoolProvider {
        fun get(): Boolean
    }

    private val settleInterpolator = DecelerateInterpolator(1.6f)

    /**
     * Handle returned by registration methods so callers can cleanly unregister on dismiss/hide.
     */
    class Registration internal constructor(
        private val dispatcherRef: WeakReference<OnBackInvokedDispatcher>,
        private val callbackObj: Any,
        private val targetViewRef: WeakReference<View>? = null,
        private val onCleanup: (() -> Unit)? = null
    ) {
        private var unregistered = false

        fun unregister() {
            if (unregistered) return
            unregistered = true
            onCleanup?.invoke()
            targetViewRef?.get()?.let { resetTransforms(it) }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val dispatcher = dispatcherRef.get()
                if (dispatcher != null && callbackObj is OnBackInvokedCallback) {
                    try {
                        dispatcher.unregisterOnBackInvokedCallback(callbackObj)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    @JvmStatic
    fun resetTransforms(view: View?) {
        if (view == null) return
        view.animate().cancel()
        view.scaleX = 1f
        view.scaleY = 1f
        view.translationX = 0f
        view.translationY = 0f
        view.alpha = 1f
        view.clipBounds = null
        if (view.width > 0) view.pivotX = view.width * 0.5f
        if (view.height > 0) view.pivotY = view.height * 0.5f
    }

    /**
     * Registers a scale + gentle drift + optional backdrop alpha predictive back animation
     * for overlay windows such as PhotoViewer and StoryViewer.
     */
    @JvmStatic
    fun registerScaleDismiss(
        windowView: View?,
        contentView: View?,
        backdropView: View?,
        backdropDrawable: Drawable?,
        maxScaleDrop: Float,
        maxShiftXdp: Float,
        maxShiftYdp: Float,
        canAnimate: BoolProvider,
        onInvoke: Runnable
    ): Registration? {
        if (windowView == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null
        }
        val dispatcher = windowView.findOnBackInvokedDispatcher() ?: return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var active = false
            var baseViewAlpha = 1f
            var baseDrawableAlpha = 255
            var settleAnimator: ValueAnimator? = null

            val restoreBackdrop = {
                backdropView?.alpha = baseViewAlpha
                backdropDrawable?.alpha = baseDrawableAlpha
            }

            val callback = object : OnBackAnimationCallback {
                override fun onBackStarted(backEvent: BackEvent) {
                    settleAnimator?.cancel()
                    settleAnimator = null
                    active = contentView != null && canAnimate.get()
                    if (active && contentView != null) {
                        contentView.animate().cancel()
                        contentView.pivotX = contentView.width * 0.5f
                        contentView.pivotY = contentView.height * 0.5f
                        baseViewAlpha = backdropView?.alpha ?: 1f
                        baseDrawableAlpha = backdropDrawable?.alpha ?: 255
                    }
                }

                override fun onBackProgressed(backEvent: BackEvent) {
                    if (!active || contentView == null) return
                    val t = settleInterpolator.getInterpolation(backEvent.progress.coerceIn(0f, 1f))
                    val dir = if (backEvent.swipeEdge == BackEvent.EDGE_RIGHT) -1f else 1f
                    val s = 1f - maxScaleDrop * t
                    contentView.scaleX = s
                    contentView.scaleY = s
                    contentView.translationX = dir * AndroidUtilities.dpf2(maxShiftXdp) * t
                    contentView.translationY = AndroidUtilities.dpf2(maxShiftYdp) * t
                    contentView.alpha = 1f - 0.12f * t
                    backdropView?.alpha = baseViewAlpha * (1f - 0.45f * t)
                    backdropDrawable?.alpha = (baseDrawableAlpha * (1f - 0.45f * t)).toInt().coerceIn(0, 255)
                }

                override fun onBackCancelled() {
                    if (!active || contentView == null) {
                        resetTransforms(contentView)
                        restoreBackdrop()
                        active = false
                        return
                    }
                    active = false
                    settleAnimator?.cancel()
                    val startScale = contentView.scaleX
                    val startTx = contentView.translationX
                    val startTy = contentView.translationY
                    val startAlpha = contentView.alpha
                    val startBgViewAlpha = backdropView?.alpha ?: baseViewAlpha
                    val startBgDrawableAlpha = backdropDrawable?.alpha ?: baseDrawableAlpha
                    val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 190L
                        interpolator = settleInterpolator
                        addUpdateListener { va ->
                            val inv = 1f - (va.animatedValue as Float)
                            contentView.scaleX = 1f + (startScale - 1f) * inv
                            contentView.scaleY = 1f + (startScale - 1f) * inv
                            contentView.translationX = startTx * inv
                            contentView.translationY = startTy * inv
                            contentView.alpha = 1f + (startAlpha - 1f) * inv
                            backdropView?.alpha = baseViewAlpha + (startBgViewAlpha - baseViewAlpha) * inv
                            backdropDrawable?.alpha = (baseDrawableAlpha + (startBgDrawableAlpha - baseDrawableAlpha) * inv).toInt().coerceIn(0, 255)
                        }
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                resetTransforms(contentView)
                                restoreBackdrop()
                                settleAnimator = null
                            }
                        })
                    }
                    settleAnimator = anim
                    anim.start()
                }

                override fun onBackInvoked() {
                    active = false
                    settleAnimator?.cancel()
                    settleAnimator = null
                    resetTransforms(contentView)
                    restoreBackdrop()
                    onInvoke.run()
                }
            }

            return try {
                dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
                Registration(
                    WeakReference(dispatcher),
                    callback,
                    contentView?.let { WeakReference(it) },
                    onCleanup = {
                        settleAnimator?.cancel()
                        settleAnimator = null
                        restoreBackdrop()
                    }
                )
            } catch (_: Throwable) {
                null
            }
        }

        val fallbackCallback = OnBackInvokedCallback { onInvoke.run() }
        return try {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, fallbackCallback)
            Registration(WeakReference(dispatcher), fallbackCallback)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Registers a downward-slide predictive back animation for BottomSheet / ChatAttachAlert windows.
     */
    @JvmStatic
    fun registerSheetDismiss(
        dispatcher: OnBackInvokedDispatcher?,
        sheetContainerView: View?,
        backDrawable: Drawable?,
        onTranslationChanged: Runnable?,
        canAnimate: BoolProvider,
        onInvoke: Runnable
    ): Registration? {
        if (dispatcher == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return null
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            var active = false
            var baseTy = 0f
            var baseDrawableAlpha = 255
            var settleAnimator: ValueAnimator? = null

            val callback = object : OnBackAnimationCallback {
                override fun onBackStarted(backEvent: BackEvent) {
                    settleAnimator?.cancel()
                    settleAnimator = null
                    active = sheetContainerView != null && canAnimate.get()
                    if (active && sheetContainerView != null) {
                        baseTy = sheetContainerView.translationY
                        baseDrawableAlpha = backDrawable?.alpha ?: 255
                    }
                }

                override fun onBackProgressed(backEvent: BackEvent) {
                    if (!active || sheetContainerView == null) return
                    val t = settleInterpolator.getInterpolation(backEvent.progress.coerceIn(0f, 1f))
                    val h = sheetContainerView.height
                    val maxDrop = if (h > 0) (h * 0.28f).coerceAtMost(AndroidUtilities.dpf2(130f)) else AndroidUtilities.dpf2(96f)
                    sheetContainerView.translationY = baseTy + maxDrop * t
                    backDrawable?.alpha = (baseDrawableAlpha * (1f - 0.35f * t)).toInt().coerceIn(0, 255)
                    onTranslationChanged?.run()
                }

                override fun onBackCancelled() {
                    if (!active || sheetContainerView == null) {
                        sheetContainerView?.translationY = baseTy
                        backDrawable?.alpha = baseDrawableAlpha
                        onTranslationChanged?.run()
                        active = false
                        return
                    }
                    active = false
                    settleAnimator?.cancel()
                    val startTy = sheetContainerView.translationY
                    val startAlpha = backDrawable?.alpha ?: baseDrawableAlpha
                    val anim = ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = 190L
                        interpolator = settleInterpolator
                        addUpdateListener { va ->
                            val inv = 1f - (va.animatedValue as Float)
                            sheetContainerView.translationY = baseTy + (startTy - baseTy) * inv
                            backDrawable?.alpha = (baseDrawableAlpha + (startAlpha - baseDrawableAlpha) * inv).toInt().coerceIn(0, 255)
                            onTranslationChanged?.run()
                        }
                        addListener(object : AnimatorListenerAdapter() {
                            override fun onAnimationEnd(animation: Animator) {
                                sheetContainerView.translationY = baseTy
                                sheetContainerView.scaleX = 1f
                                sheetContainerView.scaleY = 1f
                                sheetContainerView.alpha = 1f
                                backDrawable?.alpha = baseDrawableAlpha
                                onTranslationChanged?.run()
                                settleAnimator = null
                            }
                        })
                    }
                    settleAnimator = anim
                    anim.start()
                }

                override fun onBackInvoked() {
                    active = false
                    settleAnimator?.cancel()
                    settleAnimator = null
                    backDrawable?.alpha = baseDrawableAlpha
                    onInvoke.run()
                }
            }

            return try {
                dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
                Registration(
                    WeakReference(dispatcher),
                    callback,
                    onCleanup = {
                        settleAnimator?.cancel()
                        settleAnimator = null
                    }
                )
            } catch (_: Throwable) {
                null
            }
        }

        val fallbackCallback = OnBackInvokedCallback { onInvoke.run() }
        return try {
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, fallbackCallback)
            Registration(WeakReference(dispatcher), fallbackCallback)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Computes eased horizontal drag offset for ActionBarLayout predictive back.
     * Leaves scale, corner rounding, and scrim strictly to ActionBarLayout.drawChild()
     * so only ONE consistent transform is applied during the gesture (no double-scaling or ghosting).
     */
    @JvmStatic
    fun applyActionBarLayoutProgress(
        containerView: View?,
        containerViewBack: View?,
        rawProgress: Float,
        swipeFromRight: Boolean
    ): Float {
        if (containerView == null) return 0f
        val t = settleInterpolator.getInterpolation(rawProgress.coerceIn(0f, 1f))
        val dx = AndroidUtilities.dpf2(56f) * t
        val signedDx = if (swipeFromRight) -dx * 0.6f else dx
        containerView.translationX = signedDx
        if (containerView.scaleX != 1f) containerView.scaleX = 1f
        if (containerView.scaleY != 1f) containerView.scaleY = 1f
        if (containerView.alpha != 1f) containerView.alpha = 1f
        containerViewBack?.let {
            if (it.translationX != 0f) it.translationX = 0f
            if (it.scaleX != 1f) it.scaleX = 1f
            if (it.scaleY != 1f) it.scaleY = 1f
            if (it.alpha != 1f) it.alpha = 1f
        }
        return dx
    }

    /**
     * Guarantees exact reset of scale/translation/alpha/clipBounds after ActionBarLayout predictive back ends or cancels.
     */
    @JvmStatic
    fun resetActionBarLayoutViews(containerView: View?, containerViewBack: View?) {
        resetTransforms(containerView)
        resetTransforms(containerViewBack)
        containerView?.setLayerType(View.LAYER_TYPE_NONE, null)
        containerViewBack?.setLayerType(View.LAYER_TYPE_NONE, null)
    }

    /**
     * Helper for LaunchActivity (API 34+): keeps callback registered on root screen too
     * when double-back exit protection is active, so the first Back gesture warns instead
     * of immediately closing the app.
     */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    @JvmStatic
    fun syncCallbackRegistration(
        dispatcher: OnBackInvokedDispatcher?,
        callback: OnBackInvokedCallback?,
        shouldInterceptBack: Boolean,
        currentlyRegistered: Boolean
    ): Boolean {
        if (dispatcher == null || callback == null) return currentlyRegistered
        if (shouldInterceptBack == currentlyRegistered) return currentlyRegistered
        return try {
            if (shouldInterceptBack) {
                dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
                true
            } else {
                dispatcher.unregisterOnBackInvokedCallback(callback)
                false
            }
        } catch (_: Throwable) {
            currentlyRegistered
        }
    }

    private const val DOUBLE_BACK_EXIT_WINDOW_MS = 2000L
    private var lastRootBackPressedAtMs: Long = 0L

    /**
     * Double-back-to-exit guard for the root screen (DialogsActivity / MainTabsActivity).
     * Returns true ONLY when the user performs a second Back within 2 seconds;
     * on the first Back, shows a subtle bulletin/toast and returns false.
     */
    @JvmStatic
    fun shouldAllowRootExit(
        activity: android.app.Activity?,
        fragment: org.telegram.ui.ActionBar.BaseFragment?
    ): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastRootBackPressedAtMs > 0L && (now - lastRootBackPressedAtMs) <= DOUBLE_BACK_EXIT_WINDOW_MS) {
            lastRootBackPressedAtMs = 0L
            return true
        }
        lastRootBackPressedAtMs = now
        val message = com.balgram.pure.i18n.BalgramLocale.tr(
            "Нажмите «Назад» ещё раз для выхода",
            "Press Back again to exit"
        )
        var shown = false
        if (fragment != null) {
            try {
                org.telegram.ui.Components.BulletinFactory.of(fragment)
                    .createSimpleBulletin(org.telegram.messenger.R.raw.info, message)
                    .setDuration(org.telegram.ui.Components.Bulletin.DURATION_SHORT)
                    .show()
                shown = true
            } catch (_: Throwable) {
            }
        }
        if (!shown && activity != null) {
            try {
                android.widget.Toast.makeText(activity, message, android.widget.Toast.LENGTH_SHORT).show()
            } catch (_: Throwable) {
            }
        }
        return false
    }

    @JvmStatic
    fun resetRootBackExit() {
        lastRootBackPressedAtMs = 0L
    }

    /**
     * Determines whether a partially revealed hidden Archive row should snap open or closed.
     * Returns true to snap fully open, false to snap fully hidden.
     */
    @JvmStatic
    fun shouldSnapHiddenArchiveOpen(visiblePx: Int, itemHeightPx: Int, canOpenOnPull: Boolean): Boolean {
        if (!canOpenOnPull || itemHeightPx <= 0) return false
        return visiblePx >= (itemHeightPx * 0.48f)
    }
}
