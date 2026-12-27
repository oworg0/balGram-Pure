package com.balgram.pure.wallet

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import org.telegram.ui.Components.AnimatedTextView
import org.telegram.ui.Components.LayoutHelper
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Renders the user-customized wallet card gradient, glass/metallic sheen, rim tints,
 * smart ink contrast, and sticker decals directly onto Telegram's native WalletCard2DMaterial
 * and WalletCardComponent (both ProfileWalletCardDialog and WalletActivity).
 */
object BalgramWalletCardRenderer {

    private const val OVERLAY_TAG = "balgram_wallet_stickers_overlay"

    private val surfacePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sweepMatrix = Matrix()

    @JvmStatic
    fun isCustomEnabled(): Boolean = BalgramWalletCardConfig.getStyle().enabled

    @JvmStatic
    fun shouldDrawStars(): Boolean {
        val style = BalgramWalletCardConfig.getStyle()
        return !style.enabled || style.sheenEnabled
    }

    @JvmStatic
    fun getRimDarkColor(fallback: Int): Int {
        val style = BalgramWalletCardConfig.getStyle()
        if (!style.enabled) return fallback
        return ColorUtils.blendARGB(style.startColor, Color.BLACK, 0.16f)
    }

    @JvmStatic
    fun getRimLightColor(fallback: Int): Int {
        val style = BalgramWalletCardConfig.getStyle()
        if (!style.enabled) return fallback
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            0xFFFFFFFF.toInt()
        } else {
            ColorUtils.blendARGB(style.endColor, Color.WHITE, 0.25f)
        }
    }

    @JvmStatic
    fun getSheetGradientColors(fallbackStart: Int, fallbackEnd: Int): IntArray {
        val style = BalgramWalletCardConfig.getStyle()
        if (!style.enabled) return intArrayOf(fallbackStart, fallbackEnd)
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            intArrayOf(0xFF1E293B.toInt(), 0xFF334155.toInt())
        } else {
            intArrayOf(
                ColorUtils.blendARGB(style.startColor, Color.BLACK, 0.18f),
                style.endColor
            )
        }
    }

    @JvmStatic
    fun getCardNumberColor(fallback: Int): Int {
        val style = BalgramWalletCardConfig.getStyle()
        if (!style.enabled) return fallback
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            0x660F172A
        } else {
            0x55FFFFFF
        }
    }

    @JvmStatic
    fun getUnitTextColor(fallback: Int): Int {
        val style = BalgramWalletCardConfig.getStyle()
        if (!style.enabled) return fallback
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            0xFF0284C7.toInt()
        } else {
            ColorUtils.blendARGB(style.endColor, Color.WHITE, 0.58f)
        }
    }

    /**
     * Draws custom gradient + optional soft radial/sweep metallic sheen onto WalletCard2DMaterial's 336×205 canvas.
     */
    @JvmStatic
    fun drawCustomSurface(canvas: Canvas, width: Float, height: Float, shineRad: Float, lz: Float) {
        val style = BalgramWalletCardConfig.getStyle()
        if (!style.enabled) return

        val isLight = BalgramWalletCardConfig.isLightSurface(style)

        surfacePaint.style = Paint.Style.FILL
        surfacePaint.alpha = 255
        surfacePaint.color = Color.WHITE
        surfacePaint.shader = LinearGradient(
            0f, 0f, width, height,
            intArrayOf(style.startColor, ColorUtils.blendARGB(style.startColor, style.endColor, 0.52f), style.endColor),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width, height, surfacePaint)
        surfacePaint.shader = null

        if (style.sheenEnabled) {
            sheenPaint.style = Paint.Style.FILL
            sheenPaint.alpha = 255
            sheenPaint.color = Color.WHITE
            // Soft metallic brushed radial highlight centered slightly right of middle (like the reference card)
            val cx = width * 0.56f
            val cy = height * 0.56f
            val glowAlpha = if (isLight) 0x55 else Math.round((0.18f + 0.14f * lz.coerceIn(0f, 1f)) * 255f)
            sheenPaint.shader = RadialGradient(
                cx, cy, width * 0.56f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(Color.WHITE, glowAlpha),
                    ColorUtils.setAlphaComponent(Color.WHITE, glowAlpha / 4),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width, height, sheenPaint)

            // Subtle rotating metallic sheen band driven by device tilt/shine angle
            val bandAlpha = if (isLight) 0x26 else 0x22
            val sweep = SweepGradient(
                cx, cy,
                intArrayOf(
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(Color.WHITE, bandAlpha),
                    Color.TRANSPARENT,
                    ColorUtils.setAlphaComponent(Color.WHITE, bandAlpha),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.22f, 0.5f, 0.72f, 1f)
            )
            sweepMatrix.setRotate(Math.toDegrees(shineRad.toDouble()).toFloat() + 18f, cx, cy)
            sweep.setLocalMatrix(sweepMatrix)
            sheenPaint.shader = sweep
            canvas.drawRect(0f, 0f, width, height, sheenPaint)
            sheenPaint.shader = null

            // Soft diagonal top glass glint
            sheenPaint.shader = LinearGradient(
                0f, 0f, width * 0.65f, height * 0.72f,
                intArrayOf(
                    ColorUtils.setAlphaComponent(Color.WHITE, if (isLight) 0x35 else 0x20),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawRect(0f, 0f, width, height, sheenPaint)
            sheenPaint.shader = null
        }
    }

    /**
     * Attaches or refreshes the custom sticker overlay layer and adjusts text colors on WalletCardComponent.
     */
    @JvmStatic
    fun syncComponent(
        frontFace: FrameLayout?,
        holderView: TextView?,
        balanceView: AnimatedTextView?,
        usdView: AnimatedTextView?,
        insertIndex: Int
    ) {
        if (frontFace == null) return
        val style = BalgramWalletCardConfig.getStyle()
        val existing = frontFace.findViewWithTag<View>(OVERLAY_TAG)

        if (!style.enabled) {
            if (existing != null) {
                frontFace.removeView(existing)
            }
            holderView?.setTextColor(Color.WHITE)
            balanceView?.setTextColor(Color.WHITE)
            usdView?.setTextColor(0xFF87EFFF.toInt())
            return
        }

        val isLight = BalgramWalletCardConfig.isLightSurface(style)
        holderView?.setTextColor(if (isLight) 0xFF0F172A.toInt() else Color.WHITE)
        balanceView?.setTextColor(if (isLight) 0xFF0F172A.toInt() else Color.WHITE)
        usdView?.setTextColor(if (isLight) 0xFF475569.toInt() else ColorUtils.blendARGB(style.endColor, Color.WHITE, 0.70f))

        val overlay = if (existing is WalletStickersOverlayView) {
            existing
        } else {
            if (existing != null) frontFace.removeView(existing)
            val created = WalletStickersOverlayView(frontFace.context).apply {
                tag = OVERLAY_TAG
                isClickable = false
                isFocusable = false
            }
            val safeIdx = insertIndex.coerceIn(0, frontFace.childCount)
            frontFace.addView(
                created,
                safeIdx,
                LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT, Gravity.FILL)
            )
            created
        }
        overlay.updateStickers(style.stickers, isLight)
    }

    private val vectorStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val vectorPath = Path()
    private val vectorRect = RectF()

    /**
     * Draws a crisp minimalist outlined geometric symbol centered at (0, 0) with half-size [radius].
     * All 16 icons share unified stroke weight, rounded caps/joins, and balanced visual weight.
     */
    @JvmStatic
    fun drawVectorSticker(canvas: Canvas, rawKey: String, radius: Float, color: Int) {
        val key = BalgramWalletCardConfig.normalizeStickerKey(rawKey)
        val p = vectorStrokePaint
        p.color = color
        p.strokeWidth = (radius * 0.145f).coerceAtLeast(1.6f)
        p.style = Paint.Style.STROKE
        val path = vectorPath
        path.reset()
        val r = radius * 0.86f
        when (key) {
            "diamond" -> {
                path.moveTo(0f, -r * 0.88f)
                path.lineTo(r * 0.82f, -r * 0.2f)
                path.lineTo(0f, r * 0.92f)
                path.lineTo(-r * 0.82f, -r * 0.2f)
                path.close()
                path.moveTo(-r * 0.82f, -r * 0.2f)
                path.lineTo(r * 0.82f, -r * 0.2f)
                path.moveTo(-r * 0.34f, -r * 0.2f)
                path.lineTo(0f, -r * 0.88f)
                path.lineTo(r * 0.34f, -r * 0.2f)
                path.lineTo(0f, r * 0.92f)
                path.close()
                canvas.drawPath(path, p)
            }
            "star" -> {
                for (i in 0 until 10) {
                    val ang = -PI / 2.0 + i * PI / 5.0
                    val rad = if (i % 2 == 0) r * 0.92f else r * 0.42f
                    val px = (cos(ang) * rad).toFloat()
                    val py = (sin(ang) * rad).toFloat()
                    if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
                }
                path.close()
                canvas.drawPath(path, p)
            }
            "bolt" -> {
                path.moveTo(r * 0.16f, -r * 0.92f)
                path.lineTo(-r * 0.56f, r * 0.08f)
                path.lineTo(r * 0.04f, r * 0.08f)
                path.lineTo(-r * 0.18f, r * 0.92f)
                path.lineTo(r * 0.58f, -r * 0.14f)
                path.lineTo(-r * 0.02f, -r * 0.14f)
                path.close()
                canvas.drawPath(path, p)
            }
            "moon" -> {
                path.moveTo(r * 0.52f, -r * 0.72f)
                path.cubicTo(-r * 0.42f, -r * 0.88f, -r * 0.92f, -r * 0.02f, -r * 0.38f, r * 0.62f)
                path.cubicTo(-r * 0.06f, r * 0.98f, r * 0.56f, r * 0.88f, r * 0.78f, r * 0.38f)
                path.cubicTo(r * 0.14f, r * 0.56f, -r * 0.24f, r * 0.02f, r * 0.12f, -r * 0.48f)
                path.cubicTo(r * 0.24f, -r * 0.62f, r * 0.38f, -r * 0.7f, r * 0.52f, -r * 0.72f)
                path.close()
                canvas.drawPath(path, p)
            }
            "crown" -> {
                path.moveTo(-r * 0.78f, r * 0.48f)
                path.lineTo(-r * 0.86f, -r * 0.44f)
                path.lineTo(-r * 0.34f, -r * 0.02f)
                path.lineTo(0f, -r * 0.62f)
                path.lineTo(r * 0.34f, -r * 0.02f)
                path.lineTo(r * 0.86f, -r * 0.44f)
                path.lineTo(r * 0.78f, r * 0.48f)
                path.close()
                path.moveTo(-r * 0.72f, r * 0.74f)
                path.lineTo(r * 0.72f, r * 0.74f)
                canvas.drawPath(path, p)
            }
            "spark" -> {
                path.moveTo(0f, -r * 0.94f)
                path.quadTo(r * 0.08f, -r * 0.08f, r * 0.94f, 0f)
                path.quadTo(r * 0.08f, r * 0.08f, 0f, r * 0.94f)
                path.quadTo(-r * 0.08f, r * 0.08f, -r * 0.94f, 0f)
                path.quadTo(-r * 0.08f, -r * 0.08f, 0f, -r * 0.94f)
                path.close()
                canvas.drawPath(path, p)
            }
            "clover" -> {
                val cr = r * 0.34f
                val off = r * 0.32f
                canvas.drawCircle(0f, -off, cr, p)
                canvas.drawCircle(0f, off, cr, p)
                canvas.drawCircle(-off, 0f, cr, p)
                canvas.drawCircle(off, 0f, cr, p)
                path.moveTo(0f, off + cr * 0.8f)
                path.quadTo(r * 0.1f, r * 0.86f, r * 0.34f, r * 0.92f)
                canvas.drawPath(path, p)
            }
            "heart" -> {
                path.moveTo(0f, r * 0.82f)
                path.cubicTo(-r * 0.98f, r * 0.24f, -r * 0.94f, -r * 0.72f, -r * 0.42f, -r * 0.74f)
                path.cubicTo(-r * 0.14f, -r * 0.75f, 0f, -r * 0.46f, 0f, -r * 0.46f)
                path.cubicTo(0f, -r * 0.46f, r * 0.14f, -r * 0.75f, r * 0.42f, -r * 0.74f)
                path.cubicTo(r * 0.94f, -r * 0.72f, r * 0.98f, r * 0.24f, 0f, r * 0.82f)
                path.close()
                canvas.drawPath(path, p)
            }
            "infinity" -> {
                path.moveTo(0f, 0f)
                path.cubicTo(r * 0.34f, -r * 0.62f, r * 0.96f, -r * 0.56f, r * 0.96f, 0f)
                path.cubicTo(r * 0.96f, r * 0.56f, r * 0.34f, r * 0.62f, 0f, 0f)
                path.cubicTo(-r * 0.34f, -r * 0.62f, -r * 0.96f, -r * 0.56f, -r * 0.96f, 0f)
                path.cubicTo(-r * 0.96f, r * 0.56f, -r * 0.34f, r * 0.62f, 0f, 0f)
                canvas.drawPath(path, p)
            }
            "shield" -> {
                path.moveTo(0f, -r * 0.9f)
                path.lineTo(r * 0.74f, -r * 0.62f)
                path.lineTo(r * 0.74f, -r * 0.06f)
                path.cubicTo(r * 0.74f, r * 0.42f, r * 0.42f, r * 0.74f, 0f, r * 0.92f)
                path.cubicTo(-r * 0.42f, r * 0.74f, -r * 0.74f, r * 0.42f, -r * 0.74f, -r * 0.06f)
                path.lineTo(-r * 0.74f, -r * 0.62f)
                path.close()
                canvas.drawPath(path, p)
            }
            "coin" -> {
                canvas.drawCircle(0f, 0f, r * 0.84f, p)
                canvas.drawCircle(0f, 0f, r * 0.52f, p)
                path.moveTo(0f, -r * 0.28f)
                path.lineTo(r * 0.24f, 0f)
                path.lineTo(0f, r * 0.28f)
                path.lineTo(-r * 0.24f, 0f)
                path.close()
                canvas.drawPath(path, p)
            }
            "gamepad" -> {
                vectorRect.set(-r * 0.9f, -r * 0.46f, r * 0.9f, r * 0.46f)
                canvas.drawRoundRect(vectorRect, r * 0.36f, r * 0.36f, p)
                path.moveTo(-r * 0.56f, 0f)
                path.lineTo(-r * 0.24f, 0f)
                path.moveTo(-r * 0.4f, -r * 0.16f)
                path.lineTo(-r * 0.4f, r * 0.16f)
                canvas.drawPath(path, p)
                val dotP = Paint(p).apply { style = Paint.Style.FILL }
                canvas.drawCircle(r * 0.34f, -r * 0.11f, r * 0.075f, dotP)
                canvas.drawCircle(r * 0.54f, r * 0.09f, r * 0.075f, dotP)
            }
            "note" -> {
                canvas.drawCircle(-r * 0.38f, r * 0.52f, r * 0.24f, p)
                canvas.drawCircle(r * 0.46f, r * 0.36f, r * 0.24f, p)
                path.moveTo(-r * 0.14f, r * 0.52f)
                path.lineTo(-r * 0.14f, -r * 0.62f)
                path.lineTo(r * 0.7f, -r * 0.8f)
                path.lineTo(r * 0.7f, r * 0.36f)
                path.moveTo(-r * 0.14f, -r * 0.28f)
                path.lineTo(r * 0.7f, -r * 0.46f)
                canvas.drawPath(path, p)
            }
            "compass" -> {
                canvas.drawCircle(0f, 0f, r * 0.86f, p)
                path.moveTo(r * 0.36f, -r * 0.36f)
                path.lineTo(r * 0.12f, r * 0.12f)
                path.lineTo(-r * 0.36f, r * 0.36f)
                path.lineTo(-r * 0.12f, -r * 0.12f)
                path.close()
                canvas.drawPath(path, p)
            }
            "wave" -> {
                for (dy in floatArrayOf(-r * 0.34f, r * 0.02f, r * 0.38f)) {
                    path.moveTo(-r * 0.86f, dy)
                    path.cubicTo(-r * 0.42f, dy - r * 0.32f, -r * 0.12f, dy + r * 0.32f, r * 0.26f, dy)
                    path.quadTo(r * 0.56f, dy - r * 0.24f, r * 0.86f, dy)
                }
                canvas.drawPath(path, p)
            }
            "planet" -> {
                canvas.drawCircle(0f, 0f, r * 0.48f, p)
                canvas.save()
                canvas.rotate(-24f)
                vectorRect.set(-r * 0.96f, -r * 0.24f, r * 0.96f, r * 0.24f)
                canvas.drawArc(vectorRect, -18f, 216f, false, p)
                canvas.restore()
            }
        }
    }

    private class WalletStickersOverlayView(context: Context) : View(context) {
        private var stickers: List<BalgramWalletCardConfig.CardSticker> = emptyList()
        private var isLightCard: Boolean = false

        fun updateStickers(next: List<BalgramWalletCardConfig.CardSticker>, isLight: Boolean) {
            stickers = next
            isLightCard = isLight
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (stickers.isEmpty() || width <= 0 || height <= 0) return
            val baseRadius = height * 0.088f
            val inkColor = if (isLightCard) 0xB80F172A.toInt() else 0xC8FFFFFF.toInt()
            for (s in stickers) {
                val cx = s.xNorm * width
                val cy = s.yNorm * height
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(s.rotation)
                drawVectorSticker(canvas, s.glyph, baseRadius * s.scale, inkColor)
                canvas.restore()
            }
        }
    }
}
