package com.balgram.pure.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.AlertDialog
import java.util.Locale

/**
 * Unified HSV + HEX color picker dialog styled for the active PureTheme.
 * Based on the round video flash color picker:
 * - Rounded color preview strip
 * - Rounded 2D Saturation / Value panel
 * - Rainbow Hue pill slider
 * - Monospace #RRGGBB EditText (accepts with or without '#', validates inline)
 * - Optional Reset neutral button + Cancel / Save actions
 */
object PureColorPickerDialog {

    private val HEX_6_REGEX = Regex("^[0-9a-fA-F]{6}$")

    @JvmStatic
    @JvmOverloads
    fun show(
        context: Context,
        initialColor: Int,
        title: String? = null,
        resetLabel: String? = null,
        onReset: (() -> Unit)? = null,
        onSaved: (Int) -> Unit
    ) {
        val opaqueInitial = initialColor or 0xFF000000.toInt()
        val hsv = FloatArray(3)
        Color.colorToHSV(opaqueInitial, hsv)

        var updatingHex = false
        var updatingFromHex = false
        var currentHexValid = true

        val isOldClassic = BalgramSettingsUi.isOldClassic()
        val cornerDp = if (isOldClassic) 2f else 12f
        val cornerPx = AndroidUtilities.dpf2(cornerDp)
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textHint = BalgramSettingsUi.textHint()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val inputSurface = BalgramSettingsUi.elevatedSurfaceColor()
        val borderColor = PureThemePalette.withAlpha(textPrimary, 0x26)
        val dangerColor = BalgramSettingsUi.dangerColor()

        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(4f)
            )
        }

        fun buildPreviewDrawable(color: Int): GradientDrawable {
            return GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = cornerPx
                setColor(color or 0xFF000000.toInt())
                setStroke(AndroidUtilities.dp(1f), borderColor)
            }
        }

        val preview = View(context).apply {
            background = buildPreviewDrawable(opaqueInitial)
        }
        wrap.addView(
            preview,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(40f))
        )

        lateinit var svPanel: View
        lateinit var hueBar: View

        val hexLabel = TextView(context).apply {
            text = BalgramLocale.tr("HEX-код цвета", "HEX color code")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setTextColor(textSecondary)
        }

        val hexInput = EditText(context).apply {
            setSingleLine(true)
            hint = "#10B981"
            setText(formatHex(opaqueInitial))
            setSelection(text.length)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setTextColor(textPrimary)
            setHintTextColor(textHint)
            typeface = Typeface.MONOSPACE
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters = arrayOf(InputFilter.LengthFilter(7))
            setPadding(
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(10f)
            )
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = AndroidUtilities.dpf2(if (isOldClassic) 2f else 10f)
                setColor(inputSurface)
            }
        }

        val errorText = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11.5f)
            setTextColor(dangerColor)
            visibility = View.GONE
            text = BalgramLocale.tr(
                "Введите 6 HEX-символов (например, #10B981)",
                "Enter 6 HEX characters (e.g. #10B981)"
            )
        }

        fun updateInputStroke(valid: Boolean) {
            val bg = hexInput.background as? GradientDrawable ?: return
            if (valid) {
                bg.setStroke(0, Color.TRANSPARENT)
            } else {
                bg.setStroke(AndroidUtilities.dp(1.2f), dangerColor)
            }
        }

        fun syncVisuals(updateHexText: Boolean) {
            val c = Color.HSVToColor(hsv) or 0xFF000000.toInt()
            preview.background = buildPreviewDrawable(c)
            svPanel.invalidate()
            hueBar.invalidate()
            if (updateHexText && !updatingFromHex) {
                updatingHex = true
                val hex = formatHex(c)
                hexInput.setText(hex)
                hexInput.setSelection(hex.length)
                updatingHex = false
                currentHexValid = true
                errorText.visibility = View.GONE
                updateInputStroke(true)
            }
        }

        svPanel = object : View(context) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = AndroidUtilities.dpf2(0.8f)
                color = borderColor
            }
            private val cursorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = AndroidUtilities.dpf2(2.2f)
                color = Color.WHITE
            }
            private val cursorShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = AndroidUtilities.dpf2(1.2f)
                color = 0x88000000.toInt()
            }

            override fun onDraw(canvas: Canvas) {
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val pureHue = Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f))
                val satShader = LinearGradient(0f, 0f, w, 0f, Color.WHITE, pureHue, Shader.TileMode.CLAMP)
                val valShader = LinearGradient(0f, 0f, 0f, h, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
                paint.shader = ComposeShader(satShader, valShader, PorterDuff.Mode.SRC_OVER)
                canvas.drawRoundRect(0f, 0f, w, h, cornerPx, cornerPx, paint)
                canvas.drawRoundRect(0.5f, 0.5f, w - 0.5f, h - 0.5f, cornerPx, cornerPx, borderPaint)
                val cx = (hsv[1] * w).coerceIn(0f, w)
                val cy = ((1f - hsv[2]) * h).coerceIn(0f, h)
                canvas.drawCircle(cx, cy, AndroidUtilities.dpf2(9.2f), cursorShadowPaint)
                canvas.drawCircle(cx, cy, AndroidUtilities.dpf2(8f), cursorPaint)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        if (width > 0 && height > 0) {
                            hsv[1] = (event.x / width.toFloat()).coerceIn(0f, 1f)
                            hsv[2] = (1f - event.y / height.toFloat()).coerceIn(0f, 1f)
                            syncVisuals(updateHexText = true)
                        }
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }
        wrap.addView(
            svPanel,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(170f)).apply {
                topMargin = AndroidUtilities.dp(12f)
            }
        )

        hueBar = object : View(context) {
            private val hueColors = intArrayOf(
                Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED
            )
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            private val thumbShadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = AndroidUtilities.dpf2(3.8f)
                color = 0x55000000
            }
            private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = AndroidUtilities.dpf2(2.4f)
                color = Color.WHITE
            }

            override fun onDraw(canvas: Canvas) {
                val w = width.toFloat()
                val h = height.toFloat()
                if (w <= 0f || h <= 0f) return
                val r = if (isOldClassic) AndroidUtilities.dpf2(2f) else h * 0.5f
                paint.shader = LinearGradient(0f, 0f, w, 0f, hueColors, null, Shader.TileMode.CLAMP)
                canvas.drawRoundRect(0f, 0f, w, h, r, r, paint)
                val cx = (hsv[0] / 360f * w).coerceIn(h * 0.42f, w - h * 0.42f)
                canvas.drawCircle(cx, h * 0.5f, h * 0.40f, thumbShadowPaint)
                canvas.drawCircle(cx, h * 0.5f, h * 0.40f, thumbPaint)
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                        parent?.requestDisallowInterceptTouchEvent(true)
                        if (width > 0) {
                            hsv[0] = ((event.x / width.toFloat()).coerceIn(0f, 1f)) * 360f
                            syncVisuals(updateHexText = true)
                        }
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
        }
        wrap.addView(
            hueBar,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(26f)).apply {
                topMargin = AndroidUtilities.dp(12f)
            }
        )

        wrap.addView(
            hexLabel,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(12f)
                bottomMargin = AndroidUtilities.dp(5f)
            }
        )

        hexInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                if (updatingHex) return
                val parsed = parseStrictHexRgb(s?.toString())
                if (parsed != null) {
                    currentHexValid = true
                    errorText.visibility = View.GONE
                    updateInputStroke(true)
                    updatingFromHex = true
                    Color.colorToHSV(parsed, hsv)
                    syncVisuals(updateHexText = false)
                    updatingFromHex = false
                } else {
                    currentHexValid = false
                    val nonEmpty = s?.toString()?.trim().orEmpty().isNotEmpty()
                    errorText.visibility = if (nonEmpty) View.VISIBLE else View.GONE
                    updateInputStroke(!nonEmpty)
                }
            }
        })
        wrap.addView(
            hexInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        wrap.addView(
            errorText,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(4f)
            }
        )

        val builder = AlertDialog.Builder(context)
            .setTitle(title ?: BalgramLocale.tr("Выбрать цвет", "Choose color"))
            .setView(wrap)
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save"), null)

        if (onReset != null) {
            builder.setNeutralButton(
                resetLabel ?: BalgramLocale.tr("Сбросить", "Reset")
            ) { _, _ ->
                onReset()
            }
        }

        val dialog = builder.create()
        dialog.setOnShowListener {
            val saveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            saveButton?.setOnClickListener {
                val parsedFromInput = parseStrictHexRgb(hexInput.text?.toString())
                if (!currentHexValid || parsedFromInput == null) {
                    errorText.visibility = View.VISIBLE
                    updateInputStroke(false)
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Неверный HEX-код (пример: #10B981)", "Invalid HEX code (e.g. #10B981)"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                val chosen = parsedFromInput or 0xFF000000.toInt()
                dialog.dismiss()
                onSaved(chosen)
            }
        }
        dialog.show()
    }

    @JvmStatic
    fun parseStrictHexRgb(input: String?): Int? {
        val cleaned = input?.trim()?.removePrefix("#").orEmpty()
        if (!HEX_6_REGEX.matches(cleaned)) return null
        return try {
            Color.parseColor("#$cleaned") or 0xFF000000.toInt()
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    fun formatHex(color: Int): String = String.format(Locale.US, "#%06X", color and 0xFFFFFF)
}
