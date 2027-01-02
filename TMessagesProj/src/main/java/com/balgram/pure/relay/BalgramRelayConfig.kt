package com.balgram.pure.relay

import android.content.Context
import android.os.Build
import com.balgram.pure.analytics.BalgramAnalyticsManager
import com.balgram.pure.security.BalgramRedactor
import com.balgram.pure.security.RemoteManifestVerifier
import org.json.JSONObject
import org.telegram.messenger.ApplicationLoader
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

/**
 * Centralized configuration and hardened HTTPS client for balgram-relay.
 * Uses @balgramappbot strictly for device linking, admin auth, stats, crash logs, and diagnostics.
 * Support links remain on @balgrambot inside BalgramSupportConfig.
 *
 * Security contract (Stage 2, client-side enforcement — mirror server-side on balgram-relay):
 * - HTTPS-only transport, no automatic redirects (prevents auth header leakage / downgrade).
 * - Strict path validation (leading `/`, no `..` or scheme injection).
 * - Payload size caps: 1 MB max request body, 2 MB max response body.
 * - Required Bearer token fail-closed check on privileged routes (`/api/admin/*`, `/api/donor/backup/*`,
 *   `/api/donor/beta-request`, `/api/bans`, `/api/bans/ban`, `/api/bans/unban`).
 * - Per-route `429 Retry-After` cooldown to avoid retry storms.
 * - Redacted error reporting so tokens/secrets never propagate to UI or logs.
 *
 * TODO(needs-device-verify): Confirm live balgram-relay enforces matching server-side authz,
 * rate limits, payload caps, and developer role verification (no `badges.json`-only trust).
 */
object BalgramRelayConfig {

    const val RELAY_BASE_URL = "https://balgram-relay.vercel.app"
    const val SERVICE_BOT_USERNAME = "balgramappbot"
    const val SERVICE_BOT_URL = "https://t.me/balgramappbot"
    const val BETA_CHANNEL_USERNAME = "balgramoff"
    const val BETA_CHANNEL_URL = "https://t.me/balgramoff"

    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000
    private const val MAX_REQUEST_BYTES = 1 * 1024 * 1024
    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    private const val DEFAULT_RATE_LIMIT_COOLDOWN_MS = 15_000L
    private const val MAX_RATE_LIMIT_COOLDOWN_MS = 5 * 60_000L

    private val rateLimitUntilMs = ConcurrentHashMap<String, Long>()

    data class RelayResponse(
        val ok: Boolean,
        val httpCode: Int,
        val body: String,
        val json: JSONObject?,
        val latencyMs: Long,
        val error: String = ""
    )

    @JvmStatic
    fun buildUrl(path: String): String {
        val base = RELAY_BASE_URL.trimEnd('/')
        val p = if (path.startsWith('/')) path else "/$path"
        return "$base$p"
    }

    private fun isSafeRelayPath(path: String): Boolean {
        val p = path.trim()
        if (p.isEmpty() || !p.startsWith('/')) return false
        if (p.startsWith("//") || p.contains("://") || p.contains("..") || p.contains('\r') || p.contains('\n')) {
            return false
        }
        return true
    }

    private fun routeBucket(path: String): String =
        path.substringBefore('?').trimEnd('/').ifEmpty { "/" }

    private fun requiresBearerToken(method: String, path: String): Boolean {
        val bucket = routeBucket(path)
        return when {
            bucket.startsWith("/api/admin/") && bucket != "/api/admin/auth" -> true
            bucket.startsWith("/api/donor/backup/") -> true
            bucket == "/api/donor/beta-request" -> true
            bucket == "/api/bans/ban" || bucket == "/api/bans/unban" -> true
            bucket == "/api/bans" && method.equals("GET", ignoreCase = true) -> true
            else -> false
        }
    }

    @JvmStatic
    fun getDeviceName(): String {
        return try {
            BalgramAnalyticsManager.getDeviceModelLabel()
        } catch (_: Throwable) {
            "${Build.MANUFACTURER} ${Build.MODEL}".trim().ifEmpty { "Android" }
        }
    }

    @JvmStatic
    fun get(
        path: String,
        bearerToken: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Int = READ_TIMEOUT_MS
    ): RelayResponse = request("GET", path, null, bearerToken, extraHeaders, timeoutMs)

    @JvmStatic
    fun post(
        path: String,
        payload: JSONObject?,
        bearerToken: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Int = READ_TIMEOUT_MS
    ): RelayResponse = request("POST", path, payload?.toString() ?: "{}", bearerToken, extraHeaders, timeoutMs)

    @JvmStatic
    fun delete(
        path: String,
        payload: JSONObject? = null,
        bearerToken: String? = null,
        extraHeaders: Map<String, String> = emptyMap(),
        timeoutMs: Int = READ_TIMEOUT_MS
    ): RelayResponse = request("DELETE", path, payload?.toString(), bearerToken, extraHeaders, timeoutMs)

    @JvmStatic
    fun getDeviceId(context: Context): String = DeviceSecureStorage.getOrCreateDeviceId(context)

    private fun extractErrorText(json: JSONObject?, httpCode: Int): String {
        if (json != null) {
            val errorVal = if (json.has("error") && !json.isNull("error")) json.optString("error", "").trim() else ""
            if (errorVal.isNotEmpty()) return BalgramRedactor.redactExceptionText(errorVal).take(180)
            val msgVal = if (json.has("message") && !json.isNull("message")) json.optString("message", "").trim() else ""
            if (msgVal.isNotEmpty()) return BalgramRedactor.redactExceptionText(msgVal).take(180)
        }
        return "HTTP $httpCode"
    }

    private fun parseRetryAfterMs(conn: HttpURLConnection): Long {
        val raw = conn.getHeaderField("Retry-After")?.trim().orEmpty()
        val seconds = raw.toLongOrNull() ?: return DEFAULT_RATE_LIMIT_COOLDOWN_MS
        return (seconds * 1000L).coerceIn(1_000L, MAX_RATE_LIMIT_COOLDOWN_MS)
    }

    private fun request(
        method: String,
        path: String,
        jsonBody: String?,
        bearerToken: String?,
        extraHeaders: Map<String, String>,
        readTimeoutMs: Int
    ): RelayResponse {
        val start = System.currentTimeMillis()
        if (!isSafeRelayPath(path)) {
            return RelayResponse(false, 0, "", null, 1L, "Invalid relay path")
        }
        val fullUrl = buildUrl(path)
        if (!RemoteManifestVerifier.isHttpsUrl(fullUrl)) {
            return RelayResponse(false, 0, "", null, 1L, "HTTPS required")
        }
        if (requiresBearerToken(method, path) && bearerToken.isNullOrBlank()) {
            return RelayResponse(false, 401, "", null, 1L, "Authorization required")
        }
        if (jsonBody != null && jsonBody.toByteArray(Charsets.UTF_8).size > MAX_REQUEST_BYTES) {
            return RelayResponse(false, 413, "", null, 1L, "Payload too large")
        }
        val bucket = routeBucket(path)
        val cooldownUntil = rateLimitUntilMs[bucket] ?: 0L
        if (cooldownUntil > start) {
            return RelayResponse(false, 429, "", null, 1L, "Rate limited")
        }

        var conn: HttpURLConnection? = null
        return try {
            val url = URL(fullUrl)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = method
                instanceFollowRedirects = false
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = readTimeoutMs
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty("User-Agent", "balGramPure/RelayClient")
                if (!bearerToken.isNullOrBlank()) {
                    setRequestProperty("Authorization", "Bearer ${bearerToken.trim()}")
                }
                var hasDeviceIdHeader = false
                for ((k, v) in extraHeaders) {
                    if (k.equals("X-Device-Id", ignoreCase = true) && v.isNotBlank()) {
                        hasDeviceIdHeader = true
                    }
                    setRequestProperty(k, v)
                }
                if (!hasDeviceIdHeader) {
                    val appCtx = try { ApplicationLoader.applicationContext } catch (_: Throwable) { null }
                    if (appCtx != null) {
                        val did = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
                        if (did.isNotBlank()) {
                            setRequestProperty("X-Device-Id", did)
                        }
                    }
                }
                if (jsonBody != null && (method == "POST" || method == "PUT" || method == "PATCH" || method == "DELETE")) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    OutputStreamWriter(outputStream, Charsets.UTF_8).use { writer ->
                        writer.write(jsonBody)
                        writer.flush()
                    }
                }
            }
            val code = conn.responseCode
            if (code == 429) {
                rateLimitUntilMs[bucket] = System.currentTimeMillis() + parseRetryAfterMs(conn)
            }
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { input ->
                val reader = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
                val sb = StringBuilder()
                val buf = CharArray(4096)
                var total = 0
                while (true) {
                    val n = reader.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > MAX_RESPONSE_BYTES) break
                    sb.append(buf, 0, n)
                }
                sb.toString()
            }.orEmpty()
            val parsedJson = try {
                if (body.trimStart().startsWith('{')) JSONObject(body) else null
            } catch (_: Throwable) {
                null
            }
            val ok = code in 200..299 && (parsedJson?.optBoolean("ok", true) ?: true)
            val err = if (!ok) {
                extractErrorText(parsedJson, code)
            } else ""
            if (code == 401 && bucket.startsWith("/api/admin/") && !bearerToken.isNullOrBlank()) {
                val appCtx = try { ApplicationLoader.applicationContext } catch (_: Throwable) { null }
                if (appCtx != null) {
                    DevAdminAuth.logoutLocal(appCtx)
                }
            }
            if (code == 403 && parsedJson != null && parsedJson.optString("error", "") == "user_banned") {
                val appCtx = try { ApplicationLoader.applicationContext } catch (_: Throwable) { null }
                BalgramBanManager.handleServerBannedResponse(
                    appCtx,
                    parsedJson.optString("reason", ""),
                    parsedJson.optString("scope", BalgramBanManager.SCOPE_ACCOUNT)
                )
            }
            RelayResponse(
                ok = ok,
                httpCode = code,
                body = body,
                json = parsedJson,
                latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                error = err
            )
        } catch (t: Throwable) {
            RelayResponse(
                ok = false,
                httpCode = 0,
                body = "",
                json = null,
                latencyMs = (System.currentTimeMillis() - start).coerceAtLeast(1L),
                error = BalgramRedactor.redactExceptionText(t.message).take(180).ifBlank { t.javaClass.simpleName }
            )
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }
}
