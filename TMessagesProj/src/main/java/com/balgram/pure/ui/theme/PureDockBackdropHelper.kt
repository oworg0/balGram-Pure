package com.balgram.pure.ui.theme

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import androidx.core.graphics.ColorUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.Theme

/**
 * Renders a soft bottom gradient scrim and a diffused multi-layer drop shadow
 * beneath the floating dock capsule strictly in MINIMAL_PILL design mode.
 * Completely hidden (View.GONE, zero draw cost) in CLASSIC and OLD_CLASSIC modes.
 */
object PureDockBackdropHelper {

    private const val SCRIM_EXTRA_HEIGHT_DP = 96f
    private val TAG_SCRIM_VIEW = Any()

    @JvmStatic
    fun attach(contentView: FrameLayout?, tabsViewWrapper: View?, tabsView: View?) {
        if (contentView == null || tabsViewWrapper == null || tabsView == null) return

        // Allow soft shadow outside tabsView's bounds
        if (tabsViewWrapper is ViewGroup) {
            tabsViewWrapper.clipChildren = false
            tabsViewWrapper.clipToPadding = false
        }

        val existing = findBackdropView(contentView)
        if (existing != null) {
            existing.bindTargets(tabsViewWrapper, tabsView)
            existing.updateColors()
            return
        }

        val backdrop = DockBackdropView(contentView.context).apply {
            tag = TAG_SCRIM_VIEW
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            bindTargets(tabsViewWrapper, tabsView)
        }
        val wrapperIndex = contentView.indexOfChild(tabsViewWrapper)
        val insertIndex = if (wrapperIndex >= 0) wrapperIndex else contentView.childCount
        contentView.addView(
            backdrop,
            insertIndex,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
                Gravity.BOTTOM
            )
        )

        tabsView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (PureUiStyleHelper.isMinimalPill()) {
                backdrop.invalidate()
            }
        }
        backdrop.updateColors()
        applyCapsuleOutline(tabsView)
    }

    @JvmStatic
    fun sync(
        contentView: FrameLayout?,
        tabsViewWrapper: View?,
        tabsView: View?,
        navigationBarHeight: Int,
        updateLayoutHeight: Int,
        visibilityFactor: Float
    ) {
        if (contentView == null || tabsViewWrapper == null || tabsView == null) return
        val backdrop = findBackdropView(contentView) ?: return
        val isMinimalPill = PureUiStyleHelper.isMinimalPill()
        if (!isMinimalPill || visibilityFactor <= 0f) {
            backdrop.visibility = View.GONE
            backdrop.alpha = 0f
            if (!isMinimalPill) {
                tabsView.elevation = 0f
            }
            return
        }

        if (tabsViewWrapper is ViewGroup) {
            tabsViewWrapper.clipChildren = false
            tabsViewWrapper.clipToPadding = false
        }
        backdrop.visibility = View.VISIBLE
        backdrop.alpha = visibilityFactor.coerceIn(0f, 1f)
        backdrop.updateMetrics(navigationBarHeight, updateLayoutHeight)
        backdrop.invalidate()
        applyCapsuleOutline(tabsView)
    }

    @JvmStatic
    fun updateColors(contentView: FrameLayout?, tabsView: View?) {
        if (contentView == null) return
        val backdrop = findBackdropView(contentView) ?: return
        backdrop.updateColors()
        if (tabsView != null) {
            applyCapsuleOutline(tabsView)
        }
        backdrop.invalidate()
    }

    private fun applyCapsuleOutline(tabsView: View) {
        if (!PureUiStyleHelper.isMinimalPill()) {
            tabsView.elevation = 0f
            return
        }
        val palette = PureThemeManager.getActivePalette()
        val isDark = palette?.isDark ?: Theme.isCurrentThemeDark()
        tabsView.outlineProvider = PillOutlineProvider
        tabsView.clipToOutline = true
        // Subtle native elevation complements our soft diffused Canvas shadow without harsh edges
        tabsView.elevation = AndroidUtilities.dpf2(if (isDark) 4f else 3f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val ambient = ColorUtils.setAlphaComponent(Color.BLACK, if (isDark) 0x26 else 0x10)
            val spot = ColorUtils.setAlphaComponent(Color.BLACK, if (isDark) 0x38 else 0x18)
            tabsView.outlineAmbientShadowColor = ambient
            tabsView.outlineSpotShadowColor = spot
        }
    }

    private object PillOutlineProvider : ViewOutlineProvider() {
        override fun getOutline(view: View, outline: Outline) {
            val w = view.width
            val h = view.height
            if (w <= 0 || h <= 0) {
                outline.setEmpty()
                return
            }
            outline.setRoundRect(0, 0, w, h, h / 2f)
        }
    }

    private fun findBackdropView(contentView: FrameLayout): DockBackdropView? {
        for (i in 0 until contentView.childCount) {
            val child = contentView.getChildAt(i)
            if (child is DockBackdropView && child.tag === TAG_SCRIM_VIEW) {
                return child
            }
        }
        return null
    }

    private class DockBackdropView(context: Context) : View(context) {
        private var targetWrapper: View? = null
        private var targetTabs: View? = null

        private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val capsuleRect = RectF()
        private val tmpRect = RectF()

        private var navigationBarHeightPx: Int = 0
        private var updateLayoutHeightPx: Int = 0
        private var scrimBaseColor: Int = Color.TRANSPARENT
        private var isDarkTheme: Boolean = false

        private var lastGradientHeight: Int = -1
        private var lastGradientTop: Float = -1f
        private var lastGradientColor: Int = 0

        fun bindTargets(wrapper: View, tabs: View) {
            targetWrapper = wrapper
            targetTabs = tabs
        }

        fun updateMetrics(navBarHeightPx: Int, updateHeightPx: Int) {
            if (navigationBarHeightPx != navBarHeightPx || updateLayoutHeightPx != updateHeightPx) {
                navigationBarHeightPx = navBarHeightPx
                updateLayoutHeightPx = updateHeightPx
                lastGradientHeight = -1
                invalidate()
            }
        }

        fun updateColors() {
            val palette = PureThemeManager.getActivePalette()
            isDarkTheme = palette?.isDark ?: Theme.isCurrentThemeDark()
            val bg = palette?.background ?: Theme.getColor(Theme.key_windowBackgroundGray)
            val opaqueBg = bg or 0xFF000000.toInt()
            if (scrimBaseColor != opaqueBg) {
                scrimBaseColor = opaqueBg
                lastGradientHeight = -1
            }
            val show = PureUiStyleHelper.isMinimalPill() && (targetTabs?.visibility == View.VISIBLE)
            val targetAlpha = (targetTabs?.alpha ?: 1f).coerceIn(0f, 1f)
            visibility = if (show && targetAlpha > 0f) View.VISIBLE else View.GONE
            alpha = if (show) targetAlpha else 0f
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            if (!PureUiStyleHelper.isMinimalPill()) return
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return

            // 1. Soft vertical bottom gradient scrim (0% -> ~92% of active PureTheme background)
            val scrimTotalHeight = navigationBarHeightPx + updateLayoutHeightPx + AndroidUtilities.dp(SCRIM_EXTRA_HEIGHT_DP)
            val scrimTop = (h - scrimTotalHeight).coerceAtLeast(0).toFloat()
            val scrimBottom = h.toFloat()
            val gradHeight = (scrimBottom - scrimTop).toInt()
            if (gradHeight > 0) {
                if (lastGradientHeight != gradHeight || lastGradientTop != scrimTop || lastGradientColor != scrimBaseColor) {
                    val c0 = ColorUtils.setAlphaComponent(scrimBaseColor, 0)
                    val c1 = ColorUtils.setAlphaComponent(scrimBaseColor, 0x3D) // ~24%
                    val c2 = ColorUtils.setAlphaComponent(scrimBaseColor, 0xA8) // ~66%
                    val c3 = ColorUtils.setAlphaComponent(scrimBaseColor, 0xEA) // ~92%
                    scrimPaint.shader = LinearGradient(
                        0f, scrimTop,
                        0f, scrimBottom,
                        intArrayOf(c0, c1, c2, c3),
                        floatArrayOf(0f, 0.36f, 0.70f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    lastGradientHeight = gradHeight
                    lastGradientTop = scrimTop
                    lastGradientColor = scrimBaseColor
                }
                canvas.drawRect(0f, scrimTop, w.toFloat(), scrimBottom, scrimPaint)
            }

            // 2. Soft diffused multi-layer shadow behind the floating dock capsule
            val wrapper = targetWrapper ?: return
            val tabs = targetTabs ?: return
            if (tabs.visibility != View.VISIBLE || tabs.width <= 0 || tabs.height <= 0) return

            val left = wrapper.x + tabs.x
            val top = wrapper.y + tabs.y
            val right = left + tabs.width
            val bottom = top + tabs.height
            capsuleRect.set(left, top, right, bottom)
            val radius = capsuleRect.height() / 2f

            // Layer passes: outer wide glow -> mid ambient -> lower directional -> tight contact
            if (isDarkTheme) {
                drawShadowLayer(canvas, radius, spreadDp = 12f, offsetYDp = 8f, alpha = 0x1A)
                drawShadowLayer(canvas, radius, spreadDp = 7f, offsetYDp = 5f, alpha = 0x22)
                drawShadowLayer(canvas, radius, spreadDp = 3.5f, offsetYDp = 3f, alpha = 0x2A)
                drawShadowLayer(canvas, radius, spreadDp = 1f, offsetYDp = 1.5f, alpha = 0x24)
            } else {
                drawShadowLayer(canvas, radius, spreadDp = 11f, offsetYDp = 7f, alpha = 0x0B)
                drawShadowLayer(canvas, radius, spreadDp = 6f, offsetYDp = 4.5f, alpha = 0x0E)
                drawShadowLayer(canvas, radius, spreadDp = 2.5f, offsetYDp = 2f, alpha = 0x10)
                drawShadowLayer(canvas, radius, spreadDp = 0.5f, offsetYDp = 1f, alpha = 0x0C)
            }
        }

        private fun drawShadowLayer(
            canvas: Canvas,
            baseRadius: Float,
            spreadDp: Float,
            offsetYDp: Float,
            alpha: Int
        ) {
            val spread = AndroidUtilities.dpf2(spreadDp)
            val offsetY = AndroidUtilities.dpf2(offsetYDp)
            tmpRect.set(
                capsuleRect.left - spread,
                capsuleRect.top - spread * 0.45f + offsetY,
                capsuleRect.right + spread,
                capsuleRect.bottom + spread * 0.65f + offsetY
            )
            shadowPaint.color = ColorUtils.setAlphaComponent(Color.BLACK, alpha)
            canvas.drawRoundRect(tmpRect, baseRadius + spread * 0.65f, baseRadius + spread * 0.65f, shadowPaint)
        }
    }
}
