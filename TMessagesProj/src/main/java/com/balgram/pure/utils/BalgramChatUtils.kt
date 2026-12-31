package com.balgram.pure.utils

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ChatObject
import org.telegram.messenger.DialogObject
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.messenger.support.LongSparseIntArray
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Cells.CheckBoxCell
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.BulletinFactory
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.Components.RadialProgressView
import org.telegram.ui.Components.TableView
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Core Stage 4 utility helpers for balGram Pure.
 * Handles >100 message selection/batching, action confirmations,
 * blocked bots filtering, ID & DC formatting, number rounding,
 * time with seconds, and Zalgo filtering.
 */
object BalgramChatUtils {

    const val STOCK_MAX_SELECTED_MESSAGES = 100
    const val EXTENDED_MAX_SELECTED_MESSAGES = 1000
    private const val MAX_COMBINING_PER_CHAR = 2

    // --- Item 17: Selection >100 messages ---

    @JvmStatic
    fun getMaxSelectedMessages(): Int {
        return if (BalgramConfig.isUnlimitedSelectionEnabled()) {
            EXTENDED_MAX_SELECTED_MESSAGES
        } else {
            STOCK_MAX_SELECTED_MESSAGES
        }
    }

    /**
     * Safely splits large deleteMessages requests (>100 IDs) into batches of 100
     * so Telegram API accepts them cleanly.
     * Returns true if the request was split and dispatched as batches.
     */
    @JvmStatic
    fun maybeSplitDeleteMessages(
        controller: MessagesController,
        messages: ArrayList<Int>?,
        randoms: ArrayList<Long>?,
        encryptedChat: TLRPC.EncryptedChat?,
        dialogId: Long,
        forAll: Boolean,
        mode: Int,
        cacheOnly: Boolean,
        taskId: Long,
        topicId: Int
    ): Boolean {
        if (messages == null || taskId != 0L || cacheOnly || messages.size <= STOCK_MAX_SELECTED_MESSAGES) {
            return false
        }
        var offset = 0
        while (offset < messages.size) {
            val end = (offset + STOCK_MAX_SELECTED_MESSAGES).coerceAtMost(messages.size)
            val batch = ArrayList<Int>(messages.subList(offset, end))
            val batchRandoms = if (randoms != null && randoms.size == messages.size) {
                ArrayList<Long>(randoms.subList(offset, end))
            } else {
                null
            }
            controller.deleteMessages(batch, batchRandoms, encryptedChat, dialogId, forAll, mode, false, 0L, null, topicId)
            offset = end
        }
        return true
    }

    // --- Item 18: Action confirmations ---

    @JvmStatic
    fun confirmCallIfNeeded(context: Context?, targetName: String?, isVideo: Boolean, onConfirm: Runnable) {
        if (context == null || !BalgramConfig.isConfirmCalls()) {
            onConfirm.run()
            return
        }
        val kind = if (isVideo) BalgramLocale.tr("видеозвонок", "video call") else BalgramLocale.tr("аудиозвонок", "voice call")
        val msg = if (!targetName.isNullOrBlank()) {
            BalgramLocale.trFmt("Начать %s с «%s»?", "Start a %s with “%s”?", kind, targetName)
        } else {
            BalgramLocale.trFmt("Начать %s?", "Start a %s?", kind)
        }
        showConfirmDialog(
            context = context,
            title = BalgramLocale.tr("Подтверждение звонка", "Confirm Call"),
            message = msg,
            positive = BalgramLocale.tr("Позвонить", "Call"),
            onConfirm = onConfirm
        )
    }

    @JvmStatic
    fun confirmStickerIfNeeded(context: Context?, onConfirm: Runnable) {
        if (context == null || !BalgramConfig.isConfirmSendStickers()) {
            onConfirm.run()
            return
        }
        showConfirmDialog(
            context = context,
            title = BalgramLocale.tr("Отправить стикер?", "Send sticker?"),
            message = BalgramLocale.tr("Подтвердите отправку выбранного стикера в этот чат.", "Confirm sending the selected sticker to this chat."),
            positive = BalgramLocale.tr("Отправить", "Send"),
            onConfirm = onConfirm
        )
    }

    @JvmStatic
    fun confirmGifIfNeeded(context: Context?, onConfirm: Runnable) {
        if (context == null || !BalgramConfig.isConfirmSendGifs()) {
            onConfirm.run()
            return
        }
        showConfirmDialog(
            context = context,
            title = BalgramLocale.tr("Отправить GIF?", "Send GIF?"),
            message = BalgramLocale.tr("Подтвердите отправку выбранной анимации в этот чат.", "Confirm sending the selected animation to this chat."),
            positive = BalgramLocale.tr("Отправить", "Send"),
            onConfirm = onConfirm
        )
    }

    @JvmStatic
    fun confirmVoiceVideoIfNeeded(context: Context?, isVideoNote: Boolean, onConfirm: Runnable) {
        if (context == null || !BalgramConfig.isConfirmSendVoiceVideo()) {
            onConfirm.run()
            return
        }
        val title = if (isVideoNote) {
            BalgramLocale.tr("Отправить видеосообщение?", "Send video message?")
        } else {
            BalgramLocale.tr("Отправить голосовое сообщение?", "Send voice message?")
        }
        showConfirmDialog(
            context = context,
            title = title,
            message = BalgramLocale.tr("Подтвердите отправку записи в этот чат.", "Confirm sending this recording to this chat."),
            positive = BalgramLocale.tr("Отправить", "Send"),
            onConfirm = onConfirm
        )
    }

    @JvmStatic
    fun confirmOpenLinkIfNeeded(context: Context?, url: String?, onConfirm: Runnable) {
        if (context == null || !BalgramConfig.isConfirmOpenLinks()) {
            onConfirm.run()
            return
        }
        val target = url?.take(120).orEmpty()
        showConfirmDialog(
            context = context,
            title = BalgramLocale.tr("Перейти по ссылке?", "Open link?"),
            message = if (target.isNotEmpty()) target else BalgramLocale.tr("Открыть внешнюю ссылку?", "Open external link?"),
            positive = BalgramLocale.tr("Открыть", "Open"),
            onConfirm = onConfirm
        )
    }

    private fun showConfirmDialog(
        context: Context,
        title: String,
        message: String,
        positive: String,
        onConfirm: Runnable
    ) {
        try {
            AlertDialog.Builder(context)
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton(positive) { _, _ -> onConfirm.run() }
                .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
                .show()
        } catch (_: Throwable) {
            onConfirm.run()
        }
    }

    // --- Item 19: Hide bots in blocked list ---

    @JvmStatic
    fun getVisibleBlockedPeerIds(
        controller: MessagesController,
        blockedPeers: LongSparseIntArray?
    ): ArrayList<Long> {
        val result = ArrayList<Long>()
        if (blockedPeers == null) return result
        val hideBots = BalgramConfig.isHideBotsInBlocked()
        for (i in 0 until blockedPeers.size()) {
            val peerId = blockedPeers.keyAt(i)
            if (hideBots && peerId > 0L) {
                val user = controller.getUser(peerId)
                if (user != null && user.bot) {
                    continue
                }
            }
            result.add(peerId)
        }
        return result
    }

    // --- Quick tweaks: ID & DC ---

    @JvmStatic
    fun getIdDcFormatted(
        userId: Long,
        chatId: Long,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): String? {
        val mode = BalgramConfig.getShowIdAndDcMode()
        if (mode == BalgramConfig.ID_DC_OFF) return null

        return if (userId != 0L) {
            userId.toString()
        } else if (chatId != 0L) {
            val absId = kotlin.math.abs(chatId)
            if (mode == BalgramConfig.ID_DC_TELEGRAM_API) {
                absId.toString()
            } else if (chat == null || chat.broadcast || chat.megagroup) {
                (-1000000000000L - absId).toString()
            } else {
                (-absId).toString()
            }
        } else {
            null
        }
    }

    @JvmStatic
    fun getIdDcSubtitle(
        userId: Long,
        chatId: Long,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): String {
        val dcId = when {
            userId != 0L -> {
                val photoDc = user?.photo?.dc_id ?: 0
                if (photoDc > 0) {
                    photoDc
                } else if (user != null && (user.self || org.telegram.messenger.UserObject.isUserSelf(user))) {
                    try {
                        org.telegram.tgnet.ConnectionsManager.getInstance(org.telegram.messenger.UserConfig.selectedAccount).currentDatacenterId
                    } catch (_: Throwable) {
                        0
                    }
                } else {
                    0
                }
            }
            chatId != 0L -> chat?.photo?.dc_id ?: 0
            else -> 0
        }
        return when (dcId) {
            1 -> "DC1, Miami, US"
            2 -> "DC2, Amsterdam, NL"
            3 -> "DC3, Miami, US"
            4 -> "DC4, Amsterdam, NL"
            5 -> "DC5, Singapore, SG"
            else -> if (dcId > 0) "DC$dcId" else "ID"
        }
    }

    @JvmStatic
    fun getIdDcLabel(): String = "ID"

    // --- Quick tweaks: Disable number rounding ---

    @JvmStatic
    fun formatWholeNumberIfDisabled(value: Int): String? {
        if (!BalgramConfig.isInitialized() || !BalgramConfig.isDisableNumberRounding()) return null
        return AndroidUtilities.formatCount(value)
    }

    // --- Quick tweaks: Format time with seconds ---

    @JvmStatic
    fun shouldFormatTimeWithSeconds(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isFormatTimeWithSeconds()

    // --- Quick tweaks: Zalgo filter ---

    @JvmStatic
    fun filterZalgo(text: String?): String? {
        if (text == null || !BalgramConfig.isZalgoFilterEnabled()) return text
        if (text.length < 3) return text

        var combiningCount = 0
        var sb: StringBuilder? = null
        val len = text.length
        for (i in 0 until len) {
            val c = text[i]
            val type = Character.getType(c)
            val isCombining = type == Character.NON_SPACING_MARK.toInt() ||
                type == Character.ENCLOSING_MARK.toInt() ||
                type == Character.COMBINING_SPACING_MARK.toInt()

            if (isCombining) {
                combiningCount++
                if (combiningCount > MAX_COMBINING_PER_CHAR) {
                    if (sb == null) {
                        sb = StringBuilder(len)
                        sb.append(text, 0, i)
                    }
                    continue
                }
            } else {
                combiningCount = 0
            }
            sb?.append(c)
        }
        return sb?.toString() ?: text
    }

    @JvmStatic
    fun filterZalgoCharSequence(cs: CharSequence?): CharSequence? {
        if (cs == null || !BalgramConfig.isZalgoFilterEnabled()) return cs
        return if (cs is String) filterZalgo(cs) else filterZalgo(cs.toString())
    }

    /**
     * Scrolls ChatActivity to the earliest existing message in the dialog (or topic root).
     */
    @JvmStatic
    fun scrollToFirstMessage(
        activity: ChatActivity,
        currentAccount: Int,
        dialogId: Long,
        threadMessageId: Long
    ) {
        if (threadMessageId > 0L) {
            activity.scrollToMessageId(threadMessageId.toInt(), 0, true, 0, true, 0)
            return
        }
        val req = TLRPC.TL_messages_getHistory().apply {
            peer = MessagesController.getInstance(currentAccount).getInputPeer(dialogId)
            offset_id = 1
            offset_date = 0
            add_offset = -2
            limit = 2
            max_id = 0
            min_id = 0
            hash = 0
        }
        ConnectionsManager.getInstance(currentAccount).sendRequest(req) { response, _ ->
            val msgs = (response as? TLRPC.messages_Messages)?.messages
            val firstId = msgs?.minByOrNull { it.id }?.id ?: 1
            AndroidUtilities.runOnUIThread {
                if (activity.parentActivity != null) {
                    activity.scrollToMessageId(firstId, 0, true, 0, true, 0)
                }
            }
        }
    }

    // --- Gift ID display row ---

    @JvmStatic
    fun addGiftIdRowIfEnabled(tableView: TableView?, giftId: Long, num: Int) {
        if (tableView == null || giftId == 0L || !BalgramConfig.isInitialized() || !BalgramConfig.isShowGiftId()) {
            return
        }
        val value = if (num > 0) {
            "#$num  ·  ID: $giftId"
        } else {
            giftId.toString()
        }
        val title = BalgramLocale.tr("Gift ID", "Gift ID")
        val row = tableView.addRow(title, value)
        row.setOnClickListener {
            try {
                AndroidUtilities.addToClipboard(giftId.toString())
                Toast.makeText(
                    tableView.context,
                    BalgramLocale.tr("ID подарка скопирован", "Gift ID copied"),
                    Toast.LENGTH_SHORT
                ).show()
            } catch (_: Throwable) {
            }
        }
    }

    // --- Bulk delete all own messages in chat/group/supergroup ---

    private const val DELETE_SEARCH_PAGE_SIZE = 100
    private const val DELETE_BATCH_SIZE = 100
    private const val DELETE_BATCH_DELAY_MS = 400L

    @JvmStatic
    fun canDeleteAllMyMessages(
        currentAccount: Int,
        dialogId: Long,
        currentChat: TLRPC.Chat?,
        currentUser: TLRPC.User?,
        isEncrypted: Boolean
    ): Boolean {
        if (dialogId == 0L || isEncrypted) return false
        if (currentUser != null) {
            if (UserObject.isUserSelf(currentUser) ||
                UserObject.isReplyUser(currentUser) ||
                UserObject.isDeleted(currentUser) ||
                currentUser.id == 777000L ||
                currentUser.id == 42777L ||
                currentUser.id == 333000L
            ) {
                return false
            }
            return true
        }
        if (currentChat != null) {
            if (ChatObject.isChannelAndNotMegaGroup(currentChat)) {
                return false
            }
            return !ChatObject.isLeftFromChat(currentChat) &&
                !ChatObject.isKickedFromChat(currentChat) &&
                !ChatObject.isNotInChat(currentChat)
        }
        return false
    }

    private fun parseFloodWaitSeconds(error: TLRPC.TL_error?): Int {
        val text = error?.text ?: return 0
        if (!text.startsWith("FLOOD_WAIT_")) return 0
        return text.removePrefix("FLOOD_WAIT_").toIntOrNull()?.coerceAtLeast(1) ?: 0
    }

    @JvmStatic
    fun confirmAndDeleteAllMyMessages(
        fragment: ChatActivity,
        currentAccount: Int,
        dialogId: Long,
        currentChat: TLRPC.Chat?,
        currentUser: TLRPC.User?
    ) {
        confirmAndDeleteAllMyMessages(fragment, currentAccount, dialogId, currentChat, currentUser, 0)
    }

    @JvmStatic
    fun confirmAndDeleteAllMyMessages(
        fragment: ChatActivity,
        currentAccount: Int,
        dialogId: Long,
        currentChat: TLRPC.Chat?,
        currentUser: TLRPC.User?,
        topicId: Int
    ) {
        val ctx = fragment.parentActivity ?: fragment.context ?: return
        val isPrivatePm = currentChat == null && currentUser != null && !currentUser.bot
        val isForumTopic = topicId > 0 && currentChat != null && ChatObject.isForum(currentChat)
        val revokeBoxRef = arrayOfNulls<CheckBoxCell>(1)

        val builder = AlertDialog.Builder(ctx)
        builder.setTitle(BalgramLocale.tr("Удалить все мои сообщения?", "Delete all my messages?"))

        val container = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
        }
        val msgView = TextView(ctx).apply {
            text = when {
                isForumTopic -> BalgramLocale.tr(
                    "Все ваши сообщения в этой теме будут найдены и удалены. Это действие необратимо.",
                    "All of your messages in this topic will be found and deleted. This action cannot be undone."
                )
                currentChat != null -> BalgramLocale.tr(
                    "Все ваши сообщения в этом чате будут найдены и удалены. Это действие необратимо.",
                    "All of your messages in this chat will be found and deleted. This action cannot be undone."
                )
                else -> BalgramLocale.tr(
                    "Все ваши сообщения в этой переписке будут найдены и удалены. Это действие необратимо.",
                    "All of your messages in this conversation will be found and deleted. This action cannot be undone."
                )
            }
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(6f), AndroidUtilities.dp(24f), AndroidUtilities.dp(if (isPrivatePm) 8f else 12f))
        }
        container.addView(msgView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        if (isPrivatePm) {
            val cb = CheckBoxCell(ctx, 1).apply {
                background = Theme.getSelectorDrawable(false)
                setText(
                    BalgramLocale.tr("Удалить также для собеседника", "Also delete for the other user"),
                    "",
                    true,
                    false
                )
                setPadding(AndroidUtilities.dp(12f), 0, AndroidUtilities.dp(12f), 0)
                setOnClickListener {
                    setChecked(!isChecked, true)
                }
            }
            revokeBoxRef[0] = cb
            container.addView(cb, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, Gravity.START))
        }

        builder.setView(container)
        builder.setPositiveButton(BalgramLocale.tr("Удалить", "Delete")) { _, _ ->
            val revokeForAll = if (isPrivatePm) (revokeBoxRef[0]?.isChecked ?: true) else false
            startDeleteAllMyMessages(fragment, ctx, currentAccount, dialogId, currentChat, revokeForAll, if (isForumTopic) topicId else 0)
        }
        builder.setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
        val dialog = builder.create()
        fragment.showDialog(dialog)
        val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        if (positiveBtn is TextView) {
            positiveBtn.setTextColor(Theme.getColor(Theme.key_text_RedBold))
        }
    }

    private fun startDeleteAllMyMessages(
        fragment: ChatActivity,
        ctx: Context,
        currentAccount: Int,
        dialogId: Long,
        currentChat: TLRPC.Chat?,
        revokeForAll: Boolean,
        forumTopicId: Int
    ) {
        val controller = MessagesController.getInstance(currentAccount)
        val connections = ConnectionsManager.getInstance(currentAccount)
        val selfId = UserConfig.getInstance(currentAccount).getClientUserId()
        val inputPeer = controller.getInputPeer(dialogId) ?: return
        val selfInputPeer = controller.getInputPeer(selfId) ?: return
        val isMegagroupOrChannel = currentChat != null && ChatObject.isChannel(currentChat)

        val cancelled = AtomicBoolean(false)
        val deletedTotal = AtomicInteger(0)
        val pendingRequestId = AtomicInteger(0)

        val progressRow = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(AndroidUtilities.dp(24f), AndroidUtilities.dp(10f), AndroidUtilities.dp(24f), AndroidUtilities.dp(14f))
        }
        val spinner = RadialProgressView(ctx).apply {
            setSize(AndroidUtilities.dp(28f))
            setProgressColor(Theme.getColor(Theme.key_dialog_inlineProgress))
        }
        progressRow.addView(spinner, LayoutHelper.createLinear(32, 32, Gravity.CENTER_VERTICAL, 0, 0, 14, 0))
        val progressTextView = TextView(ctx).apply {
            text = BalgramLocale.trFmt("Удалено: %d…", "Deleted: %d…", 0)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
        }
        progressRow.addView(progressTextView, LayoutHelper.createLinear(0, LayoutHelper.WRAP_CONTENT, 1f, Gravity.CENTER_VERTICAL))

        val progressDialog = AlertDialog.Builder(ctx)
            .setTitle(BalgramLocale.tr("Удаление сообщений", "Deleting messages"))
            .setView(progressRow)
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel")) { _, _ ->
                cancelled.set(true)
                val reqId = pendingRequestId.getAndSet(0)
                if (reqId != 0) connections.cancelRequest(reqId, true)
            }
            .create().apply {
                setCancelable(true)
                setCanceledOnTouchOutside(false)
                setOnCancelListener {
                    cancelled.set(true)
                    val reqId = pendingRequestId.getAndSet(0)
                    if (reqId != 0) connections.cancelRequest(reqId, true)
                }
            }
        progressDialog.show()

        fun finishFlow(wasCancelled: Boolean, errorMsg: String? = null) {
            AndroidUtilities.runOnUIThread {
                try {
                    if (progressDialog.isShowing) progressDialog.dismiss()
                } catch (_: Throwable) {
                }
                val total = deletedTotal.get()
                val text = when {
                    errorMsg != null -> errorMsg
                    wasCancelled -> BalgramLocale.trFmt("Отменено. Удалено: %d", "Cancelled. Deleted: %d", total)
                    total == 0 -> BalgramLocale.tr("Ваших сообщений не найдено", "No messages from you found")
                    else -> BalgramLocale.trFmt("Удалено сообщений: %d", "Deleted messages: %d", total)
                }
                try {
                    BulletinFactory.of(fragment).createSimpleBulletin(R.raw.ic_delete, text).show()
                } catch (_: Throwable) {
                    Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
                }
            }
        }

        fun updateProgressText(text: String) {
            AndroidUtilities.runOnUIThread {
                if (!cancelled.get() && progressDialog.isShowing) {
                    progressTextView.text = text
                }
            }
        }

        lateinit var fetchNextPage: (Int) -> Unit

        fun deleteBatches(ids: ArrayList<Int>, index: Int, nextOffsetId: Int, hasMore: Boolean) {
            if (cancelled.get()) {
                finishFlow(true)
                return
            }
            if (index >= ids.size) {
                if (hasMore && nextOffsetId > 0) {
                    AndroidUtilities.runOnUIThread({
                        if (!cancelled.get()) fetchNextPage(nextOffsetId) else finishFlow(true)
                    }, DELETE_BATCH_DELAY_MS)
                } else {
                    finishFlow(false)
                }
                return
            }
            val end = (index + DELETE_BATCH_SIZE).coerceAtMost(ids.size)
            val batch = ArrayList<Int>(ids.subList(index, end))
            val req: org.telegram.tgnet.TLObject = if (isMegagroupOrChannel) {
                val chat = currentChat ?: return
                TLRPC.TL_channels_deleteMessages().apply {
                    channel = controller.getInputChannel(chat.id)
                    id = batch
                }
            } else {
                TLRPC.TL_messages_deleteMessages().apply {
                    revoke = revokeForAll
                    flags = if (revokeForAll) 1 else 0
                    id = batch
                }
            }
            val reqId = connections.sendRequest(req) { _, err ->
                pendingRequestId.set(0)
                if (cancelled.get()) {
                    finishFlow(true)
                    return@sendRequest
                }
                val floodSec = parseFloodWaitSeconds(err)
                if (floodSec > 0) {
                    updateProgressText(
                        BalgramLocale.trFmt(
                            "Лимит запросов. Пауза %d сек. (удалено: %d)",
                            "Rate limited. Waiting %ds (deleted: %d)",
                            floodSec,
                            deletedTotal.get()
                        )
                    )
                    AndroidUtilities.runOnUIThread({
                        deleteBatches(ids, index, nextOffsetId, hasMore)
                    }, (floodSec + 1L) * 1000L)
                    return@sendRequest
                }
                if (err == null) {
                    val nowTotal = deletedTotal.addAndGet(batch.size)
                    updateProgressText(BalgramLocale.trFmt("Удалено: %d…", "Deleted: %d…", nowTotal))
                }
                AndroidUtilities.runOnUIThread({
                    deleteBatches(ids, end, nextOffsetId, hasMore)
                }, DELETE_BATCH_DELAY_MS)
            }
            pendingRequestId.set(reqId)
        }

        fetchNextPage = { offsetId ->
            if (cancelled.get()) {
                finishFlow(true)
            } else {
                val searchReq = TLRPC.TL_messages_search().apply {
                    peer = inputPeer
                    from_id = selfInputPeer
                    flags = flags or 1
                    if (forumTopicId > 0) {
                        top_msg_id = forumTopicId
                        flags = flags or 2
                    }
                    q = ""
                    filter = TLRPC.TL_inputMessagesFilterEmpty()
                    offset_id = offsetId
                    limit = DELETE_SEARCH_PAGE_SIZE
                }
                val reqId = connections.sendRequest(searchReq) { response, err ->
                    pendingRequestId.set(0)
                    if (cancelled.get()) {
                        finishFlow(true)
                        return@sendRequest
                    }
                    val floodSec = parseFloodWaitSeconds(err)
                    if (floodSec > 0) {
                        updateProgressText(
                            BalgramLocale.trFmt(
                                "Лимит запросов. Пауза %d сек. (удалено: %d)",
                                "Rate limited. Waiting %ds (deleted: %d)",
                                floodSec,
                                deletedTotal.get()
                            )
                        )
                        AndroidUtilities.runOnUIThread({
                            if (!cancelled.get()) fetchNextPage(offsetId) else finishFlow(true)
                        }, (floodSec + 1L) * 1000L)
                        return@sendRequest
                    }
                    if (err != null) {
                        finishFlow(false, BalgramLocale.trFmt("Ошибка поиска: %s", "Search error: %s", err.text ?: "unknown"))
                        return@sendRequest
                    }
                    val msgs = (response as? TLRPC.messages_Messages)?.messages
                    if (msgs.isNullOrEmpty()) {
                        finishFlow(false)
                        return@sendRequest
                    }
                    val toDelete = ArrayList<Int>(msgs.size)
                    var minId = Int.MAX_VALUE
                    for (m in msgs) {
                        if (m.id in 1 until minId) {
                            minId = m.id
                        }
                        if (m.id > 0 && (m.out || DialogObject.getPeerDialogId(m.from_id) == selfId)) {
                            toDelete.add(m.id)
                        }
                    }
                    val validMinId = if (minId == Int.MAX_VALUE) 0 else minId
                    val hasMore = msgs.size >= DELETE_SEARCH_PAGE_SIZE && validMinId > 0 && (offsetId == 0 || validMinId < offsetId)
                    if (toDelete.isEmpty()) {
                        if (hasMore) {
                            AndroidUtilities.runOnUIThread({
                                if (!cancelled.get()) fetchNextPage(validMinId) else finishFlow(true)
                            }, DELETE_BATCH_DELAY_MS)
                        } else {
                            finishFlow(false)
                        }
                    } else {
                        deleteBatches(toDelete, 0, validMinId, hasMore)
                    }
                }
                pendingRequestId.set(reqId)
            }
        }

        fetchNextPage(0)
    }

    // --- Offer to delete message when text is cleared during editing ---

    @JvmStatic
    fun confirmDeleteOnEmptyEdit(
        parentFragment: ChatActivity?,
        editingMsg: MessageObject?,
        onCleared: Runnable
    ): Boolean {
        if (parentFragment == null || editingMsg == null || editingMsg.id <= 0) return false
        val ctx = parentFragment.parentActivity ?: parentFragment.context ?: return false
        val media = editingMsg.messageOwner?.media
        val isPlainText = media == null ||
            media is TLRPC.TL_messageMediaEmpty ||
            media is TLRPC.TL_messageMediaWebPage
        if (!isPlainText) return false

        val account = parentFragment.currentAccount
        val dialogId = editingMsg.dialogId
        val msgId = editingMsg.id
        val encryptedChat = parentFragment.currentEncryptedChat
        val topicId = parentFragment.topicId.toInt()

        val dialog = AlertDialog.Builder(ctx)
            .setTitle(BalgramLocale.tr("Удалить это сообщение?", "Delete this message?"))
            .setMessage(
                BalgramLocale.tr(
                    "Текст сообщения пуст. Удалить его вместо сохранения?",
                    "The message text is empty. Delete it instead of saving?"
                )
            )
            .setPositiveButton(BalgramLocale.tr("Удалить", "Delete")) { _, _ ->
                val ids = ArrayList<Int>(1).apply { add(msgId) }
                MessagesController.getInstance(account).deleteMessages(
                    ids, null, encryptedChat, dialogId, true, 0, false, 0L, null, topicId
                )
                onCleared.run()
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .create()
        parentFragment.showDialog(dialog)
        val positiveBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        if (positiveBtn is TextView) {
            positiveBtn.setTextColor(Theme.getColor(Theme.key_text_RedBold))
        }
        return true
    }

    // --- Save to Saved Messages without author (drop_author = true) ---

    @JvmStatic
    fun saveToSavedMessagesNoAuthor(
        fragment: BaseFragment?,
        currentAccount: Int,
        selectedObject: MessageObject?,
        selectedGroup: MessageObject.GroupedMessages?
    ): Boolean {
        if (selectedObject == null || selectedObject.isSponsored || selectedObject.isSecretMedia) return false
        val ctx = fragment?.parentActivity ?: fragment?.context ?: return false
        if (selectedObject.messageOwner?.noforwards == true) {
            Toast.makeText(
                ctx,
                BalgramLocale.tr("Пересылка этого сообщения запрещена", "Forwarding this message is restricted"),
                Toast.LENGTH_SHORT
            ).show()
            return false
        }
        val selfId = UserConfig.getInstance(currentAccount).getClientUserId()
        val list = ArrayList<MessageObject>()
        if (selectedGroup != null && selectedGroup.messages.isNotEmpty()) {
            list.addAll(selectedGroup.messages)
        } else {
            list.add(selectedObject)
        }
        SendMessagesHelper.getInstance(currentAccount).sendMessage(
            list,
            selfId,
            true,   // forwardFromMyName -> req.drop_author = true
            false,
            true,
            0,
            0L
        )
        val msg = BalgramLocale.tr(
            "Сохранено в Избранное без автора",
            "Saved to Saved Messages without author"
        )
        try {
            if (fragment != null && fragment.fragmentView != null) {
                BulletinFactory.of(fragment).createSimpleBulletin(R.raw.saved_messages, msg).show()
            } else {
                Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
            }
        } catch (_: Throwable) {
            Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()
        }
        return true
    }
}
