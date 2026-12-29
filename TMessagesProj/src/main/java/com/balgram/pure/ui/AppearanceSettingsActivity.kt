package com.balgram.pure.ui

import android.content.Context
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.DesignStyle
import com.balgram.pure.config.BalgramConfig.PureThemeMode
import com.balgram.pure.config.BalgramConfig.SettingsIconStyle
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.icons.BalgramIconPickerView
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.fonts.FontPreviewCardView
import com.balgram.pure.ui.fonts.FontsSettingsActivity
import com.balgram.pure.ui.fonts.PureFontManager
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemeManager
import com.balgram.pure.ui.theme.PureThemePalette
import com.balgram.pure.ui.theme.PureUiStyleHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RadioButton

/**
 * Merged Appearance & Fonts settings screen ("Оформление и шрифты"):
 * - Live chat preview reflecting theme, accent, and active font simultaneously
 * - Design Style, Theme Palette, Accent Color (+ HEX; locked on Emerald)
 * - Quick font selector + navigation to "Google Fonts и импорт TTF/OTF"
 * - Unified Telegram settings styling & icon style selector
 */
class AppearanceSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var previewCard: FontPreviewCardView? = null
    private var activeToast: Toast? = null

    private fun showToast(ctx: Context, message: String) {
        activeToast?.cancel()
        activeToast = Toast.makeText(ctx, message, Toast.LENGTH_SHORT).also { it.show() }
    }

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Оформление и шрифты", "Appearance & Fonts"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Оформление и шрифты", "Appearance & Fonts"))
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

    private fun applyAndRefresh(context: Context, rebuildAll: Boolean = false) {
        PureThemeManager.applyChanges(parentActivity ?: context, rebuildAll = rebuildAll)
        PureUiStyleHelper.applyActionBarStyle(actionBar)
        rebuildUi(context)
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Оформление и шрифты", "Appearance & Fonts"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val currentStyle = BalgramConfig.getDesignStyle()
        val currentTheme = BalgramConfig.getPureThemeMode()
        val currentAccent = BalgramConfig.getAccentColorOverride()

        // 1. Live chat preview (shows theme, accent, and active font)
        val preview = FontPreviewCardView(context, compact = true, neutralMessages = false)
        previewCard = preview
        container.addView(preview, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        // 2. Design Style
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Стиль интерфейса", "Interface style"), topDp = 8f))
        val styleCard = BalgramSettingsUi.createCard(context)
        DesignStyle.values().forEachIndexed { idx, style ->
            val shortSub = when (style) {
                DesignStyle.CLASSIC -> BalgramLocale.tr("Стоковый Telegram", "Stock Telegram")
                DesignStyle.OLD_CLASSIC -> BalgramLocale.tr("Плотная классическая сетка", "Compact classic grid")
                DesignStyle.MINIMAL_PILL -> BalgramLocale.tr("Пилюли и матовые карточки", "Pills and matte cards")
            }
            styleCard.addView(
                BalgramSettingsUi.createRadioRow(
                    context = context,
                    title = style.title,
                    subtitle = shortSub,
                    selected = style == currentStyle,
                    accent = accent,
                    showDivider = idx < DesignStyle.values().lastIndex
                ) {
                    if (BalgramConfig.getDesignStyle() != style) {
                        val selectedStyle = style
                        val selectedTitle = selectedStyle.title
                        BalgramConfig.setDesignStyle(selectedStyle)
                        applyAndRefresh(context, rebuildAll = true)
                        showToast(
                            parentActivity ?: context,
                            BalgramLocale.trFmt("Режим «%s» применён", "“%s” style applied", selectedTitle)
                        )
                    }
                }
            )
        }
        BalgramSettingsUi.addCardWithEdges(container, styleCard)

        // 3. Theme Mode
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Цветовая тема", "Color theme")))
        val themeCard = BalgramSettingsUi.createCard(context)
        PureThemeMode.values().forEachIndexed { idx, mode ->
            val swatch = when (mode) {
                PureThemeMode.SYSTEM -> Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4)
                PureThemeMode.BLACK -> 0xFF0B0B0C.toInt()
                PureThemeMode.WHITE -> 0xFFF7F8FA.toInt()
                PureThemeMode.EMERALD -> 0xFF10B981.toInt()
            }
            themeCard.addView(
                createThemeRow(
                    context = context,
                    mode = mode,
                    swatchColor = swatch,
                    selected = mode == currentTheme,
                    accent = accent,
                    showDivider = idx < PureThemeMode.values().lastIndex
                ) {
                    if (BalgramConfig.getPureThemeMode() != mode) {
                        val selectedMode = mode
                        val selectedTitle = selectedMode.title
                        BalgramConfig.setPureThemeMode(selectedMode)
                        com.balgram.pure.ui.theme.PureThemeManager.syncNativeThemeForMode(context, selectedMode)
                        applyAndRefresh(context, rebuildAll = false)
                        showToast(
                            parentActivity ?: context,
                            BalgramLocale.trFmt("Тема «%s» применена", "“%s” theme applied", selectedTitle)
                        )
                    }
                }
            )
        }
        BalgramSettingsUi.addCardWithEdges(container, themeCard)

        // 4. Accent Color (locked on self-contained Emerald brand theme)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Акцентный цвет", "Accent color")))
        val accentCard = BalgramSettingsUi.createCard(context)
        if (currentTheme == PureThemeMode.EMERALD) {
            val lockedRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(14f)
                )
            }
            lockedRow.addView(View(context).apply {
                background = PureDrawableFactory.createCircleWithStroke(
                    0xFF10B981.toInt(),
                    0x44FFFFFF,
                    1f
                )
            }, LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f)).apply {
                rightMargin = AndroidUtilities.dp(14f)
            })
            val col = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
            }
            col.addView(TextView(context).apply {
                text = BalgramLocale.tr("Фиксированный акцент темы", "Fixed theme accent")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_TITLE_SP)
                setTextColor(textPrimary)
            })
            col.addView(TextView(context).apply {
                text = BalgramLocale.tr(
                    "Emerald использует фирменный изумрудный #10B981",
                    "Emerald uses the signature #10B981 green"
                )
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_SUBTITLE_SP)
                setTextColor(textSecondary)
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = AndroidUtilities.dp(2f) })
            lockedRow.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            accentCard.addView(lockedRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        } else {
            val swatchesScroll = HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(14f), AndroidUtilities.dp(12f), AndroidUtilities.dp(12f))
                clipToPadding = false
            }
            val swatchesRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            PureThemePalette.ACCENT_PRESETS.forEach { preset ->
                val selected = preset.color == currentAccent
                val itemWrap = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(AndroidUtilities.dp(4f), AndroidUtilities.dp(2f), AndroidUtilities.dp(4f), AndroidUtilities.dp(2f))
                    setOnClickListener {
                        BalgramConfig.setAccentColorOverride(preset.color)
                        applyAndRefresh(context)
                    }
                }
                val dotBg = if (preset.color == 0) {
                    Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4)
                } else preset.color
                val circle = FrameLayout(context).apply {
                    background = if (selected) {
                        PureDrawableFactory.createCircleWithStroke(dotBg, textPrimary, 2.5f)
                    } else {
                        val stroke = if (dotBg == 0xFFFFFFFF.toInt()) 0x40000000 else Color.TRANSPARENT
                        PureDrawableFactory.createCircleWithStroke(dotBg, stroke, 1f)
                    }
                }
                if (selected) {
                    val mark = TextView(context).apply {
                        text = "✓"
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                        typeface = AndroidUtilities.bold()
                        setTextColor(PureThemePalette.contrastOnColor(dotBg))
                        gravity = Gravity.CENTER
                    }
                    circle.addView(mark, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.MATCH_PARENT.toFloat()))
                }
                itemWrap.addView(circle, LinearLayout.LayoutParams(AndroidUtilities.dp(34f), AndroidUtilities.dp(34f)))

                val label = TextView(context).apply {
                    text = if (preset.color == 0) BalgramLocale.tr("Авто", "Auto") else preset.name
                    setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f)
                    setTextColor(if (selected) accent else textSecondary)
                    maxLines = 1
                }
                itemWrap.addView(label, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = AndroidUtilities.dp(5f) })
                swatchesRow.addView(itemWrap, LinearLayout.LayoutParams(AndroidUtilities.dp(58f), ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            swatchesScroll.addView(swatchesRow)
            accentCard.addView(swatchesScroll, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
            accentCard.addView(BalgramSettingsUi.createDivider(context, 16f))

            val hexLabel = if (currentAccent == 0) BalgramLocale.tr("Авто", "Auto") else PureThemePalette.formatHexColor(currentAccent)
            accentCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Свой HEX-код", "Custom HEX color"),
                    value = hexLabel,
                    valueColor = accent,
                    showDivider = false
                ) { showHexColorDialog(context) }
            )
        }
        BalgramSettingsUi.addCardWithEdges(container, accentCard)

        // 5. Шрифт (quick selection + Google Fonts & TTF/OTF import)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Шрифт", "Font")))
        val fontCard = BalgramSettingsUi.createCard(context)
        val activeFontMode = BalgramConfig.getFontMode()
        val activeFamilyId = BalgramConfig.getCustomFontFamily()
        val installedFonts = PureFontManager.listInstalledFamilies(parentActivity ?: context)

        fontCard.addView(
            BalgramSettingsUi.createRadioRow(
                context = context,
                title = BalgramLocale.tr("Встроенный", "Built-in"),
                subtitle = "Roboto",
                selected = activeFontMode == BalgramConfig.FONT_MODE_BUILTIN,
                accent = accent,
                showDivider = true
            ) {
                PureFontManager.applyFontSelection(BalgramConfig.FONT_MODE_BUILTIN, "", parentActivity ?: context)
                previewCard?.updateColorsAndFont(BalgramConfig.FONT_MODE_BUILTIN, "")
                rebuildUi(context)
            }
        )
        fontCard.addView(
            BalgramSettingsUi.createRadioRow(
                context = context,
                title = BalgramLocale.tr("Системный", "System"),
                subtitle = BalgramLocale.tr("Шрифт Android", "Android font"),
                selected = activeFontMode == BalgramConfig.FONT_MODE_SYSTEM,
                accent = accent,
                showDivider = true
            ) {
                PureFontManager.applyFontSelection(BalgramConfig.FONT_MODE_SYSTEM, "", parentActivity ?: context)
                previewCard?.updateColorsAndFont(BalgramConfig.FONT_MODE_SYSTEM, "")
                rebuildUi(context)
            }
        )
        installedFonts.forEach { family ->
            fontCard.addView(
                BalgramSettingsUi.createRadioRow(
                    context = context,
                    title = family.displayName,
                    subtitle = family.variantSummary(),
                    selected = activeFontMode == BalgramConfig.FONT_MODE_CUSTOM && activeFamilyId == family.id,
                    accent = accent,
                    showDivider = true
                ) {
                    PureFontManager.applyFontSelection(BalgramConfig.FONT_MODE_CUSTOM, family.id, parentActivity ?: context)
                    previewCard?.updateColorsAndFont(BalgramConfig.FONT_MODE_CUSTOM, family.id)
                    rebuildUi(context)
                }
            )
        }
        fontCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Google Fonts и импорт TTF/OTF", "Google Fonts & TTF/OTF import"),
                subtitle = BalgramLocale.tr(
                    "Каталог, загрузка и свои начертания",
                    "Catalog, downloads, and custom weights"
                ),
                showDivider = true
            ) { presentFragment(FontsSettingsActivity()) }
        )

        // Custom font scale normalization slider (80% – 115%, default Auto = 0)
        val isCustomFontActive = activeFontMode == BalgramConfig.FONT_MODE_CUSTOM && activeFamilyId.isNotEmpty()
        val manualScalePct = BalgramConfig.getCustomFontScalePercent()
        val autoScalePct = if (isCustomFontActive) {
            PureFontManager.getAutoScalePercent(activeFamilyId, parentActivity ?: context)
        } else {
            100
        }
        val effectiveScalePct = if (manualScalePct in 80..115) manualScalePct else autoScalePct
        val initialScaleLabel = if (manualScalePct == 0) {
            BalgramLocale.tr("Авто ($autoScalePct%)", "Auto ($autoScalePct%)")
        } else {
            "$manualScalePct%"
        }
        var scaleValueTvRef: TextView? = null
        val (scaleSliderRow, scaleValueTv) = BalgramSettingsUi.createSliderRow(
            context = context,
            title = BalgramLocale.tr("Масштаб кастомного шрифта", "Custom font scale"),
            valueText = initialScaleLabel,
            min = 80,
            max = 115,
            current = effectiveScalePct,
            accent = accent,
            onStopTracking = { pct ->
                if (isCustomFontActive) {
                    PureFontManager.applyCustomFontScalePercent(pct, parentActivity ?: context, reloadUi = true)
                    previewCard?.updateColorsAndFont(activeFontMode, activeFamilyId)
                    rebuildUi(context)
                }
            }
        ) { pct ->
            scaleValueTvRef?.text = "$pct%"
            if (isCustomFontActive) {
                previewCard?.updateColorsAndFont(activeFontMode, activeFamilyId, previewScaleOverride = pct / 100f)
            }
        }
        scaleValueTvRef = scaleValueTv
        if (!isCustomFontActive) {
            BalgramSettingsUi.setSectionEnabled(scaleSliderRow, false)
        }
        fontCard.addView(scaleSliderRow)
        fontCard.addView(BalgramSettingsUi.createDivider(context, 16f))

        val resetRow = BalgramSettingsUi.createActionRow(
            context = context,
            title = BalgramLocale.tr("Сбросить масштаб", "Reset scale"),
            subtitle = BalgramLocale.tr(
                "Вернуть автоматическую нормализацию под Roboto",
                "Restore automatic normalization to match Roboto"
            ),
            titleColor = accent,
            showDivider = true
        ) {
            PureFontManager.applyCustomFontScalePercent(0, parentActivity ?: context, reloadUi = true)
            previewCard?.updateColorsAndFont(activeFontMode, activeFamilyId)
            rebuildUi(context)
        }
        if (!isCustomFontActive || manualScalePct == 0) {
            BalgramSettingsUi.setSectionEnabled(resetRow, false)
        }
        fontCard.addView(resetRow)

        fontCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Системные эмодзи", "System emoji"),
                subtitle = BalgramLocale.tr(
                    "Использовать эмодзи Android вместо Telegram",
                    "Use Android emoji instead of Telegram's"
                ),
                checked = BalgramConfig.isSystemEmoji(),
                showDivider = false
            ) { on ->
                BalgramConfig.setSystemEmoji(on)
                org.telegram.messenger.NotificationCenter.getGlobalInstance()
                    .postNotificationName(org.telegram.messenger.NotificationCenter.emojiLoaded)
                com.balgram.pure.ui.theme.PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, fontCard)

        // 6. Настройки Telegram (unified styling + icon style)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Настройки Telegram", "Telegram settings")))
        val tgSettingsCard = BalgramSettingsUi.createCard(context)
        val unifiedOn = BalgramConfig.isUnifiedTelegramSettingsStyle()
        lateinit var iconStyleWrap: LinearLayout

        tgSettingsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Единый стиль настроек Telegram", "Unified Telegram settings style"),
                subtitle = BalgramLocale.tr(
                    "Карточки, скругления и палитра balGram Pure",
                    "Cards, corners, and balGram Pure palette"
                ),
                checked = unifiedOn,
                showDivider = true
            ) { on ->
                BalgramConfig.setUnifiedTelegramSettingsStyle(on)
                BalgramSettingsUi.setSectionEnabled(iconStyleWrap, on)
                com.balgram.pure.ui.theme.PureGraphicsHelper.notifyUiReload(false)
            }
        )

        iconStyleWrap = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val curIconStyle = BalgramConfig.getSettingsIconStyle()
        SettingsIconStyle.values().forEachIndexed { idx, iconStyle ->
            iconStyleWrap.addView(
                BalgramSettingsUi.createRadioRow(
                    context = context,
                    title = iconStyle.title,
                    selected = iconStyle == curIconStyle,
                    accent = accent,
                    showDivider = idx < SettingsIconStyle.values().lastIndex
                ) {
                    if (BalgramConfig.getSettingsIconStyle() != iconStyle) {
                        BalgramConfig.setSettingsIconStyle(iconStyle)
                        com.balgram.pure.ui.theme.PureGraphicsHelper.notifyUiReload(false)
                        rebuildUi(context)
                    }
                }
            )
        }
        BalgramSettingsUi.setSectionEnabled(iconStyleWrap, unifiedOn)
        tgSettingsCard.addView(iconStyleWrap)
        BalgramSettingsUi.addCardWithEdges(container, tgSettingsCard)

        // 6.5. Иконка приложения (13 вариантов)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Иконка приложения", "App icon")))
        val iconsCard = BalgramIconPickerView.createGridCard(context)
        BalgramSettingsUi.addCardWithEdges(container, iconsCard)

        // 6.6. Оформление карты кошелька (строго для Supporter и выше)
        if (com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserSupporterOrHigher()) {
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    BalgramLocale.tr("Карта кошелька", "Wallet card")
                )
            )
            val walletCardSection = BalgramSettingsUi.createCard(context)
            walletCardSection.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Оформление карты кошелька", "Wallet card design"),
                    subtitle = BalgramLocale.tr(
                        "Градиенты, свои HEX-цвета, блик и векторные символы",
                        "Gradients, custom HEX colors, sheen, and vector symbols"
                    ),
                    showDivider = false
                ) { presentFragment(com.balgram.pure.wallet.WalletCardCustomizerActivity()) }
            )
            BalgramSettingsUi.addCardWithEdges(container, walletCardSection)
        }

        // 7. Rebuild button
        val m = BalgramSettingsUi.sideMarginPx()
        val rebuildBtn = BalgramSettingsUi.createPrimaryButton(
            context = context,
            label = BalgramLocale.tr("Применить ко всем экранам", "Apply to all screens"),
            bgColor = accent,
            fgColor = BalgramSettingsUi.onAccentColor(accent)
        ) {
            PureThemeManager.applyChanges(parentActivity ?: context, rebuildAll = true)
            Toast.makeText(
                context,
                BalgramLocale.tr("Интерфейс обновлён", "Interface updated"),
                Toast.LENGTH_SHORT
            ).show()
        }
        container.addView(rebuildBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            setMargins(m, AndroidUtilities.dp(18f), m, AndroidUtilities.dp(6f))
        })

        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Пересобирает открытые чаты с текущими настройками.",
                    "Rebuilds open chats with current settings."
                ),
                topDp = 4f,
                bottomDp = 8f
            )
        )
    }

    private fun createThemeRow(
        context: Context,
        mode: PureThemeMode,
        swatchColor: Int,
        selected: Boolean,
        accent: Int,
        showDivider: Boolean,
        onClick: () -> Unit
    ): LinearLayout {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
            setOnClickListener { onClick() }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(11f), AndroidUtilities.dp(16f), AndroidUtilities.dp(11f))
            minimumHeight = AndroidUtilities.dp(58f)
        }
        val swatch = View(context).apply {
            background = PureDrawableFactory.createCircleWithStroke(
                swatchColor,
                if (mode == PureThemeMode.WHITE) 0x33000000 else 0x33FFFFFF,
                1f
            )
        }
        row.addView(swatch, LinearLayout.LayoutParams(AndroidUtilities.dp(26f), AndroidUtilities.dp(26f)).apply {
            rightMargin = AndroidUtilities.dp(14f)
        })

        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        col.addView(TextView(context).apply {
            text = mode.title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_TITLE_SP)
            setTextColor(BalgramSettingsUi.textPrimary())
        })
        val shortModeSub = when (mode) {
            PureThemeMode.SYSTEM -> BalgramLocale.tr("Текущая тема Telegram", "Current Telegram theme")
            PureThemeMode.BLACK -> BalgramLocale.tr("#0B0B0C · тёмный монохром", "#0B0B0C · dark monochrome")
            PureThemeMode.WHITE -> BalgramLocale.tr("#F7F8FA · светлая тема", "#F7F8FA · light theme")
            PureThemeMode.EMERALD -> BalgramLocale.tr("День #C6E6D7 · Ночь #0A1F18", "Day #C6E6D7 · Night #0A1F18")
        }
        col.addView(TextView(context).apply {
            text = shortModeSub
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_SUBTITLE_SP)
            setTextColor(BalgramSettingsUi.textSecondary())
            maxLines = 1
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        row.addView(col, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val radio = RadioButton(context).apply {
            setSize(AndroidUtilities.dp(20f))
            setColor(Theme.getColor(Theme.key_radioBackground), accent)
            setChecked(selected, false)
            isClickable = false
            isFocusable = false
        }
        row.addView(radio, LinearLayout.LayoutParams(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f)).apply {
            leftMargin = AndroidUtilities.dp(14f)
        })
        wrapper.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        if (showDivider) wrapper.addView(BalgramSettingsUi.createDivider(context, 56f))
        return wrapper
    }

    private fun showHexColorDialog(context: Context) {
        val initial = BalgramConfig.getAccentColorOverride().takeIf { it != 0 } ?: PureThemeManager.getEffectiveAccentColor()
        val parsedColor = intArrayOf(initial)

        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(10f), AndroidUtilities.dp(20f), AndroidUtilities.dp(4f))
        }
        val preview = View(context).apply {
            background = PureDrawableFactory.createCircle(initial)
        }
        val input = EditText(context).apply {
            setText(PureThemePalette.formatHexColor(initial))
            setSelection(text.length)
            hint = "#10B981"
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val c = PureThemePalette.parseHexColor(s?.toString() ?: "")
                if (c != null) {
                    parsedColor[0] = c
                    preview.background = PureDrawableFactory.createCircle(c)
                }
            }
        })

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(preview, LinearLayout.LayoutParams(AndroidUtilities.dp(34f), AndroidUtilities.dp(34f)).apply {
                rightMargin = AndroidUtilities.dp(12f)
            })
            addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        wrap.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        AlertDialog.Builder(context).apply {
            setTitle(BalgramLocale.tr("Свой акцент (HEX)", "Custom accent (HEX)"))
            setView(wrap)
            setPositiveButton(BalgramLocale.tr("Применить", "Apply")) { _, _ ->
                val c = PureThemePalette.parseHexColor(input.text.toString())
                if (c != null) {
                    BalgramConfig.setAccentColorOverride(c)
                    applyAndRefresh(context)
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Неверный HEX-код (пример: #10B981)", "Invalid HEX code (e.g. #10B981)"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            setNeutralButton(BalgramLocale.tr("Сбросить", "Reset")) { _, _ ->
                BalgramConfig.setAccentColorOverride(0)
                applyAndRefresh(context)
            }
            setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
        }.show()
    }
}
