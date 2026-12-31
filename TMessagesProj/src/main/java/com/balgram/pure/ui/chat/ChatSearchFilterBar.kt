package com.balgram.pure.ui.chat

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemeManager
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.Theme

/**
 * Compact horizontal filter chip bar shown above the chat search footer in ChatActivity.
 * Maps directly to standard [TLRPC.MessagesFilter] types and stays compatible with
 * existing `from_id` and date filters.
 */
class ChatSearchFilterBar(
    context: Context,
    private val onFilterChanged: (TLRPC.MessagesFilter?) -> Unit
) : HorizontalScrollView(context) {

    enum class FilterType(
        private val labelRu: String,
        private val labelEn: String
    ) {
        ALL("Всё", "All"),
        PHOTOS("Фото", "Photos"),
        VIDEO("Видео", "Video"),
        FILES("Файлы", "Files"),
        LINKS("Ссылки", "Links"),
        VOICE("Голосовые", "Voice"),
        MUSIC("Музыка", "Music");

        val label: String get() = BalgramLocale.tr(labelRu, labelEn)

        fun toTLFilter(): TLRPC.MessagesFilter? = when (this) {
            ALL -> null
            PHOTOS -> TLRPC.TL_inputMessagesFilterPhotos()
            VIDEO -> TLRPC.TL_inputMessagesFilterVideo()
            FILES -> TLRPC.TL_inputMessagesFilterDocument()
            LINKS -> TLRPC.TL_inputMessagesFilterUrl()
            VOICE -> TLRPC.TL_inputMessagesFilterRoundVoice()
            MUSIC -> TLRPC.TL_inputMessagesFilterMusic()
        }
    }

    private val chipRow = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(AndroidUtilities.dp(10f), AndroidUtilities.dp(6f), AndroidUtilities.dp(10f), AndroidUtilities.dp(6f))
    }

    private val chipViews = LinkedHashMap<FilterType, TextView>()
    private var selected: FilterType = FilterType.ALL

    init {
        isHorizontalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        visibility = View.GONE
        addView(chipRow, LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        buildChips()
        applyTheme()
    }

    private fun buildChips() {
        chipRow.removeAllViews()
        chipViews.clear()
        val ctx = context
        FilterType.values().forEachIndexed { idx, type ->
            val tv = TextView(ctx).apply {
                text = type.label
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                typeface = AndroidUtilities.bold()
                gravity = Gravity.CENTER
                maxLines = 1
                isClickable = true
                isFocusable = true
                setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(6f), AndroidUtilities.dp(12f), AndroidUtilities.dp(6f))
                setOnClickListener {
                    if (selected == type) return@setOnClickListener
                    selected = type
                    updateChipStyles()
                    onFilterChanged(selected.toTLFilter())
                }
            }
            chipViews[type] = tv
            chipRow.addView(tv, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                if (idx > 0) leftMargin = AndroidUtilities.dp(6f)
            })
        }
    }

    fun getSelectedFilter(): TLRPC.MessagesFilter? = selected.toTLFilter()

    fun reset(notify: Boolean = false) {
        val changed = selected != FilterType.ALL
        selected = FilterType.ALL
        updateChipStyles()
        if (notify && changed) {
            onFilterChanged(null)
        }
    }

    fun applyTheme() {
        val isCustom = BalgramConfig.isInitialized() && BalgramConfig.getDesignStyle() != BalgramConfig.DesignStyle.CLASSIC
        val palette = if (isCustom) PureThemeManager.getActivePalette() else null
        val barBg = palette?.background ?: Theme.getColor(Theme.key_windowBackgroundWhite)
        setBackgroundColor(PureThemePalette.withAlpha(barBg, 0xF5))
        updateChipStyles()
    }

    private fun updateChipStyles() {
        val isCustom = BalgramConfig.isInitialized() && BalgramConfig.getDesignStyle() != BalgramConfig.DesignStyle.CLASSIC
        val palette = if (isCustom) PureThemeManager.getActivePalette() else null
        val accent = palette?.accent ?: Theme.getColor(Theme.key_featuredStickers_addButton)
        val onAccent = if (palette != null) BalgramSettingsUi.onAccentColor(accent) else Color.WHITE
        val chipBg = palette?.surface ?: Theme.getColor(Theme.key_windowBackgroundGray)
        val chipText = palette?.textSecondary ?: Theme.getColor(Theme.key_chat_searchPanelText)

        for ((type, tv) in chipViews) {
            tv.text = type.label
            val active = type == selected
            tv.background = PureDrawableFactory.createPill(if (active) accent else chipBg, 14f)
            tv.setTextColor(if (active) onAccent else chipText)
        }
    }
}
