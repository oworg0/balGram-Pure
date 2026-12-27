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
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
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
import java.util.EnumMap
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Modular registry and presentation helper for balGram Pure brand badges.
 *
 * Resolution priority:
 * 1. Local hardcoded map [localBadges] (easy to edit for devs/official channels)
 * 2. Cached/fetched JSON registry [remoteBadges] loaded from filesDir
 *
 * Designed so a remote JSON endpoint can be plugged into [DEFAULT_REGISTRY_URL]
 * without changing any call sites in DialogCell, ChatAvatarContainer, or ProfileActivity.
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

    data class ParsedRegistry(
        val numeric: Map<Long, BadgeType>,
        val hashed: Map<String, BadgeType>
    ) {
        val totalSize: Int get() = numeric.size + hashed.size
        val isEmpty: Boolean get() = numeric.isEmpty() && hashed.isEmpty()
        val isNotEmpty: Boolean get() = !isEmpty
    }

    fun interface Listener {
        fun onRegistryUpdated()
    }

    /**
     * Built-in badge registry JSON endpoint (can be overridden in BadgesSettingsActivity).
     * Supports flat JSON with numeric IDs and/or anonymous lowercase hex SHA-256 keys (16-64 chars):
     *   { "a1b2c3d4e5f60718": "supporter", "-100111222333": "official" }
     * or array form:
     *   { "badges": [ { "id": 123456789, "type": "gold" }, { "hash": "a1b2c3d4e5f60718", "type": "emerald" } ] }
     */
    const val DEFAULT_REGISTRY_URL = "https://raw.githubusercontent.com/oworg0/balgram-pure/badges/badges.json"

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

        companion object {
            @JvmStatic
            fun fromKey(raw: String?): BadgeType? {
                val normalized = raw?.trim()?.lowercase() ?: return null
                return values().firstOrNull { it.key == normalized }
            }
        }
    }

    /**
     * Local static registry: map Telegram userId (>0) or channel/chat peer ID
     * (-100xxxxxxxxxx, -chatId, or raw chatId) to a [BadgeType].
     *
     * Example:
     *   123456789L to BadgeType.DEVELOPER,
     *   -1009876543210L to BadgeType.OFFICIAL,
     */
    private val localBadges: Map<Long, BadgeType> = emptyMap()

    @Volatile
    private var remoteBadges: Map<Long, BadgeType> = emptyMap()

    @Volatile
    private var remoteHashedBadges: Map<String, BadgeType> = emptyMap()

    @Volatile
    private var appContext: Context? = null

    @Volatile
    private var cacheFile: File? = null

    @Volatile
    private var isRefreshingFlag: Boolean = false

    @Volatile
    private var syncPercent: Int = 0

    private val startupRefreshPending = java.util.concurrent.atomic.AtomicBoolean(false)

    private val listeners = CopyOnWriteArraySet<Listener>()

    private val dialogDrawableCache = EnumMap<BadgeType, Drawable>(BadgeType::class.java)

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
        val custom = if (BalgramConfig.isInitialized()) BalgramConfig.getBadgesRegistryUrl() else ""
        return custom.ifEmpty { DEFAULT_REGISTRY_URL }.trim()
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

    internal fun getCachedDialogDrawable(type: BadgeType): Drawable {
        synchronized(dialogDrawableCache) {
            val existing = dialogDrawableCache[type]
            if (existing != null) return existing
            val created = BalgramBadgeDrawable.create(
                type = type,
                sizeDp = BalgramBadgeDrawable.DIALOG_SIZE_DP,
                context = appContext ?: ApplicationLoader.applicationContext
            )
            dialogDrawableCache[type] = created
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

    private fun lookupId(id: Long): BadgeType? {
        if (id == 0L) return null
        val direct = localBadges[id] ?: remoteBadges[id]
        if (direct != null) return direct
        val hashedMap = remoteHashedBadges
        if (hashedMap.isEmpty()) return null
        val fullHash = hashBadgeId(id)
        if (fullHash.length < 16) return null
        return hashedMap[fullHash] ?: hashedMap[fullHash.substring(0, 16)]
    }

    @JvmStatic
    fun getBadgeForUser(userId: Long): BadgeType? {
        if (userId <= 0L) return null
        return lookupId(userId)
    }

    @JvmStatic
    fun getBadgeForChat(chatId: Long): BadgeType? {
        if (chatId == 0L) return null
        val absId = if (chatId < 0L) -chatId else chatId
        return lookupId(-1000000000000L - absId)
            ?: lookupId(-absId)
            ?: lookupId(absId)
    }

    @JvmStatic
    fun getBadgeForDialog(user: TLRPC.User?, chat: TLRPC.Chat?): BadgeType? {
        if (user != null) {
            return getBadgeForUser(user.id)
        }
        if (chat != null) {
            return getBadgeForChat(chat.id)
        }
        return null
    }

    private fun loadCachedRegistryAsync() {
        val file = cacheFile
        executor.execute {
            if (file != null && file.exists()) {
                try {
                    val json = file.readText(Charsets.UTF_8)
                    val parsed = parseRegistryEntries(json)
                    if (parsed.isNotEmpty) {
                        remoteBadges = parsed.numeric
                        remoteHashedBadges = parsed.hashed
                        syncPercent = 100
                        notifyListeners()
                    } else {
                        syncPercent = 0
                    }
                } catch (_: Throwable) {
                }
            }
            scheduleAutoRefreshOnLaunch()
        }
    }

    /**
     * Schedules a silent delayed badge registry check on startup/resume so the first frame
     * stays instant and repeated app switches respect cooldowns.
     */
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
        if (url.isEmpty() || (!url.startsWith("https://") && !url.startsWith("http://"))) return
        val now = System.currentTimeMillis()
        val lastUpdated = getLastUpdatedMillis()
        val lastCheck = BalgramConfig.getBadgesLastCheck()
        if (lastCheck > 0L && now - lastCheck < AUTO_REFRESH_OFFLINE_COOLDOWN_MS) return
        val needsFirstFetch = remoteBadges.isEmpty() && remoteHashedBadges.isEmpty() && lastUpdated == 0L
        if (!needsFirstFetch && lastUpdated > 0L && now - lastUpdated < AUTO_REFRESH_INTERVAL_MS) return
        BalgramConfig.setBadgesLastCheck(now)
        refreshRemoteRegistryAsync(url, null)
    }

    /**
     * Fetches and caches the JSON badge registry (`userId/channelId -> badgeType`) in background.
     * Falls back cleanly to cached remote entries and [localBadges] if offline or unreachable.
     */
    @JvmStatic
    @JvmOverloads
    fun refreshRemoteRegistryAsync(urlOverride: String? = null, onComplete: ((Int) -> Unit)? = null) {
        val url = (urlOverride ?: getEffectiveRegistryUrl()).trim()
        if (url.isEmpty() || (!url.startsWith("https://") && !url.startsWith("http://"))) {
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
        executor.execute {
            var conn: HttpURLConnection? = null
            var statusMessage: String
            try {
                conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    requestMethod = "GET"
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", "balGramPure/Badges")
                }
                val code = conn.responseCode
                if (code in 200..299) {
                    val contentLength = conn.contentLength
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
                    if (!tooLarge) {
                        val json = String(bytesOut.toByteArray(), Charsets.UTF_8)
                        val parsed = parseRegistryEntries(json)
                        remoteBadges = parsed.numeric
                        remoteHashedBadges = parsed.hashed
                        cacheFile?.writeText(json, Charsets.UTF_8)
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
                        statusMessage = STATUS_TOO_LARGE
                    }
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
                conn?.disconnect()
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
    fun parseRegistryJson(raw: String): Map<Long, BadgeType> = parseRegistryEntries(raw).numeric

    fun parseRegistryEntries(raw: String): ParsedRegistry {
        val trimmed = raw.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) return ParsedRegistry(emptyMap(), emptyMap())
        val numericOut = HashMap<Long, BadgeType>()
        val hashedOut = HashMap<String, BadgeType>()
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
                            val type = BadgeType.fromKey(root.optString(k)) ?: continue
                            val id = norm.toLongOrNull()
                            if (id != null && id != 0L) {
                                numericOut[id] = type
                            } else {
                                val lower = norm.lowercase(Locale.ROOT)
                                if (HEX_HASH_REGEX.matches(lower)) {
                                    hashedOut[lower] = type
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

    private fun parseJsonArray(
        arr: JSONArray,
        numericOut: MutableMap<Long, BadgeType>,
        hashedOut: MutableMap<String, BadgeType>
    ) {
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val type = BadgeType.fromKey(obj.optString("type", obj.optString("badge"))) ?: continue
            val id = obj.optLong("id", obj.optLong("user_id", obj.optLong("peer_id", 0L)))
            if (id != 0L) {
                numericOut[id] = type
                continue
            }
            val rawHash = obj.optString("hash", obj.optString("id")).trim().lowercase(Locale.ROOT)
            if (HEX_HASH_REGEX.matches(rawHash)) {
                hashedOut[rawHash] = type
            }
        }
    }

    /**
     * Shows a minimal themed bottom sheet describing the balGram Pure badge.
     */
    @JvmStatic
    fun showBadgeInfoSheet(fragment: BaseFragment?, type: BadgeType, ownerName: String?) {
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
            background = PureDrawableFactory.createCircle(
                PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x1E else 0x12)
            )
            addView(ImageView(context).apply {
                setImageDrawable(BalgramBadgeDrawable.create(type, sizeDp = 42f, context = context))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(48f), AndroidUtilities.dp(48f), Gravity.CENTER))
        }
        root.addView(iconCircle, LinearLayout.LayoutParams(AndroidUtilities.dp(64f), AndroidUtilities.dp(64f)))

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
                ).apply { topMargin = AndroidUtilities.dp(12f) }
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

    /**
     * Attaches a balGram Pure brand badge in ChatAvatarContainer rightDrawable2
     * so Telegram Premium star / custom emoji status stays intact in rightDrawable.
     * Respects GiD scam warnings as higher priority.
     */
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
        val badge = getBadgeForDialog(user, chat) ?: run {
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
        titleView.setRightDrawable2(BalgramBadgeDrawable.create(badge, sizeDp = BalgramBadgeDrawable.DEFAULT_SIZE_DP))
        titleView.setRightDrawableOutside(true)
        titleView.setRightDrawable2OnClick {
            showBadgeInfoSheet(fragment, badge, ownerName)
        }
        return true
    }

    /**
     * Creates a balGram Pure brand badge drawable for ProfileSearchCell's dedicated extra slot
     * so Premium star / emoji status stays intact in statusDrawable.
     */
    @JvmStatic
    fun createSearchCellExtraBadge(
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Drawable? {
        if (user != null && (UserObject.isUserSelf(user) || GidScamBaseManager.isScammer(user.id))) return null
        val badge = getBadgeForDialog(user, chat) ?: return null
        return BalgramBadgeDrawable.create(badge, sizeDp = BalgramBadgeDrawable.DEFAULT_SIZE_DP)
    }

    /**
     * Attaches a balGram Pure brand badge inside ProfileSearchCell's SwapAnimatedEmojiDrawable.
     * Respects GiD scam warnings as higher priority.
     */
    @JvmStatic
    fun applySearchCellBadge(
        statusDrawable: AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?,
        animated: Boolean
    ): Boolean {
        if (statusDrawable == null) return false
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val badge = getBadgeForDialog(user, chat) ?: return false
        statusDrawable.set(BalgramBadgeDrawable.create(badge, sizeDp = BalgramBadgeDrawable.DEFAULT_SIZE_DP), animated)
        statusDrawable.setColor(null)
        return true
    }

    /**
     * Attaches a balGram Pure brand badge inside UserCell's nameTextView rightDrawable2
     * so Premium star / emoji status stays intact in rightDrawable.
     * Respects GiD scam warnings as higher priority.
     */
    @JvmStatic
    fun applyUserCellBadge(
        nameTextView: SimpleTextView?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Boolean {
        if (nameTextView == null) return false
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val badge = getBadgeForDialog(user, chat) ?: run {
            if (nameTextView.rightDrawable2 is BalgramBadgeDrawable) {
                nameTextView.setRightDrawable2(null)
            }
            return false
        }
        nameTextView.setDrawablePadding(AndroidUtilities.dp(3.5f))
        nameTextView.setRightDrawable2(BalgramBadgeDrawable.create(badge, sizeDp = BalgramBadgeDrawable.DIALOG_SIZE_DP))
        nameTextView.setRightDrawableOutside(true)
        return true
    }

    /**
     * Attaches a balGram Pure brand badge in ProfileActivity header rightDrawable2
     * so Premium star / custom emoji status stays intact in rightDrawable with its native click.
     * Respects GiD scam warnings as higher priority.
     */
    @JvmStatic
    fun applyProfileHeaderBadge(
        fragment: BaseFragment?,
        nameTextView: SimpleTextView?,
        user: TLRPC.User?,
        chat: TLRPC.Chat?
    ): Boolean {
        if (nameTextView == null) return false
        if (user != null && GidScamBaseManager.isScammer(user.id)) return false
        val badge = getBadgeForDialog(user, chat) ?: run {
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
        nameTextView.setRightDrawable2(BalgramBadgeDrawable.create(badge, sizeDp = BalgramBadgeDrawable.PROFILE_SIZE_DP))
        nameTextView.setRightDrawableOutside(true)
        nameTextView.setRightDrawable2OnClick {
            showBadgeInfoSheet(fragment, badge, ownerName)
        }
        return true
    }
}
