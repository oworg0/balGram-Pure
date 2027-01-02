package com.balgram.pure.config

/**
 * General settings, Smart input & calc highlights, Independent ad hiding, and legacy
 * Local Premium/Business no-op stubs for safe backup import compatibility.
 *
 * Part of the Stage 4 BalgramConfig decomposition; all call sites may continue using
 * [BalgramConfig] as the backward-compatible facade.
 */
object BalgramGeneralConfig {
    // --- Stage 4: General Settings keys ---
    // Translation
    const val KEY_SHOW_TRANSLATE_BUTTON = "pure_show_translate_button"

    const val KEY_TRANSLATE_ENTIRE_CHATS = "pure_translate_entire_chats"

    const val KEY_TRANSLATE_PROVIDER = "pure_translate_provider"

    const val KEY_TRANSLATE_TARGET_LANG = "pure_translate_target_lang"

    const val KEY_TRANSLATE_DO_NOT_TRANSLATE = "pure_translate_do_not_translate"

    const val KEY_TRANSLATE_KEEP_FORMATTING = "pure_translate_keep_formatting"


    // --- Smart input & message highlights ---
    const val KEY_SMART_INPUT_ENABLED = "pure_smart_input_enabled"

    const val KEY_SMART_HIGHLIGHT_ENABLED = "pure_smart_highlight_enabled"

    const val KEY_CALC_MATH_ENABLED = "pure_calc_math_enabled"

    const val KEY_CALC_CURRENCY_ENABLED = "pure_calc_currency_enabled"

    const val KEY_CALC_UNITS_ENABLED = "pure_calc_units_enabled"

    const val KEY_CALC_TIMEZONE_ENABLED = "pure_calc_timezone_enabled"

    const val KEY_CALC_GROUP_THOUSANDS = "pure_calc_group_thousands"

    const val KEY_CALC_DECIMAL_FORMAT = "pure_calc_decimal_format"

    const val KEY_CALC_ANGLE_UNIT = "pure_calc_angle_unit"

    const val KEY_CALC_DEFAULT_CURRENCY = "pure_calc_default_currency"

    const val KEY_CALC_UNIT_SYSTEM = "pure_calc_unit_system"

    const val CALC_DECIMAL_AUTO = 0

    const val CALC_DECIMAL_DOT = 1

    const val CALC_DECIMAL_COMMA = 2

    const val CALC_ANGLE_DEGREES = 0

    const val CALC_ANGLE_RADIANS = 1

    const val CALC_UNITS_AUTO = 0

    const val CALC_UNITS_METRIC = 1

    const val CALC_UNITS_IMPERIAL = 2

    // General tweaks
    const val KEY_DISABLE_NUMBER_ROUNDING = "pure_disable_number_rounding"

    const val KEY_FORMAT_TIME_WITH_SECONDS = "pure_format_time_with_seconds"

    const val KEY_IN_APP_VIBRATION = "pure_in_app_vibration"

    const val KEY_DISABLE_NOTIFICATION_DELAY = "pure_disable_notification_delay"

    const val KEY_ZALGO_FILTER = "pure_zalgo_filter"

    // Speed boost & storage
    const val KEY_DOWNLOAD_SPEED_BOOST = "pure_download_speed_boost"

    const val KEY_UPLOAD_SPEED_BOOST = "pure_upload_speed_boost"

    const val KEY_SAVE_FOLDER_NAME = "pure_save_folder_name"

    // Profile
    const val KEY_RELATIVE_ONLINE_TIME = "pure_relative_online_time"

    const val KEY_DEFAULT_PROFILE_TAB = "pure_default_profile_tab"

    const val KEY_SHOW_ID_AND_DC = "pure_show_id_and_dc"

    // Archive
    const val KEY_HIDE_ARCHIVE = "pure_hide_archive"

    const val KEY_OPEN_ARCHIVE_ON_PULL = "pure_open_archive_on_pull"

    const val KEY_DISABLE_UNARCHIVE_SWIPE = "pure_disable_unarchive_swipe"

    // Confirm actions
    const val KEY_CONFIRM_CALLS = "pure_confirm_calls"

    const val KEY_CONFIRM_SEND_STICKERS = "pure_confirm_send_stickers"

    const val KEY_CONFIRM_SEND_GIFS = "pure_confirm_send_gifs"

    const val KEY_CONFIRM_SEND_VOICE_VIDEO = "pure_confirm_send_voice_video"

    const val KEY_CONFIRM_OPEN_LINKS = "pure_confirm_open_links"


    // --- Independent Ad Hiding key ---
    const val KEY_HIDE_ADS = "pure_hide_ads"


    // --- Legacy Local Premium keys (kept strictly for safe backup import no-op) ---
    const val KEY_LOCAL_PREMIUM_ENABLED = "pure_local_premium_enabled"

    const val KEY_LOCAL_PREMIUM_HIDE_ADS = "pure_local_premium_hide_ads"

    const val KEY_LOCAL_PREMIUM_UNLOCK_ICONS = "pure_local_premium_unlock_icons"

    const val KEY_LOCAL_PREMIUM_EMOJI_STATUS = "pure_local_premium_emoji_status"

    const val KEY_LOCAL_PREMIUM_EMOJI = "pure_local_premium_emoji"

    const val KEY_LOCAL_PREMIUM_HIDE_PROMO = "pure_local_premium_hide_promo"

    const val KEY_LOCAL_PREMIUM_REMOVE_UI_LIMITS = "pure_local_premium_remove_ui_limits"

    const val KEY_LOCAL_PREMIUM_BADGE = "pure_local_premium_badge"

    const val KEY_LOCAL_PREMIUM_STATUS_DOC_ID = "pure_local_premium_status_doc_id"

    const val KEY_LOCAL_PREMIUM_NAME_COLOR_ID = "pure_local_premium_name_color_id"

    const val KEY_LOCAL_PREMIUM_NAME_EMOJI_ID = "pure_local_premium_name_emoji_id"

    const val KEY_LOCAL_PREMIUM_PROFILE_COLOR_ID = "pure_local_premium_profile_color_id"

    const val KEY_LOCAL_PREMIUM_PROFILE_EMOJI_ID = "pure_local_premium_profile_emoji_id"


    // --- Local Telegram Business keys ---
    const val KEY_LOCAL_BUSINESS_ENABLED = "pure_local_business_enabled"

    const val KEY_LOCAL_BUSINESS_DATA_JSON = "pure_local_business_data_json"

    const val KEY_LOCAL_BUSINESS_STATE_JSON = "pure_local_business_state_json"


    // --- Stage 5.1: AI Services keys ---
    const val ID_DC_OFF = 0

    const val ID_DC_TELEGRAM_API = 1

    const val ID_DC_BOT_API = 2

    const val DEFAULT_SWIPE_ENABLED = "reply,reaction,copy,forward"

    const val DEFAULT_SWIPE_DISABLED = "edit,save,repeat,delete,translate"


    // --- Typed Stage 4: General Settings getters/setters ---
    @JvmStatic
    fun isShowTranslateButton(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_SHOW_TRANSLATE_BUTTON, true) else true

    @JvmStatic
    fun setShowTranslateButton(value: Boolean) = BalgramConfigStore.setBoolean(KEY_SHOW_TRANSLATE_BUTTON, value)

    @JvmStatic
    fun isTranslateEntireChats(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TRANSLATE_ENTIRE_CHATS, false) else false

    @JvmStatic
    fun setTranslateEntireChats(value: Boolean) = BalgramConfigStore.setBoolean(KEY_TRANSLATE_ENTIRE_CHATS, value)

    @JvmStatic
    fun getTranslateProvider(): BalgramConfig.TranslateProvider {
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TRANSLATE_PROVIDER, BalgramConfig.TranslateProvider.TELEGRAM.key) else BalgramConfig.TranslateProvider.TELEGRAM.key
        return BalgramConfig.TranslateProvider.fromKey(raw)
    }

    @JvmStatic
    fun setTranslateProvider(provider: BalgramConfig.TranslateProvider) = BalgramConfigStore.setString(KEY_TRANSLATE_PROVIDER, provider.key)

    @JvmStatic
    fun getTranslateTargetLang(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_TRANSLATE_TARGET_LANG, "system").ifBlank { "system" } else "system"

    @JvmStatic
    fun setTranslateTargetLang(langCode: String) = BalgramConfigStore.setString(KEY_TRANSLATE_TARGET_LANG, langCode.ifBlank { "system" })

    @JvmStatic
    fun getTranslateDoNotTranslate(): Set<String> {
        if (!BalgramConfigStore.isInitialized()) return emptySet()
        val raw = BalgramConfigStore.getString(KEY_TRANSLATE_DO_NOT_TRANSLATE, "")
        if (raw.isBlank()) return emptySet()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    @JvmStatic
    fun setTranslateDoNotTranslate(langs: Set<String>) =
        BalgramConfigStore.setString(KEY_TRANSLATE_DO_NOT_TRANSLATE, langs.joinToString(","))

    @JvmStatic
    fun isTranslateKeepFormatting(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_TRANSLATE_KEEP_FORMATTING, true) else true

    @JvmStatic
    fun setTranslateKeepFormatting(value: Boolean) =
        BalgramConfigStore.setBoolean(KEY_TRANSLATE_KEEP_FORMATTING, value)

    @JvmStatic
    fun isSmartInputEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_SMART_INPUT_ENABLED, true) else true

    @JvmStatic
    fun setSmartInputEnabled(value: Boolean) =
        BalgramConfigStore.setBoolean(KEY_SMART_INPUT_ENABLED, value)

    @JvmStatic
    fun isSmartHighlightEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_SMART_HIGHLIGHT_ENABLED, true) else true

    @JvmStatic
    fun setSmartHighlightEnabled(value: Boolean) =
        BalgramConfigStore.setBoolean(KEY_SMART_HIGHLIGHT_ENABLED, value)

    @JvmStatic
    fun isCalcMathEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CALC_MATH_ENABLED, true) else true

    @JvmStatic
    fun setCalcMathEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CALC_MATH_ENABLED, value)

    @JvmStatic
    fun isCalcCurrencyEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CALC_CURRENCY_ENABLED, true) else true

    @JvmStatic
    fun setCalcCurrencyEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CALC_CURRENCY_ENABLED, value)

    @JvmStatic
    fun isCalcUnitsEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CALC_UNITS_ENABLED, true) else true

    @JvmStatic
    fun setCalcUnitsEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CALC_UNITS_ENABLED, value)

    @JvmStatic
    fun isCalcTimezoneEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CALC_TIMEZONE_ENABLED, true) else true

    @JvmStatic
    fun setCalcTimezoneEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CALC_TIMEZONE_ENABLED, value)

    @JvmStatic
    fun isCalcGroupThousands(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CALC_GROUP_THOUSANDS, true) else true

    @JvmStatic
    fun setCalcGroupThousands(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CALC_GROUP_THOUSANDS, value)

    @JvmStatic
    fun getCalcDecimalFormat(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_CALC_DECIMAL_FORMAT, CALC_DECIMAL_AUTO).coerceIn(0, 2) else CALC_DECIMAL_AUTO

    @JvmStatic
    fun setCalcDecimalFormat(mode: Int) = BalgramConfigStore.setInt(KEY_CALC_DECIMAL_FORMAT, mode.coerceIn(0, 2))

    @JvmStatic
    fun getCalcAngleUnit(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_CALC_ANGLE_UNIT, CALC_ANGLE_DEGREES).coerceIn(0, 1) else CALC_ANGLE_DEGREES

    @JvmStatic
    fun setCalcAngleUnit(mode: Int) = BalgramConfigStore.setInt(KEY_CALC_ANGLE_UNIT, mode.coerceIn(0, 1))

    @JvmStatic
    fun getCalcDefaultCurrency(): String =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_CALC_DEFAULT_CURRENCY, "auto").ifBlank { "auto" } else "auto"

    @JvmStatic
    fun setCalcDefaultCurrency(code: String) = BalgramConfigStore.setString(KEY_CALC_DEFAULT_CURRENCY, code.ifBlank { "auto" })

    @JvmStatic
    fun getCalcUnitSystem(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_CALC_UNIT_SYSTEM, CALC_UNITS_AUTO).coerceIn(0, 2) else CALC_UNITS_AUTO

    @JvmStatic
    fun setCalcUnitSystem(mode: Int) = BalgramConfigStore.setInt(KEY_CALC_UNIT_SYSTEM, mode.coerceIn(0, 2))

    @JvmStatic
    fun isDisableNumberRounding(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_DISABLE_NUMBER_ROUNDING, false) else false

    @JvmStatic
    fun setDisableNumberRounding(value: Boolean) = BalgramConfigStore.setBoolean(KEY_DISABLE_NUMBER_ROUNDING, value)

    @JvmStatic
    fun isFormatTimeWithSeconds(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_FORMAT_TIME_WITH_SECONDS, false) else false

    @JvmStatic
    fun setFormatTimeWithSeconds(value: Boolean) = BalgramConfigStore.setBoolean(KEY_FORMAT_TIME_WITH_SECONDS, value)

    @JvmStatic
    fun isInAppVibrationEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_IN_APP_VIBRATION, true) else true

    @JvmStatic
    fun setInAppVibrationEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_IN_APP_VIBRATION, value)

    @JvmStatic
    fun isDisableNotificationDelay(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_DISABLE_NOTIFICATION_DELAY, false) else false

    @JvmStatic
    fun setDisableNotificationDelay(value: Boolean) = BalgramConfigStore.setBoolean(KEY_DISABLE_NOTIFICATION_DELAY, value)

    @JvmStatic
    fun isZalgoFilterEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_ZALGO_FILTER, false) else false

    @JvmStatic
    fun setZalgoFilterEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_ZALGO_FILTER, value)

    @JvmStatic
    fun getDownloadSpeedBoost(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_DOWNLOAD_SPEED_BOOST, BalgramMediaConfig.SPEED_BOOST_OFF).coerceIn(0, 2) else BalgramMediaConfig.SPEED_BOOST_OFF

    @JvmStatic
    fun setDownloadSpeedBoost(level: Int) = BalgramConfigStore.setInt(KEY_DOWNLOAD_SPEED_BOOST, level.coerceIn(0, 2))

    @JvmStatic
    fun isUploadSpeedBoost(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_UPLOAD_SPEED_BOOST, false) else false

    @JvmStatic
    fun setUploadSpeedBoost(value: Boolean) = BalgramConfigStore.setBoolean(KEY_UPLOAD_SPEED_BOOST, value)

    @JvmStatic
    fun getSaveFolderName(): String {
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getString(KEY_SAVE_FOLDER_NAME, BalgramMediaConfig.DEFAULT_SAVE_FOLDER_NAME).trim() else BalgramMediaConfig.DEFAULT_SAVE_FOLDER_NAME
        return raw.ifEmpty { BalgramMediaConfig.DEFAULT_SAVE_FOLDER_NAME }
    }

    @JvmStatic
    fun setSaveFolderName(name: String) {
        val sanitized = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "").ifEmpty { BalgramMediaConfig.DEFAULT_SAVE_FOLDER_NAME }
        BalgramConfigStore.setString(KEY_SAVE_FOLDER_NAME, sanitized)
    }

    @JvmStatic
    fun isRelativeOnlineTime(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_RELATIVE_ONLINE_TIME, false) else false

    @JvmStatic
    fun setRelativeOnlineTime(value: Boolean) = BalgramConfigStore.setBoolean(KEY_RELATIVE_ONLINE_TIME, value)

    @JvmStatic
    fun getDefaultProfileTab(): BalgramConfig.ProfileTab {
        val idx = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_DEFAULT_PROFILE_TAB, 0) else 0
        return BalgramConfig.ProfileTab.fromIndex(idx)
    }

    @JvmStatic
    fun setDefaultProfileTab(tab: BalgramConfig.ProfileTab) = BalgramConfigStore.setInt(KEY_DEFAULT_PROFILE_TAB, tab.index)

    @JvmStatic
    fun getShowIdAndDcMode(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_SHOW_ID_AND_DC, ID_DC_OFF).coerceIn(0, 2) else ID_DC_OFF

    @JvmStatic
    fun setShowIdAndDcMode(mode: Int) = BalgramConfigStore.setInt(KEY_SHOW_ID_AND_DC, mode.coerceIn(0, 2))

    @JvmStatic
    fun isHideArchive(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_HIDE_ARCHIVE, false) else false

    @JvmStatic
    fun setHideArchive(value: Boolean) = BalgramConfigStore.setBoolean(KEY_HIDE_ARCHIVE, value)

    @JvmStatic
    fun isOpenArchiveOnPull(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_OPEN_ARCHIVE_ON_PULL, true) else true

    @JvmStatic
    fun setOpenArchiveOnPull(value: Boolean) = BalgramConfigStore.setBoolean(KEY_OPEN_ARCHIVE_ON_PULL, value)

    @JvmStatic
    fun isDisableUnarchiveSwipe(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_DISABLE_UNARCHIVE_SWIPE, false) else false

    @JvmStatic
    fun setDisableUnarchiveSwipe(value: Boolean) = BalgramConfigStore.setBoolean(KEY_DISABLE_UNARCHIVE_SWIPE, value)

    // Confirm actions
    @JvmStatic
    fun isConfirmCalls(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CONFIRM_CALLS, false) else false

    @JvmStatic
    fun setConfirmCalls(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CONFIRM_CALLS, value)

    @JvmStatic
    fun isConfirmSendStickers(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CONFIRM_SEND_STICKERS, false) else false

    @JvmStatic
    fun setConfirmSendStickers(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CONFIRM_SEND_STICKERS, value)

    @JvmStatic
    fun isConfirmSendGifs(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CONFIRM_SEND_GIFS, false) else false

    @JvmStatic
    fun setConfirmSendGifs(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CONFIRM_SEND_GIFS, value)

    @JvmStatic
    fun isConfirmSendVoiceVideo(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CONFIRM_SEND_VOICE_VIDEO, false) else false

    @JvmStatic
    fun setConfirmSendVoiceVideo(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CONFIRM_SEND_VOICE_VIDEO, value)

    @JvmStatic
    fun isConfirmOpenLinks(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_CONFIRM_OPEN_LINKS, false) else false

    @JvmStatic
    fun setConfirmOpenLinks(value: Boolean) = BalgramConfigStore.setBoolean(KEY_CONFIRM_OPEN_LINKS, value)


    // --- Independent Ad Hiding ---
    @JvmStatic
    fun isHideAdsEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) {
            when {
                BalgramConfigStore.contains(KEY_HIDE_ADS) -> BalgramConfigStore.getBoolean(KEY_HIDE_ADS, false)
                BalgramConfigStore.contains(KEY_LOCAL_PREMIUM_HIDE_ADS) -> BalgramConfigStore.getBoolean(KEY_LOCAL_PREMIUM_HIDE_ADS, false)
                else -> false
            }
        } else {
            false
        }

    @JvmStatic
    fun setHideAdsEnabled(value: Boolean) {
        BalgramConfigStore.setBoolean(KEY_HIDE_ADS, value)
    }


    // --- Legacy Local Premium (removed — safe no-ops for backward compatibility) ---
    @JvmStatic
    fun isLocalPremiumEnabled(): Boolean = false

    @JvmStatic
    fun setLocalPremiumEnabled(value: Boolean) {
        // Removed: no-op to preserve backward compatibility with legacy callers/backups.
    }

    @JvmStatic
    fun isLocalPremiumHideAds(): Boolean = isHideAdsEnabled()

    @JvmStatic
    fun setLocalPremiumHideAds(value: Boolean) = setHideAdsEnabled(value)

    @JvmStatic
    fun isLocalPremiumUnlockIcons(): Boolean = true

    @JvmStatic
    fun setLocalPremiumUnlockIcons(value: Boolean) { }

    @JvmStatic
    fun isLocalPremiumEmojiStatus(): Boolean = false

    @JvmStatic
    fun setLocalPremiumEmojiStatus(value: Boolean) { }

    @JvmStatic
    fun isLocalPremiumEmoji(): Boolean = false

    @JvmStatic
    fun setLocalPremiumEmoji(value: Boolean) { }

    @JvmStatic
    fun isLocalPremiumHidePromo(): Boolean = false

    @JvmStatic
    fun setLocalPremiumHidePromo(value: Boolean) { }

    @JvmStatic
    fun isLocalPremiumRemoveUiLimits(): Boolean = false

    @JvmStatic
    fun setLocalPremiumRemoveUiLimits(value: Boolean) { }

    @JvmStatic
    fun isLocalPremiumBadge(): Boolean = false

    @JvmStatic
    fun setLocalPremiumBadge(value: Boolean) { }

    @JvmStatic
    fun getLocalPremiumStatusDocId(): Long = 0L

    @JvmStatic
    fun setLocalPremiumStatusDocId(docId: Long) { }

    @JvmStatic
    fun getLocalPremiumNameColorId(): Int = -1

    @JvmStatic
    fun setLocalPremiumNameColorId(colorId: Int) { }

    @JvmStatic
    fun getLocalPremiumNameEmojiId(): Long = 0L

    @JvmStatic
    fun setLocalPremiumNameEmojiId(emojiId: Long) { }

    @JvmStatic
    fun getLocalPremiumProfileColorId(): Int = -1

    @JvmStatic
    fun setLocalPremiumProfileColorId(colorId: Int) { }

    @JvmStatic
    fun getLocalPremiumProfileEmojiId(): Long = 0L

    @JvmStatic
    fun setLocalPremiumProfileEmojiId(emojiId: Long) { }


    // --- Legacy Local Telegram Business (removed — safe no-ops) ---
    @JvmStatic
    fun isLocalBusinessEnabled(): Boolean = false

    @JvmStatic
    fun setLocalBusinessEnabled(value: Boolean) { }

    @JvmStatic
    fun getLocalBusinessDataJson(): String = ""

    @JvmStatic
    fun setLocalBusinessDataJson(json: String) { }

    @JvmStatic
    fun getLocalBusinessStateJson(): String = ""

    @JvmStatic
    fun setLocalBusinessStateJson(json: String) { }

}
