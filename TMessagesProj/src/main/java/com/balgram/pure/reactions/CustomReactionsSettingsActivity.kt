package com.balgram.pure.reactions

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.Emoji
import org.telegram.messenger.MediaDataController
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.BackupImageView
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.Reactions.ReactionsLayoutInBubble.VisibleReaction

/**
 * Settings screen for Custom Recent Reactions.
 * Accessible from ChatsSettingsActivity, the message context menu / reactions panel,
 * and deeplink `tg://balgram/reactions` / `balgram://reactions`.
 * Intentionally NOT listed in the main BalgramPureSettingsActivity menu.
 */
class CustomReactionsSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onFragmentCreate(): Boolean {
        MediaDataController.getInstance(currentAccount).preloadDefaultReactions()
        return super.onFragmentCreate()
    }

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Панель реакций", "Custom Recent Reactions"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Панель реакций", "Custom Recent Reactions"))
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

    private fun createReactionBadge(context: Context, reaction: VisibleReaction, sizeDp: Int): View {
        val sizePx = AndroidUtilities.dp(sizeDp.toFloat())
        return if (reaction.documentId != 0L) {
            BackupImageView(context).apply {
                setAnimatedEmojiDrawable(
                    AnimatedEmojiDrawable(
                        AnimatedEmojiDrawable.CACHE_TYPE_KEYBOARD,
                        currentAccount,
                        reaction.documentId
                    )
                )
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            }
        } else {
            TextView(context).apply {
                val raw = reaction.emojicon.orEmpty()
                text = Emoji.replaceEmoji(raw, paint.fontMetricsInt, false)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 20f)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(sizePx, sizePx)
            }
        }
    }

    private fun showReactionPickerDialog(context: Context) {
        val available = CustomReactionsManager.getAvailableReactionsForPicker(currentAccount)
        val selectedTokens = CustomReactionsManager.getSavedTokens().toMutableList()
        val selectedSet = selectedTokens.toHashSet()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(8f), AndroidUtilities.dp(16f), AndroidUtilities.dp(8f))
        }

        val hintTv = TextView(context).apply {
            text = BalgramLocale.tr(
                "Нажимайте, чтобы добавить или убрать реакцию из набора.",
                "Tap reactions to add or remove them from your set."
            )
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(BalgramSettingsUi.textSecondary())
        }
        root.addView(hintTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 0f, 0f, 10f))

        val scroll = ScrollView(context)
        val grid = GridLayout(context).apply {
            columnCount = 6
            useDefaultMargins = false
        }

        val accent = BalgramSettingsUi.accentColor()
        val surface = BalgramSettingsUi.elevatedSurfaceColor()

        fun renderChipStyle(frame: FrameLayout, selected: Boolean) {
            val bgColor = if (selected) Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)) else surface
            frame.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = AndroidUtilities.dp(12f).toFloat()
                setColor(bgColor)
                if (selected) {
                    setStroke(AndroidUtilities.dp(1.5f), accent)
                }
            }
        }

        for (reaction in available) {
            val token = CustomReactionsManager.serializeReaction(reaction)
            if (token.isEmpty()) continue
            val cell = FrameLayout(context).apply {
                val badge = createReactionBadge(context, reaction, 28)
                addView(badge, FrameLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f), Gravity.CENTER))
                renderChipStyle(this, selectedSet.contains(token))
                setOnClickListener {
                    if (selectedSet.contains(token)) {
                        selectedSet.remove(token)
                        selectedTokens.remove(token)
                        renderChipStyle(this, false)
                    } else {
                        selectedSet.add(token)
                        selectedTokens.add(token)
                        renderChipStyle(this, true)
                    }
                }
            }
            val lp = GridLayout.LayoutParams().apply {
                width = AndroidUtilities.dp(44f)
                height = AndroidUtilities.dp(44f)
                setMargins(AndroidUtilities.dp(3f), AndroidUtilities.dp(3f), AndroidUtilities.dp(3f), AndroidUtilities.dp(3f))
            }
            grid.addView(cell, lp)
        }

        scroll.addView(grid, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val bounded = BalgramSettingsUi.createBoundedHeightContainer(context, scroll, 0.50f)
        root.addView(bounded, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        // Optional manual emoji entry
        val addEmojiBtn = BalgramSettingsUi.createSecondaryButton(
            context = context,
            label = BalgramLocale.tr("Добавить эмодзи вручную", "Add emoji manually"),
            tintColor = accent
        ) {
            showManualEmojiDialog(context) { emoji ->
                if (emoji.isNotEmpty() && selectedSet.add(emoji)) {
                    selectedTokens.add(emoji)
                    CustomReactionsManager.setSavedTokens(selectedTokens)
                    rebuildUi(context)
                }
            }
        }
        root.addView(addEmojiBtn, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0f, 10f, 0f, 0f))

        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Выбрать реакции", "Choose reactions"))
            .setView(root)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                CustomReactionsManager.setSavedTokens(selectedTokens)
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun showManualEmojiDialog(context: Context, onAdded: (String) -> Unit) {
        val input = EditText(context).apply {
            hint = "🔥"
            inputType = InputType.TYPE_CLASS_TEXT
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            setTextColor(BalgramSettingsUi.textPrimary())
            setHintTextColor(BalgramSettingsUi.textHint())
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(12f), AndroidUtilities.dp(16f), AndroidUtilities.dp(12f))
        }
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Добавить эмодзи", "Add emoji"))
            .setView(input)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                val txt = input.text?.toString()?.trim().orEmpty()
                if (txt.isNotEmpty()) {
                    onAdded(txt)
                }
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun createMoveButton(context: Context, symbol: String, enabled: Boolean, onClick: () -> Unit): TextView {
        val accent = BalgramSettingsUi.accentColor()
        return TextView(context).apply {
            text = symbol
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            typeface = AndroidUtilities.bold()
            gravity = Gravity.CENTER
            setTextColor(if (enabled) accent else BalgramSettingsUi.textHint())
            alpha = if (enabled) 1f else 0.35f
            isEnabled = enabled
            isClickable = enabled
            background = if (enabled) PureDrawableFactory.createRoundedRect(
                Color.argb(24, Color.red(accent), Color.green(accent), Color.blue(accent)),
                8f
            ) else null
            setOnClickListener { if (enabled) onClick() }
        }
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Панель реакций", "Custom Recent Reactions"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val savedTokens = CustomReactionsManager.getSavedTokens()

        // 1. Custom set picker & ordered list
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Ваш набор реакций", "Your reaction set"),
                topDp = 10f
            )
        )
        val setCard = BalgramSettingsUi.createCard(context)
        setCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Выбрать реакции", "Choose reactions"),
                subtitle = if (savedTokens.isEmpty()) {
                    BalgramLocale.tr("Используются стандартные реакции", "Using standard reactions")
                } else {
                    BalgramLocale.trFmt("Выбрано: %d", "Selected: %d", savedTokens.size)
                },
                iconRes = R.drawable.msg_reactions2,
                iconTint = accent,
                showDivider = savedTokens.isNotEmpty()
            ) { showReactionPickerDialog(context) }
        )

        savedTokens.forEachIndexed { idx, token ->
            val vr = CustomReactionsManager.deserializeReaction(token) ?: return@forEachIndexed
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = AndroidUtilities.dp(48f)
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(6f), AndroidUtilities.dp(12f), AndroidUtilities.dp(6f))
            }
            row.addView(createReactionBadge(context, vr, 28), LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f)).apply {
                rightMargin = AndroidUtilities.dp(12f)
            })
            row.addView(TextView(context).apply {
                text = if (vr.documentId != 0L) {
                    BalgramLocale.trFmt("Кастомная #%d", "Custom #%d", idx + 1)
                } else {
                    BalgramLocale.trFmt("Позиция #%d", "Position #%d", idx + 1)
                }
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
                setTextColor(BalgramSettingsUi.textPrimary())
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

            val upBtn = createMoveButton(context, "↑", idx > 0) {
                val mutable = savedTokens.toMutableList()
                val tmp = mutable[idx - 1]
                mutable[idx - 1] = mutable[idx]
                mutable[idx] = tmp
                CustomReactionsManager.setSavedTokens(mutable)
                rebuildUi(context)
            }
            val downBtn = createMoveButton(context, "↓", idx < savedTokens.lastIndex) {
                val mutable = savedTokens.toMutableList()
                val tmp = mutable[idx + 1]
                mutable[idx + 1] = mutable[idx]
                mutable[idx] = tmp
                CustomReactionsManager.setSavedTokens(mutable)
                rebuildUi(context)
            }
            val delBtn = TextView(context).apply {
                text = "✕"
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                typeface = AndroidUtilities.bold()
                gravity = Gravity.CENTER
                setTextColor(BalgramSettingsUi.dangerColor())
                setOnClickListener {
                    val mutable = savedTokens.toMutableList()
                    mutable.removeAt(idx)
                    CustomReactionsManager.setSavedTokens(mutable)
                    rebuildUi(context)
                }
            }
            row.addView(upBtn, LinearLayout.LayoutParams(AndroidUtilities.dp(32f), AndroidUtilities.dp(32f)).apply { rightMargin = AndroidUtilities.dp(4f) })
            row.addView(downBtn, LinearLayout.LayoutParams(AndroidUtilities.dp(32f), AndroidUtilities.dp(32f)).apply { rightMargin = AndroidUtilities.dp(4f) })
            row.addView(delBtn, LinearLayout.LayoutParams(AndroidUtilities.dp(32f), AndroidUtilities.dp(32f)))

            setCard.addView(row)
            if (idx < savedTokens.lastIndex) {
                setCard.addView(BalgramSettingsUi.createDivider(context, 56f))
            }
        }
        BalgramSettingsUi.addCardWithEdges(container, setCard)

        // 2. Display options
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Отображение", "Display")
            )
        )
        val optsCard = BalgramSettingsUi.createCard(context)
        optsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Показать ещё один ряд реакций", "Show one more row of reactions"),
                subtitle = BalgramLocale.tr("До 14 реакций в панели вместо 7", "Up to 14 reactions in panel instead of 7"),
                checked = BalgramConfig.isCustomReactionsTwoRows(),
                showDivider = true
            ) { BalgramConfig.setCustomReactionsTwoRows(it) }
        )
        optsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Показывать стандартные реакции…", "Show standard reactions…"),
                subtitle = BalgramLocale.tr("Добавляет все стандартные реакции после вашего набора", "Adds all standard reactions after your set"),
                checked = BalgramConfig.isCustomReactionsAppendDefaults(),
                showDivider = false
            ) { BalgramConfig.setCustomReactionsAppendDefaults(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, optsCard)

        // 3. Reset
        val resetCard = BalgramSettingsUi.createCard(context)
        resetCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Сбросить к стандартным", "Reset to defaults"),
                titleColor = BalgramSettingsUi.dangerColor(),
                showDivider = false
            ) {
                BalgramConfig.resetCustomReactions()
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Реакции сброшены к стандартным", "Reactions reset to defaults"),
                    Toast.LENGTH_SHORT
                ).show()
                rebuildUi(context)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, resetCard, topDp = 12f)
    }
}
