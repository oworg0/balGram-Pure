package com.balgram.pure.business

import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.ayu.AyuGhostManager
import com.balgram.pure.i18n.BalgramLocale
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ChatActivity
import java.net.URLEncoder
import java.util.Calendar
import java.util.Locale
import java.util.UUID

/**
 * Fully client-side Local Telegram Business engine.
 * Operates strictly on-device without server Premium requirements.
 *
 * Modules:
 * 1. Quick Replies (/cmd -> template text, plus automatic /card when business card is filled)
 * 2. Greeting Message (one-time auto-reply in fresh private chats)
 * 3. Away Message (schedule & per-peer cooldown auto-reply in fresh private chats)
 * 4. Business Chat Links (https://t.me/<username>?text=...)
 * 5. Business Card & Hours (formatted text copy + automatic /card shortcut)
 */
object BalgramBusinessManager {

    private const val MAX_MESSAGE_AGE_SECONDS = 60L
    private const val FUTURE_CLOCK_SKEW_SECONDS = 120L
    private const val TELEGRAM_SERVICE_ID = 777000L
    private const val TELEGRAM_REPLIES_ID = 42777L
    private const val MAX_DEDUP_KEYS = 256

    val COOLDOWN_OPTIONS_HOURS = intArrayOf(1, 4, 12, 24)

    data class QuickReply(
        val id: String,
        val command: String,
        val text: String,
        val isAutoCard: Boolean = false
    )

    data class ChatLink(
        val id: String,
        val title: String,
        val text: String
    ) {
        fun buildUrl(username: String): String {
            val cleanUser = username.trim().removePrefix("@")
            val encoded = try {
                URLEncoder.encode(text, "UTF-8").replace("+", "%20")
            } catch (_: Throwable) {
                ""
            }
            return if (encoded.isEmpty()) {
                "https://t.me/$cleanUser"
            } else {
                "https://t.me/$cleanUser?text=$encoded"
            }
        }
    }

    data class BusinessCard(
        val name: String = "",
        val workHours: String = "",
        val contacts: String = ""
    ) {
        fun isFilled(): Boolean =
            name.isNotBlank() || workHours.isNotBlank() || contacts.isNotBlank()

        fun formatText(): String {
            val lines = ArrayList<String>(3)
            if (name.isNotBlank()) lines.add(name.trim())
            if (workHours.isNotBlank()) {
                lines.add("${BalgramLocale.tr("Часы работы", "Hours")}: ${workHours.trim()}")
            }
            if (contacts.isNotBlank()) {
                lines.add("${BalgramLocale.tr("Контакты", "Contacts")}: ${contacts.trim()}")
            }
            return lines.joinToString("\n")
        }
    }

    data class GreetingConfig(
        val enabled: Boolean = false,
        val text: String = "",
        val excludeContacts: Boolean = true
    )

    data class AwayConfig(
        val enabled: Boolean = false,
        val text: String = "",
        val alwaysOn: Boolean = false,
        val startMinutes: Int = 22 * 60, // 22:00
        val endMinutes: Int = 9 * 60,    // 09:00
        val cooldownHours: Int = 4,
        val excludeContacts: Boolean = true
    )

    data class BusinessData(
        val quickReplies: List<QuickReply> = emptyList(),
        val greeting: GreetingConfig = GreetingConfig(),
        val away: AwayConfig = AwayConfig(),
        val chatLinks: List<ChatLink> = emptyList(),
        val card: BusinessCard = BusinessCard()
    )

    private val lock = Any()

    @Volatile
    private var cachedData: BusinessData? = null

    private val greetedByAccount = HashMap<Int, MutableSet<Long>>()
    private val awaySentByAccount = HashMap<Int, MutableMap<Long, Long>>()
    private var stateLoaded = false
    private val handledMessageKeys = object : LinkedHashMap<String, Boolean>(64, 0.75f, false) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Boolean>?): Boolean {
            return size > MAX_DEDUP_KEYS
        }
    }

    @JvmStatic
    fun isEnabled(): Boolean =
        BalgramConfig.isInitialized() && BalgramConfig.isLocalBusinessEnabled()

    @JvmStatic
    fun isGhostBlockingAutoReplies(): Boolean {
        return AyuGhostManager.isGhostActive() &&
            (BalgramConfig.isAyuGhostDontSendOnline() || BalgramConfig.isAyuGhostSendScheduled())
    }

    @JvmStatic
    fun getStatusSummary(): String {
        if (!isEnabled()) return BalgramLocale.tr("Выкл.", "Off")
        val d = getData()
        var active = 0
        if (d.quickReplies.isNotEmpty() || d.card.isFilled()) active++
        if (d.greeting.enabled && d.greeting.text.isNotBlank()) active++
        if (d.away.enabled && d.away.text.isNotBlank()) active++
        if (d.chatLinks.isNotEmpty()) active++
        if (d.card.isFilled()) active++
        return if (active > 0) "$active/5" else BalgramLocale.tr("Вкл.", "On")
    }

    fun normalizeCommand(raw: String): String {
        val cleaned = raw.trim()
            .lowercase(Locale.ROOT)
            .replace(Regex("\\s+"), "_")
            .removePrefix("/")
        return if (cleaned.isEmpty()) "" else "/$cleaned"
    }

    fun formatMinutes(minutes: Int): String {
        val norm = ((minutes % 1440) + 1440) % 1440
        val h = norm / 60
        val m = norm % 60
        return String.format(Locale.US, "%02d:%02d", h, m)
    }

    fun formatCooldown(hours: Int): String {
        return BalgramLocale.tr("$hours ч", "${hours}h")
    }

    private fun defaultGreetingText(): String = BalgramLocale.tr(
        "Здравствуйте! Спасибо за сообщение — скоро отвечу.",
        "Hello! Thanks for reaching out — I'll reply shortly."
    )

    private fun defaultAwayText(): String = BalgramLocale.tr(
        "Сейчас я не на месте. Отвечу, как только вернусь.",
        "I'm currently away and will reply as soon as I'm back."
    )

    private fun createInitialSeedData(): BusinessData {
        val replies = listOf(
            QuickReply(
                id = UUID.randomUUID().toString(),
                command = "/hi",
                text = BalgramLocale.tr(
                    "Привет! Чем могу помочь?",
                    "Hi! How can I help?"
                )
            ),
            QuickReply(
                id = UUID.randomUUID().toString(),
                command = "/price",
                text = BalgramLocale.tr(
                    "Стоимость зависит от задачи — опишите детали, и я сориентирую.",
                    "Pricing depends on scope — share the details and I'll send a quote."
                )
            ),
            QuickReply(
                id = UUID.randomUUID().toString(),
                command = "/pay",
                text = BalgramLocale.tr(
                    "Реквизиты для оплаты отправлю после согласования заказа.",
                    "I'll share payment details once we confirm the order."
                )
            )
        )
        return BusinessData(
            quickReplies = replies,
            greeting = GreetingConfig(enabled = false, text = defaultGreetingText(), excludeContacts = true),
            away = AwayConfig(enabled = false, text = defaultAwayText(), alwaysOn = false, startMinutes = 22 * 60, endMinutes = 9 * 60, cooldownHours = 4, excludeContacts = true),
            chatLinks = emptyList(),
            card = BusinessCard()
        )
    }

    fun getData(): BusinessData {
        cachedData?.let { return it }
        synchronized(lock) {
            cachedData?.let { return it }
            val loaded = loadDataLocked()
            cachedData = loaded
            return loaded
        }
    }

    private fun loadDataLocked(): BusinessData {
        if (!BalgramConfig.isInitialized()) return BusinessData()
        if (!BalgramConfig.contains(BalgramConfig.KEY_LOCAL_BUSINESS_DATA_JSON)) {
            val seed = createInitialSeedData()
            persistDataLocked(seed)
            return seed
        }
        val raw = BalgramConfig.getLocalBusinessDataJson().trim()
        if (raw.isEmpty()) return BusinessData()
        return try {
            val root = JSONObject(raw)
            val replies = ArrayList<QuickReply>()
            val arrReplies = root.optJSONArray("quickReplies")
            if (arrReplies != null) {
                for (i in 0 until arrReplies.length()) {
                    val o = arrReplies.optJSONObject(i) ?: continue
                    val cmd = normalizeCommand(o.optString("command"))
                    val txt = o.optString("text")
                    if (cmd.isNotEmpty() && txt.isNotEmpty()) {
                        replies.add(
                            QuickReply(
                                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                                command = cmd,
                                text = txt
                            )
                        )
                    }
                }
            }

            val greetObj = root.optJSONObject("greeting")
            val greeting = GreetingConfig(
                enabled = greetObj?.optBoolean("enabled", false) ?: false,
                text = greetObj?.optString("text", defaultGreetingText()) ?: defaultGreetingText(),
                excludeContacts = greetObj?.optBoolean("excludeContacts", true) ?: true
            )

            val awayObj = root.optJSONObject("away")
            val rawCooldown = awayObj?.optInt("cooldownHours", 4) ?: 4
            val validCooldown = if (COOLDOWN_OPTIONS_HOURS.contains(rawCooldown)) rawCooldown else 4
            val away = AwayConfig(
                enabled = awayObj?.optBoolean("enabled", false) ?: false,
                text = awayObj?.optString("text", defaultAwayText()) ?: defaultAwayText(),
                alwaysOn = awayObj?.optBoolean("alwaysOn", false) ?: false,
                startMinutes = (awayObj?.optInt("startMinutes", 22 * 60) ?: (22 * 60)).coerceIn(0, 1439),
                endMinutes = (awayObj?.optInt("endMinutes", 9 * 60) ?: (9 * 60)).coerceIn(0, 1439),
                cooldownHours = validCooldown,
                excludeContacts = awayObj?.optBoolean("excludeContacts", true) ?: true
            )

            val links = ArrayList<ChatLink>()
            val arrLinks = root.optJSONArray("chatLinks")
            if (arrLinks != null) {
                for (i in 0 until arrLinks.length()) {
                    val o = arrLinks.optJSONObject(i) ?: continue
                    val title = o.optString("title").trim()
                    val text = o.optString("text")
                    if (title.isNotEmpty() || text.isNotBlank()) {
                        links.add(
                            ChatLink(
                                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                                title = title.ifEmpty { BalgramLocale.tr("Ссылка", "Link") },
                                text = text
                            )
                        )
                    }
                }
            }

            val cardObj = root.optJSONObject("card")
            val card = BusinessCard(
                name = cardObj?.optString("name", "") ?: "",
                workHours = cardObj?.optString("workHours", "") ?: "",
                contacts = cardObj?.optString("contacts", "") ?: ""
            )

            BusinessData(
                quickReplies = replies,
                greeting = greeting,
                away = away,
                chatLinks = links,
                card = card
            )
        } catch (_: Throwable) {
            BusinessData(
                greeting = GreetingConfig(text = defaultGreetingText()),
                away = AwayConfig(text = defaultAwayText())
            )
        }
    }

    private fun persistDataLocked(data: BusinessData) {
        if (!BalgramConfig.isInitialized()) return
        val root = JSONObject()

        val repliesArr = JSONArray()
        for (r in data.quickReplies) {
            repliesArr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("command", r.command)
                    .put("text", r.text)
            )
        }
        root.put("quickReplies", repliesArr)

        root.put(
            "greeting",
            JSONObject()
                .put("enabled", data.greeting.enabled)
                .put("text", data.greeting.text)
                .put("excludeContacts", data.greeting.excludeContacts)
        )

        root.put(
            "away",
            JSONObject()
                .put("enabled", data.away.enabled)
                .put("text", data.away.text)
                .put("alwaysOn", data.away.alwaysOn)
                .put("startMinutes", data.away.startMinutes)
                .put("endMinutes", data.away.endMinutes)
                .put("cooldownHours", data.away.cooldownHours)
                .put("excludeContacts", data.away.excludeContacts)
        )

        val linksArr = JSONArray()
        for (l in data.chatLinks) {
            linksArr.put(
                JSONObject()
                    .put("id", l.id)
                    .put("title", l.title)
                    .put("text", l.text)
            )
        }
        root.put("chatLinks", linksArr)

        root.put(
            "card",
            JSONObject()
                .put("name", data.card.name)
                .put("workHours", data.card.workHours)
                .put("contacts", data.card.contacts)
        )

        BalgramConfig.setLocalBusinessDataJson(root.toString())
    }

    fun updateData(transform: (BusinessData) -> BusinessData): BusinessData {
        synchronized(lock) {
            val current = cachedData ?: loadDataLocked()
            val updated = transform(current)
            cachedData = updated
            persistDataLocked(updated)
            return updated
        }
    }

    // --- Quick Replies CRUD ---
    fun upsertQuickReply(id: String?, rawCommand: String, rawText: String): Boolean {
        val cmd = normalizeCommand(rawCommand)
        val txt = rawText.trim()
        if (cmd.isEmpty() || txt.isEmpty()) return false
        updateData { data ->
            val list = data.quickReplies.toMutableList()
            val targetId = id ?: UUID.randomUUID().toString()
            val idx = list.indexOfFirst { it.id == targetId || it.command == cmd }
            val entry = QuickReply(targetId, cmd, txt)
            if (idx >= 0) {
                list[idx] = entry
            } else {
                list.add(entry)
            }
            data.copy(quickReplies = list)
        }
        return true
    }

    fun deleteQuickReply(id: String) {
        updateData { data ->
            data.copy(quickReplies = data.quickReplies.filterNot { it.id == id })
        }
    }

    // --- Chat Links CRUD ---
    fun upsertChatLink(id: String?, title: String, text: String): Boolean {
        val cleanTitle = title.trim().ifEmpty { BalgramLocale.tr("Новая ссылка", "New link") }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return false
        updateData { data ->
            val list = data.chatLinks.toMutableList()
            val targetId = id ?: UUID.randomUUID().toString()
            val idx = list.indexOfFirst { it.id == targetId }
            val entry = ChatLink(targetId, cleanTitle, cleanText)
            if (idx >= 0) {
                list[idx] = entry
            } else {
                list.add(entry)
            }
            data.copy(chatLinks = list)
        }
        return true
    }

    fun deleteChatLink(id: String) {
        updateData { data ->
            data.copy(chatLinks = data.chatLinks.filterNot { it.id == id })
        }
    }

    // --- Quick Replies Matching for ChatActivity ---
    @JvmStatic
    fun getMatchingQuickReplies(rawInput: CharSequence?): List<QuickReply> {
        if (!isEnabled() || rawInput == null) return emptyList()
        val s = rawInput.toString()
        if (!s.startsWith("/") || s.contains('\n') || s.contains(' ')) return emptyList()
        val query = s.lowercase(Locale.ROOT)
        val data = getData()
        val all = ArrayList<QuickReply>(data.quickReplies.size + 1)
        all.addAll(data.quickReplies)
        if (data.card.isFilled() && all.none { it.command == "/card" }) {
            all.add(
                QuickReply(
                    id = "__auto_card__",
                    command = "/card",
                    text = data.card.formatText(),
                    isAutoCard = true
                )
            )
        }
        return all.filter { it.command.startsWith(query) }
    }

    // --- Runtime State (greeted users + away cooldowns) ---
    private fun ensureStateLoadedLocked() {
        if (stateLoaded) return
        stateLoaded = true
        if (!BalgramConfig.isInitialized()) return
        val raw = BalgramConfig.getLocalBusinessStateJson().trim()
        if (raw.isEmpty()) return
        try {
            val root = JSONObject(raw)
            val greetedObj = root.optJSONObject("greeted")
            if (greetedObj != null) {
                val keys = greetedObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val acct = key.toIntOrNull() ?: continue
                    val arr = greetedObj.optJSONArray(key) ?: continue
                    val set = HashSet<Long>(arr.length())
                    for (i in 0 until arr.length()) {
                        val uid = arr.optLong(i, 0L)
                        if (uid > 0L) set.add(uid)
                    }
                    greetedByAccount[acct] = set
                }
            }
            val awayObj = root.optJSONObject("awaySent")
            if (awayObj != null) {
                val keys = awayObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val acct = key.toIntOrNull() ?: continue
                    val peers = awayObj.optJSONObject(key) ?: continue
                    val map = HashMap<Long, Long>()
                    val peerKeys = peers.keys()
                    while (peerKeys.hasNext()) {
                        val pk = peerKeys.next()
                        val uid = pk.toLongOrNull() ?: continue
                        val ts = peers.optLong(pk, 0L)
                        if (uid > 0L && ts > 0L) map[uid] = ts
                    }
                    awaySentByAccount[acct] = map
                }
            }
        } catch (_: Throwable) {
        }
    }

    private fun persistStateLocked() {
        if (!BalgramConfig.isInitialized()) return
        val root = JSONObject()

        val greetedObj = JSONObject()
        for ((acct, set) in greetedByAccount) {
            val arr = JSONArray()
            for (uid in set) arr.put(uid)
            greetedObj.put(acct.toString(), arr)
        }
        root.put("greeted", greetedObj)

        val awayObj = JSONObject()
        for ((acct, map) in awaySentByAccount) {
            val peers = JSONObject()
            for ((uid, ts) in map) peers.put(uid.toString(), ts)
            awayObj.put(acct.toString(), peers)
        }
        root.put("awaySent", awayObj)

        BalgramConfig.setLocalBusinessStateJson(root.toString())
    }

    fun getGreetedCount(account: Int): Int {
        synchronized(lock) {
            ensureStateLoadedLocked()
            return greetedByAccount[account]?.size ?: 0
        }
    }

    fun resetGreetedUsers(account: Int) {
        synchronized(lock) {
            ensureStateLoadedLocked()
            greetedByAccount.remove(account)
            persistStateLocked()
        }
    }

    fun getActiveUsername(account: Int): String? {
        val user = UserConfig.getInstance(account).currentUser ?: return null
        val publicUsername = UserObject.getPublicUsername(user)
        if (!publicUsername.isNullOrBlank()) return publicUsername
        val raw = user.username
        return raw?.takeIf { it.isNotBlank() }
    }

    private fun isWithinSchedule(away: AwayConfig, calendar: Calendar): Boolean {
        if (away.alwaysOn) return true
        val start = away.startMinutes.coerceIn(0, 1439)
        val end = away.endMinutes.coerceIn(0, 1439)
        if (start == end) return true
        val nowMin = calendar.get(Calendar.HOUR_OF_DAY) * 60 + calendar.get(Calendar.MINUTE)
        return if (start < end) {
            nowMin in start until end
        } else {
            // Overnight interval (e.g., 22:00 -> 09:00)
            nowMin >= start || nowMin < end
        }
    }

    /**
     * Hook called from MessagesController.updateInterfaceWithMessages(...) after didReceiveNewMessages.
     * Enforces strict safety checks:
     * - Private human dialogs only (no groups, channels, bots, Saved Messages, service chats)
     * - Incoming non-service messages only (never outgoing, never loops)
     * - Fresh messages only (<= 60s old)
     * - Pauses automatically when Ghost Mode hides online status or delays sending
     */
    @JvmStatic
    fun onNewMessages(
        account: Int,
        dialogId: Long,
        messages: ArrayList<MessageObject>?,
        scheduled: Boolean,
        mode: Int
    ) {
        if (!isEnabled() || scheduled || mode != ChatActivity.MODE_DEFAULT) return
        if (messages.isNullOrEmpty() || dialogId <= 0L) return
        if (dialogId == TELEGRAM_SERVICE_ID || dialogId == TELEGRAM_REPLIES_ID) return
        if (isGhostBlockingAutoReplies()) return

        val selfId = UserConfig.getInstance(account).clientUserId
        if (dialogId == selfId) return

        val data = getData()
        val greetActive = data.greeting.enabled && data.greeting.text.isNotBlank()
        val awayActive = data.away.enabled && data.away.text.isNotBlank()
        if (!greetActive && !awayActive) return

        val user: TLRPC.User = MessagesController.getInstance(account).getUser(dialogId) ?: return
        if (user.bot || user.self || UserObject.isUserSelf(user) || user.deleted) return
        if (MessagesController.isSupportUser(user) || UserObject.isReplyUser(user)) return

        val nowSec = try {
            ConnectionsManager.getInstance(account).currentTime.toLong()
        } catch (_: Throwable) {
            System.currentTimeMillis() / 1000L
        }.let { if (it > 0L) it else System.currentTimeMillis() / 1000L }

        var newestFreshIncoming: MessageObject? = null
        for (i in 0 until messages.size) {
            val m = messages[i] ?: continue
            val owner = m.messageOwner ?: continue
            if (m.isOut || m.isOutOwner || owner.out) continue
            if (m.id <= 0) continue
            if (owner.action != null) continue
            val msgDate = owner.date.toLong()
            val age = nowSec - msgDate
            if (age > MAX_MESSAGE_AGE_SECONDS || age < -FUTURE_CLOCK_SKEW_SECONDS) continue
            if (newestFreshIncoming == null || msgDate >= newestFreshIncoming.messageOwner.date.toLong()) {
                newestFreshIncoming = m
            }
        }
        val triggerMsg = newestFreshIncoming ?: return
        val dedupKey = "$account:$dialogId:${triggerMsg.id}"

        var replyTextToSend: String? = null
        val nowMs = System.currentTimeMillis()
        synchronized(lock) {
            if (handledMessageKeys.containsKey(dedupKey)) return
            handledMessageKeys[dedupKey] = true
            ensureStateLoadedLocked()

            // 1. Greeting message (one-time per userId)
            if (greetActive && !(data.greeting.excludeContacts && user.contact)) {
                val greeted = greetedByAccount.getOrPut(account) { HashSet() }
                if (!greeted.contains(dialogId)) {
                    greeted.add(dialogId)
                    persistStateLocked()
                    replyTextToSend = data.greeting.text.trim()
                }
            }

            // 2. Away message (schedule + per-user cooldown), never stacked with Greeting on same message
            if (replyTextToSend == null && awayActive && !(data.away.excludeContacts && user.contact)) {
                if (isWithinSchedule(data.away, Calendar.getInstance())) {
                    val cooldownMs = data.away.cooldownHours.toLong() * 3_600_000L
                    val sentMap = awaySentByAccount.getOrPut(account) { HashMap() }
                    val lastSent = sentMap[dialogId] ?: 0L
                    if (nowMs - lastSent >= cooldownMs) {
                        sentMap[dialogId] = nowMs
                        persistStateLocked()
                        replyTextToSend = data.away.text.trim()
                    }
                }
            }
        }

        val text = replyTextToSend?.takeIf { it.isNotEmpty() } ?: return
        AndroidUtilities.runOnUIThread {
            try {
                val params = SendMessagesHelper.SendMessageParams.of(
                    text, dialogId, null, null, null, true, null, null, null, true, 0, 0, null, false
                )
                SendMessagesHelper.getInstance(account).sendMessage(params)
            } catch (_: Throwable) {
            }
        }
    }
}
