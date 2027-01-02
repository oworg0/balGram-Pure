package com.balgram.pure.ui.theme

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.SparseArray
import android.util.SparseIntArray
import androidx.core.graphics.ColorUtils
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.DesignStyle
import com.balgram.pure.config.BalgramConfig.PureThemeMode
import java.lang.reflect.Modifier
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.NotificationCenter
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ActionBar.ThemeBind
import org.telegram.ui.LaunchActivity

/**
 * Single fast entry point hooked from Theme.getColor / Theme.getCurrentColor /
 * Theme.isCurrentThemeDark / ChatActivity.ThemeDelegate.
 * In CLASSIC + SYSTEM + no custom accent, returns stock Telegram colors with zero allocations.
 */
object PureThemeManager {

    const val NATIVE_EMERALD_LIGHT_NAME = "Emerald"
    const val NATIVE_EMERALD_DARK_NAME = "Emerald Dark"
    const val NATIVE_EMERALD_LIGHT_ASSET = "emerald_light"
    const val NATIVE_EMERALD_DARK_ASSET = "emerald_dark"
    private const val BUNDLED_PATTERN_SLUG = "fqv01SQemVIBAAAApND8LDRUhRU"
    private const val TEXT_KEY_NONE: Byte = 0
    private const val TEXT_KEY_PRIMARY: Byte = 1
    private const val TEXT_KEY_SECONDARY: Byte = 2
    private const val DARK_MIN_TEXT_LUMINANCE = 0.22
    private const val LIGHT_MAX_TEXT_LUMINANCE = 0.72
    private const val MIN_SECONDARY_CONTRAST = 4.5
    private const val MIN_OPAQUE_ALPHA = 160

    private data class WallpaperCacheKey(
        val accentColor: Int,
        val mode: PureThemeMode,
        val isDark: Boolean
    )

    @Volatile
    private var emeraldLightWallpaper: Drawable? = null

    @Volatile
    private var emeraldDarkWallpaper: Drawable? = null

    @Volatile
    private var tintedWallpaperCacheKey: WallpaperCacheKey? = null

    @Volatile
    private var tintedWallpaperCache: Drawable? = null

    @Volatile
    private var active: Boolean = false

    @Volatile
    private var currentPalette: PureThemePalette? = null

    @Volatile
    private var colorMap: SparseIntArray? = null

    @Volatile
    private var colorMapDirty: Boolean = true

    @Volatile
    private var cachedStyle: DesignStyle = DesignStyle.CLASSIC

    @Volatile
    private var cachedMode: PureThemeMode = PureThemeMode.SYSTEM

    @Volatile
    private var cachedAccent: Int = 0

    @Volatile
    private var cachedEmeraldDark: Boolean = true

    @Volatile
    private var initialized: Boolean = false

    @Volatile
    private var darkBaseColorsCache: SparseIntArray? = null

    @Volatile
    private var lightBaseColorsCache: SparseIntArray? = null

    @Volatile
    private var textKeyKinds: ByteArray? = null

    @Volatile
    private var primaryTextKeys: IntArray? = null

    @Volatile
    private var secondaryTextKeys: IntArray? = null

    @Volatile
    private var cachedSafeSecondary: Int = 0

    private val lock = Any()

    /**
     * Reads Telegram's underlying active theme polarity without calling Theme.isCurrentThemeDark()
     * (avoiding recursion). Falls back to Android night-mode config before Theme is ready.
     */
    private fun resolveActiveThemeDarkFlag(): Boolean {
        return try {
            val activeTheme = Theme.getActiveTheme()
            if (activeTheme != null) {
                activeTheme.isDark
            } else {
                val ctx = ApplicationLoader.applicationContext
                if (ctx != null) {
                    (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                        android.content.res.Configuration.UI_MODE_NIGHT_YES
                } else {
                    true
                }
            }
        } catch (_: Throwable) {
            true
        }
    }

    private fun ensureEmeraldPolarityFresh() {
        if (cachedMode != PureThemeMode.EMERALD) return
        val nowDark = resolveActiveThemeDarkFlag()
        if (nowDark != cachedEmeraldDark) {
            synchronized(lock) {
                if (cachedMode == PureThemeMode.EMERALD) {
                    val freshDark = resolveActiveThemeDarkFlag()
                    if (freshDark != cachedEmeraldDark) {
                        updateConfigStateLocked()
                        rebuildCacheLocked()
                    }
                }
            }
        }
    }

    @JvmStatic
    fun isEmeraldThemeName(name: String?): Boolean =
        name == NATIVE_EMERALD_LIGHT_NAME || name == NATIVE_EMERALD_DARK_NAME

    @JvmStatic
    fun isEmeraldAssetName(assetName: String?): Boolean =
        assetName == NATIVE_EMERALD_LIGHT_ASSET || assetName == NATIVE_EMERALD_DARK_ASSET

    @JvmStatic
    fun getEmeraldBaseAssetName(assetName: String?): String =
        if (assetName == NATIVE_EMERALD_DARK_ASSET) "darkblue.attheme" else "bluebubbles.attheme"

    @JvmStatic
    fun isEmeraldActive(): Boolean {
        if (!initialized && BalgramConfig.isInitialized()) init()
        return cachedMode == PureThemeMode.EMERALD
    }

    @JvmStatic
    fun shouldUseTintedWallpaper(): Boolean {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        return currentPalette != null || cachedAccent != 0
    }

    @JvmStatic
    fun clearWallpaperCache() {
        tintedWallpaperCacheKey = null
        tintedWallpaperCache = null
        emeraldLightWallpaper = null
        emeraldDarkWallpaper = null
    }

    @JvmStatic
    fun getTintedWallpaper(): Drawable {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        val palette = currentPalette
        val mode = palette?.mode ?: cachedMode
        val isDark = palette?.isDark ?: resolveActiveThemeDarkFlag()
        val accent = palette?.accent ?: if (cachedAccent != 0) (cachedAccent or 0xFF000000.toInt()) else getEffectiveAccentColor()
        val key = WallpaperCacheKey(accent, mode, isDark)
        val cached = tintedWallpaperCache
        if (cached != null && key == tintedWallpaperCacheKey) {
            return cached
        }
        val created = if (mode == PureThemeMode.EMERALD && cachedAccent == 0) {
            PureDrawableFactory.createEmeraldChatWallpaper(isDark)
        } else {
            PureDrawableFactory.createTintedChatWallpaper(
                accentColor = accent,
                isDark = isDark,
                isAmoled = mode == PureThemeMode.BLACK
            )
        }
        tintedWallpaperCacheKey = key
        tintedWallpaperCache = created
        return created
    }

    @JvmStatic
    fun getEmeraldWallpaper(): Drawable = getTintedWallpaper()

    @JvmStatic
    fun getEmeraldWallpaper(isDark: Boolean): Drawable {
        val existing = if (isDark) emeraldDarkWallpaper else emeraldLightWallpaper
        if (existing != null) return existing
        val created = PureDrawableFactory.createEmeraldChatWallpaper(isDark)
        if (isDark) {
            emeraldDarkWallpaper = created
        } else {
            emeraldLightWallpaper = created
        }
        return created
    }

    @JvmStatic
    fun registerNativeEmeraldTheme(
        info: Theme.ThemeInfo,
        accent: Theme.ThemeAccent,
        isDark: Boolean,
        themes: ArrayList<Theme.ThemeInfo>,
        themesDict: HashMap<String, Theme.ThemeInfo>
    ) {
        val name = if (isDark) NATIVE_EMERALD_DARK_NAME else NATIVE_EMERALD_LIGHT_NAME
        val asset = if (isDark) NATIVE_EMERALD_DARK_ASSET else NATIVE_EMERALD_LIGHT_ASSET
        val palette = PureThemePalette.resolve(PureThemeMode.EMERALD, DesignStyle.MINIMAL_PILL, 0, isDark)
            ?: return
        val gradientEnd = if (isDark) 0xFF0E2820.toInt() else 0xFFD8F0E4.toInt()
        info.name = name
        info.assetName = asset
        info.previewBackgroundColor = palette.background
        info.previewBackgroundGradientColor1 = gradientEnd
        info.previewInColor = palette.inBubble
        info.previewOutColor = palette.outBubble
        info.sortIndex = if (isDark) 6 else 5
        info.currentAccentId = 0
        info.defaultAccentCount = 1
        info.accentBaseColor = palette.accent
        accent.id = 0
        accent.isDefault = true
        accent.parentTheme = info
        accent.accentColor = palette.accent
        accent.myMessagesAccentColor = 0
        accent.backgroundOverrideColor = palette.background.toLong()
        accent.backgroundGradientOverrideColor1 = gradientEnd.toLong()
        accent.patternSlug = BUNDLED_PATTERN_SLUG
        accent.patternIntensity = 0.50f
        info.themeAccents = arrayListOf(accent)
        info.themeAccentsMap = SparseArray<Theme.ThemeAccent>().apply { put(0, accent) }
        themes.add(info)
        themesDict[name] = info
    }

    @JvmStatic
    fun buildNativeEmeraldColors(assetName: String?, baseColors: SparseIntArray): SparseIntArray {
        val isDark = assetName == NATIVE_EMERALD_DARK_ASSET
        val palette = PureThemePalette.resolve(PureThemeMode.EMERALD, BalgramConfig.getDesignStyle(), 0, isDark)
            ?: return baseColors
        val result = baseColors.clone()
        populateFullPalette(result, palette)
        result.put(Theme.key_wallpaperFileOffset, -1)
        return result
    }

    @JvmStatic
    fun onNativeThemeSelected(themeInfo: Theme.ThemeInfo?) {
        if (!BalgramConfig.isInitialized() || themeInfo == null) return
        val name = themeInfo.name
        if (isEmeraldThemeName(name)) {
            if (BalgramConfig.getPureThemeMode() != PureThemeMode.EMERALD) {
                BalgramConfig.setPureThemeMode(PureThemeMode.EMERALD)
            }
            refreshCache()
        } else if (BalgramConfig.getPureThemeMode() == PureThemeMode.EMERALD) {
            BalgramConfig.setPureThemeMode(PureThemeMode.SYSTEM)
            refreshCache()
        }
    }

    private fun disableAutoNightMode() {
        try {
            Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_NONE
            Theme.saveAutoNightThemeConfig()
        } catch (_: Throwable) {
        }
    }

    private fun restoreSystemAutoNightIfNone() {
        try {
            if (Build.VERSION.SDK_INT >= 29 &&
                Theme.selectedAutoNightType == Theme.AUTO_NIGHT_TYPE_NONE &&
                Theme.getCurrentNightTheme() != null
            ) {
                Theme.selectedAutoNightType = Theme.AUTO_NIGHT_TYPE_SYSTEM
                Theme.saveAutoNightThemeConfig()
            }
        } catch (_: Throwable) {
        }
    }

    @JvmStatic
    fun syncNativeThemeForMode(context: Context?, mode: PureThemeMode) {
        val ctx = context ?: ApplicationLoader.applicationContext ?: return
        val prefs = ctx.getSharedPreferences("themeconfig", Context.MODE_PRIVATE)
        val currentlyDark = isDarkThemeOverride() ?: resolveActiveThemeDarkFlag()
        if (mode != PureThemeMode.SYSTEM) {
            disableAutoNightMode()
        } else {
            restoreSystemAutoNightIfNone()
        }
        if (mode == PureThemeMode.EMERALD) {
            val targetName = if (currentlyDark) NATIVE_EMERALD_DARK_NAME else NATIVE_EMERALD_LIGHT_NAME
            val target = Theme.getTheme(targetName)
            prefs.edit()
                .putString("lastDayTheme", NATIVE_EMERALD_LIGHT_NAME)
                .putString("lastDarkTheme", NATIVE_EMERALD_DARK_NAME)
                .apply()
            if (target != null) {
                refreshCache()
                Theme.applyTheme(target, false)
            }
        } else {
            val activeTheme = Theme.getActiveTheme()
            if (activeTheme != null && isEmeraldThemeName(activeTheme.name)) {
                val targetDark = when (mode) {
                    PureThemeMode.BLACK -> true
                    PureThemeMode.WHITE -> false
                    else -> currentlyDark
                }
                val fallbackName = if (targetDark) "Dark Blue" else "Blue"
                val fallback = Theme.getTheme(fallbackName)
                prefs.edit()
                    .putString("lastDayTheme", "Blue")
                    .putString("lastDarkTheme", "Dark Blue")
                    .apply()
                if (fallback != null) {
                    refreshCache()
                    Theme.applyTheme(fallback, mode == PureThemeMode.SYSTEM && targetDark)
                }
            }
        }
    }

    @JvmStatic
    fun init() {
        if (initialized) return
        synchronized(lock) {
            if (initialized) return
            if (!BalgramConfig.isInitialized()) return
            initLocked()
        }
    }

    private fun initLocked() {
        BalgramConfig.addListener { key ->
            when (key) {
                BalgramConfig.KEY_DESIGN_STYLE,
                BalgramConfig.KEY_PURE_THEME_MODE,
                BalgramConfig.KEY_ACCENT_COLOR -> synchronized(lock) {
                    updateConfigStateLocked()
                    clearWallpaperCache()
                    colorMapDirty = true
                    colorMap = null
                    AndroidUtilities.runOnUIThread {
                        try {
                            ClassicDrawerHelper.syncLockState()
                            ClassicDrawerHelper.refreshDrawer()
                        } catch (_: Throwable) {
                        }
                    }
                }
            }
        }
        updateConfigStateLocked()
        colorMapDirty = true
        colorMap = null
        initialized = true
    }

    @JvmStatic
    fun refreshCache() {
        if (!BalgramConfig.isInitialized()) return
        synchronized(lock) {
            if (!initialized) {
                initLocked()
            } else {
                updateConfigStateLocked()
            }
            rebuildCacheLocked()
        }
    }

    /**
     * Updates theme mode/style/accent/palette purely from BalgramConfig without touching Theme.
     * Safe to invoke before NativeLoader.initNativeLibs().
     */
    private fun updateConfigStateLocked() {
        val style = BalgramConfig.getDesignStyle()
        val mode = BalgramConfig.getPureThemeMode()
        val rawAccent = BalgramConfig.getAccentColorOverride()
        val accentOverride = if (mode == PureThemeMode.EMERALD) 0 else rawAccent
        val emeraldDark = if (mode == PureThemeMode.EMERALD) resolveActiveThemeDarkFlag() else true

        cachedStyle = style
        cachedMode = mode
        cachedAccent = accentOverride
        cachedEmeraldDark = emeraldDark

        val palette = PureThemePalette.resolve(mode, style, accentOverride, emeraldDark)
        currentPalette = palette
        cachedSafeSecondary = if (palette != null) resolveAccessibleSecondary(palette) else 0
        active = palette != null || accentOverride != 0
    }

    private fun resolveAccessibleSecondary(p: PureThemePalette): Int {
        var color = p.textSecondary or 0xFF000000.toInt()
        val surface = p.surface or 0xFF000000.toInt()
        val background = p.background or 0xFF000000.toInt()
        if (ColorUtils.calculateContrast(color, surface) >= MIN_SECONDARY_CONTRAST &&
            ColorUtils.calculateContrast(color, background) >= MIN_SECONDARY_CONTRAST
        ) {
            return color
        }
        val target = p.textPrimary or 0xFF000000.toInt()
        var step = 1
        while (step <= 10) {
            color = PureThemePalette.mix(p.textSecondary or 0xFF000000.toInt(), target, step * 0.1f)
            if (ColorUtils.calculateContrast(color, surface) >= MIN_SECONDARY_CONTRAST &&
                ColorUtils.calculateContrast(color, background) >= MIN_SECONDARY_CONTRAST
            ) {
                return color
            }
            step++
        }
        return target
    }

    /**
     * When PureTheme polarity differs from Telegram's underlying base theme (e.g. BLACK over
     * light Blue, or WHITE over Dark Blue), supplies a cached polarity-matched stock preset
     * so unmapped keys never inherit opposite-polarity colors.
     */
    @JvmStatic
    fun resolveBaseTableForRefresh(
        currentNoAccent: SparseIntArray,
        underlyingDark: Boolean
    ): SparseIntArray {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        val palette = currentPalette ?: return currentNoAccent
        if (palette.isDark == underlyingDark) return currentNoAccent
        val wantDark = palette.isDark
        val existing = if (wantDark) darkBaseColorsCache else lightBaseColorsCache
        if (existing != null && existing.size() > 0) return existing
        synchronized(lock) {
            val recheck = if (wantDark) darkBaseColorsCache else lightBaseColorsCache
            if (recheck != null && recheck.size() > 0) return recheck
            return try {
                val asset = if (wantDark) "darkblue.attheme" else "bluebubbles.attheme"
                val loaded = Theme.getThemeFileValues(null, asset, null)
                if (loaded != null && loaded.size() > 0) {
                    if (wantDark) {
                        darkBaseColorsCache = loaded
                    } else {
                        lightBaseColorsCache = loaded
                    }
                    loaded
                } else {
                    currentNoAccent
                }
            } catch (_: Throwable) {
                currentNoAccent
            }
        }
    }

    private fun ensureTextKeysClassified() {
        if (textKeyKinds != null && primaryTextKeys != null && secondaryTextKeys != null) return
        synchronized(lock) {
            if (textKeyKinds != null && primaryTextKeys != null && secondaryTextKeys != null) return
            val primaryList = ArrayList<Int>(48)
            val secondaryList = ArrayList<Int>(48)
            var maxKey = 0
            val discovered = ArrayList<Pair<Int, String>>(256)
            try {
                val fields = Theme::class.java.declaredFields
                for (field in fields) {
                    val mod = field.modifiers
                    if (!Modifier.isPublic(mod) || !Modifier.isStatic(mod) || !Modifier.isFinal(mod)) continue
                    if (field.type != Int::class.javaPrimitiveType) continue
                    val fieldName = field.name
                    if (!fieldName.startsWith("key_")) continue
                    val key = try {
                        field.getInt(null)
                    } catch (_: Throwable) {
                        continue
                    }
                    if (key < 0) continue
                    if (key > maxKey) maxKey = key
                    discovered.add(key to fieldName.substring(4))
                }
            } catch (_: Throwable) {
            }
            val kinds = ByteArray((maxKey + 1).coerceAtLeast(1))
            for ((key, name) in discovered) {
                val kind = classifyTextKeyName(name)
                if (kind == TEXT_KEY_PRIMARY) {
                    kinds[key] = TEXT_KEY_PRIMARY
                    primaryList.add(key)
                } else if (kind == TEXT_KEY_SECONDARY) {
                    kinds[key] = TEXT_KEY_SECONDARY
                    secondaryList.add(key)
                }
            }
            primaryTextKeys = primaryList.toIntArray()
            secondaryTextKeys = secondaryList.toIntArray()
            textKeyKinds = kinds
        }
    }

    private fun classifyTextKeyName(name: String): Byte {
        // Skip colored/outgoing bubble keys (case-sensitive so "About" is not matched)
        if (name.contains("Out") || name.contains("_out") || name.startsWith("out_")) {
            return TEXT_KEY_NONE
        }
        val lower = name.lowercase()
        // Allow text keys prefixed with "windowBackgroundWhite*" (e.g. windowBackgroundWhiteBlackText / GrayText)
        val bgCheckLower = if (name.startsWith("windowBackgroundWhite") && name.length > 21) {
            name.substring(21).lowercase()
        } else {
            lower
        }
        // Non-text visual layers, surfaces, lines, media/photo overlays, and accent-button labels
        if (bgCheckLower.contains("background") ||
            lower.contains("shadow") ||
            lower.contains("divider") ||
            lower.contains("line") ||
            lower.contains("selector") ||
            lower.contains("highlight") ||
            lower.contains("border") ||
            lower.contains("stroke") ||
            lower.contains("overlay") ||
            lower.contains("photo") ||
            lower.contains("media") ||
            lower.contains("video") ||
            lower.contains("wallpaper") ||
            lower.contains("check") ||
            lower.contains("badge") ||
            lower.contains("counter") ||
            lower.contains("cursor") ||
            lower.contains("progress") ||
            lower.contains("seekbar") ||
            lower.contains("waveform") ||
            lower.contains("scrollbar") ||
            lower.contains("icon") ||
            lower.contains("image") ||
            lower.contains("thumb") ||
            lower.contains("track") ||
            lower.contains("glow") ||
            lower.contains("fade") ||
            lower.contains("hairline") ||
            lower.contains("ripple") ||
            lower.contains("buttontext") ||
            lower.contains("featuredstickers_buttontext") ||
            lower.contains("servicetext") ||
            lower.contains("servicelink") ||
            lower.contains("returntocall") ||
            lower.contains("avatar_text") ||
            lower.contains("avatar_nameinmessage") ||
            lower.contains("fastscrolltext") ||
            lower.contains("telegram_color") ||
            lower.contains("archivetext") ||
            lower.contains("unreadmessagesstart") ||
            lower.contains("voipgroup_") ||
            lower.contains("gifsavehint") ||
            lower.contains("hintpanel") ||
            lower.contains("undo_") ||
            lower.contains("stickerreply") ||
            lower.contains("stickername") ||
            lower.contains("locationplaceholder") ||
            lower.contains("previewduration") ||
            lower.contains("previewgame") ||
            lower.contains("secrettime") ||
            lower.contains("passport_authorize") ||
            lower.contains("contacts_invite") ||
            lower.contains("chats_menuname") ||
            lower.contains("statusbar") ||
            lower.contains("changephoneinfo") ||
            lower.contains("inputfield") ||
            lower.endsWith("panel") ||
            lower.contains("linkplaceholder") && !lower.endsWith("text") ||
            lower.startsWith("text_red") ||
            lower.startsWith("code_")
        ) {
            return TEXT_KEY_NONE
        }

        val isPrimary = name.contains("BlackText") ||
            name.contains("Title") ||
            name.contains("Name") ||
            name.contains("Performer") ||
            name.contains("MessageText") ||
            name.contains("ActionModeDefaultTitle") ||
            (name.contains("Search") && !name.contains("Placeholder")) ||
            name.contains("ValueText") ||
            name.contains("SubmenuItem") ||
            name.contains("ActionModeReactionText") ||
            name.endsWith("PanelText")
        if (isPrimary) return TEXT_KEY_PRIMARY

        val isSecondary = name.contains("GrayText") ||
            name.contains("Subtitle") ||
            name.contains("Status") ||
            name.contains("Hint") ||
            name.contains("Placeholder") ||
            name.contains("Date") ||
            name.contains("Time") ||
            name.contains("Duration") ||
            name.contains("SectionText") ||
            name.contains("Description") ||
            name.contains("Info") ||
            name.contains("Caption")
        if (isSecondary) return TEXT_KEY_SECONDARY

        return TEXT_KEY_NONE
    }

    private fun readFallbackTableColor(target: SparseIntArray, key: Int): Int? {
        val idx = target.indexOfKey(key)
        if (idx >= 0) return target.valueAt(idx)
        return try {
            val defaults = Theme.getDefaultColors()
            if (defaults != null && key >= 0 && key < defaults.size) {
                val c = defaults[key]
                if (c != 0) return c
            }
            val resolved = Theme.getDefaultColor(key)
            if (resolved == 0 || resolved == 0xFFFF0000.toInt()) null else resolved
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyContrastSafetyFilter(
        target: SparseIntArray,
        explicitMap: SparseIntArray,
        p: PureThemePalette
    ) {
        if (p.mode == PureThemeMode.SYSTEM) return
        ensureTextKeysClassified()
        val primaryKeys = primaryTextKeys ?: return
        val secondaryKeys = secondaryTextKeys ?: return
        val safePrimary = p.textPrimary or 0xFF000000.toInt()
        val safeSecondary = if (cachedSafeSecondary != 0) cachedSafeSecondary else resolveAccessibleSecondary(p)

        if (p.isDark) {
            for (key in primaryKeys) {
                if (explicitMap.indexOfKey(key) >= 0) continue
                val color = readFallbackTableColor(target, key) ?: continue
                if (Color.alpha(color) >= MIN_OPAQUE_ALPHA &&
                    ColorUtils.calculateLuminance(color) < DARK_MIN_TEXT_LUMINANCE
                ) {
                    target.put(key, safePrimary)
                }
            }
            for (key in secondaryKeys) {
                if (explicitMap.indexOfKey(key) >= 0) continue
                val color = readFallbackTableColor(target, key) ?: continue
                if (Color.alpha(color) >= MIN_OPAQUE_ALPHA &&
                    ColorUtils.calculateLuminance(color) < DARK_MIN_TEXT_LUMINANCE
                ) {
                    target.put(key, safeSecondary)
                }
            }
        } else {
            for (key in primaryKeys) {
                if (explicitMap.indexOfKey(key) >= 0) continue
                val color = readFallbackTableColor(target, key) ?: continue
                if (Color.alpha(color) >= MIN_OPAQUE_ALPHA &&
                    ColorUtils.calculateLuminance(color) > LIGHT_MAX_TEXT_LUMINANCE
                ) {
                    target.put(key, safePrimary)
                }
            }
            for (key in secondaryKeys) {
                if (explicitMap.indexOfKey(key) >= 0) continue
                val color = readFallbackTableColor(target, key) ?: continue
                if (Color.alpha(color) >= MIN_OPAQUE_ALPHA &&
                    ColorUtils.calculateLuminance(color) > LIGHT_MAX_TEXT_LUMINANCE
                ) {
                    target.put(key, safeSecondary)
                }
            }
        }
    }

    private fun rebuildCacheLocked() {
        val palette = currentPalette
        val accentOverride = cachedAccent

        val map = SparseIntArray(256)
        if (palette != null) {
            populateFullPalette(map, palette)
            active = true
        } else if (accentOverride != 0) {
            populateAccentOnly(map, accentOverride or 0xFF000000.toInt())
            active = true
        } else {
            active = false
        }
        colorMap = map
        colorMapDirty = false
    }

    @JvmStatic
    fun isOverrideActive(): Boolean {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        return active
    }

    @JvmStatic
    fun getActivePalette(): PureThemePalette? {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        return currentPalette
    }

    @JvmStatic
    fun isDarkThemeOverride(): Boolean? {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        val palette = currentPalette ?: return null
        return palette.isDark
    }

    @JvmStatic
    fun getColorOverride(key: Int, originalColor: Int): Int {
        if (!initialized) {
            if (!BalgramConfig.isInitialized()) return originalColor
            init()
        }
        ensureEmeraldPolarityFresh()
        if (!active) return originalColor
        val dirty = colorMapDirty
        var map = colorMap
        if (dirty || map == null) {
            synchronized(lock) {
                if (!active) return originalColor
                if (colorMapDirty || colorMap == null) {
                    rebuildCacheLocked()
                }
                map = colorMap
            }
        }
        val resolved = map ?: return originalColor
        val idx = resolved.indexOfKey(key)
        if (idx >= 0) return resolved.valueAt(idx)
        val palette = currentPalette
        if (palette != null && palette.isDark && Color.alpha(originalColor) >= MIN_OPAQUE_ALPHA) {
            val kinds = textKeyKinds
            if (kinds != null && key >= 0 && key < kinds.size) {
                val kind = kinds[key]
                if (kind != TEXT_KEY_NONE && ColorUtils.calculateLuminance(originalColor) < DARK_MIN_TEXT_LUMINANCE) {
                    return if (kind == TEXT_KEY_PRIMARY) {
                        palette.textPrimary
                    } else {
                        if (cachedSafeSecondary != 0) cachedSafeSecondary else palette.textSecondary
                    }
                }
            }
        }
        return originalColor
    }

    /**
     * Publishes active PureTheme overrides directly into Telegram's color table right after
     * refreshThemeColors() rebuilds it, ensuring direct table readers and resource builders
     * never observe stale stock colors. No-op in CLASSIC + SYSTEM without custom accent.
     */
    @JvmStatic
    fun applyOverridesToTable(target: SparseIntArray?) {
        if (target == null) return
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        if (!active) return
        var map = colorMap
        if (colorMapDirty || map == null) {
            synchronized(lock) {
                if (!active) return
                if (colorMapDirty || colorMap == null) {
                    rebuildCacheLocked()
                }
                map = colorMap
            }
        }
        val resolved = map ?: return
        for (i in 0 until resolved.size()) {
            target.put(resolved.keyAt(i), resolved.valueAt(i))
        }
        val palette = currentPalette
        if (palette != null) {
            applyContrastSafetyFilter(target, resolved, palette)
        }
    }

    @JvmStatic
    fun getEffectiveAccentColor(): Int {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        val override = cachedAccent
        if (override != 0) return override or 0xFF000000.toInt()
        val palette = currentPalette
        if (palette != null) return palette.accent
        return Theme.getColor(Theme.key_windowBackgroundWhiteBlueText4)
    }

    @JvmStatic
    fun getOnAccentColor(accentColor: Int = getEffectiveAccentColor()): Int {
        val palette = currentPalette
        if (palette != null && accentColor == palette.accent) return palette.onAccent
        return PureThemePalette.contrastOnColor(accentColor)
    }

    /**
     * Returns a strictly high-contrast foreground color (text / icon / arrow)
     * for solid colored bot/inline buttons (PRIMARY, SUCCESS, DANGER).
     * Never paints button text in the same accent color as its background.
     */
    @JvmStatic
    fun getBotButtonOnColor(bgColor: Int, alpha: Float = 1f): Int {
        val baseOpaque = bgColor or 0xFF000000.toInt()
        val palette = currentPalette
        val backdrop = palette?.background
            ?: if (Theme.isCurrentThemeDark()) 0xFF0E1621.toInt() else 0xFFFFFFFF.toInt()
        val effectiveBg = if (alpha < 0.99f) {
            ColorUtils.compositeColors(
                ColorUtils.setAlphaComponent(baseOpaque, (alpha.coerceIn(0f, 1f) * 255f).toInt()),
                backdrop or 0xFF000000.toInt()
            )
        } else {
            baseOpaque
        }
        if (palette != null && baseOpaque == palette.accent && alpha >= 0.8f) {
            return palette.onAccent
        }
        val darkCandidate = if (palette != null && palette.isDark) 0xFF042117.toInt().let {
            if (palette.mode == PureThemeMode.EMERALD) it else 0xFF0B0B0C.toInt()
        } else {
            0xFF0B0B0C.toInt()
        }
        val contrastWhite = ColorUtils.calculateContrast(0xFFFFFFFF.toInt(), effectiveBg)
        val contrastDark = ColorUtils.calculateContrast(darkCandidate, effectiveBg)
        return if (contrastWhite >= contrastDark) 0xFFFFFFFF.toInt() else darkCandidate
    }

    @JvmStatic
    fun resolveMediaSendButtonBg(fallbackColor: Int): Int {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        val palette = currentPalette
        if (palette != null) return palette.accent
        if (cachedAccent != 0) return cachedAccent or 0xFF000000.toInt()
        return fallbackColor
    }

    @JvmStatic
    fun resolveMediaSendButtonIcon(bgColor: Int, fallbackColor: Int): Int {
        if (!isOverrideActive()) return fallbackColor
        return getOnAccentColor(bgColor)
    }

    @JvmStatic
    fun getDialogsTimeBoldAccentColor(originalColor: Int): Int {
        if (!initialized && BalgramConfig.isInitialized()) init()
        ensureEmeraldPolarityFresh()
        val palette = currentPalette
        if (palette != null) return palette.textSecondary
        if (cachedAccent != 0) return Theme.getColor(Theme.key_chats_date)
        return originalColor
    }

    private fun populateAccentKeys(
        map: SparseIntArray,
        accent: Int,
        onAccent: Int,
        isDark: Boolean,
        isEmeraldDefault: Boolean
    ) {
        val pressed = PureThemePalette.mix(accent, 0xFF000000.toInt(), 0.16f)
        val soft = PureThemePalette.withAlpha(accent, if (isDark) 0x2E else 0x22)
        val readableAccent = if (isDark && ColorUtils.calculateLuminance(accent) < 0.28) {
            PureThemePalette.mix(accent, 0xFFFFFFFF.toInt(), 0.28f)
        } else {
            accent
        }

        map.put(Theme.key_telegram_color, accent)
        map.put(Theme.key_telegram_color_text, onAccent)
        map.put(Theme.key_telegram_color_dialogsLogo, readableAccent)

        map.put(Theme.key_glass_tabSelected, readableAccent)
        map.put(Theme.key_glass_tabSelectedText, readableAccent)

        map.put(Theme.key_windowBackgroundWhiteBlueText, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueText2, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueText3, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueText4, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueText5, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueText6, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueText7, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueHeader, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueButton, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueIcon, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteValueText, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteLinkText, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteLinkSelection, soft)
        map.put(Theme.key_windowBackgroundChecked, accent)
        map.put(Theme.key_windowBackgroundCheckText, onAccent)
        map.put(Theme.key_windowBackgroundWhiteInputFieldActivated, accent)

        // Bind cursor, selection handles, and text selection highlight strictly to active accent
        val cursorColor = readableAccent
        val inSelectColor = PureThemePalette.withAlpha(if (isEmeraldDefault) (if (isDark) 0xFF34D399.toInt() else 0xFF107E56.toInt()) else accent, if (isDark) 0x52 else 0x3D)
        val outSelectColor = when {
            isEmeraldDefault -> PureThemePalette.withAlpha(if (isDark) 0xFF34D399.toInt() else 0xFFFFFFFF.toInt(), if (isDark) 0x45 else 0x36)
            ColorUtils.calculateLuminance(accent) > 0.7 -> 0x330B0B0C
            else -> PureThemePalette.withAlpha(accent, 0x45)
        }
        map.put(Theme.key_chat_messagePanelCursor, cursorColor)
        map.put(Theme.key_chat_TextSelectionCursor, cursorColor)
        map.put(Theme.key_chat_outTextSelectionCursor, cursorColor)
        map.put(Theme.key_groupcreate_cursor, cursorColor)
        map.put(Theme.key_chat_textSelectBackground, inSelectColor)
        map.put(Theme.key_chat_inTextSelectionHighlight, inSelectColor)
        map.put(Theme.key_chat_outTextSelectionHighlight, outSelectColor)

        map.put(Theme.key_switchTrackChecked, accent)
        map.put(Theme.key_switchTrackBlueChecked, accent)
        map.put(Theme.key_switch2TrackChecked, accent)
        map.put(Theme.key_switchTrackBlueSelectorChecked, soft)
        map.put(Theme.key_radioBackgroundChecked, accent)
        map.put(Theme.key_checkbox, accent)
        map.put(Theme.key_checkboxCheck, onAccent)
        map.put(Theme.key_checkboxSquareBackground, accent)
        map.put(Theme.key_checkboxSquareCheck, onAccent)
        map.put(Theme.key_progressCircle, readableAccent)
        map.put(Theme.key_fastScrollActive, accent)
        map.put(Theme.key_inappPlayerPlayPause, readableAccent)
        map.put(Theme.key_iv_ab_progress, accent)
        map.put(Theme.key_changephoneinfo_image2, accent)
        map.put(Theme.key_voipgroup_windowBackgroundWhiteInputFieldActivated, accent)
        map.put(Theme.key_botKeyboard_button_primary, accent)
        map.put(Theme.key_player_progress, accent)
        map.put(Theme.key_player_buttonActive, readableAccent)
        map.put(Theme.key_dialogLineProgress, accent)
        map.put(Theme.key_dialogLineProgressBackground, soft)
        map.put(Theme.key_dialog_inlineProgress, accent)
        map.put(Theme.key_dialog_inlineProgressBackground, soft)

        map.put(Theme.key_dialogTopBackground, if (isDark) PureThemePalette.mix(0xFF0E1113.toInt(), accent, 0.22f) else accent)
        map.put(Theme.key_dialogInputFieldActivated, accent)
        map.put(Theme.key_dialogCheckboxSquareBackground, accent)
        map.put(Theme.key_dialogCheckboxSquareCheck, onAccent)
        map.put(Theme.key_dialogRadioBackgroundChecked, accent)
        map.put(Theme.key_dialogRoundCheckBox, accent)
        map.put(Theme.key_dialogRoundCheckBoxCheck, onAccent)
        map.put(Theme.key_dialogFloatingButton, accent)
        map.put(Theme.key_dialogFloatingButtonPressed, pressed)
        map.put(Theme.key_dialogFloatingIcon, onAccent)

        map.put(Theme.key_dialogTextBlue, readableAccent)
        map.put(Theme.key_dialogTextBlue2, readableAccent)
        map.put(Theme.key_dialogTextBlue4, readableAccent)
        map.put(Theme.key_dialogTextLink, readableAccent)
        map.put(Theme.key_dialogButton, readableAccent)
        map.put(Theme.key_picker_enabledButton, readableAccent)
        map.put(
            Theme.key_undo_cancelColor,
            if (isEmeraldDefault) 0xFF34D399.toInt() else PureThemePalette.mix(accent, 0xFFFFFFFF.toInt(), 0.28f)
        )

        map.put(Theme.key_featuredStickers_addButton, accent)
        map.put(Theme.key_featuredStickers_addButton2, accent)
        map.put(Theme.key_featuredStickers_addButtonPressed, pressed)
        map.put(Theme.key_featuredStickers_buttonText, onAccent)
        map.put(Theme.key_featuredStickers_buttonProgress, onAccent)
        map.put(Theme.key_featuredStickers_addedIcon, readableAccent)
        map.put(Theme.key_featuredStickers_removeButtonText, readableAccent)
        map.put(Theme.key_buttonNeutral, PureThemePalette.withAlpha(accent, 0x1E))
        map.put(Theme.key_buttonNeutralText, readableAccent)

        map.put(Theme.key_actionBarTabActiveText, readableAccent)
        map.put(Theme.key_actionBarTabLine, accent)

        map.put(Theme.key_chats_actionBackground, accent)
        map.put(Theme.key_chats_actionPressedBackground, pressed)
        map.put(Theme.key_chats_actionIcon, onAccent)
        map.put(Theme.key_chats_unreadCounter, accent)
        map.put(Theme.key_chats_unreadCounterText, onAccent)
        map.put(Theme.key_chats_onlineCircle, accent)
        map.put(Theme.key_chats_sentCheck, readableAccent)
        map.put(Theme.key_chats_sentReadCheck, readableAccent)
        map.put(Theme.key_chats_attachMessage, readableAccent)
        map.put(Theme.key_chats_tabUnreadActiveBackground, accent)
        map.put(Theme.key_chats_verifiedBackground, accent)
        map.put(Theme.key_chats_verifiedCheck, onAccent)
        map.put(Theme.key_profile_verifiedBackground, accent)
        map.put(Theme.key_profile_verifiedCheck, onAccent)

        // Always recompute Saved Messages avatar & Archive tones from active accent
        // so switching from Emerald to AMOLED+Blue (or any accent) never leaves green stuck!
        val savedBg = if (isEmeraldDefault) {
            if (isDark) 0xFF16A36E.toInt() else 0xFF148A5E.toInt()
        } else {
            accent
        }
        val savedBg2 = if (isEmeraldDefault) {
            savedBg
        } else {
            PureThemePalette.mix(accent, 0xFF000000.toInt(), 0.16f)
        }
        val archivePullBg = if (isEmeraldDefault) {
            if (isDark) 0xFF123328.toInt() else 0xFFD4EDE1.toInt()
        } else {
            PureThemePalette.mix(if (isDark) 0xFF141518.toInt() else 0xFFE6E8EC.toInt(), accent, 0.24f)
        }
        val archivePullActive = if (isEmeraldDefault) {
            if (isDark) 0xFF187A56.toInt() else 0xFF148A5E.toInt()
        } else {
            accent
        }
        map.put(Theme.key_avatar_backgroundSaved, savedBg)
        map.put(Theme.key_avatar_background2Saved, savedBg2)
        map.put(Theme.key_avatar_backgroundArchivedHidden, savedBg)
        map.put(Theme.key_chats_archiveBackground, savedBg)
        map.put(Theme.key_chats_archivePullDownBackground, archivePullBg)
        map.put(Theme.key_chats_archivePullDownBackgroundActive, archivePullActive)
        map.put(Theme.key_chats_archivePinBackground, archivePullActive)
        map.put(Theme.key_chats_archiveIcon, if (isEmeraldDefault) (if (isDark) 0xFFECF6F2.toInt() else 0xFF107E56.toInt()) else PureThemePalette.contrastOnColor(archivePullActive))
        map.put(Theme.key_chats_archiveText, if (isEmeraldDefault) (if (isDark) 0xFFECF6F2.toInt() else 0xFF107E56.toInt()) else PureThemePalette.contrastOnColor(archivePullActive))

        map.put(Theme.key_chat_goDownButtonCounterBackground, accent)
        map.put(Theme.key_chat_goDownButtonCounter, onAccent)
        map.put(Theme.key_chat_messagePanelSend, readableAccent)
        map.put(Theme.key_chat_editMediaButton, accent)
        map.put(Theme.key_chat_messagePanelVoiceBackground, accent)
        map.put(Theme.key_chat_messagePanelVoicePressed, onAccent)
        map.put(Theme.key_chat_messagePanelVoiceDuration, onAccent)
        map.put(Theme.key_chat_topPanelTitle, readableAccent)
        map.put(Theme.key_chat_topPanelLine, accent)
        map.put(Theme.key_chat_replyPanelLine, accent)
        map.put(Theme.key_chat_replyPanelName, readableAccent)
        map.put(Theme.key_chat_messageLinkIn, readableAccent)
        map.put(Theme.key_chat_emojiPanelIconSelected, readableAccent)
        map.put(Theme.key_chat_emojiPanelNewTrending, accent)
        map.put(Theme.key_chat_emojiPanelStickerPackSelectorLine, accent)
        map.put(Theme.key_chat_emojiPanelStickerSetNameHighlight, readableAccent)
        map.put(Theme.key_chat_attachCheckBoxBackground, accent)
        map.put(Theme.key_chat_attachCheckBoxCheck, onAccent)
        map.put(Theme.key_chat_attachActiveTab, readableAccent)
        map.put(Theme.key_chat_status, readableAccent)
        map.put(Theme.key_chat_addContact, readableAccent)
        map.put(Theme.key_chat_fieldOverlayText, readableAccent)
        map.put(Theme.key_chat_inlineResultIcon, readableAccent)
        map.put(Theme.key_chat_inInstant, readableAccent)
        map.put(Theme.key_chat_inInstantSelected, readableAccent)
        map.put(Theme.key_chat_inGreenCall, readableAccent)
        map.put(Theme.key_calls_callReceivedGreenIcon, readableAccent)
        map.put(Theme.key_chat_recordVoiceCancel, readableAccent)
        map.put(Theme.key_chat_inContactBackground, accent)
        map.put(Theme.key_chat_inContactIcon, onAccent)
        map.put(Theme.key_chat_inReactionButtonBackground, accent)
        map.put(Theme.key_chat_inReactionButtonText, readableAccent)
        map.put(Theme.key_chat_inReactionButtonTextSelected, onAccent)
        map.put(Theme.key_chat_reactionServiceButtonBackgroundSelected, accent)
        map.put(Theme.key_chat_reactionServiceButtonTextSelected, onAccent)

        // Bots, inline buttons, links, progress indicators, location & menus
        map.put(Theme.key_chat_botSwitchToInlineText, readableAccent)
        map.put(Theme.key_chat_botButtonText, readableAccent)
        map.put(Theme.key_chat_compact_botButtonText, readableAccent)
        map.put(Theme.key_chat_serviceLink, readableAccent)
        map.put(Theme.key_chat_messagePanelCancelInlineBot, readableAccent)
        map.put(Theme.key_chat_inViaBotNameText, readableAccent)
        map.put(Theme.key_chat_stickerViaBotNameText, readableAccent)
        map.put(Theme.key_bot_loadingIcon, readableAccent)
        map.put(Theme.key_chat_msgIvButtonPrimaryIn, accent)
        map.put(Theme.key_chat_msgIvButtonPrimaryInPressed, pressed)
        map.put(Theme.key_chat_msgIvButtonPrimaryInText, onAccent)
        map.put(Theme.key_chat_msgIvButtonPrimaryOut, accent)
        map.put(Theme.key_chat_msgIvButtonPrimaryOutPressed, pressed)
        map.put(Theme.key_chat_msgIvButtonPrimaryOutText, onAccent)
        map.put(Theme.key_chat_msgIvButtonDefaultInlineInText, readableAccent)
        map.put(Theme.key_chat_inContactNameText, readableAccent)
        map.put(Theme.key_chat_linkSelectBackground, soft)
        map.put(Theme.key_dialogLinkSelection, soft)
        map.put(Theme.key_share_linkText, readableAccent)
        map.put(Theme.key_share_linkBackground, soft)
        map.put(Theme.key_chats_menuItemCheck, readableAccent)
        map.put(Theme.key_dialogGiftsTabText, readableAccent)
        map.put(Theme.key_contextProgressInner1, accent)
        map.put(Theme.key_contextProgressOuter1, soft)
        map.put(Theme.key_contextProgressInner3, accent)
        map.put(Theme.key_contextProgressOuter3, soft)
        map.put(Theme.key_location_sendLocationBackground, accent)
        map.put(Theme.key_location_sendLocationIcon, onAccent)
        map.put(Theme.key_location_sendLocationText, readableAccent)
        map.put(Theme.key_location_sendLiveLocationBackground, accent)
        map.put(Theme.key_location_sendLiveLocationIcon, onAccent)
        map.put(Theme.key_location_sendLiveLocationText, readableAccent)
        map.put(Theme.key_location_liveLocationProgress, accent)
        map.put(Theme.key_dialog_liveLocationProgress, accent)

        map.put(Theme.key_profile_actionBackground, accent)
        map.put(Theme.key_profile_actionPressedBackground, pressed)
        map.put(Theme.key_profile_actionIcon, onAccent)
    }

    private fun populateAccentOnly(map: SparseIntArray, accent: Int) {
        val onAccent = PureThemePalette.contrastOnColor(accent)
        val isSystemDark = try {
            val theme = Theme.getActiveTheme()
            theme != null && theme.isDark
        } catch (_: Throwable) {
            false
        }
        populateAccentKeys(map, accent, onAccent, isDark = isSystemDark, isEmeraldDefault = false)

        // When user sets a custom accent on System theme, also tint outgoing bubbles
        // and disable theme gradients so bubbles don't stay stuck in stock blue.
        val baseSurface = if (isSystemDark) 0xFF18222D.toInt() else 0xFFFFFFFF.toInt()
        val outBubble = PureThemePalette.mix(baseSurface, accent, if (isSystemDark) 0.42f else 0.18f)
        val outSelected = PureThemePalette.mix(outBubble, if (isSystemDark) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(), 0.10f)
        val outText = if (ColorUtils.calculateLuminance(outBubble) > 0.54) 0xFF0B0B0C.toInt() else 0xFFFFFFFF.toInt()
        val outSecondary = if (outText == 0xFF0B0B0C.toInt()) 0xFF4B5563.toInt() else 0xB8FFFFFF.toInt()
        val outCheck = if (ColorUtils.calculateLuminance(outBubble) > 0.54) PureThemePalette.mix(accent, 0xFF000000.toInt(), 0.18f) else PureThemePalette.mix(accent, 0xFFFFFFFF.toInt(), 0.38f)

        map.put(Theme.key_chat_outBubble, outBubble)
        map.put(Theme.key_chat_outBubbleSelected, outSelected)
        map.put(Theme.key_chat_outBubbleSelectedOverlay, if (isSystemDark) 0x26FFFFFF else 0x1A000000)
        map.put(Theme.key_chat_outBubbleGradient1, 0)
        map.put(Theme.key_chat_outBubbleGradient2, 0)
        map.put(Theme.key_chat_outBubbleGradient3, 0)
        map.put(Theme.key_chat_outBubbleGradientAnimated, 0)
        map.put(Theme.key_chat_outBubbleGradientSelectedOverlay, if (isSystemDark) 0x26FFFFFF else 0x1A000000)
        map.put(Theme.key_chat_outBubbleShadow, 0)
        map.put(Theme.key_chat_messageTextOut, outText)
        map.put(Theme.key_chat_messageLinkOut, outCheck)
        map.put(Theme.key_chat_outTimeText, outSecondary)
        map.put(Theme.key_chat_outTimeSelectedText, outSecondary)
        map.put(Theme.key_chat_outViews, outSecondary)
        map.put(Theme.key_chat_outViewsSelected, outSecondary)
        map.put(Theme.key_chat_outSentCheck, outCheck)
        map.put(Theme.key_chat_outSentCheckRead, outCheck)
        map.put(Theme.key_chat_outSentCheckSelected, outCheck)
        map.put(Theme.key_chat_outSentCheckReadSelected, outCheck)
        map.put(Theme.key_chat_outSentClock, outCheck)
        map.put(Theme.key_chat_outSentClockSelected, outCheck)
        map.put(Theme.key_chat_outInstant, outCheck)
        map.put(Theme.key_chat_outInstantSelected, outCheck)
        map.put(Theme.key_chat_outGreenCall, outCheck)
        map.put(Theme.key_chat_outForwardedNameText, outCheck)
        map.put(Theme.key_chat_outViaBotNameText, outCheck)
        map.put(Theme.key_chat_outPsaNameText, outCheck)
        map.put(Theme.key_chat_outReplyLine, outCheck)
        map.put(Theme.key_chat_outReplyLine2, outCheck)
        map.put(Theme.key_chat_outReplyNameText, outCheck)
        map.put(Theme.key_chat_outReplyMessageText, outSecondary)
        map.put(Theme.key_chat_outReplyMediaMessageText, outSecondary)
        map.put(Theme.key_chat_outReplyMediaMessageSelectedText, outCheck)
        map.put(Theme.key_chat_outPreviewLine, outCheck)
        map.put(Theme.key_chat_outPreviewInstantText, outCheck)
        map.put(Theme.key_chat_outSiteNameText, outCheck)
        map.put(Theme.key_chat_outFileNameText, outCheck)
        map.put(Theme.key_chat_outContactNameText, outCheck)
        map.put(Theme.key_chat_outContactBackground, outCheck)
        map.put(Theme.key_chat_outContactIcon, outBubble)
        map.put(Theme.key_chat_outLinkSelectBackground, PureThemePalette.withAlpha(outCheck, 0x33))
        map.put(Theme.key_chat_outReactionButtonBackground, outCheck)
        map.put(Theme.key_chat_outReactionButtonText, outCheck)
        map.put(Theme.key_chat_outReactionButtonTextSelected, outText)
        map.put(Theme.key_chat_msgIvButtonDefaultInlineOutText, outCheck)
        map.put(Theme.key_chat_compact_outBackground, outBubble)
        map.put(Theme.key_chat_compact_outTimeText, outSecondary)
        map.put(Theme.key_chat_compact_outCheck, outCheck)
        map.put(Theme.key_chat_compact_outReplyLine, outCheck)
        map.put(Theme.key_chat_compact_outReplyText, outCheck)
        map.put(Theme.key_chat_compact_outAccent, outCheck)
        map.put(Theme.key_chat_compact_outAccentFill, accent)
        map.put(Theme.key_chat_compact_outAccentIcon, onAccent)
        map.put(Theme.key_chat_compact_outSecondaryText, outSecondary)
    }

    private fun populateFullPalette(map: SparseIntArray, p: PureThemePalette) {
        val accentPressed = PureThemePalette.mix(p.accent, if (p.isDark) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(), 0.16f)
        val accentSoft = PureThemePalette.withAlpha(p.accent, if (p.isDark) 0x2E else 0x22)
        val isOutLight = ColorUtils.calculateLuminance(p.outBubble) > 0.54
        val outText = if (isOutLight) 0xFF0B0B0C.toInt() else 0xFFFFFFFF.toInt()
        val outSec = if (isOutLight) 0xFF52525B.toInt() else 0xB8FFFFFF.toInt()
        val isEmeraldDefault = p.mode == PureThemeMode.EMERALD && BalgramConfig.getAccentColorOverride() == 0
        val readableAccent = if (p.isDark && ColorUtils.calculateLuminance(p.accent) < 0.28) {
            PureThemePalette.mix(p.accent, 0xFFFFFFFF.toInt(), 0.28f)
        } else {
            p.accent
        }
        val outLink = when {
            isEmeraldDefault -> if (p.isDark) 0xFF6EE7B7.toInt() else 0xFFE6FFF5.toInt()
            isOutLight && ColorUtils.calculateLuminance(p.accent) > 0.65 -> PureThemePalette.mix(p.accent, 0xFF000000.toInt(), 0.35f)
            !isOutLight && ColorUtils.calculateLuminance(p.accent) < 0.28 -> PureThemePalette.mix(p.accent, 0xFFFFFFFF.toInt(), 0.42f)
            else -> p.accent
        }
        val outCheck = when {
            isEmeraldDefault -> if (p.isDark) 0xFF6EE7B7.toInt() else 0xFFFFFFFF.toInt()
            else -> outLink
        }
        val outSelected = when {
            isEmeraldDefault && p.isDark -> 0xFF1B7D58.toInt()
            isEmeraldDefault -> 0xFF107E56.toInt()
            else -> PureThemePalette.mix(
                p.outBubble,
                if (isOutLight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt(),
                0.12f
            )
        }
        val inSelected = PureThemePalette.mix(
            p.inBubble,
            p.accent,
            0.14f
        )
        val outOverlay = if (isOutLight) 0x1A000000 else 0x26FFFFFF
        val inOverlay = if (p.isDark) 0x22FFFFFF else 0x14000000

        // Core backgrounds & surfaces — unified background color across chat list, archive, and all settings screens
        val screenBg = p.background
        map.put(Theme.key_windowBackgroundWhite, p.surface)
        map.put(Theme.key_windowBackgroundGray, screenBg)
        map.put(Theme.key_windowBackgroundGrayShadow, screenBg)
        map.put(Theme.key_graySection, screenBg)
        map.put(Theme.key_graySectionText, p.textSecondary)
        map.put(Theme.key_divider, p.divider)
        map.put(Theme.key_listSelector, p.selector)
        map.put(Theme.key_settings_listSelector, p.selector)

        // Primary & secondary text/icons
        map.put(Theme.key_windowBackgroundWhiteBlackText, p.textPrimary)
        map.put(Theme.key_windowBackgroundWhiteGrayText, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText2, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText3, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText4, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText5, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText6, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText7, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteGrayText8, p.textSecondary)
        map.put(Theme.key_windowBackgroundWhiteHintText, p.textHint)
        map.put(Theme.key_windowBackgroundWhiteGrayIcon, p.icon)
        map.put(Theme.key_windowBackgroundWhiteInputField, p.divider)
        map.put(Theme.key_emptyListPlaceholder, p.textSecondary)

        // Accent + Glass dock keys (prevents green/blue stuck dock bar!)
        populateAccentKeys(map, p.accent, p.onAccent, p.isDark, isEmeraldDefault)
        map.put(Theme.key_chat_goDownButton, p.surfaceElevated)
        map.put(Theme.key_chat_attachUnactiveTab, p.textSecondary)
        map.put(Theme.key_dialogCheckboxSquareUnchecked, p.textHint)
        map.put(Theme.key_dialogCheckboxSquareDisabled, p.switchUnchecked)
        map.put(Theme.key_dialogRadioBackground, p.textHint)
        map.put(Theme.key_chats_sentClock, p.textHint)
        map.put(Theme.key_glass_defaultIcon, p.icon)
        map.put(Theme.key_glass_defaultText, p.textPrimary)
        map.put(Theme.key_glass_targetMainTabs, p.surface)
        map.put(Theme.key_glass_targetMainTopPanel, p.surface)
        map.put(Theme.key_glass_tabSelected, readableAccent)
        map.put(Theme.key_glass_tabSelectedText, readableAccent)
        map.put(Theme.key_glass_tabUnselected, p.textSecondary)

        val btnPressed = PureThemePalette.mix(
            p.buttonBg,
            if (ColorUtils.calculateLuminance(p.buttonBg) < 0.2) 0xFFFFFFFF.toInt() else 0xFF000000.toInt(),
            0.14f
        )
        map.put(Theme.key_chats_actionBackground, p.buttonBg)
        map.put(Theme.key_chats_actionPressedBackground, btnPressed)
        map.put(Theme.key_chats_actionIcon, p.buttonText)
        map.put(Theme.key_featuredStickers_addButton, p.buttonBg)
        map.put(Theme.key_featuredStickers_addButton2, p.buttonBg)
        map.put(Theme.key_featuredStickers_addButtonPressed, btnPressed)
        map.put(Theme.key_featuredStickers_buttonText, p.buttonText)
        map.put(Theme.key_featuredStickers_buttonProgress, p.buttonText)
        map.put(Theme.key_profile_actionBackground, p.buttonBg)
        map.put(Theme.key_profile_actionPressedBackground, btnPressed)
        map.put(Theme.key_profile_actionIcon, p.buttonText)
        map.put(Theme.key_buttonNeutral, p.surfaceElevated)
        map.put(Theme.key_buttonNeutralText, p.textPrimary)
        map.put(Theme.key_dialogButton, readableAccent)
        map.put(Theme.key_windowBackgroundWhiteLinkSelection, accentSoft)
        map.put(Theme.key_switchTrack, p.switchUnchecked)
        map.put(Theme.key_switchTrackBlue, p.switchUnchecked)
        map.put(Theme.key_switch2Track, p.switchUnchecked)
        map.put(Theme.key_switchTrackBlueThumb, if (p.isDark) 0xFFD4D4D8.toInt() else 0xFFFFFFFF.toInt())
        map.put(Theme.key_switchTrackBlueThumbChecked, p.onAccent)
        map.put(Theme.key_radioBackground, p.textHint)
        map.put(Theme.key_checkboxSquareUnchecked, p.textHint)
        map.put(Theme.key_checkboxDisabled, p.switchUnchecked)
        map.put(Theme.key_checkboxSquareDisabled, p.switchUnchecked)

        // ActionBar & actionMode & submenu
        val headerBg = when {
            !p.isDark -> p.surface
            else -> p.background
        }
        val headerFg = p.textPrimary
        map.put(Theme.key_actionBarDefault, headerBg)
        map.put(Theme.key_actionBarDefaultTitle, headerFg)
        map.put(Theme.key_actionBarDefaultSubtitle, p.textSecondary)
        map.put(Theme.key_actionBarDefaultIcon, headerFg)
        map.put(Theme.key_actionBarDefaultSelector, p.selector)
        map.put(Theme.key_actionBarDefaultSearch, headerFg)
        map.put(Theme.key_actionBarDefaultSearchPlaceholder, p.textHint)
        map.put(Theme.key_actionBarActionModeDefault, p.surface)
        map.put(Theme.key_actionBarActionModeDefaultTop, headerBg)
        map.put(Theme.key_actionBarActionModeDefaultIcon, p.textPrimary)
        map.put(Theme.key_actionBarActionModeDefaultSelector, p.selector)
        map.put(Theme.key_actionBarActionModeReactionText, p.textPrimary)
        map.put(Theme.key_actionBarDefaultSubmenuBackground, p.surfaceElevated)
        map.put(Theme.key_actionBarDefaultSubmenuItem, p.textPrimary)
        map.put(Theme.key_actionBarDefaultSubmenuItemIcon, p.icon)
        map.put(Theme.key_actionBarDefaultSubmenuSeparator, p.divider)
        map.put(Theme.key_actionBarDefaultArchived, headerBg)
        map.put(Theme.key_actionBarDefaultArchivedTitle, headerFg)
        map.put(Theme.key_actionBarDefaultArchivedIcon, headerFg)
        map.put(Theme.key_actionBarDefaultArchivedSelector, p.selector)
        map.put(Theme.key_actionBarDefaultArchivedSearch, headerFg)
        map.put(Theme.key_actionBarDefaultArchivedSearchPlaceholder, p.textHint)
        map.put(Theme.key_actionBarTabUnactiveText, p.textSecondary)
        map.put(Theme.key_actionBarTabSelector, p.selector)
        map.put(Theme.key_profile_tabSelectedLine, p.accent)
        map.put(Theme.key_profile_tabSelectedText, readableAccent)
        map.put(Theme.key_profile_tabText, p.textSecondary)
        map.put(Theme.key_profile_tabSelector, p.selector)
        map.put(Theme.key_telegram_color_dialogsLogo, if (cachedStyle == DesignStyle.OLD_CLASSIC && !p.isDark) p.textPrimary else readableAccent)
        map.put(Theme.key_windowBackgroundWhiteBlueButton, readableAccent)
        map.put(Theme.key_profile_title, p.textPrimary)
        map.put(Theme.key_profile_status, p.textSecondary)
        map.put(Theme.key_avatar_subtitleInProfileBlue, p.textSecondary)
        map.put(Theme.key_profile_creatorIcon, readableAccent)
        map.put(Theme.key_avatar_backgroundActionBarBlue, headerBg)
        map.put(Theme.key_avatar_actionBarIconBlue, headerFg)
        map.put(Theme.key_avatar_actionBarSelectorBlue, p.selector)

        // Dialogs / bottom sheets / menus
        map.put(Theme.key_dialogBackground, p.surfaceElevated)
        map.put(Theme.key_dialogBackgroundGray, p.background)
        map.put(Theme.key_dialogGiftsBackground, p.background)
        map.put(Theme.key_dialogIcon, p.icon)
        map.put(Theme.key_table_background, p.surfaceElevated)
        map.put(Theme.key_table_border, p.divider)
        map.put(Theme.key_wallet_comment, p.inBubble)
        map.put(Theme.key_wallet_out_commentBorder, p.divider)
        map.put(Theme.key_wallet_inputCurrency, readableAccent)
        map.put(Theme.key_dialogTextBlack, p.textPrimary)
        map.put(Theme.key_dialogTextGray, p.textSecondary)
        map.put(Theme.key_dialogTextGray2, p.textSecondary)
        map.put(Theme.key_dialogTextGray3, p.textSecondary)
        map.put(Theme.key_dialogTextGray4, p.textSecondary)
        map.put(Theme.key_dialogTextHint, p.textHint)
        map.put(Theme.key_dialogButtonSelector, p.selector)
        map.put(Theme.key_dialogSearchBackground, p.surface)
        map.put(Theme.key_dialogSearchHint, p.textHint)
        map.put(Theme.key_dialogSearchIcon, p.icon)
        map.put(Theme.key_dialogSearchText, p.textPrimary)
        map.put(Theme.key_dialogGrayLine, p.divider)
        map.put(Theme.key_dialogInputField, p.divider)
        map.put(Theme.key_dialogEmptyText, p.textSecondary)
        map.put(Theme.key_dialogEmptyImage, p.textHint)
        map.put(Theme.key_sheet_scrollUp, p.divider)
        map.put(Theme.key_sheet_other, p.icon)
        map.put(Theme.key_groupcreate_sectionText, p.textSecondary)
        map.put(Theme.key_groupcreate_hintText, p.textHint)
        map.put(Theme.key_groupcreate_spanText, p.textPrimary)
        map.put(Theme.key_groupcreate_spanBackground, p.surfaceElevated)
        map.put(Theme.key_groupcreate_spanDelete, p.icon)
        map.put(Theme.key_sharedMedia_linkPlaceholderText, p.textSecondary)
        map.put(Theme.key_stickers_menu, p.icon)
        map.put(Theme.key_stickers_menuSelector, p.selector)

        // Chats list
        val mutedCounterBg = if (isEmeraldDefault) (if (p.isDark) 0xFF214237.toInt() else 0xFFB8CFC5.toInt()) else if (p.isDark) 0xFF3F3F46.toInt() else 0xFFD1D5DB.toInt()
        map.put(Theme.key_chats_name, p.textPrimary)
        map.put(Theme.key_chats_nameArchived, p.textPrimary)
        map.put(Theme.key_chats_secretName, p.textPrimary)
        map.put(Theme.key_chats_secretIcon, readableAccent)
        map.put(Theme.key_chats_draft, 0xFFEF4444.toInt())
        map.put(Theme.key_chats_message, p.textSecondary)
        map.put(Theme.key_chats_messageArchived, p.textSecondary)
        map.put(Theme.key_chats_message_threeLines, p.textSecondary)
        val nameMessageColor = if (isEmeraldDefault) readableAccent else p.textPrimary
        val actionMessageColor = readableAccent
        map.put(Theme.key_chats_nameMessage, nameMessageColor)
        map.put(Theme.key_chats_nameMessageArchived, if (isEmeraldDefault) readableAccent else p.textPrimary)
        map.put(Theme.key_chats_nameMessage_threeLines, nameMessageColor)
        map.put(Theme.key_chats_nameMessageArchived_threeLines, if (isEmeraldDefault) readableAccent else p.textPrimary)
        map.put(Theme.key_chats_actionMessage, actionMessageColor)
        map.put(Theme.key_chats_mentionIcon, readableAccent)
        map.put(Theme.key_chats_date, p.textHint)
        map.put(Theme.key_chats_date_bold, p.textSecondary)
        map.put(Theme.key_chats_unreadCounterMuted, mutedCounterBg)
        map.put(Theme.key_topics_unreadCounter, p.accent)
        map.put(Theme.key_topics_unreadCounterMuted, mutedCounterBg)
        map.put(Theme.key_chats_pinnedIcon, p.textHint)
        map.put(Theme.key_chats_muteIcon, p.textSecondary)
        map.put(Theme.key_chats_pinnedOverlay, p.surface)
        map.put(Theme.key_chats_menuBackground, p.surface)
        map.put(Theme.key_chats_menuItemText, p.textPrimary)
        map.put(Theme.key_chats_menuItemIcon, p.icon)
        map.put(Theme.key_chats_tabUnreadUnactiveBackground, mutedCounterBg)
        map.put(Theme.key_chats_verifiedBackground, p.accent)
        map.put(Theme.key_chats_verifiedCheck, p.onAccent)
        map.put(Theme.key_profile_verifiedBackground, p.accent)
        map.put(Theme.key_profile_verifiedCheck, p.onAccent)

        // Chat wallpaper & bubbles (regular + selected + disable gradients!)
        map.put(Theme.key_chat_wallpaper, p.background)
        map.put(
            Theme.key_chat_wallpaper_gradient_to1,
            if (p.mode == PureThemeMode.EMERALD) {
                if (p.isDark) 0xFF0E2820.toInt() else 0xFFD8F0E4.toInt()
            } else {
                p.background
            }
        )
        map.put(Theme.key_chat_wallpaper_gradient_to2, 0)
        map.put(Theme.key_chat_wallpaper_gradient_to3, 0)
        map.put(Theme.key_chat_inBubble, p.inBubble)
        map.put(Theme.key_chat_inBubbleSelected, inSelected)
        map.put(Theme.key_chat_inBubbleSelectedOverlay, inOverlay)
        map.put(Theme.key_chat_inBubbleShadow, 0)
        map.put(Theme.key_chat_outBubble, p.outBubble)
        map.put(Theme.key_chat_outBubbleSelected, outSelected)
        map.put(Theme.key_chat_outBubbleSelectedOverlay, outOverlay)
        map.put(Theme.key_chat_outBubbleGradient1, 0)
        map.put(Theme.key_chat_outBubbleGradient2, 0)
        map.put(Theme.key_chat_outBubbleGradient3, 0)
        map.put(Theme.key_chat_outBubbleGradientAnimated, 0)
        map.put(Theme.key_chat_outBubbleGradientSelectedOverlay, outOverlay)
        map.put(Theme.key_chat_outBubbleShadow, 0)
        map.put(Theme.key_chat_messageTextIn, p.inBubbleText)
        map.put(Theme.key_chat_messageTextOut, outText)
        map.put(Theme.key_chat_messageLinkIn, readableAccent)
        map.put(Theme.key_chat_messageLinkOut, outLink)
        map.put(Theme.key_chat_inTimeText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inTimeSelectedText, p.inBubbleSecondary)
        map.put(Theme.key_chat_outTimeText, outSec)
        map.put(Theme.key_chat_outTimeSelectedText, outSec)
        map.put(Theme.key_chat_inViews, p.inBubbleSecondary)
        map.put(Theme.key_chat_inViewsSelected, p.inBubbleSecondary)
        map.put(Theme.key_chat_outViews, outSec)
        map.put(Theme.key_chat_outViewsSelected, outSec)
        map.put(Theme.key_chat_outSentCheck, outCheck)
        map.put(Theme.key_chat_outSentCheckRead, outCheck)
        map.put(Theme.key_chat_outSentCheckSelected, outCheck)
        map.put(Theme.key_chat_outSentCheckReadSelected, outCheck)
        map.put(Theme.key_chat_outSentClock, outCheck)
        map.put(Theme.key_chat_outSentClockSelected, outCheck)
        map.put(Theme.key_chat_outInstant, outCheck)
        map.put(Theme.key_chat_outInstantSelected, outCheck)
        map.put(Theme.key_chat_outGreenCall, outCheck)
        map.put(Theme.key_chat_recordTime, p.textSecondary)
        map.put(Theme.key_chat_outForwardedNameText, outLink)
        map.put(Theme.key_chat_outViaBotNameText, outLink)
        map.put(Theme.key_chat_outPsaNameText, outLink)
        map.put(Theme.key_chat_outReactionButtonBackground, outCheck)
        map.put(Theme.key_chat_outReactionButtonText, outCheck)
        map.put(Theme.key_chat_outReactionButtonTextSelected, outText)
        map.put(Theme.key_chat_msgIvButtonDefaultInlineOutText, outLink)
        map.put(Theme.key_chat_outLinkSelectBackground, PureThemePalette.withAlpha(outCheck, 0x33))
        map.put(Theme.key_chat_inReplyLine, readableAccent)
        map.put(Theme.key_chat_inReplyNameText, readableAccent)
        map.put(Theme.key_chat_inReplyMessageText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inReplyMediaMessageText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inReplyMediaMessageSelectedText, readableAccent)
        map.put(Theme.key_chat_inPreviewLine, readableAccent)
        map.put(Theme.key_chat_inPreviewInstantText, readableAccent)
        map.put(Theme.key_chat_inSiteNameText, readableAccent)
        map.put(Theme.key_chat_inForwardedNameText, readableAccent)
        map.put(Theme.key_chat_inViaBotNameText, readableAccent)
        map.put(Theme.key_chat_inFileNameText, readableAccent)
        map.put(Theme.key_chat_inFileBackground, p.accent)
        map.put(Theme.key_chat_inFileBackgroundSelected, accentPressed)
        map.put(Theme.key_chat_inFileProgress, p.accent)
        map.put(Theme.key_chat_inFileProgressSelected, accentPressed)
        map.put(Theme.key_chat_inMediaIcon, p.onAccent)
        map.put(Theme.key_chat_inMediaIconSelected, p.onAccent)
        map.put(Theme.key_chat_inLoader, p.accent)
        map.put(Theme.key_chat_inLoaderSelected, accentPressed)
        map.put(Theme.key_chat_inAudioProgress, p.accent)
        map.put(Theme.key_chat_inAudioSelectedProgress, accentPressed)
        map.put(Theme.key_chat_inAudioTitleText, readableAccent)
        map.put(Theme.key_chat_inAudioPerformerText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inAudioDurationText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inAudioDurationSelectedText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inAudioSeekbar, PureThemePalette.withAlpha(p.accent, 0x42))
        map.put(Theme.key_chat_inAudioCacheSeekbar, PureThemePalette.withAlpha(p.accent, 0x66))
        map.put(Theme.key_chat_inAudioSeekbarFill, p.accent)
        map.put(Theme.key_chat_inAudioSeekbarSelected, p.accent)
        map.put(Theme.key_chat_inVoiceSeekbar, PureThemePalette.withAlpha(p.accent, 0x42))
        map.put(Theme.key_chat_inVoiceSeekbarFill, p.accent)
        map.put(Theme.key_chat_inVoiceSeekbarSelected, PureThemePalette.withAlpha(p.accent, 0x66))

        val outMediaIcon = if (isEmeraldDefault) (if (p.isDark) 0xFF042117.toInt() else 0xFF107E56.toInt()) else p.outBubble
        map.put(Theme.key_chat_outLoader, outCheck)
        map.put(Theme.key_chat_outLoaderSelected, if (isEmeraldDefault) (if (p.isDark) 0xFFA7F3D0.toInt() else 0xFFE6FFF5.toInt()) else outCheck)
        map.put(Theme.key_chat_outMediaIcon, outMediaIcon)
        map.put(Theme.key_chat_outMediaIconSelected, outMediaIcon)
        map.put(Theme.key_chat_outFileBackground, outCheck)
        map.put(Theme.key_chat_outFileBackgroundSelected, outCheck)
        map.put(Theme.key_chat_outFileProgress, outCheck)
        map.put(Theme.key_chat_outFileProgressSelected, outCheck)
        map.put(Theme.key_chat_outAudioProgress, outCheck)
        map.put(Theme.key_chat_outAudioSelectedProgress, outCheck)
        map.put(Theme.key_chat_outAudioTitleText, outText)
        map.put(Theme.key_chat_outAudioPerformerText, outSec)
        map.put(Theme.key_chat_outAudioDurationText, outSec)
        map.put(Theme.key_chat_outAudioDurationSelectedText, outSec)
        map.put(Theme.key_chat_outAudioSeekbar, PureThemePalette.withAlpha(outCheck, 0x55))
        map.put(Theme.key_chat_outAudioCacheSeekbar, PureThemePalette.withAlpha(outCheck, 0x77))
        map.put(Theme.key_chat_outAudioSeekbarFill, outCheck)
        map.put(Theme.key_chat_outAudioSeekbarSelected, PureThemePalette.withAlpha(outCheck, 0x70))
        map.put(Theme.key_chat_outVoiceSeekbar, PureThemePalette.withAlpha(outCheck, 0x55))
        map.put(Theme.key_chat_outVoiceSeekbarFill, outCheck)
        map.put(Theme.key_chat_outVoiceSeekbarSelected, PureThemePalette.withAlpha(outCheck, 0x70))

        map.put(Theme.key_player_progress, p.accent)
        map.put(Theme.key_player_progressBackground, PureThemePalette.withAlpha(p.textHint, 0x45))
        map.put(Theme.key_player_progressCachedBackground, PureThemePalette.withAlpha(p.accent, 0x45))
        map.put(Theme.key_player_background, p.surface)
        map.put(Theme.key_player_actionBarTitle, p.textPrimary)
        map.put(Theme.key_player_actionBarSubtitle, p.textSecondary)
        map.put(Theme.key_player_actionBarSelector, p.selector)
        map.put(Theme.key_player_actionBarItems, p.icon)
        map.put(Theme.key_player_time, p.textSecondary)
        map.put(Theme.key_player_button, p.icon)
        map.put(Theme.key_player_buttonActive, readableAccent)
        map.put(Theme.key_dialogShadowLine, p.divider)
        map.put(Theme.key_inappPlayerBackground, p.surface)
        map.put(Theme.key_inappPlayerTitle, p.textPrimary)
        map.put(Theme.key_inappPlayerPerformer, p.textPrimary)
        map.put(Theme.key_inappPlayerClose, p.icon)
        val callBg = if (p.isDark && ColorUtils.calculateLuminance(p.accent) > 0.70) p.surfaceElevated else p.accent
        val callText = PureThemePalette.contrastOnColor(callBg)
        val callMutedBg = if (ColorUtils.calculateLuminance(callText) > 0.56) 0xFF3F3F46.toInt() else 0xFFD4D4D8.toInt()
        map.put(Theme.key_returnToCallBackground, callBg)
        map.put(Theme.key_returnToCallMutedBackground, callMutedBg)
        map.put(Theme.key_returnToCallText, callText)
        map.put(Theme.key_dialogLineProgress, p.accent)
        map.put(Theme.key_dialogLineProgressBackground, PureThemePalette.withAlpha(p.accent, 0x33))
        map.put(Theme.key_dialog_inlineProgress, p.accent)
        map.put(Theme.key_dialog_inlineProgressBackground, PureThemePalette.withAlpha(p.accent, 0x33))
        map.put(Theme.key_switchTrackChecked, p.accent)
        map.put(Theme.key_radioBackgroundChecked, p.accent)
        map.put(Theme.key_checkbox, p.accent)

        map.put(Theme.key_chat_outReplyLine, outLink)
        map.put(Theme.key_chat_outReplyLine2, outLink)
        map.put(Theme.key_chat_outReplyNameText, outLink)
        map.put(Theme.key_chat_outReplyMessageText, outSec)
        map.put(Theme.key_chat_outReplyMediaMessageText, outSec)
        map.put(Theme.key_chat_outReplyMediaMessageSelectedText, outLink)
        map.put(Theme.key_chat_outPreviewLine, outLink)
        map.put(Theme.key_chat_outPreviewInstantText, outLink)
        map.put(Theme.key_chat_outSiteNameText, outLink)
        map.put(Theme.key_chat_outFileNameText, outLink)
        map.put(Theme.key_chat_outContactNameText, outLink)
        map.put(Theme.key_chat_outContactBackground, outCheck)
        map.put(Theme.key_chat_outContactIcon, outMediaIcon)
        map.put(Theme.key_chat_botKeyboardButtonText, p.textPrimary)
        map.put(Theme.key_chat_botKeyboardButtonBackground, p.surfaceElevated)
        map.put(
            Theme.key_chat_botKeyboardButtonBackgroundPressed,
            PureThemePalette.mix(p.surfaceElevated, p.accent, if (p.isDark) 0.24f else 0.16f)
        )
        map.put(Theme.key_chat_outCodeBackground, if (isOutLight) 0x1A000000 else 0x2A000000)
        map.put(Theme.key_chat_serviceBackground, p.servicePill)
        map.put(Theme.key_chat_serviceBackgroundSelected, p.surfaceElevated)
        map.put(Theme.key_chat_serviceBackgroundSelector, p.selector)
        map.put(Theme.key_chat_serviceText, p.servicePillText)
        map.put(Theme.key_chat_selectedBackground, PureThemePalette.withAlpha(p.accent, 0x24))
        map.put(Theme.key_chat_stickersHintPanel, p.surfaceElevated)
        val unreadBarBg = if (p.isDark) {
            if (isEmeraldDefault) p.surface else p.surfaceElevated
        } else {
            p.surface
        }
        val unreadBarText = if (p.isDark) p.textPrimary else p.accent
        val unreadBarArrow = if (p.isDark) {
            if (isEmeraldDefault) 0xFF6EE7B7.toInt() else p.icon
        } else {
            p.accent
        }
        map.put(Theme.key_chat_unreadMessagesStartBackground, unreadBarBg)
        map.put(Theme.key_chat_unreadMessagesStartText, unreadBarText)
        map.put(Theme.key_chat_unreadMessagesStartArrowIcon, unreadBarArrow)

        // Compact mode keys (Telegram 12.x compact chat mode)
        map.put(Theme.key_chat_compact_background, p.background)
        map.put(Theme.key_chat_compact_backgroundGradient, p.background)
        map.put(Theme.key_chat_compact_outBackground, p.outBubble)
        map.put(Theme.key_chat_compact_outTimeText, outSec)
        map.put(Theme.key_chat_compact_outCheck, outCheck)
        map.put(Theme.key_chat_compact_outReplyBackground, PureThemePalette.withAlpha(outLink, 0x1A))
        map.put(Theme.key_chat_compact_outReplyLine, outLink)
        map.put(Theme.key_chat_compact_outReplyText, outLink)
        map.put(Theme.key_chat_compact_outAccent, outLink)
        map.put(Theme.key_chat_compact_outAccentFill, p.accent)
        map.put(Theme.key_chat_compact_outAccentIcon, p.onAccent)
        map.put(Theme.key_chat_compact_outSecondaryText, outSec)
        map.put(Theme.key_chat_compact_inTimeText, p.inBubbleSecondary)
        map.put(Theme.key_chat_compact_inAudioDuration, p.inBubbleSecondary)
        map.put(Theme.key_chat_compact_inWaveform, p.accent)
        map.put(Theme.key_chat_compact_inWaveformBackground, PureThemePalette.withAlpha(p.accent, 0x42))
        map.put(Theme.key_chat_compact_inTranscribeButton, readableAccent)
        map.put(Theme.key_chat_compact_outTranscribeButton, outCheck)
        map.put(Theme.key_chat_compact_replyText, p.inBubbleSecondary)
        map.put(Theme.key_chat_compact_sideButtonIcon, p.icon)
        map.put(Theme.key_chat_compact_glassOutline, 0)
        map.put(Theme.key_chat_compact_glassShadow, 0)
        map.put(Theme.key_chat_compact_glassHairline, 0)
        map.put(Theme.key_chat_compact_inputGlassOutline, 0)
        map.put(Theme.key_chat_compact_buttonGlassOutline, 0)
        map.put(Theme.key_chat_compact_fadeEdge, p.background)
        map.put(Theme.key_chat_compact_fadeMiddle, PureThemePalette.withAlpha(p.background, 0xCC))
        map.put(Theme.key_chat_compact_actionBackground, p.surface)
        map.put(Theme.key_chat_compact_actionText, p.textPrimary)
        map.put(Theme.key_chat_compact_actionIcon, p.icon)
        map.put(Theme.key_chat_compact_progress, p.accent)

        // Chat panels
        map.put(Theme.key_chat_messagePanelBackground, p.surface)
        map.put(Theme.key_chat_messagePanelShadow, p.divider)
        map.put(Theme.key_chat_messagePanelText, p.textPrimary)
        map.put(Theme.key_chat_messagePanelHint, p.textHint)
        map.put(Theme.key_chat_messagePanelIcons, p.icon)
        map.put(Theme.key_chat_topPanelBackground, p.surface)
        map.put(Theme.key_chat_topPanelClose, p.icon)
        map.put(Theme.key_chat_topPanelMessage, p.textSecondary)
        map.put(Theme.key_chat_replyPanelIcons, p.icon)
        map.put(Theme.key_chat_replyPanelClose, p.icon)
        map.put(Theme.key_chat_emojiPanelBackground, p.background)
        map.put(Theme.key_chat_emojiPanelShadowLine, p.divider)
        map.put(Theme.key_chat_emojiPanelIcon, p.icon)
        map.put(Theme.key_chat_emojiBottomPanelIcon, p.icon)
        map.put(Theme.key_chat_emojiPanelIconSelected, readableAccent)
        map.put(Theme.key_chat_emojiPanelStickerPackSelector, p.surfaceElevated)
        map.put(Theme.key_chat_emojiSearchBackground, p.surface)
        map.put(Theme.key_chat_emojiSearchIcon, p.icon)
        map.put(Theme.key_chat_emojiPanelEmptyText, p.textSecondary)
        map.put(Theme.key_chat_emojiPanelBackspace, p.icon)
        map.put(Theme.key_chat_emojiPanelStickerSetName, p.textPrimary)
        map.put(Theme.key_chat_emojiPanelTrendingTitle, p.textPrimary)
        map.put(Theme.key_chat_emojiPanelTrendingDescription, p.textSecondary)
        map.put(Theme.key_chat_inAdminText, p.textSecondary)
        map.put(Theme.key_chat_inAdminSelectedText, p.textSecondary)
        map.put(Theme.key_chat_inContactPhoneText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inContactPhoneSelectedText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inAudioPerformerSelectedText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inFileInfoText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inFileInfoSelectedText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inVenueInfoText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inVenueInfoSelectedText, p.inBubbleSecondary)
        map.put(Theme.key_chat_inPsaNameText, readableAccent)
        map.put(Theme.key_chat_outAdminText, outSec)
        map.put(Theme.key_chat_outAdminSelectedText, outSec)
        map.put(Theme.key_chat_outContactPhoneText, outSec)
        map.put(Theme.key_chat_outContactPhoneSelectedText, outSec)
        map.put(Theme.key_chat_outAudioPerformerSelectedText, outSec)
        map.put(Theme.key_chat_outFileInfoText, outSec)
        map.put(Theme.key_chat_outFileInfoSelectedText, outSec)
        map.put(Theme.key_chat_outVenueInfoText, outSec)
        map.put(Theme.key_chat_outVenueInfoSelectedText, outSec)
        map.put(Theme.key_chat_secretChatStatusText, p.textSecondary)
        map.put(Theme.key_chat_searchPanelText, p.textPrimary)
        map.put(Theme.key_chat_searchPanelIcons, p.icon)
        map.put(Theme.key_chat_attachPermissionText, p.textSecondary)
        map.put(Theme.key_chat_attachContactText, p.textPrimary)
        map.put(Theme.key_chat_compact_topicSeparatorText, p.textSecondary)
        map.put(Theme.key_chat_compact_pullingDownText, p.textSecondary)
        map.put(Theme.key_chat_compact_topicEmptyText, p.textSecondary)
    }

    /**
     * Toggles Day/Night mode respecting self-contained dual-polarity themes (Emerald Light <-> Dark).
     */
    @JvmStatic
    fun toggleDayNight(context: Context?) {
        val ctx = context ?: ApplicationLoader.applicationContext ?: return
        val curDark = isDarkThemeOverride() ?: Theme.isCurrentThemeDark()
        disableAutoNightMode()
        if (BalgramConfig.getPureThemeMode() == PureThemeMode.EMERALD) {
            val toDark = !curDark
            val targetName = if (toDark) NATIVE_EMERALD_DARK_NAME else NATIVE_EMERALD_LIGHT_NAME
            val prefs = ctx.getSharedPreferences("themeconfig", Context.MODE_PRIVATE)
            prefs.edit()
                .putString("lastDayTheme", NATIVE_EMERALD_LIGHT_NAME)
                .putString("lastDarkTheme", NATIVE_EMERALD_DARK_NAME)
                .apply()
            val target = Theme.getTheme(targetName)
            if (target != null) {
                Theme.applyTheme(target, false)
            }
            applyChanges(ctx, rebuildAll = true)
            return
        }
        val nextMode = if (curDark) PureThemeMode.WHITE else PureThemeMode.BLACK
        BalgramConfig.setPureThemeMode(nextMode)
        applyChanges(ctx, rebuildAll = true)
    }

    /**
     * Refreshes Telegram's theme resources and optionally rebuilds all open fragments.
     */
    @JvmStatic
    @JvmOverloads
    fun applyChanges(context: Context?, rebuildAll: Boolean = true) {
        clearWallpaperCache()
        refreshCache()
        val appContext = context ?: ApplicationLoader.applicationContext ?: return
        AndroidUtilities.runOnUIThread {
            try {
                if (Theme.getActiveTheme() != null) {
                    Theme.refreshThemeColors()
                }
            } catch (_: Throwable) {
            }
            try {
                Theme.reloadAllResources(appContext)
            } catch (_: Throwable) {
            }
            try {
                ThemeBind.updateAll()
            } catch (_: Throwable) {
            }
            val dark = isDarkThemeOverride() ?: Theme.isCurrentThemeDark()
            val global = NotificationCenter.getGlobalInstance()
            global.postNotificationName(NotificationCenter.didSetNewTheme, dark, false, false)
            global.postNotificationName(NotificationCenter.didSetNewWallpapper, 0)
            global.postNotificationName(NotificationCenter.needCheckSystemBarColors)
            global.postNotificationName(NotificationCenter.reloadInterface)

            for (a in 0 until UserConfig.MAX_ACCOUNT_COUNT) {
                try {
                    val nc = NotificationCenter.getInstance(a)
                    nc.postNotificationName(NotificationCenter.updateInterfaces, 0)
                    nc.postNotificationName(NotificationCenter.dialogsNeedReload)
                } catch (_: Throwable) {
                }
            }

            val targetActivity = (context as? LaunchActivity) ?: LaunchActivity.instance
            if (targetActivity != null) {
                try {
                    targetActivity.checkSystemBarColors(true, true)
                } catch (_: Throwable) {
                }
                try {
                    targetActivity.actionBarLayout?.bottomSheetTabs?.let { tabs ->
                        tabs.setNavigationBarColor(Theme.getColor(Theme.key_windowBackgroundGray), false)
                        tabs.invalidate()
                    }
                    targetActivity.rightActionBarLayout?.bottomSheetTabs?.let { tabs ->
                        tabs.setNavigationBarColor(Theme.getColor(Theme.key_windowBackgroundGray), false)
                        tabs.invalidate()
                    }
                } catch (_: Throwable) {
                }
                try {
                    ClassicDrawerHelper.syncLockState()
                    ClassicDrawerHelper.refreshDrawer()
                } catch (_: Throwable) {
                }
                if (rebuildAll) {
                    try {
                        targetActivity.rebuildAllFragments(false)
                    } catch (_: Throwable) {
                    }
                    try {
                        targetActivity.actionBarLayout?.rebuildFragments(0)
                    } catch (_: Throwable) {
                    }
                    try {
                        targetActivity.rightActionBarLayout?.rebuildFragments(0)
                    } catch (_: Throwable) {
                    }
                    try {
                        for (sheetLayout in targetActivity.sheetFragmentsStack) {
                            sheetLayout?.rebuildFragments(0)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }
}
