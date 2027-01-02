package com.balgram.pure.badges

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.gid.GidScamBaseManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramRelayConfig
import com.balgram.pure.relay.DevAdminAuth
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.MessagesController
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.SimpleTextView
import org.telegram.ui.Components.AnimatedEmojiDrawable
import org.telegram.ui.Components.ChatAvatarContainer
import org.telegram.ui.Components.LayoutHelper
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Modular registry and presentation helper for balGram Pure brand badges (v1 + v2 schema).
 *
 * v1 format (backward-compatible):
 *   { "hash_or_id": "gold" }
 * v2 format:
 *   { "hash_or_id": { "type": "gold", "particle": 4, "hof": true, "hof_name": "Alex", "since": "2025-01" } }
 * or array form:
 *   { "badges": [ { "id": 123, "type": "gold", "particle": 4, "hof": true, "hof_name": "Alex", "since": "2025-01" } ] }
 */
object BalgramBadgeManager {

    private const val CACHE_DIR_NAME = "balgram_badges"
    private const val CACHE_FILE_NAME = "badges_registry.json"
    private const val MAX_REGISTRY_BYTES = 2 * 1024 * 1024
    private const val AUTO_REFRESH_INTERVAL_MS = 6L * 60L * 60L * 1000L
    private const val AUTO_REFRESH_OFFLINE_COOLDOWN_MS = 30L * 60L * 1000L
    private const val AUTO_REFRESH_STARTUP_DELAY_MS = 4_500L
    private const val STATUS_NO_URL = "code:no_url"
    private const val STATUS_UPDATED_PREFIX = "code:updated:"
    private const val STATUS_EMPTY = "code:empty"
    private const val STATUS_TOO_LARGE = "code:too_large"
    private const val STATUS_HTTP_PREFIX = "code:http:"
    private const val STATUS_CACHE_OFFLINE_PREFIX = "code:cache_offline:"
    private const val STATUS_OFFLINE = "code:offline"
    private const val BADGE_HASH_PREFIX = "balgram_pure_badge_v1:"
    private val HEX_HASH_REGEX = Regex("^[0-9a-f]{16,64}$")

    private const val LEGACY_RAW_REGISTRY_URL = "https://raw.githubusercontent.com/oworg0/balgram-pure/badges/badges.json"
    val DEFAULT_REGISTRY_URL: String = BalgramRelayConfig.buildUrl("/api/badges")

    data class BadgeEntry(
        val type: BadgeType,
        val particle: Int = 0,
        val hof: Boolean = false,
        val hofName: String = "",
        val since: String = "",
        val numericId: Long = 0L,
        val hash: String = "",
        val displayName: String = ""
    ) {
        val effectiveDisplayName: String
            get() = displayName.ifBlank { hofName }
    }

    data class ParsedRegistry(
        val numeric: Map<Long, BadgeEntry>,
        val hashed: Map<String, BadgeEntry>
    ) {
        val totalSize: Int get() = numeric.size + hashed.size
        val isEmpty: Boolean get() = numeric.isEmpty() && hashed.isEmpty()
        val isNotEmpty: Boolean get() = !isEmpty
    }

    fun interface Listener {
        fun onRegistryUpdated()
    }

    enum class BadgeType(
        val key: String,
        val colorArgb: Int,
        val isDonation: Boolean,
        val drawableRes: Int
    ) {
        DEVELOPER(
            key = "developer",
            colorArgb = 0xFF8B5CF6.toInt(),
            isDonation = false,
            drawableRes = R.drawable.ic_badge_developer
        ),
        SUPPORTER(
            key = "supporter",
            colorArgb = 0xFFF43F5E.toInt(),
            isDonation = false,
            drawableRes = R.drawable.ic_badge_supporter
        ),
        OFFICIAL(
            key = "official",
            colorArgb = 0xFF38BDF8.toInt(),
            isDonation = false,
            drawableRes = R.drawable.ic_badge_official
        ),
        GOLD(
            key = "gold",
            colorArgb = 0xFFE5B84B.toInt(),
            isDonation = true,
            drawableRes = R.drawable.ic_badge_gold
        ),
        DIAMOND(
            key = "diamond",
            colorArgb = 0xFF6AD5FF.toInt(),
            isDonation = true,
            drawableRes = R.drawable.ic_badge_diamond
        ),
        EMERALD(
            key = "emerald",
            colorArgb = 0xFF10B981.toInt(),
            isDonation = true,
            drawableRes = R.drawable.ic_badge_emerald
        );

        val title: String
            get() = when (this) {
                DEVELOPER -> BalgramLocale.tr("Разработчик", "Developer")
                SUPPORTER -> BalgramLocale.tr("Поддержавший разработку", "Supporter")
                OFFICIAL -> BalgramLocale.tr("Официальный ресурс", "Official")
                GOLD -> BalgramLocale.tr("Золото", "Gold")
                DIAMOND -> BalgramLocale.tr("Алмаз", "Diamond")
                EMERALD -> BalgramLocale.tr("Изумруд", "Emerald")
            }

        val description: String
            get() = when (this) {
                DEVELOPER -> BalgramLocale.tr("Участник разработки balGram Pure", "balGram Pure contributor")
                SUPPORTER -> BalgramLocale.tr("Помог в развитии balGram Pure", "Supported balGram Pure development")
                OFFICIAL -> BalgramLocale.tr("Официальный канал или бот balGram Pure", "Official balGram Pure channel or bot")
                GOLD, DIAMOND, EMERALD -> BalgramLocale.tr("Значок за вклад в развитие проекта", "Badge for supporting the project")
            }

        val isSupporterOrHigher: Boolean
            get() = this != OFFICIAL

        val isDonorOrDev: Boolean
            get() = this == GOLD || this == DIAMOND || this == EMERALD || this == DEVELOPER

        val maxParticleStyle: Int
            get() = when {
                isDonorOrDev -> BalgramBadgeDrawable.PARTICLE_AURORA
                this == SUPPORTER -> BalgramBadgeDrawable.PARTICLE_PULSE
                else -> BalgramBadgeDrawable.PARTICLE_NONE
            }

        companion object {
            @JvmStatic
            fun fromKey(raw: String?): BadgeType? {
                val normalized = raw?.trim()?.lowercase(Locale.ROOT) ?: return null
                return values().firstOrNull { it.key == normalized }
            }
        }
    }

    @JvmStatic
    fun particleTitle(style: Int): String = when (style.coerceIn(0, 6)) {
        0 -> BalgramLocale.tr("Стандарт", "Standard")
        1 -> BalgramLocale.tr("Искры", "Sparkles")
        2 -> BalgramLocale.tr("Орбита", "Orbit")
        3 -> BalgramLocale.tr("Пульс", "Pulse")
        4 -> BalgramLocale.tr("Кристаллы", "Shards")
        5 -> BalgramLocale.tr("Комета", "Comet")
        6 -> BalgramLocale.tr("Аврора", "Aurora")
        else -> BalgramLocale.tr("Стандарт", "Standard")
    }

    @JvmStatic
    fun particleDescription(style: Int): String = when (style.coerceIn(0, 6)) {
        0 -> BalgramLocale.tr("Чистый ореол без частиц", "Clean halo without particles")
        1 -> BalgramLocale.tr("Мерцающие 4-лучевые звёздочки", "Twinkling 4-point stars")
        2 -> BalgramLocale.tr("Две точки на плавной орбите", "Two glowing orbiting beads")
        3 -> BalgramLocale.tr("Дышащая аура в цвете роли", "Breathing role-colored aura")
        4 -> BalgramLocale.tr("Парящие переливающиеся грани", "Floating shimmering shards")
        5 -> BalgramLocale.tr("Световой шлейф по контуру", "Luminous contour comet trail")
        6 -> BalgramLocale.tr("Голографическое сияние и искры", "Holographic aurora & sparkles")
        else -> ""
    }

    @JvmStatic
    fun canUseParticle(type: BadgeType?, style: Int): Boolean {
        val s = style.coerceIn(0, 6)
        if (s == 0) return true
        if (type == null) return false
        return s <= type.maxParticleStyle
    }

    @JvmStatic
    fun isDonorOrDev(userId: Long): Boolean = getBadgeForUser(userId)?.isDonorOrDev == true

    @JvmStatic
    fun isSupporterOrHigher(userId: Long): Boolean = getBadgeForUser(userId)?.isSupporterOrHigher == true

    @JvmStatic
    fun isCurrentUserDonorOrDev(): Boolean {
        val uid = try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }
        return isDonorOrDev(uid)
    }

    @JvmStatic
    fun isCurrentUserSupporterOrHigher(): Boolean {
        val uid = try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }
        return isSupporterOrHigher(uid)
    }

    @JvmStatic
    fun isCurrentUserDeveloper(): Boolean {
        val uid = try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }
        return getBadgeForUser(uid) == BadgeType.DEVELOPER
    }

    private val localBadges: Map<Long, BadgeEntry> = emptyMap()

    @Volatile
    private var remoteBadges: Map<Long, BadgeEntry> = emptyMap()

    @Volatile
    private var remoteHashedBadges: Map<String, BadgeEntry> = emptyMap()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cacheFile: File? = null

    @Volatile
    private var isRefreshingFlag: Boolean = false

    @Volatile
    private var syncPercent: Int = 0

    @Volatile
    private var localDocUpdatedAtMs: Long = 0L

    private val registryWriteLock = Any()

    private val startupRefreshPending = java.util.concurrent.atomic.AtomicBoolean(false)

    private val listeners = CopyOnWriteArraySet<Listener>()

    private val dialogDrawableCache = HashMap<Int, Drawable>()

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-badges").apply { isDaemon = true }
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) l.onRegistryUpdated()
            try {
                NotificationCenter.getInstance(UserConfig.selectedAccount).postNotificationName(
                    NotificationCenter.updateInterfaces,
                    MessagesController.UPDATE_MASK_NAME or
                        MessagesController.UPDATE_MASK_CHAT_NAME or
                        MessagesController.UPDATE_MASK_EMOJI_STATUS
                )
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun isRefreshing(): Boolean = isRefreshingFlag

    @JvmStatic
    fun hasLoadedRegistry(): Boolean = remoteBadges.isNotEmpty() || remoteHashedBadges.isNotEmpty()

    @JvmStatic
    fun getSyncPercent(): Int {
        if (isRefreshingFlag) return syncPercent.coerceIn(0, 99)
        return if (hasLoadedRegistry()) 100 else syncPercent.coerceIn(0, 100)
    }

    @JvmStatic
    fun getSyncPercentLabel(): String {
        return if (isRefreshingFlag) {
            BalgramLocale.trFmt("Загрузка: %d%%", "Loading: %d%%", syncPercent.coerceIn(0, 99))
        } else {
            val p = if (hasLoadedRegistry()) 100 else syncPercent.coerceIn(0, 100)
            BalgramLocale.trFmt("Загружено: %d%%", "Loaded: %d%%", p)
        }
    }

    @JvmStatic
    fun getSyncStatusSubtitle(): String {
        val saved = if (BalgramConfig.isInitialized()) BalgramConfig.getBadgesLastStatus() else ""
        return when {
            isRefreshingFlag -> BalgramLocale.tr("Синхронизация значков…", "Syncing badges…")
            saved.startsWith(STATUS_UPDATED_PREFIX) -> BalgramLocale.tr("Синхронизировано", "Synced")
            saved == STATUS_TOO_LARGE -> BalgramLocale.tr("Ошибка обновления", "Refresh error")
            saved.startsWith(STATUS_HTTP_PREFIX) -> BalgramLocale.tr("Не удалось обновить", "Unable to refresh")
            saved.startsWith(STATUS_CACHE_OFFLINE_PREFIX) -> BalgramLocale.tr("Кэш · нет сети", "Cached · offline")
            saved == STATUS_OFFLINE -> BalgramLocale.tr("Нет сети", "Offline")
            saved == STATUS_EMPTY -> BalgramLocale.tr("Ожидание обновления", "Waiting for update")
            hasLoadedRegistry() -> BalgramLocale.tr("Готово к использованию", "Ready to use")
            else -> BalgramLocale.tr("Кэш отсутствует", "No cache yet")
        }
    }

    @JvmStatic
    fun getLocalBadgeCount(): Int = localBadges.size

    @JvmStatic
    fun getRemoteBadgeCount(): Int = remoteBadges.size + remoteHashedBadges.size

    @JvmStatic
    fun getTotalBadgeCount(): Int {
        val hashedCount = remoteHashedBadges.size
        if (localBadges.isEmpty()) return remoteBadges.size + hashedCount
        if (remoteBadges.isEmpty()) return localBadges.size + hashedCount
        val merged = HashSet<Long>(localBadges.keys)
        merged.addAll(remoteBadges.keys)
        return merged.size + hashedCount
    }

    @JvmStatic
    fun getEffectiveRegistryUrl(): String {
        val custom = if (BalgramConfig.isInitialized()) BalgramConfig.getBadgesRegistryUrl().trim() else ""
        if (custom.isEmpty() || custom.equals(LEGACY_RAW_REGISTRY_URL, ignoreCase = true)) {
            return DEFAULT_REGISTRY_URL
        }
        return custom
    }

    @JvmStatic
    fun getLastUpdatedMillis(): Long =
        if (BalgramConfig.isInitialized()) BalgramConfig.getBadgesLastUpdated() else 0L

    @JvmStatic
    fun formatLastUpdated(): String {
        val ts = getLastUpdatedMillis()
        if (ts <= 0L) return BalgramLocale.tr("Никогда", "Never")
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ts))
        } catch (_: Throwable) {
            "—"
        }
    }

    @JvmStatic
    fun getLastStatus(): String = getSyncPercentLabel()

    @JvmStatic
    fun init(context: Context) {
        if (appContext != null) return
        synchronized(this) {
            if (appContext != null) return
            val ctx = context.applicationContext
            appContext = ctx
            val dir = File(ctx.filesDir, CACHE_DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            cacheFile = File(dir, CACHE_FILE_NAME)
            loadCachedRegistryAsync()
        }
    }

    @JvmOverloads
    internal fun getCachedDialogDrawable(type: BadgeType, particleStyle: Int = 0): Drawable {
        val clamped = particleStyle.coerceIn(0, 6)
        val cacheKey = (type.ordinal shl 4) or clamped
        synchronized(dialogDrawableCache) {
            val existing = dialogDrawableCache[cacheKey]
            if (existing != null) return existing
            val created = BalgramBadgeDrawable.create(
                type = type,
                sizeDp = BalgramBadgeDrawable.DIALOG_SIZE_DP,
                context = appContext ?: ApplicationLoader.applicationContext,
                particleStyle = clamped
            )
            dialogDrawableCache[cacheKey] = created
            return created
        }
    }

    @JvmStatic
    fun hashBadgeId(id: Long): String {
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            val digest = md.digest("$BADGE_HASH_PREFIX$id".toByteArray(Charsets.UTF_8))
            val hex = CharArray(digest.size * 2)
            val alphabet = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                hex[i * 2] = alphabet[v ushr 4]
                hex[i * 2 + 1] = alphabet[v and 0x0F]
            }
            String(hex)
        } catch (_: Throwable) {
            ""
        }
    }

    private fun lookupEntry(id: Long): BadgeEntry? {
        if (id == 0L) return null
        val direct = localBadges[id] ?: remoteBadges[id]
        if (direct != null) return applyLocalParticleIfSelf(id, direct)
        val hashedMap = remoteHashedBadges
        if (hashedMap.isEmpty()) return null
        val fullHash = hashBadgeId(id)
        if (fullHash.length < 16) return null
        val found = hashedMap[fullHash] ?: hashedMap[fullHash.substring(0, 16)] ?: return null
        return applyLocalParticleIfSelf(id, found)
    }

    private fun applyLocalParticleIfSelf(id: Long, entry: BadgeEntry): BadgeEntry {
        if (!BalgramConfig.isInitialized()) return entry
        val selfId = try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }
        if (id != selfId || selfId <= 0L) return entry
        val override = BalgramConfig.getBadgeParticleLocalOverride()
        return if (override in 0..6 && canUseParticle(entry.type, override)) {
            entry.copy(particle = override)
        } else {
            entry
        }
    }

    @JvmStatic
    fun getBadgeEntryForHash(rawHash: String?): BadgeEntry? {
        val h = rawHash?.trim()?.lowercase(Locale.ROOT) ?: return null
        if (h.length < 16) return null
        val hashedMap = remoteHashedBadges
        val direct = hashedMap[h] ?: hashedMap[h.substring(0, 16)]
        if (direct != null) return direct
        if (h.length == 16) {
            return hashedMap.entries.firstOrNull { it.key.startsWith(h) }?.value
        }
        return null
    }

    private fun hashesMatch(a: String, b: String): Boolean {
        val ha = a.trim().lowercase(Locale.ROOT)
        val hb = b.trim().lowercase(Locale.ROOT)
        if (ha.isEmpty() || hb.isEmpty()) return false
        if (ha == hb) return true
        if (ha.length == 16 && hb.length == 64 && hb.startsWith(ha)) return true
        if (hb.length == 16 && ha.length == 64 && ha.startsWith(hb)) return true
        return false
    }

    private fun clearSelfParticleOverrideIfNeeded(targetId: Long, targetHash: String, forceClear: Boolean = false) {
        if (!BalgramConfig.isInitialized()) return
        val selfId = try {
            UserConfig.getInstance(UserConfig.selectedAccount).clientUserId
        } catch (_: Throwable) {
            0L
        }
        if (forceClear) {
            BalgramConfig.setBadgeParticleLocalOverride(-1)
            return
        }
        if (selfId <= 0L) return
        val selfHash = hashBadgeId(selfId)
        val matchesSelf = (targetId > 0L && targetId == selfId) ||
            (targetHash.isNotEmpty() && hashesMatch(targetHash, selfHash))
        if (matchesSelf) {
            BalgramConfig.setBadgeParticleLocalOverride(-1)
        }
    }

    private fun persistCanonicalDoc(
        numeric: Map<Long, BadgeEntry>,
        hashed: Map<String, BadgeEntry>,
        updatedAtMs: Long
    ) {
        synchronized(registryWriteLock) {
            remoteBadges = HashMap(numeric)
            remoteHashedBadges = HashMap(hashed)
            localDocUpdatedAtMs = maxOf(localDocUpdatedAtMs, updatedAtMs)
            syncPercent = if (numeric.isNotEmpty() || hashed.isNotEmpty()) 100 else 0
            try {
                val badgesArr = JSONArray()
                val seenHashes = HashSet<String>()
                for (e in hashed.values) {
                    val key = e.hash.lowercase(Locale.ROOT)
                    if (key.isNotEmpty()) seenHashes.add(key)
                    badgesArr.put(entryToJsonObject(e))
                }
                for ((id, e) in numeric) {
                    val key = e.hash.lowercase(Locale.ROOT)
                    if (key.isNotEmpty() && seenHashes.contains(key)) continue
                    val obj = entryToJsonObject(e)
                    if (id != 0L && !obj.has("id")) obj.put("id", id)
                    badgesArr.put(obj)
                }
                val root = JSONObject().apply {
                    put("version", 2)
                    put("updated_at", updatedAtMs)
                    put("badges", badgesArr)
                }
                cacheFile?.writeText(root.toString(2) + "\n", Charsets.UTF_8)
            } catch (_: Throwable) {
            }
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setBadgesLastUpdated(updatedAtMs)
                BalgramConfig.setBadgesLastStatus("${STATUS_UPDATED_PREFIX}ok")
            }
        }
        notifyListeners()
    }

    private fun entryToJsonObject(e: BadgeEntry): JSONObject {
        return JSONObject().apply {
            if (e.hash.isNotBlank()) put("hash", e.hash.lowercase(Locale.ROOT))
            else if (e.numericId != 0L) put("id", e.numericId)
            put("type", e.type.key)
            if (e.particle > 0) put("particle", e.particle)
            put("hof", e.hof)
            if (e.hofName.isNotBlank()) put("hof_name", e.hofName)
            if (e.effectiveDisplayName.isNotBlank()) put("display_name", e.effectiveDisplayName)
            if (e.since.isNotBlank()) put("since", e.since)
        }
    }

    private fun extractDocUpdatedAt(raw: String): Long {
        return try {
            val trimmed = raw.removePrefix("\uFEFF").trim()
            if (!trimmed.startsWith("{")) return 0L
            JSONObject(trimmed).optLong("updated_at", 0L)
        } catch (_: Throwable) {
            0L
        }
    }

    /**
     * Immediately applies the authoritative `badges` array returned by relay admin endpoints
     * to memory and disk so UI updates instantly without waiting for raw.githubusercontent.com CDN.
     */
    @JvmStatic
    @JvmOverloads
    fun applyServerBadgesResponse(
        json: JSONObject?,
        targetId: Long = 0L,
        fallbackHash: String = ""
    ): Boolean {
        if (json == null || !json.has("badges")) return false
        val arr = json.optJSONArray("badges") ?: return false
        val validation = com.balgram.pure.security.RemoteManifestVerifier.validateBadgesPayload(
            rawContent = json.toString(),
            pinnedPublicKeySpkiB64 = "",
            maxBytes = MAX_REGISTRY_BYTES
        )
        if (!validation.valid) return false
        val numericOut = HashMap<Long, BadgeEntry>()
        val hashedOut = HashMap<String, BadgeEntry>()
        parseJsonArray(arr, numericOut, hashedOut)
        val serverUpdatedAt = json.optLong("updated_at", 0L)
        val effectiveUpdatedAt = maxOf(serverUpdatedAt, System.currentTimeMillis())
        clearSelfParticleOverrideIfNeeded(targetId, fallbackHash, forceClear = false)
        persistCanonicalDoc(numericOut, hashedOut, effectiveUpdatedAt)
        return true
    }

    @JvmStatic
    fun applyLocalBadgeMutation(targetId: Long, rawHash: String, entry: BadgeEntry?) {
        val hashNorm = rawHash.trim().lowercase(Locale.ROOT).ifEmpty {
            if (targetId != 0L) hashBadgeId(targetId).take(16) else ""
        }
        val nextNumeric = HashMap(remoteBadges)
        val nextHashed = HashMap(remoteHashedBadges)
        if (targetId != 0L) {
            nextNumeric.remove(targetId)
            val numericKeysByEntryId = nextNumeric.entries
                .filter { it.value.numericId == targetId }
                .map { it.key }
            for (k in numericKeysByEntryId) nextNumeric.remove(k)
        }
        if (hashNorm.isNotEmpty()) {
            val numericKeysByHash = nextNumeric.entries
                .filter { hashesMatch(it.value.hash, hashNorm) || (it.value.numericId != 0L && hashesMatch(hashBadgeId(it.value.numericId), hashNorm)) }
                .map { it.key }
            for (k in numericKeysByHash) nextNumeric.remove(k)

            val toRemove = nextHashed.keys.filter { hashesMatch(it, hashNorm) || hashesMatch(nextHashed[it]?.hash.orEmpty(), hashNorm) }
            for (k in toRemove) nextHashed.remove(k)
        }
        if (targetId != 0L) {
            val hashedByUid = nextHashed.entries
                .filter { it.value.numericId == targetId }
                .map { it.key }
            for (k in hashedByUid) nextHashed.remove(k)
        }
        if (entry != null) {
            val resolvedHash = entry.hash.trim().lowercase(Locale.ROOT).ifEmpty { hashNorm }
            if (resolvedHash.isNotEmpty() && HEX_HASH_REGEX.matches(resolvedHash)) {
                nextHashed[resolvedHash] = entry.copy(hash = resolvedHash, numericId = 0L)
            } else if (targetId != 0L) {
                nextNumeric[targetId] = entry.copy(numericId = targetId)
            }
        }
        clearSelfParticleOverrideIfNeeded(targetId, hashNorm)
        persistCanonicalDoc(nextNumeric, nextHashed, System.currentTimeMillis())
    }

    /**
     * Reverse-lookup for legacy hash-only badges.json entries against Telegram's local
     * MessagesController cache and MessagesStorage SQLite users table.
     * Must be called from a background thread.
     */
    @JvmStatic
    fun findUserByBadgeHash(account: Int, rawHash: String?): TLRPC.User? {
        val targetHash = rawHash?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (targetHash.length < 16) return null
        val mc = try {
            MessagesController.getInstance(account)
        } catch (_: Throwable) {
            return null
        }

        // 1. Fast path: in-memory MessagesController users map
        try {
            for (user in mc.users.values) {
                if (user == null || user.id <= 0L) continue
                val h = hashBadgeId(user.id)
                if (hashesMatch(h, targetHash)) {
                    return user
                }
            }
        } catch (_: Throwable) {
        }

        // 2. Local SQLite users table scan via MessagesStorage queue
        val foundUid = LongArray(1)
        try {
            val storage = org.telegram.messenger.MessagesStorage.getInstance(account)
            val latch = java.util.concurrent.CountDownLatch(1)
            storage.storageQueue.postRunnable {
                var cursor: org.telegram.SQLite.SQLiteCursor? = null
                try {
                    cursor = storage.database.queryFinalized("SELECT uid FROM users")
                    while (cursor.next()) {
                        val uid = cursor.longValue(0)
                        if (uid <= 0L) continue
                        if (hashesMatch(hashBadgeId(uid), targetHash)) {
                            foundUid[0] = uid
                            break
                        }
                    }
                } catch (_: Throwable) {
                } finally {
                    try { cursor?.dispose() } catch (_: Throwable) {}
                    latch.countDown()
                }
            }
            latch.await(6L, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }

        val uid = foundUid[0]
        if (uid <= 0L) return null
        mc.getUser(uid)?.let { return it }

        val loaded = arrayOfNulls<TLRPC.User>(1)
        try {
            val storage = org.telegram.messenger.MessagesStorage.getInstance(account)
            val latch = java.util.concurrent.CountDownLatch(1)
            storage.storageQueue.postRunnable {
                try {
                    val users = storage.getUsers(arrayListOf(uid))
                    loaded[0] = users.firstOrNull()
                } catch (_: Throwable) {
                } finally {
                    latch.countDown()
                }
            }
            latch.await(4L, java.util.concurrent.TimeUnit.SECONDS)
        } catch (_: Throwable) {
        }
        val user = loaded[0]
        if (user != null) {
            AndroidUtilities.runOnUIThread {
                try { mc.putUser(user, true) } catch (_: Throwable) {}
            }
        }
        return user
    }

    @JvmStatic
    @JvmOverloads
    fun applyLocalClearAll(keepDevelopers: Boolean = true) {
        val nextNumeric = if (keepDevelopers) {
            remoteBadges.filterValues { it.type == BadgeType.DEVELOPER }
        } else {
            emptyMap()
        }
        val nextHashed = if (keepDevelopers) {
            remoteHashedBadges.filterValues { it.type == BadgeType.DEVELOPER }
        } else {
            emptyMap()
        }
        clearSelfParticleOverrideIfNeeded(0L, "", forceClear = !keepDevelopers)
        persistCanonicalDoc(nextNumeric, nextHashed, System.currentTimeMillis())
    }

    @JvmStatic
    fun getBadgeEntryForUser(userId: Long): BadgeEntry? {
        if (userId <= 0L) return null
        return lookupEntry(userId)
    }

    @JvmStatic
    fun getBadgeEntryForChat(chatId: Long): BadgeEntry? {
        if (chatId == 0L) return null
        val absId = if (chatId < 0L) -chatId else chatId
        return lookupEntry(-1000000000000L - absId)
            ?: lookupEntry(-absId)
            ?: lookupEntry(absId)
    }

    @JvmStatic
    fun getBadgeEntryForDialog(user: TLRPC.User?, chat: TLRPC.Chat?): BadgeEntry? {
        if (user != null) return getBadgeEntryForUser(user.id)
        if (chat != null) return getBadgeEntryForChat(chat.id)
        return null
    }

    @JvmStatic
    fun getBadgeForUser(userId: Long): BadgeType? = getBadgeEntryForUser(userId)?.type

    @JvmStatic
    fun getBadgeForChat(chatId: Long): BadgeType? = getBadgeEntryForChat(chatId)?.type

    @JvmStatic
    fun getBadgeForDialog(user: TLRPC.User?, chat: TLRPC.Chat?): BadgeType? =
        getBadgeEntryForDialog(user, chat)?.type

    @JvmStatic
    fun getParticleForUser(userId: Long): Int {
        val entry = getBadgeEntryForUser(userId) ?: return 0
        return if (canUseParticle(entry.type, entry.particle)) entry.particle else 0
    }

    @JvmStatic
    fun getParticleForDialog(user: TLRPC.User?, chat: TLRPC.Chat?): Int {
        val entry = getBadgeEntryForDialog(user, chat) ?: return 0
        return if (canUseParticle(entry.type, entry.particle)) entry.particle else 0
    }

    @JvmStatic
    fun setOptimisticLocalParticle(style: Int) {
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setBadgeParticleLocalOverride(style.coerceIn(0, 6))
        }
        notifyListeners()
    }

    /**
     * Returns all badge holders sorted by role priority for Hall of Fame:
     * strictly includes only entries with `hof = true`.
     */
    @JvmStatic
    fun getHallOfFameEntries(): List<BadgeEntry> {
        val all = ArrayList<BadgeEntry>()
        val seenKeys = HashSet<String>()
        val collect: (BadgeEntry) -> Unit = { e ->
            if (e.hof) {
                val key = when {
                    e.hash.isNotBlank() -> "h:${e.hash.take(16).lowercase(Locale.ROOT)}"
                    e.numericId != 0L -> "id:${e.numericId}"
                    else -> "t:${e.type.key}:${e.effectiveDisplayName}"
                }
                if (seenKeys.add(key)) all.add(e)
            }
        }
        for (e in localBadges.values) collect(e)
        for (e in remoteBadges.values) collect(e)
        for (e in remoteHashedBadges.values) collect(e)
        return all.sortedWith(compareBy<BadgeEntry> {
            when (it.type) {
                BadgeType.DEVELOPER -> 0
                BadgeType.GOLD -> 1
                BadgeType.DIAMOND -> 2
                BadgeType.EMERALD -> 3
                BadgeType.SUPPORTER -> 4
                BadgeType.OFFICIAL -> 5
            }
        }.thenBy { it.since }.thenBy { it.effectiveDisplayName.lowercase(Locale.ROOT) })
    }

    /**
     * Returns count of unique supporter/donor/developer entries in the registry.
     */
    @JvmStatic
    fun getTotalSupportersCount(): Int {
        val seen = HashSet<String>()
        val collect: (BadgeEntry) -> Unit = { e ->
            if (e.type.isSupporterOrHigher) {
                val key = when {
                    e.hash.isNotBlank() -> "h:${e.hash.take(16).lowercase(Locale.ROOT)}"
                    e.numericId != 0L -> "id:${e.numericId}"
                    else -> null
                }
                if (key != null) seen.add(key)
            }
        }
        for (e in localBadges.values) collect(e)
        for (e in remoteBadges.values) collect(e)
        for (e in remoteHashedBadges.values) collect(e)
        return seen.size
    }

    private fun loadCachedRegistryAsync() {
        val file = cacheFile
        executor.execute {
            if (file != null && file.exists()) {
                try {
                    val json = file.readText(Charsets.UTF_8)
                    val parsed = parseRegistryEntries(json)
                    val docTs = extractDocUpdatedAt(json)
                    if (docTs > 0L) localDocUpdatedAtMs = maxOf(localDocUpdatedAtMs, docTs)
                    remoteBadges = parsed.numeric
                    remoteHashedBadges = parsed.hashed
                    syncPercent = if (parsed.isNotEmpty) 100 else 0
                    if (parsed.isNotEmpty) {
                        notifyListeners()
                    }
                } catch (_: Throwable) {
                }
            }
            scheduleAutoRefreshOnLaunch()
        }
    }

    @JvmStatic
    fun scheduleAutoRefreshOnLaunch() {
        if (!startupRefreshPending.compareAndSet(false, true)) return
        AndroidUtilities.runOnUIThread({
            startupRefreshPending.set(false)
            checkAutoRefreshOnLaunch()
        }, AUTO_REFRESH_STARTUP_DELAY_MS)
    }

    @JvmStatic
    fun checkAutoRefreshOnLaunch() {
        if (!BalgramConfig.isInitialized() || isRefreshingFlag) return
        val url = getEffectiveRegistryUrl()
        if (!com.balgram.pure.security.RemoteManifestVerifier.isHttpsUrl(url)) return
        val now = System.currentTimeMillis()
        val lastUpdated = getLastUpdatedMillis()
        val lastCheck = BalgramConfig.getBadgesLastCheck()
        if (lastCheck > 0L && now - lastCheck < AUTO_REFRESH_OFFLINE_COOLDOWN_MS) return
        val needsFirstFetch = remoteBadges.isEmpty() && remoteHashedBadges.isEmpty() && lastUpdated == 0L
        if (!needsFirstFetch && lastUpdated > 0L && now - lastUpdated < AUTO_REFRESH_INTERVAL_MS) return
        BalgramConfig.setBadgesLastCheck(now)
        refreshRemoteRegistryAsync(url, null)
    }

    private data class RegistryFetchResult(
        val code: Int,
        val body: String,
        val signatureHeader: String = ""
    )

    private fun fetchRegistryText(
        rawUrl: String,
        adminToken: String,
        deviceId: String
    ): RegistryFetchResult {
        if (!com.balgram.pure.security.RemoteManifestVerifier.isHttpsUrl(rawUrl)) {
            return RegistryFetchResult(-3, "")
        }
        var conn: HttpURLConnection? = null
        return try {
            val isRawGithub = rawUrl.contains("raw.githubusercontent.com", ignoreCase = true)
            val isRelayBadges = rawUrl.startsWith(BalgramRelayConfig.RELAY_BASE_URL, ignoreCase = true) &&
                rawUrl.contains("/api/badges", ignoreCase = true)
            val effectiveUrl = when {
                isRawGithub -> {
                    val sep = if (rawUrl.contains('?')) '&' else '?'
                    "$rawUrl${sep}t=${System.currentTimeMillis()}"
                }
                isRelayBadges && adminToken.isNotEmpty() && !rawUrl.contains("refresh=1") -> {
                    val sep = if (rawUrl.contains('?')) '&' else '?'
                    "$rawUrl${sep}refresh=1"
                }
                else -> rawUrl
            }
            conn = (URL(effectiveUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = false
                requestMethod = "GET"
                useCaches = false
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
                setRequestProperty("Pragma", "no-cache")
                setRequestProperty("User-Agent", "balGramPure/Badges")
                if (isRelayBadges && adminToken.isNotEmpty()) {
                    setRequestProperty("Authorization", "Bearer $adminToken")
                    if (deviceId.isNotEmpty()) {
                        setRequestProperty("X-Device-Id", deviceId)
                    }
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                return RegistryFetchResult(code, "")
            }
            val contentLength = conn.contentLength
            if (contentLength > MAX_REGISTRY_BYTES) {
                return RegistryFetchResult(-2, "")
            }
            val sigHeader = conn.getHeaderField(com.balgram.pure.security.RemoteManifestVerifier.HEADER_SIGNATURE)?.trim().orEmpty()
            syncPercent = 25
            notifyListeners()
            val bytesOut = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            var totalRead = 0
            var lastNotifiedPct = 25
            var tooLarge = false
            conn.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    totalRead += read
                    if (totalRead > MAX_REGISTRY_BYTES) {
                        tooLarge = true
                        break
                    }
                    bytesOut.write(buffer, 0, read)
                    val pct = if (contentLength > 0) {
                        (25 + (totalRead * 65L / contentLength)).toInt().coerceIn(25, 90)
                    } else {
                        (lastNotifiedPct + 10).coerceAtMost(85)
                    }
                    if (pct - lastNotifiedPct >= 10) {
                        lastNotifiedPct = pct
                        syncPercent = pct
                        notifyListeners()
                    }
                }
            }
            if (tooLarge) {
                return RegistryFetchResult(-2, "")
            }
            RegistryFetchResult(code, String(bytesOut.toByteArray(), Charsets.UTF_8), sigHeader)
        } finally {
            conn?.disconnect()
        }
    }

    @JvmStatic
    @JvmOverloads
    fun refreshRemoteRegistryAsync(urlOverride: String? = null, onComplete: ((Int) -> Unit)? = null) {
        val url = (urlOverride ?: getEffectiveRegistryUrl()).trim()
        if (!com.balgram.pure.security.RemoteManifestVerifier.isHttpsUrl(url)) {
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setBadgesLastStatus(STATUS_NO_URL)
            }
            notifyListeners()
            onComplete?.let { cb -> AndroidUtilities.runOnUIThread { cb(getTotalBadgeCount()) } }
            return
        }
        if (isRefreshingFlag) {
            onComplete?.let { cb -> AndroidUtilities.runOnUIThread { cb(getTotalBadgeCount()) } }
            return
        }
        isRefreshingFlag = true
        syncPercent = 10
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setBadgesLastCheck(System.currentTimeMillis())
        }
        notifyListeners()
        val ctx = appContext
        val adminToken = if (ctx != null && DevAdminAuth.isDeviceAuthorized(ctx)) DevAdminAuth.getToken(ctx) else ""
        val deviceId = if (ctx != null) DevAdminAuth.getDeviceId(ctx) else ""
        executor.execute {
            var statusMessage: String
            try {
                var fetch = fetchRegistryText(url, adminToken, deviceId)
                // If primary relay URL fails and no custom override was given, fall back to cache-busted raw GitHub
                // (display-only; NEVER trusted for admin/developer authorization — see DevAdminAuth).
                if (fetch.code !in 200..299 && fetch.code != -2 && urlOverride == null && url.equals(DEFAULT_REGISTRY_URL, ignoreCase = true)) {
                    try {
                        val fb = fetchRegistryText(LEGACY_RAW_REGISTRY_URL, "", "")
                        if (fb.code in 200..299 || fb.code == -2) {
                            fetch = fb
                        }
                    } catch (_: Throwable) {
                    }
                }
                val code = fetch.code
                val json = fetch.body
                if (code in 200..299) {
                    val validation = com.balgram.pure.security.RemoteManifestVerifier.validateBadgesPayload(
                        rawContent = json,
                        signatureHeaderB64 = fetch.signatureHeader,
                        maxBytes = MAX_REGISTRY_BYTES
                    )
                    if (!validation.valid) {
                        syncPercent = if (hasLoadedRegistry()) 100 else 0
                        statusMessage = "${STATUS_HTTP_PREFIX}invalid_${validation.error}"
                    } else {
                        val fetchedUpdatedAt = extractDocUpdatedAt(json)
                        val isStaleCdnCopy = synchronized(registryWriteLock) {
                            localDocUpdatedAtMs > 0L && fetchedUpdatedAt > 0L && fetchedUpdatedAt < localDocUpdatedAtMs
                        }
                        if (!isStaleCdnCopy) {
                            val parsed = parseRegistryEntries(json)
                            synchronized(registryWriteLock) {
                                remoteBadges = parsed.numeric
                                remoteHashedBadges = parsed.hashed
                                if (fetchedUpdatedAt > 0L) {
                                    localDocUpdatedAtMs = maxOf(localDocUpdatedAtMs, fetchedUpdatedAt)
                                }
                                cacheFile?.writeText(json, Charsets.UTF_8)
                            }
                            if (BalgramConfig.isInitialized()) {
                                BalgramConfig.setBadgesLastUpdated(System.currentTimeMillis())
                            }
                            if (parsed.isNotEmpty) {
                                syncPercent = 100
                                statusMessage = "${STATUS_UPDATED_PREFIX}ok"
                            } else {
                                syncPercent = 0
                                statusMessage = STATUS_EMPTY
                            }
                        } else {
                            syncPercent = if (hasLoadedRegistry()) 100 else 0
                            statusMessage = "${STATUS_UPDATED_PREFIX}ok"
                        }
                    }
                } else if (code == -2) {
                    syncPercent = if (hasLoadedRegistry()) 100 else 0
                    statusMessage = STATUS_TOO_LARGE
                } else {
                    syncPercent = if (hasLoadedRegistry()) 100 else 0
                    statusMessage = "$STATUS_HTTP_PREFIX$code"
                }
            } catch (_: Throwable) {
                val hasCache = hasLoadedRegistry()
                syncPercent = if (hasCache) 100 else 0
                statusMessage = if (hasCache) {
                    "${STATUS_CACHE_OFFLINE_PREFIX}ok"
                } else {
                    STATUS_OFFLINE
                }
            } finally {
                isRefreshingFlag = false
            }
            if (BalgramConfig.isInitialized()) {
                BalgramConfig.setBadgesLastStatus(statusMessage)
            }
            notifyListeners()
            val total = getTotalBadgeCount()
            onComplete?.let { cb -> AndroidUtilities.runOnUIThread { cb(total) } }
        }
    }

    @JvmStatic
    fun parseRegistryJson(raw: String): Map<Long, BadgeType> =
        parseRegistryEntries(raw).numeric.mapValues { it.value.type }

    fun parseRegistryEntries(raw: String): ParsedRegistry {
        val trimmed = raw.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return ParsedRegistry(emptyMap(), emptyMap())
        val numericOut = HashMap<Long, BadgeEntry>()
        val hashedOut = HashMap<String, BadgeEntry>()
        try {
            when (val root = JSONTokener(trimmed).nextValue()) {
                is JSONArray -> parseJsonArray(root, numericOut, hashedOut)
                is JSONObject -> {
                    val arr = root.optJSONArray("badges") ?: root.optJSONArray("entries")
                    if (arr != null) {
                        parseJsonArray(arr, numericOut, hashedOut)
                    } else {
                        val keys = root.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val norm = k.trim()
                            // Skip metadata keys in v2 root objects (e.g. "version": 2, "updated_at": ...)
                            if (norm == "version" || norm == "schema" || norm == "updated_at") continue
                            val value = root.opt(k)
                            val entry = parseValueToEntry(value, norm) ?: continue
                            val id = norm.toLongOrNull()
                            if (id != null && id != 0L) {
                                numericOut[id] = entry.copy(numericId = id)
                            } else {
                                val lower = norm.lowercase(Locale.ROOT)
                                if (HEX_HASH_REGEX.matches(lower)) {
                                    hashedOut[lower] = entry.copy(hash = lower)
                                }
                            }
                        }
                    }
                }
            }
        } catch (_: Throwable) {
            return ParsedRegistry(emptyMap(), emptyMap())
        }
        return ParsedRegistry(numericOut, hashedOut)
    }

    private fun parseValueToEntry(value: Any?, keyLabel: String): BadgeEntry? {
        return when (value) {
            is String -> {
                val type = BadgeType.fromKey(value) ?: return null
                BadgeEntry(type = type, particle = 0)
            }
            is JSONObject -> {
                val type = BadgeType.fromKey(value.optString("type", value.optString("badge"))) ?: return null
                val rawParticle = value.optInt("particle", 0).coerceIn(0, 6)
                val safeParticle = if (canUseParticle(type, rawParticle)) rawParticle else 0
                val disp = value.optString("display_name", "").trim()
                val hofN = value.optString("hof_name", "").trim()
                val resolvedName = hofN.ifBlank { disp }
                BadgeEntry(
                    type = type,
                    particle = safeParticle,
                    hof = value.optBoolean("hof", false),
                    hofName = resolvedName,
                    since = value.optString("since", "").trim(),
                    numericId = value.optLong("id", value.optLong("user_id", 0L)),
                    hash = value.optString("user_hash", value.optString("hash", keyLabel)).trim().lowercase(Locale.ROOT),
                    displayName = disp.ifBlank { hofN }
                )
            }
            else -> null
        }
    }

    private fun parseJsonArray(
        arr: JSONArray,
        numericOut: MutableMap<Long, BadgeEntry>,
        hashedOut: MutableMap<String, BadgeEntry>
    ) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val entry = parseValueToEntry(obj, "") ?: continue
            val id = obj.optLong("id", obj.optLong("user_id", obj.optLong("peer_id", 0L)))
            if (id != 0L) {
                numericOut[id] = entry.copy(numericId = id)
                continue
            }
            val rawHash = obj.optString("hash", obj.optString("id")).trim().lowercase(Locale.ROOT)
            if (HEX_HASH_REGEX.matches(rawHash)) {
                hashedOut[rawHash] = entry.copy(hash = rawHash)
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun showBadgeInfoSheet(fragment: BaseFragment?, type: BadgeType, ownerName: String?, particleStyle: Int = 0) {
        val context = fragment?.parentActivity ?: return
        val accent = type.colorArgb
        val cardBg = BalgramSettingsUi.cardBackgroundColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(22f),
                AndroidUtilities.dp(24f),
                AndroidUtilities.dp(22f)
            )
            setBackgroundColor(cardBg)
        }

        val iconCircle = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            background = PureDrawableFactory.createCircle(
                PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x1E else 0x12)
            )
            addView(ImageView(context).apply {
                setImageDrawable(
                    BalgramBadgeDrawable.create(
                        type,
                        sizeDp = 42f,
                        context = context,
                        particleStyle = if (canUseParticle(type, particleStyle)) particleStyle else 0
                    )
                )
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(56f), AndroidUtilities.dp(56f), Gravity.CENTER))
        }
        root.addView(iconCircle, LinearLayout.LayoutParams(AndroidUtilities.dp(72f), AndroidUtilities.dp(72f)))

        root.addView(TextView(context).apply {
            text = type.title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
            gravity = Gravity.CENTER
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = AndroidUtilities.dp(14f) })

        if (!ownerName.isNullOrBlank()) {
            root.addView(TextView(context).apply {
                text = ownerName
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                setTextColor(textSecondary)
                gravity = Gravity.CENTER
            }, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = AndroidUtilities.dp(2f) })
        }

        root.addView(TextView(context).apply {
            text = type.description
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
            setTextColor(textSecondary)
            gravity = Gravity.CENTER
            setLineSpacing(AndroidUtilities.dpf2(2f), 1.0f)
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = AndroidUtilities.dp(8f) })

        if (particleStyle > 0 && canUseParticle(type, particleStyle)) {
            root.addView(
                BalgramSettingsUi.createTag(
                    context = context,
                    text = BalgramLocale.trFmt("Частицы: %s", "Particles: %s", particleTitle(particleStyle)),
                    bgColor = PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x24 else 0x14),
                    textColor = accent
                ),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = AndroidUtilities.dp(10f) }
            )
        }

        if (type.isDonation) {
            root.addView(
                BalgramSettingsUi.createTag(
                    context = context,
                    text = BalgramLocale.tr("Поддержка проекта от \$5", "Project support (\$5+)"),
                    bgColor = PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x2C else 0x18),
                    textColor = accent
                ),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = AndroidUtilities.dp(8f) }
            )
        }

        val closeBtn = BalgramSettingsUi.createPrimaryButton(
            context = context,
            label = BalgramLocale.tr("Закрыть", "Close"),
            bgColor = accent,
            fgColor = PureThemePalette.contrastOnColor(accent)
        ) {}
        root.addView(closeBtn, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = AndroidUtilities.dp(20f) })

        val builder = BottomSheet.Builder(context)
        val scroll = android.widget.ScrollView(context).apply {
            isVerticalScrollBarEnabled = true
            addView(root, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT.toFloat()))
        }
        builder.setCustomView(BalgramSettingsUi.createBoundedHeightContainer(context, scroll, fraction = 0.78f))
        val sheet = builder.create()
        closeBtn.setOnClickListener { sheet.dismiss() }
        fragment.showDialog(sheet)
    }

    @JvmStatic
    fun applyChatHeaderBadge(
        fragment: BaseFragment?,
        avatarContainer: ChatAvatarContainer?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Boolean {
        if (avatarContainer == null) return false
        val titleView = avatarContainer.titleTextView ?: return false
        val isSavedMessages = when {
            user != null && (user.self || UserObject.isUserSelf(user)) -> true
            fragment is org.telegram.ui.ChatActivity && chat == null -> {
                fragment.dialogId == UserConfig.getInstance(fragment.currentAccount).clientUserId
            }
            else -> false
        }
        if (isSavedMessages) {
            if (titleView.rightDrawable2 is BalgramBadgeDrawable) {
                titleView.setRightDrawable2(null)
                titleView.setRightDrawable2OnClick(null)
            }
            return false
        }
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val entry = getBadgeEntryForDialog(user, chat) ?: run {
            if (titleView.rightDrawable2 is BalgramBadgeDrawable) {
                titleView.setRightDrawable2(null)
                titleView.setRightDrawable2OnClick(null)
            }
            return false
        }
        val ownerName = when {
            user != null -> UserObject.getUserName(user)
            chat != null -> chat.title
            else -> null
        }
        titleView.setDrawablePadding(AndroidUtilities.dp(3.5f))
        val existingBadge = titleView.rightDrawable2 as? BalgramBadgeDrawable
        if (existingBadge == null || existingBadge.type != entry.type || existingBadge.particleStyle != entry.particle) {
            titleView.setRightDrawable2(
                BalgramBadgeDrawable.create(
                    entry.type,
                    sizeDp = BalgramBadgeDrawable.DEFAULT_SIZE_DP,
                    particleStyle = entry.particle
                )
            )
        }
        titleView.setRightDrawableOutside(true)
        titleView.setRightDrawable2OnClick {
            showBadgeInfoSheet(fragment, entry.type, ownerName, entry.particle)
        }
        return true
    }

    @JvmStatic
    fun createSearchCellExtraBadge(
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Drawable? {
        if (user != null && (UserObject.isUserSelf(user) || GidScamBaseManager.isScammer(user.id))) return null
        val entry = getBadgeEntryForDialog(user, chat) ?: return null
        return BalgramBadgeDrawable.create(
            entry.type,
            sizeDp = BalgramBadgeDrawable.DEFAULT_SIZE_DP,
            particleStyle = entry.particle
        )
    }

    @JvmStatic
    fun applySearchCellBadge(
        statusDrawable: AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?,
        animated: Boolean
    ): Boolean {
        if (statusDrawable == null) return false
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val entry = getBadgeEntryForDialog(user, chat) ?: return false
        statusDrawable.set(
            BalgramBadgeDrawable.create(
                entry.type,
                sizeDp = BalgramBadgeDrawable.DEFAULT_SIZE_DP,
                particleStyle = entry.particle
            ),
            animated
        )
        statusDrawable.setColor(null)
        return true
    }

    @JvmStatic
    fun applyUserCellBadge(
        nameTextView: SimpleTextView?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Boolean {
        if (nameTextView == null) return false
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val entry = getBadgeEntryForDialog(user, chat) ?: run {
            if (nameTextView.rightDrawable2 is BalgramBadgeDrawable) {
                nameTextView.setRightDrawable2(null)
            }
            return false
        }
        nameTextView.setDrawablePadding(AndroidUtilities.dp(3.5f))
        nameTextView.setRightDrawable2(
            BalgramBadgeDrawable.create(
                entry.type,
                sizeDp = BalgramBadgeDrawable.DIALOG_SIZE_DP,
                particleStyle = entry.particle
            )
        )
        nameTextView.setRightDrawableOutside(true)
        return true
    }

    @JvmStatic
    fun applyProfileHeaderBadge(
        fragment: BaseFragment?,
        nameTextView: SimpleTextView?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Boolean {
        if (nameTextView == null) return false
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val entry = getBadgeEntryForDialog(user, chat) ?: run {
            if (nameTextView.rightDrawable2 is BalgramBadgeDrawable) {
                nameTextView.setRightDrawable2(null)
                nameTextView.setRightDrawable2OnClick(null)
            }
            return false
        }
        val ownerName = when {
            user != null -> UserObject.getUserName(user)
            chat != null -> chat.title
            else -> null
        }
        nameTextView.setDrawablePadding(AndroidUtilities.dp(3.5f))
        nameTextView.setRightDrawable2(
            BalgramBadgeDrawable.create(
                entry.type,
                sizeDp = BalgramBadgeDrawable.PROFILE_SIZE_DP,
                particleStyle = entry.particle
            )
        )
        nameTextView.setRightDrawableOutside(true)
        nameTextView.setRightDrawable2OnClick {
            showBadgeInfoSheet(fragment, entry.type, ownerName, entry.particle)
        }
        return true
    }
}
