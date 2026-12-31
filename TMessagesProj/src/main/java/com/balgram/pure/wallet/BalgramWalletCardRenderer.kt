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
    fun isCustomEnabled(): Boolean =
        BalgramWalletCardConfig.getStyle().enabled

    @JvmStatic
    fun shouldDrawStars(): Boolean {
        if (!isCustomEnabled()) return true
        val style = BalgramWalletCardConfig.getStyle()
        return style.sheenEnabled
    }

    @JvmStatic
    fun getRimDarkColor(fallback: Int): Int {
        if (!isCustomEnabled()) return fallback
        val style = BalgramWalletCardConfig.getStyle()
        return ColorUtils.blendARGB(style.startColor, Color.BLACK, 0.16f)
    }

    @JvmStatic
    fun getRimLightColor(fallback: Int): Int {
        if (!isCustomEnabled()) return fallback
        val style = BalgramWalletCardConfig.getStyle()
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            0xFFFFFFFF.toInt()
        } else {
            ColorUtils.blendARGB(style.endColor, Color.WHITE, 0.25f)
        }
    }

    @JvmStatic
    fun getSheetGradientColors(fallbackStart: Int, fallbackEnd: Int): IntArray {
        if (!isCustomEnabled()) return intArrayOf(fallbackStart, fallbackEnd)
        val style = BalgramWalletCardConfig.getStyle()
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
        if (!isCustomEnabled()) return fallback
        val style = BalgramWalletCardConfig.getStyle()
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            0x660F172A
        } else {
            0x55FFFFFF
        }
    }

    @JvmStatic
    fun getUnitTextColor(fallback: Int): Int {
        if (!isCustomEnabled()) return fallback
        val style = BalgramWalletCardConfig.getStyle()
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            ColorUtils.blendARGB(style.startColor, Color.BLACK, 0.28f)
        } else {
            ColorUtils.blendARGB(style.endColor, Color.WHITE, 0.58f)
        }
    }

    @JvmStatic
    fun getBalanceTextColor(fallback: Int): Int {
        if (!isCustomEnabled()) return fallback
        val style = BalgramWalletCardConfig.getStyle()
        return if (BalgramWalletCardConfig.isLightSurface(style)) 0xFF0F172A.toInt() else Color.WHITE
    }

    @JvmStatic
    fun getUsdTextColor(fallback: Int): Int {
        if (!isCustomEnabled()) return fallback
        val style = BalgramWalletCardConfig.getStyle()
        return if (BalgramWalletCardConfig.isLightSurface(style)) {
            0xFF475569.toInt()
        } else {
            ColorUtils.blendARGB(style.endColor, Color.WHITE, 0.70f)
        }
    }

    /**
     * Draws custom gradient + optional soft radial/sweep metallic sheen onto WalletCard2DMaterial's 336×205 canvas.
     */
    @JvmStatic
    fun drawCustomSurface(canvas: Canvas, width: Float, height: Float, shineRad: Float, lz: Float) {
        if (!isCustomEnabled()) return
        val style = BalgramWalletCardConfig.getStyle()

        val isLight = BalgramWalletCardConfig.isLightSurface(style)

        if (style.skinId.isNotBlank()
            && com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserSupporterOrHigher()
            && drawExclusiveSkin(canvas, style.skinId, width, height, shineRad, lz)
        ) {
            return
        }

        surfacePaint.reset()
        surfacePaint.isAntiAlias = true
        surfacePaint.style = Paint.Style.FILL
        surfacePaint.alpha = 255
        surfacePaint.color = style.startColor or 0xFF000000.toInt()
        canvas.drawRect(0f, 0f, width, height, surfacePaint)

        surfacePaint.color = Color.WHITE
        surfacePaint.alpha = 255
        surfacePaint.shader = LinearGradient(
            0f, 0f, width, height,
            intArrayOf(style.startColor or 0xFF000000.toInt(), ColorUtils.blendARGB(style.startColor or 0xFF000000.toInt(), style.endColor or 0xFF000000.toInt(), 0.52f), style.endColor or 0xFF000000.toInt()),
            floatArrayOf(0f, 0.48f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width, height, surfacePaint)
        surfacePaint.shader = null

        if (style.sheenEnabled) {
            sheenPaint.reset()
            sheenPaint.isAntiAlias = true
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

    private val skinPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val skinStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val skinPath = Path()

    /**
     * Draws one of the 6 exclusive illustrated Canvas skins (60fps, zero external images).
     */
    @JvmStatic
    fun drawExclusiveSkin(
        canvas: Canvas,
        skinId: String,
        w: Float,
        h: Float,
        shineRad: Float = 0.35f,
        lz: Float = 0.6f
    ): Boolean {
        val skin = BalgramWalletCardConfig.findExclusiveSkin(skinId) ?: return false
        val sx = w / 336f
        val sy = h / 205f
        val sc = minOf(sx, sy)

        // Reset shared paints every frame so translucent wave/facet fills never leak alpha into the base gradient.
        skinPaint.reset()
        skinPaint.isAntiAlias = true
        skinPaint.style = Paint.Style.FILL
        skinPaint.color = skin.startColor or 0xFF000000.toInt()
        skinPaint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, skinPaint)
        skinPaint.color = Color.WHITE
        skinPaint.alpha = 255

        skinStroke.reset()
        skinStroke.isAntiAlias = true
        skinStroke.style = Paint.Style.STROKE
        skinStroke.strokeCap = Paint.Cap.ROUND
        skinStroke.strokeJoin = Paint.Join.ROUND
        skinStroke.color = Color.WHITE
        skinStroke.alpha = 255

        when (skin.id) {
            "skin_emerald_waves" -> {
                // Deep jade base gradient
                skinPaint.style = Paint.Style.FILL
                skinPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(0xFF031F19.toInt(), 0xFF084B39.toInt(), 0xFF0D7A5B.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Ambient golden-emerald glow
                skinPaint.shader = RadialGradient(
                    w * 0.78f, h * 0.22f, w * 0.58f,
                    intArrayOf(0x5534D399, 0x22D4AF37, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Layered topographic liquid waves
                val waveColors = intArrayOf(0x3010B981, 0x45059669, 0x38D4AF37, 0x5534D399, 0x66FBBF24)
                for (i in 0 until 5) {
                    val baseY = h * (0.28f + i * 0.145f)
                    val amp = (14f + i * 3.5f) * sy
                    skinPath.rewind()
                    skinPath.moveTo(0f, baseY)
                    skinPath.cubicTo(
                        w * 0.26f, baseY - amp,
                        w * 0.48f, baseY + amp * 1.15f,
                        w * 0.74f, baseY - amp * 0.55f
                    )
                    skinPath.cubicTo(
                        w * 0.88f, baseY - amp * 1.1f,
                        w * 0.96f, baseY + amp * 0.4f,
                        w, baseY + amp * 0.1f
                    )
                    skinStroke.strokeWidth = (if (i == 2 || i == 4) 1.55f else 1.05f) * sc
                    skinStroke.color = waveColors[i]
                    canvas.drawPath(skinPath, skinStroke)

                    if (i % 2 == 0) {
                        skinPath.lineTo(w, h)
                        skinPath.lineTo(0f, h)
                        skinPath.close()
                        skinPaint.color = ColorUtils.setAlphaComponent(0xFF064E3B.toInt(), 0x38 - i * 6)
                        canvas.drawPath(skinPath, skinPaint)
                    }
                }
            }

            "skin_golden_constellation" -> {
                // Deep obsidian starfield
                skinPaint.style = Paint.Style.FILL
                skinPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(0xFF06070A.toInt(), 0xFF12131C.toInt(), 0xFF1E1929.toInt()),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Warm gold nebula
                skinPaint.shader = RadialGradient(
                    w * 0.65f, h * 0.35f, w * 0.52f,
                    intArrayOf(0x38E5B84B, 0x16B45309, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Subtle celestial ring
                skinStroke.strokeWidth = 0.9f * sc
                skinStroke.color = 0x26E5B84B
                canvas.drawCircle(w * 0.72f, h * 0.42f, 64f * sc, skinStroke)
                skinStroke.color = 0x18FDE68A
                canvas.drawCircle(w * 0.72f, h * 0.42f, 92f * sc, skinStroke)

                // Constellation nodes & lines
                val nx = floatArrayOf(0.14f, 0.28f, 0.41f, 0.56f, 0.68f, 0.80f, 0.90f, 0.52f, 0.74f, 0.22f, 0.84f)
                val ny = floatArrayOf(0.24f, 0.16f, 0.34f, 0.22f, 0.40f, 0.26f, 0.48f, 0.74f, 0.78f, 0.66f, 0.70f)
                val edges = arrayOf(
                    intArrayOf(0, 1), intArrayOf(1, 2), intArrayOf(2, 3), intArrayOf(3, 4),
                    intArrayOf(4, 5), intArrayOf(5, 6), intArrayOf(2, 7), intArrayOf(4, 7),
                    intArrayOf(4, 8), intArrayOf(6, 10), intArrayOf(7, 8), intArrayOf(0, 9), intArrayOf(8, 10)
                )
                skinStroke.strokeWidth = 0.95f * sc
                skinStroke.color = 0x55E5B84B
                for (e in edges) {
                    canvas.drawLine(nx[e[0]] * w, ny[e[0]] * h, nx[e[1]] * w, ny[e[1]] * h, skinStroke)
                }
                for (i in nx.indices) {
                    val px = nx[i] * w
                    val py = ny[i] * h
                    val r = (if (i % 3 == 0) 2.8f else 1.9f) * sc
                    skinPaint.color = 0x44FDE68A
                    canvas.drawCircle(px, py, r * 2.5f, skinPaint)
                    skinPaint.color = 0xFFFDE68A.toInt()
                    canvas.drawCircle(px, py, r, skinPaint)
                }
            }

            "skin_diamond_prism" -> {
                // Deep sapphire crystalline base
                skinPaint.style = Paint.Style.FILL
                skinPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(0xFF071A2B.toInt(), 0xFF0E3757.toInt(), 0xFF1D628E.toInt()),
                    floatArrayOf(0f, 0.50f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Faceted crystalline polygons with icy refraction highlights
                val facets = listOf(
                    floatArrayOf(0.55f, 0.0f, 0.85f, 0.0f, 0.72f, 0.44f) to 0x26BAE6FD,
                    floatArrayOf(0.85f, 0.0f, 1.0f, 0.25f, 0.72f, 0.44f) to 0x1A7DD3FC,
                    floatArrayOf(0.72f, 0.44f, 1.0f, 0.25f, 1.0f, 0.78f) to 0x2A38BDF8,
                    floatArrayOf(0.72f, 0.44f, 1.0f, 0.78f, 0.64f, 1.0f) to 0x18E0F2FE,
                    floatArrayOf(0.46f, 0.60f, 0.72f, 0.44f, 0.64f, 1.0f) to 0x24FFFFFF,
                    floatArrayOf(0.32f, 0.26f, 0.55f, 0.0f, 0.72f, 0.44f) to 0x14E0F2FE,
                    floatArrayOf(0.0f, 0.0f, 0.34f, 0.0f, 0.16f, 0.46f) to 0x1838BDF8,
                    floatArrayOf(0.0f, 0.58f, 0.36f, 0.82f, 0.12f, 1.0f) to 0x227DD3FC
                )
                skinStroke.strokeWidth = 0.85f * sc
                skinStroke.color = 0x45E0F2FE
                for ((pts, fillCol) in facets) {
                    skinPath.rewind()
                    skinPath.moveTo(pts[0] * w, pts[1] * h)
                    skinPath.lineTo(pts[2] * w, pts[3] * h)
                    skinPath.lineTo(pts[4] * w, pts[5] * h)
                    skinPath.close()
                    skinPaint.color = fillCol
                    canvas.drawPath(skinPath, skinPaint)
                    canvas.drawPath(skinPath, skinStroke)
                }

                // Icy prism sheen
                skinPaint.shader = LinearGradient(
                    0f, 0f, w, h * 0.8f,
                    intArrayOf(Color.TRANSPARENT, 0x33BAE6FD, Color.TRANSPARENT),
                    floatArrayOf(0.2f, 0.52f, 0.82f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null
            }

            "skin_cyber_horizon" -> {
                // Deep twilight sky gradient
                skinPaint.style = Paint.Style.FILL
                skinPaint.shader = LinearGradient(
                    0f, 0f, 0f, h,
                    intArrayOf(0xFF0E051F.toInt(), 0xFF2B0A4C.toInt(), 0xFF5A1058.toInt(), 0xFF120624.toInt()),
                    floatArrayOf(0f, 0.42f, 0.60f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                val horizonY = h * 0.60f
                val sunCx = w * 0.72f
                val sunR = 38f * sc

                // Sunset neon disc
                skinPaint.shader = LinearGradient(
                    sunCx, horizonY - sunR, sunCx, horizonY + sunR * 0.1f,
                    intArrayOf(0xFFFDE047.toInt(), 0xFFFB7185.toInt(), 0xFFEC4899.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.save()
                canvas.clipRect(0f, 0f, w, horizonY)
                canvas.drawCircle(sunCx, horizonY - sunR * 0.1f, sunR, skinPaint)
                skinPaint.shader = null
                // Horizontal retro scanlines across sun
                skinPaint.color = 0xCC2B0A4C.toInt()
                for (b in 0 until 4) {
                    val syBar = horizonY - (b * 8f + 5f) * sy
                    canvas.drawRect(sunCx - sunR, syBar, sunCx + sunR, syBar + (1.8f + b * 0.45f) * sy, skinPaint)
                }
                canvas.restore()

                // Horizon glow line
                skinStroke.strokeWidth = 2.0f * sc
                skinStroke.color = 0xCCFF4D9E.toInt()
                canvas.drawLine(0f, horizonY, w, horizonY, skinStroke)

                // Perspective neon grid below horizon
                skinStroke.strokeWidth = 0.95f * sc
                skinStroke.color = 0x66EC4899
                for (i in 1..6) {
                    val t = (i / 6f)
                    val gy = horizonY + t * t * (h - horizonY)
                    canvas.drawLine(0f, gy, w, gy, skinStroke)
                }
                skinStroke.color = 0x5538BDF8
                val vanishX = w * 0.58f
                for (i in -6..8) {
                    val botX = vanishX + i * 48f * sx
                    canvas.drawLine(vanishX, horizonY, botX, h, skinStroke)
                }
            }

            "skin_obsidian_crown" -> {
                // Dark silk obsidian base
                skinPaint.style = Paint.Style.FILL
                skinPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(0xFF070709.toInt(), 0xFF14141A.toInt(), 0xFF0B0B0F.toInt()),
                    floatArrayOf(0f, 0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Subtle diamond silk lattice ornament
                skinStroke.strokeWidth = 0.65f * sc
                skinStroke.color = 0x16FFFFFF
                val step = 28f * sc
                var gx = -h
                while (gx < w + h) {
                    canvas.drawLine(gx, 0f, gx + h, h, skinStroke)
                    canvas.drawLine(gx, h, gx + h, 0f, skinStroke)
                    gx += step
                }

                // Soft violet/emerald holographic edge glow
                skinPaint.shader = RadialGradient(
                    w * 0.25f, h * 0.22f, w * 0.58f,
                    intArrayOf(0x2E8B5CF6, Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = RadialGradient(
                    w * 0.85f, h * 0.82f, w * 0.52f,
                    intArrayOf(0x2C10B981, Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Subtle engraved crown emblem on upper-right area
                canvas.save()
                canvas.translate(w * 0.72f, h * 0.34f)
                skinPath.rewind()
                val cr = 20f * sc
                skinPath.moveTo(-cr, cr * 0.55f)
                skinPath.lineTo(-cr * 1.12f, -cr * 0.45f)
                skinPath.lineTo(-cr * 0.42f, 0f)
                skinPath.lineTo(0f, -cr * 0.72f)
                skinPath.lineTo(cr * 0.42f, 0f)
                skinPath.lineTo(cr * 1.12f, -cr * 0.45f)
                skinPath.lineTo(cr, cr * 0.55f)
                skinPath.close()
                skinStroke.strokeWidth = 1.6f * sc
                skinStroke.color = 0x77C4B5FD
                canvas.drawPath(skinPath, skinStroke)
                canvas.drawLine(-cr * 0.9f, cr * 0.82f, cr * 0.9f, cr * 0.82f, skinStroke)
                canvas.restore()

                // Holographic border sheen
                skinStroke.strokeWidth = 2.0f * sc
                skinStroke.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(0x998B5CF6.toInt(), 0x8838BDF8.toInt(), 0x9910B981.toInt(), 0x88E5B84B.toInt()),
                    floatArrayOf(0f, 0.33f, 0.66f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRoundRect(RectF(2f * sc, 2f * sc, w - 2f * sc, h - 2f * sc), 24f * sc, 24f * sc, skinStroke)
                skinStroke.shader = null
            }

            "skin_amethyst_silk" -> {
                // Deep velvet plum-amethyst base
                skinPaint.style = Paint.Style.FILL
                skinPaint.shader = LinearGradient(
                    0f, 0f, w, h,
                    intArrayOf(0xFF140624.toInt(), 0xFF2E1059.toInt(), 0xFF5B21B6.toInt()),
                    floatArrayOf(0f, 0.54f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Ambient rose-lavender silk glow
                skinPaint.shader = RadialGradient(
                    w * 0.76f, h * 0.24f, w * 0.62f,
                    intArrayOf(0x55E9D5FF, 0x28F472B6, Color.TRANSPARENT),
                    floatArrayOf(0f, 0.45f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null

                // Flowing layered silk ribbon folds
                val silkFills = intArrayOf(0x2A7C3AED, 0x34A855F7, 0x22F472B6, 0x2CC4B5FD)
                val silkRims = intArrayOf(0x50E9D5FF, 0x60F5D0FE, 0x48F9A8D4, 0x66FFFFFF)
                for (i in 0 until 4) {
                    val y0 = h * (0.24f + i * 0.165f)
                    val amp = (22f - i * 2.5f) * sy
                    skinPath.rewind()
                    skinPath.moveTo(-w * 0.04f, y0 + amp * 0.35f)
                    skinPath.cubicTo(
                        w * 0.28f, y0 - amp * 1.15f,
                        w * 0.54f, y0 + amp * 1.25f,
                        w * 1.04f, y0 - amp * 0.45f
                    )
                    skinStroke.strokeWidth = (if (i == 1 || i == 3) 1.35f else 0.95f) * sc
                    skinStroke.color = silkRims[i]
                    canvas.drawPath(skinPath, skinStroke)

                    skinPath.lineTo(w * 1.04f, h * 1.04f)
                    skinPath.lineTo(-w * 0.04f, h * 1.04f)
                    skinPath.close()
                    skinPaint.color = silkFills[i]
                    canvas.drawPath(skinPath, skinPaint)
                }

                // Delicate shimmering dust speckles
                val pxArr = floatArrayOf(0.18f, 0.32f, 0.58f, 0.72f, 0.84f, 0.46f, 0.90f, 0.64f)
                val pyArr = floatArrayOf(0.22f, 0.52f, 0.18f, 0.36f, 0.26f, 0.66f, 0.58f, 0.76f)
                for (i in pxArr.indices) {
                    val dx = pxArr[i] * w
                    val dy = pyArr[i] * h
                    val r = (if (i % 3 == 0) 2.2f else 1.4f) * sc
                    skinPaint.color = 0x33F5D0FE
                    canvas.drawCircle(dx, dy, r * 2.2f, skinPaint)
                    skinPaint.color = 0xDDFDF4FF.toInt()
                    canvas.drawCircle(dx, dy, r, skinPaint)
                }

                // Soft diagonal silk luster highlight
                skinPaint.shader = LinearGradient(
                    w * 0.05f, 0f, w * 0.88f, h * 0.85f,
                    intArrayOf(Color.TRANSPARENT, 0x26E9D5FF, Color.TRANSPARENT),
                    floatArrayOf(0.24f, 0.52f, 0.82f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, w, h, skinPaint)
                skinPaint.shader = null
            }

            else -> return false
        }

        // Dynamic tilt highlight sheen across all exclusive skins
        val cx = w * (0.48f + 0.14f * cos(shineRad))
        val cy = h * (0.42f + 0.14f * sin(shineRad))
        skinPaint.style = Paint.Style.FILL
        skinPaint.color = Color.WHITE
        skinPaint.alpha = 255
        skinPaint.shader = RadialGradient(
            cx, cy, w * 0.55f,
            intArrayOf(
                ColorUtils.setAlphaComponent(Color.WHITE, (0x16 + 0x16 * lz.coerceIn(0f, 1f)).toInt()),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h, skinPaint)
        skinPaint.shader = null
        skinPaint.colorFilter = null
        skinPaint.alpha = 255
        skinStroke.shader = null
        skinStroke.alpha = 255
        return true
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

        if (!isCustomEnabled()) {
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
