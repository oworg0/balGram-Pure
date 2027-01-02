package com.balgram.pure.security

/**
 * Redacts sensitive values (secrets, tokens, API keys, phone numbers, Telegram IDs,
 * and message bodies) before storing or transmitting logs, diagnostics, and crash reports.
 */
object BalgramRedactor {

    private val AUTH_HEADER_REGEX = Regex(
        pattern = """(?i)\b(authorization|proxy-authorization)\s*[:=](?!\s*\[REDACTED\])\s*(?:bearer|basic|token)?\s*[^\s,;\]}"']+""",
        option = RegexOption.IGNORE_CASE
    )

    private val SECRET_KV_REGEX = Regex(
        pattern = """(?i)(["']?(?:api[_-]?key|apikey|x-goog-api-key|access[_-]?token|refresh[_-]?token|user[_-]?token|admin[_-]?device[_-]?token|donor[_-]?user[_-]?token|device[_-]?token|future_auth_token|auth[_-]?code|bearer|secret|cf_worker_secret|tgws_cf_worker_secret|stt_groq_api_key|password|passwd|pwd|private[_-]?key)["']?\s*[:=](?!\s*\[REDACTED\])\s*)(?:"[^"]*"|'[^']*'|[^\s,;\]}&]+)""",
        option = RegexOption.IGNORE_CASE
    )

    private val QUERY_SECRET_REGEX = Regex(
        pattern = """([?&](?:key|api[_-]?key|apikey|secret|token|auth|code|password|sig|signature)=)(?!\[REDACTED\])[^&\s#\]}"']+""",
        option = RegexOption.IGNORE_CASE
    )

    private val KNOWN_TOKEN_REGEX = Regex(
        pattern = """\b(?:bg_live_[A-Za-z0-9_-]{8,}|gsk_[A-Za-z0-9_-]{12,}|sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|eyJ[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{10,}\.[A-Za-z0-9_-]{8,})\b"""
    )

    private val PHONE_KV_REGEX = Regex(
        pattern = """(?i)(["']?(?:phone(?:_number|Number)?|msisdn|tel)["']?\s*[:=](?!\s*\[PHONE\])\s*)(?:"[^"]*"|'[^']*'|\+?[\d\s\-()]{5,24})""",
        option = RegexOption.IGNORE_CASE
    )

    private val INTL_PHONE_REGEX = Regex(
        pattern = """(?<![A-Za-z0-9_./])\+\d[\d\s\-()]{6,18}\d(?![A-Za-z0-9_])"""
    )

    private val ID_KV_REGEX = Regex(
        pattern = """(?i)(["']?(?:user[_-]?id|dialog[_-]?id|chat[_-]?id|peer[_-]?id|channel[_-]?id|from[_-]?id|sender[_-]?id|owner[_-]?id|client[_-]?user[_-]?id|tg[_-]?id|uid|did)["']?\s*[:=](?!\s*\[ID\])\s*)(?:"-?\d+"|'-?\d+'|-?\d+)""",
        option = RegexOption.IGNORE_CASE
    )

    private val MESSAGE_BODY_KV_REGEX = Regex(
        pattern = """(?i)(["']?(?:message|msg_text|revision_text|caption|body|content|prompt|userPrompt|draft|raw_tl|reply_text|quote_text)["']?\s*[:=](?!\s*\[MESSAGE_REDACTED\])\s*)(?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[^\r\n]{1,500})""",
        option = RegexOption.IGNORE_CASE
    )

    private val STANDALONE_LONG_NUM_REGEX = Regex(
        pattern = """(?<![A-Za-z0-9_.:/\-])(?:-?\d{8,15})(?![A-Za-z0-9_.:\-])"""
    )

    private const val MAX_OUTPUT_CHARS = 64 * 1024

    /**
     * Redacts secrets, tokens, query keys, phones, labeled IDs, and message bodies from free text.
     */
    @JvmStatic
    @JvmOverloads
    fun redact(input: String?, redactStandaloneIds: Boolean = false): String {
        if (input.isNullOrEmpty()) return ""
        var out = input
        out = AUTH_HEADER_REGEX.replace(out) { m -> "${m.groupValues[1]}: [REDACTED]" }
        out = QUERY_SECRET_REGEX.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = KNOWN_TOKEN_REGEX.replace(out, "[REDACTED]")
        out = SECRET_KV_REGEX.replace(out) { m -> "${m.groupValues[1]}[REDACTED]" }
        out = PHONE_KV_REGEX.replace(out) { m -> "${m.groupValues[1]}[PHONE]" }
        out = INTL_PHONE_REGEX.replace(out, "[PHONE]")
        out = ID_KV_REGEX.replace(out) { m -> "${m.groupValues[1]}[ID]" }
        out = MESSAGE_BODY_KV_REGEX.replace(out) { m -> "${m.groupValues[1]}[MESSAGE_REDACTED]" }
        if (redactStandaloneIds) {
            out = STANDALONE_LONG_NUM_REGEX.replace(out, "[ID]")
        }
        return if (out.length > MAX_OUTPUT_CHARS) {
            out.substring(0, MAX_OUTPUT_CHARS) + "\n[…truncated]"
        } else {
            out
        }
    }

    /**
     * Stricter redaction for exception messages and stack traces where standalone
     * 8-15 digit integers are typically Telegram user/chat IDs or phone numbers.
     */
    @JvmStatic
    fun redactExceptionText(input: String?): String = redact(input, redactStandaloneIds = true)

    /**
     * Sanitizes a stored crash report line-by-line so structured metadata headers
     * (`TimestampMs`, `AppVersion`) remain intact while exception text, flags,
     * and stack traces are thoroughly redacted (also protects pre-existing logs).
     */
    @JvmStatic
    fun redactCrashReport(report: String?): String {
        if (report.isNullOrEmpty()) return ""
        val sb = StringBuilder(report.length)
        var inStacktrace = false
        for (line in report.lineSequence()) {
            if (line == "--- Stacktrace ---") {
                inStacktrace = true
                sb.append(line).append('\n')
                continue
            }
            val cleaned = when {
                inStacktrace -> redactExceptionText(line)
                line.startsWith("Exception:") ->
                    "Exception: " + redactExceptionText(line.removePrefix("Exception:").trimStart())
                line.startsWith("TimestampMs:") ||
                    line.startsWith("Date:") ||
                    line.startsWith("AppVersion:") ||
                    line.startsWith("Android:") ||
                    line.startsWith("ABI:") ||
                    line.startsWith("===") ||
                    line.startsWith("---") -> line
                else -> redact(line, redactStandaloneIds = true)
            }
            sb.append(cleaned).append('\n')
        }
        val out = sb.toString()
        return if (out.length > MAX_OUTPUT_CHARS) {
            out.substring(0, MAX_OUTPUT_CHARS) + "\n[…truncated]"
        } else {
            out
        }
    }
}
