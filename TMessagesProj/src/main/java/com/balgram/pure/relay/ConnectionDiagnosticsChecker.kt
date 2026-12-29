package com.balgram.pure.relay

import android.content.Context
import com.balgram.pure.about.BalgramSupportConfig
import com.balgram.pure.about.BalgramUpdateChecker
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.gid.GidScamBaseManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.network.TgWsProxyEngine
import com.balgram.pure.network.TgWsProxyManager
import com.balgram.pure.speech.BalgramSttManager
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Universal asynchronous diagnostics checker for all external connections used by balGram Pure:
 * 1. Badge registry (badges.json)
 * 2. GiD scam database
 * 3. balgram-relay (/api/health + sub-checks: GitHub API, Google Drive API, @balgramappbot)
 * 4. Update checker (GitHub Releases API)
 * 5. Cloud backup (Google Drive via relay)
 * 6. Pill Stack external sources (Open-Meteo, CoinGecko, ExchangeRate API, GitHub API, TON Center)
 * 7. Proxy / connection bypass status
 * 8. AI / Speech endpoints
 */
object ConnectionDiagnosticsChecker {

    enum class Status {
        OK,
        ERROR,
        NOT_CONFIGURED
    }

    data class CheckItem(
        val id: String,
        val title: String,
        val status: Status,
        val httpCode: Int = 0,
        val latencyMs: Long = 0L,
        val details: String = ""
    )

    data class DiagnosticsReport(
        val timestampMs: Long,
        val items: List<CheckItem>
    ) {
        fun toPlainTextReport(): String {
            val dt = SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(timestampMs))
            val sb = StringBuilder()
            sb.appendLine("balGram Pure — Diagnostics Report")
            sb.appendLine("Date: $dt")
            sb.appendLine("Version: ${BalgramSupportConfig.BALGRAM_VERSION_NAME}")
            sb.appendLine("---")
            for (item in items) {
                val st = when (item.status) {
                    Status.OK -> "OK"
                    Status.ERROR -> "ERROR"
                    Status.NOT_CONFIGURED -> "NOT_CONFIGURED"
                }
                val codePart = if (item.httpCode > 0) " [HTTP ${item.httpCode}]" else ""
                val latPart = if (item.latencyMs > 0L) " (${item.latencyMs} ms)" else ""
                sb.appendLine("• ${item.title}: $st$codePart$latPart")
                if (item.details.isNotBlank()) {
                    sb.appendLine("  ${item.details}")
                }
            }
            return sb.toString().trim()
        }

        fun toJson(): JSONObject {
            val arr = JSONArray()
            for (item in items) {
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("title", item.title)
                    put("status", item.status.name.lowercase(Locale.ROOT))
                    put("http_code", item.httpCode)
                    put("latency_ms", item.latencyMs)
                    put("details", item.details)
                })
            }
            return JSONObject().apply {
                put("timestamp_ms", timestampMs)
                put("app_version", BalgramSupportConfig.BALGRAM_VERSION_NAME)
                put("checks", arr)
                put("summary_text", toPlainTextReport())
            }
        }
    }

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-conn-diag").apply { isDaemon = true }
    }

    private data class HttpProbe(val ok: Boolean, val code: Int, val latencyMs: Long, val body: String, val error: String)

    private fun probeUrl(urlStr: String, accept: String = "*/*", method: String = "GET", timeoutMs: Int = 8000): HttpProbe {
        val start = System.currentTimeMillis()
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = timeoutMs
                readTimeout = timeoutMs
                useCaches = false
                setRequestProperty("Accept", accept)
                setRequestProperty("User-Agent", "balGramPure/${BalgramSupportConfig.BALGRAM_VERSION_NAME}")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.use { input ->
                val br = BufferedReader(InputStreamReader(input, Charsets.UTF_8))
                val sb = StringBuilder()
                val buf = CharArray(2048)
                var total = 0
                while (total < 64 * 1024) {
                    val n = br.read(buf)
                    if (n < 0) break
                    total += n
                    sb.append(buf, 0, n)
                }
                sb.toString()
            }.orEmpty()
            HttpProbe(code in 200..299, code, (System.currentTimeMillis() - start).coerceAtLeast(1L), body, if (code in 200..299) "" else "HTTP $code")
        } catch (t: Throwable) {
            HttpProbe(false, 0, (System.currentTimeMillis() - start).coerceAtLeast(1L), "", t.message?.take(120) ?: t.javaClass.simpleName)
        } finally {
            try {
                conn?.disconnect()
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun runAllChecksAsync(context: Context, onComplete: (DiagnosticsReport) -> Unit) {
        val appCtx = context.applicationContext
        executor.execute {
            val report = runAllChecksBlocking(appCtx)
            AndroidUtilities.runOnUIThread { onComplete(report) }
        }
    }

    @JvmStatic
    fun runAllChecksBlocking(context: Context): DiagnosticsReport {
        val items = ArrayList<CheckItem>(12)

        // 1. Badge registry (badges.json)
        items.add(checkBadgeRegistry())

        // 2. GiD scam database
        items.add(checkGidDatabase())

        // 3. balgram-relay (/api/health)
        items.add(checkRelayHealth())

        // 4. Update checker (GitHub Releases API)
        items.add(checkUpdateApi())

        // 5. Cloud backup (Google Drive via relay)
        items.add(checkCloudBackup(context))

        // 6. Pill Stack external sources
        items.addAll(checkPillStackSources())

        // 7. Proxy / connection bypass status
        items.add(checkProxyStatus())

        // 8. AI & Speech endpoints
        items.add(checkAiAndSpeech())

        return DiagnosticsReport(System.currentTimeMillis(), items)
    }

    private fun checkBadgeRegistry(): CheckItem {
        val url = BalgramBadgeManager.getEffectiveRegistryUrl()
        val p = probeUrl(url, accept = "application/json")
        if (!p.ok) {
            return CheckItem(
                id = "badges",
                title = BalgramLocale.tr("Реестр значков", "Badge registry"),
                status = Status.ERROR,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = p.error
            )
        }
        val parsed = BalgramBadgeManager.parseRegistryEntries(p.body)
        val cacheDate = BalgramBadgeManager.formatLastUpdated()
        return if (parsed.isNotEmpty) {
            CheckItem(
                id = "badges",
                title = BalgramLocale.tr("Реестр значков", "Badge registry"),
                status = Status.OK,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = BalgramLocale.trFmt(
                    "Записей: %d · Кэш: %s",
                    "Entries: %d · Cache: %s",
                    parsed.totalSize,
                    cacheDate
                )
            )
        } else {
            CheckItem(
                id = "badges",
                title = BalgramLocale.tr("Реестр значков", "Badge registry"),
                status = Status.ERROR,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = BalgramLocale.tr("Некорректный или пустой JSON", "Invalid or empty JSON")
            )
        }
    }

    private fun checkGidDatabase(): CheckItem {
        val url = BalgramConfig.DEFAULT_GID_URL
        val p = probeUrl(url)
        val cachedCount = GidScamBaseManager.getCachedCount()
        val cacheDate = GidScamBaseManager.formatLastUpdated()
        return if (p.ok) {
            val trimmed = p.body.trimStart()
            val validFormat = trimmed.isNotEmpty() && (trimmed.startsWith("[") || trimmed.startsWith("{") || trimmed.any { it.isDigit() })
            CheckItem(
                id = "gid",
                title = BalgramLocale.tr("База скама GiD", "GiD scam database"),
                status = if (validFormat) Status.OK else Status.ERROR,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = BalgramLocale.trFmt(
                    "В кэше: %d · Дата: %s",
                    "Cached: %d · Date: %s",
                    cachedCount,
                    cacheDate
                )
            )
        } else {
            CheckItem(
                id = "gid",
                title = BalgramLocale.tr("База скама GiD", "GiD scam database"),
                status = Status.ERROR,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = BalgramLocale.trFmt(
                    "%s · В кэше: %d (%s)",
                    "%s · Cached: %d (%s)",
                    p.error,
                    cachedCount,
                    cacheDate
                )
            )
        }
    }

    private fun checkRelayHealth(): CheckItem {
        val resp = BalgramRelayConfig.get("/api/health", timeoutMs = 8000)
        if (!resp.ok) {
            return CheckItem(
                id = "relay",
                title = BalgramLocale.tr("Сервер balgram-relay", "balgram-relay server"),
                status = Status.ERROR,
                httpCode = resp.httpCode,
                latencyMs = resp.latencyMs,
                details = resp.error
            )
        }
        val j = resp.json
        val parts = ArrayList<String>()
        if (j != null) {
            val gh = j.optString("github", j.optJSONObject("services")?.optString("github", "").orEmpty())
            val gd = j.optString("gdrive", j.optJSONObject("services")?.optString("gdrive", "").orEmpty())
            val bot = j.optString("bot", j.optJSONObject("services")?.optString("bot", "").orEmpty())
            if (gh.isNotBlank()) parts.add("GitHub: $gh")
            if (gd.isNotBlank()) parts.add("Drive: $gd")
            if (bot.isNotBlank()) parts.add("@${BalgramRelayConfig.SERVICE_BOT_USERNAME}: $bot")
        }
        return CheckItem(
            id = "relay",
            title = BalgramLocale.tr("Сервер balgram-relay", "balgram-relay server"),
            status = Status.OK,
            httpCode = resp.httpCode,
            latencyMs = resp.latencyMs,
            details = if (parts.isNotEmpty()) parts.joinToString(" · ") else BalgramLocale.tr("Сервер доступен", "Server reachable")
        )
    }

    private fun checkUpdateApi(): CheckItem {
        val includeBeta = BalgramUpdateChecker.isBetaChannelEnabled()
        val url = if (includeBeta) {
            BalgramSupportConfig.GITHUB_LATEST_RELEASE_API.removeSuffix("/latest") + "?per_page=5"
        } else {
            BalgramSupportConfig.GITHUB_LATEST_RELEASE_API
        }
        val p = probeUrl(url, accept = "application/vnd.github+json")
        if (!p.ok) {
            return CheckItem(
                id = "updates",
                title = BalgramLocale.tr("Проверка обновлений", "Update checker"),
                status = Status.ERROR,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = p.error
            )
        }
        val tag = try {
            val t = p.body.trimStart()
            if (t.startsWith("[")) {
                JSONArray(t).optJSONObject(0)?.optString("tag_name", "").orEmpty()
            } else {
                JSONObject(t).optString("tag_name", "")
            }
        } catch (_: Throwable) {
            ""
        }
        val ch = if (includeBeta) "Beta" else "Stable"
        return CheckItem(
            id = "updates",
            title = BalgramLocale.tr("Проверка обновлений", "Update checker"),
            status = Status.OK,
            httpCode = p.code,
            latencyMs = p.latencyMs,
            details = if (tag.isNotBlank()) {
                BalgramLocale.trFmt("Канал %s · Последняя: %s", "Channel %s · Latest: %s", ch, tag)
            } else {
                BalgramLocale.trFmt("Канал %s · Доступен", "Channel %s · Reachable", ch)
            }
        )
    }

    private fun checkCloudBackup(context: Context): CheckItem {
        if (!DonorAuthManager.isLinked(context)) {
            return CheckItem(
                id = "cloud_backup",
                title = BalgramLocale.tr("Облачный бэкап", "Cloud backup"),
                status = Status.NOT_CONFIGURED,
                details = BalgramLocale.tr("Требуется привязка устройства", "Device linking required")
            )
        }
        val token = DonorAuthManager.getToken(context)
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(context)
        val resp = BalgramRelayConfig.get(
            "/api/donor/backup/meta",
            bearerToken = token,
            extraHeaders = mapOf("X-Device-Id" to deviceId),
            timeoutMs = 8000
        )
        if (!resp.ok) {
            return CheckItem(
                id = "cloud_backup",
                title = BalgramLocale.tr("Облачный бэкап", "Cloud backup"),
                status = Status.ERROR,
                httpCode = resp.httpCode,
                latencyMs = resp.latencyMs,
                details = resp.error
            )
        }
        val j = resp.json?.optJSONObject("backup") ?: resp.json
        val exists = j?.optBoolean("exists", false) == true
        val sizeStr = CloudBackupManager.formatSizeBytes(j?.optLong("size_bytes", 0L) ?: 0L)
        val dateStr = j?.optString("updated_at", "").orEmpty().ifBlank { CloudBackupManager.formatLastBackup() }
        return CheckItem(
            id = "cloud_backup",
            title = BalgramLocale.tr("Облачный бэкап", "Cloud backup"),
            status = Status.OK,
            httpCode = resp.httpCode,
            latencyMs = resp.latencyMs,
            details = if (exists) {
                listOfNotNull(dateStr.takeIf { it.isNotBlank() }, sizeStr.takeIf { it.isNotBlank() }).joinToString(" · ")
            } else {
                BalgramLocale.tr("Доступен (копий пока нет)", "Available (no backup yet)")
            }
        )
    }

    private fun checkPillStackSources(): List<CheckItem> {
        val sources = listOf(
            Triple("pill_meteo", "Pill Stack · Open-Meteo", "https://api.open-meteo.com/v1/forecast?latitude=55.7558&longitude=37.6173&current=temperature_2m"),
            Triple("pill_fx", "Pill Stack · ExchangeRate", "https://open.er-api.com/v6/latest/USD"),
            Triple("pill_cg", "Pill Stack · CoinGecko", "https://api.coingecko.com/api/v3/ping"),
            Triple("pill_ton", "Pill Stack · TON Center", "https://toncenter.com/api/v2/getAddressBalance?address=EQCD39VS5jcptHL8vMjEXrzGaRcCVYto7HUn4bpAOg8xqB2N")
        )
        return sources.map { (id, title, url) ->
            val p = probeUrl(url, accept = "application/json", timeoutMs = 7000)
            CheckItem(
                id = id,
                title = title,
                status = if (p.ok) Status.OK else Status.ERROR,
                httpCode = p.code,
                latencyMs = p.latencyMs,
                details = if (p.ok) BalgramLocale.tr("API отвечает", "API reachable") else p.error
            )
        }
    }

    private fun checkProxyStatus(): CheckItem {
        val enabled = BalgramConfig.isInitialized() && BalgramConfig.isTgWsEnabled()
        if (!enabled) {
            return CheckItem(
                id = "proxy",
                title = BalgramLocale.tr("Обход блокировок", "Connection bypass"),
                status = Status.NOT_CONFIGURED,
                details = BalgramLocale.tr("Выключено пользователем", "Disabled by user")
            )
        }
        val snap = TgWsProxyEngine.getSnapshot()
        val pause = TgWsProxyManager.getPauseReason()
        val cfUrl = BalgramConfig.getTgWsCfWorkerUrl().trim()
        val cfInfo = if (cfUrl.startsWith("https://") || cfUrl.startsWith("http://")) {
            val probe = probeUrl(cfUrl, timeoutMs = 6000)
            " · Worker: ${if (probe.code > 0) "HTTP ${probe.code} (${probe.latencyMs} ms)" else probe.error}"
        } else ""
        val ok = snap.state == TgWsProxyEngine.State.RUNNING || pause != TgWsProxyManager.PauseReason.NONE
        val stateLabel = when {
            pause != TgWsProxyManager.PauseReason.NONE -> BalgramLocale.tr("Пауза", "Paused")
            snap.state == TgWsProxyEngine.State.RUNNING -> BalgramLocale.tr("Работает", "Running")
            snap.state == TgWsProxyEngine.State.STARTING -> BalgramLocale.tr("Запуск", "Starting")
            snap.state == TgWsProxyEngine.State.ERROR -> BalgramLocale.tr("Ошибка", "Error")
            else -> BalgramLocale.tr("Остановлен", "Stopped")
        }
        return CheckItem(
            id = "proxy",
            title = BalgramLocale.tr("Обход блокировок", "Connection bypass"),
            status = if (ok) Status.OK else Status.ERROR,
            details = "$stateLabel$cfInfo"
        )
    }

    private fun checkAiAndSpeech(): CheckItem {
        val aiKey = if (BalgramConfig.isInitialized()) BalgramConfig.getAiApiKey().trim() else ""
        val sttKey = try { BalgramSttManager.resolveEffectiveGroqKey() } catch (_: Throwable) { "" }
        if (aiKey.isEmpty() && sttKey.isEmpty()) {
            return CheckItem(
                id = "ai_stt",
                title = BalgramLocale.tr("ИИ и речь (AI / STT)", "AI & Speech (AI / STT)"),
                status = Status.NOT_CONFIGURED,
                details = BalgramLocale.tr("Ключ API не указан", "API key not configured")
            )
        }
        val detailsParts = ArrayList<String>()
        var anyError = false
        var bestCode = 0
        var totalLatency = 0L

        if (aiKey.isNotEmpty()) {
            val base = BalgramConfig.getAiBaseUrl().trim().trimEnd('/')
            if (base.startsWith("https://") || base.startsWith("http://")) {
                val p = probeUrl(base, timeoutMs = 7000)
                bestCode = p.code
                totalLatency += p.latencyMs
                // Many LLM APIs return 401/404 on root GET which still proves endpoint reachability
                val reachable = p.code in 200..499
                if (!reachable) anyError = true
                detailsParts.add("AI: ${if (p.code > 0) "HTTP ${p.code} (${p.latencyMs} ms)" else p.error}")
            }
        }
        if (sttKey.isNotEmpty()) {
            val p = probeUrl("https://api.groq.com/openai/v1/models", timeoutMs = 7000)
            if (bestCode == 0) bestCode = p.code
            totalLatency += p.latencyMs
            val reachable = p.code in 200..499
            if (!reachable) anyError = true
            detailsParts.add("STT: ${if (p.code > 0) "HTTP ${p.code} (${p.latencyMs} ms)" else p.error}")
        }

        return CheckItem(
            id = "ai_stt",
            title = BalgramLocale.tr("ИИ и речь (AI / STT)", "AI & Speech (AI / STT)"),
            status = if (!anyError) Status.OK else Status.ERROR,
            httpCode = bestCode,
            latencyMs = totalLatency,
            details = detailsParts.joinToString(" · ")
        )
    }
}
