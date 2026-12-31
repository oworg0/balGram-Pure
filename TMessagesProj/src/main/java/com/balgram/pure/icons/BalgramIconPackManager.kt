package com.balgram.pure.icons

import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.util.LruCache
import android.util.SparseIntArray
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.seasonal.SeasonalThemeManager
import com.balgram.pure.seasonal.SeasonalThemeManager.SeasonalTheme
import com.balgram.pure.ui.theme.PureGraphicsHelper
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.Theme
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Global cached icon pack engine for balGram Pure.
 *
 * Features:
 * - 7 built-in VectorDrawable icon packs (telegram + 6 custom pure-XML 24x24dp packs)
 * - 60 canonical Telegram UI slots mapped to 78+ real R.drawable.* resource IDs
 * - Automatic seasonal icon synchronization (synced with SeasonalThemeManager & seasonal_icons_sync)
 * - Safe custom .zip / .bicons pack import (path-traversal & bounds checks, tintable flag)
 * - Template export (.zip) with manifest.json, README.txt, and 96x96 PNG reference icons
 * - Zero allocations on fast-path lookup & LruCache for Drawable.ConstantState / custom Bitmaps
 */
object BalgramIconPackManager {

    const val CUSTOM_PACKS_DIR = "balgram_icon_packs"
    const val TEMPLATE_FILENAME = "balgram_icon_pack_template.zip"

    private const val MAX_ZIP_ENTRIES = 256
    private const val MAX_MANIFEST_BYTES = 64 * 1024
    private const val MAX_ICON_FILE_BYTES = 512 * 1024
    private const val MAX_TOTAL_EXTRACTED_BYTES = 16 * 1024 * 1024
    private const val MAX_IMAGE_DIMENSION = 512
    private const val TEMPLATE_ICON_SIZE_PX = 96
    private const val TEMPLATE_ICON_COLOR = 0xFF1E2024.toInt()

    enum class BuiltInPack(
        val id: String,
        val resPrefix: String,
        private val titleRu: String,
        private val titleEn: String,
        private val subRu: String,
        private val subEn: String
    ) {
        TELEGRAM(
            id = "telegram",
            resPrefix = "",
            titleRu = "Стандартный",
            titleEn = "Telegram Default",
            subRu = "Оригинальные иконки Telegram без подмен",
            subEn = "Original Telegram icons, untouched"
        ),
        SOLAR_LINEAR(
            id = "solar_linear",
            resPrefix = "sl",
            titleRu = "Solar Linear",
            titleEn = "Solar Linear",
            subRu = "Чистые скруглённые контуры (1.8dp)",
            subEn = "Clean rounded outlines (1.8dp)"
        ),
        SOLAR_BOLD(
            id = "solar_bold",
            resPrefix = "sb",
            titleRu = "Solar Bold",
            titleEn = "Solar Bold",
            subRu = "Мягкие заполненные иконки",
            subEn = "Soft filled rounded glyphs"
        ),
        PURE_MINIMAL(
            id = "pure_minimal",
            resPrefix = "pm",
            titleRu = "Pure Minimal",
            titleEn = "Pure Minimal",
            subRu = "Тонкие линии 1.35dp в стиле balGram Pure",
            subEn = "Fine 1.35dp lines in balGram Pure aesthetic"
        ),
        IOS_SF(
            id = "ios_sf",
            resPrefix = "ios",
            titleRu = "iOS Style",
            titleEn = "iOS Style",
            subRu = "Плавные пропорции в духе SF Symbols",
            subEn = "Smooth SF Symbols-inspired proportions"
        ),
        MATERIAL_ROUNDED(
            id = "material_rounded",
            resPrefix = "mr",
            titleRu = "Material Rounded",
            titleEn = "Material Rounded",
            subRu = "Дружелюбные скруглённые иконки Material",
            subEn = "Friendly bold rounded Material glyphs"
        ),
        SHARP_GEO(
            id = "sharp_geo",
            resPrefix = "sg",
            titleRu = "Geometric",
            titleEn = "Geometric",
            subRu = "Чёткие строгие геометрические контуры",
            subEn = "Crisp angular geometric contours"
        );

        val title: String get() = BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromId(id: String?): BuiltInPack? {
                val clean = id?.trim()?.lowercase(Locale.ROOT).orEmpty()
                return entries.firstOrNull { it.id == clean }
            }
        }
    }

    data class IconSlot(
        val name: String,
        val labelRu: String,
        val labelEn: String,
        val primaryResId: Int,
        val primaryResName: String,
        val aliases: IntArray = IntArray(0)
    ) {
        val label: String get() = BalgramLocale.tr(labelRu, labelEn)
    }

    data class CustomPackInfo(
        val id: String,
        val name: String,
        val author: String,
        val version: String,
        val tintable: Boolean,
        val fallback: String,
        val dir: File,
        val iconCount: Int
    )

    data class ImportResult(
        val ok: Boolean,
        val pack: CustomPackInfo? = null,
        val error: String = ""
    )

    fun interface Listener {
        fun onIconPackChanged()
    }

    // 60 canonical Telegram UI slots mapped to 78+ real R.drawable.* resources
    @JvmField
    val SLOTS: List<IconSlot> = listOf(
        // 1..15 Settings
        IconSlot("settings", "Настройки", "Settings", R.drawable.msg_settings, "msg_settings"),
        IconSlot("settings_account", "Аккаунт", "Account", R.drawable.settings_account, "settings_account"),
        IconSlot("settings_chat", "Чаты", "Chats", R.drawable.settings_chat, "settings_chat", intArrayOf(R.drawable.msg_message)),
        IconSlot("settings_privacy", "Конфиденциальность", "Privacy", R.drawable.settings_privacy, "settings_privacy", intArrayOf(R.drawable.msg_secret)),
        IconSlot("settings_sounds", "Уведомления", "Notifications", R.drawable.settings_sounds, "settings_sounds", intArrayOf(R.drawable.msg_notifications)),
        IconSlot("settings_data", "Данные и память", "Data & storage", R.drawable.settings_data, "settings_data"),
        IconSlot("settings_folders", "Папки", "Folders", R.drawable.settings_folders, "settings_folders", intArrayOf(R.drawable.msg_folders)),
        IconSlot("settings_devices", "Устройства", "Devices", R.drawable.settings_devices, "settings_devices"),
        IconSlot("settings_power", "Энергосбережение", "Power saving", R.drawable.settings_power, "settings_power"),
        IconSlot("settings_language", "Язык", "Language", R.drawable.settings_language, "settings_language"),
        IconSlot("settings_ask", "Задать вопрос", "Ask a question", R.drawable.settings_ask, "settings_ask"),
        IconSlot("settings_faq", "Вопросы", "FAQ", R.drawable.settings_faq, "settings_faq", intArrayOf(R.drawable.msg_help)),
        IconSlot("settings_policy", "Политика", "Privacy policy", R.drawable.settings_policy, "settings_policy"),
        IconSlot("settings_features", "Возможности", "Features", R.drawable.settings_features, "settings_features"),
        IconSlot("settings_wallet", "Кошелёк", "Wallet", R.drawable.settings_wallet, "settings_wallet", intArrayOf(R.drawable.settings_wallet_dark)),
        // 16..19 Premium / Business / Gift
        IconSlot("settings_premium", "Premium", "Premium", R.drawable.settings_premium, "settings_premium"),
        IconSlot("settings_stars", "Звёзды", "Stars", R.drawable.settings_stars, "settings_stars"),
        IconSlot("settings_business", "Бизнес", "Business", R.drawable.settings_business, "settings_business"),
        IconSlot("settings_gift", "Подарок", "Gift", R.drawable.settings_gift, "settings_gift"),
        // 20..29 Navigation / ActionBar / Header
        IconSlot("back", "Назад", "Back", R.drawable.ic_ab_back, "ic_ab_back"),
        IconSlot("more", "Ещё ⋮", "More ⋮", R.drawable.ic_ab_other, "ic_ab_other"),
        IconSlot("add", "Создать", "New / Add", R.drawable.ic_ab_new, "ic_ab_new", intArrayOf(R.drawable.msg_add)),
        IconSlot("done", "Готово", "Done", R.drawable.ic_ab_done, "ic_ab_done", intArrayOf(R.drawable.input_done)),
        IconSlot("close", "Закрыть", "Close", R.drawable.ic_ab_close, "ic_ab_close", intArrayOf(R.drawable.msg_cancel)),
        IconSlot("search", "Поиск", "Search", R.drawable.msg_search, "msg_search", intArrayOf(R.drawable.outline_header_search)),
        IconSlot("qr", "QR-код", "QR code", R.drawable.outline_header_qr_24, "outline_header_qr_24"),
        IconSlot("ghost", "Призрак", "Ghost", R.drawable.ic_balgram_ghost, "ic_balgram_ghost", intArrayOf(R.drawable.msg_stories_stealth2)),
        IconSlot("home", "Главная", "Home", R.drawable.msg_home, "msg_home"),
        IconSlot("menu_list", "Меню", "Menu list", R.drawable.msg_list, "msg_list"),
        // 30..40 Drawer / Dock / Dialogs
        IconSlot("profile", "Профиль", "Profile", R.drawable.msg_openprofile, "msg_openprofile"),
        IconSlot("contacts", "Контакты", "Contacts", R.drawable.msg_contacts, "msg_contacts"),
        IconSlot("contact_add", "Добавить контакт", "Add contact", R.drawable.msg_contact_add, "msg_contact_add", intArrayOf(R.drawable.msg_addcontact)),
        IconSlot("groups", "Группы", "Groups", R.drawable.msg_groups, "msg_groups", intArrayOf(R.drawable.msg_discussion)),
        IconSlot("channel", "Каналы", "Channels", R.drawable.msg_channel, "msg_channel"),
        IconSlot("calls", "Звонки", "Calls", R.drawable.msg_calls, "msg_calls", intArrayOf(R.drawable.msg_calls_regular)),
        IconSlot("videocall", "Видеозвонок", "Video call", R.drawable.msg_videocall, "msg_videocall"),
        IconSlot("saved", "Избранное", "Saved", R.drawable.msg_saved, "msg_saved"),
        IconSlot("archive", "Архив", "Archive", R.drawable.msg_archive, "msg_archive", intArrayOf(R.drawable.msg_unarchive)),
        IconSlot("mute", "Без звука", "Mute", R.drawable.msg_mute, "msg_mute", intArrayOf(R.drawable.input_notify_off)),
        IconSlot("unmute", "Со звуком", "Unmute", R.drawable.msg_unmute, "msg_unmute", intArrayOf(R.drawable.input_notify_on)),
        // 41..48 Chat Input / Attach
        IconSlot("send", "Отправить", "Send", R.drawable.send_plane_24, "send_plane_24", intArrayOf(R.drawable.send_outline)),
        IconSlot("attach", "Вложения", "Attach", R.drawable.msg_input_attach2, "msg_input_attach2", intArrayOf(R.drawable.input_attach)),
        IconSlot("mic", "Микрофон", "Microphone", R.drawable.input_mic, "input_mic"),
        IconSlot("video_msg", "Видеосообщение", "Video note", R.drawable.input_video, "input_video"),
        IconSlot("smile", "Эмодзи", "Emoji", R.drawable.input_smile, "input_smile", intArrayOf(R.drawable.msg_sticker)),
        IconSlot("camera", "Камера", "Camera", R.drawable.msg_camera, "msg_camera"),
        IconSlot("gallery", "Галерея", "Gallery", R.drawable.msg_gallery, "msg_gallery"),
        IconSlot("schedule", "Отложить", "Schedule", R.drawable.input_schedule, "input_schedule", intArrayOf(R.drawable.msg_calendar2)),
        // 49..60 Context Menu & Actions
        IconSlot("reply", "Ответить", "Reply", R.drawable.menu_reply, "menu_reply"),
        IconSlot("forward", "Переслать", "Forward", R.drawable.msg_forward, "msg_forward"),
        IconSlot("copy", "Копировать", "Copy", R.drawable.msg_copy, "msg_copy"),
        IconSlot("pin", "Закрепить", "Pin", R.drawable.msg_pin, "msg_pin"),
        IconSlot("unpin", "Открепить", "Unpin", R.drawable.msg_unpin, "msg_unpin"),
        IconSlot("edit", "Изменить", "Edit", R.drawable.msg_edit, "msg_edit"),
        IconSlot("delete", "Удалить", "Delete", R.drawable.msg_delete, "msg_delete"),
        IconSlot("download", "Сохранить", "Download", R.drawable.msg_download, "msg_download"),
        IconSlot("translate", "Перевести", "Translate", R.drawable.msg_translate, "msg_translate"),
        IconSlot("info", "Детали", "Info", R.drawable.msg_info, "msg_info"),
        IconSlot("share", "Поделиться", "Share", R.drawable.msg_share, "msg_share", intArrayOf(R.drawable.msg_shareout)),
        IconSlot("fave", "Нравится", "Favorite", R.drawable.msg_fave, "msg_fave", intArrayOf(R.drawable.msg_unfave))
    )

    private val slotIndexByName: Map<String, Int> = SLOTS.withIndex().associate { it.value.name to it.index }

    private val resIdToSlotIndex = SparseIntArray(96).apply {
        for (i in SLOTS.indices) {
            val s = SLOTS[i]
            put(s.primaryResId, i)
            for (alias in s.aliases) {
                put(alias, i)
            }
        }
    }

    // Seasonal thematic slot overrides (slot name -> bgip_sea_* resource name).
    // RULES:
    // - Never duplicate the same seasonal icon on two different slots within a theme.
    // - Never override critical navigation/action icons: search, back, send, attach, more.
    // - Ghost Mode always keeps a recognizable ghost silhouette (festive hat variant in NY/Winter).
    private val SEASONAL_SLOT_RES_NAMES: Map<SeasonalTheme, Map<String, String>> = mapOf(
        SeasonalTheme.NEW_YEAR to mapOf(
            "settings_sounds" to "bgip_sea_ny_bell",
            "settings_gift" to "bgip_sea_ny_gift",
            "settings_features" to "bgip_sea_ny_tree",
            "settings" to "bgip_sea_ny_snowflake",
            "fave" to "bgip_sea_ny_star",
            "ghost" to "bgip_sea_ny_ghost"
        ),
        SeasonalTheme.WINTER to mapOf(
            "settings_sounds" to "bgip_sea_ny_bell",
            "settings_gift" to "bgip_sea_ny_gift",
            "settings_features" to "bgip_sea_ny_tree",
            "settings" to "bgip_sea_ny_snowflake",
            "fave" to "bgip_sea_ny_star",
            "ghost" to "bgip_sea_ny_ghost"
        ),
        SeasonalTheme.HALLOWEEN to mapOf(
            "ghost" to "bgip_sea_hw_ghost",
            "settings_features" to "bgip_sea_hw_pumpkin",
            "fave" to "bgip_sea_hw_bat",
            "settings_sounds" to "bgip_sea_hw_candle"
        ),
        SeasonalTheme.SPRING to mapOf(
            "settings_features" to "bgip_sea_sp_flower",
            "fave" to "bgip_sea_sp_petal"
        ),
        SeasonalTheme.SUMMER to mapOf(
            "settings_features" to "bgip_sea_su_sun",
            "fave" to "bgip_sea_su_spark"
        ),
        SeasonalTheme.AUTUMN to mapOf(
            "settings_features" to "bgip_sea_au_leaf",
            "fave" to "bgip_sea_au_acorn"
        ),
        SeasonalTheme.TELEGRAM_BDAY to mapOf(
            "settings_gift" to "bgip_sea_bd_cake",
            "fave" to "bgip_sea_bd_spark"
        ),
        SeasonalTheme.BALGRAM_BDAY to mapOf(
            "settings_gift" to "bgip_sea_bd_cake",
            "fave" to "bgip_sea_bd_spark"
        )
    )

    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-icon-packs").apply { isDaemon = true }
    }
    private val listeners = CopyOnWriteArraySet<Listener>()

    private val vectorStateCache = LruCache<Int, Drawable.ConstantState>(160)
    private val customBitmapCache: LruCache<String, Bitmap> by lazy {
        val maxBytes = when (org.telegram.messenger.SharedConfig.getDevicePerformanceClass()) {
            org.telegram.messenger.SharedConfig.PERFORMANCE_CLASS_LOW -> 4 * 1024 * 1024
            org.telegram.messenger.SharedConfig.PERFORMANCE_CLASS_AVERAGE -> 8 * 1024 * 1024
            else -> 12 * 1024 * 1024
        }
        object : LruCache<String, Bitmap>(maxBytes) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount.coerceAtLeast(1)
        }
    }
    private val missingCustomIcons = HashSet<String>()

    private val builtInResTables = HashMap<String, IntArray>()
    private val seasonalResTables = HashMap<SeasonalTheme, SparseIntArray>()

    @Volatile
    private var initialized = false

    @Volatile
    private var anyOverrideActive = false

    @Volatile
    private var activePackId: String = BuiltInPack.TELEGRAM.id

    @Volatile
    private var activeBuiltInResTable: IntArray? = null

    @Volatile
    private var activeCustomPack: CustomPackInfo? = null

    @Volatile
    private var activeSeasonalTheme: SeasonalTheme = SeasonalTheme.NONE

    @Volatile
    private var activeSeasonalResTable: SparseIntArray? = null

    @Volatile
    private var customPacksList: List<CustomPackInfo> = emptyList()

    @Volatile
    private var suppressingConfigCallback = false

    private val configListener = BalgramConfig.Listener { key ->
        if (suppressingConfigCallback) return@Listener
        if (key == BalgramConfig.KEY_ICON_PACK_ID ||
            key == BalgramConfig.KEY_SEASONAL_ICONS_SYNC ||
            key == BalgramConfig.KEY_SEASONAL_DECORATIONS_ENABLED ||
            key == BalgramConfig.KEY_SEASONAL_RESOLVED_THEME ||
            key == BalgramConfig.KEY_DESIGN_STYLE
        ) {
            refreshState(clearCaches = false, notifyUi = true)
        }
    }

    private val seasonalListener = SeasonalThemeManager.Listener {
        refreshState(clearCaches = false, notifyUi = true)
    }

    @JvmStatic
    fun init(context: Context? = null) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val ctx = (context ?: ApplicationLoader.applicationContext) ?: return
            BalgramConfig.init(ctx.applicationContext)
            val needsTables = BalgramConfig.getIconPackId().lowercase(Locale.ROOT) != BuiltInPack.TELEGRAM.id ||
                BalgramConfig.isSeasonalIconsSyncEnabled()
            if (needsTables) {
                buildResourceTables(ctx.applicationContext)
            }
            if (BalgramConfig.getIconPackId().lowercase(Locale.ROOT) != BuiltInPack.TELEGRAM.id) {
                customPacksList = scanCustomPacks(ctx.applicationContext)
                customPacksScanned = true
            }
            BalgramConfig.addListener(configListener)
            SeasonalThemeManager.addListener(seasonalListener)
            initialized = true
            refreshState(clearCaches = false, notifyUi = needsTables)
        }
    }

    private fun ensureResourceTables(context: Context) {
        if (builtInResTables.isNotEmpty()) return
        synchronized(this) {
            if (builtInResTables.isEmpty()) {
                buildResourceTables(context.applicationContext)
            }
        }
    }

    @Volatile
    private var customPacksScanned = false

    private fun ensureCustomPacksScanned(context: Context) {
        if (customPacksScanned) return
        synchronized(this) {
            if (!customPacksScanned) {
                customPacksList = scanCustomPacks(context.applicationContext)
                customPacksScanned = true
            }
        }
    }

    @JvmStatic
    fun addListener(listener: Listener) {
        init()
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun buildResourceTables(context: Context) {
        val res = unwrapResources(context.resources)
        val pkg = context.packageName

        for (pack in BuiltInPack.entries) {
            if (pack == BuiltInPack.TELEGRAM) continue
            val arr = IntArray(SLOTS.size)
            for (i in SLOTS.indices) {
                val resName = "bgip_${pack.resPrefix}_${SLOTS[i].name}"
                arr[i] = res.getIdentifier(resName, "drawable", pkg)
            }
            builtInResTables[pack.id] = arr
        }

        for ((theme, map) in SEASONAL_SLOT_RES_NAMES) {
            val table = SparseIntArray(map.size)
            for ((slotName, resName) in map) {
                val idx = slotIndexByName[slotName] ?: continue
                val id = res.getIdentifier(resName, "drawable", pkg)
                if (id != 0) {
                    table.put(idx, id)
                }
            }
            seasonalResTables[theme] = table
        }
    }

    private fun unwrapResources(resources: Resources): Resources {
        return if (resources is BalgramIconPackResources) resources.baseResources else resources
    }

    @JvmStatic
    fun isAnyOverrideActive(): Boolean = anyOverrideActive

    @JvmStatic
    fun getCoveredSlotCount(): Int = SLOTS.size

    @JvmStatic
    fun getCoveredResourceIdCount(): Int = resIdToSlotIndex.size()

    @JvmStatic
    fun getActivePackId(): String {
        init()
        return activePackId
    }

    @JvmStatic
    fun getActiveSeasonalSyncTheme(): SeasonalTheme {
        init()
        return activeSeasonalTheme
    }

    @JvmStatic
    fun getCustomPacks(): List<CustomPackInfo> {
        init()
        val ctx = ApplicationLoader.applicationContext
        if (ctx != null) ensureCustomPacksScanned(ctx)
        return customPacksList
    }

    @JvmStatic
    fun isResourceOverridden(resId: Int): Boolean {
        if (!anyOverrideActive) return false
        val idx = resIdToSlotIndex.get(resId, -1)
        if (idx < 0) return false
        val sea = activeSeasonalResTable
        if (sea != null && sea.get(idx, 0) != 0) return true
        val builtIn = activeBuiltInResTable
        if (builtIn != null && idx < builtIn.size && builtIn[idx] != 0) return true
        return activeCustomPack != null
    }

    @JvmStatic
    fun setActivePack(context: Context, packId: String) {
        init(context)
        ensureResourceTables(context)
        ensureCustomPacksScanned(context)
        val clean = packId.trim().lowercase(Locale.ROOT).ifEmpty { BuiltInPack.TELEGRAM.id }
        val valid = BuiltInPack.fromId(clean) != null || customPacksList.any { it.id == clean }
        val target = if (valid) clean else BuiltInPack.TELEGRAM.id
        if (BalgramConfig.getIconPackId() == target) {
            refreshState(clearCaches = true, notifyUi = true)
            return
        }
        suppressingConfigCallback = true
        try {
            BalgramConfig.setIconPackId(target)
        } finally {
            suppressingConfigCallback = false
        }
        clearCache()
        refreshState(clearCaches = false, notifyUi = false)
        applySoftUiReload(context)
    }

    @JvmStatic
    fun refreshState(clearCaches: Boolean = false, notifyUi: Boolean = false) {
        if (!BalgramConfig.isInitialized()) return
        val configuredId = BalgramConfig.getIconPackId().lowercase(Locale.ROOT)
        val seaEnabled = BalgramConfig.isSeasonalIconsSyncEnabled()
        val ctx = ApplicationLoader.applicationContext
        if (ctx != null && (configuredId != BuiltInPack.TELEGRAM.id || seaEnabled)) {
            ensureResourceTables(ctx)
        }
        val builtIn = BuiltInPack.fromId(configuredId)
        if (ctx != null && builtIn == null) {
            ensureCustomPacksScanned(ctx)
        }
        val custom = if (builtIn == null) customPacksList.firstOrNull { it.id == configuredId } else null

        val resolvedId = when {
            builtIn != null -> builtIn.id
            custom != null -> custom.id
            else -> BuiltInPack.TELEGRAM.id
        }

        val seaTheme = if (BalgramConfig.isSeasonalIconsSyncEnabled() &&
            SeasonalThemeManager.shouldRenderDecorations()
        ) {
            SeasonalThemeManager.getRenderTheme()
        } else {
            SeasonalTheme.NONE
        }
        val seaTable = if (seaTheme != SeasonalTheme.NONE) seasonalResTables[seaTheme] else null
        val packTable = when {
            builtIn != null && builtIn != BuiltInPack.TELEGRAM -> builtInResTables[builtIn.id]
            else -> null
        }

        activePackId = resolvedId
        activeBuiltInResTable = packTable
        activeCustomPack = custom
        activeSeasonalTheme = if (seaTable != null && seaTable.size() > 0) seaTheme else SeasonalTheme.NONE
        activeSeasonalResTable = if (seaTable != null && seaTable.size() > 0) seaTable else null
        anyOverrideActive = activeBuiltInResTable != null || activeCustomPack != null || activeSeasonalResTable != null

        if (clearCaches) {
            clearCache()
        }
        if (notifyUi) {
            notifyListeners()
        }
    }

    @JvmStatic
    fun clearCache() {
        synchronized(vectorStateCache) {
            vectorStateCache.evictAll()
        }
        synchronized(customBitmapCache) {
            customBitmapCache.evictAll()
        }
        synchronized(missingCustomIcons) {
            missingCustomIcons.clear()
        }
    }

    private fun notifyListeners() {
        AndroidUtilities.runOnUIThread {
            for (l in listeners) {
                l.onIconPackChanged()
            }
        }
    }

    /**
     * Softly refreshes Telegram cached drawables and visible fragments without restarting the process.
     */
    @JvmStatic
    fun applySoftUiReload(context: Context? = null) {
        val ctx = context ?: ApplicationLoader.applicationContext
        AndroidUtilities.runOnUIThread {
            clearCache()
            if (ctx != null) {
                try {
                    Theme.reloadAllResources(ctx)
                } catch (_: Throwable) {
                }
            }
            try {
                PureGraphicsHelper.notifyUiReload(false)
            } catch (_: Throwable) {
            }
            try {
                NotificationCenter.getGlobalInstance().postNotificationName(
                    NotificationCenter.didSetNewTheme,
                    false,
                    false,
                    false
                )
            } catch (_: Throwable) {
            }
            notifyListeners()
        }
    }

    /**
     * Hot-path resolver called by BalgramIconPackResources.
     * MUST always load replacement drawables directly from `base` (unwrapped Resources) to avoid recursion.
     */
    @JvmStatic
    fun resolveDrawable(
        base: Resources,
        resId: Int,
        density: Int,
        theme: Resources.Theme?
    ): Drawable? {
        if (!anyOverrideActive) return null
        val slotIdx = resIdToSlotIndex.get(resId, -1)
        if (slotIdx < 0) return null

        // 1. Seasonal override takes priority for thematic slots when active
        val seaTable = activeSeasonalResTable
        if (seaTable != null) {
            val seaResId = seaTable.get(slotIdx, 0)
            if (seaResId != 0) {
                return loadVectorDrawable(base, seaResId, density, theme)
            }
        }

        // 2. Custom imported pack (.zip / .bicons)
        val custom = activeCustomPack
        if (custom != null) {
            val slot = SLOTS[slotIdx]
            val customDrawable = loadCustomPackDrawable(base, custom, slot.name)
            if (customDrawable != null) {
                return customDrawable
            }
            // Fallback for unfilled slots: solar_linear or telegram
            if (custom.fallback != BuiltInPack.TELEGRAM.id) {
                val fbTable = builtInResTables[BuiltInPack.SOLAR_LINEAR.id]
                val fbResId = if (fbTable != null && slotIdx < fbTable.size) fbTable[slotIdx] else 0
                if (fbResId != 0) {
                    return loadVectorDrawable(base, fbResId, density, theme)
                }
            }
            return null
        }

        // 3. Built-in vector pack
        val table = activeBuiltInResTable ?: return null
        if (slotIdx >= table.size) return null
        val targetResId = table[slotIdx]
        if (targetResId == 0) return null
        return loadVectorDrawable(base, targetResId, density, theme)
    }

    private fun loadVectorDrawable(
        base: Resources,
        targetResId: Int,
        density: Int,
        theme: Resources.Theme?
    ): Drawable? {
        if (targetResId == 0) return null
        if (density == 0 && theme == null) {
            val cached = synchronized(vectorStateCache) { vectorStateCache.get(targetResId) }
            if (cached != null) {
                return try {
                    cached.newDrawable(base).mutate()
                } catch (_: Throwable) {
                    null
                }
            }
        }
        return try {
            val loaded = when {
                density != 0 -> base.getDrawableForDensity(targetResId, density, theme)
                theme != null -> base.getDrawable(targetResId, theme)
                else -> base.getDrawable(targetResId, null)
            } ?: return null
            if (density == 0 && theme == null) {
                val state = loaded.constantState
                if (state != null) {
                    synchronized(vectorStateCache) {
                        vectorStateCache.put(targetResId, state)
                    }
                }
            }
            loaded.mutate()
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadCustomPackDrawable(
        base: Resources,
        pack: CustomPackInfo,
        slotName: String
    ): Drawable? {
        val cacheKey = "${pack.id}/$slotName"
        synchronized(missingCustomIcons) {
            if (missingCustomIcons.contains(cacheKey)) return null
        }
        val cachedBmp = synchronized(customBitmapCache) { customBitmapCache.get(cacheKey) }
        if (cachedBmp != null && !cachedBmp.isRecycled) {
            return wrapCustomBitmap(base, cachedBmp, pack.tintable)
        }
        val iconsDir = File(pack.dir, "icons")
        val file = File(iconsDir, "$slotName.png").takeIf { it.isFile }
            ?: File(iconsDir, "$slotName.webp").takeIf { it.isFile }
        if (file == null) {
            synchronized(missingCustomIcons) { missingCustomIcons.add(cacheKey) }
            return null
        }
        val bmp = decodeSafeBitmap(file) ?: run {
            synchronized(missingCustomIcons) { missingCustomIcons.add(cacheKey) }
            return null
        }
        synchronized(customBitmapCache) {
            customBitmapCache.put(cacheKey, bmp)
        }
        return wrapCustomBitmap(base, bmp, pack.tintable)
    }

    private fun wrapCustomBitmap(base: Resources, bmp: Bitmap, tintable: Boolean): Drawable {
        val drawable = if (tintable) {
            BitmapDrawable(base, bmp)
        } else {
            UntintedBitmapDrawable(base, bmp)
        }
        return drawable.mutate()
    }

    private class UntintedBitmapDrawable(res: Resources, bitmap: Bitmap) : BitmapDrawable(res, bitmap) {
        override fun setColorFilter(colorFilter: ColorFilter?) {
            // Preserve original multi-color artwork when manifest tintable=false
        }

        override fun setColorFilter(color: Int, mode: PorterDuff.Mode) {
            // Preserve original multi-color artwork
        }

        override fun setTint(tintColor: Int) {
            // Preserve original multi-color artwork
        }

        override fun setTintList(tint: android.content.res.ColorStateList?) {
            // Preserve original multi-color artwork
        }
    }

    private fun decodeSafeBitmap(file: File): Bitmap? {
        return try {
            if (file.length() <= 0L || file.length() > MAX_ICON_FILE_BYTES) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            if (bounds.outWidth > MAX_IMAGE_DIMENSION || bounds.outHeight > MAX_IMAGE_DIMENSION) return null
            val opts = BitmapFactory.Options().apply {
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Loads a fresh preview drawable for any pack (built-in or custom) and canonical slot name.
     */
    @JvmStatic
    fun loadSlotPreviewDrawable(
        context: Context,
        packId: String,
        slotName: String,
        includeSeasonal: Boolean = false
    ): Drawable? {
        init(context)
        ensureResourceTables(context)
        ensureCustomPacksScanned(context)
        val base = unwrapResources(context.resources)
        val slotIdx = slotIndexByName[slotName] ?: return null
        val slot = SLOTS[slotIdx]

        if (includeSeasonal && BalgramConfig.isSeasonalIconsSyncEnabled() &&
            SeasonalThemeManager.shouldRenderDecorations()
        ) {
            val seaTheme = SeasonalThemeManager.getRenderTheme()
            val seaResId = seasonalResTables[seaTheme]?.get(slotIdx, 0) ?: 0
            if (seaResId != 0) {
                return loadVectorDrawable(base, seaResId, 0, null)
            }
        }

        val builtIn = BuiltInPack.fromId(packId)
        if (builtIn != null) {
            if (builtIn == BuiltInPack.TELEGRAM) {
                return try {
                    base.getDrawable(slot.primaryResId, null)?.mutate()
                } catch (_: Throwable) {
                    null
                }
            }
            val targetId = builtInResTables[builtIn.id]?.getOrNull(slotIdx) ?: 0
            return if (targetId != 0) loadVectorDrawable(base, targetId, 0, null) else null
        }

        val custom = customPacksList.firstOrNull { it.id == packId }
        if (custom != null) {
            val d = loadCustomPackDrawable(base, custom, slotName)
            if (d != null) return d
            if (custom.fallback != BuiltInPack.TELEGRAM.id) {
                val fbId = builtInResTables[BuiltInPack.SOLAR_LINEAR.id]?.getOrNull(slotIdx) ?: 0
                if (fbId != 0) return loadVectorDrawable(base, fbId, 0, null)
            }
        }
        return try {
            base.getDrawable(slot.primaryResId, null)?.mutate()
        } catch (_: Throwable) {
            null
        }
    }

    // --- Custom packs storage, import (.zip / .bicons), delete ---

    private fun getCustomPacksRoot(context: Context): File {
        return File(context.filesDir, CUSTOM_PACKS_DIR).apply { mkdirs() }
    }

    private fun scanCustomPacks(context: Context): List<CustomPackInfo> {
        val root = getCustomPacksRoot(context)
        val dirs = root.listFiles { f -> f.isDirectory && !f.name.startsWith(".") } ?: return emptyList()
        val list = ArrayList<CustomPackInfo>()
        for (dir in dirs) {
            parseManifestFile(dir)?.let { list.add(it) }
        }
        return list.sortedBy { it.name.lowercase(Locale.ROOT) }
    }

    private fun parseManifestFile(dir: File): CustomPackInfo? {
        return try {
            val manifestFile = File(dir, "manifest.json")
            if (!manifestFile.isFile || manifestFile.length() > MAX_MANIFEST_BYTES) return null
            val json = JSONObject(manifestFile.readText(Charsets.UTF_8))
            val rawId = json.optString("id", dir.name)
            val id = sanitizePackId(rawId).ifEmpty { sanitizePackId(dir.name) }
            if (id.isEmpty()) return null
            val name = json.optString("name", id).trim().take(64).ifEmpty { id }
            val author = json.optString("author", "").trim().take(48)
            val version = json.optString("version", "1.0").trim().take(20).ifEmpty { "1.0" }
            val tintable = json.optBoolean("tintable", true)
            val fallbackRaw = json.optString("fallback", BuiltInPack.SOLAR_LINEAR.id).trim().lowercase(Locale.ROOT)
            val fallback = if (fallbackRaw == BuiltInPack.TELEGRAM.id) BuiltInPack.TELEGRAM.id else BuiltInPack.SOLAR_LINEAR.id
            val iconsDir = File(dir, "icons")
            val iconCount = iconsDir.listFiles { f ->
                f.isFile && (f.name.endsWith(".png", true) || f.name.endsWith(".webp", true))
            }?.size ?: 0
            CustomPackInfo(
                id = id,
                name = name,
                author = author,
                version = version,
                tintable = tintable,
                fallback = fallback,
                dir = dir,
                iconCount = iconCount
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun sanitizePackId(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
            .replace(Regex("[^a-z0-9_-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '-')
            .take(48)
        if (cleaned.isEmpty()) return ""
        return if (BuiltInPack.fromId(cleaned) != null) "custom_$cleaned".take(48) else cleaned
    }

    private fun isSafeZipEntryName(name: String): Boolean {
        if (name.isBlank() || name.startsWith("/") || name.contains("\\")) return false
        if (name.contains("\u0000")) return false
        val parts = name.split('/')
        return parts.none { it == ".." }
    }

    @JvmStatic
    fun importPackAsync(
        context: Context,
        uri: Uri,
        onComplete: (ImportResult) -> Unit
    ) {
        init(context)
        val appCtx = context.applicationContext
        ioExecutor.execute {
            val result = try {
                val input = appCtx.contentResolver.openInputStream(uri)
                    ?: return@execute AndroidUtilities.runOnUIThread {
                        onComplete(ImportResult(false, error = BalgramLocale.tr("Не удалось открыть файл", "Failed to open file")))
                    }
                input.use { importPackFromStream(appCtx, it) }
            } catch (t: Throwable) {
                ImportResult(false, error = t.message ?: BalgramLocale.tr("Ошибка чтения архива", "Archive read error"))
            }
            AndroidUtilities.runOnUIThread {
                if (result.ok && result.pack != null) {
                    setActivePack(appCtx, result.pack.id)
                }
                onComplete(result)
            }
        }
    }

    private fun importPackFromStream(context: Context, rawStream: InputStream): ImportResult {
        val root = getCustomPacksRoot(context)
        val tempDir = File(root, ".tmp_${System.currentTimeMillis()}").apply {
            if (exists()) deleteRecursively()
            mkdirs()
        }
        val tempIcons = File(tempDir, "icons").apply { mkdirs() }
        var manifestBytes: ByteArray? = null
        var entryCount = 0
        var totalBytes = 0L
        var importedIcons = 0

        try {
            ZipInputStream(BufferedInputStream(rawStream)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                while (entry != null) {
                    entryCount++
                    if (entryCount > MAX_ZIP_ENTRIES) {
                        return ImportResult(false, error = BalgramLocale.tr("Слишком много файлов в архиве", "Too many files in archive"))
                    }
                    val entryName = entry.name.trim()
                    if (!entry.isDirectory && isSafeZipEntryName(entryName)) {
                        val lower = entryName.lowercase(Locale.ROOT)
                        if (lower == "manifest.json" || lower.endsWith("/manifest.json")) {
                            val bytes = readBounded(zis, MAX_MANIFEST_BYTES)
                                ?: return ImportResult(false, error = BalgramLocale.tr("manifest.json слишком большой", "manifest.json is too large"))
                            totalBytes += bytes.size
                            manifestBytes = bytes
                        } else if ((lower.startsWith("icons/") || lower.contains("/icons/")) &&
                            (lower.endsWith(".png") || lower.endsWith(".webp"))
                        ) {
                            val fileName = entryName.substringAfterLast('/')
                            val ext = fileName.substringAfterLast('.').lowercase(Locale.ROOT)
                            val slotName = fileName.substringBeforeLast('.').lowercase(Locale.ROOT)
                            if (slotIndexByName.containsKey(slotName)) {
                                val bytes = readBounded(zis, MAX_ICON_FILE_BYTES)
                                    ?: return ImportResult(
                                        false,
                                        error = BalgramLocale.trFmt(
                                            "Файл %s превышает %d КБ",
                                            "File %s exceeds %d KB",
                                            fileName,
                                            MAX_ICON_FILE_BYTES / 1024
                                        )
                                    )
                                totalBytes += bytes.size
                                if (totalBytes > MAX_TOTAL_EXTRACTED_BYTES) {
                                    return ImportResult(false, error = BalgramLocale.tr("Архив превышает лимит 16 МБ", "Archive exceeds 16 MB limit"))
                                }
                                // Validate image dimensions BEFORE writing to disk
                                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                                    return ImportResult(
                                        false,
                                        error = BalgramLocale.trFmt("Повреждённое изображение: %s", "Invalid image: %s", fileName)
                                    )
                                }
                                if (bounds.outWidth > MAX_IMAGE_DIMENSION || bounds.outHeight > MAX_IMAGE_DIMENSION) {
                                    return ImportResult(
                                        false,
                                        error = BalgramLocale.trFmt(
                                            "Иконка %s слишком большая (%dx%d, макс. %d px)",
                                            "Icon %s is too large (%dx%d, max %d px)",
                                            fileName,
                                            bounds.outWidth,
                                            bounds.outHeight,
                                            MAX_IMAGE_DIMENSION
                                        )
                                    )
                                }
                                File(tempIcons, "$slotName.$ext").writeBytes(bytes)
                                importedIcons++
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val mBytes = manifestBytes
                ?: return ImportResult(false, error = BalgramLocale.tr("В архиве нет manifest.json", "manifest.json is missing"))
            val json = try {
                JSONObject(String(mBytes, Charsets.UTF_8))
            } catch (_: Throwable) {
                return ImportResult(false, error = BalgramLocale.tr("Некорректный JSON в manifest.json", "Invalid JSON in manifest.json"))
            }
            if (importedIcons == 0) {
                return ImportResult(
                    false,
                    error = BalgramLocale.tr(
                        "В папке icons/ не найдено поддерживаемых PNG/WebP иконок",
                        "No valid PNG/WebP icons found inside icons/"
                    )
                )
            }

            val rawId = json.optString("id", "").ifBlank { json.optString("name", "custom_pack") }
            val id = sanitizePackId(rawId).ifEmpty { "custom_${System.currentTimeMillis()}" }
            val normalizedJson = JSONObject().apply {
                put("id", id)
                put("name", json.optString("name", id).trim().take(64).ifEmpty { id })
                put("author", json.optString("author", "").trim().take(48))
                put("version", json.optString("version", "1.0").trim().take(20).ifEmpty { "1.0" })
                put("tintable", json.optBoolean("tintable", true))
                val fb = json.optString("fallback", BuiltInPack.SOLAR_LINEAR.id).trim().lowercase(Locale.ROOT)
                put("fallback", if (fb == BuiltInPack.TELEGRAM.id) BuiltInPack.TELEGRAM.id else BuiltInPack.SOLAR_LINEAR.id)
            }
            File(tempDir, "manifest.json").writeText(normalizedJson.toString(2), Charsets.UTF_8)

            val targetDir = File(root, id)
            if (targetDir.exists()) {
                targetDir.deleteRecursively()
            }
            if (!tempDir.renameTo(targetDir)) {
                tempDir.copyRecursively(targetDir, overwrite = true)
                tempDir.deleteRecursively()
            }

            customPacksList = scanCustomPacks(context)
            customPacksScanned = true
            val info = customPacksList.firstOrNull { it.id == id }
                ?: return ImportResult(false, error = BalgramLocale.tr("Не удалось сохранить пак", "Failed to save pack"))
            return ImportResult(true, pack = info)
        } finally {
            if (tempDir.exists()) {
                tempDir.deleteRecursively()
            }
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    @JvmStatic
    fun deleteCustomPack(context: Context, packId: String): Boolean {
        init(context)
        val target = customPacksList.firstOrNull { it.id == packId } ?: return false
        val deleted = try {
            target.dir.deleteRecursively()
        } catch (_: Throwable) {
            false
        }
        customPacksList = scanCustomPacks(context)
        customPacksScanned = true
        if (BalgramConfig.getIconPackId().equals(packId, ignoreCase = true)) {
            BalgramConfig.setIconPackId(BuiltInPack.TELEGRAM.id)
        }
        clearCache()
        refreshState(clearCaches = true, notifyUi = true)
        applySoftUiReload(context)
        return deleted
    }

    // --- Template export (.zip) via ACTION_CREATE_DOCUMENT ---

    @JvmStatic
    fun exportTemplateAsync(
        context: Context,
        destUri: Uri,
        onComplete: (ok: Boolean, error: String) -> Unit
    ) {
        init(context)
        val appCtx = context.applicationContext
        ioExecutor.execute {
            try {
                val output = appCtx.contentResolver.openOutputStream(destUri)
                    ?: throw IllegalStateException(BalgramLocale.tr("Не удалось открыть файл для записи", "Failed to open destination file"))
                output.use { out ->
                    ZipOutputStream(BufferedOutputStream(out)).use { zos ->
                        // 1. manifest.json
                        val manifest = JSONObject().apply {
                            put("id", "my_custom_pack")
                            put("name", "My Custom Pack")
                            put("author", "Your Name")
                            put("version", "1.0")
                            put("tintable", true)
                            put("fallback", BuiltInPack.SOLAR_LINEAR.id)
                        }
                        zos.putNextEntry(ZipEntry("manifest.json"))
                        zos.write(manifest.toString(2).toByteArray(Charsets.UTF_8))
                        zos.closeEntry()

                        // 2. README.txt
                        zos.putNextEntry(ZipEntry("README.txt"))
                        zos.write(buildTemplateReadme().toByteArray(Charsets.UTF_8))
                        zos.closeEntry()

                        // 3. Reference 96x96 PNG icons in icons/
                        val base = unwrapResources(appCtx.resources)
                        val slTable = builtInResTables[BuiltInPack.SOLAR_LINEAR.id]
                        val bmp = Bitmap.createBitmap(TEMPLATE_ICON_SIZE_PX, TEMPLATE_ICON_SIZE_PX, Bitmap.Config.ARGB_8888)
                        val canvas = Canvas(bmp)
                        val pngBuf = ByteArrayOutputStream()
                        val tintFilter = PorterDuffColorFilter(TEMPLATE_ICON_COLOR, PorterDuff.Mode.SRC_IN)
                        try {
                            for (i in SLOTS.indices) {
                                val slot = SLOTS[i]
                                val resId = slTable?.getOrNull(i)?.takeIf { it != 0 } ?: slot.primaryResId
                                val drawable = try {
                                    base.getDrawable(resId, null)?.mutate()
                                } catch (_: Throwable) {
                                    null
                                } ?: continue
                                bmp.eraseColor(0)
                                drawable.setBounds(0, 0, TEMPLATE_ICON_SIZE_PX, TEMPLATE_ICON_SIZE_PX)
                                drawable.colorFilter = tintFilter
                                drawable.draw(canvas)
                                pngBuf.reset()
                                bmp.compress(Bitmap.CompressFormat.PNG, 100, pngBuf)
                                zos.putNextEntry(ZipEntry("icons/${slot.name}.png"))
                                zos.write(pngBuf.toByteArray())
                                zos.closeEntry()
                            }
                        } finally {
                            bmp.recycle()
                        }
                    }
                }
                AndroidUtilities.runOnUIThread { onComplete(true, "") }
            } catch (t: Throwable) {
                AndroidUtilities.runOnUIThread {
                    onComplete(false, t.message ?: BalgramLocale.tr("Ошибка создания шаблона", "Failed to create template"))
                }
            }
        }
    }

    private fun buildTemplateReadme(): String {
        val sb = StringBuilder()
        sb.appendLine("==========================================================")
        sb.appendLine("  balGram Pure — Шаблон набора иконок (.zip / .bicons)")
        sb.appendLine("==========================================================")
        sb.appendLine()
        sb.appendLine("ИНСТРУКЦИЯ (RU):")
        sb.appendLine("1. Отредактируйте manifest.json:")
        sb.appendLine("   - id       : уникальный идентификатор (латиница, цифры, _ и -)")
        sb.appendLine("   - name     : название пака в списке")
        sb.appendLine("   - author   : ваш ник или имя")
        sb.appendLine("   - version  : версия (например \"1.0\")")
        sb.appendLine("   - tintable : true  — иконки автоматически перекрашиваются под тему")
        sb.appendLine("                false — сохраняются оригинальные цвета PNG/WebP")
        sb.appendLine("   - fallback : \"solar_linear\" или \"telegram\" для пропущенных слотов")
        sb.appendLine("2. Перерисуйте нужные иконки в папке icons/ (формат PNG или WebP).")
        sb.appendLine("   - Рекомендуемый размер: 96x96 px (максимум 512x512 px, до 512 КБ).")
        sb.appendLine("   - Лишние файлы можно удалить — пропущенные слоты возьмутся из fallback.")
        sb.appendLine("3. Упакуйте manifest.json и папку icons/ обратно в .zip (можно переименовать в .bicons).")
        sb.appendLine("4. Импортируйте архив в: Настройки → balGram Pure → Внешний вид → Наборы иконок.")
        sb.appendLine()
        sb.appendLine("INSTRUCTIONS (EN):")
        sb.appendLine("1. Edit manifest.json (id, name, author, version, tintable, fallback).")
        sb.appendLine("2. Replace desired icons in icons/ (.png or .webp, 96x96 px recommended, max 512x512 px).")
        sb.appendLine("3. Zip manifest.json + icons/ (optionally rename to .bicons) and import in Icon Packs.")
        sb.appendLine()
        sb.appendLine("ТАБЛИЦА СЛОТОВ (${SLOTS.size}):")
        sb.appendLine("----------------------------------------------------------")
        sb.appendLine(String.format(Locale.ROOT, "%-20s | %-24s | %s", "slot_name", "Telegram drawable", "Описание / Label"))
        sb.appendLine("----------------------------------------------------------")
        for (slot in SLOTS) {
            sb.appendLine(
                String.format(
                    Locale.ROOT,
                    "%-20s | %-24s | %s / %s",
                    slot.name,
                    slot.primaryResName,
                    slot.labelRu,
                    slot.labelEn
                )
            )
        }
        return sb.toString()
    }
}
