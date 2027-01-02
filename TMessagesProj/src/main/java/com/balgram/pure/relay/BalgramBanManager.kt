package com.balgram.pure.relay

import android.content.Context
import android.content.SharedPreferences
import com.balgram.pure.badges.BalgramBadgeManager
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.UserConfig
import java.net.URLEncoder
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Manages user & device bans synced with balgram-relay:
 * - Cached locally in isolated SharedPreferences ("balgram_pure_bans") so disabling
 *   internet cannot bypass an active ban.
 * - Fail-open on network errors when no cached ban exists so regular users are never locked out.
 * - Never blocks accounts with the DEVELOPER badge.
 */
object BalgramBanManager {

    private const val PREFS_NAME = "balgram_pure_bans"
    private const val KEY_DEVICE_BANNED = "device_banned"
    private const val KEY_DEVICE_BAN_REASON = "device_ban_reason"
    private const val KEY_USER_BANNED_PREFIX = "user_banned_"
    private const val KEY_USER_BAN_REASON_PREFIX = "user_ban_reason_"
    private const val KEY_USER_BAN_SCOPE_PREFIX = "user_ban_scope_"
    private const val CHECK_COOLDOWN_MS = 45_000L

    const val SCOPE_ACCOUNT = "account"
    const val SCOPE_DEVICE = "device"

    data class BanState(
        val banned: Boolean,
        val scope: String,
        val reason: String,
        val userId: Long
    ) {
        val isDeviceScope: Boolean get() = scope == SCOPE_DEVICE
    }

    data class BanRecord(
        val userId: String,
        val deviceId: String,
        val username: String,
        val reason: String,
        val scope: String,
        val bannedAt: Long,
        val bannedBy: String
    ) {
        val isDeviceScope: Boolean get() = scope == SCOPE_DEVICE
        val displayTitle: String
            get() = when {
                username.isNotBlank() -> "@$username"
                userId.isNotBlank() -> "ID $userId"
                deviceId.isNotBlank() -> deviceId.take(12)
                else -> "—"
            }
    }

    fun interface Listener {
        fun onBanStateChanged(state: BanState?)
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-bans").apply { isDaemon = true }
    }

    @Volatile
    private var lastCheckMs: Long = 0L

    @Volatile
    private var lastCheckedUid: Long = 0L

    @Volatile
    private var checkInFlight: Boolean = false

    private fun prefs(context: Context? = null): SharedPreferences? {
        val c = (context ?: try { ApplicationLoader.applicationContext } catch (_: Throwable) { null })
            ?.applicationContext ?: return null
        return c.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyChanged(state: BanState?) {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) l.onBanStateChanged(state)
        }
    }

    @JvmStatic
    fun getCurrentUserId(): Long = try {
        UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
    } catch (_: Throwable) {
        0L
    }

    @JvmStatic
    fun isDeveloperUser(userId: Long): Boolean {
        if (userId <= 0L) return false
        return try {
            // Do not trust local badges.json alone for ban exemptions; require server-verified admin session.
            DevAdminAuth.hasServerAdminSession(userId = userId)
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getActiveBanState(context: Context? = null, userId: Long = getCurrentUserId()): BanState? {
        if (isDeveloperUser(userId)) {
            return null
        }
        val p = prefs(context) ?: return null
        if (p.getBoolean(KEY_DEVICE_BANNED, false)) {
            return BanState(
                banned = true,
                scope = SCOPE_DEVICE,
                reason = p.getString(KEY_DEVICE_BAN_REASON, "").orEmpty(),
                userId = userId
            )
        }
        if (userId > 0L && p.getBoolean(KEY_USER_BANNED_PREFIX + userId, false)) {
            val scope = p.getString(KEY_USER_BAN_SCOPE_PREFIX + userId, SCOPE_ACCOUNT)
                ?.takeIf { it == SCOPE_DEVICE || it == SCOPE_ACCOUNT } ?: SCOPE_ACCOUNT
            return BanState(
                banned = true,
                scope = scope,
                reason = p.getString(KEY_USER_BAN_REASON_PREFIX + userId, "").orEmpty(),
                userId = userId
            )
        }
        return null
    }

    private fun saveUserBan(context: Context, userId: Long, scope: String, reason: String) {
        val p = prefs(context) ?: return
        p.edit().apply {
            if (scope == SCOPE_DEVICE) {
                putBoolean(KEY_DEVICE_BANNED, true)
                putString(KEY_DEVICE_BAN_REASON, reason)
            }
            if (userId > 0L) {
                putBoolean(KEY_USER_BANNED_PREFIX + userId, true)
                putString(KEY_USER_BAN_SCOPE_PREFIX + userId, scope)
                putString(KEY_USER_BAN_REASON_PREFIX + userId, reason)
            }
        }.apply()
    }

    private fun clearBanForUser(context: Context, userId: Long, clearDevice: Boolean) {
        val p = prefs(context) ?: return
        p.edit().apply {
            if (clearDevice) {
                remove(KEY_DEVICE_BANNED)
                remove(KEY_DEVICE_BAN_REASON)
            }
            if (userId > 0L) {
                remove(KEY_USER_BANNED_PREFIX + userId)
                remove(KEY_USER_BAN_SCOPE_PREFIX + userId)
                remove(KEY_USER_BAN_REASON_PREFIX + userId)
            }
        }.apply()
    }

    @JvmStatic
    @JvmOverloads
    fun checkCurrentAccountAsync(context: Context?, force: Boolean = false) {
        val appCtx = (context ?: try { ApplicationLoader.applicationContext } catch (_: Throwable) { null })
            ?.applicationContext ?: return
        val uid = getCurrentUserId()
        if (isDeveloperUser(uid)) {
            clearBanForUser(appCtx, uid, clearDevice = true)
            notifyChanged(null)
            return
        }

        val now = System.currentTimeMillis()
        if (!force && uid == lastCheckedUid && now - lastCheckMs < CHECK_COOLDOWN_MS) {
            return
        }
        if (checkInFlight) return
        checkInFlight = true
        lastCheckedUid = uid
        lastCheckMs = now

        // Immediately reflect any cached ban state without waiting for network
        val cachedState = getActiveBanState(appCtx, uid)
        if (cachedState != null) {
            notifyChanged(cachedState)
        }

        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        executor.execute {
            try {
                val encDid = URLEncoder.encode(deviceId, "UTF-8")
                val query = buildString {
                    append("/api/bans/check?device_id=").append(encDid)
                    if (uid > 0L) append("&user_id=").append(uid)
                }
                val resp = BalgramRelayConfig.get(
                    query,
                    extraHeaders = mapOf("X-Device-Id" to deviceId),
                    timeoutMs = 8_000
                )
                if (!resp.ok || resp.json == null) {
                    // Fail-open when offline/server unreachable if no cached ban exists
                    return@execute
                }
                val banned = resp.json.optBoolean("banned", false)
                if (banned) {
                    if (isDeveloperUser(uid)) {
                        clearBanForUser(appCtx, uid, clearDevice = true)
                        notifyChanged(null)
                        return@execute
                    }
                    val scope = if (resp.json.optString("scope", SCOPE_ACCOUNT) == SCOPE_DEVICE) {
                        SCOPE_DEVICE
                    } else {
                        SCOPE_ACCOUNT
                    }
                    val reason = resp.json.optString("reason", "").trim()
                    saveUserBan(appCtx, uid, scope, reason)
                    notifyChanged(BanState(true, scope, reason, uid))
                } else {
                    clearBanForUser(appCtx, uid, clearDevice = true)
                    notifyChanged(null)
                }
            } catch (_: Throwable) {
                // Fail-open on network errors unless cached ban exists
            } finally {
                checkInFlight = false
            }
        }
    }

    @JvmStatic
    fun handleServerBannedResponse(context: Context?, reason: String?, scope: String?) {
        val appCtx = (context ?: try { ApplicationLoader.applicationContext } catch (_: Throwable) { null })
            ?.applicationContext ?: return
        val uid = getCurrentUserId()
        if (isDeveloperUser(uid)) return
        val normalizedScope = if (scope == SCOPE_DEVICE) SCOPE_DEVICE else SCOPE_ACCOUNT
        val cleanReason = reason?.trim().orEmpty()
        saveUserBan(appCtx, uid, normalizedScope, cleanReason)
        notifyChanged(BanState(true, normalizedScope, cleanReason, uid))
    }

    // --- Admin operations (strictly device-bound admin_token + X-Device-Id) ---

    private fun parseBanList(json: JSONObject?): List<BanRecord> {
        val arr = json?.optJSONArray("bans") ?: JSONArray()
        val out = ArrayList<BanRecord>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                BanRecord(
                    userId = o.optString("user_id", "").trim(),
                    deviceId = o.optString("device_id", "").trim(),
                    username = o.optString("username", "").trim().trimStart('@'),
                    reason = o.optString("reason", "").trim(),
                    scope = if (o.optString("scope", SCOPE_ACCOUNT) == SCOPE_DEVICE) SCOPE_DEVICE else SCOPE_ACCOUNT,
                    bannedAt = o.optLong("banned_at", 0L),
                    bannedBy = o.optString("banned_by", "").trim()
                )
            )
        }
        return out
    }

    @JvmStatic
    fun fetchBans(context: Context, onComplete: (Boolean, List<BanRecord>, Int, String) -> Unit) {
        val token = DevAdminAuth.getToken(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) {
            onComplete(false, emptyList(), 401, "Требуется авторизация устройства")
            return
        }
        executor.execute {
            val resp = BalgramRelayConfig.get("/api/bans", bearerToken = token, extraHeaders = headers)
            val list = if (resp.ok) parseBanList(resp.json) else emptyList()
            AndroidUtilities.runOnUIThread {
                onComplete(resp.ok, list, resp.httpCode, resp.error)
            }
        }
    }

    @JvmStatic
    fun banUser(
        context: Context,
        userId: Long,
        username: String,
        reason: String,
        banDevice: Boolean,
        onComplete: (Boolean, List<BanRecord>, Int, String) -> Unit
    ) {
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) {
            onComplete(false, emptyList(), 401, "Требуется авторизация устройства")
            return
        }
        executor.execute {
            val payload = JSONObject().apply {
                put("device_id", deviceId)
                if (userId > 0L) put("user_id", userId.toString())
                if (username.isNotBlank()) put("username", username.trim().trimStart('@'))
                put("reason", reason.trim())
                put("scope", if (banDevice) SCOPE_DEVICE else SCOPE_ACCOUNT)
                put("ban_device", banDevice)
            }
            val resp = BalgramRelayConfig.post("/api/bans/ban", payload, bearerToken = token, extraHeaders = headers)
            val list = if (resp.ok) parseBanList(resp.json) else emptyList()
            AndroidUtilities.runOnUIThread {
                onComplete(resp.ok, list, resp.httpCode, resp.error)
            }
        }
    }

    @JvmStatic
    fun unbanUser(
        context: Context,
        userId: String,
        targetDeviceId: String,
        onComplete: (Boolean, List<BanRecord>, Int, String) -> Unit
    ) {
        val token = DevAdminAuth.getToken(context)
        val adminDeviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) {
            onComplete(false, emptyList(), 401, "Требуется авторизация устройства")
            return
        }
        executor.execute {
            val payload = JSONObject().apply {
                put("device_id", adminDeviceId)
                if (userId.isNotBlank()) put("user_id", userId)
                if (targetDeviceId.isNotBlank()) put("target_device_id", targetDeviceId)
            }
            val resp = BalgramRelayConfig.post("/api/bans/unban", payload, bearerToken = token, extraHeaders = headers)
            val list = if (resp.ok) parseBanList(resp.json) else emptyList()
            AndroidUtilities.runOnUIThread {
                onComplete(resp.ok, list, resp.httpCode, resp.error)
            }
        }
    }
}
