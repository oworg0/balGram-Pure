package com.balgram.pure.ui

import android.graphics.Rect
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ScrollView
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.ActionBarMenuSubItem
import org.telegram.ui.ActionBar.ActionBarPopupWindow
import org.telegram.ui.Components.PopupSwipeBackLayout
import kotlin.math.abs

/**
 * Native press-and-drag selection across ActionBarPopupWindow / ActionBarMenuItem menus.
 * - Highlight/ripple smoothly tracks the finger across menu rows with light haptic ticks.
 * - Releasing over a row triggers its click immediately; releasing outside dismisses the popup.
 * - Short menus enter drag-select as soon as the finger moves past touchSlop.
 * - Long scrollable menus preserve instant vertical scrolling; brief press-and-hold enters
 *   drag-select with gentle edge auto-scroll so neither scrolling nor fast taps regress.
 * Enabled natively out of the box (no settings toggle).
 */
object MenuDragSelectHelper {

    private const val SCROLLABLE_DRAG_HOLD_MS = 165L
    private const val EDGE_SCROLL_ZONE_DP = 34f
    private const val EDGE_SCROLL_STEP_DP = 6f
    private const val EDGE_SCROLL_INTERVAL_MS = 16L

    private val tmpLoc = IntArray(2)
    private val tmpRect = Rect()

    @JvmStatic
    fun performItemHaptic(view: View?) {
        if (view == null) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            HapticFeedbackConstants.CLOCK_TICK
        } else {
            HapticFeedbackConstants.VIRTUAL_KEY
        }
        try {
            view.performHapticFeedback(constant, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
        } catch (_: Throwable) {
            try {
                view.performHapticFeedback(constant)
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
        val target = findItemAtRaw(layout, rawX, rawY)
        if (target !== previous) {
            clearHighlight(previous)
            if (target != null) {
                applyHighlight(target, rawX, rawY)
                performItemHaptic(target)
            }
        } else if (target != null) {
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

    private fun applyHighlight(target: View, rawX: Float, rawY: Float) {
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
        // When a foreground submenu is open, it sits at translationX ~ 0 while the base page shifts left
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
        // Constrain vertical hit check to the visible ScrollView viewport if scrollable
        val sv = findActiveScrollView(layout)
        if (sv != null) {
            sv.getLocationOnScreen(tmpLoc)
            tmpRect.set(tmpLoc[0], tmpLoc[1], tmpLoc[0] + sv.width, tmpLoc[1] + sv.height)
            if (!tmpRect.contains(rawX.toInt(), rawY.toInt())) {
                return null
            }
        }
        return findSelectableChildAtRaw(container, rawX, rawY)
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
        private var currentLayout: ActionBarPopupWindow.ActionBarPopupWindowLayout? = null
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
                    // Do not consume ACTION_DOWN so normal quick taps work verbatim
                    return false
                }

                MotionEvent.ACTION_MOVE -> {
                    if (!tracking) return false
                    val layout = currentLayout ?: return false
                    val dist = abs(rawY - downRawY) + abs(rawX - downRawX)

                    if (!dragActive) {
                        if (dist > touchSlop) {
                            if (menuScrollable) {
                                // User wants to scroll the long menu — cancel hold and let ScrollView handle it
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

                    // Active drag-select: track finger & highlight item
                    updateSelection(layout, rawX, rawY)
                    updateEdgeAutoScroll(rawY)
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    if (dragActive) {
                        val chosen = currentItem
                        val inside = isPointInsidePopup(popup, rawX, rawY)
                        reset()
                        if (chosen != null && chosen.isEnabled) {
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
            val hit = findItemAtRaw(layout, rawX, rawY)
            if (hit !== currentItem) {
                clearHighlight(currentItem)
                currentItem = hit
                if (hit != null) {
                    applyHighlight(hit, rawX, rawY)
                    performItemHaptic(hit)
                }
            } else if (hit != null) {
                updateHotspot(hit, rawX, rawY)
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
            clearHighlight(currentItem)
            currentItem = null
            currentScrollView?.requestDisallowInterceptTouchEvent(false)
            currentScrollView = null
            currentLayout = null
            tracking = false
            dragActive = false
            downInsidePopup = false
        }
    }
}
