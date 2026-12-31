package com.balgram.pure.smarttext

import android.content.Context
import android.content.SharedPreferences
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramRelayConfig
import org.json.JSONObject
import org.telegram.messenger.ApplicationLoader
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Lightweight offline-first cache for exchange rates fetched from `GET /api/rates` on balgram-relay.
 * Refreshes asynchronously at most once every 12 hours and falls back cleanly to the last cached
 * snapshot (or compact built-in defaults matching the server fallback) when offline.
 */
object CurrencyRatesCache {

    private const val PREFS_NAME = "balgram_currency_rates"
    private const val KEY_RATES_JSON = "rates_json"
    private const val KEY_UPDATED_AT_MS = "updated_at_ms"
    private const val KEY_LAST_FETCH_ATTEMPT_MS = "last_fetch_attempt_ms"
    private const val KEY_SOURCE = "source"
    private const val REFRESH_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val RETRY_COOLDOWN_MS = 15L * 60L * 1000L

    private val FALLBACK_RATES: Map<String, Double> = linkedMapOf(
        "USD" to 1.0,
        "RUB" to 92.5,
        "EUR" to 0.92,
        "UAH" to 41.2,
        "KZT" to 495.0,
        "BYN" to 3.27,
        "GBP" to 0.79,
        "TRY" to 35.1,
        "CNY" to 7.25,
        "JPY" to 154.0,
        "PLN" to 4.05,
        "AED" to 3.6725,
        "USDT" to 1.0,
        "TON" to 0.18,
        "BTC" to 0.0000105
    )

    private val rates = ConcurrentHashMap<String, Double>()
    private val fetchInFlight = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-rates-fetch").apply { isDaemon = true }
    }

    @Volatile
    private var loadedFromPrefs = false

    @Volatile
    private var updatedAtMs = 0L

    @Volatile
    private var lastFetchAttemptMs = 0L

    @Volatile
    private var sourceName = "builtin-fallback"

    @Volatile
    private var usingFallback = true

    private fun prefs(): SharedPreferences? {
        return try {
            val ctx: Context = ApplicationLoader.applicationContext ?: return null
            ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    fun ensureLoaded() {
        if (loadedFromPrefs) return
        synchronized(this) {
            if (loadedFromPrefs) return
            rates.putAll(FALLBACK_RATES)
            val sp = prefs()
            if (sp != null) {
                val rawJson = sp.getString(KEY_RATES_JSON, null)
                if (!rawJson.isNullOrBlank()) {
                    val parsed = parseRatesJson(rawJson)
                    if (parsed.isNotEmpty()) {
                        rates.putAll(parsed)
                        updatedAtMs = sp.getLong(KEY_UPDATED_AT_MS, 0L)
                        lastFetchAttemptMs = sp.getLong(KEY_LAST_FETCH_ATTEMPT_MS, 0L)
                        sourceName = sp.getString(KEY_SOURCE, "cache").orEmpty().ifBlank { "cache" }
                        usingFallback = false
                    }
                } else {
                    lastFetchAttemptMs = sp.getLong(KEY_LAST_FETCH_ATTEMPT_MS, 0L)
                }
            }
            loadedFromPrefs = true
        }
    }

    @JvmStatic
    fun refreshIfStale(force: Boolean = false) {
        ensureLoaded()
        val now = System.currentTimeMillis()
        if (!force) {
            val ageSinceUpdate = if (updatedAtMs > 0L) now - updatedAtMs else Long.MAX_VALUE
            val ageSinceAttempt = if (lastFetchAttemptMs > 0L) now - lastFetchAttemptMs else Long.MAX_VALUE
            if (!usingFallback && ageSinceUpdate < REFRESH_INTERVAL_MS) return
            if (ageSinceAttempt < RETRY_COOLDOWN_MS) return
        }
        if (!fetchInFlight.compareAndSet(false, true)) return
        lastFetchAttemptMs = now
        prefs()?.edit()?.putLong(KEY_LAST_FETCH_ATTEMPT_MS, now)?.apply()

        executor.execute {
            try {
                val resp = BalgramRelayConfig.get("/api/rates", timeoutMs = 9_000)
                val json = resp.json
                if (resp.ok && json != null && json.has("rates")) {
                    val ratesObj = json.optJSONObject("rates")
                    if (ratesObj != null) {
                        val parsed = parseRatesJson(ratesObj.toString())
                        if (parsed.containsKey("USD") && parsed.containsKey("EUR") && parsed.containsKey("RUB")) {
                            val serverUpdated = json.optLong("updated_at", 0L).let {
                                if (it > 1_000_000_000_000L) it else System.currentTimeMillis()
                            }
                            val src = json.optString("source", "relay").ifBlank { "relay" }
                            rates.putAll(parsed)
                            updatedAtMs = serverUpdated
                            sourceName = src
                            usingFallback = json.optBoolean("stale", false) && src == "builtin-fallback"
                            prefs()?.edit()
                                ?.putString(KEY_RATES_JSON, JSONObject(rates as Map<*, *>).toString())
                                ?.putLong(KEY_UPDATED_AT_MS, serverUpdated)
                                ?.putString(KEY_SOURCE, src)
                                ?.apply()
                        }
                    }
                }
            } catch (_: Throwable) {
                // Keep existing cached/fallback snapshot silently when offline.
            } finally {
                fetchInFlight.set(false)
            }
        }
    }

    private fun parseRatesJson(raw: String): Map<String, Double> {
        return try {
            val obj = JSONObject(raw)
            val map = HashMap<String, Double>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next().uppercase(Locale.ROOT)
                val v = obj.optDouble(k, Double.NaN)
                if (v.isFinite() && v > 0.0) {
                    map[k] = v
                }
            }
            if (!map.containsKey("USD")) {
                map["USD"] = 1.0
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    @JvmStatic
    fun hasCurrency(code: String): Boolean {
        ensureLoaded()
        return rates.containsKey(code.uppercase(Locale.ROOT))
    }

    @JvmStatic
    fun convert(amount: Double, fromCode: String, toCode: String): Double? {
        ensureLoaded()
        refreshIfStale(false)
        val from = fromCode.uppercase(Locale.ROOT)
        val to = toCode.uppercase(Locale.ROOT)
        if (!amount.isFinite()) return null
        if (from == to) return amount
        val fromRate = rates[from] ?: return null
        val toRate = rates[to] ?: return null
        if (fromRate <= 0.0 || toRate <= 0.0) return null
        val amountUsd = amount / fromRate
        val out = amountUsd * toRate
        return if (out.isFinite()) out else null
    }

    @JvmStatic
    fun getLocalCurrencyCode(): String {
        val code = BalgramLocale.getDefaultCurrencyCode().uppercase(Locale.ROOT)
        return when (code) {
            "RUB" -> "RUB"
            "USD", "EUR", "UAH", "KZT", "BYN", "CNY" -> code
            else -> if (BalgramLocale.isRussian()) "RUB" else "USD"
        }
    }

    @JvmStatic
    fun getPopularTargetCurrencies(fromCode: String): List<String> {
        val from = fromCode.uppercase(Locale.ROOT)
        val local = getLocalCurrencyCode()
        val ordered = LinkedHashSet<String>()
        if (local != from) ordered.add(local)
        for (c in arrayOf("RUB", "USD", "EUR", "UAH", "KZT")) {
            if (c != from && hasCurrency(c)) ordered.add(c)
        }
        return ordered.toList()
    }

    @JvmStatic
    fun getLastUpdatedMs(): Long {
        ensureLoaded()
        return updatedAtMs
    }

    @JvmStatic
    fun isUsingFallback(): Boolean {
        ensureLoaded()
        return usingFallback
    }

    @JvmStatic
    fun getSourceName(): String {
        ensureLoaded()
        return sourceName
    }
}
