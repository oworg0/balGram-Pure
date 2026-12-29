package com.balgram.pure.relay

import android.content.Context
import com.balgram.pure.badges.BalgramBadgeManager
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.UserConfig
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Strictly device-bound authentication for the developer admin panel.
 * Password is NEVER stored in the APK — it is sent once to POST /api/admin/auth
 * and exchanged for `admin_device_token`, saved in hardware-backed [DeviceSecureStorage].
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

    @JvmStatic
    fun isDeveloperUser(): Boolean {
        val uid = getCurrentUserId()
        if (uid <= 0L) return false
        return BalgramBadgeManager.getBadgeForUser(uid) == BalgramBadgeManager.BadgeType.DEVELOPER
    }

    @JvmStatic
    @JvmOverloads
    fun isDeviceAuthorized(context: Context? = null): Boolean {
        if (!isDeveloperUser()) return false
        val c = ctx(context) ?: return false
        val token = DeviceSecureStorage.getAdminToken(c)
        if (token.isEmpty()) return false
        val boundUid = DeviceSecureStorage.getAdminUserId(c)
        val curUid = getCurrentUserId()
        return boundUid == 0L || boundUid == curUid
    }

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
            val token = resp.json?.let { j ->
                val adt = if (j.has("admin_device_token") && !j.isNull("admin_device_token")) j.optString("admin_device_token", "").trim() else ""
                val dt = if (j.has("device_token") && !j.isNull("device_token")) j.optString("device_token", "").trim() else ""
                val t = if (j.has("token") && !j.isNull("token")) j.optString("token", "").trim() else ""
                adt.ifBlank { dt }.ifBlank { t }
            }.orEmpty()
            val ok = resp.ok && token.isNotEmpty()
            if (ok) {
                DeviceSecureStorage.saveAdminAuth(appCtx, token, uid)
                notifyChanged()
            }
            AndroidUtilities.runOnUIThread {
                onComplete(ok, if (ok) "" else resp.error.ifBlank { "HTTP ${resp.httpCode}" })
            }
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
