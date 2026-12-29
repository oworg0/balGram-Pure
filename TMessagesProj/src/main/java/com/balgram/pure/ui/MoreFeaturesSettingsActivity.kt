package com.balgram.pure.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.ayu.AyuMessageManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment

/**
 * Secondary hub ("Дополнительно") holding less-frequently used balGram Pure modules,
 * keeping the main BalgramPureSettingsActivity menu compact and focused.
 * Zero right-side status badges or forbidden third-party brand names.
 */
class MoreFeaturesSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Дополнительно", "More features"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Дополнительно", "More features"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 30)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Дополнительно", "More features"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()

        // 1. ИИ и речь
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("ИИ и речь", "AI & Speech"), topDp = 8f))
        val aiCard = BalgramSettingsUi.createCard(context)
        aiCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("ИИ-ассистент", "AI Assistant"),
                subtitle = BalgramLocale.tr("Ответы и сводки сообщений по API", "API replies and message summaries"),
                iconRes = R.drawable.input_ai_star,
                iconTint = 0xFF8B5CF6.toInt(),
                showDivider = true
            ) { presentFragment(AiSettingsActivity()) }
        )
        aiCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Речь (STT и TTS)", "Speech (STT & TTS)"),
                subtitle = BalgramLocale.tr("Расшифровка голосовых и озвучка текста", "Voice transcription and text-to-speech"),
                iconRes = R.drawable.msg_voice_speaker,
                iconTint = 0xFF0EA5E9.toInt(),
                showDivider = false
            ) { presentFragment(SpeechSettingsActivity()) }
        )
        BalgramSettingsUi.addCardWithEdges(container, aiCard)

        // 2. Медиа, музыка и кошелёк
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Медиа и персонализация", "Media & Personalization")))
        val mediaCard = BalgramSettingsUi.createCard(context)
        mediaCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Медиа и камера", "Media & Camera"),
                subtitle = BalgramLocale.tr("Фото HD, видео, кружки", "HD photos, video, video messages"),
                iconRes = R.drawable.msg_camera,
                iconTint = 0xFFEC4899.toInt(),
                showDivider = true
            ) { presentFragment(MediaCameraSettingsActivity()) }
        )
        mediaCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Аудиоплеер и музыка", "Player & Music"),
                subtitle = BalgramLocale.tr("Очередь, плейлисты, таймер сна, рекап", "Queue, playlists, sleep timer, recap"),
                iconRes = R.drawable.msg_filled_data_music,
                iconTint = 0xFF8B5CF6.toInt(),
                showDivider = true
            ) { presentFragment(com.balgram.pure.player.PlayerSettingsActivity()) }
        )
        if (com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserSupporterOrHigher()) {
            mediaCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Карта кошелька", "Wallet card"),
                    subtitle = BalgramLocale.tr("Градиенты, блик и векторные символы", "Gradients, sheen, and vector symbols"),
                    iconRes = R.drawable.settings_wallet,
                    iconTint = 0xFF0EA5E9.toInt(),
                    showDivider = true
                ) { presentFragment(com.balgram.pure.wallet.WalletCardCustomizerActivity()) }
            )
        }
        mediaCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Значки balGram", "balGram Badges"),
                subtitle = BalgramLocale.tr("Значки разработчиков и официальных ресурсов", "Developer and official resource badges"),
                iconRes = R.drawable.balgram_logo_mark,
                iconTint = accent,
                showDivider = false
            ) { presentFragment(BadgesSettingsActivity()) }
        )
        BalgramSettingsUi.addCardWithEdges(container, mediaCard)

        // 3. Интерфейс и управление
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Интерфейс и поведение", "Interface & Behavior")))
        val uiCard = BalgramSettingsUi.createCard(context)
        uiCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Список чатов и папки", "Chat list & folders"),
                subtitle = BalgramLocale.tr("Шапка, строки, разделители, папки, аватарки", "Header, rows, dividers, folders, avatars"),
                iconRes = R.drawable.msg_discussion,
                iconTint = 0xFF0EA5E9.toInt(),
                showDivider = true
            ) { presentFragment(InterfaceTweaksActivity()) }
        )
        uiCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Анимации и производительность", "Animations & Performance"),
                subtitle = BalgramLocale.tr("Переходы, скорость, скругления, класс устройства", "Transitions, speed, corners, device class"),
                iconRes = R.drawable.msg_speed,
                iconTint = 0xFFF59E0B.toInt(),
                showDivider = true
            ) { presentFragment(AnimationsPerformanceActivity()) }
        )
        uiCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Управление чатами", "Chat management"),
                subtitle = BalgramLocale.tr("Локальные закрепы, фильтры, архив", "Local pins, filters, archive"),
                iconRes = R.drawable.msg_folders,
                iconTint = 0xFF14B8A6.toInt(),
                showDivider = true
            ) { presentFragment(ChatManagementSettingsActivity()) }
        )
        uiCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Общие", "General"),
                subtitle = BalgramLocale.tr("Перевод, формат, загрузка, профиль, подтверждения", "Translate, formatting, downloads, profile, confirmations"),
                iconRes = R.drawable.msg_settings,
                iconTint = accent,
                showDivider = false
            ) { presentFragment(GeneralSettingsActivity()) }
        )
        BalgramSettingsUi.addCardWithEdges(container, uiCard)

        // 4. Защита, модули и диагностика
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Защита и диагностика", "Protection & Diagnostics")))
        val sysCard = BalgramSettingsUi.createCard(context)
        sysCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Анти-рефералы", "No Referral"),
                subtitle = BalgramLocale.tr("Подсветка и обход реферальных ссылок", "Referral link protection & highlighting"),
                iconRes = R.drawable.msg_link,
                iconTint = 0xFF22C58B.toInt(),
                showDivider = true
            ) { presentFragment(com.balgram.pure.noref.NoReferralSettingsActivity()) }
        )
        sysCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Защита от скама", "Scam protection"),
                subtitle = BalgramLocale.tr("Локальная база @GID_ScamBase", "Local @GID_ScamBase database"),
                iconRes = R.drawable.msg_warning,
                iconTint = BalgramSettingsUi.dangerColor(),
                showDivider = true
            ) { presentFragment(GidSettingsActivity()) }
        )
        sysCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Диагностика и статистика", "Diagnostics & Statistics"),
                subtitle = BalgramLocale.tr("Анонимная телеметрия и журнал сбоев", "Anonymous telemetry and crash logs"),
                iconRes = R.drawable.msg_stats,
                iconTint = 0xFF64748B.toInt(),
                showDivider = true
            ) { presentFragment(DiagnosticsSettingsActivity()) }
        )

        val privacyDisabled = BalgramConfig.isPrivacySubsystemDisabled()
        sysCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Модуль приватности и истории", "Privacy & history module"),
                subtitle = if (privacyDisabled) {
                    BalgramLocale.tr(
                        "Полностью отключён (БД удалена). Включите, чтобы вернуть раздел в главное меню.",
                        "Completely disabled (DB removed). Enable to restore it in the main menu."
                    )
                } else {
                    BalgramLocale.tr(
                        "Включён. Отключение полностью удалит локальную БД и скроет все элементы интерфейса.",
                        "Enabled. Disabling completely deletes local DB and hides all UI elements."
                    )
                },
                checked = !privacyDisabled,
                showDivider = false
            ) { enable ->
                if (enable) {
                    AyuMessageManager.restorePrivacySubsystem(context)
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Модуль приватности и истории восстановлен", "Privacy & history module restored"),
                        Toast.LENGTH_SHORT
                    ).show()
                    rebuildUi(context)
                } else {
                    AyuMessageManager.destroyAndPurgeAll(context)
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Модуль приватности и истории полностью отключён", "Privacy & history module completely disabled"),
                        Toast.LENGTH_SHORT
                    ).show()
                    rebuildUi(context)
                }
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, sysCard)
    }
}
