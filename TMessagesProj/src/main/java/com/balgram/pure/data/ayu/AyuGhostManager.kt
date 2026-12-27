package com.balgram.pure.data.ayu

import android.content.Context
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.DialogObject
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserObject
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLObject
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_account
import org.telegram.tgnet.tl.TL_phone
import org.telegram.tgnet.tl.TL_stories
import org.telegram.ui.ActionBar.AlertDialog

import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Ghost Mode interceptors for AyuGram.
 * Blocks outgoing read/typing/online/story-view requests cleanly in ConnectionsManager,
 * provides story-open confirmation dialog, mark-read-on-interact bypass,
 * and silent / auto-scheduled sending helpers.
 */
object AyuGhostManager {

    private val whitelistedRequests: MutableSet<TLObject> =
        Collections.newSetFromMap(IdentityHashMap())
    private val bypassStoryConfirm = ThreadLocal<Boolean>()

    private fun consumeWhitelisted(req: TLObject): Boolean {
        synchronized(whitelistedRequests) {
            return whitelistedRequests.remove(req)
        }
    }

    private const val KEY_REAL_LAST_ONLINE_PREFIX = "ghost_real_last_online_"
    private const val KEY_REAL_ONLINE_UNTIL_PREFIX = "ghost_real_online_until_"
    private const val ONLINE_WINDOW_SEC = 300

    private val lastOnlineActionSec = ConcurrentHashMap<Int, Int>()
    private val pendingServerOnlineExpires = ConcurrentHashMap<Int, Int>()

    @JvmStatic
    fun isGhostActive(): Boolean =
        BalgramConfig.isInitialized() &&
            BalgramConfig.isPrivacyEngineEnabled() &&
            BalgramConfig.isAyuGhostEnabled()

    @JvmStatic
    fun shouldHideOwnOnline(): Boolean =
        isGhostActive() && BalgramConfig.isAyuGhostDontSendOnline()

    private fun getRealOnlineUntil(account: Int): Int =
        if (BalgramConfig.isInitialized()) BalgramConfig.getInt(KEY_REAL_ONLINE_UNTIL_PREFIX + account, 0) else 0

    private fun setRealOnlineUntil(account: Int, untilSec: Int) {
        if (!BalgramConfig.isInitialized()) return
        BalgramConfig.setInt(KEY_REAL_ONLINE_UNTIL_PREFIX + account, untilSec.coerceAtLeast(0))
    }

    private fun setRealLastOnline(account: Int, lastSec: Int) {
        if (!BalgramConfig.isInitialized() || lastSec <= 0) return
        BalgramConfig.setInt(KEY_REAL_LAST_ONLINE_PREFIX + account, lastSec)
    }

    private fun notifyOwnStatusChanged(account: Int) {
        AndroidUtilities.runOnUIThread {
            try {
                NotificationCenter.getInstance(account)
                    .postNotificationName(NotificationCenter.updateInterfaces, MessagesController.UPDATE_MASK_STATUS)
            } catch (_: Throwable) {
            }
        }
    }

    private fun isOnlineTriggeringRequest(req: TLObject): Boolean {
        return when (req) {
            is TLRPC.TL_messages_sendMessage -> req.schedule_date == 0
            is TLRPC.TL_messages_sendMedia -> req.schedule_date == 0
            is TLRPC.TL_messages_sendMultiMedia -> req.schedule_date == 0
            is TLRPC.TL_messages_editMessage -> req.schedule_date == 0
            is TLRPC.TL_messages_forwardMessages -> req.schedule_date == 0
            is TLRPC.TL_messages_sendInlineBotResult -> req.schedule_date == 0
            is TLRPC.TL_messages_sendEncrypted,
            is TLRPC.TL_messages_sendEncryptedFile,
            is TLRPC.TL_messages_sendEncryptedMultiMedia,
            is TLRPC.TL_messages_sendEncryptedService,
            is TLRPC.TL_messages_sendVote,
            is TLRPC.TL_messages_sendReaction,
            is TL_phone.requestCall,
            is TL_phone.acceptCall,
            is TL_phone.confirmCall,
            is TL_phone.joinGroupCall,
            is TL_account.updateEmojiStatus,
            is TL_account.updateProfile,
            is TL_account.updateUsername,
            is TL_stories.TL_stories_sendStory,
            is TL_stories.TL_stories_sendReaction -> true
            else -> false
        }
    }

    @JvmStatic
    fun recordRealStatusSent(account: Int, offline: Boolean) {
        if (!BalgramConfig.isInitialized()) return
        val nowSec = ConnectionsManager.getInstance(account).currentTime
        if (nowSec <= 0) return
        if (offline) {
            val prevUntil = getRealOnlineUntil(account)
            val prevLast = getRealLastOnline(account)
            setRealOnlineUntil(account, 0)
            pendingServerOnlineExpires.remove(account)
            lastOnlineActionSec.remove(account)
            setRealLastOnline(account, maxOf(nowSec, if (prevUntil in 1..nowSec) prevUntil else prevLast))
        } else {
            lastOnlineActionSec[account] = nowSec
            val pendingExpires = pendingServerOnlineExpires.remove(account) ?: 0
            val until = if (pendingExpires > nowSec) pendingExpires else nowSec + ONLINE_WINDOW_SEC
            setRealOnlineUntil(account, maxOf(getRealOnlineUntil(account), until))
            setRealLastOnline(account, nowSec)
        }
        if (shouldHideOwnOnline()) {
            notifyOwnStatusChanged(account)
        }
    }

    @JvmStatic
    fun onOutgoingRequestSucceeded(account: Int, req: TLObject?) {
        if (req == null || !BalgramConfig.isInitialized()) return
        if (req is TL_account.updateStatus) {
            recordRealStatusSent(account, req.offline)
            return
        }
        if (!isOnlineTriggeringRequest(req)) return
        val nowSec = ConnectionsManager.getInstance(account).currentTime
        if (nowSec <= 0) return
        lastOnlineActionSec[account] = nowSec
        val pendingExpires = pendingServerOnlineExpires.remove(account) ?: 0
        val targetUntil = if (pendingExpires > nowSec) pendingExpires else nowSec + ONLINE_WINDOW_SEC
        setRealOnlineUntil(account, maxOf(getRealOnlineUntil(account), targetUntil))
        setRealLastOnline(account, nowSec)
        if (shouldHideOwnOnline()) {
            notifyOwnStatusChanged(account)
        }
    }

    @JvmStatic
    fun recordOwnServerStatus(account: Int, status: TLRPC.UserStatus?) {
        if (!BalgramConfig.isInitialized() || status == null) return
        val nowSec = ConnectionsManager.getInstance(account).currentTime
        when (status) {
            is TLRPC.TL_userStatusOffline -> {
                pendingServerOnlineExpires.remove(account)
                lastOnlineActionSec.remove(account)
                setRealOnlineUntil(account, 0)
                if (status.expires > 0) {
                    setRealLastOnline(account, status.expires)
                } else if (nowSec > 0) {
                    setRealLastOnline(account, nowSec)
                }
                if (shouldHideOwnOnline()) {
                    notifyOwnStatusChanged(account)
                }
            }
            is TLRPC.TL_userStatusOnline -> {
                val targetUntil = if (status.expires > nowSec) status.expires else if (nowSec > 0) nowSec + ONLINE_WINDOW_SEC else 0
                if (!shouldHideOwnOnline()) {
                    if (targetUntil > 0) {
                        setRealOnlineUntil(account, targetUntil)
                    }
                    if (nowSec > 0) {
                        setRealLastOnline(account, nowSec)
                    }
                } else {
                    val lastAction = lastOnlineActionSec[account] ?: 0
                    val currentUntil = getRealOnlineUntil(account)
                    val isAfterRealAction = (lastAction > 0 && nowSec > 0 && kotlin.math.abs(nowSec - lastAction) <= ONLINE_WINDOW_SEC) ||
                        (currentUntil > nowSec)
                    if (isAfterRealAction) {
                        if (targetUntil > 0) {
                            setRealOnlineUntil(account, targetUntil)
                        }
                        if (nowSec > 0) {
                            setRealLastOnline(account, nowSec)
                        }
                        notifyOwnStatusChanged(account)
                    } else if (status.expires > nowSec) {
                        // Remember server expiry in case an outgoing action response finishes right after this update.
                        pendingServerOnlineExpires[account] = status.expires
                    }
                }
            }
        }
    }

    @JvmStatic
    fun getRealLastOnline(account: Int): Int =
        if (BalgramConfig.isInitialized()) BalgramConfig.getInt(KEY_REAL_LAST_ONLINE_PREFIX + account, 0) else 0

    /**
     * Shows truthful own online status while Ghost Mode hides outgoing updateStatus(offline=false):
     * - While just reading/browsing with no server-visible action, shows the real last-seen time.
     * - After a real action that puts the account online on Telegram servers (send message/media,
     *   call, status update, etc.), shows "online" until offline=true is sent or server expires passes.
     * - Immediately records exact completion time into lastRealOnlineSec when going offline/expiring.
     */
    @JvmStatic
    fun overrideOwnOnlineStatus(
        account: Int,
        user: TLRPC.User?,
        isOnlineOut: BooleanArray?,
        madeShorter: BooleanArray?
    ): String? {
        if (!shouldHideOwnOnline() || user == null) return null
        if (!user.self && !UserObject.isUserSelf(user)) return null
        val nowSec = ConnectionsManager.getInstance(account).currentTime
        val untilSec = getRealOnlineUntil(account)
        if (untilSec > 0 && nowSec > 0) {
            if (untilSec > nowSec) {
                if (isOnlineOut != null && isOnlineOut.isNotEmpty()) {
                    isOnlineOut[0] = true
                }
                return LocaleController.getString(R.string.Online)
            } else {
                // Server online window expired: persist exact end time immediately.
                val savedPrev = getRealLastOnline(account)
                if (untilSec > savedPrev) {
                    setRealLastOnline(account, untilSec)
                }
                setRealOnlineUntil(account, 0)
                lastOnlineActionSec.remove(account)
            }
        }
        if (isOnlineOut != null && isOnlineOut.isNotEmpty()) {
            isOnlineOut[0] = false
        }
        val saved = getRealLastOnline(account)
        if (saved > 0) {
            return try {
                LocaleController.formatDateOnline(saved.toLong(), madeShorter)
            } catch (_: Throwable) {
                BalgramLocale.tr("не в сети", "offline")
            }
        }
        return BalgramLocale.tr("не в сети", "offline")
    }

    @JvmStatic
    fun shouldBlockRequest(req: TLObject?): Boolean {
        if (req == null || !isGhostActive()) return false

        // Don't send read receipts
        if (BalgramConfig.isAyuGhostDontReadMessages()) {
            if (req is TLRPC.TL_messages_readHistory ||
                req is TLRPC.TL_channels_readHistory ||
                req is TLRPC.TL_messages_readDiscussion ||
                req is TLRPC.TL_messages_readMessageContents ||
                req is TLRPC.TL_channels_readMessageContents ||
                req is TLRPC.TL_messages_readEncryptedHistory
            ) {
                if (consumeWhitelisted(req)) {
                    return false
                }
                return true
            }
        }

        // Don't send typing / recording status
        if (BalgramConfig.isAyuGhostDontSendTyping()) {
            if (req is TLRPC.TL_messages_setTyping ||
                req is TLRPC.TL_messages_setEncryptedTyping
            ) {
                return true
            }
        }

        // Don't send online status
        if (BalgramConfig.isAyuGhostDontSendOnline()) {
            if (req is TL_account.updateStatus) {
                // Block going online (offline == false), allow sending offline
                if (!req.offline) {
                    return true
                }
            }
        }

        // Don't send story views
        if (BalgramConfig.isAyuGhostDontReadStories()) {
            if (req is TL_stories.TL_stories_readStories) {
                return true
            }
        }

        return false
    }

    @JvmStatic
    fun shouldForceSilent(): Boolean {
        return BalgramConfig.isInitialized() &&
            BalgramConfig.isPrivacyEngineEnabled() &&
            BalgramConfig.isAyuGhostEnabled() &&
            BalgramConfig.isAyuGhostSendSilent()
    }

    @JvmStatic
    fun adjustScheduleDate(dialogId: Long, currentScheduleDate: Int, currentTime: Int): Int {
        if (currentScheduleDate != 0) return currentScheduleDate
        if (!BalgramConfig.isInitialized() ||
            !BalgramConfig.isPrivacyEngineEnabled() ||
            !BalgramConfig.isAyuGhostEnabled() ||
            !BalgramConfig.isAyuGhostSendScheduled()
        ) {
            return 0
        }
        // Telegram does not support scheduled messages in secret chats
        if (DialogObject.isEncryptedDialog(dialogId)) {
            return 0
        }
        return currentTime + 10
    }

    @JvmStatic
    fun markReadOnInteract(account: Int, dialogId: Long, maxId: Int) {
        if (!isGhostActive() || !BalgramConfig.isAyuGhostMarkReadOnInteract()) {
            return
        }
        if (dialogId == 0L || DialogObject.isEncryptedDialog(dialogId)) {
            return
        }
        try {
            val controller = MessagesController.getInstance(account)
            val peer = controller.getInputPeer(dialogId) ?: return
            val targetMaxId = if (maxId > 0) maxId else Int.MAX_VALUE
            val req: TLObject = if (DialogObject.isChatDialog(dialogId)) {
                val chat = controller.getChat(-dialogId)
                if (chat != null && (chat.megagroup || chat.broadcast)) {
                    TLRPC.TL_channels_readHistory().apply {
                        channel = controller.getInputChannel(-dialogId)
                        max_id = targetMaxId
                    }
                } else {
                    TLRPC.TL_messages_readHistory().apply {
                        this.peer = peer
                        max_id = targetMaxId
                    }
                }
            } else {
                TLRPC.TL_messages_readHistory().apply {
                    this.peer = peer
                    max_id = targetMaxId
                }
            }
            synchronized(whitelistedRequests) {
                whitelistedRequests.add(req)
            }
            ConnectionsManager.getInstance(account).sendRequest(req) { _, _ ->
                consumeWhitelisted(req)
            }
        } catch (_: Throwable) {
        }
    }

    @JvmStatic
    fun shouldAskBeforeStory(): Boolean {
        return isGhostActive() &&
            BalgramConfig.isAyuGhostAskBeforeStory() &&
            bypassStoryConfirm.get() != true
    }

    @JvmStatic
    fun showStoryConfirmDialog(context: Context, onConfirm: Runnable) {
        try {
            val builder = AlertDialog.Builder(context)
            builder.setTitle(BalgramLocale.tr("Режим призрака", "Ghost mode"))
            builder.setMessage(
                BalgramLocale.tr(
                    "Открыть историю? В режиме призрака просмотр не будет отправлен, если включено скрытие просмотров.",
                    "Open this story? In ghost mode, no view receipt is sent if hiding story views is enabled."
                )
            )
            builder.setPositiveButton(BalgramLocale.tr("Открыть", "Open")) { _, _ ->
                bypassStoryConfirm.set(true)
                try {
                    onConfirm.run()
                } finally {
                    bypassStoryConfirm.set(false)
                }
            }
            builder.setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            builder.show()
        } catch (_: Throwable) {
            onConfirm.run()
        }
    }
}
