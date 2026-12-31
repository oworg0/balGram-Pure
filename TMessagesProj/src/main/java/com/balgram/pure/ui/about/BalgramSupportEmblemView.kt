package com.balgram.pure.ui.about

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities

/**
 * Original minimalist vector emblem for balGram Pure support banner:
 * faceted crystal shield with stylized "bG" monogram and soft twinkling sparkles.
 * Completely original geometric design (no arrows).
 */
class BalgramSupportEmblemView(
    context: Context,
    private val foregroundColor: Int = Color.WHITE
) : View(context) {

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val path = Path()
    private val rect = RectF()

    private fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, r: Float, alpha: Int) {
        if (r <= 0.5f || alpha <= 0) return
        val inner = r * 0.28f
        path.reset()
        path.moveTo(cx, cy - r)
        path.lineTo(cx + inner, cy - inner)
        path.lineTo(cx + r, cy)
        path.lineTo(cx + inner, cy + inner)
        path.lineTo(cx, cy + r)
        path.lineTo(cx - inner, cy + inner)
        path.lineTo(cx - r, cy)
        path.lineTo(cx - inner, cy - inner)
        path.close()
        fillPaint.color = PureThemePalette.withAlpha(foregroundColor, alpha)
        canvas.drawPath(path, fillPaint)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.52f
        val cy = h * 0.52f
        val size = minOf(w, h) * 0.62f
        val half = size / 2f

        // Subtle outer halo glow ring
        fillPaint.color = PureThemePalette.withAlpha(foregroundColor, 0x1A)
        canvas.drawCircle(cx, cy, half * 1.38f, fillPaint)

        // Rotated rounded crystal backing
        canvas.save()
        canvas.rotate(-10f, cx, cy)
        rect.set(cx - half, cy - half, cx + half, cy + half)
        val corner = size * 0.28f
        fillPaint.color = PureThemePalette.withAlpha(foregroundColor, 0x24)
        canvas.drawRoundRect(rect, corner, corner, fillPaint)

        strokePaint.color = PureThemePalette.withAlpha(foregroundColor, 0x55)
        strokePaint.strokeWidth = AndroidUtilities.dpf2(1.4f)
        canvas.drawRoundRect(rect, corner, corner, strokePaint)

        // Facet highlight arc inside crystal
        rect.inset(size * 0.14f, size * 0.14f)
        strokePaint.color = PureThemePalette.withAlpha(foregroundColor, 0x2E)
        strokePaint.strokeWidth = AndroidUtilities.dpf2(1f)
        canvas.drawRoundRect(rect, corner * 0.68f, corner * 0.68f, strokePaint)

        // Monogram "bG"
        textPaint.color = foregroundColor
        textPaint.textSize = size * 0.44f
        val fm = textPaint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) / 2f
        canvas.drawText("bG", cx, baseline, textPaint)
        canvas.restore()

        // Minimalist sparkles around emblem
        drawFourPointStar(canvas, cx - half * 1.28f, cy - half * 0.90f, AndroidUtilities.dpf2(6.5f), 0xCC)
        drawFourPointStar(canvas, cx + half * 1.15f, cy - half * 1.05f, AndroidUtilities.dpf2(4.5f), 0xA8)
        drawFourPointStar(canvas, cx + half * 1.25f, cy + half * 0.72f, AndroidUtilities.dpf2(5.5f), 0x99)
        fillPaint.color = PureThemePalette.withAlpha(foregroundColor, 0x90)
        canvas.drawCircle(cx - half * 1.02f, cy + half * 1.05f, AndroidUtilities.dpf2(2.1f), fillPaint)
    }
}
