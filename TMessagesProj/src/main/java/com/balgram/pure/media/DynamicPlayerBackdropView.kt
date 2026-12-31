package com.balgram.pure.media

import android.animation.ValueAnimator
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Build
import android.os.PowerManager
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.core.graphics.ColorUtils
import androidx.palette.graphics.Palette
import com.balgram.pure.config.BalgramConfig
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.LiteMode
import org.telegram.messenger.SharedConfig
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Animated cover-derived mesh/radial gradient backdrop for AudioPlayerAlert and the Lyrics sheet.
 * - Extracts dominant colors off the main thread via a 16×16 ARGB_8888 snapshot + androidx.palette.
 * - Smoothly cross-fades colors when the track changes.
 * - Adapts luminance and blend opacity for dark and light themes.
 * - Pauses animation automatically when detached, hidden, unfocused, or in power-save mode.
 */
class DynamicPlayerBackdropView(context: Context) : View(context) {

    companion object {
        private const val DRIFT_DURATION_MS = 18_000L
        private const val COLOR_TRANSITION_MS = 650L
        private const val TWO_PI = (PI * 2.0).toFloat()

        private val extractExecutor = Executors.newSingleThreadExecutor { r ->
            Thread(r, "balgram-player-palette").apply { isDaemon = true }
        }

        private fun defaultPalette(baseColor: Int, isDark: Boolean): IntArray {
            return if (isDark) {
                intArrayOf(
                    ColorUtils.blendARGB(baseColor, 0xFF3A5A8C.toInt(), 0.55f),
                    ColorUtils.blendARGB(baseColor, 0xFF4F3B78.toInt(), 0.50f),
                    ColorUtils.blendARGB(baseColor, 0xFF205A5A.toInt(), 0.45f)
                )
            } else {
                intArrayOf(
                    ColorUtils.blendARGB(baseColor, 0xFF93C5FD.toInt(), 0.55f),
                    ColorUtils.blendARGB(baseColor, 0xFFC4B5FD.toInt(), 0.50f),
                    ColorUtils.blendARGB(baseColor, 0xFF99F6E4.toInt(), 0.45f)
                )
            }
        }

        /**
         * Safely captures a tiny 16×16 ARGB_8888 copy on the caller thread (handles HARDWARE bitmaps
         * and prevents recycling races while Palette runs on the background executor).
         */
        private fun makeTinySnapshot(bitmap: Bitmap): Bitmap? {
            if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
            return try {
                val tiny = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(tiny)
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                val src = android.graphics.Rect(0, 0, bitmap.width, bitmap.height)
                val dst = android.graphics.Rect(0, 0, 16, 16)
                canvas.drawBitmap(bitmap, src, dst, paint)
                tiny
            } catch (_: Throwable) {
                null
            }
        }

        private fun extractThreeColors(tiny: Bitmap, baseColor: Int, isDark: Boolean): IntArray {
            return try {
                val palette = Palette.from(tiny)
                    .maximumColorCount(6)
                    .clearFilters()
                    .generate()

                val candidates = ArrayList<Int>(6)
                palette.vibrantSwatch?.rgb?.let { candidates.add(it) }
                palette.dominantSwatch?.rgb?.let { candidates.add(it) }
                palette.mutedSwatch?.rgb?.let { candidates.add(it) }
                if (isDark) {
                    palette.darkVibrantSwatch?.rgb?.let { candidates.add(it) }
                    palette.darkMutedSwatch?.rgb?.let { candidates.add(it) }
                } else {
                    palette.lightVibrantSwatch?.rgb?.let { candidates.add(it) }
                    palette.lightMutedSwatch?.rgb?.let { candidates.add(it) }
                }
                for (sw in palette.swatches) {
                    if (candidates.size >= 6) break
                    if (!candidates.contains(sw.rgb)) {
                        candidates.add(sw.rgb)
                    }
                }

                // Fallback pixel average if Palette returned nothing usable
                if (candidates.isEmpty()) {
                    var rSum = 0L
                    var gSum = 0L
                    var bSum = 0L
                    var count = 0
                    for (y in 0 until tiny.height) {
                        for (x in 0 until tiny.width) {
                            val px = tiny.getPixel(x, y)
                            if (Color.alpha(px) < 64) continue
                            rSum += Color.red(px)
                            gSum += Color.green(px)
                            bSum += Color.blue(px)
                            count++
                        }
                    }
                    if (count > 0) {
                        candidates.add(Color.rgb((rSum / count).toInt(), (gSum / count).toInt(), (bSum / count).toInt()))
                    }
                }

                if (candidates.isEmpty()) {
                    defaultPalette(baseColor, isDark)
                } else {
                    val c0 = harmonizeColor(candidates[0], isDark)
                    val c1 = if (candidates.size > 1) {
                        harmonizeColor(candidates[1], isDark)
                    } else {
                        shiftHue(c0, 32f, isDark)
                    }
                    val c2 = if (candidates.size > 2) {
                        harmonizeColor(candidates[2], isDark)
                    } else {
                        shiftHue(c0, -34f, isDark)
                    }
                    intArrayOf(c0, c1, c2)
                }
            } catch (_: Throwable) {
                defaultPalette(baseColor, isDark)
            } finally {
                if (!tiny.isRecycled) {
                    tiny.recycle()
                }
            }
        }

        private fun harmonizeColor(raw: Int, isDark: Boolean): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(raw, hsl)
            if (isDark) {
                hsl[1] = hsl[1].coerceIn(0.28f, 0.85f)
                hsl[2] = hsl[2].coerceIn(0.24f, 0.56f)
            } else {
                hsl[1] = hsl[1].coerceIn(0.25f, 0.72f)
                hsl[2] = hsl[2].coerceIn(0.58f, 0.84f)
            }
            return ColorUtils.HSLToColor(hsl)
        }

        private fun shiftHue(color: Int, deltaDeg: Float, isDark: Boolean): Int {
            val hsl = FloatArray(3)
            ColorUtils.colorToHSL(color, hsl)
            hsl[0] = (hsl[0] + deltaDeg + 360f) % 360f
            return harmonizeColor(ColorUtils.HSLToColor(hsl), isDark)
        }
    }

    private val blobPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
    private val blobShaders = arrayOfNulls<RadialGradient>(3)
    private val blobShaderColorKey = IntArray(3)
    private val blobShaderRadiusKey = FloatArray(3)
    private val blobStops = floatArrayOf(0f, 0.48f, 1f)
    private val blobGradientColors = IntArray(3)
    private val blobMatrix = Matrix()

    private var baseColor: Int = 0xFF141418.toInt()
    private var isDark: Boolean = true
    private var featureEnabled: Boolean = true
    private var isPowerSave: Boolean = powerManager?.isPowerSaveMode == true
    private var isWindowFocused: Boolean = true
    private var isViewAttached: Boolean = false

    private var lastBitmapKey: String? = null
    private var lastThemeDark: Boolean? = null
    private var extractSeq: Int = 0

    private var currentColors = defaultPalette(baseColor, true)
    private var fromColors = currentColors.copyOf()
    private var targetColors = currentColors.copyOf()

    private var driftPhase = 0f
    private var driftAnimator: ValueAnimator? = null
    private var colorAnimator: ValueAnimator? = null

    private val powerSaveReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action == PowerManager.ACTION_POWER_SAVE_MODE_CHANGED) {
                isPowerSave = powerManager?.isPowerSaveMode == true
                updateAnimationState()
            }
        }
    }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        setWillNotDraw(false)
    }

    fun setFeatureEnabled(enabled: Boolean) {
        val effective = enabled && BalgramConfig.isInitialized()
        if (featureEnabled == effective) return
        featureEnabled = effective
        visibility = if (effective) VISIBLE else GONE
        updateAnimationState()
        invalidate()
    }

    fun updateTrack(coverBitmap: Bitmap?, isDark: Boolean, baseColor: Int) {
        val baseChanged = this.baseColor != baseColor || this.isDark != isDark
        this.baseColor = baseColor
        this.isDark = isDark

        if (!featureEnabled) {
            if (baseChanged) invalidate()
            return
        }

        val key = if (coverBitmap != null && !coverBitmap.isRecycled) {
            val gen = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
                coverBitmap.generationId
            } else {
                System.identityHashCode(coverBitmap)
            }
            "${gen}_${coverBitmap.width}x${coverBitmap.height}_$isDark"
        } else {
            "empty_$isDark"
        }

        if (key == lastBitmapKey && lastThemeDark == isDark && !baseChanged) {
            return
        }
        lastBitmapKey = key
        lastThemeDark = isDark

        if (coverBitmap == null || coverBitmap.isRecycled) {
            extractSeq++
            transitionToColors(defaultPalette(baseColor, isDark))
            return
        }

        val tiny = makeTinySnapshot(coverBitmap) ?: run {
            extractSeq++
            transitionToColors(defaultPalette(baseColor, isDark))
            return
        }

        val seq = ++extractSeq
        val targetBase = baseColor
        val targetDark = isDark
        extractExecutor.execute {
            val extracted = extractThreeColors(tiny, targetBase, targetDark)
            AndroidUtilities.runOnUIThread {
                if (seq == extractSeq) {
                    transitionToColors(extracted)
                }
            }
        }
    }

    fun setColorsDirectly(colors: IntArray, isDark: Boolean, baseColor: Int) {
        this.baseColor = baseColor
        this.isDark = isDark
        if (colors.size >= 3) {
            transitionToColors(intArrayOf(colors[0], colors[1], colors[2]))
        }
    }

    fun getCurrentColors(): IntArray = currentColors.copyOf()

    private fun transitionToColors(next: IntArray) {
        colorAnimator?.cancel()
        fromColors = currentColors.copyOf()
        targetColors = next.copyOf()
        if (!shouldAnimate()) {
            currentColors = targetColors.copyOf()
            invalidate()
            return
        }
        colorAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = COLOR_TRANSITION_MS
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                for (i in 0..2) {
                    currentColors[i] = ColorUtils.blendARGB(fromColors[i], targetColors[i], f)
                }
                invalidate()
            }
            start()
        }
    }

    private fun isStaticFallbackDevice(): Boolean {
        if (isPowerSave) return true
        try {
            if (LiteMode.isPowerSaverApplied()) return true
            val perf = SharedConfig.getDevicePerformanceClass()
            if (perf == SharedConfig.PERFORMANCE_CLASS_LOW || perf == SharedConfig.PERFORMANCE_CLASS_AVERAGE) {
                return true
            }
        } catch (_: Throwable) {
        }
        return false
    }

    private fun shouldAnimate(): Boolean {
        if (!featureEnabled || !isViewAttached || visibility != VISIBLE) return false
        if (windowVisibility != VISIBLE || !isWindowFocused) return false
        if (isStaticFallbackDevice()) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()) {
            return false
        }
        return true
    }

    private fun updateAnimationState() {
        if (shouldAnimate()) {
            startDriftIfNeeded()
        } else {
            pauseDrift()
        }
    }

    private fun startDriftIfNeeded() {
        val existing = driftAnimator
        if (existing != null) {
            if (existing.isPaused) {
                existing.resume()
            } else if (!existing.isRunning) {
                existing.start()
            }
            return
        }
        driftAnimator = ValueAnimator.ofFloat(driftPhase, driftPhase + TWO_PI).apply {
            duration = DRIFT_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            repeatMode = ValueAnimator.RESTART
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                driftPhase = (anim.animatedValue as Float) % TWO_PI
                invalidate()
            }
            start()
        }
    }

    private fun pauseDrift() {
        driftAnimator?.let { anim ->
            if (anim.isRunning && !anim.isPaused) {
                anim.pause()
            }
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isViewAttached = true
        isPowerSave = powerManager?.isPowerSaveMode == true
        try {
            context.registerReceiver(powerSaveReceiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
        } catch (_: Throwable) {
        }
        updateAnimationState()
    }

    override fun onDetachedFromWindow() {
        isViewAttached = false
        try {
            context.unregisterReceiver(powerSaveReceiver)
        } catch (_: Throwable) {
        }
        colorAnimator?.cancel()
        colorAnimator = null
        driftAnimator?.cancel()
        driftAnimator = null
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        updateAnimationState()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateAnimationState()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        isWindowFocused = hasWindowFocus
        updateAnimationState()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Base surface (deep dark in dark theme, clean soft base in light theme)
        canvas.drawColor(baseColor)
        if (!featureEnabled) return

        val p = if (isStaticFallbackDevice()) 0f else driftPhase
        val maxDim = maxOf(w, h)

        val alphaPrimary = if (isDark) 0x8A else 0x58
        val alphaSecondary = if (isDark) 0x72 else 0x48
        val alphaTertiary = if (isDark) 0x60 else 0x3D

        // Soft drifting mesh blobs (cached shaders moved via Matrix to avoid per-frame allocations)
        drawBlob(
            canvas,
            index = 0,
            cx = w * (0.22f + 0.18f * sin(p.toDouble()).toFloat()),
            cy = h * (0.24f + 0.16f * cos((p * 0.9f).toDouble()).toFloat()),
            radius = maxDim * 0.78f,
            color = ColorUtils.setAlphaComponent(currentColors[0], alphaPrimary)
        )
        drawBlob(
            canvas,
            index = 1,
            cx = w * (0.78f + 0.16f * cos((p * 1.1f + 1.4f).toDouble()).toFloat()),
            cy = h * (0.34f + 0.22f * sin((p * 0.8f + 0.7f).toDouble()).toFloat()),
            radius = maxDim * 0.74f,
            color = ColorUtils.setAlphaComponent(currentColors[1], alphaSecondary)
        )
        drawBlob(
            canvas,
            index = 2,
            cx = w * (0.48f + 0.24f * sin((p * 0.7f + 2.6f).toDouble()).toFloat()),
            cy = h * (0.86f + 0.14f * cos((p * 1.2f + 1.9f).toDouble()).toFloat()),
            radius = maxDim * 0.82f,
            color = ColorUtils.setAlphaComponent(currentColors[2], alphaTertiary)
        )

        // Subtle readability veil so player controls and text remain crisp in both themes
        val veilColor = if (isDark) 0x3808090C else 0x26FFFFFF
        scrimPaint.color = veilColor
        canvas.drawRect(0f, 0f, w, h, scrimPaint)
    }

    private fun drawBlob(canvas: Canvas, index: Int, cx: Float, cy: Float, radius: Float, color: Int) {
        if (radius <= 0f) return
        var shader = blobShaders[index]
        if (shader == null || blobShaderColorKey[index] != color || kotlin.math.abs(blobShaderRadiusKey[index] - radius) > 0.5f) {
            blobGradientColors[0] = color
            blobGradientColors[1] = ColorUtils.setAlphaComponent(color, (Color.alpha(color) * 0.42f).toInt())
            blobGradientColors[2] = ColorUtils.setAlphaComponent(color, 0)
            shader = RadialGradient(
                0f, 0f, radius,
                blobGradientColors,
                blobStops,
                Shader.TileMode.CLAMP
            )
            blobShaders[index] = shader
            blobShaderColorKey[index] = color
            blobShaderRadiusKey[index] = radius
        }
        blobMatrix.setTranslate(cx, cy)
        shader.setLocalMatrix(blobMatrix)
        blobPaint.shader = shader
        canvas.drawCircle(cx, cy, radius, blobPaint)
    }
}
