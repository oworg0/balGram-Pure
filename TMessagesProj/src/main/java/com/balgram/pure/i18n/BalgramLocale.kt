package com.balgram.pure.i18n

import org.json.JSONObject
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.LocaleController
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Multi-language localization helper for balGram Pure.
 * Supports Russian (`ru`), English (`en`), Belarusian (`be`), Ukrainian (`uk`),
 * Chinese (`zh`), French (`fr`), Kazakh (`kk`), and German (`de`).
 *
 * Lookup order for non-RU/EN languages:
 *   active language JSON (`assets/balgram_i18n/<lang>.json`, keyed by the English string)
 *   -> Russian fallback (for `be`, `uk`, `kk`) or English fallback
 *   -> original string
 */
object BalgramLocale {

    private val SUPPORTED_LANGUAGES = setOf("ru", "en", "be", "uk", "zh", "fr", "kk", "de")
    private val RU_FALLBACK_LANGUAGES = setOf("be", "uk", "kk")
    private val dictionaryCache = ConcurrentHashMap<String, Map<String, String>>()

    @JvmStatic
    fun normalizeLanguageCode(raw: String?): String {
        if (raw.isNullOrBlank()) return "en"
        val base = raw.trim().lowercase(Locale.ROOT)
            .substringBefore('-')
            .substringBefore('_')
        return when {
            base in SUPPORTED_LANGUAGES -> base
            base == "by" -> "be"
            base == "ua" -> "uk"
            base == "kz" -> "kk"
            else -> "en"
        }
    }

    @JvmStatic
    fun getLanguageCode(): String {
        try {
            val shortName = LocaleController.getInstance()?.currentLocaleInfo?.shortName
            if (!shortName.isNullOrBlank()) {
                return normalizeLanguageCode(shortName)
            }
        } catch (_: Throwable) {
        }
        return try {
            normalizeLanguageCode(Locale.getDefault().language)
        } catch (_: Throwable) {
            "en"
        }
    }

    @JvmStatic
    fun getSupportedLanguageCodes(): Set<String> = SUPPORTED_LANGUAGES

    @JvmStatic
    fun isRussian(): Boolean = getLanguageCode() == "ru"

    @JvmStatic
    fun getDefaultCurrencyCode(): String = when (getLanguageCode()) {
        "ru" -> "rub"
        "uk" -> "uah"
        "be" -> "byn"
        "kk" -> "kzt"
        "fr", "de" -> "eur"
        "zh" -> "cny"
        else -> "usd"
    }

    @JvmStatic
    fun reloadDictionaries() {
        dictionaryCache.clear()
    }

    private fun loadDictionary(lang: String): Map<String, String> {
        if (lang == "ru" || lang == "en") return emptyMap()
        dictionaryCache[lang]?.let { return it }
        val loaded = try {
            val ctx = ApplicationLoader.applicationContext ?: return emptyMap()
            val jsonText = ctx.assets.open("balgram_i18n/$lang.json").use { stream ->
                stream.bufferedReader(Charsets.UTF_8).readText()
            }
            val obj = JSONObject(jsonText)
            val map = HashMap<String, String>(obj.length())
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val value = obj.optString(key, "")
                if (key.isNotEmpty() && value.isNotEmpty()) {
                    map[key] = value
                }
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
        dictionaryCache[lang] = loaded
        return loaded
    }

    @JvmStatic
    fun tr(ru: String, en: String): String {
        val lang = getLanguageCode()
        return when (lang) {
            "ru" -> ru
            "en" -> en
            else -> {
                val translated = loadDictionary(lang)[en]
                if (!translated.isNullOrBlank()) {
                    translated
                } else if (lang in RU_FALLBACK_LANGUAGES) {
                    ru.ifEmpty { en }
                } else {
                    en.ifEmpty { ru }
                }
            }
        }
    }

    @JvmStatic
    fun trFmt(ru: String, en: String, vararg args: Any?): String {
        val template = tr(ru, en)
        val locale = activeLocale()
        return try {
            String.format(locale, template, *args)
        } catch (_: Throwable) {
            template
        }
    }

    @JvmStatic
    fun activeLocale(): Locale = when (getLanguageCode()) {
        "ru" -> Locale.forLanguageTag("ru-RU")
        "be" -> Locale.forLanguageTag("be-BY")
        "uk" -> Locale.forLanguageTag("uk-UA")
        "zh" -> Locale.SIMPLIFIED_CHINESE
        "fr" -> Locale.FRANCE
        "kk" -> Locale.forLanguageTag("kk-KZ")
        "de" -> Locale.GERMANY
        else -> Locale.US
    }
}
