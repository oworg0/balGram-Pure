package com.balgram.pure.noref

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper

/**
 * Settings screen for Anti-Referral (`No Referral`).
 * Accessible from MoreFeaturesSettingsActivity, ChatsSettingsActivity,
 * and deeplink `tg://balgram/noref` / `balgram://noref`.
 * Intentionally NOT listed in the main BalgramPureSettingsActivity menu.
 */
class NoReferralSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    private val paletteColors = intArrayOf(
        0xFF22C58B.toInt(), // Default green
        0xFF10B981.toInt(), // Emerald
        0xFF3B82F6.toInt(), // Blue
        0xFF06B6D4.toInt(), // Cyan
        0xFF8B5CF6.toInt(), // Violet
        0xFFEC4899.toInt(), // Pink
        0xFFEF4444.toInt(), // Red
        0xFFF59E0B.toInt(), // Amber
        0xFF84CC16.toInt(), // Lime
        0xFF64748B.toInt()  // Slate
    )

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Анти-рефералы", "No Referral"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Анти-рефералы", "No Referral"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 32)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun hexString(color: Int): String = String.format("#%06X", color and 0xFFFFFF)

    private fun showColorPickerDialog(context: Context) {
        var chosenColor = BalgramConfig.getNoRefHighlightColor()
        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(18f), AndroidUtilities.dp(10f), AndroidUtilities.dp(18f), AndroidUtilities.dp(8f))
        }

        val grid = GridLayout(context).apply {
            columnCount = 5
            useDefaultMargins = false
        }

        val hexInput = EditText(context).apply {
            setText(hexString(chosenColor))
            hint = "#22C58B"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setTextColor(BalgramSettingsUi.textPrimary())
            setHintTextColor(BalgramSettingsUi.textHint())
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(10f), AndroidUtilities.dp(12f), AndroidUtilities.dp(10f))
            background = PureDrawableFactory.createRoundedRect(BalgramSettingsUi.elevatedSurfaceColor(), 10f)
        }

        val swatches = ArrayList<View>(paletteColors.size)
        fun updateSwatchBorders() {
            swatches.forEachIndexed { idx, v ->
                val c = paletteColors[idx]
                val selected = (c and 0xFFFFFF) == (chosenColor and 0xFFFFFF)
                v.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(c)
                    if (selected) {
                        setStroke(AndroidUtilities.dp(3f), BalgramSettingsUi.textPrimary())
                    }
                }
            }
        }

        for (color in paletteColors) {
            val dot = FrameLayout(context).apply {
                setOnClickListener {
                    chosenColor = color
                    hexInput.setText(hexString(color))
                    updateSwatchBorders()
                }
            }
            swatches.add(dot)
            val lp = GridLayout.LayoutParams().apply {
                width = AndroidUtilities.dp(40f)
                height = AndroidUtilities.dp(40f)
                setMargins(AndroidUtilities.dp(6f), AndroidUtilities.dp(6f), AndroidUtilities.dp(6f), AndroidUtilities.dp(6f))
            }
            grid.addView(dot, lp)
        }
        updateSwatchBorders()

        hexInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                val raw = s?.toString()?.trim().orEmpty()
                val normalized = if (raw.startsWith("#")) raw else "#$raw"
                if (normalized.length == 7) {
                    try {
                        chosenColor = Color.parseColor(normalized)
                        updateSwatchBorders()
                    } catch (_: Throwable) {
                    }
                }
            }
        })

        root.addView(grid, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL))
        root.addView(
            BalgramSettingsUi.createBodyText(
                context,
                BalgramLocale.tr("HEX-код цвета", "HEX color code"),
                12.5f,
                BalgramSettingsUi.textSecondary()
            ),
            LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 14f, 0f, 6f)
        )
        root.addView(hexInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Выбрать цвет подсветки", "Choose highlight color"))
            .setView(root)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                BalgramConfig.setNoRefHighlightColor(chosenColor)
                rebuildUi(context)
            }
            .setNeutralButton(BalgramLocale.tr("Сбросить", "Reset")) { _, _ ->
                BalgramConfig.setNoRefHighlightColor(BalgramConfig.DEFAULT_NOREF_HIGHLIGHT_COLOR)
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Анти-рефералы", "No Referral"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val currentColor = BalgramConfig.getNoRefHighlightColor()

        // 1. Highlighting
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Подсветка", "Highlighting"),
                topDp = 10f
            )
        )
        val highlightCard = BalgramSettingsUi.createCard(context)
        highlightCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Подсвечивать рефералки", "Highlight referrals"),
                subtitle = BalgramLocale.tr(
                    "Работает и для ссылок под словами. Применяется к сообщениям при загрузке, для старых переоткройте чат",
                    "Works for text links too. Applies on message load; reopen old chats."
                ),
                checked = BalgramConfig.isNoRefHighlightEnabled(),
                showDivider = true
            ) { BalgramConfig.setNoRefHighlightEnabled(it) }
        )

        val colorRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = AndroidUtilities.dp(52f)
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(10f), AndroidUtilities.dp(16f), AndroidUtilities.dp(10f))
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
            setOnClickListener { showColorPickerDialog(context) }
        }
        val swatch = View(context).apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(currentColor)
            }
        }
        colorRow.addView(swatch, LinearLayout.LayoutParams(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f)).apply {
            rightMargin = AndroidUtilities.dp(14f)
        })
        colorRow.addView(TextView(context).apply {
            text = BalgramLocale.tr("Выбрать цвет подсветки (палитра)", "Choose highlight color")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
            setTextColor(BalgramSettingsUi.textPrimary())
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        colorRow.addView(TextView(context).apply {
            text = hexString(currentColor)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
            setTextColor(currentColor)
            typeface = AndroidUtilities.bold()
        })
        highlightCard.addView(colorRow)
        BalgramSettingsUi.addCardWithEdges(container, highlightCard)

        // 2. Link handling
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Что делать со ссылкой", "Link action")
            )
        )
        val actionCard = BalgramSettingsUi.createCard(context)
        actionCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Спрашивать при переходе", "Ask before opening"),
                subtitle = BalgramLocale.tr(
                    "Показывать выбор: открыть с рефералом или обойти. Выключено: сразу обходить",
                    "Show choice: open with referral or bypass. Off: bypass immediately."
                ),
                checked = BalgramConfig.isNoRefAskOnOpen(),
                showDivider = true
            ) { BalgramConfig.setNoRefAskOnOpen(it) }
        )
        actionCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Открывать бота без реферала", "Open bot without referral"),
                subtitle = BalgramLocale.tr(
                    "Выключено: юзернейм бота вставляется в поиск",
                    "Off: inserts bot username into search."
                ),
                checked = BalgramConfig.isNoRefOpenBotWithoutRef(),
                showDivider = false
            ) { BalgramConfig.setNoRefOpenBotWithoutRef(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, actionCard)

        // 3. Scope
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Где обходить рефералки", "Scope")
            )
        )
        val scopeCard = BalgramSettingsUi.createCard(context)
        scopeCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Только в выбранных чатах", "Only in selected chats"),
                subtitle = BalgramLocale.tr(
                    "Выключено: работает везде, кроме чатов из списка",
                    "Off: works everywhere except chats in the list."
                ),
                checked = BalgramConfig.isNoRefOnlySelectedChats(),
                showDivider = true
            ) { BalgramConfig.setNoRefOnlySelectedChats(it) }
        )

        val idsWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(12f), AndroidUtilities.dp(16f), AndroidUtilities.dp(14f))
        }
        idsWrap.addView(
            BalgramSettingsUi.createBodyText(
                context,
                BalgramLocale.tr("ID чатов (через запятую)", "Chat IDs (comma-separated)"),
                14f,
                BalgramSettingsUi.textPrimary()
            )
        )
        val idsInput = EditText(context).apply {
            setText(BalgramConfig.getNoRefChatIds())
            hint = "-1001234567890, 123456789"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            minLines = 2
            maxLines = 4
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setTextColor(BalgramSettingsUi.textPrimary())
            setHintTextColor(BalgramSettingsUi.textHint())
            setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(10f), AndroidUtilities.dp(12f), AndroidUtilities.dp(10f))
            background = PureDrawableFactory.createRoundedRect(BalgramSettingsUi.elevatedSurfaceColor(), 10f)
        }
        idsWrap.addView(idsInput, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 8f, 0f, 10f))

        val saveBtnRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        saveBtnRow.addView(
            BalgramSettingsUi.createPrimaryButton(
                context = context,
                label = BalgramLocale.tr("Сохранить", "Save")
            ) {
                val parsed = NoReferralManager.parseChatIds(idsInput.text?.toString().orEmpty())
                BalgramConfig.setNoRefChatIds(parsed.joinToString(","))
                idsInput.setText(BalgramConfig.getNoRefChatIds())
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Список чатов сохранён", "Chat list saved"),
                    Toast.LENGTH_SHORT
                ).show()
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = AndroidUtilities.dp(8f)
            }
        )
        saveBtnRow.addView(
            BalgramSettingsUi.createSecondaryButton(
                context = context,
                label = BalgramLocale.tr("Очистить", "Clear"),
                tintColor = BalgramSettingsUi.dangerColor()
            ) {
                BalgramConfig.setNoRefChatIds("")
                idsInput.setText("")
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Список чатов очищен", "Chat list cleared"),
                    Toast.LENGTH_SHORT
                ).show()
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )
        idsWrap.addView(saveBtnRow)
        scopeCard.addView(idsWrap)
        BalgramSettingsUi.addCardWithEdges(container, scopeCard)

        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Команда .noref в любом чате добавляет или убирает его из списка без отправки сообщения на сервер.",
                    "Sending .noref in any chat toggles that chat in the list without sending it to the server."
                ),
                topDp = 10f,
                bottomDp = 8f
            )
        )
    }
}
