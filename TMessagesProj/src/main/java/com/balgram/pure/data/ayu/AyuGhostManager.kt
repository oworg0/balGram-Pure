package com.balgram.pure.data.ayu

import android.content.Context
import android.util.Log
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.security.BalgramRedactor
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.BuildVars
import org.telegram.messenger.DialogObject
import org.telegram.messenger.LocaleController
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.NativeByteBuffer
import org.telegram.tgnet.TLObject
import org.telegram.tgnet.TLRPC
import org.telegram.tgnet.tl.TL_account
import org.telegram.tgnet.tl.TL_phone
import org.telegram.tgnet.tl.TL_stories
import org.telegram.ui.ActionBar.AlertDialog

import java.lang.reflect.Field
import java.util.Collections
import java.util.IdentityHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Ghost Mode interceptors for AyuGram.
 * Blocks outgoing read/typing/online/story-view/draft/device-lock requests cleanly in ConnectionsManager,
 * unwraps MTProto wrappers (both object-level and serialized byte-level safety barrier),
 * cancels stale in-flight updateStatus(offline=false) requests, blocks all third-party updateStatus
 * (both offline=false and offline=true) while Ghost Mode hides online status, allows whitelisted
 * offline=true packets only for active transitions/actions (toggle_on, after_interact, after_send),
 * and logs compact diagnostics under tag BalgramGhostTrace in debug/logging builds.
 */
object AyuGhostManager {

    private const val TRACE_TAG = "BalgramGhostTrace"
    private const val TRACE_WINDOW_MS = 10_000L

    private val whitelistedRequests: MutableSet<TLObject> =
        Collections.newSetFromMap(IdentityHashMap())
    private val whitelistedOfflineStatusRequests: MutableSet<TLObject> =
        Collections.newSetFromMap(IdentityHashMap())
    private val bypassStoryConfirm = ThreadLocal<Boolean>()

    private fun consumeWhitelisted(req: TLObject): Boolean {
        synchronized(whitelistedRequests) {
            return whitelistedRequests.remove(req)
        }
    }

    private fun isWhitelistedOfflineStatus(req: TLObject): Boolean {
        synchronized(whitelistedOfflineStatusRequests) {
            return whitelistedOfflineStatusRequests.contains(req)
        }
    }

    private fun consumeWhitelistedOfflineStatus(req: TLObject): Boolean {
        synchronized(whitelistedOfflineStatusRequests) {
            return whitelistedOfflineStatusRequests.remove(req)
        }
    }

    @JvmStatic
    fun releaseWhitelistedOfflineStatus(req: TLObject?) {
        if (req == null) return
        consumeWhitelistedOfflineStatus(req)
    }

    private fun allowWhitelistedOfflineAtObjectLevel(root: TLObject, cur: TLObject, offlineFlag: Boolean): Boolean =
        offlineFlag && cur === root && isWhitelistedOfflineStatus(root)

    private const val KEY_REAL_LAST_ONLINE_PREFIX = "ghost_real_last_online_"
    private const val KEY_REAL_ONLINE_UNTIL_PREFIX = "ghost_real_online_until_"
    private const val ONLINE_WINDOW_SEC = 300

    private val lastOnlineActionSec = ConcurrentHashMap<Int, Int>()
    private val pendingServerOnlineExpires = ConcurrentHashMap<Int, Int>()
    private val traceWindowUntilMs = ConcurrentHashMap<Int, Long>()
    private val pendingAfterSendRunnables = ConcurrentHashMap<Int, Runnable>()
    private val pendingOnlineStatusTokens = ConcurrentHashMap<Int, CopyOnWriteArraySet<Int>>()

    @Volatile
    private var lastGhostToggleState: Boolean? = null

    private const val AFTER_SEND_OFFLINE_DELAY_MS = 1_500L

    private const val BLOCK_NONE = 0
    private const val BLOCK_STATUS_ONLINE = 1
    private const val BLOCK_STATUS_OFFLINE = 2
    private const val BLOCK_DEVICE_LOCKED = 3
    private const val BLOCK_SAVE_DRAFT = 4

    // MTProto TL constructor IDs (verified against tgnet/MTProtoScheme.h, ApiScheme.h, TLRPC.java, TL_account.java)
    private const val CONSTRUCTOR_UPDATE_STATUS = 0x6628562c
    private const val CONSTRUCTOR_BOOL_TRUE = 0x997275b5.toInt()
    private const val CONSTRUCTOR_BOOL_FALSE = 0xbc799737.toInt()
    private const val CONSTRUCTOR_INVOKE_WITH_LAYER = 0xda9b0d0d.toInt()
    private const val CONSTRUCTOR_INIT_CONNECTION = 0xc1cd5ea9.toInt()
    private const val CONSTRUCTOR_INVOKE_AFTER_MSG = 0xcb9f372d.toInt()
    private const val CONSTRUCTOR_INVOKE_AFTER_MSGS = 0x3dc4b4f0
    private const val CONSTRUCTOR_INVOKE_WITHOUT_UPDATES = 0xbf9459b7.toInt()
    private const val CONSTRUCTOR_INVOKE_WITH_MESSAGES_RANGE = 0x365275f2
    private const val CONSTRUCTOR_INVOKE_WITH_TAKEOUT = 0xaca9fd2e.toInt()
    private const val CONSTRUCTOR_VECTOR = 0x1cb5c415
    private const val CONSTRUCTOR_MESSAGE_RANGE = 0x0ae30253
    private const val CONSTRUCTOR_JSON_NULL = 0x3f6d7b68
    private const val CONSTRUCTOR_JSON_BOOL = 0xc7345e6a.toInt()
    private const val CONSTRUCTOR_JSON_NUMBER = 0x2be0dfa4
    private const val CONSTRUCTOR_JSON_STRING = 0xb71e767a.toInt()
    private const val CONSTRUCTOR_JSON_ARRAY = 0xf7444763.toInt()
    private const val CONSTRUCTOR_JSON_OBJECT = 0x99c1d49d.toInt()
    private const val CONSTRUCTOR_JSON_OBJECT_VALUE = 0xc0de1bd9.toInt()
    private const val CONSTRUCTOR_UPDATE_DEVICE_LOCKED = 0x38df3532

    private val WRAPPER_SIMPLE_NAMES = setOf(
        "TL_invokeWithLayer", "invokeWithLayer",
        "TL_invokeAfterMsg", "invokeAfterMsg",
        "TL_invokeAfterMsgs", "invokeAfterMsgs",
        "TL_invokeWithoutUpdates", "invokeWithoutUpdates",
        "TL_invokeWithMessagesRange", "invokeWithMessagesRange",
        "TL_invokeWithTakeout", "invokeWithTakeout",
        "TL_initConnection", "initConnection"
    )

    private val MISSING_FIELD: Field = AyuGhostManager::class.java.getDeclaredField("traceWindowUntilMs")
    private val queryFieldCache = ConcurrentHashMap<Class<*>, Field>()
    private val offlineFieldCache = ConcurrentHashMap<Class<*>, Field>()

    private fun isTraceEnabled(): Boolean = BuildVars.DEBUG_VERSION || BuildVars.LOGS_ENABLED

    private fun traceLog(msg: String) {
        if (!isTraceEnabled()) return
        try {
            Log.d(TRACE_TAG, BalgramRedactor.redact(msg, redactStandaloneIds = true))
        } catch (_: Throwable) {
        }
    }

    private fun openTraceWindow(account: Int) {
        if (!isTraceEnabled() || !isValidAccount(account)) return
        traceWindowUntilMs[account] = System.currentTimeMillis() + TRACE_WINDOW_MS
    }

    private fun isInTraceWindow(account: Int): Boolean {
        if (!isTraceEnabled()) return false
        val until = traceWindowUntilMs[account] ?: return false
        return System.currentTimeMillis() <= until
    }

    private fun findCallerHint(): String {
        if (!isTraceEnabled()) return ""
        return try {
            val stack = Throwable().stackTrace
            for (frame in stack) {
                val cls = frame.className
                if (cls.startsWith("com.balgram.pure.data.ayu.AyuGhostManager") ||
                    cls.startsWith("org.telegram.tgnet.ConnectionsManager") ||
                    cls.startsWith("org.telegram.messenger.Utilities") ||
                    cls.startsWith("java.") ||
                    cls.startsWith("kotlin.") ||
                    cls.startsWith("android.os.")
                ) {
                    continue
                }
                val simple = cls.substringAfterLast('.')
                return "$simple.${frame.methodName}:${frame.lineNumber}"
            }
            "unknown"
        } catch (_: Throwable) {
            "unknown"
        }
    }

    private fun isValidAccount(account: Int): Boolean =
        account in 0 until UserConfig.MAX_ACCOUNT_COUNT

    private fun isValidActivatedAccount(account: Int): Boolean {
        if (!isValidAccount(account)) return false
        return try {
            UserConfig.getInstance(account).isClientActivated
        } catch (_: Throwable) {
            false
        }
    }

    private fun findCachedField(
        cache: ConcurrentHashMap<Class<*>, Field>,
        cls: Class<*>,
        fieldName: String
    ): Field? {
        val cached = cache[cls]
        if (cached != null) {
            return if (cached === MISSING_FIELD) null else cached
        }
        var found: Field? = null
        var cur: Class<*>? = cls
        while (cur != null && cur != Any::class.java) {
            try {
                val f = cur.getDeclaredField(fieldName)
                f.isAccessible = true
                found = f
                break
            } catch (_: NoSuchFieldException) {
                cur = cur.superclass
            } catch (_: Throwable) {
                break
            }
        }
        cache[cls] = found ?: MISSING_FIELD
        return found
    }

    private fun unwrapChildQuery(req: TLObject): TLObject? {
        val simpleName = req.javaClass.simpleName
        val className = req.javaClass.name
        val matchesWrapper = simpleName in WRAPPER_SIMPLE_NAMES ||
            WRAPPER_SIMPLE_NAMES.any { className.endsWith(".$it") || className.endsWith("\$$it") }
        if (!matchesWrapper) return null
        val field = findCachedField(queryFieldCache, req.javaClass, "query") ?: return null
        return try {
            field.get(req) as? TLObject
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Collects outer request and any nested wrapper queries (cycle-safe, max depth 8).
     */
    private fun collectRequestChain(root: TLObject): List<TLObject> {
        val firstChild = unwrapChildQuery(root) ?: return listOf(root)
        val result = ArrayList<TLObject>(4)
        result.add(root)
        var cur: TLObject? = firstChild
        var depth = 0
        while (cur != null && depth < 8) {
            if (result.any { it === cur }) break
            result.add(cur)
            cur = unwrapChildQuery(cur)
            depth++
        }
        return result
    }

    private fun extractUpdateStatusOffline(req: TLObject): Boolean? {
        if (req is TL_account.updateStatus) {
            return req.offline
        }
        val simple = req.javaClass.simpleName
        val name = req.javaClass.name
        if (simple == "TL_account_updateStatus" || name.endsWith(".TL_account_updateStatus") || name.endsWith("\$TL_account_updateStatus")) {
            val field = findCachedField(offlineFieldCache, req.javaClass, "offline") ?: return null
            return try {
                field.getBoolean(req)
            } catch (_: Throwable) {
                null
            }
        }
        return null
    }

    private fun cancelAllPendingAfterSend() {
        val entries = ArrayList(pendingAfterSendRunnables.entries)
        for ((acc, r) in entries) {
            if (pendingAfterSendRunnables.remove(acc, r)) {
                AndroidUtilities.cancelRunOnUIThread(r)
            }
        }
    }

    private fun cancelAllPendingOnlineStatusRequests() {
        for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
            cancelPendingOnlineStatusRequests(a)
        }
    }

    private fun cancelPendingOnlineStatusRequests(account: Int) {
        if (!isValidAccount(account)) return
        val tokens = pendingOnlineStatusTokens[account] ?: return
        if (tokens.isEmpty()) return
        val snapshot = ArrayList(tokens)
        tokens.removeAll(snapshot.toSet())
        val cm = try {
            ConnectionsManager.getInstance(account)
        } catch (_: Throwable) {
            return
        }
        for (token in snapshot) {
            if (token != 0) {
                try {
                    cm.cancelRequest(token, false)
                    traceLog("CANCELLED_PENDING_ONLINE [acc=$account] token=$token")
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun sendOfflinePacketNow(account: Int, reason: String, requireConnected: Boolean) {
        var req: TL_account.updateStatus? = null
        try {
            BalgramConfig.ensureInitialized()
            if (!shouldHideOwnOnline() || !BalgramConfig.isAyuGhostAutoOffline() || !isValidActivatedAccount(account)) return
            cancelPendingOnlineStatusRequests(account)
            val cm = ConnectionsManager.getInstance(account)
            if (requireConnected && cm.connectionState != ConnectionsManager.ConnectionStateConnected) {
                traceLog("DEFER_OFFLINE [acc=$account] reason=$reason state=${cm.connectionState}")
                return
            }
            pendingServerOnlineExpires.remove(account)
            lastOnlineActionSec.remove(account)
            setRealOnlineUntil(account, 0)
            val offlineReq = TL_account.updateStatus().apply { offline = true }
            req = offlineReq
            synchronized(whitelistedOfflineStatusRequests) {
                whitelistedOfflineStatusRequests.add(offlineReq)
            }
            traceLog("SENT_OFFLINE [acc=$account] reason=$reason")
            cm.sendRequest(offlineReq, { _, error ->
                consumeWhitelistedOfflineStatus(offlineReq)
                if (error == null) {
                    recordRealStatusSent(account, true)
                    traceLog("OFFLINE_OK [acc=$account] reason=$reason")
                } else {
                    traceLog("OFFLINE_ERR [acc=$account] reason=$reason code=${error.code} text=${BalgramRedactor.redactExceptionText(error.text)}")
                }
            }, ConnectionsManager.RequestFlagFailOnServerErrors)
            notifyOwnStatusChanged(account)
        } catch (_: Throwable) {
            if (req != null) {
                consumeWhitelistedOfflineStatus(req)
            }
        }
    }

    /**
     * Handles explicit Ghost Mode online-hiding toggle changes.
     * Sends a single whitelisted TL_account.updateStatus(offline=true) per active connected
     * account strictly on false -> true transition.
     */
    @JvmStatic
    fun onGhostModeStateChanged(enabled: Boolean) {
        val shouldHide = enabled && shouldHideOwnOnline()
        val prev = lastGhostToggleState
        if (BalgramConfig.isInitialized()) {
            lastGhostToggleState = shouldHide
        }
        if (enabled) {
            cancelAllPendingOnlineStatusRequests()
            if (shouldHide && prev != true) {
                for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                    if (isValidActivatedAccount(a)) {
                        openTraceWindow(a)
                        sendOfflinePacketNow(a, "toggle_on", requireConnected = true)
                    }
                }
            }
        } else {
            cancelAllPendingAfterSend()
        }
    }

    /**
     * Passive lifecycle hook: cancels stale online status tokens without sending offline=true.
     */
    @JvmStatic
    fun enforceOfflineIfGhost(account: Int) {
        if (!shouldHideOwnOnline() || !isValidActivatedAccount(account)) return
        openTraceWindow(account)
        cancelPendingOnlineStatusRequests(account)
    }

    /**
     * Called from LaunchActivity.onResume().
     * Only cancels stale pending online status requests; never sends offline=true.
     */
    @JvmStatic
    fun onResume(account: Int) {
        if (!shouldHideOwnOnline() || !isValidActivatedAccount(account)) return
        openTraceWindow(account)
        cancelPendingOnlineStatusRequests(account)
    }

    /**
     * Called right before pausing oldAccount during an account switch.
     * Only cancels stale pending online status requests; never sends offline=true.
     */
    @JvmStatic
    fun onLeavingAccount(oldAccount: Int) {
        if (!shouldHideOwnOnline() || !isValidActivatedAccount(oldAccount)) return
        openTraceWindow(oldAccount)
        cancelPendingOnlineStatusRequests(oldAccount)
    }

    /**
     * Called right after switching from oldAccount to newAccount.
     * Only cancels stale pending online status requests; never sends offline=true.
     */
    @JvmStatic
    fun onAccountSwitched(oldAccount: Int, newAccount: Int) {
        if (!shouldHideOwnOnline()) return
        if (isValidActivatedAccount(oldAccount) && oldAccount != newAccount) {
            openTraceWindow(oldAccount)
            cancelPendingOnlineStatusRequests(oldAccount)
        }
        if (isValidActivatedAccount(newAccount)) {
            openTraceWindow(newAccount)
            cancelPendingOnlineStatusRequests(newAccount)
        }
    }

    /**
     * Called on transitions into ConnectionStateConnected.
     * Only cancels stale pending online status requests; never sends offline=true.
     */
    @JvmStatic
    fun onConnectionStateConnected(account: Int) {
        if (!shouldHideOwnOnline() || !isValidActivatedAccount(account)) return
        openTraceWindow(account)
        cancelPendingOnlineStatusRequests(account)
    }

    /**
     * Called from network wake / resumeNetworkMaybe / setAppPaused(false).
     * Only cancels stale pending online status requests; never sends offline=true.
     */
    @JvmStatic
    fun onNetworkWakeOrConnect(account: Int) {
        if (!shouldHideOwnOnline() || !isValidActivatedAccount(account)) return
        openTraceWindow(account)
        cancelPendingOnlineStatusRequests(account)
    }

    @JvmStatic
    fun onRequestSent(account: Int, req: TLObject?, requestToken: Int) {
        if (req == null || requestToken == 0 || !isValidAccount(account)) return
        val chain = collectRequestChain(req)
        for (cur in chain) {
            if (extractUpdateStatusOffline(cur) == false) {
                val set = pendingOnlineStatusTokens.getOrPut(account) { CopyOnWriteArraySet() }
                set.add(requestToken)
                break
            }
        }
    }

    @JvmStatic
    fun onRequestFinishedOrCleared(account: Int, requestToken: Int) {
        if (requestToken == 0 || !isValidAccount(account)) return
        pendingOnlineStatusTokens[account]?.remove(requestToken)
    }

    private fun isTraceablePassedRequest(req: TLObject): Boolean {
        if (extractUpdateStatusOffline(req) != null) return true
        return req is TLRPC.TL_messages_readHistory ||
            req is TLRPC.TL_channels_readHistory ||
            req is TLRPC.TL_messages_readDiscussion ||
            req is TLRPC.TL_messages_readMessageContents ||
            req is TLRPC.TL_channels_readMessageContents ||
            req is TLRPC.TL_messages_readEncryptedHistory ||
            req is TLRPC.TL_messages_readMentions ||
            req is TLRPC.TL_messages_readReactions ||
            req is TLRPC.TL_messages_readSavedHistory ||
            req is TLRPC.TL_messages_readPollVotes ||
            req is TLRPC.TL_messages_setTyping ||
            req is TLRPC.TL_messages_setEncryptedTyping ||
            req is TLRPC.TL_messages_saveDraft ||
            req is TLRPC.TL_messages_markDialogUnread ||
            req is TLRPC.TL_messages_getMessagesViews ||
            req is TLRPC.TL_messages_getDialogs ||
            req is TLRPC.TL_updates_getState ||
            req is TLRPC.TL_updates_getDifference ||
            req is TLRPC.TL_updates_getChannelDifference ||
            req is TL_account.updateDeviceLocked ||
            req is TL_account.updateEmojiStatus ||
            req is TL_account.updateProfile ||
            req is TL_account.updateUsername ||
            req is TL_account.updateNotifySettings ||
            req is TL_account.registerDevice ||
            req is TL_stories.TL_stories_readStories ||
            req is TL_stories.TL_stories_incrementStoryViews ||
            req is TL_stories.TL_stories_sendStory ||
            req is TL_stories.TL_stories_sendReaction ||
            req is TLRPC.TL_messages_sendMessage ||
            req is TLRPC.TL_messages_sendMedia ||
            req is TLRPC.TL_messages_sendMultiMedia ||
            req is TLRPC.TL_messages_editMessage ||
            req is TLRPC.TL_messages_forwardMessages ||
            req is TLRPC.TL_messages_sendInlineBotResult ||
            req is TLRPC.TL_messages_sendReaction ||
            req is TLRPC.TL_messages_sendVote ||
            req is TL_phone.requestCall ||
            req is TL_phone.acceptCall ||
            req is TL_phone.confirmCall ||
            req is TL_phone.joinGroupCall
    }

    @JvmStatic
    fun sanitizeAndShouldBlockRequest(account: Int, req: TLObject?): Boolean {
        if (req == null) return false
        val chain = collectRequestChain(req)
        if (isGhostActive()) {
            val hideOnline = BalgramConfig.isAyuGhostDontSendOnline()
            val dontRead = BalgramConfig.isAyuGhostDontReadMessages()
            val dontType = BalgramConfig.isAyuGhostDontSendTyping()
            val dontStories = BalgramConfig.isAyuGhostDontReadStories()

            for (cur in chain) {
                val offlineFlag = extractUpdateStatusOffline(cur)
                if (offlineFlag != null) {
                    if (hideOnline) {
                        if (allowWhitelistedOfflineAtObjectLevel(req, cur, offlineFlag)) {
                            continue
                        }
                        traceLog("BLOCKED [acc=$account] updateStatus offline=$offlineFlag caller=${findCallerHint()}")
                        if (!offlineFlag) {
                            cancelPendingOnlineStatusRequests(account)
                        }
                        return true
                    }
                    continue
                }

                if (hideOnline && cur is TL_account.updateDeviceLocked) {
                    traceLog("BLOCKED [acc=$account] ${cur.javaClass.simpleName} offline=n/a caller=${findCallerHint()}")
                    return true
                }

                if ((hideOnline || dontType) && cur is TLRPC.TL_messages_saveDraft) {
                    traceLog("BLOCKED [acc=$account] ${cur.javaClass.simpleName} offline=n/a caller=${findCallerHint()}")
                    return true
                }

                if (dontRead && isReadReceiptRequest(cur)) {
                    if (consumeWhitelisted(req) || (cur !== req && consumeWhitelisted(cur))) {
                        if (isInTraceWindow(account)) {
                            traceLog("PASSED [acc=$account] ${cur.javaClass.simpleName} (whitelisted)")
                        }
                        return false
                    }
                    traceLog("BLOCKED [acc=$account] ${cur.javaClass.simpleName} offline=n/a caller=${findCallerHint()}")
                    return true
                }

                if (dontType && (cur is TLRPC.TL_messages_setTyping || cur is TLRPC.TL_messages_setEncryptedTyping)) {
                    traceLog("BLOCKED [acc=$account] ${cur.javaClass.simpleName} offline=n/a caller=${findCallerHint()}")
                    return true
                }

                if (dontStories && (cur is TL_stories.TL_stories_readStories || cur is TL_stories.TL_stories_incrementStoryViews)) {
                    traceLog("BLOCKED [acc=$account] ${cur.javaClass.simpleName} offline=n/a caller=${findCallerHint()}")
                    return true
                }
            }
        }

        if (isInTraceWindow(account)) {
            val inner = chain.last()
            if (isTraceablePassedRequest(inner)) {
                val offlineFlag = extractUpdateStatusOffline(inner)
                val suffix = if (offlineFlag != null) " offline=$offlineFlag" else ""
                traceLog("PASSED [acc=$account] ${inner.javaClass.simpleName}$suffix")
            }
        }
        return false
    }

    /**
     * Low-level serialized byte barrier invoked right before native_sendRequest.
     * Does NOT consume whitelisted read receipts; catches direct or wrapped
     * account.updateStatus(offline=false and non-whitelisted offline=true),
     * updateDeviceLocked, and saveDraft.
     */
    @JvmStatic
    fun shouldBlockSerializedRequest(account: Int, buffer: NativeByteBuffer?): Boolean =
        shouldBlockSerializedRequest(account, null, buffer)

    @JvmStatic
    fun shouldBlockSerializedRequest(account: Int, req: TLObject?, buffer: NativeByteBuffer?): Boolean {
        val allowWhitelistedOffline = req != null && consumeWhitelistedOfflineStatus(req)
        if (buffer == null || !isGhostActive()) return false
        val hideOnline = BalgramConfig.isAyuGhostDontSendOnline()
        val dontType = BalgramConfig.isAyuGhostDontSendTyping()
        if (!hideOnline && !dontType) return false
        val savedPos = buffer.position()
        if (savedPos < 4) return false
        return try {
            buffer.position(0)
            val blockReason = inspectSerializedBlocked(buffer, savedPos, hideOnline, dontType, allowWhitelistedOffline, 0)
            if (blockReason != BLOCK_NONE) {
                when (blockReason) {
                    BLOCK_STATUS_ONLINE -> {
                        traceLog("BLOCKED [acc=$account] updateStatus offline=false serialized(0x${Integer.toHexString(CONSTRUCTOR_UPDATE_STATUS)}) caller=native_buffer")
                        if (hideOnline) {
                            cancelPendingOnlineStatusRequests(account)
                        }
                    }
                    BLOCK_STATUS_OFFLINE -> {
                        traceLog("BLOCKED [acc=$account] updateStatus offline=true serialized(0x${Integer.toHexString(CONSTRUCTOR_UPDATE_STATUS)}) caller=native_buffer")
                    }
                    BLOCK_DEVICE_LOCKED -> {
                        traceLog("BLOCKED [acc=$account] updateDeviceLocked serialized(0x${Integer.toHexString(CONSTRUCTOR_UPDATE_DEVICE_LOCKED)}) caller=native_buffer")
                    }
                    BLOCK_SAVE_DRAFT -> {
                        traceLog("BLOCKED [acc=$account] saveDraft serialized(0x${Integer.toHexString(TLRPC.TL_messages_saveDraft.constructor)}) caller=native_buffer")
                    }
                }
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        } finally {
            try {
                buffer.position(savedPos)
            } catch (_: Throwable) {
            }
        }
    }

    private fun inspectSerializedBlocked(
        buffer: NativeByteBuffer,
        end: Int,
        hideOnline: Boolean,
        dontType: Boolean,
        allowWhitelistedOffline: Boolean,
        depth: Int
    ): Int {
        if (depth > 8 || buffer.position() + 4 > end) return BLOCK_NONE
        return when (val ctor = buffer.readInt32(true)) {
            CONSTRUCTOR_UPDATE_STATUS -> {
                if (!hideOnline || buffer.position() + 4 > end) return BLOCK_NONE
                when (buffer.readInt32(true)) {
                    CONSTRUCTOR_BOOL_FALSE -> BLOCK_STATUS_ONLINE
                    CONSTRUCTOR_BOOL_TRUE -> {
                        if (depth == 0 && allowWhitelistedOffline) BLOCK_NONE else BLOCK_STATUS_OFFLINE
                    }
                    else -> BLOCK_STATUS_OFFLINE
                }
            }
            CONSTRUCTOR_UPDATE_DEVICE_LOCKED -> {
                if (hideOnline) BLOCK_DEVICE_LOCKED else BLOCK_NONE
            }
            TLRPC.TL_messages_saveDraft.constructor -> {
                if (hideOnline || dontType) BLOCK_SAVE_DRAFT else BLOCK_NONE
            }
            CONSTRUCTOR_INVOKE_WITH_LAYER -> {
                if (!skipBytes(buffer, end, 4)) return BLOCK_NONE
                inspectSerializedBlocked(buffer, end, hideOnline, dontType, false, depth + 1)
            }
            CONSTRUCTOR_INVOKE_AFTER_MSG, CONSTRUCTOR_INVOKE_WITH_TAKEOUT -> {
                if (!skipBytes(buffer, end, 8)) return BLOCK_NONE
                inspectSerializedBlocked(buffer, end, hideOnline, dontType, false, depth + 1)
            }
            CONSTRUCTOR_INVOKE_AFTER_MSGS -> {
                if (buffer.position() + 8 > end) return BLOCK_NONE
                if (buffer.readInt32(true) != CONSTRUCTOR_VECTOR) return BLOCK_NONE
                val count = buffer.readInt32(true)
                if (count < 0 || count > 1024 || !skipBytes(buffer, end, count * 8)) return BLOCK_NONE
                inspectSerializedBlocked(buffer, end, hideOnline, dontType, false, depth + 1)
            }
            CONSTRUCTOR_INVOKE_WITHOUT_UPDATES -> {
                inspectSerializedBlocked(buffer, end, hideOnline, dontType, false, depth + 1)
            }
            CONSTRUCTOR_INVOKE_WITH_MESSAGES_RANGE -> {
                if (buffer.position() + 12 > end) return BLOCK_NONE
                if (buffer.readInt32(true) != CONSTRUCTOR_MESSAGE_RANGE) return BLOCK_NONE
                if (!skipBytes(buffer, end, 8)) return BLOCK_NONE
                inspectSerializedBlocked(buffer, end, hideOnline, dontType, false, depth + 1)
            }
            CONSTRUCTOR_INIT_CONNECTION -> {
                if (buffer.position() + 8 > end) return BLOCK_NONE
                val flags = buffer.readInt32(true)
                if (!skipBytes(buffer, end, 4)) return BLOCK_NONE // api_id
                repeat(6) {
                    if (!skipTlString(buffer, end)) return BLOCK_NONE
                }
                if ((flags and 1) != 0) {
                    if (!skipBytes(buffer, end, 4)) return BLOCK_NONE // inputClientProxy constructor
                    if (!skipTlString(buffer, end)) return BLOCK_NONE // address
                    if (!skipBytes(buffer, end, 4)) return BLOCK_NONE // port
                }
                if ((flags and 2) != 0) {
                    if (!skipJsonValue(buffer, end, 0)) return BLOCK_NONE
                }
                inspectSerializedBlocked(buffer, end, hideOnline, dontType, false, depth + 1)
            }
            else -> {
                if (ctor == CONSTRUCTOR_BOOL_TRUE) BLOCK_NONE else BLOCK_NONE
            }
        }
    }

    private fun skipBytes(buffer: NativeByteBuffer, end: Int, count: Int): Boolean {
        val pos = buffer.position()
        if (count < 0 || pos + count > end) return false
        buffer.position(pos + count)
        return true
    }

    private fun skipTlString(buffer: NativeByteBuffer, end: Int): Boolean {
        val pos = buffer.position()
        if (pos + 1 > end) return false
        val first = buffer.getIntFromByte(buffer.readByte(true))
        val len: Int
        val headerSize: Int
        if (first <= 253) {
            len = first
            headerSize = 1
        } else if (first == 254) {
            if (pos + 4 > end) return false
            val b1 = buffer.getIntFromByte(buffer.readByte(true))
            val b2 = buffer.getIntFromByte(buffer.readByte(true))
            val b3 = buffer.getIntFromByte(buffer.readByte(true))
            len = b1 or (b2 shl 8) or (b3 shl 16)
            headerSize = 4
        } else {
            return false
        }
        val total = len + headerSize
        val padded = if (total % 4 == 0) total else total + (4 - (total % 4))
        val target = pos + padded
        if (target < pos || target > end) return false
        buffer.position(target)
        return true
    }

    private fun skipJsonValue(buffer: NativeByteBuffer, end: Int, depth: Int): Boolean {
        if (depth > 8 || buffer.position() + 4 > end) return false
        return when (buffer.readInt32(true)) {
            CONSTRUCTOR_JSON_NULL -> true
            CONSTRUCTOR_JSON_BOOL -> skipBytes(buffer, end, 4)
            CONSTRUCTOR_JSON_NUMBER -> skipBytes(buffer, end, 8)
            CONSTRUCTOR_JSON_STRING -> skipTlString(buffer, end)
            CONSTRUCTOR_JSON_ARRAY -> {
                if (buffer.position() + 8 > end || buffer.readInt32(true) != CONSTRUCTOR_VECTOR) return false
                val count = buffer.readInt32(true)
                if (count < 0 || count > 256) return false
                for (i in 0 until count) {
                    if (!skipJsonValue(buffer, end, depth + 1)) return false
                }
                true
            }
            CONSTRUCTOR_JSON_OBJECT -> {
                if (buffer.position() + 8 > end || buffer.readInt32(true) != CONSTRUCTOR_VECTOR) return false
                val count = buffer.readInt32(true)
                if (count < 0 || count > 256) return false
                for (i in 0 until count) {
                    if (buffer.position() + 4 > end || buffer.readInt32(true) != CONSTRUCTOR_JSON_OBJECT_VALUE) return false
                    if (!skipTlString(buffer, end)) return false
                    if (!skipJsonValue(buffer, end, depth + 1)) return false
                }
                true
            }
            else -> false
        }
    }

    private fun isReadReceiptRequest(req: TLObject): Boolean {
        return req is TLRPC.TL_messages_readHistory ||
            req is TLRPC.TL_channels_readHistory ||
            req is TLRPC.TL_messages_readDiscussion ||
            req is TLRPC.TL_messages_readMessageContents ||
            req is TLRPC.TL_channels_readMessageContents ||
            req is TLRPC.TL_messages_readEncryptedHistory ||
            req is TLRPC.TL_messages_readMentions ||
            req is TLRPC.TL_messages_readReactions ||
            req is TLRPC.TL_messages_readSavedHistory ||
            req is TLRPC.TL_messages_readPollVotes
    }

    @JvmStatic
    fun isGhostActive(): Boolean {
        BalgramConfig.ensureInitialized()
        return BalgramConfig.isInitialized() &&
            BalgramConfig.isPrivacyEngineEnabled() &&
            BalgramConfig.isAyuGhostEnabled()
    }

    @JvmStatic
    fun isGhostActive(account: Int): Boolean =
        isValidAccount(account) && isGhostActive()

    @JvmStatic
    fun shouldHideOwnOnline(): Boolean {
        val active = isGhostActive() && BalgramConfig.isAyuGhostDontSendOnline()
        if (BalgramConfig.isInitialized() && lastGhostToggleState == null) {
            synchronized(this) {
                if (lastGhostToggleState == null) {
                    lastGhostToggleState = active
                }
            }
        }
        return active
    }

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
        if (!BalgramConfig.isInitialized() || !isValidAccount(account)) return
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
        if (req == null || !BalgramConfig.isInitialized() || !isValidAccount(account)) return
        val inner = collectRequestChain(req).last()
        val offlineFlag = extractUpdateStatusOffline(inner)
        if (offlineFlag != null) {
            recordRealStatusSent(account, offlineFlag)
            return
        }
        if (!isOnlineTriggeringRequest(inner)) return
        val nowSec = ConnectionsManager.getInstance(account).currentTime
        if (nowSec <= 0) return
        lastOnlineActionSec[account] = nowSec
        val pendingExpires = pendingServerOnlineExpires.remove(account) ?: 0
        val targetUntil = if (pendingExpires > nowSec) pendingExpires else nowSec + ONLINE_WINDOW_SEC
        setRealOnlineUntil(account, maxOf(getRealOnlineUntil(account), targetUntil))
        setRealLastOnline(account, nowSec)
        if (shouldHideOwnOnline()) {
            notifyOwnStatusChanged(account)
            // Return to offline once after an explicit user action that puts the account online
            val runnable = object : Runnable {
                override fun run() {
                    pendingAfterSendRunnables.remove(account, this)
                    if (shouldHideOwnOnline()) {
                        sendOfflinePacketNow(account, "after_send", requireConnected = true)
                    }
                }
            }
            val prev = pendingAfterSendRunnables.put(account, runnable)
            if (prev != null) {
                AndroidUtilities.cancelRunOnUIThread(prev)
            }
            AndroidUtilities.runOnUIThread(runnable, AFTER_SEND_OFFLINE_DELAY_MS)
        }
    }

    @JvmStatic
    fun recordOwnServerStatus(account: Int, status: TLRPC.UserStatus?) {
        if (!BalgramConfig.isInitialized() || !isValidAccount(account) || status == null) return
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
        if (BalgramConfig.isInitialized() && isValidAccount(account)) {
            BalgramConfig.getInt(KEY_REAL_LAST_ONLINE_PREFIX + account, 0)
        } else {
            0
        }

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
        if (!shouldHideOwnOnline() || user == null || !isValidAccount(account)) return null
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
        val chain = collectRequestChain(req)
        val hideOnline = BalgramConfig.isAyuGhostDontSendOnline()
        val dontRead = BalgramConfig.isAyuGhostDontReadMessages()
        val dontType = BalgramConfig.isAyuGhostDontSendTyping()
        val dontStories = BalgramConfig.isAyuGhostDontReadStories()

        for (cur in chain) {
            val offlineFlag = extractUpdateStatusOffline(cur)
            if (offlineFlag != null) {
                if (hideOnline) {
                    if (allowWhitelistedOfflineAtObjectLevel(req, cur, offlineFlag)) {
                        continue
                    }
                    return true
                }
                continue
            }
            if (hideOnline && cur is TL_account.updateDeviceLocked) {
                return true
            }
            if ((hideOnline || dontType) && cur is TLRPC.TL_messages_saveDraft) {
                return true
            }
            if (dontRead && isReadReceiptRequest(cur)) {
                if (consumeWhitelisted(req) || (cur !== req && consumeWhitelisted(cur))) {
                    return false
                }
                return true
            }
            if (dontType && (cur is TLRPC.TL_messages_setTyping || cur is TLRPC.TL_messages_setEncryptedTyping)) {
                return true
            }
            if (dontStories && (cur is TL_stories.TL_stories_readStories || cur is TL_stories.TL_stories_incrementStoryViews)) {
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
        if (!isGhostActive() || !BalgramConfig.isAyuGhostMarkReadOnInteract() || !isValidActivatedAccount(account)) {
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
            ConnectionsManager.getInstance(account).sendRequest(req) { _, error ->
                consumeWhitelisted(req)
                if (error == null && shouldHideOwnOnline()) {
                    sendOfflinePacketNow(account, "after_interact", requireConnected = true)
                }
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
