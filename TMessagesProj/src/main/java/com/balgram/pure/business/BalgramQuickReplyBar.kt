package com.balgram.pure.business

import android.content.Context
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.SimpleTextView
import org.telegram.ui.Components.ChatActivityEnterView
import org.telegram.ui.Components.LayoutHelper
import java.util.WeakHashMap

/**
 * Compact horizontal suggestion bar displayed directly above ChatActivityEnterView
 * when the user types "/" matching local Business Quick Replies (including /card).
 */
object BalgramQuickReplyBar {

    private class BarHolder(
        val scrollView: HorizontalScrollView,
        val rowLayout: LinearLayout,
        val enterView: ChatActivityEnterView,
        val layoutListener: View.OnLayoutChangeListener,
        var lastSignature: String = ""
    )

    private val holders = WeakHashMap<FrameLayout, BarHolder>()

    @JvmStatic
    fun update(
        contentView: FrameLayout?,
        enterView: ChatActivityEnterView?,
        mentionContainer: View?,
        rawText: CharSequence?,
        enabledMode: Boolean
    ) {
        if (contentView == null || enterView == null) return
        if (!enabledMode || !BalgramBusinessManager.isEnabled()) {
            hide(contentView)
            return
        }
        val matches = BalgramBusinessManager.getMatchingQuickReplies(rawText)
        if (matches.isEmpty()) {
            hide(contentView)
            return
        }

        val holder = getOrCreateHolder(contentView, enterView)
        val sig = matches.joinToString("|") { "${it.id}:${it.command}:${it.text}" }
        if (holder.lastSignature != sig) {
            holder.lastSignature = sig
            rebuildPills(contentView.context, holder, matches, enterView, contentView)
        }
        positionAboveInput(holder, mentionContainer)
        if (holder.scrollView.visibility != View.VISIBLE) {
            holder.scrollView.visibility = View.VISIBLE
            holder.scrollView.bringToFront()
        }
    }

    @JvmStatic
    fun hide(contentView: FrameLayout?) {
        if (contentView == null) return
        val holder = holders[contentView] ?: return
        if (holder.scrollView.visibility != View.GONE) {
            holder.scrollView.visibility = View.GONE
        }
    }

    @JvmStatic
    fun release(contentView: FrameLayout?) {
        if (contentView == null) return
        val holder = holders.remove(contentView) ?: return
        try {
            holder.enterView.removeOnLayoutChangeListener(holder.layoutListener)
            contentView.removeView(holder.scrollView)
        } catch (_: Throwable) {
        }
    }

    private fun getOrCreateHolder(
        contentView: FrameLayout,
        enterView: ChatActivityEnterView
    ): BarHolder {
        holders[contentView]?.let { return it }
        val context = contentView.context
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(4f)
            )
        }
        val scroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            clipToPadding = false
            visibility = View.GONE
            addView(row, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        val layoutListener = View.OnLayoutChangeListener { _, _, top, _, _, _, oldTop, _, _ ->
            if (top != oldTop) {
                holders[contentView]?.let { h ->
                    if (h.scrollView.visibility == View.VISIBLE) {
                        positionAboveInput(h, null)
                    }
                }
            }
        }
        enterView.addOnLayoutChangeListener(layoutListener)
        contentView.addView(
            scroll,
            LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, 44, Gravity.LEFT or Gravity.BOTTOM)
        )
        return BarHolder(scroll, row, enterView, layoutListener).also {
            holders[contentView] = it
        }
    }

    private fun positionAboveInput(holder: BarHolder, mentionContainer: View?) {
        val parent = holder.scrollView.parent as? View ?: return
        val parentHeight = parent.height
        if (parentHeight <= 0) return
        val enterTop = holder.enterView.top
        var bottomOffset = if (enterTop in 1 until parentHeight) {
            (parentHeight - enterTop).toFloat()
        } else {
            AndroidUtilities.dp(56f).toFloat()
        }
        if (mentionContainer != null && mentionContainer.visibility == View.VISIBLE && mentionContainer.alpha > 0.2f) {
            val mTop = mentionContainer.top
            if (mTop in 1 until enterTop) {
                bottomOffset = (parentHeight - mTop).toFloat()
            }
        }
        holder.scrollView.translationY = -bottomOffset - AndroidUtilities.dp(4f)
    }

    private fun rebuildPills(
        context: Context,
        holder: BarHolder,
        matches: List<BalgramBusinessManager.QuickReply>,
        enterView: ChatActivityEnterView,
        contentView: FrameLayout
    ) {
        val row = holder.rowLayout
        row.removeAllViews()
        val accent = BalgramSettingsUi.accentColor()
        val bgColor = BalgramSettingsUi.cardBackgroundColor()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val rippleColor = PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x33 else 0x1F)

        matches.forEachIndexed { index, reply ->
            val pill = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(6f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(6f)
                )
                background = PureDrawableFactory.createRoundedRipple(
                    bgColor,
                    rippleColor,
                    16f
                )
                elevation = AndroidUtilities.dpf2(2f)
                isClickable = true
                isFocusable = true
                setOnClickListener {
                    enterView.setFieldText(reply.text)
                    enterView.editField?.let { ef ->
                        try {
                            ef.setSelection(reply.text.length)
                        } catch (_: Throwable) {
                        }
                    }
                    hide(contentView)
                }
            }

            val cmdView = SimpleTextView(context).apply {
                setText(reply.command)
                setTextSize(13)
                setTypeface(AndroidUtilities.bold())
                setTextColor(accent)
            }
            pill.addView(cmdView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))

            val preview = reply.text.replace('\n', ' ').trim()
            if (preview.isNotEmpty()) {
                val previewView = android.widget.TextView(context).apply {
                    text = preview
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                    setTextColor(textSecondary)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    maxWidth = AndroidUtilities.dp(150f)
                }
                pill.addView(
                    previewView,
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = AndroidUtilities.dp(6f)
                    }
                )
            }

            row.addView(
                pill,
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    if (index > 0) leftMargin = AndroidUtilities.dp(6f)
                }
            )
        }
    }
}
