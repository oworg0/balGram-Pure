package com.balgram.pure.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.premium.BalgramLocalPremium
import com.balgram.pure.ui.common.BalgramSettingsUi
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment

/**
 * "Локальный Premium" settings screen.
 * All features operate strictly on the client without spoofing UserConfig.isPremium().
 */
class LocalPremiumSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Локальный Premium и Business", "Local Premium & Business"))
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

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar.setTitle(BalgramLocale.tr("Локальный Premium и Business", "Local Premium & Business"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val enabled = BalgramConfig.isLocalPremiumEnabled()
        val dependentViews = ArrayList<View>()

        // Master switch card
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Основное", "General"), topDp = 10f))
        val masterCard = BalgramSettingsUi.createCard(context)
        masterCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Включить локальный Premium и Business", "Enable Local Premium & Business"),
                subtitle = BalgramLocale.tr(
                    "Включает возможности Premium и Business локально на этом устройстве",
                    "Enables Premium and Business features locally on this device"
                ),
                checked = enabled,
                showDivider = false
            ) { on ->
                BalgramConfig.setLocalPremiumEnabled(on)
                BalgramConfig.setLocalBusinessEnabled(on)
                BalgramLocalPremium.notifyLocalUiChanged()
                dependentViews.forEach { BalgramSettingsUi.setSectionEnabled(it, on) }
                rebuildUi(context)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, masterCard)

        // Granular options
        val optionsHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Клиентские возможности", "Client-side features")
        )
        container.addView(optionsHeader)
        dependentViews.add(optionsHeader)

        val optionsCard = BalgramSettingsUi.createCard(context)
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Отключить рекламу в каналах", "Hide channel ads"),
                subtitle = BalgramLocale.tr(
                    "Скрывает рекламные посты в каналах и видео",
                    "Hides sponsored posts in channels and videos"
                ),
                checked = BalgramConfig.isLocalPremiumHideAds(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalPremiumHideAds(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Разблокировать иконки приложения", "Unlock app icons"),
                subtitle = BalgramLocale.tr(
                    "Доступ ко всем иконкам Telegram в настройках без подписки",
                    "Access all Telegram app icons in settings without a subscription"
                ),
                checked = BalgramConfig.isLocalPremiumUnlockIcons(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalPremiumUnlockIcons(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Эмодзи-статусы и превью", "Emoji statuses & previews"),
                subtitle = BalgramLocale.tr(
                    "Открывает выбор статуса и предпросмотр оформления",
                    "Unlocks status picker and appearance previews"
                ),
                checked = BalgramConfig.isLocalPremiumEmojiStatus(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalPremiumEmojiStatus(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Премиум-эмодзи", "Premium emojis"),
                subtitle = BalgramLocale.tr(
                    "В тексте видны всем пользователям balGram Pure; одиночный эмодзи отправляется маленькой картинкой.",
                    "Visible in text to all balGram Pure users; a single emoji is sent as a small image."
                ),
                checked = BalgramConfig.isLocalPremiumEmoji(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalPremiumEmoji(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть промо-баннеры Telegram Premium", "Hide Telegram Premium promos"),
                subtitle = BalgramLocale.tr(
                    "В настройках, стикерах, реакциях и окнах лимитов",
                    "In settings, stickers, reactions, and limit sheets"
                ),
                checked = BalgramConfig.isLocalPremiumHidePromo(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalPremiumHidePromo(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Снять локальные ограничения", "Remove local limits"),
                subtitle = BalgramLocale.tr(
                    "Ускорение загрузки, закрепы и расшифровка без баннеров",
                    "Faster downloads, pins, and transcription without paywalls"
                ),
                checked = BalgramConfig.isLocalPremiumRemoveUiLimits(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalPremiumRemoveUiLimits(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        optionsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Локальный бейдж Premium", "Local Premium badge"),
                subtitle = BalgramLocale.tr(
                    "Отображается только на этом устройстве рядом с вашим именем",
                    "Shown only on this device next to your name"
                ),
                checked = BalgramConfig.isLocalPremiumBadge(),
                showDivider = false
            ) { on ->
                BalgramConfig.setLocalPremiumBadge(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, optionsCard)
        dependentViews.add(optionsCard)

        // Optional local appearance reset rows when user set custom local status or colors
        val localDocId = BalgramLocalPremium.getLocalEmojiStatusDocId()
        val hasLocalColors = BalgramLocalPremium.hasAnyLocalColor()
        if (localDocId != 0L || hasLocalColors) {
            val statusHeader = BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Локальное оформление", "Local appearance")
            )
            container.addView(statusHeader)
            dependentViews.add(statusHeader)

            val statusCard = BalgramSettingsUi.createCard(context)
            if (localDocId != 0L) {
                statusCard.addView(
                    BalgramSettingsUi.createActionRow(
                        context = context,
                        title = BalgramLocale.tr("Сбросить локальный эмодзи-статус", "Reset local emoji status"),
                        subtitle = BalgramLocale.tr(
                            "Установлен на устройстве без отправки на сервер",
                            "Set locally on this device without syncing to server"
                        ),
                        titleColor = BalgramSettingsUi.dangerColor(),
                        showDivider = hasLocalColors
                    ) {
                        BalgramLocalPremium.clearLocalEmojiStatus()
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Локальный статус сброшен", "Local status reset"),
                            Toast.LENGTH_SHORT
                        ).show()
                        rebuildUi(context)
                    }
                )
            }
            if (hasLocalColors) {
                statusCard.addView(
                    BalgramSettingsUi.createActionRow(
                        context = context,
                        title = BalgramLocale.tr("Сбросить локальный цвет профиля и имени", "Reset local profile & name colors"),
                        subtitle = BalgramLocale.tr(
                            "Вернуть стандартный цвет и фон на этом устройстве",
                            "Restore default colors and background on this device"
                        ),
                        titleColor = BalgramSettingsUi.dangerColor(),
                        showDivider = false
                    ) {
                        BalgramLocalPremium.clearLocalColors()
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Локальные цвета сброшены", "Local colors reset"),
                            Toast.LENGTH_SHORT
                        ).show()
                        rebuildUi(context)
                    }
                )
            }
            BalgramSettingsUi.addCardWithEdges(container, statusCard)
            dependentViews.add(statusCard)
        }

        dependentViews.forEach { BalgramSettingsUi.setSectionEnabled(it, enabled) }

        val botsHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Бизнес и оформление", "Business & appearance")
        )
        container.addView(botsHeader)
        val botsCard = BalgramSettingsUi.createCard(context)
        botsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Локальные функции Business", "Local Business features"),
                subtitle = BalgramLocale.tr(
                    "Быстрые ответы, приветствие, автоответчик и визитка",
                    "Quick replies, greeting, away message & card"
                ),
                checked = BalgramConfig.isLocalBusinessEnabled(),
                showDivider = true
            ) { on ->
                BalgramConfig.setLocalBusinessEnabled(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        botsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Настроить Telegram Business", "Configure Telegram Business"),
                subtitle = BalgramLocale.tr(
                    "Быстрые ответы, приветствия, «Нет на месте», ссылки и визитка",
                    "Quick replies, greeting, away message, links & card"
                ),
                showChevron = true,
                showDivider = true
            ) {
                presentFragment(com.balgram.pure.business.LocalBusinessSettingsActivity())
            }
        )
        botsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Цвета профиля и имени", "Profile & name colors"),
                subtitle = BalgramLocale.tr(
                    "Локальные цвета профиля, ответов и эмодзи-статус",
                    "Local profile color, reply color, and emoji status"
                ),
                showChevron = true,
                showDivider = true
            ) {
                presentFragment(org.telegram.ui.PeerColorActivity(0))
            }
        )
        botsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрывать похожих ботов", "Hide similar bots"),
                subtitle = BalgramLocale.tr(
                    "Скрывает вкладку и список похожих ботов в профилях. Также активно при включённом скрытии промо.",
                    "Hides the similar bots tab and list in profiles. Also active when promo hiding is enabled."
                ),
                checked = BalgramConfig.isHideSimilarBots(),
                showDivider = false
            ) { on ->
                BalgramConfig.setHideSimilarBots(on)
                BalgramLocalPremium.notifyLocalUiChanged()
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, botsCard)

        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Статус подписки на сервере не меняется, поэтому запросы Telegram работают стабильно. Облачные лимиты и серверный статус требуют настоящей подписки.",
                    "Your account status isn't spoofed, so Telegram works reliably. Cloud upload limits and synced statuses require an actual subscription."
                ),
                topDp = 12f,
                bottomDp = 8f
            )
        )
    }
}
