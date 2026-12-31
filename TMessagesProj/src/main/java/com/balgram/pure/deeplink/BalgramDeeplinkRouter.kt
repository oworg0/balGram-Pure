package com.balgram.pure.deeplink

import android.net.Uri
import android.widget.Toast
import com.balgram.pure.network.TgWsProxyManager
import com.balgram.pure.ui.AboutBalgramActivity
import com.balgram.pure.ui.AiRolesActivity
import com.balgram.pure.ui.AiServicesListActivity
import com.balgram.pure.ui.AiSettingsActivity
import com.balgram.pure.ui.AppearanceSettingsActivity
import com.balgram.pure.ui.AyuGramSettingsActivity
import com.balgram.pure.ui.BadgesSettingsActivity
import com.balgram.pure.ui.BalgramPureSettingsActivity
import com.balgram.pure.ui.CalcResultsSettingsActivity
import com.balgram.pure.ui.ChatsMediaSettingsActivity
import com.balgram.pure.ui.ChatsSettingsActivity
import com.balgram.pure.ui.DevAdminUiHelper
import com.balgram.pure.ui.DiagnosticsSettingsActivity
import com.balgram.pure.ui.FeatureVotingActivity
import com.balgram.pure.ui.HallOfFameActivity
import com.balgram.pure.ui.HideClutterSettingsActivity
import com.balgram.pure.ui.IconPacksSettingsActivity
import com.balgram.pure.ui.InterfaceHubSettingsActivity
import com.balgram.pure.ui.InterfaceTweaksActivity
import com.balgram.pure.ui.MediaCameraSettingsActivity
import com.balgram.pure.ui.MoreFeaturesSettingsActivity
import com.balgram.pure.ui.NavigationSettingsActivity
import com.balgram.pure.ui.SpeechSettingsActivity
import com.balgram.pure.ui.TgWsProxySettingsActivity
import com.balgram.pure.relay.DonorAuthManager
import com.balgram.pure.ui.community.BalgramCommunityHelper
import com.balgram.pure.ui.search.BalgramSettingsSearchIndex
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.LaunchActivity
import org.telegram.ui.PremiumPreviewFragment
import java.util.Locale

/**
 * Handles internal balGram Pure deeplinks:
 * - tg://balgram/<route>
 * - balgram://<route>
 * - https://t.me/balgramSettings?s=<key>
 *
 * Preserves legacy route aliases ("elements", "dock", "drawer", "privacy", "more", etc.)
 * mapped cleanly to the new 6-category settings architecture.
 */
object BalgramDeeplinkRouter {

    @JvmStatic
    fun canHandle(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if ((scheme == "tg" && host == "balgram") || scheme == "balgram") return true
        return SettingsDeeplinkPreviewHelper.extractSettingKey(uri.toString()) != null
    }

    @JvmStatic
    fun canHandle(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.trim().lowercase(Locale.ROOT)
        if (lower.startsWith("tg://balgram") ||
            lower.startsWith("tg:balgram") ||
            lower.startsWith("balgram://")
        ) {
            return true
        }
        return SettingsDeeplinkPreviewHelper.extractSettingKey(url) != null
    }

    @JvmStatic
    fun handle(activity: LaunchActivity?, uri: Uri?): Boolean {
        if (activity == null || uri == null || !canHandle(uri)) return false
        val route = extractRoute(uri)
        AndroidUtilities.runOnUIThread {
            executeRoute(activity, route, uri)
        }
        return true
    }

    @JvmStatic
    fun handleUrl(activity: LaunchActivity?, rawUrl: String?): Boolean {
        if (activity == null || rawUrl.isNullOrBlank()) return false
        val normalized = rawUrl.trim().replaceFirst(Regex("^tg:balgram", RegexOption.IGNORE_CASE), "tg://balgram")
        return try {
            handle(activity, Uri.parse(normalized))
        } catch (_: Throwable) {
            false
        }
    }

    private fun extractRoute(uri: Uri): String {
        val scheme = uri.scheme?.lowercase(Locale.ROOT).orEmpty()
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val path = uri.path.orEmpty().trim('/').lowercase(Locale.ROOT)
        return when {
            scheme == "balgram" -> {
                if (host.isEmpty()) path
                else if (path.isEmpty()) host
                else "$host/$path"
            }
            else -> path
        }.ifEmpty { "settings" }
    }

    private fun executeRoute(activity: LaunchActivity, route: String, uri: Uri? = null) {
        val settingKey = SettingsDeeplinkPreviewHelper.extractSettingKey(uri?.toString())
        if (!settingKey.isNullOrBlank()) {
            val entry = BalgramSettingsSearchIndex.findVisibleEntryByKey(settingKey) ?: return
            val customAction = entry.action
            if (customAction != null) {
                val host = LaunchActivity.getLastFragment() ?: run {
                    val hub = BalgramPureSettingsActivity()
                    try { activity.presentFragment(hub, false, false) } catch (_: Throwable) {}
                    hub
                }
                customAction(host)
            } else {
                BalgramSettingsSearchIndex.setPendingHighlight(entry.targetQuery)
                try {
                    activity.presentFragment(entry.fragmentFactory(), false, false)
                } catch (_: Throwable) {
                }
            }
            return
        }

        when (route) {
            "auth" -> {
                val code = uri?.getQueryParameter("code").orEmpty()
                if (code.isNotBlank()) {
                    DonorAuthManager.completeAuthFromCode(activity, code)
                }
                return
            }
            "admin" -> {
                if (!com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserDeveloper()) return
                val host = LaunchActivity.getLastFragment() ?: run {
                    val about = AboutBalgramActivity()
                    try { activity.presentFragment(about, false, false) } catch (_: Throwable) {}
                    about
                }
                DevAdminUiHelper.openAdminPanel(host)
                return
            }
            "proxy/toggle" -> {
                val nowOn = TgWsProxyManager.toggle()
                Toast.makeText(
                    activity,
                    com.balgram.pure.i18n.BalgramLocale.tr(
                        if (nowOn) "Обход блокировок включён" else "Обход блокировок выключен",
                        if (nowOn) "Proxy bypass enabled" else "Proxy bypass disabled"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            "community" -> {
                val host = LaunchActivity.getLastFragment() ?: run {
                    val about = AboutBalgramActivity()
                    try {
                        activity.presentFragment(about, false, false)
                    } catch (_: Throwable) {
                    }
                    about
                }
                BalgramCommunityHelper.openCommunity(host, UserConfig.selectedAccount)
                return
            }
        }

        val target: BaseFragment = when (route) {
            "settings", "hub", "" -> BalgramPureSettingsActivity()
            "appearance", "theme", "icons", "fonts", "seasonal" -> AppearanceSettingsActivity()
            "icon_packs", "iconpacks", "icon_pack", "settings/icon_packs" -> IconPacksSettingsActivity()
            "interface", "elements" -> InterfaceHubSettingsActivity()
            "navigation", "dock", "drawer" -> NavigationSettingsActivity()
            "pillstack" -> com.balgram.pure.pillstack.PillStackSettingsActivity()
            "chatlist", "tweaks" -> InterfaceTweaksActivity()
            "profiles", "id_dc", "profile" -> MoreFeaturesSettingsActivity()
            "hide", "clutter", "hide_clutter" -> HideClutterSettingsActivity()
            "chats", "chats_media" -> ChatsMediaSettingsActivity()
            "messages" -> ChatsSettingsActivity()
            "calc", "calc_results", "calculator", "smart_input" -> CalcResultsSettingsActivity()
            "privacy", "ghost", "history" -> {
                if (com.balgram.pure.config.BalgramConfig.isPrivacySubsystemDisabled()) {
                    BalgramPureSettingsActivity()
                } else {
                    AyuGramSettingsActivity()
                }
            }
            "proxy", "network", "ws", "websocket", "wsproxy" -> TgWsProxySettingsActivity()
            "more", "useful", "features", "general" -> MoreFeaturesSettingsActivity()
            "ai", "assistant", "ai_chat" -> AiSettingsActivity()
            "ai_services", "services" -> AiServicesListActivity()
            "ai_roles", "roles" -> AiRolesActivity()
            "speech", "stt", "tts" -> SpeechSettingsActivity()
            "badges" -> BadgesSettingsActivity()
            "hall_of_fame", "hof" -> HallOfFameActivity()
            "voting", "polls" -> FeatureVotingActivity()
            "about", "update", "support" -> AboutBalgramActivity()
            "player" -> com.balgram.pure.player.PlayerSettingsActivity()
            "playlists" -> com.balgram.pure.player.PlaylistsActivity()
            "artists", "music_artists" -> com.balgram.pure.player.MusicArtistsActivity()
            "local_music", "music" -> com.balgram.pure.player.BalgramMusicTabActivity()
            "recap" -> com.balgram.pure.player.MusicRecapActivity()
            "wallet_card", "walletcard" -> com.balgram.pure.wallet.WalletCardCustomizerActivity()
            "media", "camera" -> MediaCameraSettingsActivity()
            "diagnostics", "stats", "logs" -> DiagnosticsSettingsActivity()
            "noref", "noreferral" -> com.balgram.pure.noref.NoReferralSettingsActivity()
            else -> BalgramPureSettingsActivity()
        }

        try {
            activity.presentFragment(target, false, false)
        } catch (_: Throwable) {
        }
    }
}
