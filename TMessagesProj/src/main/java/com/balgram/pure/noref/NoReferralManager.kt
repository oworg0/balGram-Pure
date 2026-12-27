package com.balgram.pure.noref

import android.content.Context
import android.net.Uri
import android.text.Spannable
import android.text.TextPaint
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.DialogsActivity
import org.telegram.ui.LaunchActivity
import org.telegram.ui.MainTabsActivity
import java.util.Locale

/**
 * Anti-referral (`No Referral`) detection, link highlighting, click interception,
 * chat scope filtering, and `.noref` command handler.
 */
object NoReferralManager {

    data class ReferralInfo(
        val originalUrl: String,
        val botUsername: String,
        val appShortName: String?,
        val paramName: String,
        val paramValue: String,
        val cleanUrl: String
    )

    private val NON_BOT_PATHS = setOf(
        "joinchat", "addstickers", "addemoji", "c", "s", "share", "proxy", "socks",
        "iv", "boost", "confirmphone", "login", "giftcode", "addlist", "balgram",
        "addtheme", "setlanguage", "bg", "msg", "msg_url", "contact", "nft", "invoice",
        "m", "a", "folder", "starref", "web"
    )

    private val REF_PARAMS = setOf("start", "startapp", "startattach")
    private val TELEGRAM_HOSTS = setOf("t.me", "telegram.me", "telegram.dog", "www.t.me", "www.telegram.me")
    private val BOT_USERNAME_REGEX = Regex("^[A-Za-z][A-Za-z0-9_]{3,63}$")

    private val bypassFlag = ThreadLocal<Boolean>()

    @JvmStatic
    fun isHighlightEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isNoRefHighlightEnabled()

    @JvmStatic
    fun getHighlightColor(): Int =
        if (BalgramConfig.isInitialized()) BalgramConfig.getNoRefHighlightColor()
        else BalgramConfig.DEFAULT_NOREF_HIGHLIGHT_COLOR

    @JvmStatic
    fun parseChatIds(raw: String): LinkedHashSet<Long> {
        val result = LinkedHashSet<Long>()
        if (raw.isBlank()) return result
        for (part in raw.split(',', ';', ' ', '\n')) {
            val cleaned = part.trim()
            if (cleaned.isEmpty()) continue
            val id = cleaned.toLongOrNull() ?: continue
            if (id != 0L) result.add(id)
        }
        return result
    }

    @JvmStatic
    fun shouldHandleInDialog(dialogId: Long): Boolean {
        if (!BalgramConfig.isInitialized()) return false
        val ids = parseChatIds(BalgramConfig.getNoRefChatIds())
        val onlySelected = BalgramConfig.isNoRefOnlySelectedChats()
        return if (onlySelected) {
            dialogId != 0L && ids.contains(dialogId)
        } else {
            !ids.contains(dialogId)
        }
    }

    @JvmStatic
    fun parseReferralUrl(rawUrl: String?): ReferralInfo? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val normalized = when {
            trimmed.startsWith("tg:", ignoreCase = true) && !trimmed.startsWith("tg://", ignoreCase = true) ->
                "tg://" + trimmed.substring(3)
            !trimmed.contains("://") && (
                trimmed.startsWith("t.me/", ignoreCase = true) ||
                    trimmed.startsWith("telegram.me/", ignoreCase = true) ||
                    trimmed.startsWith("telegram.dog/", ignoreCase = true)
                ) -> "https://$trimmed"
            else -> trimmed
        }
        val uri = try {
            Uri.parse(normalized)
        } catch (_: Throwable) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()

        if (scheme == "tg" && host == "resolve") {
            val domain = uri.getQueryParameter("domain")?.trim()?.removePrefix("@").orEmpty()
            if (!isValidBotPath(domain)) return null
            val refPair = findRefParam(uri) ?: return null
            val appName = uri.getQueryParameter("appname")?.trim()?.takeIf { it.isNotEmpty() }
            val clean = if (appName != null) "https://t.me/$domain/$appName" else "https://t.me/$domain"
            return ReferralInfo(trimmed, domain, appName, refPair.first, refPair.second, clean)
        }

        if ((scheme == "http" || scheme == "https") && host in TELEGRAM_HOSTS) {
            val segs = uri.pathSegments ?: return null
            if (segs.isEmpty()) return null
            val first = segs[0].trim().removePrefix("@")
            if (!isValidBotPath(first)) return null
            val refPair = findRefParam(uri) ?: return null
            val appName = if (segs.size >= 2) segs[1].trim().takeIf { it.isNotEmpty() } else null
            val cleanBase = if (appName != null) "https://t.me/$first/$appName" else "https://t.me/$first"
            val keptParams = ArrayList<String>()
            for (name in uri.queryParameterNames) {
                if (name.lowercase(Locale.ROOT) in REF_PARAMS) continue
                val value = uri.getQueryParameter(name) ?: continue
                keptParams.add("${Uri.encode(name)}=${Uri.encode(value)}")
            }
            val cleanUrl = if (keptParams.isEmpty()) cleanBase else "$cleanBase?${keptParams.joinToString("&")}"
            return ReferralInfo(trimmed, first, appName, refPair.first, refPair.second, cleanUrl)
        }

        return null
    }

    private fun isValidBotPath(segment: String): Boolean {
        if (segment.isEmpty()) return false
        val lower = segment.lowercase(Locale.ROOT)
        if (lower in NON_BOT_PATHS) return false
        return BOT_USERNAME_REGEX.matches(segment)
    }

    private fun findRefParam(uri: Uri): Pair<String, String>? {
        val names = try {
            uri.queryParameterNames
        } catch (_: Throwable) {
            return null
        }
        for (name in names) {
            if (name.lowercase(Locale.ROOT) in REF_PARAMS) {
                val value = uri.getQueryParameter(name).orEmpty()
                if (value.isNotEmpty()) {
                    return name to value
                }
            }
        }
        return null
    }

    @JvmStatic
    fun resolveHighlightColor(url: String?): Int {
        if (!isHighlightEnabled() || url.isNullOrBlank()) return 0
        return if (parseReferralUrl(url) != null) getHighlightColor() else 0
    }

    @JvmStatic
    fun resolveHighlightColorForDialog(url: String?, dialogId: Long): Int {
        if (!isHighlightEnabled() || url.isNullOrBlank()) return 0
        if (dialogId != 0L && !shouldHandleInDialog(dialogId)) return 0
        return if (parseReferralUrl(url) != null) getHighlightColor() else 0
    }

    @JvmStatic
    fun applyHighlightPaint(color: Int, paint: TextPaint?) {
        if (color != 0 && paint != null) {
            paint.color = color
        }
    }

    /**
     * Checks whether the link should be highlighted when `MessageObject.addEntitiesToText` runs.
     * Note: actual color mutation happens in `URLSpanBrowser` / `URLSpanReplacement` via `pureHighlightColor`.
     */
    @JvmStatic
    fun isReferralUrl(url: String?): Boolean = parseReferralUrl(url) != null

    @JvmStatic
    fun interceptUrlClick(
        fragment: BaseFragment?,
        rawUrl: String?,
        dialogId: Long,
        openOriginalAction: Runnable?
    ): Boolean {
        if (bypassFlag.get() == true) return false
        if (!BalgramConfig.isInitialized()) return false
        val info = parseReferralUrl(rawUrl) ?: return false
        if (!shouldHandleInDialog(dialogId)) return false
        val context = fragment?.parentActivity ?: fragment?.context ?: return false

        // Only intercept when highlighting is on or user configured No Referral explicitly;
        // Wait: ask/bypass is active whenever enabled in scope. Check if user opted in or
        // keep ask/bypass active only when highlight OR any non-default noref setting is configured.
        if (!isActiveForIntercept()) return false

        if (BalgramConfig.isNoRefAskOnOpen()) {
            showInterceptDialog(context, info, openOriginalAction)
        } else {
            performBypass(context, fragment, info)
        }
        return true
    }

    @JvmStatic
    fun interceptBrowserOpen(context: Context?, uri: Uri?): Boolean {
        if (context == null || uri == null) return false
        if (bypassFlag.get() == true) return false
        if (!isActiveForIntercept()) return false
        val raw = uri.toString()
        val info = parseReferralUrl(raw) ?: return false
        val activeDialog = resolveActiveDialogId()
        if (activeDialog != 0L && !shouldHandleInDialog(activeDialog)) return false
        if (BalgramConfig.isNoRefAskOnOpen()) {
            AndroidUtilities.runOnUIThread {
                showInterceptDialog(context, info) {
                    openUrlBypassingIntercept(context, raw)
                }
            }
        } else {
            val fragment = LaunchActivity.getLastFragment()
            AndroidUtilities.runOnUIThread {
                performBypass(context, fragment, info)
            }
        }
        return true
    }

    private fun isActiveForIntercept(): Boolean {
        if (!BalgramConfig.isInitialized()) return false
        return BalgramConfig.isNoRefHighlightEnabled() ||
            BalgramConfig.isNoRefOnlySelectedChats() ||
            BalgramConfig.getNoRefChatIds().isNotBlank() ||
            !BalgramConfig.isNoRefAskOnOpen() ||
            !BalgramConfig.isNoRefOpenBotWithoutRef()
    }

    private fun resolveActiveDialogId(): Long {
        return try {
            val last = LaunchActivity.getLastFragment()
            if (last is org.telegram.ui.ChatActivity) last.dialogId else 0L
        } catch (_: Throwable) {
            0L
        }
    }

    private fun showInterceptDialog(
        context: Context,
        info: ReferralInfo,
        openOriginalAction: Runnable?
    ) {
        val fragment = LaunchActivity.getLastFragment()
        val msg = BalgramLocale.trFmt(
            "Обнаружен реферальный параметр (%s=%s) для бота @%s.\n\nОткрыть с рефералом или обойти?",
            "Referral parameter detected (%s=%s) for bot @%s.\n\nOpen with referral or bypass?",
            info.paramName,
            info.paramValue.take(48),
            info.botUsername
        )
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Реферальная ссылка", "Referral link"))
            .setMessage(msg)
            .setPositiveButton(BalgramLocale.tr("Обойти", "Bypass")) { _, _ ->
                performBypass(context, fragment, info)
            }
            .setNeutralButton(BalgramLocale.tr("Открыть с рефералом", "Open with referral")) { _, _ ->
                if (openOriginalAction != null) {
                    runWithBypass { openOriginalAction.run() }
                } else {
                    openUrlBypassingIntercept(context, info.originalUrl)
                }
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    @JvmStatic
    fun performBypass(context: Context, fragment: BaseFragment?, info: ReferralInfo) {
        if (BalgramConfig.isNoRefOpenBotWithoutRef()) {
            openUrlBypassingIntercept(context, info.cleanUrl)
        } else {
            openUsernameInSearch(fragment, "@${info.botUsername}")
        }
    }

    @JvmStatic
    fun openUrlBypassingIntercept(context: Context, url: String) {
        runWithBypass {
            Browser.openUrl(context, Uri.parse(url))
        }
    }

    private inline fun runWithBypass(block: () -> Unit) {
        val prev = bypassFlag.get()
        bypassFlag.set(true)
        try {
            block()
        } finally {
            bypassFlag.set(prev == true)
        }
    }

    private fun openUsernameInSearch(fragment: BaseFragment?, query: String) {
        val activity = LaunchActivity.instance
        if (activity != null) {
            try {
                val stack = activity.actionBarLayout?.fragmentStack
                if (stack != null) {
                    for (i in stack.size - 1 downTo 0) {
                        val f = stack[i]
                        if (f is DialogsActivity) {
                            while (stack.size - 1 > i) {
                                activity.actionBarLayout.removeFragmentFromStack(stack[stack.size - 1])
                            }
                            activity.actionBarLayout.rebuildFragments(0)
                            AndroidUtilities.runOnUIThread({ f.search(query, true) }, 120L)
                            return
                        }
                        if (f is MainTabsActivity && f.dialogsActivity != null) {
                            while (stack.size - 1 > i) {
                                activity.actionBarLayout.removeFragmentFromStack(stack[stack.size - 1])
                            }
                            activity.actionBarLayout.rebuildFragments(0)
                            val dialogs = f.dialogsActivity
                            AndroidUtilities.runOnUIThread({ dialogs.search(query, true) }, 120L)
                            return
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        val target = DialogsActivity(null)
        (fragment ?: LaunchActivity.getLastFragment())?.presentFragment(target)
        AndroidUtilities.runOnUIThread({ target.search(query, true) }, 220L)
    }

    /**
     * Handles `.noref` sent inside a chat: toggles current dialogId in the saved list
     * and shows a Bulletin without sending the command to the server.
     */
    @JvmStatic
    fun handleChatCommand(fragment: BaseFragment?, dialogId: Long, text: CharSequence?): Boolean {
        if (dialogId == 0L || text == null) return false
        val trimmed = text.toString().trim()
        if (!trimmed.equals(".noref", ignoreCase = true)) return false

        val ids = parseChatIds(BalgramConfig.getNoRefChatIds())
        val onlySelected = BalgramConfig.isNoRefOnlySelectedChats()
        val added = if (ids.contains(dialogId)) {
            ids.remove(dialogId)
            false
        } else {
            ids.add(dialogId)
            true
        }
        BalgramConfig.setNoRefChatIds(ids.joinToString(","))

        val status = when {
            onlySelected && added -> BalgramLocale.tr(
                "Чат добавлен в список обхода рефералок",
                "Chat added to referral bypass list"
            )
            onlySelected && !added -> BalgramLocale.tr(
                "Чат убран из списка обхода рефералок",
                "Chat removed from referral bypass list"
            )
            !onlySelected && added -> BalgramLocale.tr(
                "Чат добавлен в исключения обхода рефералок",
                "Chat added to referral bypass exceptions"
            )
            else -> BalgramLocale.tr(
                "Чат убран из исключений обхода рефералок",
                "Chat removed from referral bypass exceptions"
            )
        }
        AndroidUtilities.runOnUIThread {
            try {
                val host = fragment ?: LaunchActivity.getLastFragment()
                if (host != null && host.fragmentView != null) {
                    BulletinFactory.of(host).createSimpleBulletin(R.raw.info, status).show(true)
                }
            } catch (_: Throwable) {
            }
        }
        return true
    }

    @Suppress("UNUSED_PARAMETER")
    @JvmStatic
    fun unusedSpannableGuard(spannable: Spannable?) = Unit
}
