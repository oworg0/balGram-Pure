package com.balgram.pure.relay

import android.widget.Toast
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.i18n.BalgramLocale
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import java.util.concurrent.Executors

/**
 * Sends a private beta channel join request strictly through MTProto without
 * ever showing, copying, or opening an invite link in a browser.
 * Server endpoint POST /api/donor/beta-request verifies user_token + supporter+ role
 * and creates a short-lived creates_join_request invite, returning only its hash.
 */
object BetaAccessHelper {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-beta-request").apply { isDaemon = true }
    }

    @Volatile
    private var inFlight = false

    @JvmStatic
    fun requestPrivateBetaAccess(fragment: BaseFragment) {
        val context = fragment.parentActivity ?: return
        if (!BalgramBadgeManager.isCurrentUserSupporterOrHigher()) return
        if (inFlight) return

        val appCtx = context.applicationContext
        val token = DonorAuthManager.getToken(appCtx)
        if (!DonorAuthManager.isLinked(appCtx) || token.isEmpty()) {
            DonorAuthManager.startLinking(context, afterLinked = {
                requestPrivateBetaAccess(fragment)
            })
            return
        }

        val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
        inFlight = true
        val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER).apply {
            setCanCancel(false)
            show()
        }
        val dismissProgress: () -> Unit = {
            AndroidUtilities.runOnUIThread {
                try {
                    progress.dismiss()
                } catch (_: Throwable) {
                }
            }
        }

        executor.execute {
            val payload = JSONObject().put("device_id", deviceId)
            val resp = BalgramRelayConfig.post(
                "/api/donor/beta-request",
                payload,
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId)
            )
            if (!resp.ok) {
                inFlight = false
                dismissProgress()
                AndroidUtilities.runOnUIThread {
                    if (resp.httpCode == 401) {
                        DonorAuthManager.unlink(appCtx)
                    }
                    val act = fragment.parentActivity ?: appCtx
                    val err = resp.error.ifBlank { "HTTP ${resp.httpCode}" }
                    Toast.makeText(act, err, Toast.LENGTH_LONG).show()
                }
                return@execute
            }

            val inviteHash = resp.json?.optString("invite_hash", "").orEmpty().trim()
            if (inviteHash.isEmpty()) {
                inFlight = false
                dismissProgress()
                AndroidUtilities.runOnUIThread {
                    val act = fragment.parentActivity ?: appCtx
                    Toast.makeText(
                        act,
                        BalgramLocale.tr("Сервер не вернул токен заявки", "Server did not return a request token"),
                        Toast.LENGTH_LONG
                    ).show()
                }
                return@execute
            }

            val account = fragment.currentAccount
            val cm = ConnectionsManager.getInstance(account)
            val checkReq = TLRPC.TL_messages_checkChatInvite().apply {
                hash = inviteHash
            }
            cm.sendRequest(checkReq) { checkRes, checkErr ->
                if (checkRes is TLRPC.TL_chatInviteAlready) {
                    inFlight = false
                    dismissProgress()
                    AndroidUtilities.runOnUIThread {
                        val act = fragment.parentActivity ?: appCtx
                        Toast.makeText(
                            act,
                            BalgramLocale.tr("Вы уже состоите в бета-канале", "You are already in the beta channel"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@sendRequest
                }
                if (checkErr != null && checkErr.text?.contains("USER_ALREADY_PARTICIPANT", ignoreCase = true) == true) {
                    inFlight = false
                    dismissProgress()
                    AndroidUtilities.runOnUIThread {
                        val act = fragment.parentActivity ?: appCtx
                        Toast.makeText(
                            act,
                            BalgramLocale.tr("Вы уже состоите в бета-канале", "You are already in the beta channel"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    return@sendRequest
                }

                val importReq = TLRPC.TL_messages_importChatInvite().apply {
                    hash = inviteHash
                }
                cm.sendRequest(importReq) { _, importErr ->
                    inFlight = false
                    dismissProgress()
                    AndroidUtilities.runOnUIThread {
                        val act = fragment.parentActivity ?: appCtx
                        val errText = importErr?.text.orEmpty()
                        val msg = when {
                            importErr == null || errText.contains("INVITE_REQUEST_SENT", ignoreCase = true) ->
                                BalgramLocale.tr(
                                    "Заявка отправлена и будет автоматически одобрена",
                                    "Request sent and will be approved automatically"
                                )
                            errText.contains("USER_ALREADY_PARTICIPANT", ignoreCase = true) ->
                                BalgramLocale.tr(
                                    "Вы уже состоите в бета-канале",
                                    "You are already in the beta channel"
                                )
                            errText.isNotBlank() -> errText
                            else -> BalgramLocale.tr("Не удалось отправить заявку", "Failed to send request")
                        }
                        Toast.makeText(act, msg, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }
}
