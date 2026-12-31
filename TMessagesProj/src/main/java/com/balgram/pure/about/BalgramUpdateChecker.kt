package com.balgram.pure.about

import android.content.Context
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Checks GitHub releases for newer balGram Pure builds (every 12h when enabled).
 * Update URL is centralized in [BalgramSupportConfig.GITHUB_LATEST_RELEASE_API].
 */
object BalgramUpdateChecker {

    const val KEY_AUTO_CHECK = "update_auto_check_enabled"
    const val KEY_LAST_CHECK_MS = "update_last_check_ms"
    const val KEY_LATEST_TAG = "update_latest_tag"
    const val KEY_LATEST_URL = "update_latest_url"
    const val KEY_LATEST_APK_URL = "update_latest_apk_url"
    const val KEY_LATEST_NOTES = "update_latest_notes"
    const val KEY_DISMISSED_TAG = "update_dismissed_tag"
    const val KEY_LAST_STATUS = "update_last_status"
    const val KEY_LATEST_BETA_TAG = "update_latest_beta_tag"
    const val KEY_LATEST_BETA_URL = "update_latest_beta_url"
    const val KEY_LATEST_BETA_APK_URL = "update_latest_beta_apk_url"
    const val KEY_LATEST_BETA_NOTES = "update_latest_beta_notes"

    private const val CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val STATUS_UP_TO_DATE = "code:up_to_date"
    private const val STATUS_AVAILABLE_PREFIX = "code:available:"
    private const val STATUS_NO_RELEASES = "code:no_releases"
    private const val STATUS_HTTP_PREFIX = "code:http:"
    private const val STATUS_NETWORK = "code:network"

    data class UpdateInfo(
        val tag: String,
        val htmlUrl: String,
        val apkDownloadUrl: String,
        val releaseNotes: String,
        val isNewer: Boolean
    )

    fun interface Listener {
        fun onUpdateStateChanged()
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-updater").apply { isDaemon = true }
    }

    @Volatile
    private var checking = false

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) l.onUpdateStateChanged()
        }
    }

    @JvmStatic
    fun isAutoCheckEnabled(): Boolean =
        if (BalgramConfig.isInitialized()) BalgramConfig.getBoolean(KEY_AUTO_CHECK, true) else true

    @JvmStatic
    fun isBetaChannelEnabled(): Boolean =
        if (BalgramConfig.isInitialized()) BalgramConfig.isBetaUpdatesEnabled() else false

    @JvmStatic
    fun setBetaChannelEnabled(enabled: Boolean) {
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setBetaUpdatesEnabled(enabled)
            notifyListeners()
        }
    }

    @JvmStatic
    fun setAutoCheckEnabled(enabled: Boolean) {
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setBoolean(KEY_AUTO_CHECK, enabled)
        }
    }

    @JvmStatic
    fun isChecking(): Boolean = checking

    @JvmStatic
    fun getLastCheckFormatted(): String {
        val ts = if (BalgramConfig.isInitialized()) BalgramConfig.getLong(KEY_LAST_CHECK_MS, 0L) else 0L
        if (ts <= 0L) return BalgramLocale.tr("Никогда", "Never")
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ts))
        } catch (_: Throwable) {
            "—"
        }
    }

    private fun formatStatusCode(raw: String): String {
        return when {
            raw == STATUS_UP_TO_DATE -> BalgramLocale.tr("Установлена актуальная версия", "Up to date")
            raw.startsWith(STATUS_AVAILABLE_PREFIX) -> {
                val tag = raw.removePrefix(STATUS_AVAILABLE_PREFIX)
                BalgramLocale.trFmt("Доступно обновление: %s", "Update available: %s", tag)
            }
            raw == STATUS_NO_RELEASES -> BalgramLocale.tr(
                "Релизы на GitHub пока не опубликованы",
                "No GitHub releases published yet"
            )
            raw.startsWith(STATUS_HTTP_PREFIX) -> {
                val code = raw.removePrefix(STATUS_HTTP_PREFIX).toIntOrNull() ?: 0
                BalgramLocale.trFmt("Ошибка GitHub API (HTTP %d)", "GitHub API error (HTTP %d)", code)
            }
            raw == STATUS_NETWORK -> BalgramLocale.tr(
                "Не удалось проверить (нет сети)",
                "Could not check (no connection)"
            )
            else -> {
                val available = getAvailableUpdate(includeDismissed = true)
                val ts = if (BalgramConfig.isInitialized()) BalgramConfig.getLong(KEY_LAST_CHECK_MS, 0L) else 0L
                when {
                    available != null -> BalgramLocale.trFmt("Доступно обновление: %s", "Update available: %s", available.tag)
                    ts > 0L -> BalgramLocale.tr("Проверено ранее", "Checked earlier")
                    else -> BalgramLocale.tr("Не проверялось", "Not checked")
                }
            }
        }
    }

    @JvmStatic
    fun getLastStatus(): String {
        if (!BalgramConfig.isInitialized()) {
            return BalgramLocale.tr("Не проверялось", "Not checked")
        }
        return formatStatusCode(BalgramConfig.getString(KEY_LAST_STATUS, ""))
    }

    @JvmStatic
    fun getAvailableUpdate(includeDismissed: Boolean = false): UpdateInfo? {
        if (!BalgramConfig.isInitialized()) return null
        val tag = BalgramConfig.getString(KEY_LATEST_TAG, "").trim()
        if (tag.isEmpty()) return null
        val newer = compareVersions(tag, BalgramSupportConfig.BALGRAM_VERSION_NAME) > 0
        if (!newer) return null
        if (!includeDismissed && BalgramConfig.getString(KEY_DISMISSED_TAG, "") == tag) {
            return null
        }
        val htmlUrl = BalgramConfig.getString(KEY_LATEST_URL, BalgramSupportConfig.GITHUB_RELEASES_URL)
            .ifBlank { BalgramSupportConfig.GITHUB_RELEASES_URL }
        val apkUrl = BalgramConfig.getString(KEY_LATEST_APK_URL, "").ifBlank { htmlUrl }
        val notes = BalgramConfig.getString(KEY_LATEST_NOTES, "")
        return UpdateInfo(tag, htmlUrl, apkUrl, notes, true)
    }

    @JvmStatic
    fun getAvailableBetaUpdate(): UpdateInfo? {
        if (!BalgramConfig.isInitialized() || !isBetaChannelEnabled()) return null
        if (!com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserSupporterOrHigher()) return null
        val tag = BalgramConfig.getString(KEY_LATEST_BETA_TAG, "").trim()
        if (tag.isEmpty()) return null
        if (compareVersions(tag, BalgramSupportConfig.BALGRAM_VERSION_NAME) <= 0) return null
        val htmlUrl = BalgramConfig.getString(KEY_LATEST_BETA_URL, BalgramSupportConfig.GITHUB_RELEASES_URL)
            .ifBlank { BalgramSupportConfig.GITHUB_RELEASES_URL }
        val apkUrl = BalgramConfig.getString(KEY_LATEST_BETA_APK_URL, "").ifBlank { htmlUrl }
        val notes = BalgramConfig.getString(KEY_LATEST_BETA_NOTES, "")
        return UpdateInfo(tag, htmlUrl, apkUrl, notes, true)
    }

    @JvmStatic
    fun dismissCurrentBanner() {
        if (!BalgramConfig.isInitialized()) return
        val tag = BalgramConfig.getString(KEY_LATEST_TAG, "").trim()
        if (tag.isNotEmpty()) {
            BalgramConfig.setString(KEY_DISMISSED_TAG, tag)
            notifyListeners()
        }
    }

    @JvmStatic
    fun checkOnLaunchIfNeeded(context: Context?) {
        if (context == null || !BalgramConfig.isInitialized() || !isAutoCheckEnabled()) return
        val last = BalgramConfig.getLong(KEY_LAST_CHECK_MS, 0L)
        if (System.currentTimeMillis() - last >= CHECK_INTERVAL_MS) {
            checkNow(force = false, onComplete = null)
        }
    }

    @JvmStatic
    @JvmOverloads
    fun checkNow(force: Boolean = true, onComplete: ((UpdateInfo?, String) -> Unit)? = null) {
        if (checking) return
        checking = true
        notifyListeners()
        executor.execute {
            var conn: HttpURLConnection? = null
            var resultInfo: UpdateInfo? = null
            var statusCode: String
            val includeBeta = isBetaChannelEnabled()
            val targetUrl = if (includeBeta) {
                BalgramSupportConfig.GITHUB_LATEST_RELEASE_API.removeSuffix("/latest") + "?per_page=10"
            } else {
                BalgramSupportConfig.GITHUB_LATEST_RELEASE_API
            }
            try {
                conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "balGramPure/${BalgramSupportConfig.BALGRAM_VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json: JSONObject? = if (includeBeta && body.trimStart().startsWith("[")) {
                        val arr = org.json.JSONArray(body)
                        var bestStable: JSONObject? = null
                        var bestBeta: JSONObject? = null
                        for (i in 0 until arr.length()) {
                            val item = arr.optJSONObject(i) ?: continue
                            if (item.optBoolean("draft", false)) continue
                            if (item.optBoolean("prerelease", false)) {
                                if (bestBeta == null) bestBeta = item
                            } else {
                                if (bestStable == null) bestStable = item
                            }
                        }
                        if (bestBeta != null && BalgramConfig.isInitialized()) {
                            val bTag = bestBeta.optString("tag_name", "").trim()
                            val bHtml = bestBeta.optString("html_url", BalgramSupportConfig.GITHUB_RELEASES_URL)
                            val bNotes = bestBeta.optString("body", "").take(600)
                            var bApk = ""
                            val bAssets = bestBeta.optJSONArray("assets")
                            if (bAssets != null) {
                                for (k in 0 until bAssets.length()) {
                                    val asset = bAssets.optJSONObject(k) ?: continue
                                    if (asset.optString("name", "").endsWith(".apk", ignoreCase = true)) {
                                        bApk = asset.optString("browser_download_url", "")
                                        break
                                    }
                                }
                            }
                            BalgramConfig.setString(KEY_LATEST_BETA_TAG, bTag)
                            BalgramConfig.setString(KEY_LATEST_BETA_URL, bHtml)
                            BalgramConfig.setString(KEY_LATEST_BETA_APK_URL, bApk)
                            BalgramConfig.setString(KEY_LATEST_BETA_NOTES, bNotes)
                        }
                        bestStable ?: bestBeta
                    } else {
                        JSONObject(body)
                    }
                    if (json == null) {
                        statusCode = STATUS_NO_RELEASES
                    } else {
                    val tag = json.optString("tag_name", "").trim()
                    val htmlUrl = json.optString("html_url", BalgramSupportConfig.GITHUB_RELEASES_URL)
                    val notes = json.optString("body", "").take(600)
                    var apkUrl = ""
                    val assets = json.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optString("name", "")
                            if (name.endsWith(".apk", ignoreCase = true)) {
                                apkUrl = asset.optString("browser_download_url", "")
                                break
                            }
                        }
                    }
                    val newer = tag.isNotEmpty() && compareVersions(tag, BalgramSupportConfig.BALGRAM_VERSION_NAME) > 0
                    if (BalgramConfig.isInitialized()) {
                        BalgramConfig.setLong(KEY_LAST_CHECK_MS, System.currentTimeMillis())
                        BalgramConfig.setString(KEY_LATEST_TAG, tag)
                        BalgramConfig.setString(KEY_LATEST_URL, htmlUrl)
                        BalgramConfig.setString(KEY_LATEST_APK_URL, apkUrl)
                        BalgramConfig.setString(KEY_LATEST_NOTES, notes)
                        if (force && newer) {
                            // If user explicitly pressed "Check now", re-show banner for that tag.
                            BalgramConfig.setString(KEY_DISMISSED_TAG, "")
                        }
                    }
                    statusCode = if (newer) {
                        "$STATUS_AVAILABLE_PREFIX$tag"
                    } else {
                        STATUS_UP_TO_DATE
                    }
                    if (tag.isNotEmpty()) {
                        resultInfo = UpdateInfo(tag, htmlUrl, apkUrl.ifBlank { htmlUrl }, notes, newer)
                    }
                    }
                } else if (code == 404) {
                    statusCode = STATUS_NO_RELEASES
                    if (BalgramConfig.isInitialized()) {
                        BalgramConfig.setLong(KEY_LAST_CHECK_MS, System.currentTimeMillis())
                    }
                } else {
                    statusCode = "$STATUS_HTTP_PREFIX$code"
                }
            } catch (_: Throwable) {
                statusCode = STATUS_NETWORK
            } finally {
                conn?.disconnect()
                checking = false
            }
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setString(KEY_LAST_STATUS, statusCode)
            }
            val statusMsg = formatStatusCode(statusCode)
            notifyListeners()
            onComplete?.let { cb ->
                AndroidUtilities.runOnUIThread { cb(resultInfo, statusMsg) }
            }
        }
    }

    /**
     * Compares semver-like tags with pre-release support (e.g. "v1.0.0" > "1.0.0-beta.2" > "1.0.0-beta.1").
     * Returns >0 if remote is newer, 0 if equal, <0 if older.
     */
    @JvmStatic
    fun compareVersions(remoteRaw: String, localRaw: String): Int {
        data class ParsedVersion(val core: List<Int>, val preRelease: List<String>)

        fun parse(v: String): ParsedVersion {
            val cleaned = v.trim().removePrefix("v").removePrefix("V").substringBefore('+')
            val corePart = cleaned.substringBefore('-')
            val prePart = cleaned.substringAfter('-', missingDelimiterValue = "")
            val core = corePart.split('.').map { it.filter(Char::isDigit).toIntOrNull() ?: 0 }
            val pre = if (prePart.isBlank()) {
                emptyList()
            } else {
                prePart.split('.').filter { it.isNotEmpty() }
            }
            return ParsedVersion(core, pre)
        }

        val r = parse(remoteRaw)
        val l = parse(localRaw)
        val maxCore = maxOf(r.core.size, l.core.size)
        for (i in 0 until maxCore) {
            val rv = r.core.getOrElse(i) { 0 }
            val lv = l.core.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }

        val rStable = r.preRelease.isEmpty()
        val lStable = l.preRelease.isEmpty()
        if (rStable && lStable) return 0
        if (rStable) return 1
        if (lStable) return -1

        val maxPre = maxOf(r.preRelease.size, l.preRelease.size)
        for (i in 0 until maxPre) {
            val rt = r.preRelease.getOrNull(i) ?: return -1
            val lt = l.preRelease.getOrNull(i) ?: return 1
            val rn = rt.toIntOrNull()
            val ln = lt.toIntOrNull()
            val cmp = when {
                rn != null && ln != null -> rn.compareTo(ln)
                rn != null -> -1
                ln != null -> 1
                else -> rt.compareTo(lt, ignoreCase = true)
            }
            if (cmp != 0) return cmp
        }
        return 0
    }
}
