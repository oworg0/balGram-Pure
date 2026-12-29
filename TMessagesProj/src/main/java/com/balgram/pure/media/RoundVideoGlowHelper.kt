package com.balgram.pure.media

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.os.SystemClock
import android.view.View
import androidx.core.graphics.ColorUtils
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.RoundVideoGlowMode
import com.balgram.pure.ui.theme.PureThemeManager
import org.telegram.messenger.AndroidUtilities

/**
 * 60/120fps GPU-friendly outer glow renderer for round video messages (ChatMessageCell)
 * and the live recording preview (RoundVideoProgressView).
 * Uses cached RadialGradient / SweepGradient shaders with a reused Matrix — zero BlurMaskFilter
 * and zero per-frame object allocations.
 */
object RoundVideoGlowHelper {

    private val RAINBOW_COLORS = intArrayOf(
        0xFFFF4D6D.toInt(),
        0xFFFFBE0B.toInt(),
        0xFF10B981.toInt(),
        0xFF06B6D4.toInt(),
        0xFF6366F1.toInt(),
        0xFFEC4899.toInt(),
        0xFFFF4D6D.toInt()
    )

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rainbowRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val shaderMatrix = Matrix()

    private var cachedSolidColor: Int = 0
    private var cachedSolidGradient: RadialGradient? = null

    private var cachedRainbowStrokeGradient: SweepGradient? = null
    private var cachedRainbowOuterGradient: SweepGradient? = null
    private var cachedRainbowMask: RadialGradient? = null

    private const val GLOW_EXPAND_DP = 13f
    private const val RAINBOW_PERIOD_MS = 4500L

    @JvmStatic
    fun isEnabled(): Boolean = BalgramConfig.isInitialized() && BalgramConfig.isRoundVideoGlowEnabled()

    @JvmStatic
    fun resolveBaseColor(mode: RoundVideoGlowMode = BalgramConfig.getRoundVideoGlowColorMode()): Int {
        return when (mode) {
            RoundVideoGlowMode.ACCENT -> PureThemeManager.getEffectiveAccentColor() or 0xFF000000.toInt()
            RoundVideoGlowMode.CUSTOM -> BalgramConfig.getRoundVideoGlowCustomColor() or 0xFF000000.toInt()
            RoundVideoGlowMode.RAINBOW -> 0xFF10B981.toInt()
            else -> mode.presetColor or 0xFF000000.toInt()
        }
    }

    private fun getSolidShader(color: Int): RadialGradient {
        val existing = cachedSolidGradient
        if (existing != null && cachedSolidColor == color) return existing
        // Normalized unit circle (center 0,0 radius 1); scaled per draw call via Matrix.
        val cEdge = ColorUtils.setAlphaComponent(color, 175)
        val cMid = ColorUtils.setAlphaComponent(color, 90)
        val cFar = ColorUtils.setAlphaComponent(color, 26)
        val grad = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(cEdge, cEdge, cMid, cFar, Color.TRANSPARENT),
            floatArrayOf(0f, 0.84f, 0.90f, 0.955f, 1f),
            Shader.TileMode.CLAMP
        )
        cachedSolidColor = color
        cachedSolidGradient = grad
        return grad
    }

    private fun ensureRainbowShaders() {
        if (cachedRainbowStrokeGradient == null) {
            cachedRainbowStrokeGradient = SweepGradient(0f, 0f, RAINBOW_COLORS, null)
        }
        if (cachedRainbowOuterGradient == null) {
            val softColors = IntArray(RAINBOW_COLORS.size) { i ->
                ColorUtils.setAlphaComponent(RAINBOW_COLORS[i], 96)
            }
            cachedRainbowOuterGradient = SweepGradient(0f, 0f, softColors, null)
        }
    }

    /**
     * Draws the soft outer neon glow around a circle at (cx, cy) with [innerRadiusPx].
     * Safe to invoke inside onDraw / dispatchDraw on the UI thread.
     *
     * @param hostView optional view to invalidate smoothly when RAINBOW mode is animating.
     * @param alphaFactor 0..1 fade factor (e.g. `1f - transcriptionProgress`).
     */
    @JvmStatic
    @JvmOverloads
    fun drawGlow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        innerRadiusPx: Float,
        alphaFactor: Float = 1f,
        hostView: View? = null,
        forceShow: Boolean = false,
        overrideMode: RoundVideoGlowMode? = null,
        overrideCustomColor: Int? = null
    ) {
        if ((!forceShow && !isEnabled()) || innerRadiusPx <= 1f || alphaFactor <= 0.01f) return

        val mode = overrideMode ?: BalgramConfig.getRoundVideoGlowColorMode()
        val expand = AndroidUtilities.dpf2(GLOW_EXPAND_DP)
        val outerRadius = innerRadiusPx + expand
        val clampedAlpha = alphaFactor.coerceIn(0f, 1f)

        if (mode == RoundVideoGlowMode.RAINBOW) {
            ensureRainbowShaders()
            val angle = ((SystemClock.uptimeMillis() % RAINBOW_PERIOD_MS).toFloat() / RAINBOW_PERIOD_MS.toFloat()) * 360f

            // Layer 1: Wide soft halo
            val outerShader = cachedRainbowOuterGradient ?: return
            shaderMatrix.reset()
            shaderMatrix.setRotate(angle, 0f, 0f)
            shaderMatrix.postTranslate(cx, cy)
            outerShader.setLocalMatrix(shaderMatrix)
            rainbowRingPaint.shader = outerShader
            rainbowRingPaint.strokeWidth = expand * 1.15f
            rainbowRingPaint.alpha = (115 * clampedAlpha).toInt()
            canvas.drawCircle(cx, cy, innerRadiusPx + expand * 0.42f, rainbowRingPaint)

            // Layer 2: Crisp glowing mid ring
            val midShader = cachedRainbowStrokeGradient ?: return
            midShader.setLocalMatrix(shaderMatrix)
            rainbowRingPaint.shader = midShader
            rainbowRingPaint.strokeWidth = AndroidUtilities.dpf2(4.2f)
            rainbowRingPaint.alpha = (195 * clampedAlpha).toInt()
            canvas.drawCircle(cx, cy, innerRadiusPx + AndroidUtilities.dpf2(1.4f), rainbowRingPaint)

            // Layer 3: Subtle bright rim right at the video edge
            rainbowRingPaint.strokeWidth = AndroidUtilities.dpf2(1.8f)
            rainbowRingPaint.alpha = (235 * clampedAlpha).toInt()
            canvas.drawCircle(cx, cy, innerRadiusPx + AndroidUtilities.dpf2(0.5f), rainbowRingPaint)

            hostView?.postInvalidateOnAnimation()
        } else {
            val baseColor = if (mode == RoundVideoGlowMode.CUSTOM && overrideCustomColor != null) {
                overrideCustomColor or 0xFF000000.toInt()
            } else {
                resolveBaseColor(mode)
            }
            val shader = getSolidShader(baseColor)
            shaderMatrix.reset()
            shaderMatrix.setScale(outerRadius, outerRadius)
            shaderMatrix.postTranslate(cx, cy)
            shader.setLocalMatrix(shaderMatrix)
            glowPaint.shader = shader
            glowPaint.alpha = (255 * clampedAlpha).toInt()
            canvas.drawCircle(cx, cy, outerRadius, glowPaint)
        }
    }
}
