package com.balgram.pure.smarttext

import android.util.LruCache
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import org.telegram.messenger.UserConfig
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.regex.Pattern
import kotlin.math.PI
import kotlin.math.E
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * Pure, dependency-free converter & parser for:
 * - Arithmetic expressions (`+`, `-`, `*`, `/`, `^`, parentheses, `%`,
 *   functions `max`, `min`, `avg`, `sum`, `log`, `ln`, `sqrt`, `abs`, `pow`, `round`, `sin`, `cos`, `tan`,
 *   constants `pi`, `e`, separators `;` and `,`, decimal dot/comma)
 * - Currencies with multipliers (`$10 млн`, `500 тыс ₽`, `1.5k$`, `150$`, `200€`, `100 USD`, etc.)
 * - Units with multipliers (length, weight, volume, temperature, speed, data)
 * - Timezones (`15:00 MSK`, `18:30 UTC`, `10:00 EST`, `14:00 CET`, `21:00 PST`, etc.)
 *
 * All regexes are flat and non-backtracking (no nested quantifiers).
 */
object SmartConverterEngine {

    enum class MatchKind {
        MATH,
        CURRENCY,
        UNIT,
        TIMEZONE
    }

    data class SmartMatch(
        val start: Int,
        val end: Int,
        val rawText: String,
        val kind: MatchKind,
        val primaryResult: String,
        val insertValue: String,
        val subtitle: String,
        val details: List<Pair<String, String>>
    )

    private const val MAX_MATH_LEN = 160
    private const val MAX_MATH_DEPTH = 32
    private const val MAX_MESSAGE_MATCHES = 24

    // --- Flat, linear-time regex patterns (no nested quantifiers) ---
    // Number chunk: supports "1250", "1 250.50", "1,250.50", "49,99", "0.5"
    private const val NUM_PAT = "\\d{1,12}(?:[ \\u00A0]\\d{3}){0,4}(?:[.,]\\d{1,8})?"
    // Currency multipliers: тыс/тыс./тысяч/k/к, млн/млн./миллион/m/м, млрд/млрд./миллиард/b
    private const val CURRENCY_MULT_PAT = "(?:[ \\u00A0]{0,1}(тыс\\.?|тысяч[аи]?|thousand|млрд\\.?|миллиард(?:а|ов)?|billion|млн\\.?|миллион(?:а|ов)?|million|к|м|k|m|b))?"
    // Unit multipliers: require whitespace after bare k/b so "10 km" / "10 kg" never split as "10k m"
    private const val UNIT_MULT_PAT = "(?:[ \\u00A0]{0,1}(тыс\\.?|млрд\\.?|млн\\.?|k(?=[ \\u00A0])|b(?=[ \\u00A0])))?"

    private val CURRENCY_SYMBOL_PREFIX = Pattern.compile(
        "(?<![\\p{L}\\d_:/])([$€₽£₴₸¥₺])[ \\u00A0]?($NUM_PAT)$CURRENCY_MULT_PAT(?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val CURRENCY_SYMBOL_SUFFIX = Pattern.compile(
        "(?<![\\p{L}\\d_])($NUM_PAT)$CURRENCY_MULT_PAT[ \\u00A0]?([$€₽£₴₸¥₺])(?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val CURRENCY_CODE_SUFFIX = Pattern.compile(
        "(?<![\\p{L}\\d_])($NUM_PAT)$CURRENCY_MULT_PAT[ \\u00A0]{0,2}(USD|EUR|RUB|UAH|KZT|BYN|GBP|TRY|CNY|JPY|PLN|AED|USDT|TON|BTC|руб\\.?|грн\\.?|тенге|евро|долл\\.?)(?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val CURRENCY_CODE_PREFIX = Pattern.compile(
        "(?<![\\p{L}\\d_])(USD|EUR|RUB|UAH|KZT|BYN|GBP|TRY|CNY|JPY|PLN|AED|USDT|TON|BTC)[ \\u00A0]{1,2}($NUM_PAT)$CURRENCY_MULT_PAT(?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )

    private val UNIT_PATTERN = Pattern.compile(
        "(?<![\\p{L}\\d_])(-?$NUM_PAT)$UNIT_MULT_PAT[ \\u00A0]{0,2}(km/h|км/ч|kmh|mph|миль/ч|°C|°F|℃|℉|km|км|mi|миль|миля|cm|см|ft|фт|in|дюйм|дюймов|kg|кг|lbs|lb|фунт|фунтов|oz|унц|gal|гал|ml|мл|TB|ТБ|GB|ГБ|MB|МБ|m|м|g|г|l|л)(?![\\p{L}\\d_/])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )

    private val TIMEZONE_PATTERN = Pattern.compile(
        "(?<![\\p{L}\\d_:])([01]?\\d|2[0-3]):([0-5]\\d)[ \\u00A0]{1,2}(MSK|МСК|UTC|GMT|EST|EDT|CST|CDT|MST|MDT|PST|PDT|CET|CEST|EET|EEST|IST|JST|KST|BST|GST|TRT)(?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )

    private val QUICK_CURRENCY_TRIGGER = Pattern.compile(
        "[$€₽£₴₸¥₺]|USD|EUR|RUB|UAH|KZT|BYN|GBP|TRY|CNY|JPY|PLN|AED|USDT|TON|BTC|руб|грн|тенге|евро|долл",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val QUICK_UNIT_TRIGGER = Pattern.compile(
        "km|км|mi|мил|cm|см|ft|фт|in|дюйм|kg|кг|lb|фунт|oz|унц|gal|гал|ml|мл|tb|тб|gb|гб|mb|мб|mph|°|℃|℉|\\d[ \\u00A0]?[kKbB]?[ \\u00A0]?[mglмгл](?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val QUICK_TZ_TRIGGER = Pattern.compile(":\\d\\d[ \\u00A0]")
    private val MATH_OPERATOR_CHECK = Pattern.compile("[+\\-*/^×÷−]")
    private val MATH_FUNC_OR_CONST_CHECK = Pattern.compile(
        "(?<![\\p{L}\\d_])(max|min|avg|sum|log|ln|sqrt|abs|pow|round|sin|cos|tan|pi|e)(?![\\p{L}\\d_])",
        Pattern.CASE_INSENSITIVE or Pattern.UNICODE_CASE
    )
    private val URL_HINT = Pattern.compile("https?://\\S+", Pattern.CASE_INSENSITIVE)
    private val ISO_DATE_PATTERN = Pattern.compile("^\\d{4}-\\d{1,2}-\\d{1,2}$")

    private const val HIGHLIGHTS_CACHE_SIZE = 256
    private val highlightsCache = LruCache<Long, List<SmartMatch>>(HIGHLIGHTS_CACHE_SIZE)
    @Volatile
    private var lastCachedRatesUpdatedMs: Long = -1L

    @JvmStatic
    fun invalidateCache() {
        highlightsCache.evictAll()
    }

    @JvmStatic
    fun resolveDefaultCurrencyCode(): String {
        val configured = if (BalgramConfig.isInitialized()) BalgramConfig.getCalcDefaultCurrency() else "auto"
        if (configured != "auto") return configured.uppercase(Locale.ROOT)
        return try {
            val phone = UserConfig.getInstance(UserConfig.selectedAccount).currentUser?.phone.orEmpty()
            when {
                phone.startsWith("77") || phone.startsWith("76") -> "KZT"
                phone.startsWith("7") -> "RUB"
                phone.startsWith("380") -> "UAH"
                phone.startsWith("375") -> "BYN"
                phone.startsWith("90") -> "TRY"
                phone.startsWith("44") -> "GBP"
                phone.startsWith("48") -> "PLN"
                phone.startsWith("971") -> "AED"
                phone.startsWith("81") -> "JPY"
                phone.startsWith("86") -> "CNY"
                phone.startsWith("1") -> "USD"
                else -> if (BalgramLocale.isRussian()) "RUB" else "USD"
            }
        } catch (_: Throwable) {
            if (BalgramLocale.isRussian()) "RUB" else "USD"
        }
    }

    private fun hasAnyDigit(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            if (c in '0'..'9') return true
        }
        return false
    }

    private fun makeCacheKey(messageId: Int, text: CharSequence): Long {
        var h = 1125899906842597L
        val len = text.length
        for (i in 0 until len) {
            h = 31L * h + text[i].code
        }
        return h xor (messageId.toLong() shl 32) xor len.toLong()
    }

    private val SUPPORTED_FUNCTIONS = setOf(
        "max", "min", "avg", "sum", "log", "ln", "sqrt", "abs", "pow", "round", "sin", "cos", "tan"
    )

    private val SYMBOL_TO_CODE = mapOf(
        "$" to "USD",
        "€" to "EUR",
        "₽" to "RUB",
        "£" to "GBP",
        "₴" to "UAH",
        "₸" to "KZT",
        "¥" to "JPY",
        "₺" to "TRY"
    )

    private val CODE_TO_SYMBOL = mapOf(
        "USD" to "$",
        "EUR" to "€",
        "RUB" to "₽",
        "UAH" to "₴",
        "KZT" to "₸",
        "BYN" to "Br",
        "GBP" to "£",
        "TRY" to "₺",
        "CNY" to "¥",
        "JPY" to "¥",
        "PLN" to "zł",
        "AED" to "AED",
        "USDT" to "USDT",
        "TON" to "TON",
        "BTC" to "BTC"
    )

    private val TIMEZONE_IDS = mapOf(
        "MSK" to "Europe/Moscow",
        "МСК" to "Europe/Moscow",
        "UTC" to "UTC",
        "GMT" to "GMT",
        "EST" to "GMT-5",
        "EDT" to "GMT-4",
        "CST" to "GMT-6",
        "CDT" to "GMT-5",
        "MST" to "GMT-7",
        "MDT" to "GMT-6",
        "PST" to "GMT-8",
        "PDT" to "GMT-7",
        "CET" to "GMT+1",
        "CEST" to "GMT+2",
        "EET" to "GMT+2",
        "EEST" to "GMT+3",
        "IST" to "Asia/Kolkata",
        "JST" to "Asia/Tokyo",
        "KST" to "Asia/Seoul",
        "BST" to "GMT+1",
        "GST" to "Asia/Dubai",
        "TRT" to "Europe/Istanbul"
    )

    // --- Public API ---

    /**
     * Inline trigger strictly on `=` at the cursor position on the current line.
     * Returns null if:
     * - cursor is not directly after `=`
     * - there is already text after `=` on the same line
     * - the expression before `=` does not evaluate to a meaningful result
     */
    @JvmStatic
    fun findInlineEqualsMatch(text: CharSequence?, cursorPos: Int): SmartMatch? {
        if (text == null || cursorPos <= 0 || cursorPos > text.length) return null
        if (text[cursorPos - 1] != '=') return null
        // Must have nothing typed after '=' on the same line
        if (cursorPos < text.length && text[cursorPos] != '\n' && text[cursorPos] != '\r') {
            return null
        }

        // Extract current line before '='
        var lineStart = cursorPos - 1
        while (lineStart > 0) {
            val ch = text[lineStart - 1]
            if (ch == '\n' || ch == '\r') break
            lineStart--
        }
        val rawBeforeEq = text.subSequence(lineStart, cursorPos - 1).toString()
        val trimmedEnd = rawBeforeEq.indexOfLast { !it.isWhitespace() }
        if (trimmedEnd < 0) return null
        val trimmedStart = rawBeforeEq.indexOfFirst { !it.isWhitespace() }
        val expr = rawBeforeEq.substring(trimmedStart, trimmedEnd + 1)
        if (expr.isEmpty() || expr.length > MAX_MATH_LEN) return null

        // Avoid double-equals like "a == " or "!="
        if (expr.endsWith("=") || expr.endsWith("!") || expr.endsWith("<") || expr.endsWith(">")) {
            return null
        }

        // 1. Check currency / unit / timezone ending right before '='
        val highlights = findMessageHighlights(expr)
        val trailingHighlight = highlights.lastOrNull { it.end == expr.length }
        if (trailingHighlight != null) {
            val absStart = lineStart + trimmedStart + trailingHighlight.start
            return trailingHighlight.copy(
                start = absStart,
                end = cursorPos
            )
        }

        // 2. Try full-line math expression
        val mathOn = !BalgramConfig.isInitialized() || BalgramConfig.isCalcMathEnabled()
        if (mathOn && looksLikeMathExpression(expr)) {
            evalMath(expr)?.let { result ->
                val formatted = formatMathResult(result)
                return SmartMatch(
                    start = lineStart + trimmedStart,
                    end = cursorPos,
                    rawText = expr,
                    kind = MatchKind.MATH,
                    primaryResult = formatted,
                    insertValue = formatted,
                    subtitle = BalgramLocale.tr("Расчёт", "Calculation"),
                    details = listOf(expr to formatted)
                )
            }
        }

        // 3. Try trailing math expression after prose on the same line (e.g. "Итого: 273+183=")
        val trailingMath = extractTrailingMath(expr)
        if (mathOn && trailingMath != null && looksLikeMathExpression(trailingMath)) {
            evalMath(trailingMath)?.let { result ->
                val formatted = formatMathResult(result)
                val absStart = lineStart + trimmedStart + (expr.length - trailingMath.length)
                return SmartMatch(
                    start = absStart,
                    end = cursorPos,
                    rawText = trailingMath,
                    kind = MatchKind.MATH,
                    primaryResult = formatted,
                    insertValue = formatted,
                    subtitle = BalgramLocale.tr("Расчёт", "Calculation"),
                    details = listOf(trailingMath to formatted)
                )
            }
        }

        return null
    }

    private fun extractTrailingMath(expr: String): String? {
        val lastSep = expr.lastIndexOfAny(charArrayOf(' ', '\u00A0', ':', '\t'))
        if (lastSep < 0 || lastSep >= expr.length - 1) return null
        val tail = expr.substring(lastSep + 1).trim()
        if (tail.length < 2) return null
        // Check if tail alone is valid math (handles e.g. "Итого: 273+183" or "log(1)")
        if (looksLikeMathExpression(tail)) return tail
        // Also support trailing expressions containing spaces like "max(1; 2; 3)" or "273 + 183"
        val revIdx = findMathSuffixStart(expr)
        if (revIdx > 0 && revIdx < expr.length) {
            return expr.substring(revIdx).trim()
        }
        return null
    }

    private fun findMathSuffixStart(expr: String): Int {
        var idx = expr.length
        var parenBalance = 0
        while (idx > 0) {
            val ch = expr[idx - 1]
            when {
                ch == ')' -> parenBalance++
                ch == '(' -> {
                    parenBalance--
                    if (parenBalance < 0) return idx
                }
                ch.isDigit() || ch == '.' || ch == ',' || ch == ';' ||
                    ch == '+' || ch == '-' || ch == '*' || ch == '/' || ch == '^' ||
                    ch == '×' || ch == '÷' || ch == '−' || ch == '%' ||
                    ch == ' ' || ch == '\u00A0' -> {
                }
                ch.isLetter() -> {
                    // Read identifier backwards
                    var start = idx - 1
                    while (start > 0 && expr[start - 1].isLetter()) start--
                    val word = expr.substring(start, idx).lowercase(Locale.ROOT)
                    if (word in SUPPORTED_FUNCTIONS || word == "pi" || word == "e") {
                        idx = start
                        continue
                    }
                    return idx
                }
                else -> return idx
            }
            idx--
        }
        return idx
    }

    @JvmStatic
    fun findInputSuggestion(text: CharSequence?): SmartMatch? {
        if (text == null) return null
        return findInlineEqualsMatch(text, text.length)
    }

    @JvmStatic
    fun findMessageHighlights(text: CharSequence?): List<SmartMatch> =
        findMessageHighlights(0, text)

    @JvmStatic
    fun findMessageHighlights(messageId: Int, text: CharSequence?): List<SmartMatch> {
        if (text == null || text.length < 2) return emptyList()
        if (!hasAnyDigit(text)) return emptyList()

        val ratesUpdated = CurrencyRatesCache.getLastUpdatedMs()
        if (ratesUpdated != lastCachedRatesUpdatedMs) {
            highlightsCache.evictAll()
            lastCachedRatesUpdatedMs = ratesUpdated
        }

        val cacheKey = makeCacheKey(messageId, text)
        highlightsCache.get(cacheKey)?.let { return it }

        val s = text.toString()

        val allowCurrency = !BalgramConfig.isInitialized() || BalgramConfig.isCalcCurrencyEnabled()
        val allowUnits = !BalgramConfig.isInitialized() || BalgramConfig.isCalcUnitsEnabled()
        val allowTz = !BalgramConfig.isInitialized() || BalgramConfig.isCalcTimezoneEnabled()

        val hasCurrencyHint = allowCurrency && QUICK_CURRENCY_TRIGGER.matcher(s).find()
        val hasUnitHint = allowUnits && QUICK_UNIT_TRIGGER.matcher(s).find()
        val hasTzHint = allowTz && QUICK_TZ_TRIGGER.matcher(s).find()
        if (!hasCurrencyHint && !hasUnitHint && !hasTzHint) {
            highlightsCache.put(cacheKey, emptyList())
            return emptyList()
        }

        val urlRanges = if (s.contains("://")) collectUrlRanges(s) else emptyList()
        val found = ArrayList<SmartMatch>()

        fun addIfFree(match: SmartMatch) {
            if (found.size >= MAX_MESSAGE_MATCHES) return
            if (urlRanges.any { match.start < it.second && match.end > it.first }) return
            if (found.any { match.start < it.end && match.end > it.start }) return
            found.add(match)
        }

        if (hasTzHint) {
            val m = TIMEZONE_PATTERN.matcher(s)
            while (m.find() && found.size < MAX_MESSAGE_MATCHES) {
                val hour = m.group(1)?.toIntOrNull() ?: continue
                val minute = m.group(2)?.toIntOrNull() ?: continue
                val tzCode = m.group(3)?.uppercase(Locale.ROOT) ?: continue
                buildTimezoneMatch(m.start(), m.end(), m.group(0) ?: "", hour, minute, tzCode)?.let(::addIfFree)
            }
        }

        if (hasCurrencyHint) {
            val m1 = CURRENCY_CODE_SUFFIX.matcher(s)
            while (m1.find() && found.size < MAX_MESSAGE_MATCHES) {
                val amount = parseNumberWithMultiplier(m1.group(1), m1.group(2)) ?: continue
                val code = normalizeCurrencyAlias(m1.group(3)) ?: continue
                buildCurrencyMatch(m1.start(), m1.end(), m1.group(0) ?: "", amount, code)?.let(::addIfFree)
            }
            val m2 = CURRENCY_CODE_PREFIX.matcher(s)
            while (m2.find() && found.size < MAX_MESSAGE_MATCHES) {
                val code = normalizeCurrencyAlias(m2.group(1)) ?: continue
                val amount = parseNumberWithMultiplier(m2.group(2), m2.group(3)) ?: continue
                buildCurrencyMatch(m2.start(), m2.end(), m2.group(0) ?: "", amount, code)?.let(::addIfFree)
            }
            val m3 = CURRENCY_SYMBOL_SUFFIX.matcher(s)
            while (m3.find() && found.size < MAX_MESSAGE_MATCHES) {
                val amount = parseNumberWithMultiplier(m3.group(1), m3.group(2)) ?: continue
                val code = SYMBOL_TO_CODE[m3.group(3)] ?: continue
                buildCurrencyMatch(m3.start(), m3.end(), m3.group(0) ?: "", amount, code)?.let(::addIfFree)
            }
            val m4 = CURRENCY_SYMBOL_PREFIX.matcher(s)
            while (m4.find() && found.size < MAX_MESSAGE_MATCHES) {
                val code = SYMBOL_TO_CODE[m4.group(1)] ?: continue
                val amount = parseNumberWithMultiplier(m4.group(2), m4.group(3)) ?: continue
                buildCurrencyMatch(m4.start(), m4.end(), m4.group(0) ?: "", amount, code)?.let(::addIfFree)
            }
        }

        if (hasUnitHint) {
            val mu = UNIT_PATTERN.matcher(s)
            while (mu.find() && found.size < MAX_MESSAGE_MATCHES) {
                val numStr = mu.group(1) ?: continue
                val multStr = mu.group(2)
                val unitRaw = mu.group(3) ?: continue
                val start = mu.start()
                var end = mu.end()
                if (numStr.startsWith("-") && start > 0 && s[start - 1].isDigit()) continue
                if (isYearAbbreviation(s, start, end, numStr, multStr, unitRaw)) continue
                // Never include trailing punctuation or whitespace in highlighted range
                while (end > start && (s[end - 1].isWhitespace() || s[end - 1] == ',' || s[end - 1] == ';' || s[end - 1] == ')' || s[end - 1] == ':' || s[end - 1] == '.')) {
                    end--
                }
                if (end <= start) continue
                val value = parseNumberWithMultiplier(numStr, multStr) ?: continue
                buildUnitMatch(start, end, s.substring(start, end), value, unitRaw)?.let(::addIfFree)
            }
        }

        found.sortBy { it.start }
        val result: List<SmartMatch> = if (found.isEmpty()) emptyList() else found
        highlightsCache.put(cacheKey, result)
        return result
    }

    private fun collectUrlRanges(s: String): List<Pair<Int, Int>> {
        val list = ArrayList<Pair<Int, Int>>()
        val m = URL_HINT.matcher(s)
        while (m.find()) list.add(m.start() to m.end())
        return list
    }

    /**
     * Prevents false-positive matches of Russian year abbreviations such as:
     * "2026 г.", "2026 г.,", "1999 гг.", "2025 года", "2024 году", or bare "г." after a 4-digit year.
     */
    private fun isYearAbbreviation(
        s: String,
        start: Int,
        end: Int,
        numStr: String,
        multStr: String?,
        unitRaw: String
    ): Boolean {
        val u = unitRaw.lowercase(Locale.ROOT)
        if (u != "г" && u != "g") return false
        if (!multStr.isNullOrBlank()) return false

        val after = if (end < s.length) s.substring(end) else ""
        val startsWithDot = after.startsWith(".")
        val startsWithYearSuffix = after.startsWith("г.", ignoreCase = true) ||
            after.startsWith("ода", ignoreCase = true) ||
            after.startsWith("оду", ignoreCase = true)

        if (u == "г") {
            // Any Cyrillic "г." (with dot), "гг.", "года", "году" is a year notation, never grams
            if (startsWithDot || startsWithYearSuffix) return true
            val cleanNum = numStr.trim().replace(" ", "").replace("\u00A0", "")
            val isFourDigitYear = cleanNum.length == 4 && cleanNum.all { it.isDigit() }
            if (isFourDigitYear) {
                val yr = cleanNum.toIntOrNull()
                if (yr != null && yr in 1900..2100) return true
            }
        }
        return false
    }

    private fun normalizeCurrencyAlias(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val lower = raw.lowercase(Locale.ROOT).trimEnd('.')
        return when (lower) {
            "usd", "долл", "доллар", "долларов" -> "USD"
            "eur", "евро" -> "EUR"
            "rub", "руб", "рубль", "рублей" -> "RUB"
            "uah", "грн" -> "UAH"
            "kzt", "тенге" -> "KZT"
            "byn", "gbp", "try", "cny", "jpy", "pln", "aed", "usdt", "ton", "btc" -> lower.uppercase(Locale.ROOT)
            else -> null
        }
    }

    private fun resolveMultiplier(multRaw: String?): Double {
        if (multRaw.isNullOrBlank()) return 1.0
        val clean = multRaw.trim().lowercase(Locale.ROOT).trimEnd('.')
        return when (clean) {
            "k", "к", "тыс", "тысяча", "тысячи", "тысяч", "thousand" -> 1_000.0
            "m", "м", "млн", "миллион", "миллиона", "миллионов", "million" -> 1_000_000.0
            "b", "млрд", "миллиард", "миллиарда", "миллиардов", "billion" -> 1_000_000_000.0
            else -> 1.0
        }
    }

    private fun parseNumberWithMultiplier(numRaw: String?, multRaw: String?): Double? {
        val base = parseNumber(numRaw) ?: return null
        val mult = resolveMultiplier(multRaw)
        val out = base * mult
        return if (out.isFinite()) out else null
    }

    private fun buildCurrencyMatch(
        start: Int,
        end: Int,
        rawText: String,
        amount: Double,
        fromCode: String
    ): SmartMatch? {
        if (amount <= 0.0 || !amount.isFinite()) return null
        if (!CurrencyRatesCache.hasCurrency(fromCode)) return null
        val preferred = resolveDefaultCurrencyCode()
        val rawTargets = CurrencyRatesCache.getPopularTargetCurrencies(fromCode)
        val targets = if (preferred != fromCode && CurrencyRatesCache.hasCurrency(preferred)) {
            listOf(preferred) + rawTargets.filter { it != preferred }
        } else {
            rawTargets
        }
        if (targets.isEmpty()) return null

        val details = ArrayList<Pair<String, String>>(targets.size)
        for (target in targets) {
            val converted = CurrencyRatesCache.convert(amount, fromCode, target) ?: continue
            details.add(target to formatCurrency(converted, target))
        }
        if (details.isEmpty()) return null

        val primaryFormatted = details[0].second
        val subtitle = if (CurrencyRatesCache.isUsingFallback()) {
            BalgramLocale.tr("Валюта (ориентировочный курс)", "Currency (approx. rate)")
        } else {
            BalgramLocale.tr("Конвертация валюты", "Currency conversion")
        }

        return SmartMatch(
            start = start,
            end = end,
            rawText = rawText.trim(),
            kind = MatchKind.CURRENCY,
            primaryResult = primaryFormatted,
            insertValue = primaryFormatted,
            subtitle = subtitle,
            details = details
        )
    }

    private fun buildUnitMatch(
        start: Int,
        end: Int,
        rawText: String,
        value: Double,
        unitRaw: String
    ): SmartMatch? {
        val u = unitRaw.lowercase(Locale.ROOT)
        val details = ArrayList<Pair<String, String>>()
        val label: String

        when (u) {
            // Length
            "km", "км" -> {
                label = BalgramLocale.tr("Длина", "Length")
                details.add("mi" to "${formatNum(value * 0.621371)} mi")
                details.add("m" to "${formatNum(value * 1000.0)} m")
                details.add("ft" to "${formatNum(value * 3280.84)} ft")
            }
            "mi", "миль", "миля" -> {
                label = BalgramLocale.tr("Длина", "Length")
                details.add("km" to "${formatNum(value * 1.609344)} km")
                details.add("m" to "${formatNum(value * 1609.344)} m")
                details.add("ft" to "${formatNum(value * 5280.0)} ft")
            }
            "m", "м" -> {
                if (value == 0.0) return null
                label = BalgramLocale.tr("Длина", "Length")
                details.add("ft" to "${formatNum(value * 3.28084)} ft")
                details.add("cm" to "${formatNum(value * 100.0)} cm")
                details.add("km" to "${formatNum(value / 1000.0)} km")
            }
            "ft", "фт" -> {
                label = BalgramLocale.tr("Длина", "Length")
                details.add("m" to "${formatNum(value * 0.3048)} m")
                details.add("cm" to "${formatNum(value * 30.48)} cm")
                details.add("in" to "${formatNum(value * 12.0)} in")
            }
            "in", "дюйм", "дюймов" -> {
                label = BalgramLocale.tr("Длина", "Length")
                details.add("cm" to "${formatNum(value * 2.54)} cm")
                details.add("m" to "${formatNum(value * 0.0254)} m")
                details.add("ft" to "${formatNum(value / 12.0)} ft")
            }
            "cm", "см" -> {
                label = BalgramLocale.tr("Длина", "Length")
                details.add("in" to "${formatNum(value / 2.54)} in")
                details.add("m" to "${formatNum(value / 100.0)} m")
                details.add("ft" to "${formatNum(value / 30.48)} ft")
            }
            // Weight
            "kg", "кг" -> {
                label = BalgramLocale.tr("Вес", "Weight")
                details.add("lb" to "${formatNum(value * 2.204623)} lb")
                details.add("oz" to "${formatNum(value * 35.27396)} oz")
                details.add("g" to "${formatNum(value * 1000.0)} g")
            }
            "lb", "lbs", "фунт", "фунтов" -> {
                label = BalgramLocale.tr("Вес", "Weight")
                details.add("kg" to "${formatNum(value * 0.453592)} kg")
                details.add("g" to "${formatNum(value * 453.592)} g")
                details.add("oz" to "${formatNum(value * 16.0)} oz")
            }
            "oz", "унц" -> {
                label = BalgramLocale.tr("Вес", "Weight")
                details.add("g" to "${formatNum(value * 28.34952)} g")
                details.add("kg" to "${formatNum(value * 0.0283495)} kg")
                details.add("lb" to "${formatNum(value / 16.0)} lb")
            }
            "g", "г" -> {
                if (value == 0.0) return null
                label = BalgramLocale.tr("Вес", "Weight")
                details.add("oz" to "${formatNum(value / 28.34952)} oz")
                details.add("kg" to "${formatNum(value / 1000.0)} kg")
                details.add("lb" to "${formatNum(value / 453.592)} lb")
            }
            // Volume
            "l", "л" -> {
                if (value == 0.0) return null
                label = BalgramLocale.tr("Объём", "Volume")
                details.add("gal" to "${formatNum(value * 0.264172)} gal")
                details.add("ml" to "${formatNum(value * 1000.0)} ml")
            }
            "gal", "гал" -> {
                label = BalgramLocale.tr("Объём", "Volume")
                details.add("l" to "${formatNum(value * 3.785412)} l")
                details.add("ml" to "${formatNum(value * 3785.412)} ml")
            }
            "ml", "мл" -> {
                label = BalgramLocale.tr("Объём", "Volume")
                details.add("l" to "${formatNum(value / 1000.0)} l")
                details.add("gal" to "${formatNum(value / 3785.412)} gal")
            }
            // Temperature
            "°c", "℃" -> {
                label = BalgramLocale.tr("Температура", "Temperature")
                val f = value * 9.0 / 5.0 + 32.0
                val k = value + 273.15
                details.add("°F" to "${formatNum(f)} °F")
                details.add("K" to "${formatNum(k)} K")
            }
            "°f", "℉" -> {
                label = BalgramLocale.tr("Температура", "Temperature")
                val c = (value - 32.0) * 5.0 / 9.0
                val k = c + 273.15
                details.add("°C" to "${formatNum(c)} °C")
                details.add("K" to "${formatNum(k)} K")
            }
            // Speed
            "km/h", "км/ч", "kmh" -> {
                label = BalgramLocale.tr("Скорость", "Speed")
                details.add("mph" to "${formatNum(value * 0.621371)} mph")
                details.add("m/s" to "${formatNum(value / 3.6)} m/s")
            }
            "mph", "миль/ч" -> {
                label = BalgramLocale.tr("Скорость", "Speed")
                details.add("km/h" to "${formatNum(value * 1.609344)} km/h")
                details.add("m/s" to "${formatNum(value * 0.44704)} m/s")
            }
            // Data (binary 1024)
            "tb", "тб" -> {
                label = BalgramLocale.tr("Объём данных", "Data size")
                details.add("GB" to "${formatNum(value * 1024.0)} GB")
                details.add("MB" to "${formatNum(value * 1024.0 * 1024.0)} MB")
            }
            "gb", "гб" -> {
                label = BalgramLocale.tr("Объём данных", "Data size")
                details.add("MB" to "${formatNum(value * 1024.0)} MB")
                details.add("TB" to "${formatNum(value / 1024.0)} TB")
            }
            "mb", "мб" -> {
                label = BalgramLocale.tr("Объём данных", "Data size")
                details.add("GB" to "${formatNum(value / 1024.0)} GB")
                details.add("TB" to "${formatNum(value / (1024.0 * 1024.0))} TB")
            }
            else -> return null
        }

        if (details.isEmpty()) return null
        val primary = details[0].second
        return SmartMatch(
            start = start,
            end = end,
            rawText = rawText.trim(),
            kind = MatchKind.UNIT,
            primaryResult = primary,
            insertValue = primary,
            subtitle = label,
            details = details
        )
    }

    private fun buildTimezoneMatch(
        start: Int,
        end: Int,
        rawText: String,
        hour: Int,
        minute: Int,
        tzCode: String
    ): SmartMatch? {
        val tzId = TIMEZONE_IDS[tzCode] ?: return null
        val srcTz = TimeZone.getTimeZone(tzId)
        val localTz = TimeZone.getDefault()

        val srcCal = Calendar.getInstance(srcTz).apply {
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val instantMs = srcCal.timeInMillis
        val srcDay = srcCal.get(Calendar.DAY_OF_YEAR)

        fun formatInTz(tz: TimeZone): Pair<String, Int> {
            val cal = Calendar.getInstance(tz).apply { timeInMillis = instantMs }
            val h = cal.get(Calendar.HOUR_OF_DAY)
            val m = cal.get(Calendar.MINUTE)
            val dayDiff = cal.get(Calendar.DAY_OF_YEAR) - srcDay
            val normalizedDiff = when {
                dayDiff > 180 -> -1
                dayDiff < -180 -> 1
                else -> dayDiff.coerceIn(-1, 1)
            }
            val timeStr = String.format(Locale.US, "%02d:%02d", h, m)
            return timeStr to normalizedDiff
        }

        val (localTime, localDayDiff) = formatInTz(localTz)
        val daySuffix = when (localDayDiff) {
            1 -> BalgramLocale.tr(" (+1 д.)", " (+1 d)")
            -1 -> BalgramLocale.tr(" (-1 д.)", " (-1 d)")
            else -> ""
        }
        val localLabel = BalgramLocale.tr("Локальное время", "Local time")
        val primary = "$localTime$daySuffix"

        val details = ArrayList<Pair<String, String>>()
        details.add(localLabel to "$localTime$daySuffix")

        val extraZones = listOf("UTC" to "UTC", "MSK" to "Europe/Moscow", "EST" to "GMT-5", "PST" to "GMT-8")
        for ((code, id) in extraZones) {
            if (code == tzCode || (code == "MSK" && tzCode == "МСК")) continue
            val (tStr, dDiff) = formatInTz(TimeZone.getTimeZone(id))
            val suf = when (dDiff) {
                1 -> " (+1)"
                -1 -> " (-1)"
                else -> ""
            }
            details.add(code to "$tStr$suf")
        }

        return SmartMatch(
            start = start,
            end = end,
            rawText = rawText.trim(),
            kind = MatchKind.TIMEZONE,
            primaryResult = primary,
            insertValue = localTime,
            subtitle = BalgramLocale.tr("Часовой пояс", "Time zone"),
            details = details
        )
    }

    // --- Safe Recursive-Descent Math Parser ---

    private fun looksLikeMathExpression(s: String): Boolean {
        if (s.contains("://") || s.contains('@') || s.contains('#')) return false
        if (ISO_DATE_PATTERN.matcher(s).matches()) return false
        if (s.startsWith("+") && s.count { it == '-' } >= 2) return false

        val hasOp = MATH_OPERATOR_CHECK.matcher(s).find()
        val hasFuncOrConst = MATH_FUNC_OR_CONST_CHECK.matcher(s).find()
        if (!hasOp && !hasFuncOrConst) return false

        // Reject unknown alphabetic identifiers
        val cleaned = s.lowercase(Locale.ROOT)
        var i = 0
        var hasDigitOrConst = false
        while (i < cleaned.length) {
            val ch = cleaned[i]
            when {
                ch.isDigit() -> {
                    hasDigitOrConst = true
                    i++
                }
                ch.isLetter() -> {
                    val start = i
                    while (i < cleaned.length && cleaned[i].isLetter()) i++
                    val word = cleaned.substring(start, i)
                    if (word == "pi" || word == "e") {
                        hasDigitOrConst = true
                    } else if (word !in SUPPORTED_FUNCTIONS) {
                        return false
                    }
                }
                ch == '+' || ch == '-' || ch == '*' || ch == '/' || ch == '^' ||
                    ch == '×' || ch == '÷' || ch == '−' || ch == '(' || ch == ')' ||
                    ch == '.' || ch == ',' || ch == ';' || ch == '%' ||
                    ch == ' ' || ch == '\u00A0' -> i++
                else -> return false
            }
        }
        return hasDigitOrConst
    }

    @JvmStatic
    fun evalMath(rawExpr: String): Double? {
        if (rawExpr.isBlank() || rawExpr.length > MAX_MATH_LEN) return null
        val cleaned = rawExpr
            .replace("×", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace(" ", "")
            .replace("\u00A0", "")
        if (cleaned.isEmpty()) return null
        val parser = MathParser(cleaned)
        return try {
            val res = parser.parseExpression(0, argSeparator = '\u0000')
            if (parser.pos != cleaned.length || !res.isFinite()) null else res
        } catch (_: Throwable) {
            null
        }
    }

    private class MathParser(private val s: String) {
        var pos = 0

        private fun peek(): Char = if (pos < s.length) s[pos] else '\u0000'
        private fun consume(): Char = s[pos++]

        fun parseExpression(depth: Int, argSeparator: Char): Double {
            if (depth > MAX_MATH_DEPTH) throw IllegalArgumentException("too deep")
            var left = parseTerm(depth + 1, argSeparator)
            while (pos < s.length) {
                val op = peek()
                if (op != '+' && op != '-') break
                consume()
                val rightStart = pos
                val rightVal = parseTerm(depth + 1, argSeparator)
                val rightIsPercent = s.getOrNull(pos - 1) == '%' && isSinglePercentLiteral(rightStart, pos)
                val adjusted = if (rightIsPercent) left * rightVal else rightVal
                left = if (op == '+') left + adjusted else left - adjusted
                if (!left.isFinite()) throw ArithmeticException("overflow")
            }
            return left
        }

        private fun isSinglePercentLiteral(start: Int, end: Int): Boolean {
            if (end <= start + 1 || s[end - 1] != '%') return false
            for (i in start until end - 1) {
                val c = s[i]
                if (!c.isDigit() && c != '.' && c != ',') return false
            }
            return true
        }

        private fun parseTerm(depth: Int, argSeparator: Char): Double {
            if (depth > MAX_MATH_DEPTH) throw IllegalArgumentException("too deep")
            var left = parsePower(depth + 1, argSeparator)
            while (pos < s.length) {
                val op = peek()
                if (op != '*' && op != '/') break
                consume()
                val right = parsePower(depth + 1, argSeparator)
                if (op == '*') {
                    left *= right
                } else {
                    if (abs(right) < 1e-18) throw ArithmeticException("div by zero")
                    left /= right
                }
                if (!left.isFinite()) throw ArithmeticException("overflow")
            }
            return left
        }

        private fun parsePower(depth: Int, argSeparator: Char): Double {
            if (depth > MAX_MATH_DEPTH) throw IllegalArgumentException("too deep")
            val base = parseUnary(depth + 1, argSeparator)
            if (peek() == '^') {
                consume()
                val exp = parsePower(depth + 1, argSeparator)
                if (abs(exp) > 1000.0) throw ArithmeticException("exp overflow")
                val res = base.pow(exp)
                if (!res.isFinite()) throw ArithmeticException("overflow")
                return res
            }
            return base
        }

        private fun parseUnary(depth: Int, argSeparator: Char): Double {
            if (depth > MAX_MATH_DEPTH) throw IllegalArgumentException("too deep")
            return when (peek()) {
                '+' -> {
                    consume()
                    parseUnary(depth + 1, argSeparator)
                }
                '-' -> {
                    consume()
                    -parseUnary(depth + 1, argSeparator)
                }
                else -> parsePostfix(depth + 1, argSeparator)
            }
        }

        private fun parsePostfix(depth: Int, argSeparator: Char): Double {
            var value = parsePrimary(depth + 1, argSeparator)
            while (peek() == '%') {
                consume()
                value /= 100.0
            }
            return value
        }

        private fun detectCallArgSeparator(openParenPos: Int): Char {
            var depth = 0
            for (i in openParenPos until s.length) {
                when (s[i]) {
                    '(' -> depth++
                    ')' -> {
                        depth--
                        if (depth == 0) return ','
                    }
                    ';' -> if (depth == 1) return ';'
                }
            }
            return ','
        }

        private fun parsePrimary(depth: Int, argSeparator: Char): Double {
            if (depth > MAX_MATH_DEPTH) throw IllegalArgumentException("too deep")
            val ch = peek()
            if (ch == '(') {
                consume()
                val v = parseExpression(depth + 1, '\u0000')
                if (peek() != ')') throw IllegalArgumentException("missing )")
                consume()
                return v
            }
            if (ch.isLetter()) {
                val start = pos
                while (pos < s.length && s[pos].isLetter()) pos++
                val name = s.substring(start, pos).lowercase(Locale.ROOT)
                if (peek() != '(') {
                    return when (name) {
                        "pi" -> PI
                        "e" -> E
                        else -> throw IllegalArgumentException("unknown ident $name")
                    }
                }
                if (name !in SUPPORTED_FUNCTIONS) throw IllegalArgumentException("unknown func $name")
                val sep = detectCallArgSeparator(pos)
                consume() // '('
                val args = ArrayList<Double>()
                if (peek() != ')') {
                    while (true) {
                        args.add(parseExpression(depth + 1, sep))
                        if (peek() == sep) {
                            consume()
                        } else {
                            break
                        }
                    }
                }
                if (peek() != ')') throw IllegalArgumentException("missing ) in $name")
                consume()
                return evalFunction(name, args)
            }
            val start = pos
            var dotSeen = false
            while (pos < s.length) {
                val c = s[pos]
                if (c.isDigit()) {
                    pos++
                } else if ((c == '.' || (c == ',' && argSeparator != ',')) && !dotSeen) {
                    dotSeen = true
                    pos++
                } else {
                    break
                }
            }
            if (pos == start) throw IllegalArgumentException("expected number")
            return s.substring(start, pos).replace(',', '.').toDouble()
        }

        private fun evalFunction(name: String, args: List<Double>): Double {
            val res = when (name) {
                "max" -> if (args.isEmpty()) throw IllegalArgumentException("empty max") else args.max()
                "min" -> if (args.isEmpty()) throw IllegalArgumentException("empty min") else args.min()
                "sum" -> args.sum()
                "avg" -> if (args.isEmpty()) throw IllegalArgumentException("empty avg") else args.average()
                "log" -> {
                    require(args.size == 1 && args[0] > 0.0)
                    log10(args[0])
                }
                "ln" -> {
                    require(args.size == 1 && args[0] > 0.0)
                    ln(args[0])
                }
                "sqrt" -> {
                    require(args.size == 1 && args[0] >= 0.0)
                    sqrt(args[0])
                }
                "abs" -> {
                    require(args.size == 1)
                    abs(args[0])
                }
                "pow" -> {
                    require(args.size == 2 && abs(args[1]) <= 1000.0)
                    args[0].pow(args[1])
                }
                "round" -> {
                    when (args.size) {
                        1 -> round(args[0])
                        2 -> {
                            val places = args[1].toInt().coerceIn(0, 10)
                            BigDecimal.valueOf(args[0]).setScale(places, RoundingMode.HALF_UP).toDouble()
                        }
                        else -> throw IllegalArgumentException("round arity")
                    }
                }
                "sin" -> {
                    require(args.size == 1)
                    val angle = if (BalgramConfig.isInitialized() && BalgramConfig.getCalcAngleUnit() == BalgramConfig.CALC_ANGLE_RADIANS) {
                        args[0]
                    } else {
                        Math.toRadians(args[0])
                    }
                    sin(angle)
                }
                "cos" -> {
                    require(args.size == 1)
                    val angle = if (BalgramConfig.isInitialized() && BalgramConfig.getCalcAngleUnit() == BalgramConfig.CALC_ANGLE_RADIANS) {
                        args[0]
                    } else {
                        Math.toRadians(args[0])
                    }
                    cos(angle)
                }
                "tan" -> {
                    require(args.size == 1)
                    val angle = if (BalgramConfig.isInitialized() && BalgramConfig.getCalcAngleUnit() == BalgramConfig.CALC_ANGLE_RADIANS) {
                        args[0]
                    } else {
                        Math.toRadians(args[0])
                    }
                    tan(angle)
                }
                else -> throw IllegalArgumentException("unknown func $name")
            }
            if (!res.isFinite()) throw ArithmeticException("non-finite")
            return res
        }
    }

    // --- Formatting helpers ---

    private fun parseNumber(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        var cleaned = raw.trim().replace(" ", "").replace("\u00A0", "")
        val hasDot = cleaned.contains('.')
        val hasComma = cleaned.contains(',')
        cleaned = when {
            hasDot && hasComma -> {
                if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                    cleaned.replace(".", "").replace(",", ".")
                } else {
                    cleaned.replace(",", "")
                }
            }
            hasComma -> {
                val parts = cleaned.split(',')
                if (parts.size == 2 && parts[1].length <= 2) {
                    cleaned.replace(',', '.')
                } else if (parts.size > 1 && parts.drop(1).all { it.length == 3 }) {
                    cleaned.replace(",", "")
                } else {
                    cleaned.replace(',', '.')
                }
            }
            else -> cleaned
        }
        return cleaned.toDoubleOrNull()?.takeIf { it.isFinite() }
    }

    private fun formatCurrency(value: Double, code: String): String {
        val sym = CODE_TO_SYMBOL[code] ?: code
        val decimals = when {
            code == "BTC" -> 6
            code == "JPY" || code == "KZT" -> if (value >= 100) 0 else 2
            abs(value) >= 1000.0 -> 0
            abs(value) >= 1.0 -> 2
            else -> 4
        }
        val num = formatWithGrouping(value, decimals, stripZeros = decimals <= 2)
        return if (sym.length == 1 || sym == "zł" || sym == "Br") "$num\u00A0$sym" else "$num\u00A0$code"
    }

    private fun formatMathResult(value: Double): String {
        val roundedInt = round(value)
        if (abs(value) < 1e14 && abs(value - roundedInt) < 1e-10) {
            return formatWithGrouping(roundedInt, 0, stripZeros = true)
        }
        return formatWithGrouping(value, 6, stripZeros = true)
    }

    private fun formatNum(value: Double): String {
        val roundedInt = round(value)
        if (abs(value) < 1e12 && abs(value - roundedInt) < 1e-6) {
            return formatWithGrouping(roundedInt, 0, stripZeros = true)
        }
        val decimals = when {
            abs(value) >= 100.0 -> 1
            abs(value) >= 1.0 -> 2
            abs(value) >= 0.01 -> 4
            else -> 6
        }
        return formatWithGrouping(value, decimals, stripZeros = true)
    }

    private fun formatWithGrouping(value: Double, maxDecimals: Int, stripZeros: Boolean): String {
        val bd = BigDecimal.valueOf(value).setScale(maxDecimals, RoundingMode.HALF_UP)
        val effective = if (stripZeros) bd.stripTrailingZeros() else bd
        val groupThousands = !BalgramConfig.isInitialized() || BalgramConfig.isCalcGroupThousands()
        val decMode = if (BalgramConfig.isInitialized()) BalgramConfig.getCalcDecimalFormat() else BalgramConfig.CALC_DECIMAL_AUTO
        val decSep = when (decMode) {
            BalgramConfig.CALC_DECIMAL_DOT -> '.'
            BalgramConfig.CALC_DECIMAL_COMMA -> ','
            else -> if (BalgramLocale.isRussian()) ',' else '.'
        }
        val symbols = DecimalFormatSymbols(Locale.US).apply {
            groupingSeparator = ' '
            decimalSeparator = decSep
        }
        val intPart = if (groupThousands) "#,##0" else "0"
        val pattern = if (maxDecimals == 0) {
            intPart
        } else {
            val frac = (if (stripZeros) "#" else "0").repeat(maxDecimals)
            "$intPart.$frac"
        }
        val df = DecimalFormat(pattern, symbols)
        return df.format(effective)
    }
}
