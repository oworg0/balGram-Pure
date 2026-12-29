package com.balgram.pure.badges

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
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
 * Supports 7 particle modes (0 = standard clean halo, 1..3 = supporter tier, 4..6 = donor/dev tier):
 * - 0: Standard (soft radial halo, no extra particles)
 * - 1: Sparkles (twinkling 4-point stars around the medallion)
 * - 2: Orbit (two glowing beads rotating smoothly on orbit with soft trails)
 * - 3: Pulse (breathing aura halo in role color)
 * - 4: Shards (floating micro diamond facets with shimmer)
 * - 5: Comet (luminous sweeping trail arc around the medallion contour)
 * - 6: Aurora (iridescent rotating holographic glow with micro sparkles)
 */
class BalgramBadgeDrawable(
    val type: BalgramBadgeManager.BadgeType,
    private val sizeDp: Float = DEFAULT_SIZE_DP,
    context: Context? = ApplicationLoader.applicationContext,
    val particleStyle: Int = PARTICLE_NONE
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
    private val fxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val auroraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        isDither = true
    }
    private val medallionPath = Path()
    private val tempPath = Path()
    private val arcRect = RectF()
    private val fxMatrix = Matrix()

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
    private var auroraShader: SweepGradient? = null
    private var lastScheduleMs = 0L

    private val clampedParticle: Int = particleStyle.coerceIn(PARTICLE_NONE, PARTICLE_AURORA)

    override fun getIntrinsicWidth(): Int = totalSizePx
    override fun getIntrinsicHeight(): Int = totalSizePx

    private fun resolveIsDark(): Boolean =
        PureThemeManager.isDarkThemeOverride() ?: Theme.isCurrentThemeDark()

    private fun ensureGeometryAndTheme(coreSize: Float, isDark: Boolean) {
        if (cachedDrawSize == coreSize && cachedIsDark == isDark) return
        cachedDrawSize = coreSize
        cachedIsDark = isDark

        val glowRadius = coreSize * 0.52f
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

            particleColorMain = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.34f)
            particleColorGlint = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.84f)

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
            particleColorGlint = ColorUtils.blendARGB(baseColor, Color.WHITE, 0.60f)

            val glyphTint = ColorUtils.blendARGB(baseColor, Color.BLACK, 0.20f)
            inner?.colorFilter = customColorFilter ?: PorterDuffColorFilter(glyphTint, PorterDuff.Mode.SRC_IN)
        }

        if (clampedParticle == PARTICLE_AURORA) {
            val c1 = ColorUtils.setAlphaComponent(baseColor, if (isDark) 0x99 else 0x6E)
            val c2 = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(baseColor, 0xFF38BDF8.toInt(), 0.6f), if (isDark) 0x90 else 0x66)
            val c3 = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(baseColor, 0xFFA855F7.toInt(), 0.55f), if (isDark) 0x88 else 0x62)
            val c4 = ColorUtils.setAlphaComponent(ColorUtils.blendARGB(baseColor, 0xFF10B981.toInt(), 0.5f), if (isDark) 0x8A else 0x64)
            auroraShader = SweepGradient(
                0f, 0f,
                intArrayOf(c1, c2, c3, c4, c1),
                floatArrayOf(0f, 0.25f, 0.55f, 0.80f, 1f)
            )
            auroraPaint.shader = auroraShader
        } else {
            auroraShader = null
            auroraPaint.shader = null
        }
    }

    private fun shouldAnimateParticles(): Boolean {
        if (clampedParticle == PARTICLE_NONE) return false
        return try {
            SharedConfig.animationsEnabled() && !LiteMode.isPowerSaverApplied()
        } catch (_: Throwable) {
            false
        }
    }

    private fun drawSparkles(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, timeSec: Double) {
        for (i in 0 until SPARKLE_COUNT) {
            val wave = if (animate) {
                (0.5 + 0.5 * sin(timeSec * SPARKLE_SPEED[i] + SPARKLE_PHASE[i])).toFloat()
            } else {
                if (SPARKLE_IS_STAR[i]) 0.78f else 0.58f
            }
            val pAlpha = ((0.24f + 0.76f * wave) * alphaScale * 255f).toInt().coerceIn(0, 255)
            if (pAlpha <= 2) continue
            val pScale = if (animate) 0.65f + 0.52f * wave else 0.92f
            val dist = coreSize * SPARKLE_DIST_RATIO[i]
            val px = SPARKLE_COS[i] * dist
            val py = SPARKLE_SIN[i] * dist
            val r = (coreSize * SPARKLE_SIZE_RATIO[i] * pScale).coerceAtLeast(0.65f)
            particlePaint.color = if (SPARKLE_USE_GLINT[i]) particleColorGlint else particleColorMain
            particlePaint.alpha = pAlpha
            if (SPARKLE_IS_STAR[i]) {
                buildFourPointStarPath(tempPath, px, py, r)
                canvas.drawPath(tempPath, particlePaint)
            } else {
                canvas.drawCircle(px, py, r, particlePaint)
            }
        }
    }

    private fun drawOrbit(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, timeSec: Double) {
        val orbitR = coreSize * 0.495f
        val baseAngle = if (animate) timeSec * 2.25 else -0.7
        val beadR = (coreSize * 0.064f).coerceAtLeast(1.0f)
        for (b in 0 until 2) {
            val headAngle = baseAngle + b * PI
            val tailColor = if (b == 0) particleColorMain else particleColorGlint
            for (t in 3 downTo 1) {
                val ta = headAngle - t * 0.24
                val tx = (cos(ta) * orbitR).toFloat()
                val ty = (sin(ta) * orbitR).toFloat()
                val alpha = ((0.55f - t * 0.14f) * alphaScale * 255f).toInt().coerceIn(0, 255)
                particlePaint.color = tailColor
                particlePaint.alpha = alpha
                canvas.drawCircle(tx, ty, beadR * (1f - t * 0.20f), particlePaint)
            }
            val hx = (cos(headAngle) * orbitR).toFloat()
            val hy = (sin(headAngle) * orbitR).toFloat()
            particlePaint.color = particleColorGlint
            particlePaint.alpha = (250 * alphaScale).toInt().coerceIn(0, 255)
            canvas.drawCircle(hx, hy, beadR, particlePaint)
        }
    }

    private fun drawPulse(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, timeSec: Double) {
        val phase = if (animate) (timeSec * 0.72) % 1.0 else 0.45
        val p1 = phase.toFloat()
        val p2 = ((phase + 0.5) % 1.0).toFloat()

        val r1 = coreSize * (0.39f + 0.19f * p1)
        val a1 = ((1f - p1) * 0.68f * alphaScale * 255f).toInt().coerceIn(0, 255)
        if (a1 > 2) {
            fxStrokePaint.color = particleColorMain
            fxStrokePaint.strokeWidth = (coreSize * 0.055f * (1f - p1 * 0.4f)).coerceAtLeast(0.8f)
            fxStrokePaint.alpha = a1
            canvas.drawCircle(0f, 0f, r1, fxStrokePaint)
        }

        val r2 = coreSize * (0.39f + 0.19f * p2)
        val a2 = ((1f - p2) * 0.55f * alphaScale * 255f).toInt().coerceIn(0, 255)
        if (a2 > 2) {
            fxStrokePaint.color = particleColorGlint
            fxStrokePaint.strokeWidth = (coreSize * 0.040f * (1f - p2 * 0.4f)).coerceAtLeast(0.7f)
            fxStrokePaint.alpha = a2
            canvas.drawCircle(0f, 0f, r2, fxStrokePaint)
        }
    }

    private fun drawShards(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, timeSec: Double) {
        for (i in 0 until SHARD_COUNT) {
            val bob = if (animate) sin(timeSec * SHARD_SPEED[i] + SHARD_PHASE[i]).toFloat() else 0f
            val shimmer = if (animate) (0.5 + 0.5 * sin(timeSec * SHARD_SPEED[i] * 1.4 + SHARD_PHASE[i])).toFloat() else 0.72f
            val dist = coreSize * (SHARD_DIST[i] + bob * 0.032f)
            val ang = SHARD_ANGLES[i] + if (animate) timeSec * 0.25 else 0.0
            val sx = (cos(ang) * dist).toFloat()
            val sy = (sin(ang) * dist).toFloat()
            val r = (coreSize * SHARD_SIZE[i] * (0.78f + 0.34f * shimmer)).coerceAtLeast(0.9f)
            val rotDeg = (SHARD_PHASE[i] * 57.3 + if (animate) timeSec * 40.0 * (if (i % 2 == 0) 1.0 else -1.0) else 0.0).toFloat()

            canvas.save()
            canvas.translate(sx, sy)
            canvas.rotate(rotDeg)
            buildDiamondShardPath(tempPath, r)
            particlePaint.color = if (i % 2 == 0) particleColorGlint else particleColorMain
            particlePaint.alpha = ((0.35f + 0.65f * shimmer) * alphaScale * 255f).toInt().coerceIn(0, 255)
            canvas.drawPath(tempPath, particlePaint)
            canvas.restore()
        }
    }

    private fun drawComet(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, timeSec: Double) {
        val r = coreSize * 0.475f
        arcRect.set(-r, -r, r, r)
        val headDeg = if (animate) ((timeSec * 145.0) % 360.0).toFloat() else 305f
        val strokeW = (coreSize * 0.068f).coerceAtLeast(1.0f)

        val segments = 5
        for (s in 0 until segments) {
            val frac = 1f - s / segments.toFloat()
            val sweep = 20f
            val start = headDeg - (s + 1) * sweep
            fxStrokePaint.color = if (s <= 1) particleColorGlint else particleColorMain
            fxStrokePaint.strokeWidth = strokeW * (0.35f + 0.65f * frac)
            fxStrokePaint.alpha = (frac * frac * 225f * alphaScale).toInt().coerceIn(0, 255)
            canvas.drawArc(arcRect, start, sweep + 2f, false, fxStrokePaint)
        }
        val rad = Math.toRadians(headDeg.toDouble())
        val hx = (cos(rad) * r).toFloat()
        val hy = (sin(rad) * r).toFloat()
        particlePaint.color = particleColorGlint
        particlePaint.alpha = (255 * alphaScale).toInt().coerceIn(0, 255)
        canvas.drawCircle(hx, hy, strokeW * 0.92f, particlePaint)
    }

    private fun drawAurora(canvas: Canvas, coreSize: Float, alphaScale: Float, animate: Boolean, timeSec: Double) {
        val shader = auroraShader
        if (shader != null) {
            val angleDeg = if (animate) ((timeSec * 68.0) % 360.0).toFloat() else 35f
            fxMatrix.setRotate(angleDeg)
            shader.setLocalMatrix(fxMatrix)
            auroraPaint.alpha = (180 * alphaScale).toInt().coerceIn(0, 255)
            canvas.drawCircle(0f, 0f, coreSize * 0.56f, auroraPaint)
        }
        // Subtle micro sparkles layered on top of aurora halo
        for (i in 0 until 4) {
            val wave = if (animate) (0.5 + 0.5 * sin(timeSec * (2.0 + i * 0.45) + i * 1.6)).toFloat() else 0.7f
            val ang = i * (PI / 2.0) + 0.42 + if (animate) timeSec * 0.35 else 0.0
            val dist = coreSize * 0.50f
            val px = (cos(ang) * dist).toFloat()
            val py = (sin(ang) * dist).toFloat()
            val r = (coreSize * (0.048f + 0.030f * wave)).coerceAtLeast(0.6f)
            particlePaint.color = particleColorGlint
            particlePaint.alpha = ((0.30f + 0.70f * wave) * alphaScale * 255f).toInt().coerceIn(0, 255)
            buildFourPointStarPath(tempPath, px, py, r)
            canvas.drawPath(tempPath, particlePaint)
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
        val timeSec = if (animate) nowMs * 0.001 else 0.0

        val glowRadius = coreSize * 0.52f
        canvas.save()
        canvas.translate(cx, cy)

        // 1. Soft base radial halo
        canvas.drawCircle(0f, 0f, glowRadius, glowPaint)

        // 2. Under-medallion effects (Aurora / Pulse)
        when (clampedParticle) {
            PARTICLE_PULSE -> drawPulse(canvas, coreSize, alphaScale, animate, timeSec)
            PARTICLE_AURORA -> drawAurora(canvas, coreSize, alphaScale, animate, timeSec)
        }

        // 3. Medallion fill & contour
        canvas.drawPath(medallionPath, fillPaint)
        canvas.drawPath(medallionPath, strokePaint)

        // 4. Around-contour effects (Sparkles / Orbit / Shards / Comet)
        when (clampedParticle) {
            PARTICLE_SPARKLES -> drawSparkles(canvas, coreSize, alphaScale, animate, timeSec)
            PARTICLE_ORBIT -> drawOrbit(canvas, coreSize, alphaScale, animate, timeSec)
            PARTICLE_SHARDS -> drawShards(canvas, coreSize, alphaScale, animate, timeSec)
            PARTICLE_COMET -> drawComet(canvas, coreSize, alphaScale, animate, timeSec)
        }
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

        if (animate && currentAlpha > 0 && isVisible) {
            if (scheduleHost != null) {
                scheduleHostInvalidation(scheduleHost, nowMs)
            } else if (callback != null && (lastScheduleMs == 0L || nowMs - lastScheduleMs >= ANIM_FRAME_INTERVAL_MS)) {
                lastScheduleMs = nowMs
                unscheduleSelf(animTickRunnable)
                scheduleSelf(animTickRunnable, nowMs + ANIM_FRAME_INTERVAL_MS)
            }
        }
    }

    override fun setVisible(visible: Boolean, restart: Boolean): Boolean {
        val changed = super.setVisible(visible, restart)
        if (!visible) {
            unscheduleSelf(animTickRunnable)
            lastScheduleMs = 0L
        } else if (changed || restart) {
            invalidateSelf()
        }
        return changed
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
        const val PARTICLE_NONE = 0
        const val PARTICLE_SPARKLES = 1
        const val PARTICLE_ORBIT = 2
        const val PARTICLE_PULSE = 3
        const val PARTICLE_SHARDS = 4
        const val PARTICLE_COMET = 5
        const val PARTICLE_AURORA = 6

        const val DEFAULT_SIZE_DP = 17.5f
        const val DIALOG_SIZE_DP = 16.5f
        const val PROFILE_SIZE_DP = 19.5f
        const val PARTICLE_PADDING_DP = 3.2f

        private const val ANIM_FRAME_INTERVAL_MS = 40L
        private const val SPARKLE_COUNT = 5
        private const val SHARD_COUNT = 4
        private const val HOST_CACHE_SIZE = 16

        private val SPARKLE_ANGLES_RAD = doubleArrayOf(-0.82, 0.36, 2.52, -2.36, 1.56)
        private val SPARKLE_COS = FloatArray(SPARKLE_COUNT) { cos(SPARKLE_ANGLES_RAD[it]).toFloat() }
        private val SPARKLE_SIN = FloatArray(SPARKLE_COUNT) { sin(SPARKLE_ANGLES_RAD[it]).toFloat() }
        private val SPARKLE_DIST_RATIO = floatArrayOf(0.50f, 0.52f, 0.49f, 0.48f, 0.50f)
        private val SPARKLE_SIZE_RATIO = floatArrayOf(0.088f, 0.068f, 0.075f, 0.036f, 0.032f)
        private val SPARKLE_IS_STAR = booleanArrayOf(true, true, true, false, false)
        private val SPARKLE_USE_GLINT = booleanArrayOf(true, false, true, false, true)
        private val SPARKLE_PHASE = doubleArrayOf(0.0, 1.35, 2.80, 0.65, 4.10)
        private val SPARKLE_SPEED = doubleArrayOf(2.15, 1.65, 2.45, 1.90, 2.75)

        private val SHARD_ANGLES = doubleArrayOf(-0.95, 0.60, 2.15, -2.55)
        private val SHARD_DIST = floatArrayOf(0.50f, 0.52f, 0.49f, 0.51f)
        private val SHARD_SIZE = floatArrayOf(0.074f, 0.062f, 0.068f, 0.056f)
        private val SHARD_PHASE = doubleArrayOf(0.2, 1.7, 3.1, 4.8)
        private val SHARD_SPEED = doubleArrayOf(1.6, 2.1, 1.8, 2.3)

        private val hostRefs = arrayOfNulls<WeakReference<View>>(HOST_CACHE_SIZE)
        private val hostTimes = LongArray(HOST_CACHE_SIZE)
        private var hostWriteIdx = 0

        private fun scheduleHostInvalidation(host: View, nowMs: Long) {
            var matchIdx = -1
            for (i in 0 until HOST_CACHE_SIZE) {
                if (hostRefs[i]?.get() === host) {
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
                if (i == 0) out.moveTo(p1x, p1y) else out.lineTo(p1x, p1y)
                out.quadTo(vx[i], vy[i], p2x, p2y)
            }
            out.close()
        }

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

        private fun buildDiamondShardPath(out: Path, r: Float) {
            out.rewind()
            out.moveTo(0f, -r * 1.15f)
            out.lineTo(r * 0.68f, 0f)
            out.lineTo(0f, r * 1.15f)
            out.lineTo(-r * 0.68f, 0f)
            out.close()
        }

        @JvmStatic
        fun getDialogBadgeSizePx(): Int = AndroidUtilities.dp(DIALOG_SIZE_DP + PARTICLE_PADDING_DP * 2f)

        @JvmStatic
        @JvmOverloads
        fun create(
            type: BalgramBadgeManager.BadgeType,
            sizeDp: Float = DEFAULT_SIZE_DP,
            context: Context? = ApplicationLoader.applicationContext,
            particleStyle: Int = PARTICLE_NONE
        ): Drawable = BalgramBadgeDrawable(type, sizeDp, context, particleStyle)

        @JvmStatic
        fun drawDialogBadge(
            canvas: Canvas,
            type: BalgramBadgeManager.BadgeType,
            x: Float,
            centerY: Float
        ): Float = drawDialogBadge(canvas, type, x, centerY, null, PARTICLE_NONE)

        @JvmStatic
        fun drawDialogBadge(
            canvas: Canvas,
            type: BalgramBadgeManager.BadgeType,
            x: Float,
            centerY: Float,
            host: View?
        ): Float = drawDialogBadge(canvas, type, x, centerY, host, PARTICLE_NONE)

        @JvmStatic
        fun drawDialogBadge(
            canvas: Canvas,
            type: BalgramBadgeManager.BadgeType,
            x: Float,
            centerY: Float,
            host: View?,
            particleStyle: Int
        ): Float {
            val sizePx = getDialogBadgeSizePx()
            val d = BalgramBadgeManager.getCachedDialogDrawable(type, particleStyle)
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
