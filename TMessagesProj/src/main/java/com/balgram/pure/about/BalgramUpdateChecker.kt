package com.balgram.pure.about

import android.content.Context
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.security.UpdateIntegrityVerifier
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import java.io.ByteArrayOutputStream
import java.io.File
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
 *
 * Security (Stage 2):
 * - Enforces trusted GitHub HTTPS hosts on release API, HTML, and APK URLs.
 * - Extracts optional SHA-256 digest (GitHub asset `digest` or release notes checksum).
 * - Exposes [verifyUpdateApk] hook delegating to [UpdateIntegrityVerifier] (no signing keys in repo).
 */
object BalgramUpdateChecker {

    const val KEY_AUTO_CHECK = "update_auto_check_enabled"
    const val KEY_LAST_CHECK_MS = "update_last_check_ms"
    const val KEY_LATEST_TAG = "update_latest_tag"
    const val KEY_LATEST_URL = "update_latest_url"
    const val KEY_LATEST_APK_URL = "update_latest_apk_url"
    const val KEY_LATEST_SHA256 = "update_latest_sha256"
    const val KEY_LATEST_NOTES = "update_latest_notes"
    const val KEY_DISMISSED_TAG = "update_dismissed_tag"
    const val KEY_LAST_STATUS = "update_last_status"
    const val KEY_LATEST_BETA_TAG = "update_latest_beta_tag"
    const val KEY_LATEST_BETA_URL = "update_latest_beta_url"
    const val KEY_LATEST_BETA_APK_URL = "update_latest_beta_apk_url"
    const val KEY_LATEST_BETA_SHA256 = "update_latest_beta_sha256"
    const val KEY_LATEST_BETA_NOTES = "update_latest_beta_notes"

    private const val CHECK_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val MAX_API_RESPONSE_BYTES = 1 * 1024 * 1024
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
        val isNewer: Boolean,
        val apkSha256: String = ""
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
        val rawHtml = BalgramConfig.getString(KEY_LATEST_URL, BalgramSupportConfig.GITHUB_RELEASES_URL)
            .ifBlank { BalgramSupportConfig.GITHUB_RELEASES_URL }
        val htmlUrl = if (UpdateIntegrityVerifier.isTrustedUpdateUrl(rawHtml)) rawHtml else BalgramSupportConfig.GITHUB_RELEASES_URL
        val rawApk = BalgramConfig.getString(KEY_LATEST_APK_URL, "")
        val apkUrl = if (UpdateIntegrityVerifier.isTrustedUpdateUrl(rawApk)) rawApk else htmlUrl
        val notes = BalgramConfig.getString(KEY_LATEST_NOTES, "")
        val sha256 = UpdateIntegrityVerifier.normalizeSha256(BalgramConfig.getString(KEY_LATEST_SHA256, ""))
        return UpdateInfo(tag, htmlUrl, apkUrl, notes, true, sha256)
    }

    @JvmStatic
    fun getAvailableBetaUpdate(): UpdateInfo? {
        if (!BalgramConfig.isInitialized() || !isBetaChannelEnabled()) return null
        if (!com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserSupporterOrHigher()) return null
        val tag = BalgramConfig.getString(KEY_LATEST_BETA_TAG, "").trim()
        if (tag.isEmpty()) return null
        if (compareVersions(tag, BalgramSupportConfig.BALGRAM_VERSION_NAME) <= 0) return null
        val rawHtml = BalgramConfig.getString(KEY_LATEST_BETA_URL, BalgramSupportConfig.GITHUB_RELEASES_URL)
            .ifBlank { BalgramSupportConfig.GITHUB_RELEASES_URL }
        val htmlUrl = if (UpdateIntegrityVerifier.isTrustedUpdateUrl(rawHtml)) rawHtml else BalgramSupportConfig.GITHUB_RELEASES_URL
        val rawApk = BalgramConfig.getString(KEY_LATEST_BETA_APK_URL, "")
        val apkUrl = if (UpdateIntegrityVerifier.isTrustedUpdateUrl(rawApk)) rawApk else htmlUrl
        val notes = BalgramConfig.getString(KEY_LATEST_BETA_NOTES, "")
        val sha256 = UpdateIntegrityVerifier.normalizeSha256(BalgramConfig.getString(KEY_LATEST_BETA_SHA256, ""))
        return UpdateInfo(tag, htmlUrl, apkUrl, notes, true, sha256)
    }

    /**
     * Integrity verification hook for any downloaded update APK (SHA-256 + signing certificate).
     */
    @JvmStatic
    fun verifyUpdateApk(
        context: Context,
        apkFile: File,
        info: UpdateInfo
    ): UpdateIntegrityVerifier.VerificationResult =
        UpdateIntegrityVerifier.verifyDownloadedApk(context, apkFile, info.apkSha256)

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

    private fun readBoundedText(conn: HttpURLConnection): String {
        val len = conn.contentLength
        if (len > MAX_API_RESPONSE_BYTES) {
            throw IllegalStateException("Response exceeds max size")
        }
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        conn.inputStream.use { input ->
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > MAX_API_RESPONSE_BYTES) {
                    throw IllegalStateException("Response exceeds max size")
                }
                out.write(buf, 0, n)
            }
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun extractApkAsset(releaseJson: JSONObject, notes: String): Pair<String, String> {
        var apkUrl = ""
        var apkSha256 = ""
        var apkName = ""
        val assets = releaseJson.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    val candidateUrl = asset.optString("browser_download_url", "").trim()
                    if (UpdateIntegrityVerifier.isTrustedUpdateUrl(candidateUrl)) {
                        apkUrl = candidateUrl
                        apkName = name
                        // GitHub Releases API provides asset `digest`: "sha256:<hex>"
                        apkSha256 = UpdateIntegrityVerifier.normalizeSha256(asset.optString("digest", ""))
                    }
                    break
                }
            }
        }
        if (apkSha256.isEmpty()) {
            apkSha256 = UpdateIntegrityVerifier.parseSha256FromReleaseNotes(notes, apkName.ifBlank { null })
        }
        return apkUrl to apkSha256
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
            if (!UpdateIntegrityVerifier.isTrustedUpdateUrl(targetUrl)) {
                checking = false
                statusCode = STATUS_NETWORK
                val statusMsg = formatStatusCode(statusCode)
                notifyListeners()
                onComplete?.let { cb -> AndroidUtilities.runOnUIThread { cb(null, statusMsg) } }
                return@execute
            }
            try {
                conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    instanceFollowRedirects = false
                    connectTimeout = 8000
                    readTimeout = 10000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "balGramPure/${BalgramSupportConfig.BALGRAM_VERSION_NAME}")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val body = readBoundedText(conn)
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
                            val rawBHtml = bestBeta.optString("html_url", BalgramSupportConfig.GITHUB_RELEASES_URL)
                            val bHtml = if (UpdateIntegrityVerifier.isTrustedUpdateUrl(rawBHtml)) rawBHtml else BalgramSupportConfig.GITHUB_RELEASES_URL
                            val fullBNotes = bestBeta.optString("body", "")
                            val bNotes = fullBNotes.take(600)
                            val (bApk, bSha256) = extractApkAsset(bestBeta, fullBNotes)
                            BalgramConfig.setString(KEY_LATEST_BETA_TAG, bTag)
                            BalgramConfig.setString(KEY_LATEST_BETA_URL, bHtml)
                            BalgramConfig.setString(KEY_LATEST_BETA_APK_URL, bApk)
                            BalgramConfig.setString(KEY_LATEST_BETA_SHA256, bSha256)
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
                        val rawHtml = json.optString("html_url", BalgramSupportConfig.GITHUB_RELEASES_URL)
                        val htmlUrl = if (UpdateIntegrityVerifier.isTrustedUpdateUrl(rawHtml)) rawHtml else BalgramSupportConfig.GITHUB_RELEASES_URL
                        val fullNotes = json.optString("body", "")
                        val notes = fullNotes.take(600)
                        val (apkUrl, apkSha256) = extractApkAsset(json, fullNotes)
                        val newer = tag.isNotEmpty() && compareVersions(tag, BalgramSupportConfig.BALGRAM_VERSION_NAME) > 0
                        if (BalgramConfig.isInitialized()) {
                            BalgramConfig.setLong(KEY_LAST_CHECK_MS, System.currentTimeMillis())
                            BalgramConfig.setString(KEY_LATEST_TAG, tag)
                            BalgramConfig.setString(KEY_LATEST_URL, htmlUrl)
                            BalgramConfig.setString(KEY_LATEST_APK_URL, apkUrl)
                            BalgramConfig.setString(KEY_LATEST_SHA256, apkSha256)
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
                            resultInfo = UpdateInfo(tag, htmlUrl, apkUrl.ifBlank { htmlUrl }, notes, newer, apkSha256)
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
