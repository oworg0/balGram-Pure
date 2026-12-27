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
import android.os.SystemClock
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.balgram.pure.ui.theme.PureThemeManager
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LiteMode
import org.telegram.messenger.SharedConfig
import org.telegram.ui.ActionBar.Theme
import java.lang.ref.WeakReference
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Branded vector badge drawable for balGram Pure.
 * Renders a soft radial glow (no ShadowLayer, hardware-accelerated & fast while scrolling),
 * subtle twinkling sparkle particles around the contour (static when animations/power-saver off),
 * and a crisp rounded-octagon medallion with a dp-scaled contour stroke and tinted glyph.
 * Contrast adapts automatically across System, AMOLED, White, and Emerald themes.
 */
class BalgramBadgeDrawable(
    val type: BalgramBadgeManager.BadgeType,
    private val sizeDp: Float = DEFAULT_SIZE_DP,
    context: Context? = ApplicationLoader.applicationContext
) : Drawable() {

    private val coreSizePx: Int = AndroidUtilities.dp(sizeDp)
    private val padPx: Int = AndroidUtilities.dp(PARTICLE_PADDING_DP)
    private val totalSizePx: Int = coreSizePx + padPx * 2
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
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val medallionPath = Path()
    private val starPath = Path()

    private val animTickRunnable = Runnable {
        lastScheduleMs = 0L
        invalidateSelf()
    }

    private var currentAlpha = 255
    private var cachedDrawSize = -1f
    private var cachedIsDark: Boolean? = null
    private var customColorFilter: ColorFilter? = null

    private var glowBaseAlpha = 255
    private var fillBaseAlpha = 255
    private var strokeBaseAlpha = 255
    private var particleColorMain = Color.WHITE
    private var particleColorGlint = Color.WHITE
    private var lastScheduleMs = 0L

    override fun getIntrinsicWidth(): Int = totalSizePx
    override fun getIntrinsicHeight(): Int = totalSizePx

    private fun resolveIsDark(): Boolean =
        PureThemeManager.isDarkThemeOverride() ?: Theme.isCurrentThemeDark()

    private fun ensureGeometryAndTheme(coreSize: Float, isDark: Boolean) {
        if (cachedDrawSize == coreSize && cachedIsDark == isDark) return
        cachedDrawSize = coreSize
        cachedIsDark = isDark

        val glowRadius = coreSize * 0.50f
        val strokeWidth = (coreSize * 0.062f).coerceAtLeast(AndroidUtilities.dpf2(0.85f))
        val medallionRadius = (coreSize * 0.39f).coerceAtLeast(1f)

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

            particleColorMain = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.32f)
            particleColorGlint = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.80f)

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

            particleColorMain = ColorUtils.blendARGB(baseColor, Color.BLACK, 0.08f)
            particleColorGlint = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.55f)

            val glyphTint = ColorUtils.blendARGB(baseColor, Color.BLACK, 0.20f)
            inner?.colorFilter = customColorFilter ?: PorterDuffColorFilter(glyphTint, PorterDuff.Mode.SRC_IN)
        }
    }

    private fun shouldAnimateParticles(): Boolean {
        return try {
            SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
        } catch (_: Throwable) {
            false
        }
    }

    private fun drawParticles(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, nowMs: Long) {
        val timeSec = if (animate) nowMs * 0.001 else 0.0
        for (i in 0 until PARTICLE_COUNT) {
            val wave = if (animate) {
                (0.5 + 0.5 * sin(timeSec * PARTICLE_SPEED[i] + PARTICLE_PHASE[i])).toFloat()
            } else {
                if (PARTICLE_IS_STAR[i]) 0.72f else 0.56f
            }
            val pAlpha = ((0.24f + 0.76f * wave) * alphaScale * 255f).toInt().coerceIn(0, 255)
            if (pAlpha <= 2) continue
            val pScale = if (animate) 0.65f + 0.48f * wave else 0.90f
            val dist = coreSize * PARTICLE_DIST_RATIO[i]
            val px = PARTICLE_COS[i] * dist
            val py = PARTICLE_SIN[i] * dist
            val r = (coreSize * PARTICLE_SIZE_RATIO[i] * pScale).coerceAtLeast(0.6f)

            val base = if (PARTICLE_USE_GLINT[i]) particleColorGlint else particleColorMain
            particlePaint.color = base
            particlePaint.alpha = pAlpha

            if (PARTICLE_IS_STAR[i]) {
                buildFourPointStarPath(starPath, px, py, r)
                canvas.drawPath(starPath, particlePaint)
            } else {
                canvas.drawCircle(px, py, r, particlePaint)
            }
        }
    }

    override fun draw(canvas: Canvas) {
        drawInternal(canvas, scheduleHost = null)
    }

    internal fun drawInternal(canvas: Canvas, scheduleHost: View?) {
        val b = bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()
        val boundMin = if (b.width() > 0 && b.height() > 0) minOf(b.width(), b.height()).toFloat() else totalSizePx.toFloat()
        if (boundMin <= 0f) return

        // Reserve particle padding around the medallion so sparkles never touch clipRect edges.
        val effectivePad = if (boundMin >= totalSizePx.toFloat() * 0.92f) {
            padPx.toFloat()
        } else {
            boundMin * (PARTICLE_PADDING_DP / (sizeDp + PARTICLE_PADDING_DP * 2f))
        }
        val coreSize = (boundMin - effectivePad * 2f).coerceAtLeast(1f).coerceAtMost(coreSizePx.toFloat())

        val isDark = resolveIsDark()
        ensureGeometryAndTheme(coreSize, isDark)

        val alphaScale = currentAlpha / 255f
        glowPaint.alpha = (glowBaseAlpha * alphaScale).toInt().coerceIn(0, 255)
        fillPaint.alpha = (fillBaseAlpha * alphaScale).toInt().coerceIn(0, 255)
        strokePaint.alpha = (strokeBaseAlpha * alphaScale).toInt().coerceIn(0, 255)

        val animate = shouldAnimateParticles()
        val nowMs = if (animate) SystemClock.uptimeMillis() else 0L

        val glowRadius = coreSize * 0.50f
        canvas.save()
        canvas.translate(cx, cy)
        // 1. Soft role-colored radial halo
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)
        // 2. Twinkling sparkle particles just outside the medallion contour
        drawParticles(canvas, coreSize, alphaScale, animate, nowMs)
        // 3. Medallion surface fill for readability on any theme
        canvas.drawPath(medallionPath, fillPaint)
        // 4. Crisp geometric contour stroke
        canvas.drawPath(medallionPath, strokePaint)
        canvas.restore()

        // 5. Inner role vector glyph
        val d = inner ?: return
        val innerHalf = (coreSize * 0.26f).toInt().coerceAtLeast(1)
        d.setBounds(
            (cx - innerHalf).toInt(),
            (cy - innerHalf).toInt(),
            (cx + innerHalf).toInt(),
            (cy + innerHalf).toInt()
        )
        d.alpha = currentAlpha
        d.draw(canvas)

        if (animate && currentAlpha > 0) {
            if (scheduleHost != null) {
                scheduleHostInvalidation(scheduleHost, nowMs)
            } else if (callback != null && (lastScheduleMs == 0L || nowMs - lastScheduleMs >= ANIM_FRAME_INTERVAL_MS)) {
                lastScheduleMs = nowMs
                unscheduleSelf(animTickRunnable)
                scheduleSelf(animTickRunnable, nowMs + ANIM_FRAME_INTERVAL_MS)
            }
        }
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
        const val PARTICLE_PADDING_DP = 2.5f

        private const val ANIM_FRAME_INTERVAL_MS = 50L
        private const val PARTICLE_COUNT = 5
        private const val HOST_CACHE_SIZE = 12

        // Precomputed particle geometry (zero allocations in draw())
        private val PARTICLE_ANGLES_RAD = doubleArrayOf(-0.82, 0.36, 2.52, -2.36, 1.56)
        private val PARTICLE_COS = FloatArray(PARTICLE_COUNT) { cos(PARTICLE_ANGLES_RAD[it]).toFloat() }
        private val PARTICLE_SIN = FloatArray(PARTICLE_COUNT) { sin(PARTICLE_ANGLES_RAD[it]).toFloat() }
        private val PARTICLE_DIST_RATIO = floatArrayOf(0.49f, 0.50f, 0.48f, 0.47f, 0.49f)
        private val PARTICLE_SIZE_RATIO = floatArrayOf(0.078f, 0.062f, 0.068f, 0.032f, 0.028f)
        private val PARTICLE_IS_STAR = booleanArrayOf(true, true, true, false, false)
        private val PARTICLE_USE_GLINT = booleanArrayOf(true, false, true, false, true)
        private val PARTICLE_PHASE = doubleArrayOf(0.0, 1.35, 2.80, 0.65, 4.10)
        private val PARTICLE_SPEED = doubleArrayOf(2.15, 1.65, 2.45, 1.90, 2.75)

        // Small fixed ring buffer to throttle DialogCell redraws without allocating in draw()
        private val hostRefs = arrayOfNulls<WeakReference<View>>(HOST_CACHE_SIZE)
        private val hostTimes = LongArray(HOST_CACHE_SIZE)
        private var hostWriteIdx = 0

        private fun scheduleHostInvalidation(host: View, nowMs: Long) {
            var matchIdx = -1
            for (i in 0 until HOST_CACHE_SIZE) {
                val ref = hostRefs[i]?.get()
                if (ref === host) {
                    matchIdx = i
                    break
                }
            }
            if (matchIdx >= 0) {
                if (nowMs - hostTimes[matchIdx] < ANIM_FRAME_INTERVAL_MS) return
                hostTimes[matchIdx] = nowMs
            } else {
                hostRefs[hostWriteIdx] = WeakReference(host)
                hostTimes[hostWriteIdx] = nowMs
                hostWriteIdx = (hostWriteIdx + 1) % HOST_CACHE_SIZE
            }
            host.postInvalidateDelayed(ANIM_FRAME_INTERVAL_MS)
        }

        /**
         * Builds a centered, subtly rounded regular octagon medallion path.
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

        /**
         * Builds a crisp 4-point sparkle star centered at (cx, cy) without allocating.
         */
        private fun buildFourPointStarPath(out: Path, cx: Float, cy: Float, radius: Float) {
            val inner = radius * 0.28f
            out.rewind()
            out.moveTo(cx, cy - radius)
            out.quadTo(cx + inner * 0.45f, cy - inner * 0.45f, cx + radius, cy)
            out.quadTo(cx + inner * 0.45f, cy + inner * 0.45f, cx, cy + radius)
            out.quadTo(cx - inner * 0.45f, cy + inner * 0.45f, cx - radius, cy)
            out.quadTo(cx - inner * 0.45f, cy - inner * 0.45f, cx, cy - radius)
            out.close()
        }

        @JvmStatic
        fun getDialogBadgeSizePx(): Int = AndroidUtilities.dp(DIALOG_SIZE_DP + PARTICLE_PADDING_DP * 2f)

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
        ): Float = drawDialogBadge(canvas, type, x, centerY, null)

        @JvmStatic
        fun drawDialogBadge(
            canvas: Canvas,
            type: BalgramBadgeManager.BadgeType,
            x: Float,
            centerY: Float,
            host: View?
        ): Float {
            val sizePx = getDialogBadgeSizePx()
            val d = BalgramBadgeManager.getCachedDialogDrawable(type)
            val top = (centerY - sizePx / 2f).toInt()
            val left = x.toInt()
            d.setBounds(left, top, left + sizePx, top + sizePx)
            if (d is BalgramBadgeDrawable) {
                d.drawInternal(canvas, host)
            } else {
                d.draw(canvas)
            }
            return sizePx.toFloat()
        }
    }
}
