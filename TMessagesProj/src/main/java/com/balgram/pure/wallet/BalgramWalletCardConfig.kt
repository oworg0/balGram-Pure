package com.balgram.pure.wallet

import androidx.core.graphics.ColorUtils
import com.balgram.pure.config.BalgramConfig
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Configuration & JSON persistence for the customized TON/GRAM wallet card.
 * Includes 10 curated gradient presets, custom 2-color HEX support, metallic sheen toggle,
 * and free-positioned sticker/emoji decals.
 */
object BalgramWalletCardConfig {

    data class CardPreset(
        val id: String,
        private val titleRu: String,
        private val titleEn: String,
        val startColor: Int,
        val endColor: Int,
        val defaultSheen: Boolean = true
    ) {
        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
    }

    data class CardSticker(
        val id: String,
        val glyph: String,
        var xNorm: Float,
        var yNorm: Float,
        var scale: Float = 1.0f,
        var rotation: Float = 0f
    )

    data class WalletCardStyle(
        val enabled: Boolean = false,
        val presetId: String = "ton_blue",
        val skinId: String = "",
        val startColor: Int = 0xFF006EDB.toInt(),
        val endColor: Int = 0xFF008AF5.toInt(),
        val sheenEnabled: Boolean = true,
        val stickers: List<CardSticker> = emptyList()
    )

    data class ExclusiveSkin(
        val id: String,
        private val titleRu: String,
        private val titleEn: String,
        val startColor: Int,
        val endColor: Int,
        val accentColor: Int,
        val isLight: Boolean = false
    ) {
        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
    }

    @JvmField
    val EXCLUSIVE_SKINS: List<ExclusiveSkin> = listOf(
        ExclusiveSkin("skin_emerald_waves", "Изумрудные волны", "Emerald Waves", 0xFF052E24.toInt(), 0xFF0B6E52.toInt(), 0xFFD4AF37.toInt()),
        ExclusiveSkin("skin_golden_constellation", "Золотое созвездие", "Golden Constellation", 0xFF0B0C10.toInt(), 0xFF1A1826.toInt(), 0xFFE5B84B.toInt()),
        ExclusiveSkin("skin_diamond_prism", "Алмазная призма", "Diamond Prism", 0xFF0B253A.toInt(), 0xFF164E75.toInt(), 0xFF7DD3FC.toInt()),
        ExclusiveSkin("skin_cyber_horizon", "Кибер-сетка", "Cyber Horizon", 0xFF140826.toInt(), 0xFF3B0D5C.toInt(), 0xFFFF4D9E.toInt()),
        ExclusiveSkin("skin_obsidian_crown", "Корона Pure", "Obsidian Crown", 0xFF09090B.toInt(), 0xFF1C1C22.toInt(), 0xFFA78BFA.toInt()),
        ExclusiveSkin("skin_amethyst_silk", "Аметистовый шёлк", "Amethyst Silk", 0xFF1B0A2E.toInt(), 0xFF5B21B6.toInt(), 0xFFE9D5FF.toInt())
    )

    @JvmStatic
    fun findExclusiveSkin(skinId: String?): ExclusiveSkin? {
        if (skinId.isNullOrBlank()) return null
        return EXCLUSIVE_SKINS.firstOrNull { it.id == skinId }
    }

    fun interface Listener {
        fun onWalletCardStyleChanged()
    }

    @JvmField
    val PRESETS: List<CardPreset> = listOf(
        CardPreset("ton_blue", "TON Синий", "TON Blue", 0xFF006EDB.toInt(), 0xFF008AF5.toInt(), true),
        CardPreset("emerald", "Изумруд", "Emerald", 0xFF064E3B.toInt(), 0xFF10B981.toInt(), true),
        CardPreset("midnight", "Полночь", "Midnight", 0xFF0F172A.toInt(), 0xFF312E81.toInt(), true),
        CardPreset("sunset", "Закат", "Sunset", 0xFF9A3412.toInt(), 0xFFEC4899.toInt(), true),
        CardPreset("gold", "Золото", "Gold", 0xFF78350F.toInt(), 0xFFF59E0B.toInt(), true),
        CardPreset("carbon", "Карбон", "Carbon", 0xFF18181B.toInt(), 0xFF3F3F46.toInt(), true),
        CardPreset("obsidian", "Обсидиан", "Obsidian", 0xFF09090B.toInt(), 0xFF1E293B.toInt(), true),
        CardPreset("aurora", "Аврора", "Aurora", 0xFF0F766E.toInt(), 0xFF6366F1.toInt(), true),
        CardPreset("rose", "Роза", "Rose", 0xFF881337.toInt(), 0xFFFB7185.toInt(), true),
        CardPreset("minimal_white", "Белая", "Minimal White", 0xFFE5E7EB.toInt(), 0xFFFFFFFF.toInt(), false)
    )

    @JvmField
    val STICKER_PALETTE: List<String> = listOf(
        "diamond", "star", "bolt", "moon",
        "crown", "spark", "clover", "heart",
        "infinity", "shield", "coin", "gamepad",
        "note", "compass", "wave", "planet"
    )

    @JvmStatic
    fun stickerTitle(key: String): String = when (normalizeStickerKey(key)) {
        "diamond" -> com.balgram.pure.i18n.BalgramLocale.tr("Кристалл", "Diamond")
        "star" -> com.balgram.pure.i18n.BalgramLocale.tr("Звезда", "Star")
        "bolt" -> com.balgram.pure.i18n.BalgramLocale.tr("Молния", "Bolt")
        "moon" -> com.balgram.pure.i18n.BalgramLocale.tr("Полумесяц", "Moon")
        "crown" -> com.balgram.pure.i18n.BalgramLocale.tr("Корона", "Crown")
        "spark" -> com.balgram.pure.i18n.BalgramLocale.tr("Искра", "Spark")
        "clover" -> com.balgram.pure.i18n.BalgramLocale.tr("Клевер", "Clover")
        "heart" -> com.balgram.pure.i18n.BalgramLocale.tr("Сердце", "Heart")
        "infinity" -> com.balgram.pure.i18n.BalgramLocale.tr("Бесконечность", "Infinity")
        "shield" -> com.balgram.pure.i18n.BalgramLocale.tr("Щит", "Shield")
        "coin" -> com.balgram.pure.i18n.BalgramLocale.tr("Монета", "Coin")
        "gamepad" -> com.balgram.pure.i18n.BalgramLocale.tr("Геймпад", "Gamepad")
        "note" -> com.balgram.pure.i18n.BalgramLocale.tr("Нота", "Note")
        "compass" -> com.balgram.pure.i18n.BalgramLocale.tr("Компас", "Compass")
        "wave" -> com.balgram.pure.i18n.BalgramLocale.tr("Волна", "Wave")
        "planet" -> com.balgram.pure.i18n.BalgramLocale.tr("Планета", "Planet")
        else -> com.balgram.pure.i18n.BalgramLocale.tr("Символ", "Symbol")
    }

    @JvmStatic
    fun normalizeStickerKey(raw: String): String = when (raw) {
        "💎", "◆", "🧊", "diamond" -> "diamond"
        "⭐", "★", "star" -> "star"
        "⚡", "bolt" -> "bolt"
        "🌙", "moon" -> "moon"
        "👑", "crown" -> "crown"
        "✨", "🔥", "spark" -> "spark"
        "🍀", "♣", "clover" -> "clover"
        "🖤", "♥", "🌸", "heart" -> "heart"
        "∞", "infinity" -> "infinity"
        "♠", "shield" -> "shield"
        "🪙", "coin" -> "coin"
        "🎮", "gamepad" -> "gamepad"
        "🎧", "note" -> "note"
        "🎯", "🚀", "compass" -> "compass"
        "🦋", "wave" -> "wave"
        "🐱", "planet" -> "planet"
        else -> "diamond"
    }

    private val listeners = CopyOnWriteArraySet<Listener>()

    @Volatile
    private var cached: WalletCardStyle? = null

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    @JvmStatic
    fun getStyle(): WalletCardStyle {
        val local = cached
        if (local != null) return local
        val loaded = loadFromPrefs()
        cached = loaded
        return loaded
    }

    @JvmStatic
    fun reload(): WalletCardStyle {
        val loaded = loadFromPrefs()
        cached = loaded
        return loaded
    }

    @JvmStatic
    fun save(style: WalletCardStyle) {
        cached = style
        try {
            val obj = JSONObject().apply {
                put("enabled", style.enabled)
                put("presetId", style.presetId)
                put("skinId", style.skinId)
                put("startColor", style.startColor)
                put("endColor", style.endColor)
                put("sheen", style.sheenEnabled)
                val arr = JSONArray()
                for (s in style.stickers) {
                    arr.put(JSONObject().apply {
                        put("id", s.id)
                        put("glyph", s.glyph)
                        put("x", s.xNorm.toDouble())
                        put("y", s.yNorm.toDouble())
                        put("scale", s.scale.toDouble())
                        put("rot", s.rotation.toDouble())
                    })
                }
                put("stickers", arr)
            }
            BalgramConfig.setWalletCardCustomJson(obj.toString())
        } catch (_: Throwable) {
        }
        notifyListeners()
    }

    @JvmStatic
    fun reset() {
        cached = WalletCardStyle(enabled = false)
        if (BalgramConfig.isInitialized()) {
            BalgramConfig.setWalletCardCustomJson("")
        }
        notifyListeners()
    }

    @JvmStatic
    fun isLightSurface(style: WalletCardStyle): Boolean {
        val canUseExclusive = com.balgram.pure.badges.BalgramBadgeManager.isCurrentUserSupporterOrHigher()
        val skin = if (canUseExclusive) findExclusiveSkin(style.skinId) else null
        if (skin != null) return skin.isLight
        val avgLum = (ColorUtils.calculateLuminance(style.startColor) +
            ColorUtils.calculateLuminance(style.endColor)) * 0.5
        return avgLum > 0.62
    }

    private fun notifyListeners() {
        for (l in listeners) {
            try {
                l.onWalletCardStyleChanged()
            } catch (_: Throwable) {
            }
        }
    }

    private fun loadFromPrefs(): WalletCardStyle {
        if (!BalgramConfig.isInitialized()) return WalletCardStyle()
        val raw = BalgramConfig.getWalletCardCustomJson()
        if (raw.isBlank()) return WalletCardStyle()
        return try {
            val obj = JSONObject(raw)
            val arr = obj.optJSONArray("stickers") ?: JSONArray()
            val stickers = ArrayList<CardSticker>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optJSONObject(i) ?: continue
                val glyph = s.optString("glyph", "")
                if (glyph.isEmpty()) continue
                stickers.add(
                    CardSticker(
                        id = s.optString("id", UUID.randomUUID().toString()),
                        glyph = glyph,
                        xNorm = s.optDouble("x", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        yNorm = s.optDouble("y", 0.5).toFloat().coerceIn(0.05f, 0.95f),
                        scale = s.optDouble("scale", 1.0).toFloat().coerceIn(0.4f, 2.6f),
                        rotation = s.optDouble("rot", 0.0).toFloat().coerceIn(-180f, 180f)
                    )
                )
            }
            WalletCardStyle(
                enabled = obj.optBoolean("enabled", false),
                presetId = obj.optString("presetId", "ton_blue"),
                skinId = obj.optString("skinId", ""),
                startColor = obj.optInt("startColor", 0xFF006EDB.toInt()),
                endColor = obj.optInt("endColor", 0xFF008AF5.toInt()),
                sheenEnabled = obj.optBoolean("sheen", true),
                stickers = stickers
            )
        } catch (_: Throwable) {
            WalletCardStyle()
        }
    }
}
