package com.balgram.pure.config

/**
 * Proxy & network configuration keys and accessors (TgWsProxy & autonomous WS proxy).
 *
 * Part of the Stage 4 BalgramConfig decomposition; all call sites may continue using
 * [BalgramConfig] as the backward-compatible facade.
 */
object BalgramProxyConfig {
    // --- TgWsProxy keys ---
    const val KEY_TGWS_ENABLED = "tgws_enabled"

    const val KEY_TGWS_AUTO_START = "tgws_auto_start"

    const val KEY_TGWS_LOCAL_IP = "tgws_local_ip"

    const val KEY_TGWS_LOCAL_PORT = "tgws_local_port"

    const val KEY_TGWS_POOL_SIZE = "tgws_pool_size"

    const val KEY_TGWS_WIFI_ROUTE = "tgws_wifi_route"

    const val KEY_TGWS_MOBILE_ROUTE = "tgws_mobile_route"

    const val KEY_TGWS_FALLBACK_ROUTE = "tgws_fallback_route"

    const val KEY_TGWS_TCP_FALLBACK = "tgws_tcp_fallback"

    const val KEY_TGWS_CLOUDFLARE_ENABLED = "tgws_cloudflare_enabled"

    const val KEY_TGWS_CLOUDFLARE_DOMAINS = "tgws_cloudflare_domains"

    const val KEY_TGWS_CF_WORKER_URL = "tgws_cf_worker_url"

    const val KEY_TGWS_CF_WORKER_PATH = "tgws_cf_worker_path"

    const val KEY_TGWS_CF_WORKER_SECRET = "tgws_cf_worker_secret"

    const val KEY_TGWS_DISABLE_ON_VPN = "tgws_disable_on_vpn"

    const val KEY_TGWS_DISABLE_ON_WIFI = "tgws_disable_on_wifi"

    const val KEY_TGWS_DISABLE_ON_MOBILE = "tgws_disable_on_mobile"

    const val KEY_TGWS_RESTORE_ON_NET_CHANGE = "tgws_restore_on_net_change"

    const val KEY_TGWS_LOGGING_ENABLED = "tgws_logging_enabled"

    const val KEY_TGWS_MAX_LOG_ENTRIES = "tgws_max_log_entries"


    // --- Autonomous WebSocket proxy keys ---
    const val KEY_WSPROXY_ENABLED = "wsproxy_enabled"

    const val KEY_WSPROXY_MODE = "wsproxy_mode"

    const val KEY_WSPROXY_CUSTOM_URL = "wsproxy_custom_url"

    const val WSPROXY_MODE_AUTO = "AUTO"

    const val WSPROXY_MODE_CUSTOM = "CUSTOM"


    // --- Defaults ---
    const val DEFAULT_LOCAL_IP = "127.0.0.1"

    const val DEFAULT_LOCAL_PORT = 10808

    const val DEFAULT_POOL_SIZE = 4

    const val DEFAULT_ROUTE_WIFI = "CLOUDFLARE"

    const val DEFAULT_ROUTE_MOBILE = "CLOUDFLARE"

    const val DEFAULT_ROUTE_FALLBACK = "DIRECT_WSS"

    const val DEFAULT_MAX_LOG_ENTRIES = 500


    // --- Auto-disable bitmask flags (compatible with regram-ref ProxyDisableCondition) ---
    const val DISABLE_FLAG_VPN = 1

    const val DISABLE_FLAG_MOBILE = 2

    const val DISABLE_FLAG_WIFI = 4


    // --- Typed TgWsProxy getters/setters ---
    @JvmStatic
    fun isTgWsEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_ENABLED, false) else false

    @JvmStatic
    fun setTgWsEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_ENABLED, value)

    @JvmStatic
    fun isTgWsAutoStart(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_AUTO_START, true) else true

    @JvmStatic
    fun setTgWsAutoStart(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_AUTO_START, value)

    @JvmStatic
    fun getTgWsLocalIp(): String {
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_LOCAL_IP, DEFAULT_LOCAL_IP).trim() else DEFAULT_LOCAL_IP
        return if (raw.isEmpty()) DEFAULT_LOCAL_IP else raw
    }

    @JvmStatic
    fun setTgWsLocalIp(value: String) {
        val sanitized = value.trim().ifEmpty { DEFAULT_LOCAL_IP }
        BalgramConfigStore.setString(KEY_TGWS_LOCAL_IP, sanitized)
    }

    @JvmStatic
    fun getTgWsLocalPort(): Int {
        val port = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_TGWS_LOCAL_PORT, DEFAULT_LOCAL_PORT) else DEFAULT_LOCAL_PORT
        return port.coerceIn(1024, 65535)
    }

    @JvmStatic
    fun setTgWsLocalPort(value: Int) {
        BalgramConfigStore.setInt(KEY_TGWS_LOCAL_PORT, value.coerceIn(1024, 65535))
    }

    @JvmStatic
    fun getTgWsPoolSize(): Int {
        val size = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_TGWS_POOL_SIZE, DEFAULT_POOL_SIZE) else DEFAULT_POOL_SIZE
        return size.coerceIn(0, 8)
    }

    @JvmStatic
    fun setTgWsPoolSize(value: Int) {
        BalgramConfigStore.setInt(KEY_TGWS_POOL_SIZE, value.coerceIn(0, 8))
    }

    @JvmStatic
    fun getTgWsWifiRoute(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_WIFI_ROUTE, DEFAULT_ROUTE_WIFI) else DEFAULT_ROUTE_WIFI

    @JvmStatic
    fun setTgWsWifiRoute(value: String) = BalgramConfigStore.setString(KEY_TGWS_WIFI_ROUTE, value)

    @JvmStatic
    fun getTgWsMobileRoute(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_MOBILE_ROUTE, DEFAULT_ROUTE_MOBILE) else DEFAULT_ROUTE_MOBILE

    @JvmStatic
    fun setTgWsMobileRoute(value: String) = BalgramConfigStore.setString(KEY_TGWS_MOBILE_ROUTE, value)

    @JvmStatic
    fun getTgWsFallbackRoute(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_FALLBACK_ROUTE, DEFAULT_ROUTE_FALLBACK) else DEFAULT_ROUTE_FALLBACK

    @JvmStatic
    fun setTgWsFallbackRoute(value: String) = BalgramConfigStore.setString(KEY_TGWS_FALLBACK_ROUTE, value)

    @JvmStatic
    fun isTgWsTcpFallback(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_TCP_FALLBACK, false) else false

    @JvmStatic
    fun setTgWsTcpFallback(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_TCP_FALLBACK, value)

    @JvmStatic
    fun isTgWsCloudflareEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_CLOUDFLARE_ENABLED, true) else true

    @JvmStatic
    fun setTgWsCloudflareEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_CLOUDFLARE_ENABLED, value)

    @JvmStatic
    fun getTgWsCloudflareDomains(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_CLOUDFLARE_DOMAINS, "") else ""

    @JvmStatic
    fun setTgWsCloudflareDomains(value: String) = BalgramConfigStore.setString(KEY_TGWS_CLOUDFLARE_DOMAINS, value.trim())

    @JvmStatic
    fun getTgWsCfWorkerUrl(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_CF_WORKER_URL, "").trim() else ""

    @JvmStatic
    fun setTgWsCfWorkerUrl(value: String) = BalgramConfigStore.setString(KEY_TGWS_CF_WORKER_URL, value.trim())

    @JvmStatic
    fun getTgWsCfWorkerPath(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TGWS_CF_WORKER_PATH, "").trim() else ""

    @JvmStatic
    fun setTgWsCfWorkerPath(value: String) = BalgramConfigStore.setString(KEY_TGWS_CF_WORKER_PATH, value.trim())

    @JvmStatic
    fun getTgWsCfWorkerSecret(): String = BalgramConfigStore.getSecretValue(KEY_TGWS_CF_WORKER_SECRET)

    @JvmStatic
    fun setTgWsCfWorkerSecret(value: String) = BalgramConfigStore.setSecretValue(KEY_TGWS_CF_WORKER_SECRET, value)

    @JvmStatic
    fun isTgWsDisableOnVpn(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_DISABLE_ON_VPN, true) else true

    @JvmStatic
    fun setTgWsDisableOnVpn(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_DISABLE_ON_VPN, value)

    @JvmStatic
    fun isTgWsDisableOnWifi(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_DISABLE_ON_WIFI, false) else false

    @JvmStatic
    fun setTgWsDisableOnWifi(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_DISABLE_ON_WIFI, value)

    @JvmStatic
    fun isTgWsDisableOnMobile(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_DISABLE_ON_MOBILE, false) else false

    @JvmStatic
    fun setTgWsDisableOnMobile(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_DISABLE_ON_MOBILE, value)

    @JvmStatic
    fun isTgWsRestoreOnNetChange(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_RESTORE_ON_NET_CHANGE, true) else true

    @JvmStatic
    fun setTgWsRestoreOnNetChange(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_RESTORE_ON_NET_CHANGE, value)

    @JvmStatic
    fun getAutoDisableMask(): Int {
        var mask = 0
        if (isTgWsDisableOnVpn()) mask = mask or DISABLE_FLAG_VPN
        if (isTgWsDisableOnMobile()) mask = mask or DISABLE_FLAG_MOBILE
        if (isTgWsDisableOnWifi()) mask = mask or DISABLE_FLAG_WIFI
        return mask
    }

    @JvmStatic
    fun isTgWsLoggingEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TGWS_LOGGING_ENABLED, false) else false

    @JvmStatic
    fun setTgWsLoggingEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TGWS_LOGGING_ENABLED, value)

    @JvmStatic
    fun getTgWsMaxLogEntries(): Int {
        val value = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_TGWS_MAX_LOG_ENTRIES, DEFAULT_MAX_LOG_ENTRIES) else DEFAULT_MAX_LOG_ENTRIES
        return value.coerceIn(50, 5000)
    }

    @JvmStatic
    fun setTgWsMaxLogEntries(value: Int) {
        BalgramConfigStore.setInt(KEY_TGWS_MAX_LOG_ENTRIES, value.coerceIn(50, 5000))
    }


    // --- Typed Autonomous WebSocket proxy getters/setters ---
    @JvmStatic
    fun isWsProxyEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_WSPROXY_ENABLED, false) else false

    @JvmStatic
    fun setWsProxyEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_WSPROXY_ENABLED, value)

    @JvmStatic
    fun getWsProxyMode(): String =
        if (BalgramConfigStore.isInitialized()) {
            val raw = BalgramConfigStore.getString(KEY_WSPROXY_MODE, WSPROXY_MODE_AUTO).trim().uppercase()
            if (raw == WSPROXY_MODE_CUSTOM) WSPROXY_MODE_CUSTOM else WSPROXY_MODE_AUTO
        } else WSPROXY_MODE_AUTO

    @JvmStatic
    fun setWsProxyMode(value: String) {
        val normalized = if (value.trim().equals(WSPROXY_MODE_CUSTOM, ignoreCase = true)) {
            WSPROXY_MODE_CUSTOM
        } else {
            WSPROXY_MODE_AUTO
        }
        BalgramConfigStore.setString(KEY_WSPROXY_MODE, normalized)
    }

    @JvmStatic
    fun getWsProxyCustomUrl(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_WSPROXY_CUSTOM_URL, "").trim() else ""

    @JvmStatic
    fun setWsProxyCustomUrl(value: String) = BalgramConfigStore.setString(KEY_WSPROXY_CUSTOM_URL, value.trim())

}
