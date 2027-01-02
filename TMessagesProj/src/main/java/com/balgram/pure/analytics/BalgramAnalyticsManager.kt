package com.balgram.pure.analytics

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.security.BalgramRedactor
import com.balgram.pure.security.RemoteManifestVerifier
import com.balgram.pure.ui.theme.PureGraphicsHelper
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.BuildVars
import org.telegram.messenger.SharedConfig
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Strictly anonymized, opt-in telemetry manager for balGram Pure.
 * Disabled by default until the user explicitly enables it or accepts the first-launch opt-in.
 * Never collects phone numbers, usernames, userId, chats, messages, or API keys.
 */
object BalgramAnalyticsManager {

    /**
     * Configure analytics and crashlog endpoints here in one place.
     * Leave URL empty to disable outbound network transmission while keeping local JSON preview and logs active.
     *
     * Optional API key header (do NOT hardcode live server secrets in source — inject at build time if needed):
     * - Sends `Authorization: Bearer <API_KEY>` on every outbound POST when non-empty.
     * - For Supabase endpoints (`*.supabase.co`), also sends `apikey: <API_KEY>`.
     */
    const val ANALYTICS_ENDPOINT_URL = "https://balgram-relay.vercel.app/api/stats"
    const val CRASH_ENDPOINT_URL = "https://balgram-relay.vercel.app/api/crash"
    // Removed hardcoded key from source; TODO(needs-device-verify): confirm relay accepts unauthenticated rate-limited POST or inject BuildConfig key.
    const val ANALYTICS_API_KEY = ""
    const val CRASH_API_KEY = ""

    const val SOURCE_AUTO_JOB = "auto_job"
    const val SOURCE_LAUNCH = "catchup_launch"
    const val SOURCE_RESUME = "catchup_resume"
    const val SOURCE_NETWORK = "catchup_network"
    const val SOURCE_MANUAL = "manual_test"

    private const val CONNECT_TIMEOUT_MS = 5000
    private const val READ_TIMEOUT_MS = 5000
    private const val MAX_RETRIES = 2
    private const val MAX_PAYLOAD_BYTES = 256 * 1024
    private const val DAILY_INTERVAL_MS = 24L * 60L * 60L * 1000L
    private const val ERROR_RETRY_COOLDOWN_MS = 15L * 60L * 1000L

    data class SendResult(
        val success: Boolean,
        val httpCode: Int = 0,
        val attempts: Int = 0,
        val latencyMs: Long = 0L,
        val errorMessage: String = ""
    )

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BalgramAnalytics").apply { isDaemon = true }
    }

    private val sendInFlight = AtomicBoolean(false)

    @JvmStatic
    fun getOrCreateInstallId(): String {
        if (!BalgramConfig.isInitialized()) return ""
        val existing = BalgramConfig.getAnalyticsInstallId()
        if (existing.isNotBlank()) return existing
        val fresh = UUID.randomUUID().toString()
        BalgramConfig.setAnalyticsInstallId(fresh)
        return fresh
    }

    @JvmStatic
    fun getShortInstallId(): String {
        val id = getOrCreateInstallId()
        return if (id.length > 13) "${id.take(8)}…${id.takeLast(4)}" else id.ifEmpty { "—" }
    }

    @JvmStatic
    fun resetInstallId(): String {
        val fresh = UUID.randomUUID().toString()
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setAnalyticsInstallId(fresh)
            BalgramConfig.setAnalyticsLastAppStart(0L)
            BalgramConfig.setAnalyticsLastSentDate("")
            BalgramConfig.setAnalyticsLastAttemptMs(0L)
            BalgramConfig.setAnalyticsLastError("")
            BalgramConfig.setAnalyticsLastSource("")
            BalgramConfig.setAnalyticsLastStatus("reset")
        }
        return fresh
    }

    @JvmStatic
    fun getAppVersionInfo(context: Context): Pair<String, Long> {
        return try {
            val info = context.packageManager.getPackageInfo(context.packageName, 0)
            val versionName = info.versionName?.takeIf { it.isNotBlank() } ?: BuildVars.BUILD_VERSION_STRING
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            versionName to versionCode
        } catch (_: Throwable) {
            BuildVars.BUILD_VERSION_STRING to 0L
        }
    }

    @JvmStatic
    fun getPrimaryAbi(): String {
        return try {
            val supported = Build.SUPPORTED_ABIS
            if (supported != null && supported.isNotEmpty() && !supported[0].isNullOrBlank()) {
                supported[0]
            } else {
                @Suppress("DEPRECATION")
                Build.CPU_ABI ?: "unknown"
            }
        } catch (_: Throwable) {
            "unknown"
        }
    }

    @JvmStatic
    fun getAndroidVersionLabel(): String =
        "${Build.VERSION.RELEASE ?: "unknown"} (SDK ${Build.VERSION.SDK_INT})"

    @JvmStatic
    fun getDeviceModelLabel(): String {
        val manufacturer = Build.MANUFACTURER?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        return when {
            manufacturer.isEmpty() -> model.ifEmpty { "unknown" }
            model.startsWith(manufacturer, ignoreCase = true) -> model
            else -> "$manufacturer $model".trim()
        }
    }

    @JvmStatic
    fun getLanguageCode(): String = BalgramLocale.getLanguageCode()

    @JvmStatic
    fun buildPayloadJson(context: Context, event: String = "app_start"): JSONObject {
        val (appVersion, versionCode) = getAppVersionInfo(context)
        val perfClassCode = try {
            PureGraphicsHelper.perfClassShortCode(SharedConfig.getDevicePerformanceClass())
        } catch (_: Throwable) {
            "UNKNOWN"
        }

        val config = JSONObject().apply {
            put("design_style", BalgramConfig.getDesignStyle().key)
            put("theme_mode", BalgramConfig.getPureThemeMode().key)
            put("proxy_enabled", BalgramConfig.isTgWsEnabled())
            put("ai_enabled", BalgramConfig.isAiEnabled())
            put("stt_enabled", BalgramConfig.isSttEnabled())
            put("tts_enabled", BalgramConfig.isTtsEnabled())
            put("performance_class", perfClassCode)
        }

        return JSONObject().apply {
            put("event", event)
            put("timestamp_ms", System.currentTimeMillis())
            put("install_id", getOrCreateInstallId())
            put("app_version", appVersion)
            put("version_code", versionCode)
            put("android_version", getAndroidVersionLabel())
            put("device_model", getDeviceModelLabel())
            put("abi", getPrimaryAbi())
            put("language", getLanguageCode())
            put("config", config)
        }
    }

    @JvmStatic
    fun getPrettyPayloadPreview(context: Context): String {
        return try {
            buildPayloadJson(context).toString(2)
        } catch (t: Throwable) {
            "{ \"error\": \"${BalgramRedactor.redactExceptionText(t.message).ifBlank { "failed" }}\" }"
        }
    }

    @JvmStatic
    fun getStatusSummary(): String {
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isAnalyticsEnabled()) {
            return BalgramLocale.tr("Выкл.", "Off")
        }
        return when (val saved = BalgramConfig.getAnalyticsLastStatus()) {
            "sent", "Отправлено" -> BalgramLocale.tr("Отправлено", "Sent")
            "net_error", "Ошибка сети" -> BalgramLocale.tr("Ошибка сети", "Network error")
            "no_url", "URL не задан" -> BalgramLocale.tr("URL не задан", "URL not set")
            "reset", "ID сброшен" -> BalgramLocale.tr("ID сброшен", "ID reset")
            "" -> if (ANALYTICS_ENDPOINT_URL.isBlank()) {
                BalgramLocale.tr("URL не задан", "URL not set")
            } else {
                BalgramLocale.tr("Вкл.", "On")
            }
            else -> saved
        }
    }

    @JvmStatic
    fun getLastSentFormatted(): String {
        val ts = if (BalgramConfig.isInitialized()) BalgramConfig.getAnalyticsLastAppStart() else 0L
        if (ts <= 0L) return BalgramLocale.tr("Не отправлялось", "Never sent")
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm", BalgramLocale.activeLocale()).format(Date(ts))
        } catch (_: Throwable) {
            "—"
        }
    }

    @JvmStatic
    fun getLastAttemptFormatted(): String {
        val ts = if (BalgramConfig.isInitialized()) BalgramConfig.getAnalyticsLastAttemptMs() else 0L
        if (ts <= 0L) return BalgramLocale.tr("Нет попыток", "No attempts yet")
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm", BalgramLocale.activeLocale()).format(Date(ts))
        } catch (_: Throwable) {
            "—"
        }
    }

    @JvmStatic
    fun getLastErrorDetail(): String =
        if (BalgramConfig.isInitialized()) BalgramConfig.getAnalyticsLastError() else ""

    @JvmStatic
    fun getLastSourceLabel(): String {
        val source = if (BalgramConfig.isInitialized()) BalgramConfig.getAnalyticsLastSource() else ""
        return when (source) {
            SOURCE_AUTO_JOB -> BalgramLocale.tr("Фоновый планировщик", "Background scheduler")
            SOURCE_LAUNCH -> BalgramLocale.tr("При запуске", "On launch")
            SOURCE_RESUME -> BalgramLocale.tr("При возврате в приложение", "On resume")
            SOURCE_NETWORK -> BalgramLocale.tr("При восстановлении сети", "On network restore")
            SOURCE_MANUAL -> BalgramLocale.tr("Ручной тест", "Manual test")
            else -> "—"
        }
    }

    private fun currentUtcDateString(nowMs: Long = System.currentTimeMillis()): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(nowMs))
    }

    private fun isNetworkAvailable(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Throwable) {
            true
        }
    }

    @JvmStatic
    fun syncScheduler(context: Context) {
        val appCtx = context.applicationContext
        if (BalgramConfig.isInitialized() && BalgramConfig.isAnalyticsEnabled() && ANALYTICS_ENDPOINT_URL.isNotBlank()) {
            BalgramDailyStatsJobService.schedule(appCtx)
        } else {
            BalgramDailyStatsJobService.cancel(appCtx)
        }
    }

    internal fun shouldAttemptBackgroundSend(context: Context): Boolean {
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isAnalyticsEnabled()) return false
        if (ANALYTICS_ENDPOINT_URL.isBlank()) return false
        val now = System.currentTimeMillis()
        val lastSentMs = BalgramConfig.getAnalyticsLastAppStart()
        val lastSentDate = BalgramConfig.getAnalyticsLastSentDate()
        val todayUtc = currentUtcDateString(now)
        val isDue = lastSentMs <= 0L || todayUtc != lastSentDate || (now - lastSentMs >= DAILY_INTERVAL_MS)
        if (!isDue) return false
        val lastAttemptMs = BalgramConfig.getAnalyticsLastAttemptMs()
        if (lastAttemptMs > 0L && now - lastAttemptMs < ERROR_RETRY_COOLDOWN_MS) return false
        return isNetworkAvailable(context)
    }

    /**
     * Backwards-compatible entry point delegating to the dual-delivery scheduler + catch-up checker.
     */
    @JvmStatic
    fun trackAppStartIfAllowed(context: Context) {
        scheduleAndCheckDailyStats(context, SOURCE_LAUNCH)
    }

    /**
     * Ensures the daily JobScheduler job is registered and runs an immediate catch-up send
     * if today's UTC report hasn't been delivered yet (respecting the 15-minute error retry cooldown).
     */
    @JvmStatic
    fun scheduleAndCheckDailyStats(context: Context, source: String = SOURCE_LAUNCH) {
        if (!BalgramConfig.isInitialized()) return
        val appCtx = context.applicationContext
        syncScheduler(appCtx)
        if (!BalgramConfig.isAnalyticsEnabled()) return
        if (ANALYTICS_ENDPOINT_URL.isBlank()) {
            BalgramConfig.setAnalyticsLastStatus("no_url")
            return
        }
        sendDailyStatsIfDue(appCtx, source, null)
    }

    @JvmStatic
    fun checkDailyStatsOnNetworkChange(context: Context) {
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isAnalyticsEnabled()) return
        val appCtx = context.applicationContext
        if (isNetworkAvailable(appCtx)) {
            scheduleAndCheckDailyStats(appCtx, SOURCE_NETWORK)
        }
    }

    @JvmStatic
    fun sendDailyStatsIfDue(
        context: Context,
        source: String,
        onComplete: ((SendResult) -> Unit)? = null
    ) {
        val appCtx = context.applicationContext
        val endpoint = ANALYTICS_ENDPOINT_URL.trim()
        if (endpoint.isEmpty()) {
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setAnalyticsLastStatus("no_url")
                BalgramConfig.setAnalyticsLastError("ANALYTICS_ENDPOINT_URL is empty")
                BalgramConfig.setAnalyticsLastSource(source)
            }
            onComplete?.invoke(SendResult(false, errorMessage = "Empty URL"))
            return
        }
        if (!shouldAttemptBackgroundSend(appCtx)) {
            onComplete?.invoke(SendResult(true, errorMessage = "Not due"))
            return
        }
        if (!sendInFlight.compareAndSet(false, true)) {
            return
        }
        val attemptTime = System.currentTimeMillis()
        BalgramConfig.setAnalyticsLastAttemptMs(attemptTime)
        BalgramConfig.setAnalyticsLastSource(source)

        val payloadStr = try {
            buildPayloadJson(appCtx, "app_start").toString()
        } catch (t: Throwable) {
            val safeErr = BalgramRedactor.redactExceptionText(t.message).take(160).ifBlank { "JSON error" }
            BalgramConfig.setAnalyticsLastError(safeErr)
            sendInFlight.set(false)
            onComplete?.invoke(SendResult(false, errorMessage = safeErr))
            return
        }

        executor.execute {
            val res = try {
                postJsonWithRetry(endpoint, payloadStr, ANALYTICS_API_KEY)
            } finally {
                sendInFlight.set(false)
            }
            val finishMs = System.currentTimeMillis()
            if (res.success) {
                BalgramConfig.setAnalyticsLastAppStart(finishMs)
                BalgramConfig.setAnalyticsLastSentDate(currentUtcDateString(finishMs))
                BalgramConfig.setAnalyticsLastStatus("sent")
                BalgramConfig.setAnalyticsLastError("")
            } else {
                BalgramConfig.setAnalyticsLastStatus(
                    if (res.httpCode > 0) "HTTP ${res.httpCode}" else "net_error"
                )
                BalgramConfig.setAnalyticsLastError(res.errorMessage.take(160))
            }
            onComplete?.invoke(res)
        }
    }

    /**
     * Forces immediate delivery of the daily statistics payload bypassing the 24h timer.
     */
    @JvmStatic
    fun forceSendDailyStatsNow(context: Context, callback: (SendResult) -> Unit) {
        val endpoint = ANALYTICS_ENDPOINT_URL.trim()
        if (endpoint.isEmpty()) {
            AndroidUtilities.runOnUIThread {
                callback(SendResult(success = false, errorMessage = "Empty URL"))
            }
            return
        }
        val appCtx = context.applicationContext
        val payloadStr = try {
            val payload = buildPayloadJson(appCtx, "daily_stats_forced").apply {
                put("forced", true)
            }
            payload.toString()
        } catch (t: Throwable) {
            AndroidUtilities.runOnUIThread {
                callback(SendResult(success = false, errorMessage = t.message ?: "JSON error"))
            }
            return
        }
        executor.execute {
            val res = postJsonWithRetry(endpoint, payloadStr, ANALYTICS_API_KEY)
            val nowMs = System.currentTimeMillis()
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setAnalyticsLastAttemptMs(nowMs)
                BalgramConfig.setAnalyticsLastSource(SOURCE_MANUAL)
                if (res.success) {
                    BalgramConfig.setAnalyticsLastAppStart(nowMs)
                    BalgramConfig.setAnalyticsLastSentDate(currentUtcDateString(nowMs))
                    BalgramConfig.setAnalyticsLastStatus("sent")
                    BalgramConfig.setAnalyticsLastError("")
                } else {
                    BalgramConfig.setAnalyticsLastStatus(if (res.httpCode > 0) "HTTP ${res.httpCode}" else "net_error")
                    BalgramConfig.setAnalyticsLastError(res.errorMessage.take(160))
                }
            }
            AndroidUtilities.runOnUIThread { callback(res) }
        }
    }

    /**
     * Manual test upload used by "Send test report" in System & Diagnostics.
     */
    @JvmStatic
    fun sendTestReportAsync(context: Context, callback: (SendResult) -> Unit) {
        val endpoint = ANALYTICS_ENDPOINT_URL.trim()
        if (endpoint.isEmpty()) {
            AndroidUtilities.runOnUIThread {
                callback(
                    SendResult(
                        success = false,
                        errorMessage = BalgramLocale.tr(
                            "URL не задан. Укажите ANALYTICS_ENDPOINT_URL (и опционально ANALYTICS_API_KEY) в BalgramAnalyticsManager.kt.",
                            "URL not configured. Set ANALYTICS_ENDPOINT_URL (and optionally ANALYTICS_API_KEY) in BalgramAnalyticsManager.kt."
                        )
                    )
                )
            }
            return
        }
        val appCtx = context.applicationContext
        val payloadStr = try {
            buildPayloadJson(appCtx, "test_report").toString()
        } catch (t: Throwable) {
            AndroidUtilities.runOnUIThread {
                callback(SendResult(success = false, errorMessage = t.message ?: "JSON error"))
            }
            return
        }
        executor.execute {
            val res = postJsonWithRetry(endpoint, payloadStr, ANALYTICS_API_KEY)
            val nowMs = System.currentTimeMillis()
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setAnalyticsLastAttemptMs(nowMs)
                BalgramConfig.setAnalyticsLastSource(SOURCE_MANUAL)
                if (res.success) {
                    BalgramConfig.setAnalyticsLastAppStart(nowMs)
                    BalgramConfig.setAnalyticsLastSentDate(currentUtcDateString(nowMs))
                    BalgramConfig.setAnalyticsLastStatus("sent")
                    BalgramConfig.setAnalyticsLastError("")
                } else {
                    BalgramConfig.setAnalyticsLastStatus(if (res.httpCode > 0) "HTTP ${res.httpCode}" else "net_error")
                    BalgramConfig.setAnalyticsLastError(res.errorMessage.take(160))
                }
            }
            AndroidUtilities.runOnUIThread { callback(res) }
        }
    }

    @JvmStatic
    fun postJsonSilently(endpointUrl: String, jsonBody: String, apiKey: String = ""): Boolean {
        return postJsonWithRetry(endpointUrl, jsonBody, apiKey).success
    }

    @JvmStatic
    fun isTelemetryConsentPending(): Boolean =
        BalgramConfig.isInitialized() && !BalgramConfig.isTelemetryConsentShown()

    @JvmStatic
    fun recordTelemetryConsent(context: Context, analyticsEnabled: Boolean, crashUploadEnabled: Boolean) {
        if (!BalgramConfig.isInitialized()) return
        BalgramConfig.setAnalyticsEnabled(analyticsEnabled)
        BalgramConfig.setCrashUploadEnabled(crashUploadEnabled)
        BalgramConfig.setTelemetryConsentShown(true)
        syncScheduler(context.applicationContext)
    }

    /**
     * Shared HTTPS POST helper with optional Bearer/apikey auth header, safe retries on transient errors,
     * 5s connect/read timeouts, payload size cap, and strict HTTP 2xx validation.
     */
    @JvmStatic
    fun postJsonWithRetry(endpointUrl: String, jsonBody: String, apiKey: String = ""): SendResult {
        val urlStr = endpointUrl.trim()
        if (urlStr.isEmpty()) {
            return SendResult(success = false, errorMessage = "Empty URL")
        }
        if (!RemoteManifestVerifier.isHttpsUrl(urlStr)) {
            return SendResult(success = false, errorMessage = "HTTPS required")
        }
        val bodyBytes = jsonBody.toByteArray(Charsets.UTF_8)
        if (bodyBytes.size > MAX_PAYLOAD_BYTES) {
            return SendResult(success = false, errorMessage = "Payload exceeds max size")
        }
        val cleanKey = apiKey.trim()
        val isSupabase = urlStr.contains("supabase.co", ignoreCase = true)
        val totalStart = System.currentTimeMillis()
        var lastCode = 0
        var lastErr = ""

        for (attempt in 1..(MAX_RETRIES + 1)) {
            var conn: HttpURLConnection? = null
            try {
                val url = URL(urlStr)
                conn = (url.openConnection() as? HttpURLConnection)
                    ?: return SendResult(false, 0, attempt, System.currentTimeMillis() - totalStart, "Not HTTPS")
                conn.requestMethod = "POST"
                conn.instanceFollowRedirects = false
                conn.connectTimeout = CONNECT_TIMEOUT_MS
                conn.readTimeout = READ_TIMEOUT_MS
                conn.doOutput = true
                conn.useCaches = false
                conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                conn.setRequestProperty("Accept", "application/json")
                conn.setRequestProperty("User-Agent", "balGram-Pure/1.0")
                if (cleanKey.isNotEmpty()) {
                    conn.setRequestProperty("Authorization", "Bearer $cleanKey")
                    if (isSupabase) {
                        conn.setRequestProperty("apikey", cleanKey)
                    }
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(jsonBody)
                    writer.flush()
                }
                val code = conn.responseCode
                lastCode = code
                if (code in 200..299) {
                    return SendResult(
                        success = true,
                        httpCode = code,
                        attempts = attempt,
                        latencyMs = (System.currentTimeMillis() - totalStart).coerceAtLeast(1L)
                    )
                }
                lastErr = "HTTP $code"
                // Do not retry client errors except 429 rate-limit.
                if (code in 300..499 && code != 429) {
                    return SendResult(false, code, attempt, System.currentTimeMillis() - totalStart, lastErr)
                }
            } catch (t: Throwable) {
                lastCode = 0
                lastErr = BalgramRedactor.redactExceptionText(t.message).take(120).ifBlank { t.javaClass.simpleName }
            } finally {
                try {
                    conn?.disconnect()
                } catch (_: Throwable) {
                }
            }
            if (attempt <= MAX_RETRIES) {
                try {
                    Thread.sleep(400L * attempt)
                } catch (_: InterruptedException) {
                    break
                }
            }
        }
        return SendResult(
            success = false,
            httpCode = lastCode,
            attempts = MAX_RETRIES + 1,
            latencyMs = (System.currentTimeMillis() - totalStart).coerceAtLeast(1L),
            errorMessage = BalgramRedactor.redactExceptionText(lastErr).ifBlank { "Network error" }
        )
    }
}
