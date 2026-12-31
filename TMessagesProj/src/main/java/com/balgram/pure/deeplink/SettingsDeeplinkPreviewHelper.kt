package com.balgram.pure.deeplink

import android.net.Uri
import android.text.Spannable
import android.text.Spanned
import android.text.TextUtils
import android.text.style.URLSpan
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.search.BalgramSettingsSearchIndex
import org.telegram.messenger.MessageObject
import org.telegram.tgnet.TLRPC
import org.telegram.ui.Components.URLSpanBrowser
import java.util.Locale
import java.util.regex.Pattern

/**
 * Parses and previews clickable balGram Pure settings links in chat messages:
 * - `balgram://settings/<key>`
 * - `tg://balgram/settings/<key>`
 * - `https://t.me/balgramSettings?s=<key>` (also `http://`, `telegram.me`, `telegram.dog`)
 *
 * Strictly enforces Zero-Clutter: if a key resolves to a hidden/restricted entry
 * (e.g. `dev_admin` for non-developers, `beta` for non-supporters), neither preview
 * nor navigation is exposed.
 */
object SettingsDeeplinkPreviewHelper {

    const val WEBPAGE_TYPE = "balgram_setting"

    private val SETTING_URL_PATTERN = Pattern.compile(
        "(?:balgram://settings/([A-Za-z0-9_\\-]+)|tg://balgram/settings/([A-Za-z0-9_\\-]+)|https?://(?:t\\.me|telegram\\.me|telegram\\.dog)/balgramSettings\\?[^\\s#]*\\bs=([A-Za-z0-9_\\-]+))",
        Pattern.CASE_INSENSITIVE
    )

    private val TELEGRAM_HOSTS = setOf("t.me", "telegram.me", "telegram.dog", "www.t.me", "www.telegram.me")

    @JvmStatic
    fun extractSettingKey(rawUrl: String?): String? {
        if (rawUrl.isNullOrBlank()) return null
        val trimmed = rawUrl.trim()
        val uri = try {
            Uri.parse(trimmed)
        } catch (_: Throwable) {
            return null
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return null
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        val segments = uri.pathSegments.orEmpty()

        // balgram://settings/<key>
        if (scheme == "balgram" && host == "settings" && segments.isNotEmpty()) {
            return segments[0].trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
        }
        // tg://balgram/settings/<key>
        if (scheme == "tg" && host == "balgram" && segments.size >= 2 && segments[0].equals("settings", ignoreCase = true)) {
            return segments[1].trim().lowercase(Locale.ROOT).takeIf { it.isNotEmpty() }
        }
        // https://t.me/balgramSettings?s=<key>
        if ((scheme == "http" || scheme == "https") && host in TELEGRAM_HOSTS &&
            segments.isNotEmpty() && segments[0].equals("balgramSettings", ignoreCase = true)
        ) {
            return uri.getQueryParameter("s")?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        }
        return null
    }

    @JvmStatic
    fun findFirstSettingLink(text: CharSequence?): Pair<String, String>? {
        if (text == null || text.length < 18) return null
        val s = text.toString()
        if (!s.contains("settings", ignoreCase = true)) return null
        val matcher = SETTING_URL_PATTERN.matcher(s)
        while (matcher.find()) {
            val fullUrl = matcher.group(0) ?: continue
            val key = (matcher.group(1) ?: matcher.group(2) ?: matcher.group(3))
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?: continue
            // Return only if visible for the current user (Zero-Clutter).
            if (BalgramSettingsSearchIndex.findVisibleEntryByKey(key) != null) {
                return fullUrl to key
            }
        }
        return null
    }

    @JvmStatic
    fun createWebPageIfMatching(messageObject: MessageObject?): TLRPC.TL_webPage? {
        if (messageObject == null || messageObject.isRestrictedMessage || messageObject.isSponsored) return null
        val text = messageObject.messageText ?: messageObject.caption
        if (TextUtils.isEmpty(text)) return null
        val match = findFirstSettingLink(text) ?: return null
        val entry = BalgramSettingsSearchIndex.findVisibleEntryByKey(match.second) ?: return null

        return TLRPC.TL_webPage().apply {
            id = 0L
            url = match.first
            display_url = "balgram://settings/${match.second}"
            site_name = "balGram Pure"
            title = entry.title
            description = entry.section
            type = WEBPAGE_TYPE
            flags = flags or 1 or 2 or 4 or 8
        }
    }

    @JvmStatic
    fun annotateSettingLinks(spannable: Spannable?) {
        if (spannable == null || spannable.length < 18) return
        val s = spannable.toString()
        if (!s.contains("balgram://settings/", ignoreCase = true) &&
            !s.contains("tg://balgram/settings/", ignoreCase = true) &&
            !s.contains("balgramSettings?", ignoreCase = true)
        ) {
            return
        }
        val matcher = SETTING_URL_PATTERN.matcher(s)
        while (matcher.find()) {
            val start = matcher.start()
            val end = matcher.end()
            val url = matcher.group(0) ?: continue
            val key = (matcher.group(1) ?: matcher.group(2) ?: matcher.group(3))
                ?.trim()
                ?.lowercase(Locale.ROOT)
                ?: continue
            // Zero-Clutter: only linkify visible/allowed settings
            if (BalgramSettingsSearchIndex.findVisibleEntryByKey(key) == null) continue
            val existing = spannable.getSpans(start, end, URLSpan::class.java)
            if (existing != null && existing.isNotEmpty()) continue
            spannable.setSpan(URLSpanBrowser(url), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    @JvmStatic
    fun getOpenButtonLabel(): String = BalgramLocale.tr("Открыть", "Open")

    @JvmStatic
    fun isSettingsWebPage(webPage: TLRPC.WebPage?): Boolean =
        webPage != null && WEBPAGE_TYPE == webPage.type
}
