package com.balgram.pure.badges

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.balgram.pure.ui.theme.PureThemeManager
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.ui.ActionBar.Theme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Branded vector badge drawable for balGram Pure.
 * Renders a soft radial glow (no ShadowLayer, hardware-accelerated & fast while scrolling)
 * behind a crisp rounded-octagon medallion with a dp-scaled contour stroke and tinted glyph.
 * Contrast adapts automatically across System, AMOLED, White, and Emerald themes.
 */
class BalgramBadgeDrawable(
    val type: BalgramBadgeManager.BadgeType,
    private val sizeDp: Float = DEFAULT_SIZE_DP,
    context: Context? = ApplicationLoader.applicationContext
) : Drawable() {

    private val sizePx: Int = AndroidUtilities.dp(sizeDp)
    private val inner: Drawable? = context?.let {
        ContextCompat.getDrawable(it, type.drawableRes)?.mutate()
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val medallionPath = Path()

    private var currentAlpha = 255
    private var cachedDrawSize = -1f
    private var cachedIsDark: Boolean? = null
    private var customColorFilter: ColorFilter? = null

    private var glowBaseAlpha = 255
    private var fillBaseAlpha = 255
    private var strokeBaseAlpha = 255

    override fun getIntrinsicWidth(): Int = sizePx
    override fun getIntrinsicHeight(): Int = sizePx

    private fun resolveIsDark(): Boolean =
        PureThemeManager.isDarkThemeOverride() ?: Theme.isCurrentThemeDark()

    private fun ensureGeometryAndTheme(drawSize: Float, isDark: Boolean) {
        if (cachedDrawSize == drawSize && cachedIsDark == isDark) return
        cachedDrawSize = drawSize
        cachedIsDark = isDark

        val glowRadius = drawSize * 0.50f
        val strokeWidth = (drawSize * 0.062f).coerceAtLeast(AndroidUtilities.dpf2(0.85f))
        val medallionRadius = (drawSize * 0.39f).coerceAtLeast(1f)

        buildRoundedOctagonPath(medallionPath, medallionRadius)
        strokePaint.strokeWidth = strokeWidth

        val baseColor = type.colorArgb
        if (isDark) {
            val glowCore = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(baseColor, Color.WHITE, 0.14f),
                0x66
            )
            val glowMid = ColorUtils.setAlphaComponent(baseColor, 0x26)
            glowPaint.shader = RadialGradient(
                0f, 0f, glowRadius.coerceAtLeast(1f),
                intArrayOf(glowCore, glowMid, 0),
                floatArrayOf(0f, 0.62f, 1f),
                Shader.TileMode.CLAMP
            )
            glowBaseAlpha = 255

            val fillColor = ColorUtils.blendARGB(0xFF0E1013.toInt(), baseColor, 0.24f)
            fillBaseAlpha = 0xEA
            fillPaint.color = ColorUtils.setAlphaComponent(fillColor, fillBaseAlpha)

            val strokeColor = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.28f)
            strokeBaseAlpha = 0xEE
            strokePaint.color = ColorUtils.setAlphaComponent(strokeColor, strokeBaseAlpha)

            val glyphTint = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.20f)
            inner?.colorFilter = customColorFilter ?: PorterDuffColorFilter(glyphTint, PorterDuff.Mode.SRC_IN)
        } else {
            val glowCore = ColorUtils.setAlphaComponent(
                ColorUtils.blendARGB(baseColor, Color.BLACK, 0.06f),
                0x4A
            )
            val glowMid = ColorUtils.setAlphaComponent(baseColor, 0x1A)
            glowPaint.shader = RadialGradient(
                0f, 0f, glowRadius.coerceAtLeast(1f),
                intArrayOf(glowCore, glowMid, 0),
                floatArrayOf(0f, 0.60f, 1f),
                Shader.TileMode.CLAMP
            )
            glowBaseAlpha = 255

            val fillColor = ColorUtils.blendARGB(Color.WHITE, baseColor, 0.14f)
            fillBaseAlpha = 0xF4
            fillPaint.color = ColorUtils.setAlphaComponent(fillColor, fillBaseAlpha)

            val strokeColor = ColorUtils.blendARGB(baseColor, Color.BLACK, 0.18f)
            strokeBaseAlpha = 0xF0
            strokePaint.color = ColorUtils.setAlphaComponent(strokeColor, strokeBaseAlpha)

            val glyphTint = ColorUtils.blendARGB(baseColor, Color.BLACK, 0.20f)
            inner?.colorFilter = customColorFilter ?: PorterDuffColorFilter(glyphTint, PorterDuff.Mode.SRC_IN)
        }
    }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val drawSize = if (b.width() > 0 && b.height() > 0) {
            minOf(b.width(), b.height()).toFloat().coerceAtMost(sizePx.toFloat())
        } else {
            sizePx.toFloat()
        }
        if (drawSize <= 0f) return

        val isDark = resolveIsDark()
        ensureGeometryAndTheme(drawSize, isDark)

        val alphaScale = currentAlpha / 255f
        glowPaint.alpha = (glowBaseAlpha * alphaScale).toInt().coerceIn(0, 255)
        fillPaint.alpha = (fillBaseAlpha * alphaScale).toInt().coerceIn(0, 255)
        strokePaint.alpha = (strokeBaseAlpha * alphaScale).toInt().coerceIn(0, 255)

        val glowRadius = drawSize * 0.50f
        canvas.save()
        canvas.translate(cx, cy)
        // 1. Soft role-colored radial halo
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)
        // 2. Medallion surface fill for readability on any theme
        canvas.drawPath(medallionPath, fillPaint)
        // 3. Crisp geometric contour stroke
        canvas.drawPath(medallionPath, strokePaint)
        canvas.restore()

        // 4. Inner role vector glyph
        val d = inner ?: return
        val innerHalf = (drawSize * 0.26f).toInt().coerceAtLeast(1)
        d.setBounds(
            (cx - innerHalf).toInt(),
            (cy - innerHalf).toInt(),
            (cx + innerHalf).toInt(),
            (cy + innerHalf).toInt()
        )
        d.alpha = currentAlpha
        d.draw(canvas)
    }

    override fun setAlpha(alpha: Int) {
        if (currentAlpha != alpha) {
            currentAlpha = alpha
            inner?.alpha = alpha
            invalidateSelf()
        }
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        customColorFilter = colorFilter
        cachedIsDark = null
        inner?.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

    companion object {
        const val DEFAULT_SIZE_DP = 17.5f
        const val DIALOG_SIZE_DP = 16.5f
        const val PROFILE_SIZE_DP = 19.5f

        /**
         * Builds a centered, subtly rounded regular octagon medallion path.
         * Smooth quadratic curves at vertices prevent harsh spikes at small dp sizes.
         */
        private fun buildRoundedOctagonPath(out: Path, radius: Float) {
            out.reset()
            val sides = 8
            val startAngle = -PI / 2.0 + PI / sides
            val vx = FloatArray(sides)
            val vy = FloatArray(sides)
            for (i in 0 until sides) {
                val angle = startAngle + (2.0 * PI * i) / sides
                vx[i] = (cos(angle) * radius).toFloat()
                vy[i] = (sin(angle) * radius).toFloat()
            }
            val cornerFactor = 0.24f
            for (i in 0 until sides) {
                val prev = (i + sides - 1) % sides
                val next = (i + 1) % sides
                val p1x = vx[i] + (vx[prev] - vx[i]) * cornerFactor
                val p1y = vy[i] + (vy[prev] - vy[i]) * cornerFactor
                val p2x = vx[i] + (vx[next] - vx[i]) * cornerFactor
                val p2y = vy[i] + (vy[next] - vy[i]) * cornerFactor
                if (i == 0) {
                    out.moveTo(p1x, p1y)
                } else {
                    out.lineTo(p1x, p1y)
                }
                out.quadTo(vx[i], vy[i], p2x, p2y)
            }
            out.close()
        }

        @JvmStatic
        fun getDialogBadgeSizePx(): Int = AndroidUtilities.dp(DIALOG_SIZE_DP)

        @JvmStatic
        @JvmOverloads
        fun create(
            type: BalgramBadgeManager.BadgeType,
            sizeDp: Float = DEFAULT_SIZE_DP,
            context: Context? = ApplicationLoader.applicationContext
        ): Drawable = BalgramBadgeDrawable(type, sizeDp, context)

        @JvmStatic
        fun drawDialogBadge(
            canvas: Canvas,
            type: BalgramBadgeManager.BadgeType,
            x: Float,
            centerY: Float
        ): Float {
            val sizePx = getDialogBadgeSizePx()
            val d = BalgramBadgeManager.getCachedDialogDrawable(type)
            val top = (centerY - sizePx / 2f).toInt()
            val left = x.toInt()
            d.setBounds(left, top, left + sizePx, top + sizePx)
            d.draw(canvas)
            return sizePx.toFloat()
        }
    }
}
