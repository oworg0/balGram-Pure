package com.balgram.pure.config

import android.content.Context

/**
 * AI assistant profiles/keys, Speech (STT/TTS), Analytics & Crashlogs (Stage 2 default: false),
 * and extra privacy configuration keys and accessors.
 *
 * Part of the Stage 4 BalgramConfig decomposition; all call sites may continue using
 * [BalgramConfig] as the backward-compatible facade.
 */
object BalgramAiSecurityConfig {
    // --- Stage 4: Extra Privacy key ---
    const val KEY_HIDE_BOTS_IN_BLOCKED = "pure_hide_bots_in_blocked"


    // --- Stage 6: Analytics & Crashlogs keys ---
    const val KEY_ANALYTICS_ENABLED = "pure_analytics_enabled"

    const val KEY_ANALYTICS_INSTALL_ID = "pure_analytics_install_id"

    const val KEY_ANALYTICS_LAST_APP_START = "pure_analytics_last_app_start"

    const val KEY_ANALYTICS_LAST_SENT_DATE = "pure_analytics_last_sent_date"

    const val KEY_ANALYTICS_LAST_ATTEMPT_MS = "pure_analytics_last_attempt_ms"

    const val KEY_ANALYTICS_LAST_ERROR = "pure_analytics_last_error"

    const val KEY_ANALYTICS_LAST_SOURCE = "pure_analytics_last_source"

    const val KEY_ANALYTICS_LAST_STATUS = "pure_analytics_last_status"

    const val KEY_CRASH_UPLOAD_ENABLED = "pure_crash_upload_enabled"

    const val KEY_CRASH_LAST_SENT_FILE = "pure_crash_last_sent_file"

    const val KEY_TELEMETRY_CONSENT_SHOWN = "pure_telemetry_consent_shown"


    // --- Stage 5.2: Speech (STT & TTS) keys ---
    const val KEY_STT_ENABLED = "stt_enabled"

    const val KEY_STT_ENGINE = "stt_engine"

    const val KEY_STT_GROQ_API_KEY = "stt_groq_api_key"

    const val KEY_STT_GROQ_MODEL = "stt_groq_model"

    const val KEY_STT_LANGUAGE = "stt_language"

    const val KEY_STT_LOCAL_MODEL_PATH = "stt_local_model_path"

    const val KEY_STT_LOCAL_MODEL_NAME = "stt_local_model_name"

    const val KEY_TTS_ENABLED = "tts_enabled"

    const val KEY_TTS_VOICE_NAME = "tts_voice_name"

    const val KEY_TTS_SPEECH_RATE_PERCENT = "tts_speech_rate_percent"

    const val KEY_TTS_PITCH_PERCENT = "tts_pitch_percent"

    const val DEFAULT_TTS_RATE_PERCENT = 100

    const val DEFAULT_TTS_PITCH_PERCENT = 100


    // --- Stage 5.1: AI Services keys ---
    const val KEY_AI_ENABLED = "ai_enabled"

    const val KEY_AI_PROVIDER = "ai_provider"

    const val KEY_AI_PRESET = "ai_preset"

    const val KEY_AI_BASE_URL = "ai_base_url"

    const val KEY_AI_API_KEY = "ai_api_key"

    const val KEY_AI_MODEL = "ai_model"

    const val KEY_AI_SYSTEM_PROMPT = "ai_system_prompt"

    const val KEY_AI_TEMPERATURE_PERCENT = "ai_temperature_percent"

    const val KEY_AI_SERVICES_JSON = "ai_services_json"

    const val KEY_AI_ACTIVE_SERVICE_ID = "ai_active_service_id"

    const val KEY_AI_AUTO_RETRY_PARAMS = "ai_auto_retry_params"

    const val KEY_AI_ROLES_JSON = "ai_roles_json"

    const val KEY_AI_ACTIVE_ROLE_ID = "ai_active_role_id"

    const val KEY_AI_HISTORY_LIMIT = "ai_history_limit"

    const val KEY_AI_TG_EDITOR_ENABLED = "ai_tg_editor_enabled"

    const val KEY_AI_TG_SUMMARY_ENABLED = "ai_tg_summary_enabled"

    const val KEY_AI_STREAMING = "ai_streaming"

    const val KEY_AI_RESPONSE_ONLY = "ai_response_only"

    const val KEY_AI_REPLY_AS_QUOTE = "ai_reply_as_quote"

    const val DEFAULT_AI_SYSTEM_PROMPT =
        "You are a concise, helpful assistant. Respond clearly, with structure, in the language of the user's request."

    const val DEFAULT_AI_TEMPERATURE_PERCENT = 70


    // --- Typed Stage 4: Privacy ---
    @JvmStatic
    fun isHideBotsInBlocked(): Boolean = privacyBool(KEY_HIDE_BOTS_IN_BLOCKED, false)

    @JvmStatic
    fun setHideBotsInBlocked(value: Boolean) = BalgramConfigStore.setBoolean(KEY_HIDE_BOTS_IN_BLOCKED, value)


    // --- Typed Stage 5.1: AI Assistant ---
    @JvmStatic
    fun isAiEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_ENABLED, false) else false

    @JvmStatic
    fun setAiEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_ENABLED, value)

    @JvmStatic
    fun getAiProvider(): BalgramConfig.AiProvider =
        if (BalgramConfigStore.isInitialized()) BalgramConfig.AiProvider.fromKey(BalgramConfigStore.getString(KEY_AI_PROVIDER, BalgramConfig.AiProvider.OPENAI_COMPAT.key)) else BalgramConfig.AiProvider.OPENAI_COMPAT

    @JvmStatic
    fun setAiProvider(provider: BalgramConfig.AiProvider) = BalgramConfigStore.setString(KEY_AI_PROVIDER, provider.key)

    @JvmStatic
    fun getAiPreset(): BalgramConfig.AiPreset =
        if (BalgramConfigStore.isInitialized()) BalgramConfig.AiPreset.fromKey(BalgramConfigStore.getString(KEY_AI_PRESET, BalgramConfig.AiPreset.OPENAI.key)) else BalgramConfig.AiPreset.OPENAI

    @JvmStatic
    fun setAiPreset(preset: BalgramConfig.AiPreset) = BalgramConfigStore.setString(KEY_AI_PRESET, preset.key)

    @JvmStatic
    fun getAiBaseUrl(): String {
        val fallback = getAiPreset().defaultBaseUrl.ifEmpty { BalgramConfig.AiPreset.OPENAI.defaultBaseUrl }
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_AI_BASE_URL, fallback).trim() else fallback
        return raw.ifEmpty { fallback }
    }

    @JvmStatic
    fun setAiBaseUrl(value: String) = BalgramConfigStore.setString(KEY_AI_BASE_URL, value.trim())

    @JvmStatic
    fun getAiApiKey(): String = BalgramConfigStore.getSecretValue(KEY_AI_API_KEY)

    @JvmStatic
    fun setAiApiKey(value: String) = BalgramConfigStore.setSecretValue(KEY_AI_API_KEY, value)

    @JvmStatic
    fun getAiModel(): String {
        val fallback = getAiPreset().defaultModel
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_AI_MODEL, fallback).trim() else fallback
        return raw.ifEmpty { fallback }
    }

    @JvmStatic
    fun setAiModel(value: String) = BalgramConfigStore.setString(KEY_AI_MODEL, value.trim())

    @JvmStatic
    fun getAiSystemPrompt(): String {
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_AI_SYSTEM_PROMPT, DEFAULT_AI_SYSTEM_PROMPT) else DEFAULT_AI_SYSTEM_PROMPT
        return raw.ifBlank { DEFAULT_AI_SYSTEM_PROMPT }
    }

    @JvmStatic
    fun setAiSystemPrompt(value: String) =
        BalgramConfigStore.setString(KEY_AI_SYSTEM_PROMPT, value.trim().ifEmpty { DEFAULT_AI_SYSTEM_PROMPT })

    @JvmStatic
    fun getAiTemperaturePercent(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AI_TEMPERATURE_PERCENT, DEFAULT_AI_TEMPERATURE_PERCENT).coerceIn(0, 200) else DEFAULT_AI_TEMPERATURE_PERCENT

    @JvmStatic
    fun setAiTemperaturePercent(value: Int) = BalgramConfigStore.setInt(KEY_AI_TEMPERATURE_PERCENT, value.coerceIn(0, 200))

    @JvmStatic
    fun getAiTemperature(): Float = getAiTemperaturePercent() / 100f

    @JvmStatic
    fun getAiServicesJson(): String {
        if (!BalgramConfigStore.isInitialized()) return ""
        val raw = BalgramConfigStore.getString(KEY_AI_SERVICES_JSON, "")
        val ctx = BalgramConfigStore.getAppContext()
        return if (ctx != null) BalgramConfigStore.hydrateAiServiceKeys(ctx, raw) else raw
    }

    @JvmStatic
    fun setAiServicesJson(json: String) {
        val ctx = BalgramConfigStore.getAppContext()
        val sanitized = if (ctx != null) (BalgramConfigStore.stripAndStoreAiServiceKeys(ctx, json) ?: json) else json
        BalgramConfigStore.setString(KEY_AI_SERVICES_JSON, sanitized)
    }

    @JvmStatic
    fun getAiActiveServiceId(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_AI_ACTIVE_SERVICE_ID, "") else ""

    @JvmStatic
    fun setAiActiveServiceId(id: String) = BalgramConfigStore.setString(KEY_AI_ACTIVE_SERVICE_ID, id.trim())

    @JvmStatic
    fun isAiAutoRetryParams(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_AUTO_RETRY_PARAMS, true) else true

    @JvmStatic
    fun setAiAutoRetryParams(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_AUTO_RETRY_PARAMS, value)

    @JvmStatic
    fun getAiRolesJson(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_AI_ROLES_JSON, "") else ""

    @JvmStatic
    fun setAiRolesJson(json: String) = BalgramConfigStore.setString(KEY_AI_ROLES_JSON, json)

    @JvmStatic
    fun getAiActiveRoleId(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_AI_ACTIVE_ROLE_ID, "assistant").ifBlank { "assistant" } else "assistant"

    @JvmStatic
    fun setAiActiveRoleId(id: String) = BalgramConfigStore.setString(KEY_AI_ACTIVE_ROLE_ID, id.trim().ifBlank { "assistant" })

    @JvmStatic
    fun getAiHistoryLimit(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AI_HISTORY_LIMIT, 10).coerceIn(0, 20) else 10

    @JvmStatic
    fun setAiHistoryLimit(limit: Int) = BalgramConfigStore.setInt(KEY_AI_HISTORY_LIMIT, limit.coerceIn(0, 20))

    @JvmStatic
    fun isAiTgEditorEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_TG_EDITOR_ENABLED, false) else false

    @JvmStatic
    fun setAiTgEditorEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_TG_EDITOR_ENABLED, value)

    @JvmStatic
    fun isAiTgSummaryEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_TG_SUMMARY_ENABLED, false) else false

    @JvmStatic
    fun setAiTgSummaryEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_TG_SUMMARY_ENABLED, value)

    @JvmStatic
    fun isAiStreaming(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_STREAMING, true) else true

    @JvmStatic
    fun setAiStreaming(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_STREAMING, value)

    @JvmStatic
    fun isAiResponseOnly(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_RESPONSE_ONLY, false) else false

    @JvmStatic
    fun setAiResponseOnly(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_RESPONSE_ONLY, value)

    @JvmStatic
    fun isAiReplyAsQuote(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AI_REPLY_AS_QUOTE, true) else true

    @JvmStatic
    fun setAiReplyAsQuote(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AI_REPLY_AS_QUOTE, value)


    // --- Typed Stage 5.2: Speech (STT & TTS) ---
    @JvmStatic
    fun isSttEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_STT_ENABLED, false) else false

    @JvmStatic
    fun setSttEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_STT_ENABLED, value)

    @JvmStatic
    fun getSttEngine(): BalgramConfig.SttEngine =
        if (BalgramConfigStore.isInitialized()) BalgramConfig.SttEngine.fromKey(BalgramConfigStore.getString(KEY_STT_ENGINE, BalgramConfig.SttEngine.GROQ.key)) else BalgramConfig.SttEngine.GROQ

    @JvmStatic
    fun setSttEngine(engine: BalgramConfig.SttEngine) = BalgramConfigStore.setString(KEY_STT_ENGINE, engine.key)

    @JvmStatic
    fun getSttGroqApiKey(): String = BalgramConfigStore.getSecretValue(KEY_STT_GROQ_API_KEY)

    @JvmStatic
    fun setSttGroqApiKey(key: String) = BalgramConfigStore.setSecretValue(KEY_STT_GROQ_API_KEY, key)

    @JvmStatic
    fun getSttGroqModel(): BalgramConfig.SttGroqModel =
        if (BalgramConfigStore.isInitialized()) BalgramConfig.SttGroqModel.fromId(BalgramConfigStore.getString(KEY_STT_GROQ_MODEL, BalgramConfig.SttGroqModel.TURBO.id)) else BalgramConfig.SttGroqModel.TURBO

    @JvmStatic
    fun setSttGroqModel(model: BalgramConfig.SttGroqModel) = BalgramConfigStore.setString(KEY_STT_GROQ_MODEL, model.id)

    @JvmStatic
    fun getSttLanguage(): BalgramConfig.SttLanguage =
        if (BalgramConfigStore.isInitialized()) BalgramConfig.SttLanguage.fromCode(BalgramConfigStore.getString(KEY_STT_LANGUAGE, BalgramConfig.SttLanguage.AUTO.code)) else BalgramConfig.SttLanguage.AUTO

    @JvmStatic
    fun setSttLanguage(language: BalgramConfig.SttLanguage) = BalgramConfigStore.setString(KEY_STT_LANGUAGE, language.code)

    @JvmStatic
    fun getSttLocalModelPath(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_STT_LOCAL_MODEL_PATH, "").trim() else ""

    @JvmStatic
    fun setSttLocalModelPath(path: String) = BalgramConfigStore.setString(KEY_STT_LOCAL_MODEL_PATH, path.trim())

    @JvmStatic
    fun getSttLocalModelName(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_STT_LOCAL_MODEL_NAME, "").trim() else ""

    @JvmStatic
    fun setSttLocalModelName(name: String) = BalgramConfigStore.setString(KEY_STT_LOCAL_MODEL_NAME, name.trim())

    @JvmStatic
    fun isTtsEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TTS_ENABLED, false) else false

    @JvmStatic
    fun setTtsEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TTS_ENABLED, value)

    @JvmStatic
    fun getTtsVoiceName(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TTS_VOICE_NAME, "").trim() else ""

    @JvmStatic
    fun setTtsVoiceName(name: String) = BalgramConfigStore.setString(KEY_TTS_VOICE_NAME, name.trim())

    @JvmStatic
    fun getTtsSpeechRatePercent(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_TTS_SPEECH_RATE_PERCENT, DEFAULT_TTS_RATE_PERCENT).coerceIn(50, 200) else DEFAULT_TTS_RATE_PERCENT

    @JvmStatic
    fun setTtsSpeechRatePercent(percent: Int) = BalgramConfigStore.setInt(KEY_TTS_SPEECH_RATE_PERCENT, percent.coerceIn(50, 200))

    @JvmStatic
    fun getTtsSpeechRate(): Float = getTtsSpeechRatePercent() / 100f

    @JvmStatic
    fun getTtsPitchPercent(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_TTS_PITCH_PERCENT, DEFAULT_TTS_PITCH_PERCENT).coerceIn(50, 150) else DEFAULT_TTS_PITCH_PERCENT

    @JvmStatic
    fun setTtsPitchPercent(percent: Int) = BalgramConfigStore.setInt(KEY_TTS_PITCH_PERCENT, percent.coerceIn(50, 150))

    @JvmStatic
    fun getTtsPitch(): Float = getTtsPitchPercent() / 100f


    // --- Typed Stage 6: Analytics & Crashlogs ---
    @JvmStatic
    fun isAnalyticsEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_ANALYTICS_ENABLED, false) else false

    @JvmStatic
    fun setAnalyticsEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_ANALYTICS_ENABLED, value)

    @JvmStatic
    fun isTelemetryConsentShown(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TELEMETRY_CONSENT_SHOWN, false) else false

    @JvmStatic
    fun setTelemetryConsentShown(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TELEMETRY_CONSENT_SHOWN, value)


    // --- Typed Stage 2: Ayu DB encryption & retention TTL ---
    @JvmStatic
    fun getAnalyticsInstallId(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_ANALYTICS_INSTALL_ID, "") else ""

    @JvmStatic
    fun setAnalyticsInstallId(value: String) = BalgramConfigStore.setString(KEY_ANALYTICS_INSTALL_ID, value.trim())

    @JvmStatic
    fun getAnalyticsLastAppStart(): Long =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getLong(KEY_ANALYTICS_LAST_APP_START, 0L) else 0L

    @JvmStatic
    fun setAnalyticsLastAppStart(timestampMs: Long) = BalgramConfigStore.setLong(KEY_ANALYTICS_LAST_APP_START, timestampMs)

    @JvmStatic
    fun getAnalyticsLastSentDate(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_ANALYTICS_LAST_SENT_DATE, "") else ""

    @JvmStatic
    fun setAnalyticsLastSentDate(utcDate: String) = BalgramConfigStore.setString(KEY_ANALYTICS_LAST_SENT_DATE, utcDate)

    @JvmStatic
    fun getAnalyticsLastAttemptMs(): Long =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getLong(KEY_ANALYTICS_LAST_ATTEMPT_MS, 0L) else 0L

    @JvmStatic
    fun setAnalyticsLastAttemptMs(timestampMs: Long) = BalgramConfigStore.setLong(KEY_ANALYTICS_LAST_ATTEMPT_MS, timestampMs)

    @JvmStatic
    fun getAnalyticsLastError(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_ANALYTICS_LAST_ERROR, "") else ""

    @JvmStatic
    fun setAnalyticsLastError(error: String) = BalgramConfigStore.setString(KEY_ANALYTICS_LAST_ERROR, error)

    @JvmStatic
    fun getAnalyticsLastSource(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_ANALYTICS_LAST_SOURCE, "") else ""

    @JvmStatic
    fun setAnalyticsLastSource(source: String) = BalgramConfigStore.setString(KEY_ANALYTICS_LAST_SOURCE, source)


    // --- Round video front-camera screen flash ---
    @JvmStatic
    fun getAnalyticsLastStatus(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_ANALYTICS_LAST_STATUS, "") else ""

    @JvmStatic
    fun setAnalyticsLastStatus(status: String) = BalgramConfigStore.setString(KEY_ANALYTICS_LAST_STATUS, status)

    @JvmStatic
    fun isCrashUploadEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CRASH_UPLOAD_ENABLED, false) else false

    @JvmStatic
    fun setCrashUploadEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CRASH_UPLOAD_ENABLED, value)

    @JvmStatic
    fun getCrashLastSentFile(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_CRASH_LAST_SENT_FILE, "") else ""

    @JvmStatic
    fun setCrashLastSentFile(fileName: String) = BalgramConfigStore.setString(KEY_CRASH_LAST_SENT_FILE, fileName.trim())

}
