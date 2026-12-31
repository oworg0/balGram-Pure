package com.balgram.pure.media

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.RoundVideoFlashColor
import com.balgram.pure.i18n.BalgramLocale
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.Components.LayoutHelper

/**
 * Rich, high-saturation front-camera screen flash overlay for round video recording
 * (InstantCameraView2), with:
 * - Dense full-screen opaque color fill leaving a clean circular cutout for the camera preview
 * - Maximum screen brightness (1.0f) with guaranteed restoration on stop/cancel/back-camera
 * - Compact floating pill toolbar on the recording screen (front camera only) to toggle flash
 *   on/off and switch colors live without interrupting recording.
 */
object RoundVideoScreenFlashHelper {

    @JvmStatic
    fun attach(hostView: ViewGroup): Controller {
        val controller = Controller(hostView)
        controller.attachOverlay()
        return controller
    }

    @JvmStatic
    fun isAutoFlashEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isRoundVideoFlashEnabled()

    @JvmStatic
    fun resolveColor(color: RoundVideoFlashColor = BalgramConfig.getRoundVideoFlashColor()): Int =
        color.colorArgb or 0xFF000000.toInt()

    @JvmStatic
    fun resolveEffectiveColor(): Int =
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.getRoundVideoFlashEffectiveColor() or 0xFF000000.toInt()
        } else {
            Color.WHITE
        }

    class Controller internal constructor(private val hostView: ViewGroup) {
        private val overlayView = ScreenFlashOverlayView(hostView.context).apply {
            visibility = View.GONE
            alpha = 0f
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        private val controlsPill = LinearLayout(hostView.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            alpha = 0f
            background = GradientDrawable().apply {
                setColor(0xB8111114.toInt())
                cornerRadius = AndroidUtilities.dpf2(22f)
            }
            setPadding(
                AndroidUtilities.dp(8f),
                AndroidUtilities.dp(6f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(6f)
            )
            isClickable = true
            isFocusable = false
            elevation = AndroidUtilities.dpf2(8f)
        }

        private val flashToggleBtn = ImageView(hostView.context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(AndroidUtilities.dp(6f), AndroidUtilities.dp(6f), AndroidUtilities.dp(6f), AndroidUtilities.dp(6f))
            contentDescription = BalgramLocale.tr("Экранная вспышка", "Screen flash")
        }

        private val dotsContainer = LinearLayout(hostView.context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        private var manualFlashActive = false
        private var sessionFlashOverride: Boolean? = null
        private var active = false
        private var brightnessSaved = false
        private var savedBrightness: Float = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        private var lastActivity: Activity? = null
        private var lastIsRecording: Boolean = false
        private var lastIsFrontCamera: Boolean = false

        init {
            controlsPill.addView(
                flashToggleBtn,
                LinearLayout.LayoutParams(AndroidUtilities.dp(30f), AndroidUtilities.dp(30f)).apply {
                    rightMargin = AndroidUtilities.dp(6f)
                }
            )
            controlsPill.addView(
                View(hostView.context).apply {
                    setBackgroundColor(0x3DFFFFFF)
                },
                LinearLayout.LayoutParams(AndroidUtilities.dp(1f), AndroidUtilities.dp(18f)).apply {
                    rightMargin = AndroidUtilities.dp(7f)
                }
            )
            controlsPill.addView(
                dotsContainer,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )

            flashToggleBtn.setOnClickListener {
                val next = !active
                sessionFlashOverride = next
                if (next) {
                    turnOn(lastActivity)
                } else {
                    turnOff(lastActivity)
                }
                refreshControlsUi()
            }
            refreshControlsUi()
        }

        internal fun attachOverlay() {
            if (overlayView.parent == null) {
                hostView.addView(
                    overlayView,
                    0,
                    LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat())
                )
            }
            if (controlsPill.parent == null) {
                val topMarginDp = (AndroidUtilities.statusBarHeight / AndroidUtilities.density) + 14f
                hostView.addView(
                    controlsPill,
                    LayoutHelper.createFrame(
                        LayoutHelper.WRAP_CONTENT,
                        42f,
                        Gravity.TOP or Gravity.CENTER_HORIZONTAL,
                        0f,
                        topMarginDp,
                        0f,
                        0f
                    )
                )
            }
        }

        fun bringControlsToFront() {
            try {
                controlsPill.bringToFront()
            } catch (_: Throwable) {
            }
        }

        fun setManualScreenFlash(
            enabled: Boolean,
            isRecording: Boolean,
            isFrontCamera: Boolean,
            activity: Activity?
        ) {
            manualFlashActive = enabled
            sessionFlashOverride = null
            sync(isRecording = isRecording, isFrontCamera = isFrontCamera, activity = activity)
        }

        fun sync(
            isRecording: Boolean,
            isFrontCamera: Boolean,
            activity: Activity?
        ) {
            sync(isRecording, isFrontCamera, isPreviewing = false, activity = activity)
        }

        fun sync(
            isRecording: Boolean,
            isFrontCamera: Boolean,
            isPreviewing: Boolean,
            activity: Activity?
        ) {
            lastActivity = activity
            lastIsRecording = isRecording
            lastIsFrontCamera = isFrontCamera

            val showControls = isFrontCamera && !isPreviewing
            setControlsVisible(showControls)

            if (!isFrontCamera || isPreviewing) {
                sessionFlashOverride = null
                turnOff(activity)
                return
            }

            val override = sessionFlashOverride
            val shouldShow = when {
                override != null -> override
                isRecording && isAutoFlashEnabled() -> true
                manualFlashActive -> true
                else -> false
            }

            if (shouldShow) {
                turnOn(activity)
            } else {
                turnOff(activity)
            }
            refreshControlsUi()
        }

        fun forceOff(activity: Activity?) {
            manualFlashActive = false
            sessionFlashOverride = null
            lastIsRecording = false
            setControlsVisible(false)
            turnOff(activity ?: lastActivity)
        }

        fun isActive(): Boolean = active

        private fun setControlsVisible(visible: Boolean) {
            if (visible) {
                refreshControlsUi()
                if (controlsPill.visibility != View.VISIBLE) {
                    controlsPill.visibility = View.VISIBLE
                    controlsPill.bringToFront()
                    controlsPill.animate().cancel()
                    controlsPill.animate().alpha(1f).setDuration(150L).start()
                }
            } else {
                controlsPill.animate().cancel()
                controlsPill.alpha = 0f
                controlsPill.visibility = View.GONE
            }
        }

        private fun refreshControlsUi() {
            val effectiveColor = resolveEffectiveColor()
            flashToggleBtn.setImageResource(if (active) R.drawable.flash_on else R.drawable.flash_off)
            flashToggleBtn.setColorFilter(if (active) effectiveColor else 0xCCFFFFFF.toInt())
            flashToggleBtn.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (active) ColorUtils.setAlphaComponent(effectiveColor, 0x36) else 0x1AFFFFFF)
            }

            dotsContainer.removeAllViews()
            val useCustom = BalgramConfig.isInitialized() && BalgramConfig.isRoundVideoFlashUseCustom()
            val activePreset = if (BalgramConfig.isInitialized()) BalgramConfig.getRoundVideoFlashColor() else RoundVideoFlashColor.WHITE
            val ctx = hostView.context

            for (preset in RoundVideoFlashColor.values()) {
                val selected = !useCustom && preset == activePreset
                val c = resolveColor(preset)
                val dot = createDotView(ctx, c, selected) {
                    BalgramConfig.setRoundVideoFlashColor(preset)
                    if (active) {
                        overlayView.setFlashColor(c)
                    } else if (lastIsFrontCamera) {
                        sessionFlashOverride = true
                        turnOn(lastActivity)
                    }
                    refreshControlsUi()
                }
                dotsContainer.addView(dot)
            }

            if (BalgramConfig.isInitialized() && BalgramConfig.isRoundVideoFlashUseCustom()) {
                val customColor = BalgramConfig.getRoundVideoFlashCustomColor() or 0xFF000000.toInt()
                val customDot = createDotView(ctx, customColor, true) {
                    if (active) {
                        overlayView.setFlashColor(customColor)
                    } else if (lastIsFrontCamera) {
                        sessionFlashOverride = true
                        turnOn(lastActivity)
                    }
                    refreshControlsUi()
                }
                dotsContainer.addView(customDot)
            }
        }

        private fun createDotView(
            context: Context,
            color: Int,
            selected: Boolean,
            onClick: () -> Unit
        ): View {
            val size = AndroidUtilities.dp(24f)
            val holder = FrameLayout(context).apply {
                setOnClickListener { onClick() }
                layoutParams = LinearLayout.LayoutParams(size, size).apply {
                    rightMargin = AndroidUtilities.dp(4f)
                }
            }
            val dot = View(context).apply {
                val r = AndroidUtilities.dp(if (selected) 10f else 8f).toFloat()
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(color)
                    setStroke(
                        AndroidUtilities.dp(if (selected) 2f else 1f),
                        if (selected) Color.WHITE else 0x55000000
                    )
                    cornerRadius = r
                }
            }
            val dotDp = if (selected) 20 else 16
            holder.addView(dot, FrameLayout.LayoutParams(AndroidUtilities.dp(dotDp.toFloat()), AndroidUtilities.dp(dotDp.toFloat()), Gravity.CENTER))
            return holder
        }

        private fun turnOn(activity: Activity?) {
            val color = resolveEffectiveColor()
            overlayView.setFlashColor(color)
            if (!active) {
                active = true
                overlayView.animate().cancel()
                overlayView.visibility = View.VISIBLE
                overlayView.animate().alpha(1f).setDuration(140L).start()
            } else if (overlayView.visibility != View.VISIBLE) {
                overlayView.visibility = View.VISIBLE
                overlayView.alpha = 1f
            }
            applyMaxBrightness(activity)
        }

        private fun turnOff(activity: Activity?) {
            overlayView.animate().cancel()
            overlayView.alpha = 0f
            overlayView.visibility = View.GONE
            active = false
            restoreBrightness(activity)
        }

        private fun applyMaxBrightness(activity: Activity?) {
            val window = activity?.window ?: return
            try {
                val attrs = window.attributes
                if (!brightnessSaved) {
                    savedBrightness = attrs.screenBrightness
                    brightnessSaved = true
                }
                if (attrs.screenBrightness != 1.0f) {
                    attrs.screenBrightness = 1.0f
                    window.attributes = attrs
                }
            } catch (_: Throwable) {
            }
        }

        private fun restoreBrightness(activity: Activity?) {
            if (!brightnessSaved) return
            val target = if (savedBrightness.isNaN()) {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            } else {
                savedBrightness
            }
            brightnessSaved = false
            savedBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            val window = activity?.window ?: return
            try {
                val attrs = window.attributes
                if (attrs.screenBrightness != target) {
                    attrs.screenBrightness = target
                    window.attributes = attrs
                }
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Dense, saturated opaque ring-light surface surrounding a clean cutout window for
     * the circular camera preview so the user's face receives rich colored light at 1.0f brightness.
     */
    private class ScreenFlashOverlayView(context: Context) : View(context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
        private val ringPath = Path().apply { fillType = Path.FillType.EVEN_ODD }
        private var flashColor: Int = Color.WHITE
        private var cachedW: Int = 0
        private var cachedH: Int = 0
        private var cachedColor: Int = 0

        fun setFlashColor(color: Int) {
            val opaque = color or 0xFF000000.toInt()
            if (flashColor == opaque) return
            flashColor = opaque
            cachedColor = 0
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return

            val cx = w * 0.5f
            val cy = h * 0.5f
            val cutoutRadius = ((AndroidUtilities.roundPlayingMessageSize * 0.5f) - AndroidUtilities.dpf2(10f))
                .coerceAtLeast(minOf(w, h) * 0.22f)

            if (cachedW != w || cachedH != h || cachedColor != flashColor) {
                cachedW = w
                cachedH = h
                cachedColor = flashColor
                ringPath.reset()
                ringPath.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
                ringPath.addCircle(cx, cy, cutoutRadius, Path.Direction.CW)

                val outerR = maxOf(w, h) * 0.78f
                val richEdge = ColorUtils.blendARGB(flashColor, Color.WHITE, 0.06f)
                glowPaint.shader = RadialGradient(
                    cx, cy, outerR,
                    intArrayOf(
                        ColorUtils.setAlphaComponent(flashColor, 0xFF),
                        ColorUtils.setAlphaComponent(flashColor, 0xFF),
                        ColorUtils.setAlphaComponent(richEdge, 0xFF)
                    ),
                    floatArrayOf(0.0f, 0.55f, 1.0f),
                    Shader.TileMode.CLAMP
                )
            }

            // Clip to outside the camera preview circle so the screen fills densely with vivid color
            canvas.save()
            canvas.clipPath(ringPath)
            fillPaint.color = flashColor or 0xFF000000.toInt()
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), fillPaint)
            canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), glowPaint)
            canvas.restore()
        }
    }
}
