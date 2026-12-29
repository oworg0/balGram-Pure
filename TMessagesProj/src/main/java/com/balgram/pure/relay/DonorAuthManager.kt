package com.balgram.pure.relay

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import com.balgram.pure.i18n.BalgramLocale
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessagesController
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ChatActivity
import org.telegram.ui.LaunchActivity
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Handles one-time donor device linking via balgram-relay and @balgramappbot:
 * 1. Client calls POST /api/donor/auth/init -> receives nonce (or auth_url)
 * 2. Opens @balgramappbot inside balGram Pure and sends /start link_<nonce>
 * 3. User confirms in bot -> bot returns tg://balgram/auth?code=...
 * 4. BalgramDeeplinkRouter forwards code to [completeAuthFromCode]
 * 5. Exchanges code via POST /api/donor/auth/complete for `user_token` stored in [DeviceSecureStorage]
 */
object DonorAuthManager {

    fun interface Listener {
        fun onDonorAuthChanged()
    }

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-donor-auth").apply { isDaemon = true }
    }

    @Volatile
    private var pendingInitInFlight = false

    @Volatile
    private var pendingAction: (() -> Unit)? = null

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
            for (l in listeners) l.onDonorAuthChanged()
        }
    }

    private fun ctx(context: Context?): Context? =
        (context ?: ApplicationLoader.applicationContext)?.applicationContext

    @JvmStatic
    fun getCurrentUserId(): Long =
        try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }

    @JvmStatic
    fun getToken(context: Context? = null): String {
        val c = ctx(context) ?: return ""
        return DeviceSecureStorage.getDonorToken(c)
    }

    @JvmStatic
    fun isLinked(context: Context? = null): Boolean {
        val c = ctx(context) ?: return false
        val token = DeviceSecureStorage.getDonorToken(c)
        if (token.isEmpty()) return false
        val linkedUid = DeviceSecureStorage.getDonorUserId(c)
        val currentUid = getCurrentUserId()
        return linkedUid == 0L || currentUid == 0L || linkedUid == currentUid
    }

    @JvmStatic
    fun unlink(context: Context? = null) {
        val c = ctx(context) ?: return
        DeviceSecureStorage.clearDonorAuth(c)
        notifyChanged()
    }

    @JvmStatic
    @JvmOverloads
    fun startLinking(
        context: Context,
        afterLinked: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ) {
        if (pendingInitInFlight) return
        val appCtx = context.applicationContext
        val userId = getCurrentUserId()
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        val deviceName = BalgramRelayConfig.getDeviceName()
        pendingAction = afterLinked
        pendingInitInFlight = true
        executor.execute {
            val payload = JSONObject().apply {
                put("user_id", userId)
                put("device_id", deviceId)
                put("device_name", deviceName)
            }
            val headers = mapOf("X-Device-Id" to deviceId)
            val resp = BalgramRelayConfig.post("/api/donor/auth/init", payload, extraHeaders = headers)
            pendingInitInFlight = false
            AndroidUtilities.runOnUIThread {
                if (resp.ok) {
                    val nonce = resp.json?.optString("nonce", "").orEmpty()
                        .ifBlank { resp.json?.optString("link_code", "").orEmpty() }
                    val authUrl = resp.json?.optString("auth_url", "").orEmpty()
                        .ifBlank { resp.json?.optString("bot_url", "").orEmpty() }
                        .ifBlank { resp.json?.optString("url", "").orEmpty() }
                    val (botUsername, startParam) = resolveBotTarget(resp.json, authUrl, nonce)
                    openBotInsideApp(context, botUsername, startParam)
                } else {
                    val msg = BalgramLocale.trFmt(
                        "Не удалось начать привязку: %s",
                        "Failed to start linking: %s",
                        resp.error
                    )
                    if (onError != null) {
                        onError(msg)
                    } else {
                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    @JvmStatic
    fun completeAuthFromCode(context: Context, rawCode: String) {
        val code = rawCode.trim()
        if (code.isEmpty()) return
        val appCtx = context.applicationContext
        val userId = getCurrentUserId()
        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        executor.execute {
            val payload = JSONObject().apply {
                put("code", code)
                put("user_id", userId)
                put("device_id", deviceId)
                put("device_name", BalgramRelayConfig.getDeviceName())
            }
            val headers = mapOf("X-Device-Id" to deviceId)
            val resp = BalgramRelayConfig.post("/api/donor/auth/complete", payload, extraHeaders = headers)
            val token = resp.json?.let { j ->
                val ut = if (j.has("user_token") && !j.isNull("user_token")) j.optString("user_token", "").trim() else ""
                val t = if (j.has("token") && !j.isNull("token")) j.optString("token", "").trim() else ""
                ut.ifBlank { t }
            }.orEmpty()
            val resolvedUid = resp.json?.optLong("user_id", userId) ?: userId
            AndroidUtilities.runOnUIThread {
                if (resp.ok && token.isNotEmpty()) {
                    DeviceSecureStorage.saveDonorAuth(appCtx, token, resolvedUid)
                    notifyChanged()
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Устройство успешно привязано", "Device linked successfully"),
                        Toast.LENGTH_SHORT
                    ).show()
                    val next = pendingAction
                    pendingAction = null
                    next?.invoke()
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt(
                            "Ошибка подтверждения привязки: %s",
                            "Failed to confirm linking: %s",
                            resp.error.ifBlank { "invalid response" }
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun resolveBotTarget(json: JSONObject?, authUrl: String, nonce: String): Pair<String, String> {
        var botUsername = json?.optString("bot_username", "").orEmpty().trim().trimStart('@')
        var startParam = if (nonce.isNotBlank()) "link_$nonce" else ""
        if (authUrl.isNotBlank()) {
            try {
                val uri = Uri.parse(authUrl)
                val pathUser = uri.path.orEmpty().trim('/').substringBefore('/').trimStart('@')
                val domainUser = uri.getQueryParameter("domain").orEmpty().trim().trimStart('@')
                if (botUsername.isBlank()) {
                    botUsername = domainUser.ifBlank { pathUser }
                }
                val parsedStart = uri.getQueryParameter("start").orEmpty().trim()
                if (parsedStart.isNotBlank()) {
                    startParam = parsedStart
                }
            } catch (_: Throwable) {
            }
        }
        if (botUsername.isBlank()) {
            botUsername = BalgramRelayConfig.SERVICE_BOT_USERNAME
        }
        return botUsername to startParam
    }

    private fun openBotInsideApp(context: Context, botUsername: String, startParam: String) {
        val account = UserConfig.selectedAccount
        val mc = MessagesController.getInstance(account)
        val initialHost = LaunchActivity.getLastFragment()
        if (initialHost == null) {
            Toast.makeText(
                context,
                BalgramLocale.tr(
                    "Не удалось открыть @$botUsername внутри приложения",
                    "Failed to open @$botUsername inside the app"
                ),
                Toast.LENGTH_LONG
            ).show()
            return
        }

        fun openResolvedBot(botUser: TLRPC.User) {
            AndroidUtilities.runOnUIThread {
                val host = LaunchActivity.getLastFragment() ?: initialHost
                val args = Bundle().apply { putLong("user_id", botUser.id) }
                try {
                    host.presentFragment(ChatActivity(args), false)
                } catch (_: Throwable) {
                    return@runOnUIThread
                }
                if (startParam.isNotBlank()) {
                    if (mc.blockePeers.indexOfKey(botUser.id) >= 0) {
                        mc.unblockPeer(botUser.id) {
                            mc.sendBotStart(botUser, startParam)
                        }
                    } else {
                        mc.sendBotStart(botUser, startParam)
                    }
                }
                Toast.makeText(
                    host.parentActivity ?: context,
                    BalgramLocale.tr(
                        "Подтвердите привязку устройства в @$botUsername",
                        "Confirm device linking in @$botUsername"
                    ),
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        val cachedObj = mc.getUserOrChat(botUsername)
        if (cachedObj is TLRPC.User && !cachedObj.min) {
            openResolvedBot(cachedObj)
            return
        }

        mc.userNameResolver.resolve(botUsername) { peerId ->
            AndroidUtilities.runOnUIThread {
                val user = if (peerId != null && peerId > 0L) mc.getUser(peerId) else null
                if (user != null) {
                    openResolvedBot(user)
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr(
                            "Не удалось найти @$botUsername",
                            "Could not find @$botUsername"
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }
}
