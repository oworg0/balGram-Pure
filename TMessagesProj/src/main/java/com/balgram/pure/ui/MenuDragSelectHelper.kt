package com.balgram.pure.ui

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.ScrollView
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureThemeManager
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.ActionBarMenuSubItem
import org.telegram.ui.ActionBar.ActionBarPopupWindow
import org.telegram.ui.Components.PopupSwipeBackLayout
import kotlin.math.abs

/**
 * Native press-and-drag selection across ActionBarPopupWindow / ActionBarMenuItem menus.
 * - Uses a single floating rounded pill highlight drawn in the container overlay that
 *   smoothly glides (translationY + height) to follow the finger across menu rows.
 * - Subtle scale feedback (1.0 -> 1.025), soft fade-out (~200ms), and light haptic tick
 *   on every item change.
 * - Eliminates blind gaps between rows so intermediate items are never skipped.
 * - Releasing over a highlighted row reliably triggers its click; releasing outside dismisses.
 */
object MenuDragSelectHelper {

    private const val SCROLLABLE_DRAG_HOLD_MS = 165L
    private const val EDGE_SCROLL_ZONE_DP = 34f
    private const val EDGE_SCROLL_STEP_DP = 6f
    private const val EDGE_SCROLL_INTERVAL_MS = 16L
    private const val PILL_MOVE_DURATION_MS = 160L
    private const val PILL_FADE_IN_MS = 100L
    private const val PILL_FADE_OUT_MS = 200L
    private const val PILL_SCALE_ACTIVE = 1.025f

    private val tmpLoc = IntArray(2)
    private val tmpContainerLoc = IntArray(2)
    private val tmpRect = Rect()
    private val moveInterpolator = DecelerateInterpolator(1.6f)

    @JvmStatic
    fun performItemHaptic(view: View?) {
        if (view == null) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.KEYBOARD_TAP
        }
        try {
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        } catch (_: Throwable) {
            try {
                view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Wraps a popup's touch interceptor (preserving any existing listener) to enable smooth
     * press-and-drag selection inside ActionBarPopupWindow.
     */
    @JvmStatic
    fun attachToPopupWindow(popup: ActionBarPopupWindow?) {
        if (popup == null) return
        val existing = popup.touchInterceptor
        if (existing is PopupDragTouchListener) return
        popup.setTouchInterceptor(PopupDragTouchListener(popup, existing))
    }

    /**
     * Highlights the menu item currently located under raw screen coordinates [rawX], [rawY],
     * used when dragging directly from an ActionBarMenuItem button into its opened submenu.
     */
    @JvmStatic
    fun updateHighlightAtRaw(
        popup: ActionBarPopupWindow?,
        previous: View?,
        rawX: Float,
        rawY: Float
    ): View? {
        if (popup == null || !popup.isShowing) {
            clearHighlight(previous)
            return null
        }
        val content = popup.contentView ?: run {
            clearHighlight(previous)
            return null
        }
        val layout = findPopupLayout(content) ?: run {
            clearHighlight(previous)
            return null
        }
        val container = findItemsContainer(layout)
        val target = findItemAtRaw(layout, rawX, rawY)
        val pill = container?.let { FloatingPillController.getOrCreate(it) }
        if (target !== previous) {
            clearHighlight(previous)
            if (target != null) {
                if (pill != null) {
                    pill.moveTo(target)
                } else {
                    applyFallbackHighlight(target, rawX, rawY)
                }
                performItemHaptic(target)
            } else {
                pill?.fadeOut()
            }
        } else if (target != null && pill == null) {
            updateHotspot(target, rawX, rawY)
        }
        return target
    }

    @JvmStatic
    fun clearHighlight(view: View?) {
        if (view == null) return
        view.isSelected = false
        view.isPressed = false
        view.background?.jumpToCurrentState()
        view.refreshDrawableState()
        (view.parent as? ViewGroup)?.let { FloatingPillController.fadeOutIfAttached(it) }
    }

    @JvmStatic
    fun isPointInsidePopup(popup: ActionBarPopupWindow?, rawX: Float, rawY: Float): Boolean {
        val content = popup?.contentView ?: return false
        val layout = findPopupLayout(content) ?: content
        val bg = (layout as? ActionBarPopupWindow.ActionBarPopupWindowLayout)?.backgroundDrawable
        layout.getLocationOnScreen(tmpLoc)
        if (bg != null) {
            tmpRect.set(bg.bounds)
            tmpRect.offset(tmpLoc[0], tmpLoc[1])
        } else {
            tmpRect.set(tmpLoc[0], tmpLoc[1], tmpLoc[0] + layout.width, tmpLoc[1] + layout.height)
        }
        return tmpRect.contains(rawX.toInt(), rawY.toInt())
    }

    @JvmStatic
    fun findPopupLayout(root: View?): ActionBarPopupWindow.ActionBarPopupWindowLayout? {
        if (root is ActionBarPopupWindow.ActionBarPopupWindowLayout) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findPopupLayout(root.getChildAt(i))
                if (found != null) return found
            }
        }
        return null
    }

    private fun applyFallbackHighlight(target: View, rawX: Float, rawY: Float) {
        target.isSelected = true
        target.isPressed = true
        updateHotspot(target, rawX, rawY)
        target.refreshDrawableState()
    }

    private fun updateHotspot(target: View, rawX: Float, rawY: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            target.getLocationOnScreen(tmpLoc)
            val localX = (rawX - tmpLoc[0]).coerceIn(0f, target.width.toFloat())
            val localY = (rawY - tmpLoc[1]).coerceIn(0f, target.height.toFloat())
            target.drawableHotspotChanged(localX, localY)
        }
    }

    private fun resolvePillTint(): Int {
        val isDark = BalgramSettingsUi.isDark()
        val palette = PureThemeManager.getActivePalette()
        val accent = palette?.accent ?: if (isDark) Color.WHITE else 0xFF141416.toInt()
        // Slightly higher contrast translucent pill so movement reads clearly over every theme
        val alpha = if (isDark) 0x36 else 0x22
        return PureThemePalette.withAlpha(accent, alpha)
    }

    /**
     * Draws a single smoothly animated floating rounded pill in the container's ViewGroupOverlay.
     */
    private class FloatingPillDrawable : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val rectF = RectF()
        private var currentLeft = 0f
        private var currentRight = 0f
        private var currentTop = 0f
        private var currentBottom = 0f
        private var scale = 1f
        private var alphaFactor = 0f
        private var baseColor = Color.TRANSPARENT

        fun updateGeometry(left: Float, top: Float, right: Float, bottom: Float, scale: Float) {
            this.currentLeft = left
            this.currentTop = top
            this.currentRight = right
            this.currentBottom = bottom
            this.scale = scale
            invalidateSelf()
        }

        fun setPillStyle(color: Int, alphaFactor: Float) {
            this.baseColor = color
            this.alphaFactor = alphaFactor.coerceIn(0f, 1f)
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            if (alphaFactor <= 0.005f || currentRight <= currentLeft || currentBottom <= currentTop) return
            val baseA = Color.alpha(baseColor)
            val effectiveA = (baseA * alphaFactor).toInt().coerceIn(0, 255)
            if (effectiveA <= 0) return
            paint.color = Color.argb(effectiveA, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
            val padH = AndroidUtilities.dpf2(6f)
            val padV = AndroidUtilities.dpf2(2f)
            rectF.set(currentLeft + padH, currentTop + padV, currentRight - padH, currentBottom - padV)
            val radius = AndroidUtilities.dpf2(11f)
            canvas.save()
            if (scale != 1f) {
                canvas.scale(scale, scale, rectF.centerX(), rectF.centerY())
            }
            canvas.drawRoundRect(rectF, radius, radius, paint)
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) {
            alphaFactor = (alpha / 255f).coerceIn(0f, 1f)
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            paint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    private class FloatingPillController(private val container: ViewGroup) {
        private val drawable = FloatingPillDrawable()
        private var moveAnimator: ValueAnimator? = null
        private var alphaAnimator: ValueAnimator? = null
        private var attached = false
        private var hasPosition = false
        private var curLeft = 0f
        private var curRight = 0f
        private var curTop = 0f
        private var curBottom = 0f
        private var curScale = 1f
        private var curAlpha = 0f
        private var pillColor = resolvePillTint()

        companion object {
            private val controllers = java.util.WeakHashMap<ViewGroup, FloatingPillController>()

            fun getOrCreate(container: ViewGroup): FloatingPillController {
                val existing = controllers[container]
                if (existing != null) return existing
                return FloatingPillController(container).also {
                    controllers[container] = it
                }
            }

            fun fadeOutIfAttached(container: ViewGroup) {
                controllers[container]?.fadeOut()
            }
        }

        private fun ensureAttached() {
            if (!attached) {
                pillColor = resolvePillTint()
                drawable.setBounds(0, 0, container.width.coerceAtLeast(1), container.height.coerceAtLeast(1))
                container.overlay.add(drawable)
                attached = true
            }
        }

        fun moveTo(target: View) {
            if (container.width <= 0 || container.height <= 0) return
            container.getLocationOnScreen(tmpContainerLoc)
            target.getLocationOnScreen(tmpLoc)
            val tLeft = (tmpLoc[0] - tmpContainerLoc[0]).toFloat()
            val tTop = (tmpLoc[1] - tmpContainerLoc[1]).toFloat()
            val tRight = tLeft + target.width.toFloat()
            val tBottom = tTop + target.height.toFloat()

            ensureAttached()
            drawable.setBounds(0, 0, container.width, container.height)
            pillColor = resolvePillTint()

            if (!hasPosition) {
                hasPosition = true
                curLeft = tLeft
                curTop = tTop
                curRight = tRight
                curBottom = tBottom
                curScale = PILL_SCALE_ACTIVE
                drawable.updateGeometry(curLeft, curTop, curRight, curBottom, curScale)
                animateAlpha(1f, PILL_FADE_IN_MS, removeOnEnd = false)
                return
            }

            moveAnimator?.cancel()
            val sLeft = curLeft
            val sTop = curTop
            val sRight = curRight
            val sBottom = curBottom
            val sScale = curScale
            moveAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = PILL_MOVE_DURATION_MS
                interpolator = moveInterpolator
                addUpdateListener { va ->
                    val f = va.animatedValue as Float
                    curLeft = sLeft + (tLeft - sLeft) * f
                    curTop = sTop + (tTop - sTop) * f
                    curRight = sRight + (tRight - sRight) * f
                    curBottom = sBottom + (tBottom - sBottom) * f
                    // Subtle elastic bump on each jump
                    val bump = if (f < 0.5f) f * 2f else (1f - f) * 2f
                    curScale = sScale + (PILL_SCALE_ACTIVE - sScale) * f + 0.008f * bump
                    drawable.updateGeometry(curLeft, curTop, curRight, curBottom, curScale)
                }
                start()
            }
            if (curAlpha < 0.99f) {
                animateAlpha(1f, PILL_FADE_IN_MS, removeOnEnd = false)
            }
        }

        fun fadeOut() {
            if (!attached && curAlpha <= 0f) return
            moveAnimator?.cancel()
            moveAnimator = null
            animateAlpha(0f, PILL_FADE_OUT_MS, removeOnEnd = true)
        }

        private fun animateAlpha(target: Float, durationMs: Long, removeOnEnd: Boolean) {
            alphaAnimator?.cancel()
            val start = curAlpha
            alphaAnimator = ValueAnimator.ofFloat(start, target).apply {
                duration = durationMs
                interpolator = moveInterpolator
                addUpdateListener { va ->
                    curAlpha = va.animatedValue as Float
                    drawable.setPillStyle(pillColor, curAlpha)
                    if (removeOnEnd) {
                        val s = 1f + (PILL_SCALE_ACTIVE - 1f) * curAlpha
                        curScale = s
                        drawable.updateGeometry(curLeft, curTop, curRight, curBottom, curScale)
                    }
                }
                addListener(object : AnimatorListenerAdapter() {
                    private var cancelled = false
                    override fun onAnimationCancel(animation: Animator) {
                        cancelled = true
                    }
                    override fun onAnimationEnd(animation: Animator) {
                        if (!cancelled && removeOnEnd && curAlpha <= 0.005f) {
                            detach()
                        }
                    }
                })
                start()
            }
        }

        private fun detach() {
            hasPosition = false
            curAlpha = 0f
            curScale = 1f
            if (attached) {
                try {
                    container.overlay.remove(drawable)
                } catch (_: Throwable) {
                }
                attached = false
            }
        }
    }

    private fun findActiveScrollView(layout: ActionBarPopupWindow.ActionBarPopupWindowLayout): ScrollView? {
        val swipeBack = layout.swipeBack
        if (swipeBack != null) {
            val activeChild = getActiveSwipeBackChild(swipeBack)
            if (activeChild != null) return findScrollView(activeChild)
        }
        return findScrollView(layout)
    }

    private fun findScrollView(root: View): ScrollView? {
        if (root is ScrollView) return root
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                if (child.visibility != View.VISIBLE) continue
                val found = findScrollView(child)
                if (found != null) return found
            }
        }
        return null
    }

    private fun getActiveSwipeBackChild(swipeBack: PopupSwipeBackLayout): View? {
        if (swipeBack.isForegroundOpen) {
            for (i in swipeBack.childCount - 1 downTo 1) {
                val child = swipeBack.getChildAt(i)
                if (child != null && child.visibility == View.VISIBLE && child.translationX <= child.width * 0.5f) {
                    return child
                }
            }
        }
        return if (swipeBack.childCount > 0) swipeBack.getChildAt(0) else null
    }

    private fun findItemsContainer(layout: ActionBarPopupWindow.ActionBarPopupWindowLayout): ViewGroup? {
        val swipeBack = layout.swipeBack
        if (swipeBack != null) {
            val activeChild = getActiveSwipeBackChild(swipeBack)
            if (activeChild != null) {
                val sv = findScrollView(activeChild)
                if (sv != null && sv.childCount > 0 && sv.getChildAt(0) is ViewGroup) {
                    return sv.getChildAt(0) as ViewGroup
                }
                if (activeChild is ViewGroup) return activeChild
            }
        }
        val sv = findScrollView(layout)
        if (sv != null && sv.childCount > 0 && sv.getChildAt(0) is ViewGroup) {
            return sv.getChildAt(0) as ViewGroup
        }
        for (i in 0 until layout.childCount) {
            val child = layout.getChildAt(i)
            if (child is ViewGroup && child !is ActionBarPopupWindow.GapView && child.visibility == View.VISIBLE) {
                return child
            }
        }
        return null
    }

    private fun isMenuItemSelectable(view: View): Boolean {
        if (view.visibility != View.VISIBLE || !view.isEnabled) return false
        if (view is ActionBarPopupWindow.GapView) return false
        if (view is ActionBarMenuSubItem) return true
        return view.isClickable || view.hasOnClickListeners()
    }

    private fun findItemAtRaw(
        layout: ActionBarPopupWindow.ActionBarPopupWindowLayout,
        rawX: Float,
        rawY: Float
    ): View? {
        val container = findItemsContainer(layout) ?: return null
        val sv = findActiveScrollView(layout)
        if (sv != null) {
            sv.getLocationOnScreen(tmpLoc)
            tmpRect.set(tmpLoc[0], tmpLoc[1], tmpLoc[0] + sv.width, tmpLoc[1] + sv.height)
            if (!tmpRect.contains(rawX.toInt(), rawY.toInt())) {
                return null
            }
        }
        val direct = findSelectableChildAtRaw(container, rawX, rawY)
        if (direct != null) return direct
        // Eliminate blind gaps between rows: if rawY lies within container bounds, snap to closest selectable row
        container.getLocationOnScreen(tmpLoc)
        if (rawX >= tmpLoc[0] - AndroidUtilities.dp(8f) && rawX <= tmpLoc[0] + container.width + AndroidUtilities.dp(8f) &&
            rawY >= tmpLoc[1] && rawY <= tmpLoc[1] + container.height
        ) {
            return findNearestSelectableByY(container, rawY, AndroidUtilities.dpf2(16f))
        }
        return null
    }

    private fun findSelectableChildAtRaw(group: ViewGroup, rawX: Float, rawY: Float): View? {
        for (i in group.childCount - 1 downTo 0) {
            val child = group.getChildAt(i) ?: continue
            if (child.visibility != View.VISIBLE || child is ActionBarPopupWindow.GapView) continue
            child.getLocationOnScreen(tmpLoc)
            tmpRect.set(tmpLoc[0], tmpLoc[1], tmpLoc[0] + child.width, tmpLoc[1] + child.height)
            if (!tmpRect.contains(rawX.toInt(), rawY.toInt())) continue
            if (isMenuItemSelectable(child)) return child
            if (child is ViewGroup) {
                val nested = findSelectableChildAtRaw(child, rawX, rawY)
                if (nested != null) return nested
            }
        }
        return null
    }

    private fun findNearestSelectableByY(group: ViewGroup, rawY: Float, maxGapPx: Float): View? {
        var best: View? = null
        var bestDist = maxGapPx
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i) ?: continue
            if (child.visibility != View.VISIBLE || child is ActionBarPopupWindow.GapView) continue
            if (isMenuItemSelectable(child)) {
                child.getLocationOnScreen(tmpLoc)
                val top = tmpLoc[1].toFloat()
                val bottom = top + child.height.toFloat()
                val dist = when {
                    rawY < top -> top - rawY
                    rawY > bottom -> rawY - bottom
                    else -> 0f
                }
                if (dist < bestDist) {
                    bestDist = dist
                    best = child
                }
            } else if (child is ViewGroup) {
                val nested = findNearestSelectableByY(child, rawY, bestDist)
                if (nested != null) {
                    nested.getLocationOnScreen(tmpLoc)
                    val top = tmpLoc[1].toFloat()
                    val bottom = top + nested.height.toFloat()
                    val dist = when {
                        rawY < top -> top - rawY
                        rawY > bottom -> rawY - bottom
                        else -> 0f
                    }
                    if (dist < bestDist) {
                        bestDist = dist
                        best = nested
                    }
                }
            }
        }
        return best
    }

    private fun isScrollable(scrollView: ScrollView?): Boolean {
        if (scrollView == null) return false
        return scrollView.canScrollVertically(1) || scrollView.canScrollVertically(-1)
    }

    private class PopupDragTouchListener(
        private val popup: ActionBarPopupWindow,
        private val delegate: View.OnTouchListener?
    ) : View.OnTouchListener {

        private var touchSlop: Int = -1
        private var downRawX: Float = 0f
        private var downRawY: Float = 0f
        private var lastRawX: Float = 0f
        private var lastRawY: Float = 0f
        private var downInsidePopup: Boolean = false
        private var tracking: Boolean = false
        private var dragActive: Boolean = false
        private var menuScrollable: Boolean = false
        private var currentItem: View? = null
        private var lastValidItem: View? = null
        private var currentLayout: ActionBarPopupWindow.ActionBarPopupWindowLayout? = null
        private var currentContainer: ViewGroup? = null
        private var currentScrollView: ScrollView? = null
        private var holdRunnable: Runnable? = null
        private var edgeScrollRunnable: Runnable? = null

        override fun onTouch(v: View, e: MotionEvent): Boolean {
            if (delegate != null && !dragActive && delegate.onTouch(v, e)) {
                return true
            }
            if (!popup.isShowing) {
                reset()
                return false
            }
            if (touchSlop < 0) {
                touchSlop = ViewConfiguration.get(v.context).scaledTouchSlop
            }

            val rawX = e.rawX
            val rawY = e.rawY
            lastRawX = rawX
            lastRawY = rawY

            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    reset()
                    val layout = findPopupLayout(popup.contentView) ?: return false
                    currentLayout = layout
                    currentScrollView = findActiveScrollView(layout)
                    currentContainer = findItemsContainer(layout)
                    downInsidePopup = isPointInsidePopup(popup, rawX, rawY)
                    if (!downInsidePopup) return false

                    downRawX = rawX
                    downRawY = rawY
                    tracking = true
                    menuScrollable = isScrollable(currentScrollView)

                    if (menuScrollable) {
                        val r = Runnable {
                            holdRunnable = null
                            val l = currentLayout ?: return@Runnable
                            if (!tracking || !popup.isShowing) return@Runnable
                            activateDragMode(l, lastRawX, lastRawY)
                        }
                        holdRunnable = r
                        AndroidUtilities.runOnUIThread(r, SCROLLABLE_DRAG_HOLD_MS)
                    }
                    return false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!tracking) return false
                    val layout = currentLayout ?: return false
                    val dist = abs(rawY - downRawY) + abs(rawX - downRawX)

                    if (!dragActive) {
                        if (dist > touchSlop) {
                            if (menuScrollable) {
                                cancelHold()
                                tracking = false
                                return false
                            } else {
                                activateDragMode(layout, rawX, rawY)
                                return true
                            }
                        }
                        return false
                    }

                    updateSelection(layout, rawX, rawY)
                    updateEdgeAutoScroll(rawY)
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragActive) {
                        val inside = isPointInsidePopup(popup, rawX, rawY)
                        val chosen = currentItem ?: if (inside) lastValidItem else null
                        reset()
                        if (chosen != null && chosen.isEnabled && chosen.visibility == View.VISIBLE) {
                            chosen.performClick()
                        } else if (!inside) {
                            popup.dismiss()
                        }
                        return true
                    }
                    reset()
                    return false
                }

                MotionEvent.ACTION_CANCEL -> {
                    val wasDrag = dragActive
                    reset()
                    return wasDrag
                }
            }
            return false
        }

        private fun activateDragMode(
            layout: ActionBarPopupWindow.ActionBarPopupWindowLayout,
            rawX: Float,
            rawY: Float
        ) {
            dragActive = true
            currentContainer = findItemsContainer(layout)
            currentScrollView?.requestDisallowInterceptTouchEvent(true)
            updateSelection(layout, rawX, rawY, forceHapticOnFound = true)
            updateEdgeAutoScroll(rawY)
        }

        private fun updateSelection(
            layout: ActionBarPopupWindow.ActionBarPopupWindowLayout,
            rawX: Float,
            rawY: Float,
            forceHapticOnFound: Boolean = false
        ) {
            val container = findItemsContainer(layout) ?: currentContainer
            currentContainer = container
            val hit = findItemAtRaw(layout, rawX, rawY)
            val pill = container?.let { FloatingPillController.getOrCreate(it) }
            if (hit !== currentItem) {
                currentItem = hit
                if (hit != null) {
                    lastValidItem = hit
                    if (pill != null) {
                        pill.moveTo(hit)
                    } else {
                        applyFallbackHighlight(hit, rawX, rawY)
                    }
                    performItemHaptic(hit)
                } else {
                    pill?.fadeOut()
                }
            } else if (hit != null) {
                if (pill == null) {
                    updateHotspot(hit, rawX, rawY)
                }
                if (forceHapticOnFound) {
                    performItemHaptic(hit)
                }
            }
        }

        private fun updateEdgeAutoScroll(rawY: Float) {
            val sv = currentScrollView ?: return
            if (!isScrollable(sv)) {
                stopEdgeScroll()
                return
            }
            sv.getLocationOnScreen(tmpLoc)
            val zone = AndroidUtilities.dpf2(EDGE_SCROLL_ZONE_DP)
            val topEdge = tmpLoc[1] + zone
            val bottomEdge = tmpLoc[1] + sv.height - zone
            if (rawY < topEdge && sv.canScrollVertically(-1) || rawY > bottomEdge && sv.canScrollVertically(1)) {
                if (edgeScrollRunnable == null) {
                    val tick = object : Runnable {
                        override fun run() {
                            if (!dragActive || !popup.isShowing) {
                                edgeScrollRunnable = null
                                return
                            }
                            val s = currentScrollView ?: return
                            val l = currentLayout ?: return
                            s.getLocationOnScreen(tmpLoc)
                            val z = AndroidUtilities.dpf2(EDGE_SCROLL_ZONE_DP)
                            val step = AndroidUtilities.dp(EDGE_SCROLL_STEP_DP)
                            val scrolled = when {
                                lastRawY < tmpLoc[1] + z && s.canScrollVertically(-1) -> {
                                    s.scrollBy(0, -step)
                                    true
                                }
                                lastRawY > tmpLoc[1] + s.height - z && s.canScrollVertically(1) -> {
                                    s.scrollBy(0, step)
                                    true
                                }
                                else -> false
                            }
                            if (scrolled) {
                                updateSelection(l, lastRawX, lastRawY)
                                AndroidUtilities.runOnUIThread(this, EDGE_SCROLL_INTERVAL_MS)
                            } else {
                                edgeScrollRunnable = null
                            }
                        }
                    }
                    edgeScrollRunnable = tick
                    AndroidUtilities.runOnUIThread(tick, EDGE_SCROLL_INTERVAL_MS)
                }
            } else {
                stopEdgeScroll()
            }
        }

        private fun cancelHold() {
            holdRunnable?.let { AndroidUtilities.cancelRunOnUIThread(it) }
            holdRunnable = null
        }

        private fun stopEdgeScroll() {
            edgeScrollRunnable?.let { AndroidUtilities.cancelRunOnUIThread(it) }
            edgeScrollRunnable = null
        }

        private fun reset() {
            cancelHold()
            stopEdgeScroll()
            currentContainer?.let { FloatingPillController.fadeOutIfAttached(it) }
            currentItem?.let {
                it.isSelected = false
                it.isPressed = false
                it.background?.jumpToCurrentState()
                it.refreshDrawableState()
            }
            currentItem = null
            lastValidItem = null
            currentScrollView?.requestDisallowInterceptTouchEvent(false)
            currentScrollView = null
            currentContainer = null
            currentLayout = null
            tracking = false
            dragActive = false
            downInsidePopup = false
        }
    }
}
