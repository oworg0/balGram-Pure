package com.balgram.pure.ui

import android.content.Context
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.ProfileTab
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureGraphicsHelper
import com.balgram.pure.utils.ProfileToolsHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper

/**
 * "Полезные функции" main category screen (clean segmented cards, zero duplicates):
 * - Отключить рекламу
 * - Профиль: ID и DC, относительное время онлайна, вкладка по умолчанию, превью и импорт стиля
 * - Ускорение загрузки: Откл. / Быстро / Ультра + Ускорение отправки
 * - Основные: округление, секунды, Zalgo, вибрация, уведомления, папка сохранения, фильтры, анимации
 * - Подтверждения: звонки, стикеры, GIF, голосовые и кружки, ссылки
 * - Инструменты: управление чатами, защита от скама, диагностика и логи
 */
class MoreFeaturesSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var confirmExpanded = false
    private var savedConfirmMask: BooleanArray? = null

    private fun currentConfirmMask(): BooleanArray = booleanArrayOf(
        BalgramConfig.isConfirmCalls(),
        BalgramConfig.isConfirmSendStickers(),
        BalgramConfig.isConfirmSendGifs(),
        BalgramConfig.isConfirmSendVoiceVideo(),
        BalgramConfig.isConfirmOpenLinks()
    )

    private fun applyConfirmMask(mask: BooleanArray) {
        BalgramConfig.setConfirmCalls(mask[0])
        BalgramConfig.setConfirmSendStickers(mask[1])
        BalgramConfig.setConfirmSendGifs(mask[2])
        BalgramConfig.setConfirmSendVoiceVideo(mask[3])
        BalgramConfig.setConfirmOpenLinks(mask[4])
    }

    private fun countConfirmActive(): Int = currentConfirmMask().count { it }

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Полезные функции", "Useful features"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Полезные функции", "Useful features"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 28)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun idDcModeLabel(mode: Int): String = when (mode) {
        BalgramConfig.ID_DC_TELEGRAM_API -> "Telegram API"
        BalgramConfig.ID_DC_BOT_API -> "Bot API"
        else -> BalgramLocale.tr("Выкл.", "Off")
    }

    private fun speedBoostLabel(level: Int): String = when (level) {
        BalgramConfig.SPEED_BOOST_FAST -> BalgramLocale.tr("Быстро", "Fast")
        BalgramConfig.SPEED_BOOST_ULTRA -> BalgramLocale.tr("Ультра", "Ultra")
        else -> BalgramLocale.tr("Выкл.", "Off")
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Полезные функции", "Useful features"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()

        // 1. Отключить рекламу (no redundant hero header)
        val adsCard = BalgramSettingsUi.createCard(context)
        adsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Отключить рекламу", "Disable ads"),
                subtitle = BalgramLocale.tr(
                    "Скрывает рекламу в каналах, поиске и видео",
                    "Hides sponsored ads in channels, search and videos"
                ),
                checked = BalgramConfig.isHideAdsEnabled(),
                showDivider = false
            ) { on ->
                BalgramConfig.setHideAdsEnabled(on)
                AndroidUtilities.runOnUIThread {
                    val account = org.telegram.messenger.UserConfig.selectedAccount
                    org.telegram.messenger.NotificationCenter.getInstance(account)
                        .postNotificationName(org.telegram.messenger.NotificationCenter.dialogsNeedReload)
                }
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, adsCard, topDp = 8f)

        // 2. Профиль
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Профиль", "Profile")
            )
        )
        val profileCard = BalgramSettingsUi.createCard(context)
        val curIdMode = BalgramConfig.getShowIdAndDcMode()
        profileCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Показывать ID и DC", "Show ID & DC"),
                value = idDcModeLabel(curIdMode),
                valueColor = accent,
                iconRes = R.drawable.msg_info,
                iconTint = accent,
                showDivider = true
            ) {
                val labels = arrayOf(
                    idDcModeLabel(BalgramConfig.ID_DC_OFF),
                    idDcModeLabel(BalgramConfig.ID_DC_TELEGRAM_API),
                    idDcModeLabel(BalgramConfig.ID_DC_BOT_API)
                )
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Показывать ID и DC", "Show ID & DC"),
                    labels,
                    curIdMode
                ) { which ->
                    BalgramConfig.setShowIdAndDcMode(which)
                    PureGraphicsHelper.notifyUiReload(false)
                    rebuildUi(context)
                }
            }
        )
        profileCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Относительное время онлайна", "Relative last seen"),
                subtitle = BalgramLocale.tr("Например: 5 мин. назад", "e.g. 5 min ago"),
                checked = BalgramConfig.isRelativeOnlineTime(),
                showDivider = true
            ) { BalgramConfig.setRelativeOnlineTime(it) }
        )
        profileCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Вкладка по умолчанию", "Default tab"),
                value = BalgramConfig.getDefaultProfileTab().title,
                valueColor = accent,
                showDivider = true
            ) { showDefaultProfileTabDialog(context) }
        )
        profileCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Превью своего профиля", "Preview my profile"),
                showDivider = true
            ) { ProfileToolsHelper.openSelfProfilePreview(this@MoreFeaturesSettingsActivity) }
        )
        profileCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Импорт стиля профиля", "Import profile style"),
                showDivider = false
            ) { ProfileToolsHelper.openImportProfileAppearanceDialog(this@MoreFeaturesSettingsActivity) }
        )
        BalgramSettingsUi.addCardWithEdges(container, profileCard)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Telegram API показывает ID как есть, а Bot API добавляет минус для групп и -100 для супергрупп и каналов. Быстрое копирование ID и переход к первому сообщению включены всегда.",
                    "Telegram API shows IDs as-is, while Bot API prepends a minus for groups and -100 for supergroups and channels. Quick ID copy and jump to first message are always on."
                ),
                topDp = 6f,
                bottomDp = 4f
            )
        )

        // 3. Ускорение загрузки
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Ускорение загрузки", "Download boost")
            )
        )
        val speedCard = BalgramSettingsUi.createCard(context)
        val currentBoost = BalgramConfig.getDownloadSpeedBoost()
        val boostRow = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(12f), AndroidUtilities.dp(16f), AndroidUtilities.dp(12f))
        }
        BalgramSettingsUi.markSegmentRow(boostRow)
        boostRow.addView(
            BalgramSettingsUi.createBodyText(
                context,
                BalgramLocale.tr("Скорость загрузки", "Download speed"),
                15.5f,
                BalgramSettingsUi.textPrimary()
            )
        )
        val boostChipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        listOf(0, 1, 2).forEachIndexed { idx, level ->
            boostChipsRow.addView(
                BalgramSettingsUi.createQuickChip(
                    context = context,
                    label = speedBoostLabel(level),
                    active = currentBoost == idx,
                    activeAccent = accent
                ) {
                    BalgramConfig.setDownloadSpeedBoost(idx)
                    rebuildUi(context)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (idx > 0) leftMargin = AndroidUtilities.dp(8f)
                }
            )
        }
        boostRow.addView(
            boostChipsRow,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            }
        )
        speedCard.addView(boostRow)
        speedCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Ускорение отправки", "Upload speed boost"),
                checked = BalgramConfig.isUploadSpeedBoost(),
                showDivider = false
            ) { BalgramConfig.setUploadSpeedBoost(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, speedCard)

        // 4. Основные
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Основные", "General")
            )
        )
        val mainCard = BalgramSettingsUi.createCard(context)
        mainCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Отключить округление чисел", "Disable number rounding"),
                subtitle = "1.2K → 1,234",
                checked = BalgramConfig.isDisableNumberRounding(),
                showDivider = true
            ) {
                BalgramConfig.setDisableNumberRounding(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        mainCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Время с секундами", "Show seconds in time"),
                subtitle = "12:34 → 12:34:56",
                checked = BalgramConfig.isFormatTimeWithSeconds(),
                showDivider = true
            ) {
                BalgramConfig.setFormatTimeWithSeconds(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        mainCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Фильтр Zalgo", "Zalgo filter"),
                subtitle = BalgramLocale.tr("Убирает «битые» символы в тексте", "Removes glitchy stacked symbols"),
                checked = BalgramConfig.isZalgoFilterEnabled(),
                showDivider = true
            ) {
                BalgramConfig.setZalgoFilterEnabled(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        mainCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Вибрация в приложении", "In-app vibration"),
                checked = BalgramConfig.isInAppVibrationEnabled(),
                showDivider = true
            ) { BalgramConfig.setInAppVibrationEnabled(it) }
        )
        mainCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Мгновенные уведомления", "No notification delay"),
                checked = BalgramConfig.isDisableNotificationDelay(),
                showDivider = true
            ) { BalgramConfig.setDisableNotificationDelay(it) }
        )
        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Папка для сохранения", "Download folder"),
                value = BalgramConfig.getSaveFolderName(),
                valueColor = accent,
                showDivider = true
            ) { showSaveFolderDialog(context) }
        )
        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Фильтры сообщений", "Message filters"),
                iconRes = R.drawable.menu_tag_filter,
                iconTint = accent,
                showDivider = true
            ) { presentFragment(FiltersSettingsActivity()) }
        )
        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Анимации и скорость", "Animations & speed"),
                iconRes = R.drawable.msg_speed,
                iconTint = accent,
                showDivider = false
            ) { presentFragment(AnimationsPerformanceActivity()) }
        )
        BalgramSettingsUi.addCardWithEdges(container, mainCard)

        // 5. Подтверждения (перенесено из удалённого подэкрана «Общие настройки»)
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Подтверждения", "Confirmations")
            )
        )
        val confirmCard = BalgramSettingsUi.createCard(context)
        var confirmRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val confirmRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Подтверждение действий", "Confirm actions"),
            counterText = "${countConfirmActive()}/5",
            checked = countConfirmActive() > 0,
            expandedInitial = confirmExpanded,
            showDivider = false,
            onExpandedChanged = { confirmExpanded = it },
            onCheckedChanged = { on ->
                if (!on) {
                    val prev = currentConfirmMask()
                    if (prev.any { it }) savedConfirmMask = prev
                    applyConfirmMask(booleanArrayOf(false, false, false, false, false))
                } else {
                    val restore = savedConfirmMask?.takeIf { it.any { b -> b } }
                        ?: booleanArrayOf(true, true, true, true, true)
                    applyConfirmMask(restore)
                }
                rebuildUi(context)
            }
        ) { body ->
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Звонки", "Calls"),
                    checked = BalgramConfig.isConfirmCalls(),
                    showDivider = true
                ) {
                    BalgramConfig.setConfirmCalls(it)
                    val c = countConfirmActive()
                    confirmRowRef?.updateCounter("$c/5")
                    if (c == 0) confirmRowRef?.setChecked(false, animate = true, notify = false)
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Стикеры", "Stickers"),
                    checked = BalgramConfig.isConfirmSendStickers(),
                    showDivider = true
                ) {
                    BalgramConfig.setConfirmSendStickers(it)
                    val c = countConfirmActive()
                    confirmRowRef?.updateCounter("$c/5")
                    if (c == 0) confirmRowRef?.setChecked(false, animate = true, notify = false)
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = "GIF",
                    checked = BalgramConfig.isConfirmSendGifs(),
                    showDivider = true
                ) {
                    BalgramConfig.setConfirmSendGifs(it)
                    val c = countConfirmActive()
                    confirmRowRef?.updateCounter("$c/5")
                    if (c == 0) confirmRowRef?.setChecked(false, animate = true, notify = false)
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Голосовые и кружки", "Voice & video messages"),
                    checked = BalgramConfig.isConfirmSendVoiceVideo(),
                    showDivider = true
                ) {
                    BalgramConfig.setConfirmSendVoiceVideo(it)
                    val c = countConfirmActive()
                    confirmRowRef?.updateCounter("$c/5")
                    if (c == 0) confirmRowRef?.setChecked(false, animate = true, notify = false)
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Ссылки", "Links"),
                    checked = BalgramConfig.isConfirmOpenLinks(),
                    showDivider = false
                ) {
                    BalgramConfig.setConfirmOpenLinks(it)
                    val c = countConfirmActive()
                    confirmRowRef?.updateCounter("$c/5")
                    if (c == 0) confirmRowRef?.setChecked(false, animate = true, notify = false)
                }
            )
        }
        confirmRowRef = confirmRow
        confirmCard.addView(confirmRow.root)
        BalgramSettingsUi.addCardWithEdges(container, confirmCard)

        // 6. Инструменты
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Инструменты", "Tools")
            )
        )
        val toolsCard = BalgramSettingsUi.createCard(context)
        toolsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Управление чатами", "Chat management"),
                subtitle = BalgramLocale.tr("Локальные закрепы и архив", "Local pins & archive"),
                iconRes = R.drawable.msg_folders,
                iconTint = accent,
                showDivider = true
            ) { presentFragment(ChatManagementSettingsActivity()) }
        )
        toolsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Защита от скама", "Scam protection"),
                subtitle = BalgramLocale.tr("Локальная проверка по базе GiD", "Local checks via GiD scam database"),
                iconRes = R.drawable.msg_warning,
                iconTint = accent,
                showDivider = true
            ) { presentFragment(GidSettingsActivity()) }
        )
        toolsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Диагностика и логи", "Diagnostics & logs"),
                subtitle = BalgramLocale.tr("Статистика, проверка сервисов и крашлоги", "Stats, service health & crash logs"),
                iconRes = R.drawable.msg_stats,
                iconTint = accent,
                showDivider = false
            ) { presentFragment(DiagnosticsSettingsActivity()) }
        )
        BalgramSettingsUi.addCardWithEdges(container, toolsCard)
    }

    private fun showDefaultProfileTabDialog(context: Context) {
        val tabs = ProfileTab.values()
        val labels = tabs.map { it.title }.toTypedArray()
        val current = tabs.indexOf(BalgramConfig.getDefaultProfileTab()).coerceAtLeast(0)
        BalgramSettingsUi.showSingleChoiceDialog(
            context,
            BalgramLocale.tr("Вкладка по умолчанию", "Default tab"),
            labels,
            current
        ) { which ->
            BalgramConfig.setDefaultProfileTab(tabs[which])
            rebuildUi(context)
        }
    }

    private fun showSaveFolderDialog(context: Context) {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(10f), AndroidUtilities.dp(20f), AndroidUtilities.dp(4f))
        }
        val input = EditText(context).apply {
            setText(BalgramConfig.getSaveFolderName())
            setSelection(text.length)
            hint = BalgramConfig.DEFAULT_SAVE_FOLDER_NAME
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        wrap.addView(input, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Папка для сохранения", "Download folder"))
            .setView(wrap)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                BalgramConfig.setSaveFolderName(input.text.toString())
                rebuildUi(context)
                Toast.makeText(
                    context,
                    BalgramLocale.trFmt("Папка: %s", "Folder: %s", BalgramConfig.getSaveFolderName()),
                    Toast.LENGTH_SHORT
                ).show()
            }
            .setNeutralButton(BalgramLocale.tr("Сбросить", "Reset")) { _, _ ->
                BalgramConfig.setSaveFolderName(BalgramConfig.DEFAULT_SAVE_FOLDER_NAME)
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }
}
