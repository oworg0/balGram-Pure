package com.balgram.pure.ui.theme

import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import androidx.core.graphics.ColorUtils
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.SvgHelper
import org.telegram.utils.wallpaper.WallpaperMaskStore

/**
 * Factory for flat matte drawables used in balGram Pure (Minimal Pill / Old Classic / Settings cards).
 * Intentionally avoids blur and 1dp borders on primary surfaces.
 */
object PureDrawableFactory {

    @JvmStatic
    fun createRoundedRect(color: Int, radiusDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = AndroidUtilities.dpf2(radiusDp)
        }
    }

    @JvmStatic
    fun createRoundedRect(
        color: Int,
        topLeftDp: Float,
        topRightDp: Float,
        bottomRightDp: Float,
        bottomLeftDp: Float
    ): GradientDrawable {
        val tl = AndroidUtilities.dpf2(topLeftDp)
        val tr = AndroidUtilities.dpf2(topRightDp)
        val br = AndroidUtilities.dpf2(bottomRightDp)
        val bl = AndroidUtilities.dpf2(bottomLeftDp)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadii = floatArrayOf(tl, tl, tr, tr, br, br, bl, bl)
        }
    }

    @JvmStatic
    fun createPill(color: Int, radiusDp: Float = 24f): GradientDrawable =
        createRoundedRect(color, radiusDp)

    @JvmStatic
    fun createCard(color: Int, radiusDp: Float = 16f): GradientDrawable =
        createRoundedRect(color, radiusDp)

    @JvmStatic
    fun createCircle(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
        }
    }

    @JvmStatic
    fun createCircleWithStroke(color: Int, strokeColor: Int, strokeDp: Float): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(AndroidUtilities.dp(strokeDp), strokeColor)
        }
    }

    @JvmStatic
    fun createStrokeRoundedRect(
        color: Int,
        strokeColor: Int,
        strokeDp: Float,
        radiusDp: Float
    ): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            setStroke(AndroidUtilities.dp(strokeDp), strokeColor)
            cornerRadius = AndroidUtilities.dpf2(radiusDp)
        }
    }

    @JvmStatic
    fun createRoundedRipple(
        backgroundColor: Int,
        rippleColor: Int,
        radiusDp: Float
    ): Drawable {
        val content = createRoundedRect(backgroundColor, radiusDp)
        val mask = createRoundedRect(0xFFFFFFFF.toInt(), radiusDp)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    @JvmStatic
    fun createRoundedRipple(
        backgroundColor: Int,
        rippleColor: Int,
        topLeftDp: Float,
        topRightDp: Float,
        bottomRightDp: Float,
        bottomLeftDp: Float
    ): Drawable {
        val content = createRoundedRect(backgroundColor, topLeftDp, topRightDp, bottomRightDp, bottomLeftDp)
        val mask = createRoundedRect(0xFFFFFFFF.toInt(), topLeftDp, topRightDp, bottomRightDp, bottomLeftDp)
        return RippleDrawable(ColorStateList.valueOf(rippleColor), content, mask)
    }

    @Volatile
    private var cachedBundledDoodleMask: Bitmap? = null

    private fun getOrCreateBundledDoodleMask(): Bitmap? {
        val existing = cachedBundledDoodleMask
        if (existing != null && !existing.isRecycled) return existing
        synchronized(this) {
            val again = cachedBundledDoodleMask
            if (again != null && !again.isRecycled) return again
            val mask = try {
                WallpaperMaskStore.loadBundled()?.bitmap
            } catch (_: Throwable) {
                null
            } ?: try {
                val targetW = minOf(
                    minOf(AndroidUtilities.displaySize.x, AndroidUtilities.displaySize.y).takeIf { it > 0 } ?: 720,
                    1080
                )
                val targetH = (targetW * 2).coerceAtLeast(1080)
                SvgHelper.getBitmap(
                    R.raw.default_pattern,
                    targetW,
                    targetH,
                    Color.BLACK,
                    1f,
                    SvgHelper.ScaleMode.ByWidth
                )
            } catch (_: Throwable) {
                null
            }
            if (mask != null && !mask.isRecycled) {
                cachedBundledDoodleMask = mask
            }
            return mask
        }
    }

    @JvmStatic
    fun createEmeraldChatWallpaper(isDark: Boolean): Drawable =
        createEmeraldChatWallpaper(isDark, 0f)

    @JvmStatic
    fun createEmeraldChatWallpaper(isDark: Boolean, cornerRadiusDp: Float): Drawable =
        if (isDark) {
            TintedChatWallpaperDrawable(
                topColor = 0xFF0A1F18.toInt(),
                bottomColor = 0xFF0E2820.toInt(),
                patternColor = 0xFF173F32.toInt(),
                patternAlpha = 235,
                cornerRadiusDp = cornerRadiusDp
            )
        } else {
            TintedChatWallpaperDrawable(
                topColor = 0xFFC6E6D7.toInt(),
                bottomColor = 0xFFD8F0E4.toInt(),
                patternColor = 0xFF9ACFB8.toInt(),
                patternAlpha = 225,
                cornerRadiusDp = cornerRadiusDp
            )
        }

    /**
     * Generates a native Telegram doodle wallpaper tinted dynamically from the given accent color.
     * - Light: soft pastel gradient + slightly more saturated doodle pattern of the same hue.
     * - Dark: deep accent-tinted surface + readable same-hue doodle pattern.
     * - AMOLED: near-black surface + delicate accent-tinted doodle pattern.
     */
    @JvmStatic
    @JvmOverloads
    fun createTintedChatWallpaper(
        accentColor: Int,
        isDark: Boolean,
        isAmoled: Boolean,
        cornerRadiusDp: Float = 0f
    ): Drawable {
        val opaque = accentColor or 0xFF000000.toInt()
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(opaque, hsl)
        val hue = hsl[0]
        val baseSat = hsl[1]

        val topColor: Int
        val bottomColor: Int
        val patternColor: Int
        val patternAlpha: Int

        if (!isDark) {
            topColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.36f).coerceIn(0.08f, 0.42f), 0.85f))
            bottomColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.32f).coerceIn(0.06f, 0.38f), 0.91f))
            patternColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.46f).coerceIn(0.12f, 0.50f), 0.72f))
            patternAlpha = 215
        } else if (isAmoled) {
            topColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.38f).coerceIn(0.04f, 0.42f), 0.025f))
            bottomColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.34f).coerceIn(0.04f, 0.38f), 0.042f))
            patternColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.48f).coerceIn(0.08f, 0.54f), 0.145f))
            patternAlpha = 205
        } else {
            topColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.48f).coerceIn(0.10f, 0.56f), 0.08f))
            bottomColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.44f).coerceIn(0.10f, 0.52f), 0.11f))
            patternColor = ColorUtils.HSLToColor(floatArrayOf(hue, (baseSat * 0.46f).coerceIn(0.12f, 0.52f), 0.19f))
            patternAlpha = 230
        }

        return TintedChatWallpaperDrawable(
            topColor = topColor,
            bottomColor = bottomColor,
            patternColor = patternColor,
            patternAlpha = patternAlpha,
            cornerRadiusDp = cornerRadiusDp
        )
    }

    private class TintedChatWallpaperDrawable(
        private val topColor: Int,
        private val bottomColor: Int,
        patternColor: Int,
        private val patternAlpha: Int,
        private val cornerRadiusDp: Float
    ) : Drawable() {
        private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val patternPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            isDither = true
            colorFilter = PorterDuffColorFilter(patternColor, PorterDuff.Mode.SRC_IN)
            alpha = patternAlpha
        }
        private val clipPath = Path()
        private val boundsF = RectF()
        private val srcRect = Rect()
        private val dstRect = Rect()
        private var lastW = -1
        private var lastH = -1

        override fun draw(canvas: Canvas) {
            val b = bounds
            val w = b.width()
            val h = b.height()
            if (w <= 0 || h <= 0) return
            if (w != lastW || h != lastH || bgPaint.shader == null) {
                lastW = w
                lastH = h
                bgPaint.shader = LinearGradient(
                    b.left.toFloat(),
                    b.top.toFloat(),
                    b.right.toFloat(),
                    b.bottom.toFloat(),
                    topColor,
                    bottomColor,
                    Shader.TileMode.CLAMP
                )
            }
            val radiusPx = if (cornerRadiusDp > 0f) AndroidUtilities.dpf2(cornerRadiusDp) else 0f
            val needsClip = radiusPx > 0f
            if (needsClip) {
                boundsF.set(b)
                clipPath.rewind()
                clipPath.addRoundRect(boundsF, radiusPx, radiusPx, Path.Direction.CW)
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawRoundRect(boundsF, radiusPx, radiusPx, bgPaint)
            } else {
                canvas.drawRect(b, bgPaint)
            }

            val mask = getOrCreateBundledDoodleMask()
            if (mask != null && !mask.isRecycled && mask.width > 0 && mask.height > 0) {
                // Keep Telegram's native doodle proportions intact across both full chats & mini theme previews.
                val mw = mask.width
                val mh = mask.height
                srcRect.set(0, 0, mw, mh)
                val tileW = w.coerceAtLeast(1)
                val tileH = ((tileW.toLong() * mh.toLong()) / mw.toLong()).toInt().coerceAtLeast(1)
                var y = b.top
                while (y < b.bottom) {
                    dstRect.set(b.left, y, b.left + tileW, y + tileH)
                    canvas.drawBitmap(mask, srcRect, dstRect, patternPaint)
                    y += tileH
                }
            }

            if (needsClip) {
                canvas.restore()
            }
        }

        override fun setAlpha(alpha: Int) {
            bgPaint.alpha = alpha
            patternPaint.alpha = (patternAlpha * alpha / 255).coerceIn(0, 255)
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            bgPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = if (cornerRadiusDp > 0f) PixelFormat.TRANSLUCENT else PixelFormat.OPAQUE
    }
}
