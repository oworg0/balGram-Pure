package com.balgram.pure.data.ayu

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.DynamicDrawableSpan
import android.text.style.ForegroundColorSpan
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.security.BalgramRedactor
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ChatObject
import org.telegram.messenger.DialogObject
import org.telegram.messenger.FileLog
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.NativeByteBuffer
import org.telegram.tgnet.TLRPC
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

/**
 * Central coordinator for AyuGram data interception, formatting, activity tracking,
 * noforwards bypass, phone masking, and bot account switching.
 */
object AyuMessageManager {
    private val PATH_REGEX = Regex("""(?:/[^\s:;,)'"]+)+|a\d+_d-?\d+_m\d+(?:\.\w+)?""")

    private fun logError(label: String, t: Throwable) {
        val safeMsg = BalgramRedactor.redactExceptionText(t.message).replace(PATH_REGEX, "[PATH]")
        FileLog.e("$label: ${t.javaClass.simpleName}: $safeMsg")
    }

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "BalgramAyuIO").apply { isDaemon = true }
    }

    @Volatile
    private var appContext: Context? = null

    // Lock-free cache: key = "account:dialogId:msgId"
    private val deletedKeysCache = ConcurrentHashMap<String, Boolean>()
    private val preloadedDialogs = ConcurrentHashMap<String, Boolean>()
    // Short-lived markers for explicit owner-initiated deletions so we never re-save/resurrect them
    private val userDeletingKeys = ConcurrentHashMap<String, Long>()
    private const val USER_DELETING_TTL_MS = 30_000L

    // Short-lived markers for owner-initiated dialog deletions (key = "account:dialogId" -> timestamp ms)
    private val locallyDeletingDialogIds = ConcurrentHashMap<String, Long>()
    // Preserved dialogs deleted by peer (key = "account:dialogId" -> true)
    private val preservedDeletedDialogs = ConcurrentHashMap<String, Boolean>()
    private val preservedDialogsLoaded = ConcurrentHashMap<Int, Boolean>()

    // Last-seen in-memory cache: key = "account:userId" -> unix seconds
    private val lastSeenCache = ConcurrentHashMap<String, Int>()

    // Track last saved read-outbox maxId per dialog to avoid redundant writes
    private val lastOutboxReadMax = ConcurrentHashMap<String, Int>()

    @JvmStatic
    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (BalgramConfig.isInitialized() && BalgramConfig.isPrivacySubsystemDisabled()) {
            return
        }
        AyuMediaManager.init(ctx)
        // Warm up DB helper asynchronously
        ioExecutor.execute {
            try {
                if (!BalgramConfig.isInitialized() || !BalgramConfig.isPrivacySubsystemDisabled()) {
                    AyuDatabaseHelper.getInstance(ctx).readableDatabase
                    pruneExpiredHistoryIfDue(ctx, force = false)
                }
            } catch (t: Throwable) {
                logError("AyuMessageManager DB warmup failed", t)
            }
        }
    }

    private fun db(): AyuDatabaseHelper? {
        if (BalgramConfig.isInitialized() && BalgramConfig.isPrivacySubsystemDisabled()) return null
        return appContext?.let { AyuDatabaseHelper.getInstance(it) }
    }

    private fun msgKey(account: Int, dialogId: Long, msgId: Int): String = "$account:$dialogId:$msgId"
    private fun dialogKey(account: Int, dialogId: Long): String = "$account:$dialogId"
    private fun userKey(account: Int, userId: Long): String = "$account:$userId"

    private fun isEngineEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isPrivacyEngineEnabled()

    // --- Preserved peer-deleted dialogs ---

    private fun ensurePreservedDialogsLoaded(account: Int) {
        if (preservedDialogsLoaded.putIfAbsent(account, true) != null) return
        val database = db() ?: return
        ioExecutor.execute {
            try {
                val rows = database.getPreservedDialogsForAccount(account)
                for (row in rows) {
                    if (row.isDeletedByPeer) {
                        preservedDeletedDialogs[dialogKey(account, row.dialogId)] = true
                    }
                }
            } catch (t: Throwable) {
                logError("AyuMessageManager load preserved dialogs failed", t)
            }
        }
    }

    @JvmStatic
    fun getDeletedByPeerLabel(): String =
        BalgramLocale.tr("Чат удалён собеседником", "Chat deleted by peer")

    @JvmStatic
    fun isDialogDeletedByPeer(account: Int, dialogId: Long): Boolean {
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted() || !DialogObject.isUserDialog(dialogId)) {
            return false
        }
        ensurePreservedDialogsLoaded(account)
        return preservedDeletedDialogs[dialogKey(account, dialogId)] == true
    }

    @JvmStatic
    fun isLocallyDeletingDialog(account: Int, dialogId: Long): Boolean {
        if (dialogId <= 0L) return false
        val k = dialogKey(account, dialogId)
        val ts = locallyDeletingDialogIds[k] ?: return false
        if (System.currentTimeMillis() - ts > USER_DELETING_TTL_MS) {
            locallyDeletingDialogIds.remove(k)
            return false
        }
        return true
    }

    /**
     * Marks a dialog deletion as initiated locally by the owner so we never preserve it
     * as a peer-deleted dialog and cleanly remove any previous preserved record.
     */
    @JvmStatic
    fun markLocalDialogDeleting(account: Int, dialogId: Long) {
        if (dialogId <= 0L) return
        val k = dialogKey(account, dialogId)
        locallyDeletingDialogIds[k] = System.currentTimeMillis()
        preservedDeletedDialogs.remove(k)
        val database = db() ?: return
        ioExecutor.execute {
            try {
                database.removePreservedDialog(account, dialogId)
            } catch (t: Throwable) {
                logError("AyuMessageManager markLocalDialogDeleting error", t)
            }
        }
    }

    /**
     * Called when the owner sends a new message in a dialog.
     * Clears the "Chat deleted by peer" marker while keeping old deleted messages intact.
     */
    @JvmStatic
    fun onNewMessageSentInDialog(account: Int, dialogId: Long) {
        if (dialogId <= 0L) return
        val k = dialogKey(account, dialogId)
        if (preservedDeletedDialogs.remove(k) != true) return
        val database = db() ?: return
        ioExecutor.execute {
            try {
                database.removePreservedDialog(account, dialogId)
            } catch (t: Throwable) {
                logError("AyuMessageManager onNewMessageSentInDialog error", t)
            }
        }
    }

    /**
     * Formats the dialog preview text in DialogCell when the peer deleted the chat.
     */
    @JvmStatic
    fun formatDialogPreviewIfDeletedByPeer(
        account: Int,
        dialogId: Long,
        original: CharSequence?
    ): CharSequence? {
        if (!isDialogDeletedByPeer(account, dialogId)) return original
        val label = getDeletedByPeerLabel()
        val sb = SpannableStringBuilder(label)
        sb.setSpan(ForegroundColorSpan(0xFFE53935.toInt()), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        if (!original.isNullOrBlank()) {
            val origStr = original.toString()
            if (!origStr.contains(label)) {
                sb.append(" · ").append(original)
            }
        }
        return sb
    }

    private fun markPreservedDialogSync(
        account: Int,
        dialogId: Long,
        lastMsgId: Int,
        lastMsgDate: Int
    ) {
        if (dialogId <= 0L || !isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) return
        if (isLocallyDeletingDialog(account, dialogId)) return
        val database = db() ?: return
        val user = try {
            MessagesController.getInstance(account).getUser(dialogId)
        } catch (_: Throwable) {
            null
        }
        val peerName = user?.let {
            listOfNotNull(it.first_name, it.last_name).joinToString(" ").trim()
        }.orEmpty()
        val peerUsername = user?.username.orEmpty()
        preservedDeletedDialogs[dialogKey(account, dialogId)] = true
        preservedDialogsLoaded[account] = true
        database.upsertPreservedDialog(
            account = account,
            dialogId = dialogId,
            peerName = peerName,
            peerUsername = peerUsername,
            lastMessageId = lastMsgId,
            lastMessageDate = lastMsgDate,
            deletedAt = System.currentTimeMillis() / 1000L,
            isDeletedByPeer = true
        )
    }

    /**
     * Called on storageQueue right after MessagesStorage deletes messages from messages_v2.
     * Detects private dialogs that were emptied by the peer (not locally by the owner)
     * and preserves them in preserved_deleted_dialogs.
     */
    @JvmStatic
    fun checkDialogsEmptiedByPeerSync(
        account: Int,
        sqliteDb: org.telegram.SQLite.SQLiteDatabase?,
        deletedMessages: List<TLRPC.Message>?
    ) {
        if (sqliteDb == null || deletedMessages.isNullOrEmpty() || !isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) {
            return
        }
        val checked = HashSet<Long>()
        for (m in deletedMessages) {
            val did = MessageObject.getDialogId(m)
            if (did <= 0L || !checked.add(did)) continue
            if (isLocallyDeletingDialog(account, did)) continue
            if (!shouldSaveDeleted(account, did, m)) continue
            var cursor: org.telegram.SQLite.SQLiteCursor? = null
            try {
                // TODO(13.5.0, needs-device-verify): Confirm `messages_v2` table and `uid` column unchanged in upstream 13.5.0 DB schema.
                cursor = sqliteDb.queryFinalized("SELECT COUNT(*) FROM messages_v2 WHERE uid = $did")
                val remaining = if (cursor.next()) cursor.intValue(0) else 0
                if (remaining == 0) {
                    val latest = db()?.getLatestDeletedMessageForDialog(account, did)
                    val lastId = latest?.msgId ?: m.id
                    val lastDate = latest?.originalDate ?: m.date
                    markPreservedDialogSync(account, did, lastId, lastDate)
                }
            } catch (t: Throwable) {
                logError("AyuMessageManager checkDialogsEmptiedByPeerSync error", t)
            } finally {
                cursor?.dispose()
            }
        }
    }

    /**
     * Called from MessagesController.processLoadedDialogs (stageQueue).
     * 1. On full server sync of folder 0, detects private dialogs that disappeared on server
     *    while having saved deleted messages locally and marks them as preserved.
     * 2. Injects preserved dialogs back into dialogs_dict / dialogMessage so they stay visible
     *    in DialogsActivity at their original position by date.
     */
    @JvmStatic
    fun syncAndInjectPreservedDialogs(
        account: Int,
        folderId: Int,
        isCacheLoad: Boolean,
        isFirstPage: Boolean,
        dialogsEndReachedForPage: Boolean,
        serverDialogs: List<TLRPC.Dialog>?,
        dialogsDict: androidx.collection.LongSparseArray<TLRPC.Dialog>,
        dialogMessage: androidx.collection.LongSparseArray<ArrayList<MessageObject>>
    ) {
        if (folderId != 0 || !isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) return
        val database = db() ?: return
        try {
            // 1. Detect dialogs that disappeared on server sync
            if (!isCacheLoad && isFirstPage && serverDialogs != null) {
                val serverIds = HashSet<Long>(serverDialogs.size * 2)
                var oldestServerDate = Int.MAX_VALUE
                for (d in serverDialogs) {
                    serverIds.add(d.id)
                    if (d.last_message_date in 1 until oldestServerDate) {
                        oldestServerDate = d.last_message_date
                    }
                }
                val savedPrivateIds = database.getPrivateDialogIdsWithDeletedMessages(account)
                for (did in savedPrivateIds) {
                    if (serverIds.contains(did)) continue
                    if (isLocallyDeletingDialog(account, did)) continue
                    val latest = database.getLatestDeletedMessageForDialog(account, did) ?: continue
                    val inWindow = dialogsEndReachedForPage ||
                        oldestServerDate == Int.MAX_VALUE ||
                        latest.originalDate >= oldestServerDate
                    if (inWindow) {
                        markPreservedDialogSync(account, did, latest.msgId, latest.originalDate)
                    }
                }
            }

            // 2. Inject all preserved dialogs into dialogsDict if missing
            val preservedList = database.getPreservedDialogsForAccount(account)
            if (preservedList.isEmpty()) return
            preservedDialogsLoaded[account] = true
            val controller = MessagesController.getInstance(account)
            val selfId = try {
                UserConfig.getInstance(account).clientUserId
            } catch (_: Throwable) {
                0L
            }
            for (rec in preservedList) {
                if (!rec.isDeletedByPeer || isLocallyDeletingDialog(account, rec.dialogId)) continue
                preservedDeletedDialogs[dialogKey(account, rec.dialogId)] = true
                if (dialogsDict.indexOfKey(rec.dialogId) >= 0) continue

                val latest = database.getLatestDeletedMessageForDialog(account, rec.dialogId)
                val topMsgId = latest?.msgId ?: rec.lastMessageId
                val lastDate = if (latest != null && latest.originalDate > 0) latest.originalDate else rec.lastMessageDate

                val synthetic = TLRPC.TL_dialog().apply {
                    id = rec.dialogId
                    peer = TLRPC.TL_peerUser().apply { user_id = rec.dialogId }
                    top_message = topMsgId
                    last_message_date = lastDate
                    folder_id = 0
                    notify_settings = TLRPC.TL_peerNotifySettings()
                }
                DialogObject.initDialog(synthetic)
                dialogsDict.put(rec.dialogId, synthetic)

                if (latest != null && dialogMessage.indexOfKey(rec.dialogId) < 0) {
                    val resolvedPath = latest.mediaPath.takeIf { it.isNotEmpty() && File(it).exists() }
                        ?: AyuMediaManager.findCachedMediaFile(account, rec.dialogId, latest.msgId)?.absolutePath.orEmpty()
                    val msg = deserializeDeletedMessage(account, latest, rec.dialogId, selfId, resolvedPath)
                    if (msg != null) {
                        val msgObj = MessageObject(account, msg, controller.users, controller.chats, false, false).apply {
                            deleted = true
                        }
                        val list = ArrayList<MessageObject>(1)
                        list.add(msgObj)
                        dialogMessage.put(rec.dialogId, list)
                    }
                }
            }
        } catch (t: Throwable) {
            logError("AyuMessageManager syncAndInjectPreservedDialogs error", t)
        }
    }

    // --- Preload / lookup deleted status ---

    @JvmStatic
    fun preloadDialogDeleted(account: Int, dialogId: Long) {
        if (!isEngineEnabled()) return
        val dk = dialogKey(account, dialogId)
        if (preloadedDialogs.putIfAbsent(dk, true) != null) return
        val database = db() ?: return
        ioExecutor.execute {
            val ids = database.getDeletedMessageIdsForDialog(account, dialogId)
            ids.forEach { mid ->
                deletedKeysCache[msgKey(account, dialogId, mid)] = true
            }
        }
    }

    @JvmStatic
    fun isMessageDeleted(msgObj: MessageObject?): Boolean {
        if (!isEngineEnabled()) return false
        if (msgObj == null || msgObj.messageOwner == null) return false
        if (msgObj.deleted) return true
        return isMessageDeleted(msgObj.currentAccount, msgObj.dialogId, msgObj.id)
    }

    @JvmStatic
    fun isMessageDeleted(account: Int, dialogId: Long, msgId: Int): Boolean {
        if (!isEngineEnabled() || msgId <= 0) return false
        return deletedKeysCache[msgKey(account, dialogId, msgId)] == true
    }

    @JvmStatic
    fun markDeletedInMemory(account: Int, dialogId: Long, msgId: Int) {
        if (msgId > 0) {
            deletedKeysCache[msgKey(account, dialogId, msgId)] = true
        }
    }

    @JvmStatic
    fun isUserDeleting(account: Int, dialogId: Long, msgId: Int): Boolean {
        if (msgId <= 0) return false
        val k = msgKey(account, dialogId, msgId)
        val ts = userDeletingKeys[k] ?: userDeletingKeys[msgKey(account, 0L, msgId)] ?: return false
        if (System.currentTimeMillis() - ts > USER_DELETING_TTL_MS) {
            userDeletingKeys.remove(k)
            return false
        }
        return true
    }

    /**
     * Called when the device owner explicitly deletes messages (e.g. selects saved deleted
     * messages and presses Delete). Permanently removes them from balgram_ayu.db, clears
     * cached media copies, and prevents deletion hooks from re-saving or keeping them in chat.
     */
    @JvmStatic
    fun onUserDeletedMessages(account: Int, dialogId: Long, msgIds: Collection<Int>?) {
        if (msgIds.isNullOrEmpty()) return
        val now = System.currentTimeMillis()
        val cleanIds = ArrayList<Int>(msgIds.size)
        for (mid in msgIds) {
            if (mid <= 0) continue
            cleanIds.add(mid)
            val k = msgKey(account, dialogId, mid)
            userDeletingKeys[k] = now
            deletedKeysCache.remove(k)
            if (dialogId != 0L) {
                userDeletingKeys[msgKey(account, 0L, mid)] = now
            } else {
                val suffix = ":$mid"
                val matchingKeys = deletedKeysCache.keys.filter { it.startsWith("$account:") && it.endsWith(suffix) }
                for (mk in matchingKeys) deletedKeysCache.remove(mk)
            }
        }
        if (cleanIds.isEmpty()) return
        val database = db()
        ioExecutor.execute {
            try {
                database?.deleteDeletedMessages(account, dialogId, cleanIds)
                AyuMediaManager.deleteCachedMediaForMessages(account, dialogId, cleanIds)
            } catch (t: Throwable) {
                logError("AyuMessageManager onUserDeletedMessages error", t)
            }
        }
    }

    // --- Exception & filter logic ---

    private fun matchesExceptionRule(dialogId: Long, mode: Int, exceptions: Set<Long>): Boolean {
        val inList = exceptions.contains(dialogId)
        return if (mode == BalgramConfig.AYU_MODE_INCLUDE) {
            inList
        } else {
            !inList
        }
    }

    private fun isArchivedDialog(account: Int, dialogId: Long): Boolean {
        return try {
            val dialog = MessagesController.getInstance(account).getDialog(dialogId)
            dialog != null && dialog.folder_id == 1
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun shouldSaveDeleted(account: Int, dialogId: Long, message: TLRPC.Message?): Boolean {
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) return false
        if (dialogId == 0L || message == null || message.id <= 0) return false
        if (isUserDeleting(account, dialogId, message.id)) return false
        if (!BalgramConfig.isAyuSaveInArchived() && isArchivedDialog(account, dialogId)) return false
        if (!matchesExceptionRule(dialogId, BalgramConfig.getAyuDeletedExcludeMode(), BalgramConfig.getAyuDeletedExceptions())) {
            return false
        }

        val controller = MessagesController.getInstance(account)
        val fromId = DialogObject.getPeerDialogId(message.from_id)

        // Check if message sender is a bot
        val senderIsBot = if (fromId > 0) {
            controller.getUser(fromId)?.bot == true
        } else {
            false
        }

        if (DialogObject.isUserDialog(dialogId)) {
            val peerUser = controller.getUser(dialogId)
            if (peerUser?.bot == true) {
                return BalgramConfig.isAyuSaveDeletedBotChats()
            }
            if (senderIsBot && !BalgramConfig.isAyuSaveDeletedBotMessages()) {
                return false
            }
            return BalgramConfig.isAyuSaveDeletedPrivate()
        }

        if (DialogObject.isChatDialog(dialogId)) {
            val chat = controller.getChat(-dialogId)
            if (senderIsBot && !BalgramConfig.isAyuSaveDeletedBotMessages()) {
                return false
            }
            val isChannel = chat != null && ChatObject.isChannelAndNotMegaGroup(chat)
            return if (isChannel) {
                BalgramConfig.isAyuSaveDeletedChannels()
            } else {
                BalgramConfig.isAyuSaveDeletedGroups()
            }
        }

        // Secret chats
        return BalgramConfig.isAyuSaveDeletedPrivate()
    }

    @JvmStatic
    fun shouldSaveEdited(account: Int, dialogId: Long): Boolean {
        return shouldSaveEdited(account, dialogId, null)
    }

    @JvmStatic
    fun shouldSaveEdited(account: Int, dialogId: Long, message: TLRPC.Message?): Boolean {
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveEdited()) return false
        if (dialogId == 0L) return false
        if (!BalgramConfig.isAyuSaveInArchived() && isArchivedDialog(account, dialogId)) return false
        if (!matchesExceptionRule(dialogId, BalgramConfig.getAyuEditedExcludeMode(), BalgramConfig.getAyuEditedExceptions())) {
            return false
        }

        val controller = MessagesController.getInstance(account)
        val fromId = message?.let { DialogObject.getPeerDialogId(it.from_id) } ?: 0L
        val senderIsBot = if (fromId > 0) {
            controller.getUser(fromId)?.bot == true
        } else {
            false
        }

        if (DialogObject.isUserDialog(dialogId)) {
            val peerUser = controller.getUser(dialogId)
            if (peerUser?.bot == true) {
                return BalgramConfig.isAyuSaveEditedBotChats()
            }
            if (senderIsBot && !BalgramConfig.isAyuSaveEditedBotMessages()) {
                return false
            }
            return BalgramConfig.isAyuSaveEditedPrivate()
        }

        if (DialogObject.isChatDialog(dialogId)) {
            val chat = controller.getChat(-dialogId)
            if (senderIsBot && !BalgramConfig.isAyuSaveEditedBotMessages()) {
                return false
            }
            val isChannel = chat != null && ChatObject.isChannelAndNotMegaGroup(chat)
            return if (isChannel) {
                BalgramConfig.isAyuSaveEditedChannels()
            } else {
                BalgramConfig.isAyuSaveEditedGroups()
            }
        }

        return BalgramConfig.isAyuSaveEditedPrivate()
    }

    @JvmStatic
    fun shouldSaveMedia(account: Int, dialogId: Long): Boolean {
        if (!isEngineEnabled()) return false
        if (DialogObject.isUserDialog(dialogId) || DialogObject.isEncryptedDialog(dialogId)) {
            return BalgramConfig.isAyuSaveMediaPrivate()
        }
        if (DialogObject.isChatDialog(dialogId)) {
            val chat = MessagesController.getInstance(account).getChat(-dialogId) ?: return false
            val isPublic = ChatObject.isPublic(chat)
            val isChannel = ChatObject.isChannelAndNotMegaGroup(chat)
            return if (isChannel) {
                if (isPublic) BalgramConfig.isAyuSaveMediaPublicChannels() else BalgramConfig.isAyuSaveMediaPrivateChannels()
            } else {
                if (isPublic) BalgramConfig.isAyuSaveMediaPublicGroups() else BalgramConfig.isAyuSaveMediaPrivateGroups()
            }
        }
        return false
    }

    // --- Interception hooks ---

    /**
     * Synchronous variant meant to run on MessagesStorage's background storageQueue right
     * BEFORE Telegram invokes FileLoader.deleteFiles(...), eliminating the race where media
     * files get deleted before AyuMediaManager can copy them into filesDir/ayu_media/.
     */
    @JvmStatic
    fun onMessagesDeletingSync(account: Int, dialogId: Long, messages: List<TLRPC.Message>?) {
        persistDeletingMessages(account, dialogId, messages)
    }

    @JvmStatic
    fun onMessagesDeleting(account: Int, dialogId: Long, messages: List<TLRPC.Message>?) {
        if (messages.isNullOrEmpty() || !isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) {
            return
        }
        val copy = ArrayList<TLRPC.Message>(messages.size)
        for (m in messages) {
            if (m.id > 0) {
                val effectiveDialogId = if (dialogId != 0L) dialogId else MessageObject.getDialogId(m)
                if (shouldSaveDeleted(account, effectiveDialogId, m)) {
                    markDeletedInMemory(account, effectiveDialogId, m.id)
                    // Copy local media synchronously if already on disk to avoid racing with deleteFiles
                    if (m.media != null && shouldSaveMedia(account, effectiveDialogId)) {
                        try {
                            AyuMediaManager.cacheMessageMedia(account, effectiveDialogId, m)
                        } catch (_: Throwable) {
                        }
                    }
                    copy.add(m)
                }
            }
        }
        if (copy.isEmpty()) return
        ioExecutor.execute {
            persistDeletingMessages(account, dialogId, copy, alreadyFiltered = true)
        }
    }

    private fun persistDeletingMessages(
        account: Int,
        dialogId: Long,
        messages: List<TLRPC.Message>?,
        alreadyFiltered: Boolean = false
    ) {
        if (messages.isNullOrEmpty() || !isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) {
            return
        }
        val database = db() ?: return
        val nowSec = System.currentTimeMillis() / 1000L
        for (m in messages) {
            try {
                if (m.id <= 0) continue
                val effectiveDialogId = if (dialogId != 0L) dialogId else MessageObject.getDialogId(m)
                if (!alreadyFiltered && !shouldSaveDeleted(account, effectiveDialogId, m)) {
                    continue
                }
                if (isUserDeleting(account, effectiveDialogId, m.id)) continue
                markDeletedInMemory(account, effectiveDialogId, m.id)
                val fromId = DialogObject.getPeerDialogId(m.from_id)
                val text = m.message ?: ""
                var mediaPath = ""
                var mediaMime = ""
                var mediaSize = 0L
                if (m.media != null && shouldSaveMedia(account, effectiveDialogId)) {
                    val cached = AyuMediaManager.cacheMessageMedia(account, effectiveDialogId, m)
                    if (cached != null) {
                        mediaPath = cached.path
                        mediaMime = cached.mime
                        mediaSize = cached.size
                    }
                }
                var rawBytes: ByteArray? = null
                try {
                    val size = m.getObjectSize()
                    if (size in 1..(512 * 1024)) {
                        val buf = NativeByteBuffer(size)
                        m.serializeToStream(buf)
                        buf.position(0)
                        rawBytes = ByteArray(buf.limit())
                        buf.readBytes(rawBytes, false)
                        buf.reuse()
                    }
                } catch (_: Throwable) {
                }
                database.saveDeletedMessage(
                    account = account,
                    dialogId = effectiveDialogId,
                    msgId = m.id,
                    fromId = fromId,
                    text = text,
                    caption = "",
                    mediaPath = mediaPath,
                    mediaMime = mediaMime,
                    mediaSize = mediaSize,
                    originalDate = m.date,
                    deletedAt = nowSec,
                    rawTl = rawBytes
                )
            } catch (t: Throwable) {
                logError("AyuMessageManager saveDeleted error", t)
            }
        }
    }

    @JvmStatic
    fun shouldKeepDeletedMessageInChat(account: Int, dialogId: Long, msgId: Int): Boolean {
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) return false
        return isMessageDeleted(account, dialogId, msgId)
    }

    /**
     * Merges saved deleted messages from balgram_ayu.db back into loaded dialog history.
     * Safe to call from both local cache and network load paths in MessagesController.processLoadedMessages.
     */
    @JvmStatic
    fun mergeDeletedMessages(
        account: Int,
        dialogId: Long,
        messages: ArrayList<TLRPC.Message>?,
        isInitialLoading: Boolean
    ) {
        if (messages == null || dialogId == 0L || !isEngineEnabled() || !BalgramConfig.isAyuSaveDeleted()) {
            return
        }
        val database = db() ?: return
        val savedList = try {
            database.getDeletedMessagesForDialog(account, dialogId)
        } catch (t: Throwable) {
            logError("AyuMessageManager mergeDeletedMessages query error", t)
            return
        }
        if (savedList.isEmpty()) return

        val existingIds = HashSet<Int>(messages.size * 2)
        var minLoadedId = Int.MAX_VALUE
        var maxLoadedId = Int.MIN_VALUE
        for (m in messages) {
            if (m.id > 0) {
                existingIds.add(m.id)
                if (m.id < minLoadedId) minLoadedId = m.id
                if (m.id > maxLoadedId) maxLoadedId = m.id
            }
        }

        val addedAny = BooleanArray(1)
        val selfId = try {
            UserConfig.getInstance(account).clientUserId
        } catch (_: Throwable) {
            0L
        }

        for (rec in savedList) {
            if (rec.msgId <= 0) continue
            if (isUserDeleting(account, dialogId, rec.msgId)) continue
            markDeletedInMemory(account, dialogId, rec.msgId)
            val resolvedPath = rec.mediaPath.takeIf { it.isNotEmpty() && File(it).exists() }
                ?: AyuMediaManager.findCachedMediaFile(account, dialogId, rec.msgId)?.absolutePath.orEmpty()
            if (resolvedPath.isNotEmpty()) {
                AyuMediaManager.registerCachedPath(account, dialogId, rec.msgId, resolvedPath)
            }
            if (existingIds.contains(rec.msgId)) {
                if (resolvedPath.isNotEmpty()) {
                    messages.firstOrNull { it.id == rec.msgId }?.let { existing ->
                        AyuMediaManager.applyCachedMediaPath(existing, resolvedPath)
                    }
                }
                continue
            }

            val inWindow = if (existingIds.isEmpty()) {
                isInitialLoading
            } else if (isInitialLoading) {
                rec.msgId >= minLoadedId
            } else {
                rec.msgId in minLoadedId..maxLoadedId
            }
            if (!inWindow) continue

            val restored = deserializeDeletedMessage(account, rec, dialogId, selfId, resolvedPath) ?: continue
            messages.add(restored)
            existingIds.add(rec.msgId)
            addedAny[0] = true
        }

        if (addedAny[0]) {
            messages.sortWith { a, b ->
                val cmp = b.id.compareTo(a.id)
                if (cmp != 0) cmp else b.date.compareTo(a.date)
            }
        }
    }

    private fun deserializeDeletedMessage(
        account: Int,
        rec: AyuDatabaseHelper.DeletedMessageRecord,
        dialogId: Long,
        selfId: Long,
        resolvedMediaPath: String = ""
    ): TLRPC.Message? {
        var msg: TLRPC.Message? = null
        val raw = rec.rawTl
        if (raw != null && raw.isNotEmpty() && raw.size <= 512 * 1024) {
            var buf: NativeByteBuffer? = null
            try {
                buf = NativeByteBuffer(raw.size)
                buf.writeBytes(raw)
                buf.position(0)
                val constructor = buf.readInt32(false)
                // TODO(13.5.0, needs-device-verify): Confirm raw_tl constructor IDs and TLdeserialize signature after 13.5.0 tlgen migration.
                msg = TLRPC.Message.TLdeserialize(buf, constructor, false)
            } catch (t: Throwable) {
                logError("AyuMessageManager deserialize raw_tl failed", t)
                msg = null
            } finally {
                try {
                    buf?.reuse()
                } catch (_: Throwable) {
                }
            }
        }

        if (msg == null) {
            val fallback = TLRPC.TL_message()
            fallback.id = rec.msgId
            fallback.date = if (rec.originalDate > 0) rec.originalDate else (rec.deletedAt.toInt())
            fallback.message = rec.text.ifEmpty { rec.caption }
            fallback.dialog_id = dialogId
            fallback.peer_id = if (DialogObject.isUserDialog(dialogId)) {
                TLRPC.TL_peerUser().apply { user_id = dialogId }
            } else {
                TLRPC.TL_peerChannel().apply { channel_id = -dialogId }
            }
            if (rec.fromId > 0) {
                fallback.from_id = TLRPC.TL_peerUser().apply { user_id = rec.fromId }
                fallback.flags = fallback.flags or 256
                if (selfId > 0 && rec.fromId == selfId) {
                    fallback.out = true
                }
            }
            msg = fallback
        }

        msg.id = rec.msgId
        msg.dialog_id = dialogId
        val finalMediaPath = resolvedMediaPath.ifBlank {
            if (rec.mediaPath.isNotEmpty() && try { File(rec.mediaPath).exists() } catch (_: Throwable) { false }) {
                rec.mediaPath
            } else {
                AyuMediaManager.findCachedMediaFile(account, dialogId, rec.msgId)?.absolutePath.orEmpty()
            }
        }
        if (finalMediaPath.isNotEmpty()) {
            AyuMediaManager.registerCachedPath(account, dialogId, rec.msgId, finalMediaPath)
            AyuMediaManager.applyCachedMediaPath(msg, finalMediaPath)
        }
        return msg
    }

    @JvmStatic
    fun onMessageEdited(account: Int, oldMsg: MessageObject?, newMsg: MessageObject?) {
        if (!isEngineEnabled() || newMsg?.messageOwner == null) return
        val dialogId = newMsg.dialogId
        if (!shouldSaveEdited(account, dialogId, newMsg.messageOwner)) return
        val database = db() ?: return

        val msgId = newMsg.id
        val fromId = DialogObject.getPeerDialogId(newMsg.messageOwner.from_id)
        val oldText = oldMsg?.messageOwner?.message ?: ""
        val oldDate = oldMsg?.messageOwner?.let { if (it.edit_date != 0) it.edit_date else it.date } ?: 0
        val newText = newMsg.messageOwner.message ?: ""
        val newDate = if (newMsg.messageOwner.edit_date != 0) newMsg.messageOwner.edit_date else newMsg.messageOwner.date

        if (oldText == newText) return

        ioExecutor.execute {
            val nowSec = System.currentTimeMillis() / 1000L
            if (oldMsg != null && oldText.isNotEmpty() && database.getEditHistoryCount(account, dialogId, msgId) == 0) {
                database.saveEditRevision(account, dialogId, msgId, fromId, oldText, oldDate, nowSec)
            }
            if (newText.isNotEmpty() || oldMsg != null) {
                database.saveEditRevision(account, dialogId, msgId, fromId, newText, newDate, nowSec)
            }
        }
    }

    // --- Activity: Last Seen ---

    @JvmStatic
    fun onUserStatusUpdate(account: Int, userId: Long, status: TLRPC.UserStatus?) {
        if (userId <= 0 || status == null) return
        val selfId = try {
            UserConfig.getInstance(account).clientUserId
        } catch (_: Throwable) {
            0L
        }
        if (selfId > 0L && userId == selfId) {
            AyuGhostManager.recordOwnServerStatus(account, status)
        }
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveLastSeen()) return
        val realTime: Int = when (status) {
            is TLRPC.TL_userStatusOffline -> status.expires
            is TLRPC.TL_userStatusOnline -> ConnectionsManager.getInstance(account).currentTime
            else -> 0
        }
        if (realTime <= 0) return
        val uk = userKey(account, userId)
        val prev = lastSeenCache[uk] ?: 0
        if (realTime <= prev) return
        lastSeenCache[uk] = realTime
        val database = db() ?: return
        ioExecutor.execute {
            database.saveLastSeen(account, userId, realTime)
        }
    }

    @JvmStatic
    fun getSavedLastSeen(account: Int, userId: Long): Int {
        if (userId <= 0) return 0
        val uk = userKey(account, userId)
        val cached = lastSeenCache[uk]
        if (cached != null && cached > 0) return cached
        val database = db() ?: return 0
        val fromDb = database.getLastSeen(account, userId)
        if (fromDb > 0) {
            lastSeenCache[uk] = fromDb
        }
        return fromDb
    }

    @JvmStatic
    fun formatHiddenUserStatus(account: Int, user: TLRPC.User?): String? {
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveLastSeen()) return null
        if (user == null || user.bot || user.id <= 0) return null
        val saved = getSavedLastSeen(account, user.id)
        if (saved <= 0) return null
        return try {
            val formatted = LocaleController.formatDateOnline(saved.toLong(), null)
            if (formatted.isNullOrEmpty()) null else BalgramLocale.trFmt("%s (сохр.)", "%s (saved)", formatted)
        } catch (_: Throwable) {
            null
        }
    }

    // --- Activity: Read Dates ---

    @JvmStatic
    fun onReadHistoryOutbox(account: Int, dialogId: Long, maxId: Int, readDate: Int) {
        if (!isEngineEnabled() || !BalgramConfig.isAyuSaveReadDate()) return
        if (dialogId == 0L || maxId <= 0) return
        val timestamp = if (readDate > 0) readDate else ConnectionsManager.getInstance(account).currentTime
        val dk = dialogKey(account, dialogId)
        val prevMax = lastOutboxReadMax[dk] ?: 0
        if (maxId <= prevMax) return
        lastOutboxReadMax[dk] = maxId
        val database = db() ?: return
        ioExecutor.execute {
            // Save exact read timestamp for maxId (and if small gap, backfill recent IDs)
            val start = if (prevMax > 0 && maxId - prevMax in 1..20) prevMax + 1 else maxId
            for (mid in start..maxId) {
                database.saveReadDate(account, dialogId, mid, timestamp)
            }
        }
    }

    @JvmStatic
    fun getReadDate(account: Int, dialogId: Long, msgId: Int): Int {
        return db()?.getReadDate(account, dialogId, msgId) ?: 0
    }

    // --- Protected chats ---

    @JvmStatic
    fun isNoForwardsBypassed(): Boolean {
        return isEngineEnabled() && BalgramConfig.isAyuBypassNoForwards()
    }

    // --- Security: Hide Phone & Bot Account ---

    @JvmStatic
    fun isPhoneHidden(): Boolean {
        return isEngineEnabled() && BalgramConfig.isAyuHidePhoneNumber()
    }

    @JvmStatic
    fun maskPhoneNumber(formattedPhone: String?): String {
        if (formattedPhone.isNullOrEmpty()) return formattedPhone ?: ""
        if (!isPhoneHidden()) {
            return formattedPhone
        }
        return BalgramLocale.tr("Номер скрыт", "Number hidden")
    }

    @JvmStatic
    fun notifyPhoneVisibilityChanged() {
        AndroidUtilities.runOnUIThread {
            for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                try {
                    if (UserConfig.getInstance(a).isClientActivated) {
                        org.telegram.messenger.NotificationCenter.getInstance(a).postNotificationName(
                            org.telegram.messenger.NotificationCenter.updateInterfaces,
                            org.telegram.messenger.MessagesController.UPDATE_MASK_ALL
                        )
                    }
                } catch (_: Throwable) {
                }
            }
            try {
                com.balgram.pure.ui.theme.ClassicDrawerHelper.refresh()
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun resolveBotAccount(fallbackAccount: Int): Int {
        if (!BalgramConfig.isInitialized()) return fallbackAccount
        val selected = BalgramConfig.getAyuBotAccount()
        if (selected < 0 || selected >= UserConfig.MAX_ACCOUNT_COUNT) {
            return fallbackAccount
        }
        return try {
            if (UserConfig.getInstance(selected).isClientActivated) selected else fallbackAccount
        } catch (_: Throwable) {
            fallbackAccount
        }
    }

    // --- Appearance of deleted messages ---

    @JvmStatic
    fun getDeletedAlphaMultiplier(msgObj: MessageObject?): Float {
        if (!isEngineEnabled() || msgObj == null) return 1f
        if (!isMessageDeleted(msgObj)) return 1f
        return BalgramConfig.getAyuDeletedAlpha()
    }

    @JvmStatic
    fun applyDeletedLabel(baseTimeString: CharSequence?, msgObj: MessageObject?): CharSequence {
        val base = baseTimeString ?: ""
        if (!isEngineEnabled() || msgObj == null || !isMessageDeleted(msgObj)) {
            return base
        }
        val style = BalgramConfig.getAyuDeletedMarkStyle()
        if (style == BalgramConfig.DeletedMarkStyle.NONE) {
            return base
        }
        val color = BalgramConfig.getAyuDeletedMarkColor()
        val ssb = SpannableStringBuilder()
        if (style == BalgramConfig.DeletedMarkStyle.TEXT) {
            val label = BalgramLocale.tr("удалено", "deleted")
            ssb.append(label)
            ssb.setSpan(ForegroundColorSpan(color), 0, label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ssb.append(" ")
        } else {
            val iconSize = AndroidUtilities.dp(11.5f)
            val icon = DeletedMarkDrawable(style, iconSize, color).apply {
                setBounds(0, 0, iconSize, iconSize)
            }
            ssb.append("\uFFFC")
            ssb.setSpan(CenteredMarkSpan(icon, iconSize, AndroidUtilities.dp(2f)), 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            ssb.append(" ")
        }
        ssb.append(base)
        return ssb
    }

    @JvmStatic
    fun getDeletedIconExtraWidthPx(msgObj: MessageObject?): Int {
        if (!isEngineEnabled() || msgObj == null || !isMessageDeleted(msgObj)) {
            return 0
        }
        return when (BalgramConfig.getAyuDeletedMarkStyle()) {
            BalgramConfig.DeletedMarkStyle.TEXT, BalgramConfig.DeletedMarkStyle.NONE -> 0
            else -> AndroidUtilities.dp(13.5f)
        }
    }

    /**
     * API-safe DynamicDrawableSpan that explicitly centers the deleted mark icon vertically
     * relative to the time text font metrics and respects paint alpha without clipping.
     */
    private class CenteredMarkSpan(
        private val iconDrawable: DeletedMarkDrawable,
        private val iconSize: Int,
        private val rightPadding: Int
    ) : DynamicDrawableSpan(ALIGN_BOTTOM) {

        override fun getDrawable(): Drawable = iconDrawable

        override fun getSize(
            paint: Paint,
            text: CharSequence?,
            start: Int,
            end: Int,
            fm: Paint.FontMetricsInt?
        ): Int {
            iconDrawable.setBounds(0, 0, iconSize, iconSize)
            return iconSize + rightPadding
        }

        override fun draw(
            canvas: Canvas,
            text: CharSequence?,
            start: Int,
            end: Int,
            x: Float,
            top: Int,
            y: Int,
            bottom: Int,
            paint: Paint
        ) {
            canvas.save()
            val fm = paint.fontMetricsInt
            val lineCenterY = y + (fm.ascent + fm.descent) / 2f
            val transY = lineCenterY - iconSize / 2f
            canvas.translate(x, transY)
            iconDrawable.setBounds(0, 0, iconSize, iconSize)
            val prevAlpha = iconDrawable.getCurrentAlpha()
            iconDrawable.alpha = paint.alpha
            iconDrawable.draw(canvas)
            iconDrawable.alpha = prevAlpha
            canvas.restore()
        }
    }

    @JvmStatic
    fun getDeletedQuoteText(account: Int, dialogId: Long, msgObj: MessageObject?): String? {
        if (!isEngineEnabled() || !BalgramConfig.isAyuReplyDeletedAsQuote()) return null
        if (msgObj == null || !isMessageDeleted(msgObj)) return null
        val liveText = msgObj.messageOwner?.message
        if (!liveText.isNullOrBlank()) return liveText.trim()
        val saved = db()?.getDeletedMessage(account, dialogId, msgObj.id)
        val savedText = saved?.text?.ifBlank { saved.caption }
        return if (!savedText.isNullOrBlank()) savedText.trim() else BalgramLocale.tr("[удалённое сообщение]", "[deleted message]")
    }

    @JvmStatic
    fun formatQuotedReplyDraft(quoteText: String): String {
        val trimmed = quoteText.trim()
        val snippet = if (trimmed.length > 240) trimmed.substring(0, 240) + "…" else trimmed
        return snippet.lines().joinToString("\n") { "> $it" } + "\n\n"
    }

    // --- Queries for UI dialogs ---

    @JvmStatic
    fun getEditHistory(account: Int, dialogId: Long, msgId: Int): List<AyuDatabaseHelper.EditRevisionRecord> {
        if (!isEngineEnabled()) return emptyList()
        return db()?.getEditHistory(account, dialogId, msgId) ?: emptyList()
    }

    @JvmStatic
    fun hasEditHistory(account: Int, dialogId: Long, msgId: Int): Boolean {
        if (!isEngineEnabled()) return false
        return (db()?.getEditHistoryCount(account, dialogId, msgId) ?: 0) > 0
    }

    @JvmStatic
    fun getDeletedRecord(account: Int, dialogId: Long, msgId: Int): AyuDatabaseHelper.DeletedMessageRecord? {
        return db()?.getDeletedMessage(account, dialogId, msgId)
    }

    @JvmStatic
    fun getStats(): AyuDatabaseHelper.DbStats {
        return db()?.getStats() ?: AyuDatabaseHelper.DbStats(0, 0, 0, 0)
    }

    @JvmStatic
    fun clearDatabase() {
        db()?.clearAll()
        clearMemoryCaches()
    }

    private fun clearMemoryCaches() {
        deletedKeysCache.clear()
        lastSeenCache.clear()
        lastOutboxReadMax.clear()
        preloadedDialogs.clear()
        preservedDeletedDialogs.clear()
        preservedDialogsLoaded.clear()
    }

    private const val PRUNE_COOLDOWN_MS = 6L * 60L * 60L * 1000L

    /**
     * Deletes saved deleted/edited/activity/read-date records older than
     * [BalgramConfig.getAyuRetentionDays] and removes orphaned files inside `ayu_media/`.
     */
    @JvmStatic
    @JvmOverloads
    fun pruneExpiredHistoryIfDue(context: Context?, force: Boolean = false) {
        if (!BalgramConfig.isInitialized() || BalgramConfig.isPrivacySubsystemDisabled()) return
        val retentionDays = BalgramConfig.getAyuRetentionDays()
        if (retentionDays <= 0) return
        val nowMs = System.currentTimeMillis()
        val lastPruneMs = BalgramConfig.getAyuLastPruneMs()
        if (!force && lastPruneMs > 0L && nowMs - lastPruneMs < PRUNE_COOLDOWN_MS) return

        val ctx = context?.applicationContext ?: appContext ?: return
        val database = AyuDatabaseHelper.getInstance(ctx)
        val result = database.pruneOlderThan(retentionDays, nowMs / 1000L)
        val mediaRoot = try {
            File(ctx.filesDir, "ayu_media").canonicalFile
        } catch (_: Throwable) {
            null
        }
        if (mediaRoot != null) {
            for (path in result.removedMediaPaths) {
                try {
                    val f = File(path).canonicalFile
                    if (f.path.startsWith(mediaRoot.path + File.separator) && f.exists()) {
                        f.delete()
                    }
                } catch (_: Throwable) {
                }
            }
        }
        if (result.totalRows > 0) {
            clearMemoryCaches()
        }
        BalgramConfig.setAyuLastPruneMs(nowMs)
    }

    /**
     * Full purge action that removes `balgram_ayu.db` (+ WAL/SHM/journal), clears all
     * cached media and in-memory maps, and shreds the AndroidKeyStore encryption key
     * without permanently hiding/disabling the privacy settings section.
     */
    @JvmStatic
    fun purgeAllHistoryAndMedia(context: Context?) {
        val ctx = context?.applicationContext ?: appContext
        clearMemoryCaches()
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setAyuLastPruneMs(0L)
        }
        ioExecutor.execute {
            if (ctx != null) {
                AyuDatabaseHelper.deleteDatabaseFiles(ctx)
                AyuMediaManager.deleteAllStorage(ctx)
                if (!BalgramConfig.isInitialized() || !BalgramConfig.isPrivacySubsystemDisabled()) {
                    try {
                        AyuMediaManager.init(ctx)
                        AyuDatabaseHelper.getInstance(ctx).readableDatabase
                    } catch (t: Throwable) {
                        logError("AyuMessageManager DB re-init after purge failed", t)
                    }
                }
            }
        }
    }

    @JvmStatic
    fun destroyAndPurgeAll(context: Context?) {
        val ctx = context?.applicationContext ?: appContext
        BalgramConfig.setPrivacySubsystemDisabled(true)
        AyuGhostManager.onGhostModeStateChanged(false)
        clearMemoryCaches()
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setAyuLastPruneMs(0L)
        }
        ioExecutor.execute {
            if (ctx != null) {
                AyuDatabaseHelper.deleteDatabaseFiles(ctx)
                AyuMediaManager.deleteAllStorage(ctx)
            }
        }
        notifyPhoneVisibilityChanged()
    }

    @JvmStatic
    fun restorePrivacySubsystem(context: Context?) {
        val ctx = context?.applicationContext ?: appContext
        BalgramConfig.setPrivacySubsystemDisabled(false)
        BalgramConfig.setPrivacyEngineEnabled(true)
        if (ctx != null) {
            appContext = ctx
            AyuMediaManager.init(ctx)
            ioExecutor.execute {
                try {
                    AyuDatabaseHelper.getInstance(ctx).readableDatabase
                } catch (t: Throwable) {
                    logError("AyuMessageManager DB restore warmup failed", t)
                }
            }
        }
        notifyPhoneVisibilityChanged()
    }

    /**
     * Compact crisp vector mark drawable drawn directly onto Canvas for deleted messages.
     * Supports: TRASH, CROSS, GHOST, EYE.
     */
    class DeletedMarkDrawable(
        private val style: BalgramConfig.DeletedMarkStyle,
        private val sizePx: Int,
        color: Int
    ) : Drawable() {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = maxOf(1.25f, sizePx * 0.115f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.FILL
        }
        private val path = Path()

        init {
            setBounds(0, 0, sizePx, sizePx)
        }

        override fun getIntrinsicWidth(): Int = sizePx
        override fun getIntrinsicHeight(): Int = sizePx

        override fun draw(canvas: Canvas) {
            val b: Rect = bounds
            val w = b.width().toFloat()
            val h = b.height().toFloat()
            val ox = b.left.toFloat()
            val oy = b.top.toFloat()
            val cx = ox + w * 0.5f
            val cy = oy + h * 0.5f

            when (style) {
                BalgramConfig.DeletedMarkStyle.CROSS -> {
                    val m = w * 0.22f
                    canvas.drawLine(ox + m, oy + m, ox + w - m, oy + h - m, paint)
                    canvas.drawLine(ox + w - m, oy + m, ox + m, oy + h - m, paint)
                }
                BalgramConfig.DeletedMarkStyle.GHOST -> {
                    path.reset()
                    path.moveTo(ox + w * 0.22f, oy + h * 0.86f)
                    path.lineTo(ox + w * 0.22f, oy + h * 0.44f)
                    path.cubicTo(
                        ox + w * 0.22f, oy + h * 0.12f,
                        ox + w * 0.78f, oy + h * 0.12f,
                        ox + w * 0.78f, oy + h * 0.44f
                    )
                    path.lineTo(ox + w * 0.78f, oy + h * 0.86f)
                    path.lineTo(ox + w * 0.64f, oy + h * 0.74f)
                    path.lineTo(ox + w * 0.50f, oy + h * 0.86f)
                    path.lineTo(ox + w * 0.36f, oy + h * 0.74f)
                    path.close()
                    canvas.drawPath(path, paint)
                    val eyeR = maxOf(0.9f, sizePx * 0.065f)
                    canvas.drawCircle(ox + w * 0.40f, oy + h * 0.46f, eyeR, fillPaint)
                    canvas.drawCircle(ox + w * 0.60f, oy + h * 0.46f, eyeR, fillPaint)
                }
                BalgramConfig.DeletedMarkStyle.EYE -> {
                    path.reset()
                    path.moveTo(ox + w * 0.10f, cy)
                    path.quadTo(cx, oy + h * 0.10f, ox + w * 0.90f, cy)
                    path.quadTo(cx, oy + h * 0.90f, ox + w * 0.10f, cy)
                    path.close()
                    canvas.drawPath(path, paint)
                    canvas.drawCircle(cx, cy, w * 0.14f, paint)
                }
                else -> {
                    // Trash bin
                    canvas.drawLine(ox + w * 0.16f, oy + h * 0.24f, ox + w * 0.84f, oy + h * 0.24f, paint)
                    path.reset()
                    path.moveTo(ox + w * 0.37f, oy + h * 0.24f)
                    path.lineTo(ox + w * 0.37f, oy + h * 0.12f)
                    path.lineTo(ox + w * 0.63f, oy + h * 0.12f)
                    path.lineTo(ox + w * 0.63f, oy + h * 0.24f)
                    canvas.drawPath(path, paint)
                    path.reset()
                    path.moveTo(ox + w * 0.25f, oy + h * 0.26f)
                    path.lineTo(ox + w * 0.30f, oy + h * 0.88f)
                    path.lineTo(ox + w * 0.70f, oy + h * 0.88f)
                    path.lineTo(ox + w * 0.75f, oy + h * 0.26f)
                    canvas.drawPath(path, paint)
                    canvas.drawLine(ox + w * 0.43f, oy + h * 0.42f, ox + w * 0.44f, oy + h * 0.74f, paint)
                    canvas.drawLine(ox + w * 0.57f, oy + h * 0.42f, ox + w * 0.56f, oy + h * 0.74f, paint)
                }
            }
        }

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
            fillPaint.alpha = alpha
        }

        fun getCurrentAlpha(): Int = paint.alpha

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            paint.colorFilter = colorFilter
            fillPaint.colorFilter = colorFilter
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /**
     * Legacy alias kept for compatibility with existing callers.
     */
    class DeletedTrashDrawable(
        sizePx: Int,
        color: Int
    ) : Drawable() {
        private val delegate = DeletedMarkDrawable(BalgramConfig.DeletedMarkStyle.TRASH, sizePx, color)
        override fun getIntrinsicWidth(): Int = delegate.intrinsicWidth
        override fun getIntrinsicHeight(): Int = delegate.intrinsicHeight
        override fun draw(canvas: Canvas) {
            delegate.bounds = bounds
            delegate.draw(canvas)
        }
        override fun setAlpha(alpha: Int) { delegate.alpha = alpha }
        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) { delegate.colorFilter = colorFilter }
        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
