package com.balgram.pure.smarttext

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.text.Editable
import android.text.Layout
import android.text.Spannable
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.ClickableSpan
import android.text.style.URLSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.theme.PureThemeManager
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.ChatMessageCell
import org.telegram.ui.Components.EditTextBoldCursor
import org.telegram.ui.Components.FormattedDateSpan
import org.telegram.ui.Components.TextStyleSpan
import org.telegram.ui.Components.URLSpanMono
import org.telegram.utils.code.highlight.CodeHighlighting
import java.lang.ref.WeakReference

/**
 * Clickable span marking detected prices, units, and timezone strings inside messages.
 * Drawn with a soft rounded pill background behind text by [SmartTextHelper.drawUnderlines].
 */
class SmartTextSpan(val match: SmartConverterEngine.SmartMatch) : ClickableSpan() {
    override fun onClick(widget: View) {
        // Handled via ChatActivity.didPressMessageUrl -> SmartTextHelper.handleSpanClick
    }

    override fun updateDrawState(ds: TextPaint) {
        // Leave text color & standard underline untouched.
    }
}

/**
 * Bridges SmartConverterEngine into MessageObject, ChatMessageCell, and ChatActivityEnterView:
 * - Soft rounded pill highlight behind detected prices/units/timezones in messages
 * - Compact floating tooltip-bubble with arrow strictly above tapped span
 * - Strictly inline gray ghost-text calculation/conversion after `=` inside the input field
 */
object SmartTextHelper {

    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val pillRect = RectF()
    private val ghostPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)

    // Inline input state (keyed to current active EditText via WeakReference)
    private var lastInlineRef: WeakReference<EditText>? = null
    private var lastInlineMatch: SmartConverterEngine.SmartMatch? = null
    private var lastInlineHitRect = RectF()
    private var inlineTapDown = false

    // Last accepted inline value for one-shot Backspace undo
    private var lastAcceptedRef: WeakReference<EditText>? = null
    private var lastAcceptedStart: Int = -1
    private var lastAcceptedInserted: String = ""
    private var applyingInlineEdit: Boolean = false
    private val attachedWatchers = java.util.WeakHashMap<EditText, Boolean>()

    // Compact tooltip state
    private var activeTooltip: PopupWindow? = null

    @JvmStatic
    @JvmOverloads
    fun annotateMessageSpannable(spannable: Spannable?, messageId: Int = 0) {
        if (spannable == null || spannable.length < 2) return
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isSmartHighlightEnabled()) return

        val existing = spannable.getSpans(0, spannable.length, SmartTextSpan::class.java)
        if (existing != null && existing.isNotEmpty()) return

        val matches = SmartConverterEngine.findMessageHighlights(messageId, spannable)
        if (matches.isEmpty()) return
        CurrencyRatesCache.refreshIfStale(false)

        val urlSpans = spannable.getSpans(0, spannable.length, URLSpan::class.java)
        val monoSpans = spannable.getSpans(0, spannable.length, URLSpanMono::class.java)
        val codeSpans = spannable.getSpans(0, spannable.length, CodeHighlighting.Span::class.java)
        val styleSpans = spannable.getSpans(0, spannable.length, TextStyleSpan::class.java)
        val dateSpans = spannable.getSpans(0, spannable.length, FormattedDateSpan::class.java)

        fun overlapsRange(start: Int, end: Int, spans: Array<*>?): Boolean {
            if (spans == null || spans.isEmpty()) return false
            for (sp in spans) {
                if (sp == null) continue
                val s = spannable.getSpanStart(sp)
                val e = spannable.getSpanEnd(sp)
                if (s >= 0 && e > s && start < e && end > s) return true
            }
            return false
        }

        fun overlapsSpoiler(start: Int, end: Int): Boolean {
            if (styleSpans == null || styleSpans.isEmpty()) return false
            for (sp in styleSpans) {
                if (sp != null && sp.isSpoiler) {
                    val s = spannable.getSpanStart(sp)
                    val e = spannable.getSpanEnd(sp)
                    if (s >= 0 && e > s && start < e && end > s) return true
                }
            }
            return false
        }

        for (match in matches) {
            if (match.start < 0 || match.end > spannable.length || match.start >= match.end) continue
            if (overlapsRange(match.start, match.end, urlSpans)) continue
            if (overlapsRange(match.start, match.end, monoSpans)) continue
            if (overlapsRange(match.start, match.end, codeSpans)) continue
            if (overlapsRange(match.start, match.end, dateSpans)) continue
            if (overlapsSpoiler(match.start, match.end)) continue
            spannable.setSpan(SmartTextSpan(match), match.start, match.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * Draws soft rounded translucent highlight pills (cornerRadius = 6dp, ~3dp horizontal padding)
     * behind detected prices, units, and timezones inside message layouts.
     */
    @JvmStatic
    fun drawUnderlines(canvas: Canvas?, layout: Layout?, baseColor: Int, alpha: Float) {
        if (canvas == null || layout == null || alpha <= 0.01f) return
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isSmartHighlightEnabled()) return
        val text = layout.text
        if (text !is Spanned || text.isEmpty()) return
        val spans = text.getSpans(0, text.length, SmartTextSpan::class.java)
        if (spans == null || spans.isEmpty()) return

        val padH = AndroidUtilities.dpf2(3f)
        val radius = AndroidUtilities.dpf2(6f)
        val padTopExtra = AndroidUtilities.dpf2(0.5f)
        val padBotExtra = AndroidUtilities.dpf2(1f)
        val textSize = layout.paint?.textSize ?: AndroidUtilities.dpf2(15f)
        val effectiveAlpha = (38f * alpha).toInt().coerceIn(0, 64)
        pillPaint.color = Color.argb(
            effectiveAlpha,
            Color.red(baseColor),
            Color.green(baseColor),
            Color.blue(baseColor)
        )

        for (span in spans) {
            val start = text.getSpanStart(span)
            val end = text.getSpanEnd(span)
            if (start < 0 || end <= start || end > text.length) continue
            val lineStart = layout.getLineForOffset(start)
            val lineEnd = layout.getLineForOffset(end)
            for (line in lineStart..lineEnd) {
                val left: Float
                val right: Float
                if (lineStart == lineEnd) {
                    val x1 = layout.getPrimaryHorizontal(start)
                    val x2 = layout.getPrimaryHorizontal(end)
                    left = minOf(x1, x2)
                    right = maxOf(x1, x2)
                } else {
                    val lineLeft = layout.getLineLeft(line)
                    val lineRight = layout.getLineRight(line)
                    val isRtl = layout.getParagraphDirection(line) == Layout.DIR_RIGHT_TO_LEFT
                    when (line) {
                        lineStart -> {
                            val startX = layout.getPrimaryHorizontal(start)
                            if (isRtl) {
                                left = lineLeft
                                right = startX
                            } else {
                                left = startX
                                right = lineRight
                            }
                        }
                        lineEnd -> {
                            val endX = layout.getPrimaryHorizontal(end)
                            if (isRtl) {
                                left = endX
                                right = lineRight
                            } else {
                                left = lineLeft
                                right = endX
                            }
                        }
                        else -> {
                            left = lineLeft
                            right = lineRight
                        }
                    }
                }
                val drawLeft = minOf(left, right) - padH
                val drawRight = maxOf(left, right) + padH
                if (drawRight - drawLeft < 4f) continue
                val baseline = layout.getLineBaseline(line).toFloat()
                val top = maxOf(layout.getLineTop(line).toFloat(), baseline - textSize * 0.96f - padTopExtra)
                val bottom = minOf(layout.getLineBottom(line).toFloat(), baseline + textSize * 0.24f + padBotExtra)
                pillRect.set(drawLeft, top, drawRight, bottom)
                canvas.drawRoundRect(pillRect, radius, radius, pillPaint)
            }
        }
    }

    // --- Inline `=` ghost text inside EditText ---

    @JvmStatic
    fun onInlineSelectionChanged(editText: EditText?) {
        if (editText == null) return
        if (lastInlineRef?.get() === editText) {
            editText.invalidate()
        }
    }

    @JvmStatic
    fun drawInlineInputHint(editText: EditText?, canvas: Canvas?) {
        if (editText == null || canvas == null) return
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isSmartInputEnabled()) {
            clearInlineState(editText)
            return
        }
        ensureInlineWatcher(editText)
        val text = editText.text
        val layout = editText.layout
        val selStart = editText.selectionStart
        val selEnd = editText.selectionEnd
        if (text.isNullOrEmpty() || layout == null || selStart != selEnd || selStart <= 0 || selStart > text.length) {
            clearInlineState(editText)
            return
        }
        if (text[selStart - 1] != '=') {
            clearInlineState(editText)
            return
        }
        if (selStart < text.length && text[selStart] != '\n' && text[selStart] != '\r') {
            clearInlineState(editText)
            return
        }

        CurrencyRatesCache.refreshIfStale(false)
        val match = SmartConverterEngine.findInlineEqualsMatch(text, selStart)
        if (match == null) {
            clearInlineState(editText)
            return
        }

        val line = layout.getLineForOffset(selStart)
        val eqX = layout.getPrimaryHorizontal(selStart)
        val baseline = layout.getLineBaseline(line).toFloat()
        val lineTop = layout.getLineTop(line).toFloat()
        val lineBottom = layout.getLineBottom(line).toFloat()

        val offsetY = if (editText is EditTextBoldCursor) editText.offsetY else 0f
        val ox = editText.totalPaddingLeft.toFloat()
        val oy = editText.totalPaddingTop.toFloat() + offsetY

        val ghostText = match.primaryResult
        ghostPaint.set(editText.paint)
        val baseTextColor = editText.currentTextColor
        ghostPaint.color = Color.argb(
            128,
            Color.red(baseTextColor),
            Color.green(baseTextColor),
            Color.blue(baseTextColor)
        )

        val gap = AndroidUtilities.dpf2(3f)
        val drawX = ox + eqX + gap
        val drawY = oy + baseline
        val rightLimit = (editText.scrollX + editText.width - editText.totalPaddingRight).toFloat()
        val availWidth = rightLimit - drawX

        val drawnText: CharSequence = if (availWidth > AndroidUtilities.dpf2(16f)) {
            TextUtils.ellipsize(ghostText, ghostPaint, availWidth, TextUtils.TruncateAt.END)
        } else {
            ""
        }

        if (drawnText.isNotEmpty()) {
            canvas.drawText(drawnText, 0, drawnText.length, drawX, drawY, ghostPaint)
            val measuredW = ghostPaint.measureText(drawnText, 0, drawnText.length)
            val hitWidth = maxOf(measuredW + AndroidUtilities.dpf2(16f), AndroidUtilities.dpf2(56f))
            lastInlineRef = WeakReference(editText)
            lastInlineMatch = match
            lastInlineHitRect.set(
                ox + eqX - AndroidUtilities.dpf2(4f),
                oy + lineTop - AndroidUtilities.dpf2(4f),
                ox + eqX + hitWidth,
                oy + lineBottom + AndroidUtilities.dpf2(4f)
            )
        } else {
            clearInlineState(editText)
        }
    }

    @JvmStatic
    fun handleInlineInputTouch(editText: EditText?, event: MotionEvent?): Boolean {
        if (editText == null || event == null) return false
        val match = lastInlineMatch ?: return false
        if (lastInlineRef?.get() !== editText) return false
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isSmartInputEnabled()) return false

        val x = event.x + editText.scrollX
        val y = event.y + editText.scrollY
        val inside = lastInlineHitRect.contains(x, y)

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (inside) {
                    inlineTapDown = true
                    return true
                }
                inlineTapDown = false
            }
            MotionEvent.ACTION_MOVE -> {
                if (inlineTapDown && !inside) {
                    inlineTapDown = false
                }
                if (inlineTapDown) return true
            }
            MotionEvent.ACTION_CANCEL -> {
                inlineTapDown = false
            }
            MotionEvent.ACTION_UP -> {
                if (inlineTapDown) {
                    inlineTapDown = false
                    if (inside) {
                        if (acceptInlineMatch(editText, match)) {
                            return true
                        }
                    }
                }
            }
        }
        return false
    }

    private fun acceptInlineMatch(editText: EditText, match: SmartConverterEngine.SmartMatch): Boolean {
        val ed = editText.text ?: return false
        val cursor = editText.selectionStart
        if (cursor <= 0 || cursor > ed.length || ed[cursor - 1] != '=') return false
        val insert = match.insertValue
        applyingInlineEdit = true
        try {
            ed.insert(cursor, insert)
            editText.setSelection((cursor + insert.length).coerceAtMost(ed.length))
            lastAcceptedRef = WeakReference(editText)
            lastAcceptedStart = cursor
            lastAcceptedInserted = insert
            editText.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            clearInlineState(editText)
            editText.invalidate()
        } finally {
            applyingInlineEdit = false
        }
        return true
    }

    private fun clearAcceptedState() {
        lastAcceptedRef = null
        lastAcceptedStart = -1
        lastAcceptedInserted = ""
    }

    /**
     * Handles Space (accepts active inline `=` suggestion) and Backspace (one-shot undo of accepted suggestion).
     */
    @JvmStatic
    fun handleInlineInputKey(editText: EditText?, keyCode: Int, event: KeyEvent?): Boolean {
        if (editText == null || event == null || event.action != KeyEvent.ACTION_DOWN) return false
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isSmartInputEnabled()) return false
        if (keyCode == KeyEvent.KEYCODE_SPACE) {
            val match = lastInlineMatch
            if (match != null && lastInlineRef?.get() === editText) {
                return acceptInlineMatch(editText, match)
            }
        } else if (keyCode == KeyEvent.KEYCODE_DEL) {
            val ed = editText.text
            val selStart = editText.selectionStart
            val selEnd = editText.selectionEnd
            val inserted = lastAcceptedInserted
            val start = lastAcceptedStart
            if (ed != null && selStart == selEnd &&
                lastAcceptedRef?.get() === editText &&
                inserted.isNotEmpty() && start > 0 &&
                selStart == start + inserted.length &&
                selStart <= ed.length &&
                ed[start - 1] == '=' &&
                ed.subSequence(start, selStart).toString() == inserted
            ) {
                applyingInlineEdit = true
                try {
                    ed.delete(start, selStart)
                    editText.setSelection(start.coerceIn(0, ed.length))
                    clearAcceptedState()
                    editText.invalidate()
                    return true
                } finally {
                    applyingInlineEdit = false
                }
            }
        }
        return false
    }

    private fun ensureInlineWatcher(editText: EditText) {
        if (attachedWatchers.containsKey(editText)) return
        attachedWatchers[editText] = true
        editText.addTextChangedListener(object : TextWatcher {
            private var pendingAcceptMatch: SmartConverterEngine.SmartMatch? = null
            private var pendingAcceptPos: Int = -1
            private var pendingUndoStart: Int = -1
            private var pendingUndoEnd: Int = -1

            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {
                pendingAcceptMatch = null
                pendingAcceptPos = -1
                pendingUndoStart = -1
                pendingUndoEnd = -1
                if (applyingInlineEdit || s == null || !BalgramConfig.isInitialized() || !BalgramConfig.isSmartInputEnabled()) return

                // Space typed right after '=' (IME commitText(" ") path)
                if (count == 0 && after == 1) {
                    val match = lastInlineMatch
                    if (match != null && lastInlineRef?.get() === editText && start > 0 && start <= s.length && s[start - 1] == '=') {
                        pendingAcceptMatch = match
                        pendingAcceptPos = start
                    }
                    return
                }

                // Backspace right at the end of last accepted inline insertion (IME deleteSurroundingText path)
                val inserted = lastAcceptedInserted
                val accStart = lastAcceptedStart
                if (count == 1 && after == 0 &&
                    lastAcceptedRef?.get() === editText &&
                    inserted.length > 1 && accStart > 0 &&
                    start == accStart + inserted.length - 1 &&
                    accStart + inserted.length <= s.length &&
                    s[accStart - 1] == '=' &&
                    s.subSequence(accStart, accStart + inserted.length).toString() == inserted
                ) {
                    pendingUndoStart = accStart
                    pendingUndoEnd = start
                } else {
                    clearAcceptedState()
                }
            }

            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (applyingInlineEdit || s == null) return
                if (pendingAcceptMatch != null && pendingAcceptPos == start && count == 1 && start < s.length && s[start] != ' ') {
                    pendingAcceptMatch = null
                }
            }

            override fun afterTextChanged(s: Editable?) {
                if (applyingInlineEdit || s == null) return
                val match = pendingAcceptMatch
                val pos = pendingAcceptPos
                if (match != null && pos > 0 && pos < s.length && s[pos] == ' ' && s[pos - 1] == '=') {
                    pendingAcceptMatch = null
                    val insert = match.insertValue
                    applyingInlineEdit = true
                    try {
                        s.replace(pos, pos + 1, insert)
                        editText.setSelection((pos + insert.length).coerceAtMost(s.length))
                        lastAcceptedRef = WeakReference(editText)
                        lastAcceptedStart = pos
                        lastAcceptedInserted = insert
                        editText.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        clearInlineState(editText)
                        editText.invalidate()
                    } finally {
                        applyingInlineEdit = false
                    }
                    return
                }
                if (pendingUndoStart >= 0 && pendingUndoEnd > pendingUndoStart && pendingUndoEnd <= s.length) {
                    val uStart = pendingUndoStart
                    val uEnd = pendingUndoEnd
                    pendingUndoStart = -1
                    pendingUndoEnd = -1
                    applyingInlineEdit = true
                    try {
                        s.delete(uStart, uEnd)
                        editText.setSelection(uStart.coerceIn(0, s.length))
                        clearAcceptedState()
                        editText.invalidate()
                    } finally {
                        applyingInlineEdit = false
                    }
                }
            }
        })
    }

    private fun clearInlineState(editText: EditText?) {
        if (editText == null || lastInlineRef?.get() === editText) {
            lastInlineMatch = null
            lastInlineHitRect.setEmpty()
            inlineTapDown = false
        }
    }

    // --- Compact tooltip-bubble on tapped message pill ---

    @JvmStatic
    fun handleSpanClick(fragment: BaseFragment?, span: Any?): Boolean =
        handleSpanClick(fragment, null, span)

    @JvmStatic
    fun handleSpanClick(fragment: BaseFragment?, cell: ChatMessageCell?, span: Any?): Boolean {
        if (span !is SmartTextSpan) return false
        val context = fragment?.parentActivity ?: fragment?.context ?: return false
        val anchor = cell ?: fragment?.fragmentView ?: return false
        val rect = computeSpanScreenRect(cell, span)
        showCompactTooltip(context, anchor, span.match, rect)
        return true
    }

    @JvmStatic
    fun dismissActiveTooltip() {
        val popup = activeTooltip ?: return
        activeTooltip = null
        try {
            val v = popup.contentView
            if (v != null && popup.isShowing) {
                v.animate().alpha(0f).scaleX(0.95f).scaleY(0.95f).setDuration(110L).withEndAction {
                    try {
                        popup.dismiss()
                    } catch (_: Throwable) {
                    }
                }.start()
            } else {
                popup.dismiss()
            }
        } catch (_: Throwable) {
        }
    }

    private fun computeSpanScreenRect(cell: ChatMessageCell?, span: SmartTextSpan): RectF? {
        if (cell == null) return null
        val msg = cell.messageObject ?: return null
        val loc = IntArray(2)
        cell.getLocationOnScreen(loc)

        // Search normal message text layout blocks first
        val textBlocks = msg.textLayoutBlocks
        if (textBlocks != null) {
            findSpanRectInBlocks(
                textBlocks,
                span,
                loc[0] + cell.textX.toFloat(),
                loc[1] + cell.textY.toFloat(),
                cell
            )?.let { return it }
        }
        // Then search caption layout blocks
        val capLayout = cell.captionLayout
        if (capLayout != null && capLayout.textLayoutBlocks != null) {
            findSpanRectInBlocks(
                capLayout.textLayoutBlocks,
                span,
                loc[0] + cell.getBalgramCaptionX(),
                loc[1] + cell.captionY,
                cell
            )?.let { return it }
        }
        return null
    }

    private fun findSpanRectInBlocks(
        blocks: ArrayList<org.telegram.messenger.MessageObject.TextLayoutBlock>,
        span: SmartTextSpan,
        baseX: Float,
        baseY: Float,
        cell: ChatMessageCell
    ): RectF? {
        val tp = cell.transitionParams
        for (block in blocks) {
            val layout = block.textLayout ?: continue
            val t = layout.text as? Spanned ?: continue
            val s = t.getSpanStart(span)
            val e = t.getSpanEnd(span)
            if (s < 0 || e <= s) continue
            val line = layout.getLineForOffset(s)
            val lineEndOff = layout.getLineEnd(line).coerceAtMost(e)
            val x1 = layout.getPrimaryHorizontal(s)
            val x2 = layout.getPrimaryHorizontal(lineEndOff)
            val blockYOffset = block.textYOffset(blocks, tp)
            val left = baseX + minOf(x1, x2)
            val right = baseX + maxOf(x1, x2)
            val top = baseY + blockYOffset + layout.getLineTop(line)
            val bottom = baseY + blockYOffset + layout.getLineBottom(line)
            return RectF(left, top, right, bottom)
        }
        return null
    }

    @JvmStatic
    fun showCompactTooltip(
        context: Context,
        anchor: View,
        match: SmartConverterEngine.SmartMatch,
        spanScreenRect: RectF?
    ) {
        dismissActiveTooltip()

        val isCustom = BalgramConfig.isInitialized() && BalgramConfig.getDesignStyle() != BalgramConfig.DesignStyle.CLASSIC
        val palette = if (isCustom) PureThemeManager.getActivePalette() else null
        val isDark = Theme.isCurrentThemeDark()
        val bgColor = palette?.surfaceElevated ?: if (isDark) 0xFF1F1F24.toInt() else 0xFFFFFFFF.toInt()
        val borderColor = palette?.divider ?: PureThemePalette.withAlpha(
            if (isDark) Color.WHITE else Color.BLACK,
            if (isDark) 0x24 else 0x12
        )
        val textPrimary = palette?.textPrimary ?: if (isDark) 0xFFFFFFFF.toInt() else 0xFF141416.toInt()
        val textSecondary = palette?.textSecondary ?: if (isDark) 0xFFA1A1AA.toInt() else 0xFF6B7280.toInt()

        val primaryDisplay = if (match.kind == SmartConverterEngine.MatchKind.CURRENCY) {
            "≈ ${match.primaryResult}"
        } else {
            match.primaryResult
        }

        val content = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(9f), AndroidUtilities.dp(16f), AndroidUtilities.dp(9f))
        }
        content.addView(TextView(context).apply {
            text = primaryDisplay
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
            includeFontPadding = true
            maxLines = 1
            ellipsize = null
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        content.addView(TextView(context).apply {
            text = match.rawText
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
            setTextColor(textSecondary)
            maxLines = 1
            ellipsize = null
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(1f)
        })

        val arrowW = AndroidUtilities.dp(12f)
        val arrowH = AndroidUtilities.dp(6f)
        val radius = AndroidUtilities.dpf2(12f)
        val tooltipRoot = TooltipBubbleLayout(context, bgColor, borderColor, radius, arrowW.toFloat(), arrowH.toFloat()).apply {
            addView(content, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            elevation = AndroidUtilities.dp(8f).toFloat()
            isClickable = true
            isFocusable = true
        }

        val popup = PopupWindow(
            tooltipRoot,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            false
        ).apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            isOutsideTouchable = true
            isTouchable = true
            isClippingEnabled = false
            setOnDismissListener {
                if (activeTooltip === this) activeTooltip = null
            }
        }

        tooltipRoot.setOnClickListener {
            AndroidUtilities.addToClipboard(match.insertValue)
            Toast.makeText(
                context,
                BalgramLocale.tr("Скопировано", "Copied"),
                Toast.LENGTH_SHORT
            ).show()
            dismissActiveTooltip()
        }

        val dm = context.resources.displayMetrics
        val screenW = dm.widthPixels
        val marginH = AndroidUtilities.dp(10f)
        val maxTooltipW = (screenW - marginH * 2).coerceAtLeast(AndroidUtilities.dp(120f))

        tooltipRoot.measure(
            View.MeasureSpec.makeMeasureSpec(maxTooltipW, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.AT_MOST)
        )
        val bubbleW = tooltipRoot.measuredWidth + AndroidUtilities.dp(4f)
        val bubbleH = tooltipRoot.measuredHeight
        popup.width = bubbleW.coerceAtMost(maxTooltipW)
        popup.height = bubbleH

        val targetX: Float
        val targetTop: Float
        val targetBottom: Float
        if (spanScreenRect != null) {
            targetX = spanScreenRect.centerX()
            targetTop = spanScreenRect.top
            targetBottom = spanScreenRect.bottom
        } else {
            val loc = IntArray(2)
            anchor.getLocationOnScreen(loc)
            targetX = loc[0] + anchor.width / 2f
            targetTop = loc[1] + anchor.height * 0.35f
            targetBottom = targetTop + AndroidUtilities.dp(24f)
        }

        val gap = AndroidUtilities.dp(6f)
        val minY = AndroidUtilities.statusBarHeight + AndroidUtilities.dp(8f)
        val placeAbove = (targetTop - bubbleH - gap) >= minY
        val popupY = if (placeAbove) {
            (targetTop - bubbleH - gap).toInt()
        } else {
            (targetBottom + gap).toInt().coerceAtMost(dm.heightPixels - bubbleH - AndroidUtilities.dp(12f))
        }
        val popupX = (targetX - bubbleW / 2f).toInt().coerceIn(marginH, (screenW - bubbleW - marginH).coerceAtLeast(marginH))
        val arrowOffsetX = (targetX - popupX).coerceIn(radius + arrowW * 0.7f, bubbleW - radius - arrowW * 0.7f)
        tooltipRoot.configureArrow(pointDown = placeAbove, arrowCenterX = arrowOffsetX)

        activeTooltip = popup
        tooltipRoot.alpha = 0f
        tooltipRoot.scaleX = 0.92f
        tooltipRoot.scaleY = 0.92f
        tooltipRoot.pivotX = arrowOffsetX
        tooltipRoot.pivotY = if (placeAbove) bubbleH.toFloat() else 0f

        try {
            popup.showAtLocation(anchor, Gravity.NO_GRAVITY, popupX, popupY)
            tooltipRoot.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150L).start()
        } catch (_: Throwable) {
            activeTooltip = null
        }
    }

    private class TooltipBubbleLayout(
        context: Context,
        bgColor: Int,
        borderColor: Int,
        private val radius: Float,
        private val arrowW: Float,
        private val arrowH: Float
    ) : FrameLayout(context) {

        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = bgColor
        }
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = AndroidUtilities.dpf2(0.8f)
            color = borderColor
        }
        private val bubblePath = Path()
        private val triPath = Path()
        private val bodyRect = RectF()
        private var pointDown = true
        private var arrowCenterX = 0f

        init {
            setWillNotDraw(false)
            configureArrow(pointDown = true, arrowCenterX = 0f)
        }

        fun configureArrow(pointDown: Boolean, arrowCenterX: Float) {
            this.pointDown = pointDown
            this.arrowCenterX = arrowCenterX
            val ah = arrowH.toInt()
            if (pointDown) {
                setPadding(0, 0, 0, ah)
            } else {
                setPadding(0, ah, 0, 0)
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return
            val padStroke = strokePaint.strokeWidth * 0.5f
            val bodyTop = if (pointDown) padStroke else arrowH
            val bodyBottom = if (pointDown) h - arrowH else h - padStroke
            bodyRect.set(padStroke, bodyTop, w - padStroke, bodyBottom)
            val cx = if (arrowCenterX > 0f) arrowCenterX else w / 2f
            val halfArrow = arrowW * 0.5f

            bubblePath.reset()
            bubblePath.addRoundRect(bodyRect, radius, radius, Path.Direction.CW)
            triPath.reset()
            if (pointDown) {
                triPath.moveTo(cx - halfArrow, bodyBottom - 1f)
                triPath.lineTo(cx, h - padStroke)
                triPath.lineTo(cx + halfArrow, bodyBottom - 1f)
                triPath.close()
            } else {
                triPath.moveTo(cx - halfArrow, bodyTop + 1f)
                triPath.lineTo(cx, padStroke)
                triPath.lineTo(cx + halfArrow, bodyTop + 1f)
                triPath.close()
            }
            bubblePath.op(triPath, Path.Op.UNION)
            canvas.drawPath(bubblePath, fillPaint)
            canvas.drawPath(bubblePath, strokePaint)
        }
    }
}
