package com.balgram.pure.relay

import android.content.Context
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.UserConfig
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Strictly device-bound, server-verified authentication for the developer admin panel.
 *
 * Security (Stage 2):
 * - Password is NEVER stored in the APK — it is sent once to `POST /api/admin/auth`
 *   and exchanged for `admin_device_token`, saved in hardware-backed [DeviceSecureStorage].
 * - Authorization does NOT rely on client-side `badges.json` alone:
 *   [isDeviceAuthorized] requires a non-empty `admin_device_token`, exact `boundUid == curUid`,
 *   and `serverVerified == true` (set only after verified server response).
 *
 * TODO(needs-device-verify): Confirm live relay returns developer role / rejects non-dev users
 * on `POST /api/admin/auth` and all `/api/admin/*` routes.
 */
object DevAdminAuth {

    fun interface Listener {
        fun onAdminAuthChanged()
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-admin-auth").apply { isDaemon = true }
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyChanged() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) l.onAdminAuthChanged()
        }
    }

    private fun ctx(context: Context? = null): Context? =
        (context ?: ApplicationLoader.applicationContext)?.applicationContext

    @JvmStatic
    fun getCurrentUserId(): Long =
        try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }

    /**
     * Checks whether the current account holds a server-verified admin session on this device.
     * Does NOT trust `badges.json` alone.
     */
    @JvmStatic
    @JvmOverloads
    fun hasServerAdminSession(context: Context? = null, userId: Long = getCurrentUserId()): Boolean {
        if (userId <= 0L) return false
        val c = ctx(context) ?: return false
        val token = DeviceSecureStorage.getAdminToken(c)
        if (token.isEmpty()) return false
        val boundUid = DeviceSecureStorage.getAdminUserId(c)
        if (boundUid <= 0L || boundUid != userId) return false
        return DeviceSecureStorage.isAdminServerVerified(c)
    }

    /**
     * Requires a server-verified developer admin session (never `badges.json`-only trust).
     */
    @JvmStatic
    @JvmOverloads
    fun isDeveloperUser(context: Context? = null): Boolean =
        hasServerAdminSession(context, getCurrentUserId())

    @JvmStatic
    @JvmOverloads
    fun isDeviceAuthorized(context: Context? = null): Boolean =
        hasServerAdminSession(context, getCurrentUserId())

    @JvmStatic
    @JvmOverloads
    fun getToken(context: Context? = null): String {
        val c = ctx(context) ?: return ""
        return DeviceSecureStorage.getAdminToken(c)
    }

    @JvmStatic
    @JvmOverloads
    fun getDeviceId(context: Context? = null): String {
        val c = ctx(context) ?: return ""
        return DeviceSecureStorage.getOrCreateDeviceId(c)
    }

    @JvmStatic
    @JvmOverloads
    fun adminHeaders(context: Context? = null): Map<String, String> {
        val did = getDeviceId(context)
        return if (did.isNotEmpty()) mapOf("X-Device-Id" to did) else emptyMap()
    }

    @JvmStatic
    fun authenticate(
        context: Context,
        password: String,
        onComplete: (Boolean, String) -> Unit
    ) {
        val appCtx = context.applicationContext
        val uid = getCurrentUserId()
        if (uid <= 0L) {
            AndroidUtilities.runOnUIThread { onComplete(false, "Invalid user session") }
            return
        }
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        val deviceName = BalgramRelayConfig.getDeviceName()
        executor.execute {
            val payload = JSONObject().apply {
                put("user_id", uid)
                put("device_id", deviceId)
                put("device_name", deviceName)
                put("password", password)
            }
            val headers = mapOf("X-Device-Id" to deviceId)
            val resp = BalgramRelayConfig.post("/api/admin/auth", payload, extraHeaders = headers)
            val json = resp.json
            val token = json?.let { j ->
                val adt = if (j.has("admin_device_token") && !j.isNull("admin_device_token")) j.optString("admin_device_token", "").trim() else ""
                val dt = if (j.has("device_token") && !j.isNull("device_token")) j.optString("device_token", "").trim() else ""
                val t = if (j.has("token") && !j.isNull("token")) j.optString("token", "").trim() else ""
                adt.ifBlank { dt }.ifBlank { t }
            }.orEmpty()
            // Enforce server-side developer role claim if returned by relay.
            val roleOk = if (json != null && json.has("is_developer")) {
                json.optBoolean("is_developer", false)
            } else if (json != null && json.has("role")) {
                json.optString("role", "").trim().equals("developer", ignoreCase = true)
            } else {
                true
            }
            val ok = resp.ok && token.isNotEmpty() && roleOk
            if (ok) {
                DeviceSecureStorage.saveAdminAuth(appCtx, token, uid, serverVerified = true)
                notifyChanged()
            }
            val err = when {
                ok -> ""
                resp.ok && !roleOk -> "Developer role rejected by server"
                else -> resp.error.ifBlank { "HTTP ${resp.httpCode}" }
            }
            AndroidUtilities.runOnUIThread {
                onComplete(ok, err)
            }
        }
    }

    /**
     * Re-verifies an existing local admin token against the relay server.
     * Clears local admin credentials immediately if the server rejects the token (401/403).
     *
     * TODO(needs-device-verify): Confirm `/api/admin/badges` rejects revoked/non-developer tokens with 401/403.
     */
    @JvmStatic
    fun verifyAdminSessionAsync(context: Context, onComplete: ((Boolean) -> Unit)? = null) {
        val appCtx = context.applicationContext
        val token = DeviceSecureStorage.getAdminToken(appCtx)
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        val uid = getCurrentUserId()
        if (token.isEmpty() || uid <= 0L || DeviceSecureStorage.getAdminUserId(appCtx) != uid) {
            onComplete?.let { cb -> AndroidUtilities.runOnUIThread { cb(false) } }
            return
        }
        executor.execute {
            val resp = BalgramRelayConfig.get(
                "/api/admin/badges",
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId)
            )
            val valid = when {
                resp.ok -> {
                    DeviceSecureStorage.setAdminServerVerified(appCtx, true)
                    true
                }
                resp.httpCode == 401 || resp.httpCode == 403 -> {
                    DeviceSecureStorage.clearAdminAuth(appCtx)
                    notifyChanged()
                    false
                }
                else -> DeviceSecureStorage.isAdminServerVerified(appCtx)
            }
            onComplete?.let { cb -> AndroidUtilities.runOnUIThread { cb(valid) } }
        }
    }

    @JvmStatic
    fun logoutLocal(context: Context) {
        DeviceSecureStorage.clearAdminAuth(context.applicationContext)
        notifyChanged()
    }

    @JvmStatic
    fun revokeAllDevices(context: Context, onComplete: (Boolean, String) -> Unit) {
        val appCtx = context.applicationContext
        val token = DeviceSecureStorage.getAdminToken(appCtx)
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        if (token.isEmpty()) {
            onComplete(false, "Not authorized")
            return
        }
        executor.execute {
            val payload = JSONObject()
                .put("user_id", getCurrentUserId())
                .put("device_id", deviceId)
            val resp = BalgramRelayConfig.post(
                "/api/admin/revoke-devices",
                payload,
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId)
            )
            if (resp.ok) {
                DeviceSecureStorage.clearAdminAuth(appCtx)
                notifyChanged()
            }
            AndroidUtilities.runOnUIThread {
                onComplete(resp.ok, if (resp.ok) "" else resp.error)
            }
        }
    }
}
