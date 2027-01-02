package com.balgram.pure.config

import android.content.Context
import android.content.SharedPreferences
import com.balgram.pure.relay.DeviceSecureStorage
import org.json.JSONArray
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Modular configuration store for balGram Pure.
 * Backed by SharedPreferences "balgram_pure_config", completely isolated from stock Telegram settings.
 */
object BalgramConfig {
    const val PREFS_NAME = "balgram_pure_config"

    // --- TgWsProxy keys ---
    const val KEY_TGWS_ENABLED = "tgws_enabled"
    const val KEY_TGWS_AUTO_START = "tgws_auto_start"
    const val KEY_TGWS_LOCAL_IP = "tgws_local_ip"
    const val KEY_TGWS_LOCAL_PORT = "tgws_local_port"
    const val KEY_TGWS_POOL_SIZE = "tgws_pool_size"

    const val KEY_TGWS_WIFI_ROUTE = "tgws_wifi_route"
    const val KEY_TGWS_MOBILE_ROUTE = "tgws_mobile_route"
    const val KEY_TGWS_FALLBACK_ROUTE = "tgws_fallback_route"
    const val KEY_TGWS_TCP_FALLBACK = "tgws_tcp_fallback"

    const val KEY_TGWS_CLOUDFLARE_ENABLED = "tgws_cloudflare_enabled"
    const val KEY_TGWS_CLOUDFLARE_DOMAINS = "tgws_cloudflare_domains"
    const val KEY_TGWS_CF_WORKER_URL = "tgws_cf_worker_url"
    const val KEY_TGWS_CF_WORKER_PATH = "tgws_cf_worker_path"
    const val KEY_TGWS_CF_WORKER_SECRET = "tgws_cf_worker_secret"

    const val KEY_TGWS_DISABLE_ON_VPN = "tgws_disable_on_vpn"
    const val KEY_TGWS_DISABLE_ON_WIFI = "tgws_disable_on_wifi"
    const val KEY_TGWS_DISABLE_ON_MOBILE = "tgws_disable_on_mobile"
    const val KEY_TGWS_RESTORE_ON_NET_CHANGE = "tgws_restore_on_net_change"

    const val KEY_TGWS_LOGGING_ENABLED = "tgws_logging_enabled"
    const val KEY_TGWS_MAX_LOG_ENTRIES = "tgws_max_log_entries"

    // --- Autonomous WebSocket proxy keys ---
    const val KEY_WSPROXY_ENABLED = "wsproxy_enabled"
    const val KEY_WSPROXY_MODE = "wsproxy_mode"
    const val KEY_WSPROXY_CUSTOM_URL = "wsproxy_custom_url"
    const val WSPROXY_MODE_AUTO = "AUTO"
    const val WSPROXY_MODE_CUSTOM = "CUSTOM"

    // --- Defaults ---
    const val DEFAULT_LOCAL_IP = "127.0.0.1"
    const val DEFAULT_LOCAL_PORT = 10808
    const val DEFAULT_POOL_SIZE = 4
    const val DEFAULT_ROUTE_WIFI = "CLOUDFLARE"
    const val DEFAULT_ROUTE_MOBILE = "CLOUDFLARE"
    const val DEFAULT_ROUTE_FALLBACK = "DIRECT_WSS"
    const val DEFAULT_MAX_LOG_ENTRIES = 500

    // --- Auto-disable bitmask flags (compatible with regram-ref ProxyDisableCondition) ---
    const val DISABLE_FLAG_VPN = 1
    const val DISABLE_FLAG_MOBILE = 2
    const val DISABLE_FLAG_WIFI = 4

    // --- Privacy & History master switch ---
    const val KEY_PRIVACY_ENGINE_ENABLED = "privacy_engine_enabled"
    const val KEY_PRIVACY_SUBSYSTEM_DISABLED = "privacy_subsystem_disabled"

    // --- Ghost & History keys ---
    // Ghost mode
    const val KEY_AYU_GHOST_ENABLED = "ayu_ghost_enabled"
    const val KEY_AYU_GHOST_DONT_READ_MESSAGES = "ayu_ghost_dont_read_messages"
    const val KEY_AYU_GHOST_DONT_SEND_TYPING = "ayu_ghost_dont_send_typing"
    const val KEY_AYU_GHOST_DONT_SEND_ONLINE = "ayu_ghost_dont_send_online"
    const val KEY_AYU_GHOST_DONT_READ_STORIES = "ayu_ghost_dont_read_stories"
    const val KEY_AYU_GHOST_ASK_BEFORE_STORY = "ayu_ghost_ask_before_story"
    const val KEY_AYU_GHOST_MARK_READ_ON_INTERACT = "ayu_ghost_mark_read_on_interact"
    const val KEY_AYU_GHOST_SEND_SILENT = "ayu_ghost_send_silent"
    const val KEY_AYU_GHOST_SEND_SILENT_MODE = "ayu_ghost_send_silent_mode"
    const val KEY_AYU_GHOST_SEND_SCHEDULED = "ayu_ghost_send_scheduled"
    const val KEY_AYU_GHOST_AUTO_OFFLINE = "ayu_ghost_auto_offline"
    const val KEY_AYU_GHOST_LOCKED_MASK = "ayu_ghost_locked_mask"
    const val KEY_AYU_MEDIA_CACHE_LIMIT_MB = "ayu_media_cache_limit_mb"

    const val SILENT_MODE_NEVER = 0
    const val SILENT_MODE_GHOST = 1
    const val SILENT_MODE_ALWAYS = 2

    // Message history
    const val KEY_AYU_SAVE_DELETED = "ayu_save_deleted"
    const val KEY_AYU_SAVE_DELETED_PRIVATE = "ayu_save_deleted_private"
    const val KEY_AYU_SAVE_DELETED_GROUPS = "ayu_save_deleted_groups"
    const val KEY_AYU_SAVE_DELETED_CHANNELS = "ayu_save_deleted_channels"
    const val KEY_AYU_SAVE_DELETED_BOT_MESSAGES = "ayu_save_deleted_bot_messages"
    const val KEY_AYU_SAVE_DELETED_BOT_CHATS = "ayu_save_deleted_bot_chats"
    const val KEY_AYU_DELETED_EXCLUDE_MODE = "ayu_deleted_exclude_mode"
    const val KEY_AYU_DELETED_EXCEPTIONS = "ayu_deleted_exceptions"
    const val KEY_AYU_SAVE_EDITED = "ayu_save_edited"
    const val KEY_AYU_SAVE_EDITED_PRIVATE = "ayu_save_edited_private"
    const val KEY_AYU_SAVE_EDITED_GROUPS = "ayu_save_edited_groups"
    const val KEY_AYU_SAVE_EDITED_CHANNELS = "ayu_save_edited_channels"
    const val KEY_AYU_SAVE_EDITED_BOT_MESSAGES = "ayu_save_edited_bot_messages"
    const val KEY_AYU_SAVE_EDITED_BOT_CHATS = "ayu_save_edited_bot_chats"
    const val KEY_AYU_EDITED_EXCLUDE_MODE = "ayu_edited_exclude_mode"
    const val KEY_AYU_EDITED_EXCEPTIONS = "ayu_edited_exceptions"
    const val KEY_AYU_SAVE_IN_ARCHIVED = "ayu_save_in_archived"

    // Media saving
    const val KEY_AYU_SAVE_MEDIA_PRIVATE = "ayu_save_media_private"
    const val KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS = "ayu_save_media_public_channels"
    const val KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS = "ayu_save_media_private_channels"
    const val KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS = "ayu_save_media_public_groups"
    const val KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS = "ayu_save_media_private_groups"

    // Deleted appearance
    const val KEY_AYU_REPLY_DELETED_AS_QUOTE = "ayu_reply_deleted_as_quote"
    const val KEY_AYU_DELETED_ALPHA = "ayu_deleted_alpha"
    const val KEY_AYU_DELETED_ICON_INSTEAD_OF_TEXT = "ayu_deleted_icon_instead_of_text"
    const val KEY_AYU_DELETED_MARK_STYLE = "ayu_deleted_mark_style"
    const val KEY_AYU_DELETED_MARK_COLOR = "ayu_deleted_mark_color"

    // Activity
    const val KEY_AYU_SAVE_LAST_SEEN = "ayu_save_last_seen"
    const val KEY_AYU_SAVE_READ_DATE = "ayu_save_read_date"

    // Protected chats
    const val KEY_AYU_BYPASS_NO_FORWARDS = "ayu_bypass_no_forwards"

    // Security
    const val KEY_AYU_HIDE_PHONE_NUMBER = "ayu_hide_phone_number"
    const val KEY_AYU_BOT_ACCOUNT = "ayu_bot_account"
    const val KEY_AYU_DB_ENCRYPTION_ENABLED = "ayu_db_encryption_enabled"
    const val KEY_AYU_RETENTION_DAYS = "ayu_retention_days"
    const val KEY_AYU_LAST_PRUNE_MS = "ayu_last_prune_ms"

    // Exception modes
    const val AYU_MODE_EXCLUDE = 0 // All except selected
    const val AYU_MODE_INCLUDE = 1 // Only selected

    const val DEFAULT_AYU_DELETED_ALPHA = 70 // percent (30..100)
    const val DEFAULT_AYU_DELETED_MARK_COLOR = 0xFFFF5252.toInt()
    const val DEFAULT_AYU_BOT_ACCOUNT = -1 // current active account
    const val DEFAULT_AYU_RETENTION_DAYS = 90 // 0 = unlimited

    // --- Local Pins keys ---
    const val KEY_LOCAL_PINS_ENABLED = "local_pins_enabled"
    const val KEY_LOCAL_PINS_BEFORE_SERVER = "local_pins_before_server"
    const val KEY_LOCAL_PINS_SHOW_ICON = "local_pins_show_icon"

    // --- Post/Message Filters keys ---
    const val KEY_FILTERS_ENABLED = "filters_enabled"
    const val KEY_FILTERS_ACTION = "filters_action"
    const val KEY_FILTERS_SCOPE = "filters_scope"
    const val KEY_FILTERS_HIDE_LINKS = "filters_hide_links"
    const val KEY_FILTERS_HIDE_FORWARDS = "filters_hide_forwards"
    const val KEY_FILTERS_RULES_JSON = "filters_rules_json"

    const val FILTERS_ACTION_HIDE = 0
    const val FILTERS_ACTION_COLLAPSE = 1

    const val FILTERS_SCOPE_CHANNELS = 0
    const val FILTERS_SCOPE_GROUPS = 1
    const val FILTERS_SCOPE_ALL = 2

    // --- GiD ScamBase keys ---
    const val KEY_GID_ENABLED = "gid_enabled"
    const val KEY_GID_CACHE_COUNT = "gid_cache_count"
    const val KEY_GID_LAST_UPDATED = "gid_last_updated"
    const val KEY_GID_SOURCE_URL = "gid_source_url"
    const val KEY_GID_AUTO_UPDATE = "gid_auto_update"
    const val KEY_GID_LAST_CHECK = "gid_last_check"
    const val KEY_GID_ETAG = "gid_etag"
    const val KEY_GID_LAST_STATUS = "gid_last_status"

    // --- Stage 3: Appearance & Fonts keys ---
    const val KEY_DESIGN_STYLE = "design_style"
    const val KEY_PURE_THEME_MODE = "pure_theme_mode"
    const val KEY_ACCENT_COLOR = "pure_accent_color"
    const val KEY_FONT_MODE = "pure_font_mode"
    const val KEY_CUSTOM_FONT_FAMILY = "pure_custom_font_family"
    const val KEY_CUSTOM_FONT_SCALE_PERCENT = "pure_custom_font_scale_percent" // 0 = Auto, 80..115 = manual %
    const val KEY_FALLBACK_FONT = "pure_fallback_font"
    const val FALLBACK_FONT_SYSTEM = "system"
    const val FALLBACK_FONT_BUILTIN = "builtin"
    const val KEY_UNIFIED_TG_SETTINGS_STYLE = "pure_unified_tg_settings_style"
    const val KEY_SETTINGS_ICON_STYLE = "pure_settings_icon_style"

    enum class SettingsIconStyle(val key: String, private val titleRu: String, private val titleEn: String) {
        STOCK("stock", "Стоковые цветные", "Stock colored"),
        MINIMAL_ACCENT("minimal_accent", "Минималистичные акцентные", "Minimal accent");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): SettingsIconStyle =
                values().firstOrNull { it.key == key } ?: MINIMAL_ACCENT
        }
    }

    const val FONT_MODE_BUILTIN = "builtin"
    const val FONT_MODE_SYSTEM = "system"
    const val FONT_MODE_CUSTOM = "custom"

    // --- Stage 3.2: Badges, Dividers, Input BG, Interface Tweaks, Animations & Performance ---
    const val KEY_MINIMAL_BADGES = "pure_minimal_badges"
    const val KEY_DIALOG_DIVIDER_STYLE = "pure_dialog_divider_style"
    const val KEY_PINNED_CHATS_SEPARATOR = "pure_pinned_chats_separator"

    const val KEY_INPUT_BG_STYLE = "pure_input_bg_style"
    const val KEY_INPUT_BG_ALPHA = "pure_input_bg_alpha"
    const val KEY_INPUT_BG_RADIUS = "pure_input_bg_radius"
    const val KEY_INPUT_BG_MEDIA_PATH = "pure_input_bg_media_path"
    const val KEY_INPUT_BG_MEDIA_IS_VIDEO = "pure_input_bg_media_is_video"
    const val KEY_INPUT_BG_DIM_PERCENT = "pure_input_bg_dim_percent"

    const val KEY_HIDE_STORIES_PANEL = "pure_hide_stories_panel"
    const val KEY_AVATAR_RADIUS_PERCENT = "pure_avatar_radius_percent"
    const val KEY_COMPACT_CHAT_LIST = "pure_compact_chat_list"
    const val KEY_HIDE_FAB_BUTTON = "pure_hide_fab_button"
    const val KEY_HIDE_MAIN_CAMERA_BUTTON = "pure_hide_main_camera_button"
    const val KEY_HIDE_ALL_CHATS_TAB = "pure_hide_all_chats_tab"
    const val KEY_HIDE_SETTINGS_PROMO_HELP = "pure_hide_settings_promo_help"
    const val KEY_HIDE_GIFT_BUTTON = "pure_hide_gift_button"
    const val KEY_HIDE_CHAT_CALL_BUTTON = "pure_hide_chat_call_button"
    const val KEY_ADD_QUICK_BALGRAM_BUTTON = "pure_add_quick_balgram_button"
    const val KEY_ADD_SCROLL_TO_FIRST_BUTTON = "pure_add_scroll_to_first_button"
    const val KEY_ADD_THEME_TOGGLE_BUTTON = "pure_add_theme_toggle_button"
    const val KEY_FAST_COPY_ID_IN_PROFILE = "pure_fast_copy_id_in_profile"
    const val KEY_DIALOGS_HEADER_TITLE = "pure_dialogs_header_title"

    // --- Interface Elements keys (Dock, Drawer, Dialogs Menu, AI, Premium, TG Settings) ---
    const val KEY_DOCK_SHOW_CONTACTS = "pure_dock_show_contacts"
    const val KEY_DOCK_SHOW_MUSIC = "pure_dock_show_music"
    const val KEY_DOCK_SHOW_SAVED = "pure_dock_show_saved"
    const val KEY_DOCK_SHOW_CALLS = "pure_dock_show_calls"
    const val KEY_DOCK_SHOW_SETTINGS = "pure_dock_show_settings"
    const val KEY_DOCK_SHOW_PURE = "pure_dock_show_pure"
    const val KEY_DOCK_SHOW_PROFILE = "pure_dock_show_profile"
    const val KEY_DOCK_ICON_ONLY = "pure_dock_icon_only"
    const val KEY_DOCK_COMPACT = "pure_dock_compact"
    const val KEY_MINIMAL_PILL_HIDE_DOCK_LABELS = "minimal_pill_hide_dock_labels"
    const val KEY_DOCK_KEEP_VISIBLE_ON_SCROLL = "pure_dock_keep_visible_on_scroll"
    const val KEY_DOCK_ORDER = "pure_dock_order"
    const val KEY_EMOJI_GRID_COLS = "pure_emoji_grid_cols"
    const val KEY_STICKERS_GRID_COLS = "pure_stickers_grid_cols"
    const val KEY_GIFS_GRID_COLS = "pure_gifs_grid_cols"
    const val KEY_DRAWER_ORDER = "pure_drawer_order"
    const val KEY_DIALOGS_MENU_ORDER = "pure_dialogs_menu_order"

    val DEFAULT_DOCK_ORDER: List<String> = listOf(
        "news", "chats", "contacts", "music", "saved", "calls", "settings", "pure", "profile"
    )
    val DEFAULT_DRAWER_ORDER: List<String> = listOf(
        "profile", "new_group", "contacts", "calls", "saved", "settings", "invite", "features", "balgram"
    )
    val DEFAULT_DIALOGS_MENU_ORDER: List<String> = listOf(
        "balgram", "theme", "proxy", "ghost", "saved", "read_all"
    )

    // --- No Referral keys ---
    const val KEY_NOREF_HIGHLIGHT_ENABLED = "pure_noref_highlight_enabled"
    const val KEY_NOREF_HIGHLIGHT_COLOR = "pure_noref_highlight_color"
    const val KEY_NOREF_ASK_ON_OPEN = "pure_noref_ask_on_open"
    const val KEY_NOREF_OPEN_BOT_WITHOUT_REF = "pure_noref_open_bot_without_ref"
    const val KEY_NOREF_ONLY_SELECTED_CHATS = "pure_noref_only_selected_chats"
    const val KEY_NOREF_CHAT_IDS = "pure_noref_chat_ids"
    const val DEFAULT_NOREF_HIGHLIGHT_COLOR = 0xFF22C58B.toInt()

    // --- Seasonal & Holiday decorations keys ---
    const val KEY_SEASONAL_DECORATIONS_ENABLED = "seasonal_decorations_enabled"
    const val KEY_SEASONAL_MODE = "seasonal_mode"
    const val KEY_SEASONAL_THEME = "seasonal_theme"
    const val KEY_SEASONAL_RESOLVED_THEME = "seasonal_resolved_theme"
    const val KEY_SEASONAL_LAST_SYNC_MS = "seasonal_last_sync_ms"

    // --- Global Icon Packs keys ---
    const val KEY_ICON_PACK_ID = "balgram_icon_pack_id"
    const val KEY_SEASONAL_ICONS_SYNC = "seasonal_icons_sync"
    const val DEFAULT_ICON_PACK_ID = "telegram"

    const val KEY_DRAWER_SHOW_PROFILE = "pure_drawer_show_profile"
    const val KEY_DRAWER_SHOW_NEW_GROUP = "pure_drawer_show_new_group"
    const val KEY_DRAWER_SHOW_CONTACTS = "pure_drawer_show_contacts"
    const val KEY_DRAWER_SHOW_CALLS = "pure_drawer_show_calls"
    const val KEY_DRAWER_SHOW_SAVED = "pure_drawer_show_saved"
    const val KEY_DRAWER_SHOW_SETTINGS = "pure_drawer_show_settings"
    const val KEY_DRAWER_SHOW_INVITE = "pure_drawer_show_invite"
    const val KEY_DRAWER_SHOW_FEATURES = "pure_drawer_show_features"
    const val KEY_DRAWER_SHOW_BALGRAM = "pure_drawer_show_balgram"
    const val KEY_DRAWER_SHOW_THEME_TOGGLE = "pure_drawer_show_theme_toggle"
    const val KEY_DRAWER_SHOW_ACCOUNT_SWITCH = "pure_drawer_show_account_switch"

    const val KEY_MENU_ADD_BALGRAM = "pure_menu_add_balgram"
    const val KEY_MENU_ADD_THEME_TOGGLE = "pure_menu_add_theme_toggle"
    const val KEY_MENU_ADD_PROXY_TOGGLE = "pure_menu_add_proxy_toggle"
    const val KEY_MENU_ADD_GHOST_TOGGLE = "pure_menu_add_ghost_toggle"
    const val KEY_MENU_ADD_SAVED = "pure_menu_add_saved"
    const val KEY_MENU_ADD_READ_ALL = "pure_menu_add_read_all"

    const val KEY_HIDE_EMPTY_GROUP_STICKERS = "pure_hide_empty_group_stickers"
    const val KEY_HIDE_SIMILAR_CHANNELS = "pure_hide_similar_channels"
    const val KEY_HIDE_SIMILAR_BOTS = "pure_hide_similar_bots"
    const val KEY_SHOW_GIFT_ID = "pure_show_gift_id"
    const val KEY_PILL_STACK_VERTICAL_SCROLL = "pure_pillstack_vertical_scroll"
    const val KEY_PILL_STACK_PLACEMENT = "pure_pillstack_placement"

    const val KEY_HIDE_AI_EDITOR = "pure_hide_ai_editor"
    const val KEY_HIDE_AI_SUMMARY = "pure_hide_ai_summary"
    const val KEY_HIDE_AI_IV_SUMMARY = "pure_hide_ai_iv_summary"

    const val KEY_HIDE_EMOJI_STATUS = "pure_hide_emoji_status"
    const val KEY_HIDE_ANIMATED_AVATARS = "pure_hide_animated_avatars"
    const val KEY_HIDE_STAR_REACTIONS = "pure_hide_star_reactions"
    const val KEY_HIDE_STICKER_EFFECTS = "pure_hide_sticker_effects"
    const val KEY_HIDE_BOOST_COUNTER = "pure_hide_boost_counter"

    const val KEY_HIDE_SETTINGS_PREMIUM = "pure_hide_settings_premium"
    const val KEY_HIDE_SETTINGS_STARS_WALLET = "pure_hide_settings_stars_wallet"
    const val KEY_HIDE_SETTINGS_BUSINESS = "pure_hide_settings_business"
    const val KEY_HIDE_SETTINGS_GIFT = "pure_hide_settings_gift"
    const val KEY_HIDE_SETTINGS_POWER = "pure_hide_settings_power"
    const val KEY_HIDE_SETTINGS_ASK_QUESTION = "pure_hide_settings_ask_question"
    const val KEY_HIDE_SETTINGS_FAQ = "pure_hide_settings_faq"
    const val KEY_HIDE_SETTINGS_PRIVACY_POLICY = "pure_hide_settings_privacy_policy"
    const val KEY_HIDE_SETTINGS_FEATURES = "pure_hide_settings_features"

    // --- Telegram Sub-Settings Hide keys ---
    const val KEY_HIDE_SUB_THEME_BANNERS = "pure_hide_sub_theme_banners"
    const val KEY_HIDE_SUB_THEME_DUPLICATES = "pure_hide_sub_theme_duplicates"
    const val KEY_HIDE_SUB_LANG_TRANSLATE = "pure_hide_sub_lang_translate"
    const val KEY_HIDE_SUB_PRIVACY_PROMO = "pure_hide_sub_privacy_promo"
    const val KEY_HIDE_SUB_DATA_PROXY = "pure_hide_sub_data_proxy"

    // --- Badges keys ---
    const val KEY_BADGES_REGISTRY_URL = "pure_badges_registry_url"
    const val KEY_BADGES_LAST_UPDATED = "pure_badges_last_updated"
    const val KEY_BADGES_LAST_CHECK = "pure_badges_last_check"
    const val KEY_BADGES_LAST_STATUS = "pure_badges_last_status"
    const val KEY_BADGES_PREVIEW_KEY = "pure_badges_preview_key"
    const val KEY_BADGE_PARTICLE_LOCAL_OVERRIDE = "pure_badge_particle_local_override"
    const val KEY_BETA_UPDATES_ENABLED = "pure_beta_updates_enabled"
    const val KEY_LAST_CLOUD_BACKUP_MS = "pure_last_cloud_backup_ms"
    const val KEY_LAST_CLOUD_BACKUP_SIZE = "pure_last_cloud_backup_size"

    const val KEY_ANIM_SCREEN_TRANSITIONS = "pure_anim_screen_transitions"
    const val KEY_ANIM_TRANSITION_TYPE = "pure_anim_transition_type"
    const val KEY_ANIM_MESSAGE_APPEAR = "pure_anim_message_appear"
    const val KEY_ANIM_AUTOPLAY_MEDIA = "pure_anim_autoplay_media"
    const val KEY_ANIM_UI_BLUR = "pure_anim_ui_blur"
    const val KEY_ANIM_SPRING_SCROLL = "pure_anim_spring_scroll"
    const val KEY_ANIM_SPRING_PHYSICS = "pure_anim_spring_physics"
    const val KEY_ANIM_SPEED_PERCENT = "pure_anim_speed_percent"

    const val KEY_EFFECT_DISABLE_MSG_REACTIONS = "pure_effect_disable_msg_reactions"
    const val KEY_EFFECT_DISABLE_PARTICLES = "pure_effect_disable_particles"
    const val KEY_EFFECT_DISABLE_ANIMATED_BG = "pure_effect_disable_animated_bg"
    const val KEY_EFFECT_DISABLE_PARALLAX = "pure_effect_disable_parallax"

    const val KEY_PERF_CLASS_OVERRIDE = "pure_perf_class_override"

    const val PERF_CLASS_AUTO = -1
    const val PERF_CLASS_LOW = 0
    const val PERF_CLASS_AVERAGE = 1
    const val PERF_CLASS_HIGH = 2

    const val DEFAULT_INPUT_BG_ALPHA = 82
    const val DEFAULT_INPUT_BG_RADIUS = 22
    const val DEFAULT_INPUT_BG_DIM_PERCENT = 35
    const val DEFAULT_AVATAR_RADIUS_PERCENT = 100
    const val DEFAULT_ANIM_SPEED_PERCENT = 100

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

    // --- Stage 4: Chats & Media Settings keys ---
    // Stickers
    const val KEY_STICKER_SIZE_DP = "pure_sticker_size_dp"
    const val KEY_STICKER_SHAPE = "pure_sticker_shape"
    const val KEY_STICKER_SHOW_TIME = "pure_sticker_show_time"
    const val KEY_UNLIMITED_RECENT_STICKERS = "pure_unlimited_recent_stickers"
    const val KEY_HIDE_REACTIONS = "pure_hide_reactions"

    // Gestures
    const val KEY_DOUBLE_TAP_INCOMING = "pure_double_tap_incoming"
    const val KEY_DOUBLE_TAP_OUTGOING = "pure_double_tap_outgoing"
    const val KEY_SWIPE_ACTION = "pure_swipe_action"
    const val KEY_SWIPE_LOOP = "pure_swipe_loop"
    const val KEY_SWIPE_REVERSE_SCROLL = "pure_swipe_reverse_scroll"
    const val KEY_SWIPE_ENABLED_ACTIONS = "pure_swipe_enabled_actions"
    const val KEY_SWIPE_DISABLED_ACTIONS = "pure_swipe_disabled_actions"

    // Message context menu
    const val KEY_MSG_MENU_STYLE = "pure_msg_menu_style"
    const val KEY_MSG_MENU_LIFT_MESSAGE = "pure_msg_menu_lift_message"
    const val KEY_MSG_MENU_GROUP_ACTIONS = "pure_msg_menu_group_actions"
    const val KEY_MSG_MENU_TTS = "pure_msg_menu_tts"
    const val KEY_MSG_MENU_STT = "pure_msg_menu_stt"
    const val KEY_MSG_MENU_AI = "pure_msg_menu_ai"
    const val KEY_MSG_MENU_TRANSLATE = "pure_msg_menu_translate"
    const val KEY_MSG_MENU_PIN = "pure_msg_menu_pin"
    const val KEY_MSG_MENU_COPY_LINK = "pure_msg_menu_copy_link"
    const val KEY_MSG_MENU_COPY_PHOTO = "pure_msg_menu_copy_photo"
    const val KEY_MSG_MENU_SAVE = "pure_msg_menu_save"
    const val KEY_MSG_MENU_REPEAT = "pure_msg_menu_repeat"
    const val KEY_MSG_MENU_CLEAR = "pure_msg_menu_clear"
    const val KEY_MSG_MENU_HISTORY = "pure_msg_menu_history"
    const val KEY_MSG_MENU_REPORT = "pure_msg_menu_report"
    const val KEY_MSG_MENU_DETAILS = "pure_msg_menu_details"

    // Messages
    const val KEY_UNLIMITED_SELECTION = "pure_unlimited_selection"
    const val KEY_REMOVE_MESSAGE_TAIL = "pure_remove_message_tail"
    const val KEY_EDITED_AS_ICON = "pure_edited_as_icon"
    const val KEY_SHOW_ONLINE_INDICATOR = "pure_show_online_indicator"
    const val KEY_SHOW_FORWARD_COUNT = "pure_show_forward_count"
    const val KEY_HIDE_SHARE_BUTTON = "pure_hide_share_button"
    const val KEY_POLL_RESULTS_BEFORE_VOTE = "pure_poll_results_before_vote"
    const val KEY_WIDE_CHANNEL_POSTS = "pure_wide_channel_posts"
    const val KEY_HIDE_KEYBOARD_ON_SCROLL = "pure_hide_keyboard_on_scroll"
    const val KEY_INTERACTIVE_KEYBOARD_SCROLL = "pure_interactive_keyboard_scroll"
    const val KEY_QUICK_ADMIN_ACTIONS = "pure_quick_admin_actions"
    const val KEY_HIDE_GREETING_STICKER = "pure_hide_greeting_sticker"
    const val KEY_COMMA_AFTER_MENTION = "pure_comma_after_mention"
    const val KEY_HIDE_SEND_AS_BUTTON = "pure_hide_send_as_button"

    // Camera, Photo & Video
    const val KEY_USE_CAMERAX = "pure_use_camerax"
    const val KEY_VIDEO_MSG_CAMERA = "pure_video_msg_camera"
    const val KEY_REMEMBER_LAST_CAMERA = "pure_remember_last_camera"
    const val KEY_SHOW_ZOOM_SLIDER = "pure_show_zoom_slider"
    const val KEY_STATIC_ZOOM = "pure_static_zoom"
    const val KEY_ALWAYS_SEND_HD = "pure_always_send_hd"
    const val KEY_HIDE_CAMERA_TILE = "pure_hide_camera_tile"
    const val KEY_DOUBLE_TAP_SEEK_SECONDS = "pure_double_tap_seek_seconds"
    const val KEY_PREFER_ORIGINAL_QUALITY = "pure_prefer_original_quality"
    const val KEY_PIP_ON_SWIPE = "pure_pip_on_swipe"
    const val KEY_UNMUTE_WITH_VOLUME = "pure_unmute_with_volume"
    const val KEY_VIDEO_AUTO_PAUSE = "pure_video_auto_pause"
    const val KEY_VIDEO_AUTO_PAUSE_CHAT = "pure_video_auto_pause_chat"
    const val KEY_VIDEO_AUTO_PAUSE_BACKGROUND = "pure_video_auto_pause_background"
    const val KEY_VIDEO_AUTO_PAUSE_PIP = "pure_video_auto_pause_pip"

    // --- Stage 4: Extra Appearance / Interface Tweaks keys ---
    const val KEY_UNIFIED_CORNER_RADIUS = "pure_unified_corner_radius"
    const val KEY_CENTER_TITLE = "pure_center_title"
    const val KEY_HIDE_SEARCH_BAR = "pure_hide_search_bar"
    const val KEY_MINI_SENDER_AVATARS = "pure_mini_sender_avatars"
    const val KEY_FOLDER_TITLES_STYLE = "pure_folder_titles_style"
    const val KEY_SHOW_FOLDER_COUNTERS = "pure_show_folder_counters"
    const val KEY_SECTION_CORNER_RADIUS_DP = "pure_section_corner_radius_dp"
    const val KEY_SYSTEM_EMOJI = "pure_system_emoji"
    const val KEY_PER_CHAT_THEMES = "pure_per_chat_themes"

    // --- Stage 4: Extra Privacy key ---
    const val KEY_HIDE_BOTS_IN_BLOCKED = "pure_hide_bots_in_blocked"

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

    // --- Microphone Noise Suppression & Round Video Screen Flash ---
    const val KEY_NOISE_SUPPRESSION_ENABLED = "pure_noise_suppression_enabled"
    const val KEY_NOISE_SUPPRESSION_LEVEL = "pure_noise_suppression_level"
    const val KEY_ROUND_VIDEO_FLASH_ENABLED = "pure_round_video_flash_enabled"
    const val KEY_ROUND_VIDEO_FLASH_COLOR = "pure_round_video_flash_color"
    const val KEY_ROUND_VIDEO_FLASH_USE_CUSTOM = "pure_round_video_flash_use_custom"
    const val KEY_ROUND_VIDEO_FLASH_CUSTOM_COLOR = "pure_round_video_flash_custom_color"
    const val KEY_DISMISSED_NOTICE_IDS = "pure_dismissed_notice_ids"

    enum class NoiseSuppressionLevel(
        val key: String,
        val strengthPercent: Int,
        private val titleRu: String,
        private val titleEn: String,
        private val subRu: String,
        private val subEn: String
    ) {
        LOW(
            "low", 25,
            "Слабое", "Low",
            "Мягкая фильтрация низкого гула, естественный голос", "Gentle rumble filter, natural voice"
        ),
        MEDIUM(
            "medium", 50,
            "Среднее", "Medium",
            "Сбалансированное подавление фонового шума", "Balanced background noise reduction"
        ),
        STRONG(
            "strong", 75,
            "Сильное", "Strong",
            "Заметно тише паузы и шум улицы/вентилятора", "Quieter pauses, reduces street/fan noise"
        ),
        MAX(
            "max", 100,
            "Максимальное", "Max",
            "Агрессивное подавление шума в шумной обстановке", "Aggressive suppression in loud environments"
        );

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): NoiseSuppressionLevel =
                values().firstOrNull { it.key == key } ?: MEDIUM
        }
    }

    enum class RoundVideoFlashColor(
        val key: String,
        private val titleRu: String,
        private val titleEn: String,
        val colorArgb: Int
    ) {
        WHITE("white", "Белый", "White", 0xFFFFFFFF.toInt()),
        WARM("warm", "Тёплый", "Warm", 0xFFFFB74D.toInt()),
        PINK("pink", "Розовый", "Pink", 0xFFFF4D9E.toInt()),
        BLUE("blue", "Голубой", "Blue", 0xFF29B6FF.toInt()),
        VIOLET("violet", "Фиолетовый", "Violet", 0xFFA259FF.toInt()),
        EMERALD("emerald", "Изумрудный", "Emerald", 0xFF1CE89B.toInt());

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): RoundVideoFlashColor =
                values().firstOrNull { it.key == key } ?: WHITE
        }
    }

    // --- Run B: Advanced Music Player keys ---
    const val KEY_PLAYER_ADAPTIVE_BG = "pure_player_adaptive_bg"
    const val KEY_PLAYER_QUICK_BAR = "pure_player_quick_bar"
    const val KEY_PLAYER_SAVE_LONG_POS = "pure_player_save_long_pos"
    const val KEY_PLAYER_LONG_POS_THRESHOLD_MIN = "pure_player_long_pos_threshold_min"
    const val KEY_PLAYER_RECAP_TRACKING = "pure_player_recap_tracking"
    const val KEY_DYNAMIC_MUSIC_PLAYER = "pure_dynamic_music_player"

    // --- Run B: Wallet Card Customization keys ---
    const val KEY_WALLET_CARD_CUSTOM_JSON = "pure_wallet_card_custom_json"

    // --- Local Telegram Business keys ---
    const val KEY_LOCAL_BUSINESS_ENABLED = "pure_local_business_enabled"
    const val KEY_LOCAL_BUSINESS_DATA_JSON = "pure_local_business_data_json"
    const val KEY_LOCAL_BUSINESS_STATE_JSON = "pure_local_business_state_json"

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

    enum class SttEngine(val key: String, private val titleRu: String, private val titleEn: String, private val subRu: String, private val subEn: String) {
        GROQ("groq", "Groq Whisper API", "Groq Whisper API", "Быстрая облачная расшифровка через Whisper", "Fast cloud transcription via Whisper"),
        LOCAL("local", "Локальный движок", "Local engine", "Системный распознаватель / локальная модель .bin", "System recognizer / local .bin model");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): SttEngine =
                values().firstOrNull { it.key == key } ?: GROQ
        }
    }

    enum class SttGroqModel(val id: String, val title: String) {
        TURBO("whisper-large-v3-turbo", "whisper-large-v3-turbo"),
        V3("whisper-large-v3", "whisper-large-v3");

        companion object {
            @JvmStatic
            fun fromId(id: String?): SttGroqModel =
                values().firstOrNull { it.id == id } ?: TURBO
        }
    }

    enum class SttLanguage(val code: String, private val titleRu: String, private val titleEn: String) {
        AUTO("auto", "Авто", "Auto"),
        RU("ru", "Русский", "Russian"),
        EN("en", "Английский", "English");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromCode(code: String?): SttLanguage =
                values().firstOrNull { it.code == code } ?: AUTO
        }
    }

    enum class ScreenTransitionType(val key: String, private val titleRu: String, private val titleEn: String, private val subRu: String, private val subEn: String) {
        STANDARD("standard", "Стандартный", "Standard", "Классический переход Telegram", "Classic Telegram transition"),
        IOS("ios", "iOS", "iOS", "Плавный сдвиг с параллаксом", "Smooth slide with parallax"),
        FADE("fade", "Растворение", "Fade", "Мягкое появление и затухание", "Soft fade in and out"),
        SCALE("scale", "Масштабирование", "Scale", "Плавное увеличение и растворение", "Smooth zoom and fade"),
        SLIDE_UP("slide_up", "Выезд снизу", "Slide up", "Подъём экрана снизу вверх", "Rises smoothly from the bottom"),
        NONE("none", "Без анимации", "None", "Мгновенная смена экранов", "Instant screen switch");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): ScreenTransitionType =
                values().firstOrNull { it.key == key } ?: STANDARD
        }
    }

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

    enum class AiProvider(val key: String, private val titleRu: String, private val titleEn: String) {
        OPENAI_COMPAT("openai_compat", "OpenAI-совместимый API", "OpenAI-compatible API"),
        GEMINI("gemini", "Google Gemini API", "Google Gemini API");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): AiProvider =
                values().firstOrNull { it.key == key } ?: OPENAI_COMPAT
        }
    }

    enum class AiPreset(
        val key: String,
        private val titleRu: String,
        private val titleEn: String,
        val provider: AiProvider,
        val defaultBaseUrl: String,
        val defaultModel: String,
        val suggestedModels: List<String>
    ) {
        OPENAI(
            "openai", "OpenAI", "OpenAI", AiProvider.OPENAI_COMPAT,
            "https://api.openai.com/v1", "gpt-4o-mini",
            listOf("gpt-4o-mini", "gpt-4o", "gpt-4.1-mini", "gpt-4.1")
        ),
        GROQ(
            "groq", "Groq", "Groq", AiProvider.OPENAI_COMPAT,
            "https://api.groq.com/openai/v1", "llama-3.3-70b-versatile",
            listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "qwen/qwen3-32b")
        ),
        OPENROUTER(
            "openrouter", "OpenRouter", "OpenRouter", AiProvider.OPENAI_COMPAT,
            "https://openrouter.ai/api/v1", "openai/gpt-4o-mini",
            listOf("openai/gpt-4o-mini", "google/gemini-2.5-flash", "deepseek/deepseek-chat-v3-0324:free")
        ),
        DEEPSEEK(
            "deepseek", "DeepSeek", "DeepSeek", AiProvider.OPENAI_COMPAT,
            "https://api.deepseek.com/v1", "deepseek-chat",
            listOf("deepseek-chat", "deepseek-reasoner")
        ),
        OLLAMA(
            "ollama", "Ollama (локально)", "Ollama (local)", AiProvider.OPENAI_COMPAT,
            "http://127.0.0.1:11434/v1", "llama3.2",
            listOf("llama3.2", "qwen2.5:7b", "gemma3:4b")
        ),
        CUSTOM(
            "custom", "Свой URL", "Custom URL", AiProvider.OPENAI_COMPAT,
            "", "gpt-4o-mini",
            listOf("gpt-4o-mini", "gpt-4o")
        ),
        GEMINI(
            "gemini", "Google Gemini", "Google Gemini", AiProvider.GEMINI,
            "https://generativelanguage.googleapis.com/v1beta", "gemini-2.5-flash",
            listOf("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash")
        );

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): AiPreset =
                values().firstOrNull { it.key == key } ?: OPENAI
        }
    }

    // Stage 4 Constants & Defaults
    const val DEFAULT_SAVE_FOLDER_NAME = "balGram Pure"
    const val DEFAULT_STICKER_SIZE_DP = 160
    const val DEFAULT_DOUBLE_TAP_SEEK_SECONDS = 10
    const val DEFAULT_SECTION_CORNER_RADIUS_DP = 16

    const val SPEED_BOOST_OFF = 0
    const val SPEED_BOOST_FAST = 1
    const val SPEED_BOOST_ULTRA = 2

    const val ID_DC_OFF = 0
    const val ID_DC_TELEGRAM_API = 1
    const val ID_DC_BOT_API = 2

    const val STICKER_SHAPE_DEFAULT = 0
    const val STICKER_SHAPE_ROUNDED = 1
    const val STICKER_SHAPE_MESSAGE = 2

    const val FOLDER_TITLES_ICON_AND_TEXT = 0
    const val FOLDER_TITLES_TEXT_ONLY = 1
    const val FOLDER_TITLES_ICON_ONLY = 2

    enum class TranslateProvider(val key: String, private val titleRu: String, private val titleEn: String) {
        TELEGRAM("telegram", "Telegram", "Telegram"),
        GOOGLE("google", "Google", "Google"),
        YANDEX("yandex", "Яндекс", "Yandex"),
        DEEPL("deepl", "DeepL", "DeepL");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): TranslateProvider =
                values().firstOrNull { it.key == key } ?: TELEGRAM
        }
    }

    enum class ProfileTab(val index: Int, private val titleRu: String, private val titleEn: String) {
        MEDIA(0, "Медиа", "Media"),
        FILES(1, "Файлы", "Files"),
        VOICE(2, "Голосовые", "Voice"),
        LINKS(3, "Ссылки", "Links"),
        MUSIC(4, "Музыка", "Music"),
        GIFS(5, "GIF", "GIFs"),
        GIFTS(6, "Подарки", "Gifts");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromIndex(index: Int): ProfileTab =
                values().firstOrNull { it.index == index } ?: MEDIA
        }
    }

    enum class DeletedMarkStyle(val key: String, private val titleRu: String, private val titleEn: String) {
        TRASH("trash", "Корзина", "Trash"),
        CROSS("cross", "Крестик", "Cross"),
        GHOST("ghost", "Призрак", "Ghost"),
        EYE("eye", "Глаз", "Eye"),
        TEXT("text", "Текст «удалено»", "Text “deleted”"),
        NONE("none", "Без иконки", "No icon");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): DeletedMarkStyle =
                values().firstOrNull { it.key == key } ?: TEXT
        }
    }

    enum class MessageMenuStyle(val key: String, private val titleRu: String, private val titleEn: String) {
        GLASS("glass", "Стекло", "Glass"),
        CLASSIC("classic", "Обычный", "Default"),
        COMPACT("compact", "Компактный", "Compact");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): MessageMenuStyle =
                values().firstOrNull { it.key == key } ?: GLASS
        }
    }

    enum class DoubleTapAction(val key: String, private val titleRu: String, private val titleEn: String) {
        NONE("none", "Отключить", "Disabled"),
        REACTION("reaction", "Реакции", "Reaction"),
        REPLY("reply", "Ответить", "Reply"),
        COPY("copy", "Копировать", "Copy"),
        FORWARD("forward", "Переслать", "Forward"),
        SAVE("save", "Сохранить", "Save"),
        REPEAT("repeat", "Повторить", "Repeat"),
        DELETE("delete", "Удалить", "Delete"),
        TRANSLATE("translate", "Перевести", "Translate");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): DoubleTapAction =
                when (key) {
                    "edit" -> REPLY
                    else -> values().firstOrNull { it.key == key } ?: REACTION
                }
        }
    }

    enum class SwipeAction(val key: String, private val titleRu: String, private val titleEn: String) {
        REPLY("reply", "Ответить", "Reply"),
        REACTION("reaction", "Быстрая реакция", "Quick reaction"),
        COPY("copy", "Копировать", "Copy"),
        FORWARD("forward", "Переслать", "Forward"),
        EDIT("edit", "Изменить", "Edit"),
        SAVE("save", "Сохранить", "Save"),
        REPEAT("repeat", "Повторить", "Repeat"),
        DELETE("delete", "Удалить", "Delete"),
        TRANSLATE("translate", "Перевести", "Translate");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): SwipeAction =
                values().firstOrNull { it.key == key } ?: REPLY
        }
    }

    const val DEFAULT_SWIPE_ENABLED = "reply,reaction,copy,forward"
    const val DEFAULT_SWIPE_DISABLED = "edit,save,repeat,delete,translate"

    enum class VideoMsgCamera(val key: String, private val titleRu: String, private val titleEn: String) {
        FRONT("front", "Фронтальная", "Front"),
        BACK("back", "Основная", "Back"),
        REMEMBER("remember", "Последняя", "Remember last");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): VideoMsgCamera =
                values().firstOrNull { it.key == key } ?: FRONT
        }
    }

    enum class DialogDividerStyle(val key: String, private val titleRu: String, private val titleEn: String, private val subRu: String, private val subEn: String) {
        DEFAULT("default", "По умолчанию", "Default", "Как в выбранном режиме дизайна", "Follows active design style"),
        NONE("none", "Без разделителей", "None", "Чистый список без линий и зазоров", "Clean list without lines or gaps"),
        THIN_LINE("thin_line", "Тонкая линия", "Thin line", "Аккуратная линия между чатами", "Subtle hairline between chats"),
        SPACING("spacing", "Отступ между чатами", "Card spacing", "Карточки с мягким вертикальным отступом", "Cards with soft vertical gaps");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): DialogDividerStyle =
                values().firstOrNull { it.key == key } ?: DEFAULT
        }
    }

    enum class InputBgStyle(val key: String, private val titleRu: String, private val titleEn: String, private val subRu: String, private val subEn: String) {
        STOCK("stock", "Стоковый", "Stock", "Стандартный фон выбранного режима", "Default surface for active style"),
        FROSTED("frosted", "Полупрозрачный / матовый", "Frosted matte", "Мягкая матовая подложка под тему", "Soft matte backdrop matching theme"),
        CONTRAST("contrast", "Контрастный", "High contrast", "Плотная выделенная капсула ввода", "Solid accented input capsule"),
        TRANSPARENT("transparent", "Прозрачный", "Transparent", "Минимальная заметность поля ввода", "Minimal visible input backdrop"),
        CUSTOM_MEDIA("custom_media", "Своё фото или видео", "Custom photo or video", "Фото или зацикленное видео без звука", "Photo or muted looping video");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): InputBgStyle =
                values().firstOrNull { it.key == key } ?: STOCK
        }
    }

    enum class DialogsHeaderTitle(val key: String, private val titleRu: String, private val titleEn: String) {
        TELEGRAM("telegram", "Telegram", "Telegram"),
        ACCOUNT_NAME("account_name", "Имя аккаунта", "Account name"),
        BALGRAM_PURE("balgram_pure", "balGram Pure", "balGram Pure");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): DialogsHeaderTitle =
                values().firstOrNull { it.key == key } ?: TELEGRAM
        }
    }

    enum class DesignStyle(val key: String, val title: String, private val subRu: String, private val subEn: String) {
        CLASSIC("classic", "Classic", "Стоковый внешний вид Telegram", "Stock Telegram appearance"),
        OLD_CLASSIC("old_classic", "Old Classic", "Классическая геометрия, плотные строки и разделители", "Classic geometry, dense rows, and dividers"),
        MINIMAL_PILL("minimal_pill", "Minimal Pill", "Пилюли, матовые поверхности и мягкие отступы", "Pills, matte surfaces, and soft spacing");

        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): DesignStyle =
                values().firstOrNull { it.key == key } ?: CLASSIC
        }
    }

    enum class PureThemeMode(val key: String, private val titleRu: String, private val titleEn: String, private val subRu: String, private val subEn: String) {
        SYSTEM("system", "Системная", "System", "Текущая тема Telegram без подмены палитры", "Current Telegram theme without palette override"),
        BLACK("black", "Тёмная", "Black", "Глубокий чёрный фон и матовые тёмные поверхности", "Deep black background and matte dark surfaces"),
        WHITE("white", "Светлая", "White", "Светлый минималистичный интерфейс и чистый контраст", "Minimal light interface with crisp contrast"),
        EMERALD("emerald", "Изумрудная", "Emerald", "Изумрудная палитра (День и Ночь)", "Emerald palette (Day & Night)");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)
        val subtitle: String get() = com.balgram.pure.i18n.BalgramLocale.tr(subRu, subEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): PureThemeMode =
                values().firstOrNull { it.key == key } ?: SYSTEM
        }
    }

    enum class PillStackPlacement(val key: String, private val titleRu: String, private val titleEn: String) {
        SEARCH_BAR("search_bar", "В строке поиска", "In search bar"),
        HEADER("header", "В заголовке (справа)", "In header (right)");

        val title: String get() = com.balgram.pure.i18n.BalgramLocale.tr(titleRu, titleEn)

        companion object {
            @JvmStatic
            fun fromKey(key: String?): PillStackPlacement =
                entries.firstOrNull { it.key == key } ?: SEARCH_BAR
        }
    }

    const val DEFAULT_GID_URL = "https://raw.githubusercontent.com/oworg0/balgram-pure/scambase/scambase.json"

    fun interface Listener {
        fun onConfigChanged(key: String)
    }

    @Volatile
    private var prefs: SharedPreferences? = null

    @Volatile
    private var appContext: Context? = null

    private val listeners = CopyOnWriteArraySet<Listener>()

    @JvmStatic
    fun init(context: Context) {
        val ctx = context.applicationContext
        if (prefs == null) {
            synchronized(this) {
                if (prefs == null) {
                    appContext = ctx
                    prefs = ctx.getSharedPreferences(
                        PREFS_NAME,
                        Context.MODE_PRIVATE
                    )
                    migrateSecretsToSecureStorage(ctx)
                }
            }
        } else if (appContext == null) {
            appContext = ctx
            migrateSecretsToSecureStorage(ctx)
        }
    }

    /**
     * Migrates legacy plaintext AI/Groq API keys and Cloudflare Worker secret from
     * SharedPreferences (`balgram_pure_config`) into hardware-backed [DeviceSecureStorage].
     * Preserves all `BalgramConfig.KEY_*` names and removes plaintext entries only after
     * confirming secure persistence succeeded.
     *
     * TODO(needs-device-verify): Verify migration on real devices upgraded from 13.4.6.
     */
    private fun migrateSecretsToSecureStorage(ctx: Context) {
        try {
            val p = prefs ?: return
            val simpleSecretKeys = arrayOf(
                KEY_AI_API_KEY,
                KEY_STT_GROQ_API_KEY,
                KEY_TGWS_CF_WORKER_SECRET
            )
            val editor = p.edit()
            var dirty = false
            for (key in simpleSecretKeys) {
                if (!p.contains(key)) continue
                val legacy = p.getString(key, "")?.trim().orEmpty()
                if (legacy.isEmpty()) {
                    editor.remove(key)
                    dirty = true
                } else if (DeviceSecureStorage.putSecret(ctx, key, legacy)) {
                    editor.remove(key)
                    dirty = true
                }
            }
            val rawServices = p.getString(KEY_AI_SERVICES_JSON, "").orEmpty()
            if (rawServices.contains("\"api_key\"")) {
                val stripped = stripAndStoreAiServiceKeys(ctx, rawServices)
                if (stripped != null && stripped != rawServices) {
                    editor.putString(KEY_AI_SERVICES_JSON, stripped)
                    dirty = true
                }
            }
            if (dirty) {
                editor.apply()
            }
        } catch (_: Throwable) {
            // Never crash app startup if OEM KeyStore temporarily errors.
        }
    }

    private fun getSecretValue(key: String): String {
        if (!isInitialized()) return ""
        val ctx = appContext
        if (ctx != null) {
            val secure = DeviceSecureStorage.getSecret(ctx, key)
            if (secure.isNotEmpty()) return secure
        }
        // Fallback only if a legacy value could not yet be migrated (e.g. broken OEM KeyStore).
        return getString(key, "").trim()
    }

    private fun setSecretValue(key: String, value: String) {
        val clean = value.trim()
        val ctx = appContext
        if (ctx != null) {
            val savedSecure = if (clean.isEmpty()) {
                DeviceSecureStorage.removeSecret(ctx, key)
            } else {
                DeviceSecureStorage.putSecret(ctx, key, clean)
            }
            if (savedSecure) {
                if (isInitialized() && requirePrefs().contains(key)) {
                    requirePrefs().edit().remove(key).apply()
                }
                notifyChanged(key)
                return
            }
        }
        if (clean.isEmpty()) {
            remove(key)
        } else {
            setString(key, clean)
        }
    }

    private fun stripAndStoreAiServiceKeys(ctx: Context, rawJson: String): String? {
        if (rawJson.isBlank()) return rawJson
        return try {
            val arr = JSONArray(rawJson)
            val liveSecretKeys = HashSet<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                val secretKey = DeviceSecureStorage.SECRET_AI_SERVICE_KEY_PREFIX + id
                liveSecretKeys.add(secretKey)
                val apiKey = obj.optString("api_key", "").trim()
                if (apiKey.isNotEmpty()) {
                    if (DeviceSecureStorage.putSecret(ctx, secretKey, apiKey)) {
                        obj.put("api_key", "")
                    }
                }
            }
            // Remove vaulted keys belonging to deleted AI service profiles.
            for (existingKey in DeviceSecureStorage.getSecretKeysWithPrefix(ctx, DeviceSecureStorage.SECRET_AI_SERVICE_KEY_PREFIX)) {
                if (!liveSecretKeys.contains(existingKey)) {
                    DeviceSecureStorage.removeSecret(ctx, existingKey)
                }
            }
            arr.toString()
        } catch (_: Throwable) {
            null
        }
    }

    private fun hydrateAiServiceKeys(ctx: Context, rawJson: String): String {
        if (rawJson.isBlank()) return rawJson
        return try {
            val arr = JSONArray(rawJson)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                if (id.isEmpty()) continue
                val existing = obj.optString("api_key", "").trim()
                if (existing.isEmpty()) {
                    val vaulted = DeviceSecureStorage.getSecret(ctx, DeviceSecureStorage.SECRET_AI_SERVICE_KEY_PREFIX + id)
                    if (vaulted.isNotEmpty()) {
                        obj.put("api_key", vaulted)
                    }
                }
            }
            arr.toString()
        } catch (_: Throwable) {
            rawJson
        }
    }

    @JvmStatic
    fun ensureInitialized() {
        if (prefs == null) {
            try {
                val ctx = org.telegram.messenger.ApplicationLoader.applicationContext
                if (ctx != null) {
                    init(ctx)
                }
            } catch (_: Throwable) {
            }
        }
    }

    @JvmStatic
    fun isInitialized(): Boolean = prefs != null

    private fun requirePrefs(): SharedPreferences =
        checkNotNull(prefs) { "com.balgram.pure.config.BalgramConfig.init(context) must be called before use" }

    @JvmStatic
    fun addListener(listener: Listener) {
        listeners.add(listener)
    }

    @JvmStatic
    fun removeListener(listener: Listener) {
        listeners.remove(listener)
    }

    private fun notifyChanged(key: String) {
        for (listener in listeners) {
            listener.onConfigChanged(key)
        }
    }

    // --- Generic helpers ---
    @JvmStatic
    fun getBoolean(key: String, defaultValue: Boolean = false): Boolean =
        requirePrefs().getBoolean(key, defaultValue)

    @JvmStatic
    fun setBoolean(key: String, value: Boolean) {
        requirePrefs().edit().putBoolean(key, value).apply()
        notifyChanged(key)
    }

    @JvmStatic
    fun setBooleanCommit(key: String, value: Boolean) {
        requirePrefs().edit().putBoolean(key, value).commit()
        notifyChanged(key)
    }

    @JvmStatic
    fun getInt(key: String, defaultValue: Int = 0): Int =
        requirePrefs().getInt(key, defaultValue)

    @JvmStatic
    fun setInt(key: String, value: Int) {
        requirePrefs().edit().putInt(key, value).apply()
        notifyChanged(key)
    }

    @JvmStatic
    fun getLong(key: String, defaultValue: Long = 0L): Long =
        requirePrefs().getLong(key, defaultValue)

    @JvmStatic
    fun setLong(key: String, value: Long) {
        requirePrefs().edit().putLong(key, value).apply()
        notifyChanged(key)
    }

    @JvmStatic
    fun getString(key: String, defaultValue: String = ""): String =
        requirePrefs().getString(key, defaultValue) ?: defaultValue

    @JvmStatic
    fun setString(key: String, value: String?) {
        requirePrefs().edit().putString(key, value ?: "").apply()
        notifyChanged(key)
    }

    @JvmStatic
    fun setStringCommit(key: String, value: String?) {
        requirePrefs().edit().putString(key, value ?: "").commit()
        notifyChanged(key)
    }

    @JvmStatic
    fun remove(key: String) {
        requirePrefs().edit().remove(key).apply()
        notifyChanged(key)
    }

    @JvmStatic
    fun contains(key: String): Boolean = requirePrefs().contains(key)

    // --- Typed TgWsProxy getters/setters ---
    @JvmStatic
    fun isTgWsEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_ENABLED, false) else false

    @JvmStatic
    fun setTgWsEnabled(value: Boolean) = setBoolean(KEY_TGWS_ENABLED, value)

    @JvmStatic
    fun isTgWsAutoStart(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_AUTO_START, true) else true

    @JvmStatic
    fun setTgWsAutoStart(value: Boolean) = setBoolean(KEY_TGWS_AUTO_START, value)

    @JvmStatic
    fun getTgWsLocalIp(): String {
        val raw = if (isInitialized()) getString(KEY_TGWS_LOCAL_IP, DEFAULT_LOCAL_IP).trim() else DEFAULT_LOCAL_IP
        return if (raw.isEmpty()) DEFAULT_LOCAL_IP else raw
    }

    @JvmStatic
    fun setTgWsLocalIp(value: String) {
        val sanitized = value.trim().ifEmpty { DEFAULT_LOCAL_IP }
        setString(KEY_TGWS_LOCAL_IP, sanitized)
    }

    @JvmStatic
    fun getTgWsLocalPort(): Int {
        val port = if (isInitialized()) getInt(KEY_TGWS_LOCAL_PORT, DEFAULT_LOCAL_PORT) else DEFAULT_LOCAL_PORT
        return port.coerceIn(1024, 65535)
    }

    @JvmStatic
    fun setTgWsLocalPort(value: Int) {
        setInt(KEY_TGWS_LOCAL_PORT, value.coerceIn(1024, 65535))
    }

    @JvmStatic
    fun getTgWsPoolSize(): Int {
        val size = if (isInitialized()) getInt(KEY_TGWS_POOL_SIZE, DEFAULT_POOL_SIZE) else DEFAULT_POOL_SIZE
        return size.coerceIn(0, 8)
    }

    @JvmStatic
    fun setTgWsPoolSize(value: Int) {
        setInt(KEY_TGWS_POOL_SIZE, value.coerceIn(0, 8))
    }

    @JvmStatic
    fun getTgWsWifiRoute(): String =
        if (isInitialized()) getString(KEY_TGWS_WIFI_ROUTE, DEFAULT_ROUTE_WIFI) else DEFAULT_ROUTE_WIFI

    @JvmStatic
    fun setTgWsWifiRoute(value: String) = setString(KEY_TGWS_WIFI_ROUTE, value)

    @JvmStatic
    fun getTgWsMobileRoute(): String =
        if (isInitialized()) getString(KEY_TGWS_MOBILE_ROUTE, DEFAULT_ROUTE_MOBILE) else DEFAULT_ROUTE_MOBILE

    @JvmStatic
    fun setTgWsMobileRoute(value: String) = setString(KEY_TGWS_MOBILE_ROUTE, value)

    @JvmStatic
    fun getTgWsFallbackRoute(): String =
        if (isInitialized()) getString(KEY_TGWS_FALLBACK_ROUTE, DEFAULT_ROUTE_FALLBACK) else DEFAULT_ROUTE_FALLBACK

    @JvmStatic
    fun setTgWsFallbackRoute(value: String) = setString(KEY_TGWS_FALLBACK_ROUTE, value)

    @JvmStatic
    fun isTgWsTcpFallback(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_TCP_FALLBACK, false) else false

    @JvmStatic
    fun setTgWsTcpFallback(value: Boolean) = setBoolean(KEY_TGWS_TCP_FALLBACK, value)

    @JvmStatic
    fun isTgWsCloudflareEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_CLOUDFLARE_ENABLED, true) else true

    @JvmStatic
    fun setTgWsCloudflareEnabled(value: Boolean) = setBoolean(KEY_TGWS_CLOUDFLARE_ENABLED, value)

    @JvmStatic
    fun getTgWsCloudflareDomains(): String =
        if (isInitialized()) getString(KEY_TGWS_CLOUDFLARE_DOMAINS, "") else ""

    @JvmStatic
    fun setTgWsCloudflareDomains(value: String) = setString(KEY_TGWS_CLOUDFLARE_DOMAINS, value.trim())

    @JvmStatic
    fun getTgWsCfWorkerUrl(): String =
        if (isInitialized()) getString(KEY_TGWS_CF_WORKER_URL, "").trim() else ""

    @JvmStatic
    fun setTgWsCfWorkerUrl(value: String) = setString(KEY_TGWS_CF_WORKER_URL, value.trim())

    @JvmStatic
    fun getTgWsCfWorkerPath(): String =
        if (isInitialized()) getString(KEY_TGWS_CF_WORKER_PATH, "").trim() else ""

    @JvmStatic
    fun setTgWsCfWorkerPath(value: String) = setString(KEY_TGWS_CF_WORKER_PATH, value.trim())

    @JvmStatic
    fun getTgWsCfWorkerSecret(): String = getSecretValue(KEY_TGWS_CF_WORKER_SECRET)

    @JvmStatic
    fun setTgWsCfWorkerSecret(value: String) = setSecretValue(KEY_TGWS_CF_WORKER_SECRET, value)

    @JvmStatic
    fun isTgWsDisableOnVpn(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_DISABLE_ON_VPN, true) else true

    @JvmStatic
    fun setTgWsDisableOnVpn(value: Boolean) = setBoolean(KEY_TGWS_DISABLE_ON_VPN, value)

    @JvmStatic
    fun isTgWsDisableOnWifi(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_DISABLE_ON_WIFI, false) else false

    @JvmStatic
    fun setTgWsDisableOnWifi(value: Boolean) = setBoolean(KEY_TGWS_DISABLE_ON_WIFI, value)

    @JvmStatic
    fun isTgWsDisableOnMobile(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_DISABLE_ON_MOBILE, false) else false

    @JvmStatic
    fun setTgWsDisableOnMobile(value: Boolean) = setBoolean(KEY_TGWS_DISABLE_ON_MOBILE, value)

    @JvmStatic
    fun isTgWsRestoreOnNetChange(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_RESTORE_ON_NET_CHANGE, true) else true

    @JvmStatic
    fun setTgWsRestoreOnNetChange(value: Boolean) = setBoolean(KEY_TGWS_RESTORE_ON_NET_CHANGE, value)

    @JvmStatic
    fun getAutoDisableMask(): Int {
        var mask = 0
        if (isTgWsDisableOnVpn()) mask = mask or DISABLE_FLAG_VPN
        if (isTgWsDisableOnMobile()) mask = mask or DISABLE_FLAG_MOBILE
        if (isTgWsDisableOnWifi()) mask = mask or DISABLE_FLAG_WIFI
        return mask
    }

    @JvmStatic
    fun isTgWsLoggingEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_TGWS_LOGGING_ENABLED, false) else false

    @JvmStatic
    fun setTgWsLoggingEnabled(value: Boolean) = setBoolean(KEY_TGWS_LOGGING_ENABLED, value)

    @JvmStatic
    fun getTgWsMaxLogEntries(): Int {
        val value = if (isInitialized()) getInt(KEY_TGWS_MAX_LOG_ENTRIES, DEFAULT_MAX_LOG_ENTRIES) else DEFAULT_MAX_LOG_ENTRIES
        return value.coerceIn(50, 5000)
    }

    @JvmStatic
    fun setTgWsMaxLogEntries(value: Int) {
        setInt(KEY_TGWS_MAX_LOG_ENTRIES, value.coerceIn(50, 5000))
    }

    // --- Typed Autonomous WebSocket proxy getters/setters ---
    @JvmStatic
    fun isWsProxyEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_WSPROXY_ENABLED, false) else false

    @JvmStatic
    fun setWsProxyEnabled(value: Boolean) = setBoolean(KEY_WSPROXY_ENABLED, value)

    @JvmStatic
    fun getWsProxyMode(): String =
        if (isInitialized()) {
            val raw = getString(KEY_WSPROXY_MODE, WSPROXY_MODE_AUTO).trim().uppercase()
            if (raw == WSPROXY_MODE_CUSTOM) WSPROXY_MODE_CUSTOM else WSPROXY_MODE_AUTO
        } else WSPROXY_MODE_AUTO

    @JvmStatic
    fun setWsProxyMode(value: String) {
        val normalized = if (value.trim().equals(WSPROXY_MODE_CUSTOM, ignoreCase = true)) {
            WSPROXY_MODE_CUSTOM
        } else {
            WSPROXY_MODE_AUTO
        }
        setString(KEY_WSPROXY_MODE, normalized)
    }

    @JvmStatic
    fun getWsProxyCustomUrl(): String =
        if (isInitialized()) getString(KEY_WSPROXY_CUSTOM_URL, "").trim() else ""

    @JvmStatic
    fun setWsProxyCustomUrl(value: String) = setString(KEY_WSPROXY_CUSTOM_URL, value.trim())

    // --- Privacy & History master switch ---
    @JvmStatic
    fun isPrivacySubsystemDisabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_PRIVACY_SUBSYSTEM_DISABLED, false) else false

    @JvmStatic
    fun setPrivacySubsystemDisabled(value: Boolean) {
        setBooleanCommit(KEY_PRIVACY_SUBSYSTEM_DISABLED, value)
        if (value) {
            setBooleanCommit(KEY_PRIVACY_ENGINE_ENABLED, false)
            setBooleanCommit(KEY_AYU_GHOST_ENABLED, false)
        }
    }

    @JvmStatic
    fun isPrivacyEngineEnabled(): Boolean =
        if (isInitialized() && !isPrivacySubsystemDisabled()) getBoolean(KEY_PRIVACY_ENGINE_ENABLED, true) else false

    @JvmStatic
    fun setPrivacyEngineEnabled(value: Boolean) = setBooleanCommit(KEY_PRIVACY_ENGINE_ENABLED, value)

    private fun privacyBool(key: String, default: Boolean): Boolean =
        if (isInitialized() && isPrivacyEngineEnabled()) getBoolean(key, default) else false

    // --- Typed Ghost & History getters/setters ---
    @JvmStatic
    fun isAyuGhostEnabled(): Boolean = privacyBool(KEY_AYU_GHOST_ENABLED, false)

    @JvmStatic
    fun setAyuGhostEnabled(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_ENABLED, value)

    @JvmStatic
    fun isAyuGhostDontReadMessages(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_READ_MESSAGES, true)

    @JvmStatic
    fun setAyuGhostDontReadMessages(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_DONT_READ_MESSAGES, value)

    @JvmStatic
    fun isAyuGhostDontSendTyping(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_SEND_TYPING, true)

    @JvmStatic
    fun setAyuGhostDontSendTyping(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_DONT_SEND_TYPING, value)

    @JvmStatic
    fun isAyuGhostDontSendOnline(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_SEND_ONLINE, true)

    @JvmStatic
    fun setAyuGhostDontSendOnline(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_DONT_SEND_ONLINE, value)

    @JvmStatic
    fun isAyuGhostDontReadStories(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_READ_STORIES, true)

    @JvmStatic
    fun setAyuGhostDontReadStories(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_DONT_READ_STORIES, value)

    @JvmStatic
    fun isAyuGhostAskBeforeStory(): Boolean = privacyBool(KEY_AYU_GHOST_ASK_BEFORE_STORY, true)

    @JvmStatic
    fun setAyuGhostAskBeforeStory(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_ASK_BEFORE_STORY, value)

    @JvmStatic
    fun isAyuGhostMarkReadOnInteract(): Boolean = privacyBool(KEY_AYU_GHOST_MARK_READ_ON_INTERACT, true)

    @JvmStatic
    fun setAyuGhostMarkReadOnInteract(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_MARK_READ_ON_INTERACT, value)

    @JvmStatic
    fun isAyuGhostSendSilent(): Boolean = when (getAyuGhostSilentMode()) {
        SILENT_MODE_ALWAYS -> true
        SILENT_MODE_GHOST -> isAyuGhostEnabled()
        else -> false
    }

    @JvmStatic
    fun setAyuGhostSendSilent(value: Boolean) {
        setBooleanCommit(KEY_AYU_GHOST_SEND_SILENT, value)
        setInt(KEY_AYU_GHOST_SEND_SILENT_MODE, if (value) SILENT_MODE_ALWAYS else SILENT_MODE_NEVER)
    }

    @JvmStatic
    fun getAyuGhostSilentMode(): Int {
        if (!isInitialized()) return SILENT_MODE_NEVER
        if (contains(KEY_AYU_GHOST_SEND_SILENT_MODE)) {
            return getInt(KEY_AYU_GHOST_SEND_SILENT_MODE, SILENT_MODE_NEVER).coerceIn(0, 2)
        }
        return if (privacyBool(KEY_AYU_GHOST_SEND_SILENT, false)) SILENT_MODE_ALWAYS else SILENT_MODE_NEVER
    }

    @JvmStatic
    fun setAyuGhostSilentMode(mode: Int) {
        val m = mode.coerceIn(0, 2)
        setInt(KEY_AYU_GHOST_SEND_SILENT_MODE, m)
        setBooleanCommit(KEY_AYU_GHOST_SEND_SILENT, m == SILENT_MODE_ALWAYS)
    }

    @JvmStatic
    fun isAyuGhostSendScheduled(): Boolean = privacyBool(KEY_AYU_GHOST_SEND_SCHEDULED, false)

    @JvmStatic
    fun setAyuGhostSendScheduled(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_SEND_SCHEDULED, value)

    @JvmStatic
    fun isAyuGhostAutoOffline(): Boolean = privacyBool(KEY_AYU_GHOST_AUTO_OFFLINE, true)

    @JvmStatic
    fun setAyuGhostAutoOffline(value: Boolean) = setBooleanCommit(KEY_AYU_GHOST_AUTO_OFFLINE, value)

    @JvmStatic
    fun getAyuGhostLockedMask(): Int = if (isInitialized()) getInt(KEY_AYU_GHOST_LOCKED_MASK, 0) else 0

    @JvmStatic
    fun setAyuGhostLockedMask(mask: Int) = setInt(KEY_AYU_GHOST_LOCKED_MASK, mask)

    @JvmStatic
    fun isAyuGhostOptionLocked(bit: Int): Boolean = (getAyuGhostLockedMask() and (1 shl bit)) != 0

    @JvmStatic
    fun toggleAyuGhostOptionLocked(bit: Int): Boolean {
        val cur = getAyuGhostLockedMask()
        val flag = 1 shl bit
        val nowLocked = (cur and flag) == 0
        setAyuGhostLockedMask(if (nowLocked) cur or flag else cur and flag.inv())
        return nowLocked
    }

    @JvmStatic
    fun getAyuMediaCacheLimitMb(): Int =
        if (isInitialized()) getInt(KEY_AYU_MEDIA_CACHE_LIMIT_MB, 2048) else 2048

    @JvmStatic
    fun setAyuMediaCacheLimitMb(mb: Int) = setInt(KEY_AYU_MEDIA_CACHE_LIMIT_MB, mb)

    // Message history
    @JvmStatic
    fun isAyuSaveDeleted(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED, true)

    @JvmStatic
    fun setAyuSaveDeleted(value: Boolean) = setBoolean(KEY_AYU_SAVE_DELETED, value)

    @JvmStatic
    fun isAyuSaveDeletedPrivate(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_PRIVATE, true)

    @JvmStatic
    fun setAyuSaveDeletedPrivate(value: Boolean) = setBoolean(KEY_AYU_SAVE_DELETED_PRIVATE, value)

    @JvmStatic
    fun isAyuSaveDeletedGroups(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_GROUPS, true)

    @JvmStatic
    fun setAyuSaveDeletedGroups(value: Boolean) = setBoolean(KEY_AYU_SAVE_DELETED_GROUPS, value)

    @JvmStatic
    fun isAyuSaveDeletedChannels(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_CHANNELS, true)

    @JvmStatic
    fun setAyuSaveDeletedChannels(value: Boolean) = setBoolean(KEY_AYU_SAVE_DELETED_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveDeletedBotMessages(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_BOT_MESSAGES, true)

    @JvmStatic
    fun setAyuSaveDeletedBotMessages(value: Boolean) = setBoolean(KEY_AYU_SAVE_DELETED_BOT_MESSAGES, value)

    @JvmStatic
    fun isAyuSaveDeletedBotChats(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_BOT_CHATS, true)

    @JvmStatic
    fun setAyuSaveDeletedBotChats(value: Boolean) = setBoolean(KEY_AYU_SAVE_DELETED_BOT_CHATS, value)

    @JvmStatic
    fun getAyuDeletedExcludeMode(): Int =
        if (isInitialized()) getInt(KEY_AYU_DELETED_EXCLUDE_MODE, AYU_MODE_EXCLUDE) else AYU_MODE_EXCLUDE

    @JvmStatic
    fun setAyuDeletedExcludeMode(mode: Int) = setInt(KEY_AYU_DELETED_EXCLUDE_MODE, if (mode == AYU_MODE_INCLUDE) AYU_MODE_INCLUDE else AYU_MODE_EXCLUDE)

    @JvmStatic
    fun isAyuSaveEdited(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED, true)

    @JvmStatic
    fun setAyuSaveEdited(value: Boolean) = setBoolean(KEY_AYU_SAVE_EDITED, value)

    @JvmStatic
    fun isAyuSaveEditedPrivate(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_PRIVATE, true)

    @JvmStatic
    fun setAyuSaveEditedPrivate(value: Boolean) = setBoolean(KEY_AYU_SAVE_EDITED_PRIVATE, value)

    @JvmStatic
    fun isAyuSaveEditedGroups(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_GROUPS, true)

    @JvmStatic
    fun setAyuSaveEditedGroups(value: Boolean) = setBoolean(KEY_AYU_SAVE_EDITED_GROUPS, value)

    @JvmStatic
    fun isAyuSaveEditedChannels(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_CHANNELS, true)

    @JvmStatic
    fun setAyuSaveEditedChannels(value: Boolean) = setBoolean(KEY_AYU_SAVE_EDITED_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveEditedBotMessages(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_BOT_MESSAGES, true)

    @JvmStatic
    fun setAyuSaveEditedBotMessages(value: Boolean) = setBoolean(KEY_AYU_SAVE_EDITED_BOT_MESSAGES, value)

    @JvmStatic
    fun isAyuSaveEditedBotChats(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_BOT_CHATS, true)

    @JvmStatic
    fun setAyuSaveEditedBotChats(value: Boolean) = setBoolean(KEY_AYU_SAVE_EDITED_BOT_CHATS, value)

    @JvmStatic
    fun getAyuEditedExcludeMode(): Int =
        if (isInitialized()) getInt(KEY_AYU_EDITED_EXCLUDE_MODE, AYU_MODE_EXCLUDE) else AYU_MODE_EXCLUDE

    @JvmStatic
    fun setAyuEditedExcludeMode(mode: Int) = setInt(KEY_AYU_EDITED_EXCLUDE_MODE, if (mode == AYU_MODE_INCLUDE) AYU_MODE_INCLUDE else AYU_MODE_EXCLUDE)

    @JvmStatic
    fun isAyuSaveInArchived(): Boolean = privacyBool(KEY_AYU_SAVE_IN_ARCHIVED, true)

    @JvmStatic
    fun setAyuSaveInArchived(value: Boolean) = setBoolean(KEY_AYU_SAVE_IN_ARCHIVED, value)

    // Media saving
    @JvmStatic
    fun isAyuSaveMediaPrivate(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PRIVATE, true)

    @JvmStatic
    fun setAyuSaveMediaPrivate(value: Boolean) = setBoolean(KEY_AYU_SAVE_MEDIA_PRIVATE, value)

    @JvmStatic
    fun isAyuSaveMediaPublicChannels(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS, false)

    @JvmStatic
    fun setAyuSaveMediaPublicChannels(value: Boolean) = setBoolean(KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveMediaPrivateChannels(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS, true)

    @JvmStatic
    fun setAyuSaveMediaPrivateChannels(value: Boolean) = setBoolean(KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveMediaPublicGroups(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS, false)

    @JvmStatic
    fun setAyuSaveMediaPublicGroups(value: Boolean) = setBoolean(KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS, value)

    @JvmStatic
    fun isAyuSaveMediaPrivateGroups(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS, true)

    @JvmStatic
    fun setAyuSaveMediaPrivateGroups(value: Boolean) = setBoolean(KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS, value)

    // Exception lists (cached in-memory for lock-free lookups)
    @Volatile
    private var deletedExceptionsCache: Set<Long>? = null

    @Volatile
    private var editedExceptionsCache: Set<Long>? = null

    private fun parseDialogIdSet(raw: String): Set<Long> {
        if (raw.isBlank()) return emptySet()
        val result = HashSet<Long>()
        raw.split(',').forEach { token ->
            token.trim().toLongOrNull()?.let { result.add(it) }
        }
        return result
    }

    private fun serializeDialogIdSet(ids: Set<Long>): String {
        return ids.joinToString(",")
    }

    @JvmStatic
    fun getAyuDeletedExceptions(): Set<Long> {
        if (!isInitialized()) return emptySet()
        deletedExceptionsCache?.let { return it }
        return parseDialogIdSet(getString(KEY_AYU_DELETED_EXCEPTIONS, "")).also {
            deletedExceptionsCache = it
        }
    }

    @JvmStatic
    fun setAyuDeletedExceptions(ids: Set<Long>) {
        deletedExceptionsCache = HashSet(ids)
        setString(KEY_AYU_DELETED_EXCEPTIONS, serializeDialogIdSet(ids))
    }

    @JvmStatic
    fun getAyuEditedExceptions(): Set<Long> {
        if (!isInitialized()) return emptySet()
        editedExceptionsCache?.let { return it }
        return parseDialogIdSet(getString(KEY_AYU_EDITED_EXCEPTIONS, "")).also {
            editedExceptionsCache = it
        }
    }

    @JvmStatic
    fun setAyuEditedExceptions(ids: Set<Long>) {
        editedExceptionsCache = HashSet(ids)
        setString(KEY_AYU_EDITED_EXCEPTIONS, serializeDialogIdSet(ids))
    }

    // Deleted appearance
    @JvmStatic
    fun isAyuReplyDeletedAsQuote(): Boolean = privacyBool(KEY_AYU_REPLY_DELETED_AS_QUOTE, true)

    @JvmStatic
    fun setAyuReplyDeletedAsQuote(value: Boolean) = setBoolean(KEY_AYU_REPLY_DELETED_AS_QUOTE, value)

    @JvmStatic
    fun getAyuDeletedAlphaPercent(): Int {
        val raw = if (isInitialized()) getInt(KEY_AYU_DELETED_ALPHA, DEFAULT_AYU_DELETED_ALPHA) else DEFAULT_AYU_DELETED_ALPHA
        return raw.coerceIn(30, 100)
    }

    @JvmStatic
    fun setAyuDeletedAlphaPercent(percent: Int) = setInt(KEY_AYU_DELETED_ALPHA, percent.coerceIn(30, 100))

    @JvmStatic
    fun getAyuDeletedAlpha(): Float = getAyuDeletedAlphaPercent() / 100f

    @JvmStatic
    fun isAyuDeletedIconInsteadOfText(): Boolean =
        when (getAyuDeletedMarkStyle()) {
            DeletedMarkStyle.TEXT, DeletedMarkStyle.NONE -> false
            else -> true
        }

    @JvmStatic
    fun setAyuDeletedIconInsteadOfText(value: Boolean) {
        setAyuDeletedMarkStyle(if (value) DeletedMarkStyle.TRASH else DeletedMarkStyle.TEXT)
    }

    @JvmStatic
    fun getAyuDeletedMarkStyle(): DeletedMarkStyle {
        if (!isInitialized()) return DeletedMarkStyle.TEXT
        if (contains(KEY_AYU_DELETED_MARK_STYLE)) {
            return DeletedMarkStyle.fromKey(getString(KEY_AYU_DELETED_MARK_STYLE, DeletedMarkStyle.TEXT.key))
        }
        return if (getBoolean(KEY_AYU_DELETED_ICON_INSTEAD_OF_TEXT, false)) {
            DeletedMarkStyle.TRASH
        } else {
            DeletedMarkStyle.TEXT
        }
    }

    @JvmStatic
    fun setAyuDeletedMarkStyle(style: DeletedMarkStyle) {
        setString(KEY_AYU_DELETED_MARK_STYLE, style.key)
        setBoolean(KEY_AYU_DELETED_ICON_INSTEAD_OF_TEXT, style != DeletedMarkStyle.TEXT && style != DeletedMarkStyle.NONE)
    }

    @JvmStatic
    fun getAyuDeletedMarkColor(): Int =
        if (isInitialized()) getInt(KEY_AYU_DELETED_MARK_COLOR, DEFAULT_AYU_DELETED_MARK_COLOR) else DEFAULT_AYU_DELETED_MARK_COLOR

    @JvmStatic
    fun setAyuDeletedMarkColor(color: Int) = setInt(KEY_AYU_DELETED_MARK_COLOR, color)

    // Activity
    @JvmStatic
    fun isAyuSaveLastSeen(): Boolean = privacyBool(KEY_AYU_SAVE_LAST_SEEN, true)

    @JvmStatic
    fun setAyuSaveLastSeen(value: Boolean) = setBoolean(KEY_AYU_SAVE_LAST_SEEN, value)

    @JvmStatic
    fun isAyuSaveReadDate(): Boolean = privacyBool(KEY_AYU_SAVE_READ_DATE, true)

    @JvmStatic
    fun setAyuSaveReadDate(value: Boolean) = setBoolean(KEY_AYU_SAVE_READ_DATE, value)

    // Protected chats
    @JvmStatic
    fun isAyuBypassNoForwards(): Boolean = privacyBool(KEY_AYU_BYPASS_NO_FORWARDS, false)

    @JvmStatic
    fun setAyuBypassNoForwards(value: Boolean) = setBoolean(KEY_AYU_BYPASS_NO_FORWARDS, value)

    // Security
    @JvmStatic
    fun isAyuHidePhoneNumber(): Boolean = privacyBool(KEY_AYU_HIDE_PHONE_NUMBER, false)

    @JvmStatic
    fun setAyuHidePhoneNumber(value: Boolean) = setBoolean(KEY_AYU_HIDE_PHONE_NUMBER, value)

    @JvmStatic
    fun getAyuBotAccount(): Int =
        if (isInitialized()) getInt(KEY_AYU_BOT_ACCOUNT, DEFAULT_AYU_BOT_ACCOUNT) else DEFAULT_AYU_BOT_ACCOUNT

    @JvmStatic
    fun setAyuBotAccount(account: Int) = setInt(KEY_AYU_BOT_ACCOUNT, account)

    // --- Typed Local Pins getters/setters ---
    @JvmStatic
    fun isLocalPinsEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_LOCAL_PINS_ENABLED, true) else true

    @JvmStatic
    fun setLocalPinsEnabled(value: Boolean) = setBoolean(KEY_LOCAL_PINS_ENABLED, value)

    @JvmStatic
    fun isLocalPinsBeforeServer(): Boolean =
        if (isInitialized()) getBoolean(KEY_LOCAL_PINS_BEFORE_SERVER, false) else false

    @JvmStatic
    fun setLocalPinsBeforeServer(value: Boolean) = setBoolean(KEY_LOCAL_PINS_BEFORE_SERVER, value)

    @JvmStatic
    fun isLocalPinsShowIcon(): Boolean =
        if (isInitialized()) getBoolean(KEY_LOCAL_PINS_SHOW_ICON, true) else true

    @JvmStatic
    fun setLocalPinsShowIcon(value: Boolean) = setBoolean(KEY_LOCAL_PINS_SHOW_ICON, value)

    // --- Typed Message Filters getters/setters ---
    @JvmStatic
    fun isFiltersEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_FILTERS_ENABLED, false) else false

    @JvmStatic
    fun setFiltersEnabled(value: Boolean) = setBoolean(KEY_FILTERS_ENABLED, value)

    @JvmStatic
    fun getFiltersAction(): Int =
        if (isInitialized()) getInt(KEY_FILTERS_ACTION, FILTERS_ACTION_COLLAPSE) else FILTERS_ACTION_COLLAPSE

    @JvmStatic
    fun setFiltersAction(action: Int) = setInt(KEY_FILTERS_ACTION, if (action == FILTERS_ACTION_HIDE) FILTERS_ACTION_HIDE else FILTERS_ACTION_COLLAPSE)

    @JvmStatic
    fun getFiltersScope(): Int {
        val raw = if (isInitialized()) getInt(KEY_FILTERS_SCOPE, FILTERS_SCOPE_CHANNELS) else FILTERS_SCOPE_CHANNELS
        return raw.coerceIn(FILTERS_SCOPE_CHANNELS, FILTERS_SCOPE_ALL)
    }

    @JvmStatic
    fun setFiltersScope(scope: Int) = setInt(KEY_FILTERS_SCOPE, scope.coerceIn(FILTERS_SCOPE_CHANNELS, FILTERS_SCOPE_ALL))

    @JvmStatic
    fun isFiltersHideLinks(): Boolean =
        if (isInitialized()) getBoolean(KEY_FILTERS_HIDE_LINKS, false) else false

    @JvmStatic
    fun setFiltersHideLinks(value: Boolean) = setBoolean(KEY_FILTERS_HIDE_LINKS, value)

    @JvmStatic
    fun isFiltersHideForwards(): Boolean =
        if (isInitialized()) getBoolean(KEY_FILTERS_HIDE_FORWARDS, false) else false

    @JvmStatic
    fun setFiltersHideForwards(value: Boolean) = setBoolean(KEY_FILTERS_HIDE_FORWARDS, value)

    @JvmStatic
    fun getFiltersRulesJson(): String =
        if (isInitialized()) getString(KEY_FILTERS_RULES_JSON, "[]") else "[]"

    @JvmStatic
    fun setFiltersRulesJson(json: String) = setString(KEY_FILTERS_RULES_JSON, json)

    // --- Typed GiD ScamBase getters/setters ---
    @JvmStatic
    fun isGidEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_GID_ENABLED, true) else true

    @JvmStatic
    fun setGidEnabled(value: Boolean) = setBoolean(KEY_GID_ENABLED, value)

    @JvmStatic
    fun getGidCacheCount(): Int =
        if (isInitialized()) getInt(KEY_GID_CACHE_COUNT, 0) else 0

    @JvmStatic
    fun setGidCacheCount(count: Int) = setInt(KEY_GID_CACHE_COUNT, count.coerceAtLeast(0))

    @JvmStatic
    fun getGidLastUpdated(): Long =
        if (isInitialized()) getLong(KEY_GID_LAST_UPDATED, 0L) else 0L

    @JvmStatic
    fun setGidLastUpdated(timestampMillis: Long) = setLong(KEY_GID_LAST_UPDATED, timestampMillis)

    @JvmStatic
    fun getGidSourceUrl(): String = DEFAULT_GID_URL

    @JvmStatic
    fun isGidUsingDefaultUrl(): Boolean = true

    @JvmStatic
    fun setGidSourceUrl(url: String) {
        // Locked to the built-in official source only.
        setString(KEY_GID_SOURCE_URL, "")
    }

    @JvmStatic
    fun isGidAutoUpdateEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_GID_AUTO_UPDATE, true) else true

    @JvmStatic
    fun setGidAutoUpdateEnabled(value: Boolean) = setBoolean(KEY_GID_AUTO_UPDATE, value)

    @JvmStatic
    fun getGidLastCheck(): Long =
        if (isInitialized()) getLong(KEY_GID_LAST_CHECK, 0L) else 0L

    @JvmStatic
    fun setGidLastCheck(timestampMillis: Long) = setLong(KEY_GID_LAST_CHECK, timestampMillis)

    @JvmStatic
    fun getGidEtag(): String =
        if (isInitialized()) getString(KEY_GID_ETAG, "").trim() else ""

    @JvmStatic
    fun setGidEtag(etag: String?) = setString(KEY_GID_ETAG, etag?.trim() ?: "")

    @JvmStatic
    fun getGidLastStatus(): String =
        if (isInitialized()) getString(KEY_GID_LAST_STATUS, "").trim() else ""

    @JvmStatic
    fun setGidLastStatus(status: String) = setString(KEY_GID_LAST_STATUS, status.trim())

    // --- Typed Stage 3: Appearance & Fonts getters/setters ---
    @JvmStatic
    fun getDesignStyle(): DesignStyle {
        val raw = if (isInitialized()) getString(KEY_DESIGN_STYLE, DesignStyle.CLASSIC.key) else DesignStyle.CLASSIC.key
        return DesignStyle.fromKey(raw)
    }

    @JvmStatic
    fun setDesignStyle(style: DesignStyle) = setString(KEY_DESIGN_STYLE, style.key)

    @JvmStatic
    fun getPureThemeMode(): PureThemeMode {
        val raw = if (isInitialized()) getString(KEY_PURE_THEME_MODE, PureThemeMode.SYSTEM.key) else PureThemeMode.SYSTEM.key
        return PureThemeMode.fromKey(raw)
    }

    @JvmStatic
    fun setPureThemeMode(mode: PureThemeMode) = setString(KEY_PURE_THEME_MODE, mode.key)

    @JvmStatic
    fun getAccentColorOverride(): Int =
        if (isInitialized()) getInt(KEY_ACCENT_COLOR, 0) else 0

    @JvmStatic
    fun setAccentColorOverride(color: Int) {
        val normalized = if (color == 0) 0 else (color or 0xFF000000.toInt())
        setInt(KEY_ACCENT_COLOR, normalized)
    }

    @JvmStatic
    fun getFontMode(): String {
        val raw = if (isInitialized()) getString(KEY_FONT_MODE, FONT_MODE_BUILTIN) else FONT_MODE_BUILTIN
        return when (raw) {
            FONT_MODE_SYSTEM, FONT_MODE_CUSTOM -> raw
            else -> FONT_MODE_BUILTIN
        }
    }

    @JvmStatic
    fun setFontMode(mode: String) {
        val sanitized = when (mode) {
            FONT_MODE_SYSTEM, FONT_MODE_CUSTOM -> mode
            else -> FONT_MODE_BUILTIN
        }
        setString(KEY_FONT_MODE, sanitized)
    }

    @JvmStatic
    fun getCustomFontFamily(): String =
        if (isInitialized()) getString(KEY_CUSTOM_FONT_FAMILY, "").trim() else ""

    @JvmStatic
    fun setCustomFontFamily(familyId: String) = setString(KEY_CUSTOM_FONT_FAMILY, familyId.trim())

    /** 0 = Auto normalization, 80..115 = manual percentage scale for custom fonts. */
    @JvmStatic
    fun getCustomFontScalePercent(): Int {
        if (!isInitialized()) return 0
        val raw = getInt(KEY_CUSTOM_FONT_SCALE_PERCENT, 0)
        return if (raw == 0) 0 else raw.coerceIn(80, 115)
    }

    @JvmStatic
    fun setCustomFontScalePercent(percent: Int) {
        val sanitized = if (percent <= 0) 0 else percent.coerceIn(80, 115)
        setInt(KEY_CUSTOM_FONT_SCALE_PERCENT, sanitized)
    }

    /** Fallback font for missing glyphs: "system", "builtin", or an installed custom font family ID. */
    @JvmStatic
    fun getFallbackFont(): String {
        if (!isInitialized()) return FALLBACK_FONT_SYSTEM
        return getString(KEY_FALLBACK_FONT, FALLBACK_FONT_SYSTEM).trim().ifEmpty { FALLBACK_FONT_SYSTEM }
    }

    @JvmStatic
    fun setFallbackFont(value: String) {
        val clean = value.trim().ifEmpty { FALLBACK_FONT_SYSTEM }
        setString(KEY_FALLBACK_FONT, clean)
    }

    @JvmStatic
    fun isUnifiedTelegramSettingsStyle(): Boolean =
        if (isInitialized()) getBoolean(KEY_UNIFIED_TG_SETTINGS_STYLE, true) else true

    @JvmStatic
    fun setUnifiedTelegramSettingsStyle(value: Boolean) = setBoolean(KEY_UNIFIED_TG_SETTINGS_STYLE, value)

    @JvmStatic
    fun getSettingsIconStyle(): SettingsIconStyle {
        val raw = if (isInitialized()) getString(KEY_SETTINGS_ICON_STYLE, SettingsIconStyle.MINIMAL_ACCENT.key) else SettingsIconStyle.MINIMAL_ACCENT.key
        return SettingsIconStyle.fromKey(raw)
    }

    @JvmStatic
    fun setSettingsIconStyle(style: SettingsIconStyle) = setString(KEY_SETTINGS_ICON_STYLE, style.key)

    // --- Typed Stage 3.2: Badges (item 10) ---
    @JvmStatic
    fun isMinimalBadgesEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_MINIMAL_BADGES, false) else false

    @JvmStatic
    fun setMinimalBadgesEnabled(value: Boolean) = setBoolean(KEY_MINIMAL_BADGES, value)

    // --- Typed Stage 3.2: Dialog Separators (item 11) ---
    @JvmStatic
    fun getDialogDividerStyle(): DialogDividerStyle {
        val raw = if (isInitialized()) getString(KEY_DIALOG_DIVIDER_STYLE, DialogDividerStyle.DEFAULT.key) else DialogDividerStyle.DEFAULT.key
        return DialogDividerStyle.fromKey(raw)
    }

    @JvmStatic
    fun setDialogDividerStyle(style: DialogDividerStyle) = setString(KEY_DIALOG_DIVIDER_STYLE, style.key)

    @JvmStatic
    fun isPinnedChatsSeparatorEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_PINNED_CHATS_SEPARATOR, false) else false

    @JvmStatic
    fun setPinnedChatsSeparatorEnabled(value: Boolean) = setBoolean(KEY_PINNED_CHATS_SEPARATOR, value)

    // --- Typed Stage 3.2: Background Input (item 13) ---
    @JvmStatic
    fun getInputBgStyle(): InputBgStyle {
        val raw = if (isInitialized()) getString(KEY_INPUT_BG_STYLE, InputBgStyle.STOCK.key) else InputBgStyle.STOCK.key
        return InputBgStyle.fromKey(raw)
    }

    @JvmStatic
    fun setInputBgStyle(style: InputBgStyle) = setString(KEY_INPUT_BG_STYLE, style.key)

    @JvmStatic
    fun getInputBgAlphaPercent(): Int {
        val raw = if (isInitialized()) getInt(KEY_INPUT_BG_ALPHA, DEFAULT_INPUT_BG_ALPHA) else DEFAULT_INPUT_BG_ALPHA
        return raw.coerceIn(0, 100)
    }

    @JvmStatic
    fun setInputBgAlphaPercent(percent: Int) = setInt(KEY_INPUT_BG_ALPHA, percent.coerceIn(0, 100))

    @JvmStatic
    fun getInputBgRadiusDp(): Int {
        val raw = if (isInitialized()) getInt(KEY_INPUT_BG_RADIUS, DEFAULT_INPUT_BG_RADIUS) else DEFAULT_INPUT_BG_RADIUS
        return raw.coerceIn(4, 28)
    }

    @JvmStatic
    fun setInputBgRadiusDp(radiusDp: Int) = setInt(KEY_INPUT_BG_RADIUS, radiusDp.coerceIn(4, 28))

    @JvmStatic
    fun getInputBgMediaPath(): String =
        if (isInitialized()) getString(KEY_INPUT_BG_MEDIA_PATH, "").trim() else ""

    @JvmStatic
    fun setInputBgMediaPath(path: String) = setString(KEY_INPUT_BG_MEDIA_PATH, path.trim())

    @JvmStatic
    fun isInputBgMediaVideo(): Boolean =
        if (isInitialized()) getBoolean(KEY_INPUT_BG_MEDIA_IS_VIDEO, false) else false

    @JvmStatic
    fun setInputBgMediaVideo(isVideo: Boolean) = setBoolean(KEY_INPUT_BG_MEDIA_IS_VIDEO, isVideo)

    @JvmStatic
    fun getInputBgDimPercent(): Int {
        val raw = if (isInitialized()) getInt(KEY_INPUT_BG_DIM_PERCENT, DEFAULT_INPUT_BG_DIM_PERCENT) else DEFAULT_INPUT_BG_DIM_PERCENT
        return raw.coerceIn(0, 90)
    }

    @JvmStatic
    fun setInputBgDimPercent(percent: Int) = setInt(KEY_INPUT_BG_DIM_PERCENT, percent.coerceIn(0, 90))

    // --- Typed Stage 3.2: Interface Tweaks (item 14) ---
    @JvmStatic
    fun isHideStoriesPanel(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_STORIES_PANEL, false) else false

    @JvmStatic
    fun setHideStoriesPanel(value: Boolean) = setBoolean(KEY_HIDE_STORIES_PANEL, value)

    @JvmStatic
    fun getAvatarRadiusPercent(): Int {
        val raw = if (isInitialized()) getInt(KEY_AVATAR_RADIUS_PERCENT, DEFAULT_AVATAR_RADIUS_PERCENT) else DEFAULT_AVATAR_RADIUS_PERCENT
        return raw.coerceIn(0, 100)
    }

    @JvmStatic
    fun setAvatarRadiusPercent(percent: Int) = setInt(KEY_AVATAR_RADIUS_PERCENT, percent.coerceIn(0, 100))

    @JvmStatic
    fun isCompactChatList(): Boolean =
        if (isInitialized()) getBoolean(KEY_COMPACT_CHAT_LIST, false) else false

    @JvmStatic
    fun setCompactChatList(value: Boolean) = setBoolean(KEY_COMPACT_CHAT_LIST, value)

    @JvmStatic
    fun isHideFabButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_FAB_BUTTON, false) else false

    @JvmStatic
    fun setHideFabButton(value: Boolean) = setBoolean(KEY_HIDE_FAB_BUTTON, value)

    @JvmStatic
    fun isHideMainCameraButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_MAIN_CAMERA_BUTTON, false) else false

    @JvmStatic
    fun setHideMainCameraButton(value: Boolean) = setBoolean(KEY_HIDE_MAIN_CAMERA_BUTTON, value)

    @JvmStatic
    fun isHideAllChatsTab(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_ALL_CHATS_TAB, false) else false

    @JvmStatic
    fun setHideAllChatsTab(value: Boolean) = setBoolean(KEY_HIDE_ALL_CHATS_TAB, value)

    @JvmStatic
    fun isHideSettingsPromoHelp(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SETTINGS_PROMO_HELP, false) else false

    @JvmStatic
    fun setHideSettingsPromoHelp(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_PROMO_HELP, value)

    @JvmStatic
    fun isHideGiftButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_GIFT_BUTTON, false) else false

    @JvmStatic
    fun setHideGiftButton(value: Boolean) = setBoolean(KEY_HIDE_GIFT_BUTTON, value)

    @JvmStatic
    fun isHideChatCallButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_CHAT_CALL_BUTTON, false) else false

    @JvmStatic
    fun setHideChatCallButton(value: Boolean) = setBoolean(KEY_HIDE_CHAT_CALL_BUTTON, value)

    @JvmStatic
    fun isAddQuickBalgramButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_ADD_QUICK_BALGRAM_BUTTON, false) else false

    @JvmStatic
    fun setAddQuickBalgramButton(value: Boolean) = setBoolean(KEY_ADD_QUICK_BALGRAM_BUTTON, value)

    @JvmStatic
    fun isAddScrollToFirstButton(): Boolean = true

    @JvmStatic
    fun setAddScrollToFirstButton(@Suppress("UNUSED_PARAMETER") value: Boolean) {
        setBoolean(KEY_ADD_SCROLL_TO_FIRST_BUTTON, true)
    }

    @JvmStatic
    fun isAddThemeToggleButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_ADD_THEME_TOGGLE_BUTTON, false) else false

    @JvmStatic
    fun setAddThemeToggleButton(value: Boolean) = setBoolean(KEY_ADD_THEME_TOGGLE_BUTTON, value)

    @JvmStatic
    fun isFastCopyIdInProfile(): Boolean = true

    @JvmStatic
    fun setFastCopyIdInProfile(@Suppress("UNUSED_PARAMETER") value: Boolean) {
        setBoolean(KEY_FAST_COPY_ID_IN_PROFILE, true)
    }

    // --- Typed Interface Elements: Bottom Dock ---
    @JvmStatic
    fun isDockShowContacts(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_CONTACTS, true) else true

    @JvmStatic
    fun setDockShowContacts(value: Boolean) = setBoolean(KEY_DOCK_SHOW_CONTACTS, value)

    @JvmStatic
    fun isDockShowMusic(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_MUSIC, false) else false

    @JvmStatic
    fun setDockShowMusic(value: Boolean) = setBoolean(KEY_DOCK_SHOW_MUSIC, value)

    @JvmStatic
    fun isDockShowSaved(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_SAVED, false) else false

    @JvmStatic
    fun setDockShowSaved(value: Boolean) = setBoolean(KEY_DOCK_SHOW_SAVED, value)

    @JvmStatic
    fun isDockShowCalls(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_CALLS, false) else false

    @JvmStatic
    fun setDockShowCalls(value: Boolean) = setBoolean(KEY_DOCK_SHOW_CALLS, value)

    @JvmStatic
    fun isDockShowSettings(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_SETTINGS, true) else true

    @JvmStatic
    fun setDockShowSettings(value: Boolean) = setBoolean(KEY_DOCK_SHOW_SETTINGS, value)

    @JvmStatic
    fun isDockShowPure(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_PURE, false) else false

    @JvmStatic
    fun setDockShowPure(value: Boolean) = setBoolean(KEY_DOCK_SHOW_PURE, value)

    @JvmStatic
    fun isDockShowProfile(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_SHOW_PROFILE, true) else true

    @JvmStatic
    fun setDockShowProfile(value: Boolean) = setBoolean(KEY_DOCK_SHOW_PROFILE, value)

    @JvmStatic
    fun isDockIconOnly(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_ICON_ONLY, false) else false

    @JvmStatic
    fun setDockIconOnly(value: Boolean) = setBoolean(KEY_DOCK_ICON_ONLY, value)

    @JvmStatic
    fun isDockCompact(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_COMPACT, false) else false

    @JvmStatic
    fun setDockCompact(value: Boolean) = setBoolean(KEY_DOCK_COMPACT, value)

    @JvmStatic
    fun isMinimalPillHideDockLabels(): Boolean =
        if (isInitialized()) getBoolean(KEY_MINIMAL_PILL_HIDE_DOCK_LABELS, false) else false

    @JvmStatic
    fun setMinimalPillHideDockLabels(value: Boolean) = setBoolean(KEY_MINIMAL_PILL_HIDE_DOCK_LABELS, value)

    @JvmStatic
    fun isDockKeepVisibleOnScroll(): Boolean =
        if (isInitialized()) getBoolean(KEY_DOCK_KEEP_VISIBLE_ON_SCROLL, false) else false

    @JvmStatic
    fun setDockKeepVisibleOnScroll(value: Boolean) = setBoolean(KEY_DOCK_KEEP_VISIBLE_ON_SCROLL, value)

    @JvmStatic
    fun getEmojiGridCols(): Int {
        if (!isInitialized()) return 0
        val raw = getInt(KEY_EMOJI_GRID_COLS, 0)
        return if (raw == 0) 0 else raw.coerceIn(4, 9)
    }

    @JvmStatic
    fun setEmojiGridCols(cols: Int) = setInt(KEY_EMOJI_GRID_COLS, if (cols <= 0) 0 else cols.coerceIn(4, 9))

    @JvmStatic
    fun getStickersGridCols(): Int {
        if (!isInitialized()) return 0
        val raw = getInt(KEY_STICKERS_GRID_COLS, 0)
        return if (raw == 0) 0 else raw.coerceIn(4, 9)
    }

    @JvmStatic
    fun setStickersGridCols(cols: Int) = setInt(KEY_STICKERS_GRID_COLS, if (cols <= 0) 0 else cols.coerceIn(4, 9))

    @JvmStatic
    fun getGifsGridCols(): Int {
        if (!isInitialized()) return 0
        val raw = getInt(KEY_GIFS_GRID_COLS, 0)
        return if (raw == 0) 0 else raw.coerceIn(2, 5)
    }

    @JvmStatic
    fun setGifsGridCols(cols: Int) = setInt(KEY_GIFS_GRID_COLS, if (cols <= 0) 0 else cols.coerceIn(2, 5))

    // --- Typed Interface Elements: Classic Side Drawer ---
    @JvmStatic
    fun isDrawerShowProfile(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_PROFILE, true) else true

    @JvmStatic
    fun setDrawerShowProfile(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_PROFILE, value)

    @JvmStatic
    fun isDrawerShowNewGroup(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_NEW_GROUP, true) else true

    @JvmStatic
    fun setDrawerShowNewGroup(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_NEW_GROUP, value)

    @JvmStatic
    fun isDrawerShowContacts(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_CONTACTS, true) else true

    @JvmStatic
    fun setDrawerShowContacts(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_CONTACTS, value)

    @JvmStatic
    fun isDrawerShowCalls(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_CALLS, true) else true

    @JvmStatic
    fun setDrawerShowCalls(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_CALLS, value)

    @JvmStatic
    fun isDrawerShowSaved(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_SAVED, true) else true

    @JvmStatic
    fun setDrawerShowSaved(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_SAVED, value)

    @JvmStatic
    fun isDrawerShowSettings(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_SETTINGS, true) else true

    @JvmStatic
    fun setDrawerShowSettings(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_SETTINGS, value)

    @JvmStatic
    fun isDrawerShowInvite(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_INVITE, true) else true

    @JvmStatic
    fun setDrawerShowInvite(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_INVITE, value)

    @JvmStatic
    fun isDrawerShowFeatures(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_FEATURES, true) else true

    @JvmStatic
    fun setDrawerShowFeatures(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_FEATURES, value)

    @JvmStatic
    fun isDrawerShowBalgram(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_BALGRAM, true) else true

    @JvmStatic
    fun setDrawerShowBalgram(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_BALGRAM, value)

    @JvmStatic
    fun isDrawerShowThemeToggle(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_THEME_TOGGLE, true) else true

    @JvmStatic
    fun setDrawerShowThemeToggle(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_THEME_TOGGLE, value)

    @JvmStatic
    fun isDrawerShowAccountSwitch(): Boolean =
        if (isInitialized()) getBoolean(KEY_DRAWER_SHOW_ACCOUNT_SWITCH, true) else true

    @JvmStatic
    fun setDrawerShowAccountSwitch(value: Boolean) = setBoolean(KEY_DRAWER_SHOW_ACCOUNT_SWITCH, value)

    // --- Typed Interface Elements: Dialogs Three-Dots Menu ---
    @JvmStatic
    fun isMenuAddBalgram(): Boolean =
        if (isInitialized()) getBoolean(KEY_MENU_ADD_BALGRAM, false) else false

    @JvmStatic
    fun setMenuAddBalgram(value: Boolean) = setBoolean(KEY_MENU_ADD_BALGRAM, value)

    @JvmStatic
    fun isMenuAddThemeToggle(): Boolean =
        if (isInitialized()) getBoolean(KEY_MENU_ADD_THEME_TOGGLE, false) else false

    @JvmStatic
    fun setMenuAddThemeToggle(value: Boolean) = setBoolean(KEY_MENU_ADD_THEME_TOGGLE, value)

    @JvmStatic
    fun isMenuAddProxyToggle(): Boolean =
        if (isInitialized()) getBoolean(KEY_MENU_ADD_PROXY_TOGGLE, false) else false

    @JvmStatic
    fun setMenuAddProxyToggle(value: Boolean) = setBoolean(KEY_MENU_ADD_PROXY_TOGGLE, value)

    @JvmStatic
    fun isMenuAddGhostToggle(): Boolean =
        if (isInitialized()) getBoolean(KEY_MENU_ADD_GHOST_TOGGLE, false) else false

    @JvmStatic
    fun setMenuAddGhostToggle(value: Boolean) = setBoolean(KEY_MENU_ADD_GHOST_TOGGLE, value)

    @JvmStatic
    fun isMenuAddSaved(): Boolean =
        if (isInitialized()) getBoolean(KEY_MENU_ADD_SAVED, false) else false

    @JvmStatic
    fun setMenuAddSaved(value: Boolean) = setBoolean(KEY_MENU_ADD_SAVED, value)

    @JvmStatic
    fun isMenuAddReadAll(): Boolean =
        if (isInitialized()) getBoolean(KEY_MENU_ADD_READ_ALL, false) else false

    @JvmStatic
    fun setMenuAddReadAll(value: Boolean) = setBoolean(KEY_MENU_ADD_READ_ALL, value)

    // --- Typed Interface Elements: Chats & Profiles ---
    @JvmStatic
    fun isHideEmptyGroupStickers(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_EMPTY_GROUP_STICKERS, false) else false

    @JvmStatic
    fun setHideEmptyGroupStickers(value: Boolean) = setBoolean(KEY_HIDE_EMPTY_GROUP_STICKERS, value)

    @JvmStatic
    fun isHideSimilarChannels(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SIMILAR_CHANNELS, false) else false

    @JvmStatic
    fun setHideSimilarChannels(value: Boolean) = setBoolean(KEY_HIDE_SIMILAR_CHANNELS, value)

    @JvmStatic
    fun isHideSimilarBots(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SIMILAR_BOTS, false) else false

    @JvmStatic
    fun setHideSimilarBots(value: Boolean) = setBoolean(KEY_HIDE_SIMILAR_BOTS, value)

    @JvmStatic
    fun isShowGiftId(): Boolean =
        if (isInitialized()) getBoolean(KEY_SHOW_GIFT_ID, true) else true

    @JvmStatic
    fun setShowGiftId(value: Boolean) = setBoolean(KEY_SHOW_GIFT_ID, value)

    @JvmStatic
    fun isPillStackVerticalScroll(): Boolean =
        if (isInitialized()) getBoolean(KEY_PILL_STACK_VERTICAL_SCROLL, true) else true

    @JvmStatic
    fun setPillStackVerticalScroll(value: Boolean) = setBoolean(KEY_PILL_STACK_VERTICAL_SCROLL, value)

    @JvmStatic
    fun getPillStackPlacement(): PillStackPlacement =
        if (isInitialized()) PillStackPlacement.fromKey(getString(KEY_PILL_STACK_PLACEMENT, PillStackPlacement.SEARCH_BAR.key)) else PillStackPlacement.SEARCH_BAR

    @JvmStatic
    fun setPillStackPlacement(value: PillStackPlacement) = setString(KEY_PILL_STACK_PLACEMENT, value.key)

    // --- Typed Interface Elements: Built-in Telegram AI ---
    @JvmStatic
    fun isHideAiEditor(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_AI_EDITOR, false) else false

    @JvmStatic
    fun setHideAiEditor(value: Boolean) = setBoolean(KEY_HIDE_AI_EDITOR, value)

    @JvmStatic
    fun isHideAiSummary(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_AI_SUMMARY, false) else false

    @JvmStatic
    fun setHideAiSummary(value: Boolean) = setBoolean(KEY_HIDE_AI_SUMMARY, value)

    @JvmStatic
    fun isHideAiIvSummary(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_AI_IV_SUMMARY, false) else false

    @JvmStatic
    fun setHideAiIvSummary(value: Boolean) = setBoolean(KEY_HIDE_AI_IV_SUMMARY, value)

    // --- Typed Interface Elements: Telegram Premium Elements ---
    @JvmStatic
    fun isHideEmojiStatus(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_EMOJI_STATUS, false) else false

    @JvmStatic
    fun setHideEmojiStatus(value: Boolean) = setBoolean(KEY_HIDE_EMOJI_STATUS, value)

    @JvmStatic
    fun isHideAnimatedAvatars(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_ANIMATED_AVATARS, false) else false

    @JvmStatic
    fun setHideAnimatedAvatars(value: Boolean) = setBoolean(KEY_HIDE_ANIMATED_AVATARS, value)

    @JvmStatic
    fun isHideStarReactions(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_STAR_REACTIONS, false) else false

    @JvmStatic
    fun setHideStarReactions(value: Boolean) = setBoolean(KEY_HIDE_STAR_REACTIONS, value)

    @JvmStatic
    fun isHideStickerEffects(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_STICKER_EFFECTS, false) else false

    @JvmStatic
    fun setHideStickerEffects(value: Boolean) = setBoolean(KEY_HIDE_STICKER_EFFECTS, value)

    @JvmStatic
    fun isHideBoostCounter(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_BOOST_COUNTER, false) else false

    @JvmStatic
    fun setHideBoostCounter(value: Boolean) = setBoolean(KEY_HIDE_BOOST_COUNTER, value)

    // --- Typed Interface Elements: Telegram Settings items (backward-compatible with legacy promo/help flag) ---
    private fun getSettingsHideWithLegacyPromo(key: String): Boolean {
        if (!isInitialized()) return false
        return if (contains(key)) getBoolean(key, false) else getBoolean(KEY_HIDE_SETTINGS_PROMO_HELP, false)
    }

    @JvmStatic
    fun isHideSettingsPremium(): Boolean = getSettingsHideWithLegacyPromo(KEY_HIDE_SETTINGS_PREMIUM)

    @JvmStatic
    fun setHideSettingsPremium(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_PREMIUM, value)

    @JvmStatic
    fun isHideSettingsStarsWallet(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SETTINGS_STARS_WALLET, false) else false

    @JvmStatic
    fun setHideSettingsStarsWallet(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_STARS_WALLET, value)

    @JvmStatic
    fun isHideSettingsBusiness(): Boolean = getSettingsHideWithLegacyPromo(KEY_HIDE_SETTINGS_BUSINESS)

    @JvmStatic
    fun setHideSettingsBusiness(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_BUSINESS, value)

    @JvmStatic
    fun isHideSettingsGift(): Boolean = getSettingsHideWithLegacyPromo(KEY_HIDE_SETTINGS_GIFT)

    @JvmStatic
    fun setHideSettingsGift(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_GIFT, value)

    @JvmStatic
    fun isHideSettingsPower(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SETTINGS_POWER, false) else false

    @JvmStatic
    fun setHideSettingsPower(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_POWER, value)

    @JvmStatic
    fun isHideSettingsAskQuestion(): Boolean = getSettingsHideWithLegacyPromo(KEY_HIDE_SETTINGS_ASK_QUESTION)

    @JvmStatic
    fun setHideSettingsAskQuestion(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_ASK_QUESTION, value)

    @JvmStatic
    fun isHideSettingsFaq(): Boolean = getSettingsHideWithLegacyPromo(KEY_HIDE_SETTINGS_FAQ)

    @JvmStatic
    fun setHideSettingsFaq(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_FAQ, value)

    @JvmStatic
    fun isHideSettingsPrivacyPolicy(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SETTINGS_PRIVACY_POLICY, false) else false

    @JvmStatic
    fun setHideSettingsPrivacyPolicy(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_PRIVACY_POLICY, value)

    @JvmStatic
    fun isHideSettingsFeatures(): Boolean = getSettingsHideWithLegacyPromo(KEY_HIDE_SETTINGS_FEATURES)

    @JvmStatic
    fun setHideSettingsFeatures(value: Boolean) = setBoolean(KEY_HIDE_SETTINGS_FEATURES, value)

    // --- Typed Telegram Sub-Settings Hide getters/setters ---
    @JvmStatic
    fun isHideSubThemeBanners(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SUB_THEME_BANNERS, false) else false

    @JvmStatic
    fun setHideSubThemeBanners(value: Boolean) = setBoolean(KEY_HIDE_SUB_THEME_BANNERS, value)

    @JvmStatic
    fun isHideSubThemeDuplicates(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SUB_THEME_DUPLICATES, false) else false

    @JvmStatic
    fun setHideSubThemeDuplicates(value: Boolean) = setBoolean(KEY_HIDE_SUB_THEME_DUPLICATES, value)

    @JvmStatic
    fun isHideSubLangTranslate(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SUB_LANG_TRANSLATE, false) else false

    @JvmStatic
    fun setHideSubLangTranslate(value: Boolean) = setBoolean(KEY_HIDE_SUB_LANG_TRANSLATE, value)

    @JvmStatic
    fun isHideSubPrivacyPromo(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SUB_PRIVACY_PROMO, false) else false

    @JvmStatic
    fun setHideSubPrivacyPromo(value: Boolean) = setBoolean(KEY_HIDE_SUB_PRIVACY_PROMO, value)

    @JvmStatic
    fun isHideSubDataProxy(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SUB_DATA_PROXY, false) else false

    @JvmStatic
    fun setHideSubDataProxy(value: Boolean) = setBoolean(KEY_HIDE_SUB_DATA_PROXY, value)

    // --- Typed Badges getters/setters ---
    @JvmStatic
    fun getBadgesRegistryUrl(): String =
        if (isInitialized()) getString(KEY_BADGES_REGISTRY_URL, "").trim() else ""

    @JvmStatic
    fun setBadgesRegistryUrl(url: String) = setString(KEY_BADGES_REGISTRY_URL, url.trim())

    @JvmStatic
    fun getBadgesLastUpdated(): Long =
        if (isInitialized()) getLong(KEY_BADGES_LAST_UPDATED, 0L) else 0L

    @JvmStatic
    fun setBadgesLastUpdated(millis: Long) = setLong(KEY_BADGES_LAST_UPDATED, millis)

    @JvmStatic
    fun getBadgesLastCheck(): Long =
        if (isInitialized()) getLong(KEY_BADGES_LAST_CHECK, 0L) else 0L

    @JvmStatic
    fun setBadgesLastCheck(millis: Long) = setLong(KEY_BADGES_LAST_CHECK, millis)

    @JvmStatic
    fun getBadgesLastStatus(): String =
        if (isInitialized()) getString(KEY_BADGES_LAST_STATUS, "").trim() else ""

    @JvmStatic
    fun setBadgesLastStatus(status: String) = setString(KEY_BADGES_LAST_STATUS, status.trim())

    @JvmStatic
    fun getBadgesPreviewKey(): String =
        if (isInitialized()) getString(KEY_BADGES_PREVIEW_KEY, "").trim() else ""

    @JvmStatic
    fun setBadgesPreviewKey(key: String) = setString(KEY_BADGES_PREVIEW_KEY, key.trim())

    @JvmStatic
    fun getBadgeParticleLocalOverride(): Int =
        if (isInitialized()) getInt(KEY_BADGE_PARTICLE_LOCAL_OVERRIDE, -1) else -1

    @JvmStatic
    fun setBadgeParticleLocalOverride(style: Int) = setInt(KEY_BADGE_PARTICLE_LOCAL_OVERRIDE, style)

    @JvmStatic
    fun isBetaUpdatesEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_BETA_UPDATES_ENABLED, false) else false

    @JvmStatic
    fun setBetaUpdatesEnabled(value: Boolean) = setBoolean(KEY_BETA_UPDATES_ENABLED, value)

    @JvmStatic
    fun getLastCloudBackupMs(): Long =
        if (isInitialized()) getLong(KEY_LAST_CLOUD_BACKUP_MS, 0L) else 0L

    @JvmStatic
    fun setLastCloudBackupMs(ms: Long) = setLong(KEY_LAST_CLOUD_BACKUP_MS, ms)

    @JvmStatic
    fun getLastCloudBackupSize(): Long =
        if (isInitialized()) getLong(KEY_LAST_CLOUD_BACKUP_SIZE, 0L) else 0L

    @JvmStatic
    fun setLastCloudBackupSize(bytes: Long) = setLong(KEY_LAST_CLOUD_BACKUP_SIZE, bytes)

    @JvmStatic
    fun getDialogsHeaderTitle(): DialogsHeaderTitle {
        val raw = if (isInitialized()) getString(KEY_DIALOGS_HEADER_TITLE, DialogsHeaderTitle.TELEGRAM.key) else DialogsHeaderTitle.TELEGRAM.key
        return DialogsHeaderTitle.fromKey(raw)
    }

    @JvmStatic
    fun setDialogsHeaderTitle(title: DialogsHeaderTitle) = setString(KEY_DIALOGS_HEADER_TITLE, title.key)

    // --- Typed Stage 3.2: Animations & Graphics (item 15) ---
    @JvmStatic
    fun isAnimScreenTransitions(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANIM_SCREEN_TRANSITIONS, true) else true

    @JvmStatic
    fun setAnimScreenTransitions(value: Boolean) = setBoolean(KEY_ANIM_SCREEN_TRANSITIONS, value)

    @JvmStatic
    fun getAnimTransitionType(): ScreenTransitionType {
        val raw = if (isInitialized()) getString(KEY_ANIM_TRANSITION_TYPE, ScreenTransitionType.STANDARD.key) else ScreenTransitionType.STANDARD.key
        return ScreenTransitionType.fromKey(raw)
    }

    @JvmStatic
    fun setAnimTransitionType(type: ScreenTransitionType) = setString(KEY_ANIM_TRANSITION_TYPE, type.key)

    @JvmStatic
    fun isAnimMessageAppear(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANIM_MESSAGE_APPEAR, true) else true

    @JvmStatic
    fun setAnimMessageAppear(value: Boolean) = setBoolean(KEY_ANIM_MESSAGE_APPEAR, value)

    @JvmStatic
    fun isAnimAutoplayMedia(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANIM_AUTOPLAY_MEDIA, true) else true

    @JvmStatic
    fun setAnimAutoplayMedia(value: Boolean) = setBoolean(KEY_ANIM_AUTOPLAY_MEDIA, value)

    @JvmStatic
    fun isAnimUiBlur(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANIM_UI_BLUR, true) else true

    @JvmStatic
    fun setAnimUiBlur(value: Boolean) = setBoolean(KEY_ANIM_UI_BLUR, value)

    @JvmStatic
    fun isAnimSpringScroll(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANIM_SPRING_SCROLL, true) else true

    @JvmStatic
    fun setAnimSpringScroll(value: Boolean) = setBoolean(KEY_ANIM_SPRING_SCROLL, value)

    @JvmStatic
    fun isAnimSpringPhysics(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANIM_SPRING_PHYSICS, false) else false

    @JvmStatic
    fun setAnimSpringPhysics(value: Boolean) = setBoolean(KEY_ANIM_SPRING_PHYSICS, value)

    @JvmStatic
    fun isEffectDisableMsgReactions(): Boolean =
        if (isInitialized()) getBoolean(KEY_EFFECT_DISABLE_MSG_REACTIONS, false) else false

    @JvmStatic
    fun setEffectDisableMsgReactions(value: Boolean) = setBoolean(KEY_EFFECT_DISABLE_MSG_REACTIONS, value)

    @JvmStatic
    fun isEffectDisableParticles(): Boolean =
        if (isInitialized()) getBoolean(KEY_EFFECT_DISABLE_PARTICLES, false) else false

    @JvmStatic
    fun setEffectDisableParticles(value: Boolean) = setBoolean(KEY_EFFECT_DISABLE_PARTICLES, value)

    @JvmStatic
    fun isEffectDisableAnimatedBg(): Boolean =
        if (isInitialized()) getBoolean(KEY_EFFECT_DISABLE_ANIMATED_BG, false) else false

    @JvmStatic
    fun setEffectDisableAnimatedBg(value: Boolean) = setBoolean(KEY_EFFECT_DISABLE_ANIMATED_BG, value)

    @JvmStatic
    fun isEffectDisableParallax(): Boolean =
        if (isInitialized()) getBoolean(KEY_EFFECT_DISABLE_PARALLAX, false) else false

    @JvmStatic
    fun setEffectDisableParallax(value: Boolean) = setBoolean(KEY_EFFECT_DISABLE_PARALLAX, value)

    @JvmStatic
    fun getAnimSpeedPercent(): Int {
        val raw = if (isInitialized()) getInt(KEY_ANIM_SPEED_PERCENT, DEFAULT_ANIM_SPEED_PERCENT) else DEFAULT_ANIM_SPEED_PERCENT
        return when (raw) {
            0, 50, 100, 150 -> raw
            else -> DEFAULT_ANIM_SPEED_PERCENT
        }
    }

    @JvmStatic
    fun setAnimSpeedPercent(percent: Int) {
        val sanitized = when {
            percent <= 0 -> 0
            percent <= 75 -> 50
            percent <= 125 -> 100
            else -> 150
        }
        setInt(KEY_ANIM_SPEED_PERCENT, sanitized)
    }

    // --- Typed Stage 3.2: Performance Class Override (item 16) ---
    @JvmStatic
    fun getPerfClassOverride(): Int {
        val raw = if (isInitialized()) getInt(KEY_PERF_CLASS_OVERRIDE, PERF_CLASS_AUTO) else PERF_CLASS_AUTO
        return when (raw) {
            PERF_CLASS_LOW, PERF_CLASS_AVERAGE, PERF_CLASS_HIGH -> raw
            else -> PERF_CLASS_AUTO
        }
    }

    @JvmStatic
    fun setPerfClassOverride(perfClass: Int) {
        val sanitized = when (perfClass) {
            PERF_CLASS_LOW, PERF_CLASS_AVERAGE, PERF_CLASS_HIGH -> perfClass
            else -> PERF_CLASS_AUTO
        }
        setInt(KEY_PERF_CLASS_OVERRIDE, sanitized)
    }

    // --- Typed Stage 4: General Settings getters/setters ---
    @JvmStatic
    fun isShowTranslateButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_SHOW_TRANSLATE_BUTTON, true) else true

    @JvmStatic
    fun setShowTranslateButton(value: Boolean) = setBoolean(KEY_SHOW_TRANSLATE_BUTTON, value)

    @JvmStatic
    fun isTranslateEntireChats(): Boolean =
        if (isInitialized()) getBoolean(KEY_TRANSLATE_ENTIRE_CHATS, false) else false

    @JvmStatic
    fun setTranslateEntireChats(value: Boolean) = setBoolean(KEY_TRANSLATE_ENTIRE_CHATS, value)

    @JvmStatic
    fun getTranslateProvider(): TranslateProvider {
        val raw = if (isInitialized()) getString(KEY_TRANSLATE_PROVIDER, TranslateProvider.TELEGRAM.key) else TranslateProvider.TELEGRAM.key
        return TranslateProvider.fromKey(raw)
    }

    @JvmStatic
    fun setTranslateProvider(provider: TranslateProvider) = setString(KEY_TRANSLATE_PROVIDER, provider.key)

    @JvmStatic
    fun getTranslateTargetLang(): String =
        if (isInitialized()) getString(KEY_TRANSLATE_TARGET_LANG, "system").ifBlank { "system" } else "system"

    @JvmStatic
    fun setTranslateTargetLang(langCode: String) = setString(KEY_TRANSLATE_TARGET_LANG, langCode.ifBlank { "system" })

    @JvmStatic
    fun getTranslateDoNotTranslate(): Set<String> {
        if (!isInitialized()) return emptySet()
        val raw = getString(KEY_TRANSLATE_DO_NOT_TRANSLATE, "")
        if (raw.isBlank()) return emptySet()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    @JvmStatic
    fun setTranslateDoNotTranslate(langs: Set<String>) =
        setString(KEY_TRANSLATE_DO_NOT_TRANSLATE, langs.joinToString(","))

    @JvmStatic
    fun isTranslateKeepFormatting(): Boolean =
        if (isInitialized()) getBoolean(KEY_TRANSLATE_KEEP_FORMATTING, true) else true

    @JvmStatic
    fun setTranslateKeepFormatting(value: Boolean) =
        setBoolean(KEY_TRANSLATE_KEEP_FORMATTING, value)

    @JvmStatic
    fun isSmartInputEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_SMART_INPUT_ENABLED, true) else true

    @JvmStatic
    fun setSmartInputEnabled(value: Boolean) =
        setBoolean(KEY_SMART_INPUT_ENABLED, value)

    @JvmStatic
    fun isSmartHighlightEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_SMART_HIGHLIGHT_ENABLED, true) else true

    @JvmStatic
    fun setSmartHighlightEnabled(value: Boolean) =
        setBoolean(KEY_SMART_HIGHLIGHT_ENABLED, value)

    @JvmStatic
    fun isCalcMathEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_CALC_MATH_ENABLED, true) else true

    @JvmStatic
    fun setCalcMathEnabled(value: Boolean) = setBoolean(KEY_CALC_MATH_ENABLED, value)

    @JvmStatic
    fun isCalcCurrencyEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_CALC_CURRENCY_ENABLED, true) else true

    @JvmStatic
    fun setCalcCurrencyEnabled(value: Boolean) = setBoolean(KEY_CALC_CURRENCY_ENABLED, value)

    @JvmStatic
    fun isCalcUnitsEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_CALC_UNITS_ENABLED, true) else true

    @JvmStatic
    fun setCalcUnitsEnabled(value: Boolean) = setBoolean(KEY_CALC_UNITS_ENABLED, value)

    @JvmStatic
    fun isCalcTimezoneEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_CALC_TIMEZONE_ENABLED, true) else true

    @JvmStatic
    fun setCalcTimezoneEnabled(value: Boolean) = setBoolean(KEY_CALC_TIMEZONE_ENABLED, value)

    @JvmStatic
    fun isCalcGroupThousands(): Boolean =
        if (isInitialized()) getBoolean(KEY_CALC_GROUP_THOUSANDS, true) else true

    @JvmStatic
    fun setCalcGroupThousands(value: Boolean) = setBoolean(KEY_CALC_GROUP_THOUSANDS, value)

    @JvmStatic
    fun getCalcDecimalFormat(): Int =
        if (isInitialized()) getInt(KEY_CALC_DECIMAL_FORMAT, CALC_DECIMAL_AUTO).coerceIn(0, 2) else CALC_DECIMAL_AUTO

    @JvmStatic
    fun setCalcDecimalFormat(mode: Int) = setInt(KEY_CALC_DECIMAL_FORMAT, mode.coerceIn(0, 2))

    @JvmStatic
    fun getCalcAngleUnit(): Int =
        if (isInitialized()) getInt(KEY_CALC_ANGLE_UNIT, CALC_ANGLE_DEGREES).coerceIn(0, 1) else CALC_ANGLE_DEGREES

    @JvmStatic
    fun setCalcAngleUnit(mode: Int) = setInt(KEY_CALC_ANGLE_UNIT, mode.coerceIn(0, 1))

    @JvmStatic
    fun getCalcDefaultCurrency(): String =
        if (isInitialized()) getString(KEY_CALC_DEFAULT_CURRENCY, "auto").ifBlank { "auto" } else "auto"

    @JvmStatic
    fun setCalcDefaultCurrency(code: String) = setString(KEY_CALC_DEFAULT_CURRENCY, code.ifBlank { "auto" })

    @JvmStatic
    fun getCalcUnitSystem(): Int =
        if (isInitialized()) getInt(KEY_CALC_UNIT_SYSTEM, CALC_UNITS_AUTO).coerceIn(0, 2) else CALC_UNITS_AUTO

    @JvmStatic
    fun setCalcUnitSystem(mode: Int) = setInt(KEY_CALC_UNIT_SYSTEM, mode.coerceIn(0, 2))

    @JvmStatic
    fun isDisableNumberRounding(): Boolean =
        if (isInitialized()) getBoolean(KEY_DISABLE_NUMBER_ROUNDING, false) else false

    @JvmStatic
    fun setDisableNumberRounding(value: Boolean) = setBoolean(KEY_DISABLE_NUMBER_ROUNDING, value)

    @JvmStatic
    fun isFormatTimeWithSeconds(): Boolean =
        if (isInitialized()) getBoolean(KEY_FORMAT_TIME_WITH_SECONDS, false) else false

    @JvmStatic
    fun setFormatTimeWithSeconds(value: Boolean) = setBoolean(KEY_FORMAT_TIME_WITH_SECONDS, value)

    @JvmStatic
    fun isInAppVibrationEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_IN_APP_VIBRATION, true) else true

    @JvmStatic
    fun setInAppVibrationEnabled(value: Boolean) = setBoolean(KEY_IN_APP_VIBRATION, value)

    @JvmStatic
    fun isDisableNotificationDelay(): Boolean =
        if (isInitialized()) getBoolean(KEY_DISABLE_NOTIFICATION_DELAY, false) else false

    @JvmStatic
    fun setDisableNotificationDelay(value: Boolean) = setBoolean(KEY_DISABLE_NOTIFICATION_DELAY, value)

    @JvmStatic
    fun isZalgoFilterEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_ZALGO_FILTER, false) else false

    @JvmStatic
    fun setZalgoFilterEnabled(value: Boolean) = setBoolean(KEY_ZALGO_FILTER, value)

    @JvmStatic
    fun getDownloadSpeedBoost(): Int =
        if (isInitialized()) getInt(KEY_DOWNLOAD_SPEED_BOOST, SPEED_BOOST_OFF).coerceIn(0, 2) else SPEED_BOOST_OFF

    @JvmStatic
    fun setDownloadSpeedBoost(level: Int) = setInt(KEY_DOWNLOAD_SPEED_BOOST, level.coerceIn(0, 2))

    @JvmStatic
    fun isUploadSpeedBoost(): Boolean =
        if (isInitialized()) getBoolean(KEY_UPLOAD_SPEED_BOOST, false) else false

    @JvmStatic
    fun setUploadSpeedBoost(value: Boolean) = setBoolean(KEY_UPLOAD_SPEED_BOOST, value)

    @JvmStatic
    fun getSaveFolderName(): String {
        val raw = if (isInitialized()) getString(KEY_SAVE_FOLDER_NAME, DEFAULT_SAVE_FOLDER_NAME).trim() else DEFAULT_SAVE_FOLDER_NAME
        return raw.ifEmpty { DEFAULT_SAVE_FOLDER_NAME }
    }

    @JvmStatic
    fun setSaveFolderName(name: String) {
        val sanitized = name.trim().replace(Regex("[\\\\/:*?\"<>|]"), "").ifEmpty { DEFAULT_SAVE_FOLDER_NAME }
        setString(KEY_SAVE_FOLDER_NAME, sanitized)
    }

    @JvmStatic
    fun isRelativeOnlineTime(): Boolean =
        if (isInitialized()) getBoolean(KEY_RELATIVE_ONLINE_TIME, false) else false

    @JvmStatic
    fun setRelativeOnlineTime(value: Boolean) = setBoolean(KEY_RELATIVE_ONLINE_TIME, value)

    @JvmStatic
    fun getDefaultProfileTab(): ProfileTab {
        val idx = if (isInitialized()) getInt(KEY_DEFAULT_PROFILE_TAB, 0) else 0
        return ProfileTab.fromIndex(idx)
    }

    @JvmStatic
    fun setDefaultProfileTab(tab: ProfileTab) = setInt(KEY_DEFAULT_PROFILE_TAB, tab.index)

    @JvmStatic
    fun getShowIdAndDcMode(): Int =
        if (isInitialized()) getInt(KEY_SHOW_ID_AND_DC, ID_DC_OFF).coerceIn(0, 2) else ID_DC_OFF

    @JvmStatic
    fun setShowIdAndDcMode(mode: Int) = setInt(KEY_SHOW_ID_AND_DC, mode.coerceIn(0, 2))

    @JvmStatic
    fun isHideArchive(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_ARCHIVE, false) else false

    @JvmStatic
    fun setHideArchive(value: Boolean) = setBoolean(KEY_HIDE_ARCHIVE, value)

    @JvmStatic
    fun isOpenArchiveOnPull(): Boolean =
        if (isInitialized()) getBoolean(KEY_OPEN_ARCHIVE_ON_PULL, true) else true

    @JvmStatic
    fun setOpenArchiveOnPull(value: Boolean) = setBoolean(KEY_OPEN_ARCHIVE_ON_PULL, value)

    @JvmStatic
    fun isDisableUnarchiveSwipe(): Boolean =
        if (isInitialized()) getBoolean(KEY_DISABLE_UNARCHIVE_SWIPE, false) else false

    @JvmStatic
    fun setDisableUnarchiveSwipe(value: Boolean) = setBoolean(KEY_DISABLE_UNARCHIVE_SWIPE, value)

    // Confirm actions
    @JvmStatic
    fun isConfirmCalls(): Boolean =
        if (isInitialized()) getBoolean(KEY_CONFIRM_CALLS, false) else false

    @JvmStatic
    fun setConfirmCalls(value: Boolean) = setBoolean(KEY_CONFIRM_CALLS, value)

    @JvmStatic
    fun isConfirmSendStickers(): Boolean =
        if (isInitialized()) getBoolean(KEY_CONFIRM_SEND_STICKERS, false) else false

    @JvmStatic
    fun setConfirmSendStickers(value: Boolean) = setBoolean(KEY_CONFIRM_SEND_STICKERS, value)

    @JvmStatic
    fun isConfirmSendGifs(): Boolean =
        if (isInitialized()) getBoolean(KEY_CONFIRM_SEND_GIFS, false) else false

    @JvmStatic
    fun setConfirmSendGifs(value: Boolean) = setBoolean(KEY_CONFIRM_SEND_GIFS, value)

    @JvmStatic
    fun isConfirmSendVoiceVideo(): Boolean =
        if (isInitialized()) getBoolean(KEY_CONFIRM_SEND_VOICE_VIDEO, false) else false

    @JvmStatic
    fun setConfirmSendVoiceVideo(value: Boolean) = setBoolean(KEY_CONFIRM_SEND_VOICE_VIDEO, value)

    @JvmStatic
    fun isConfirmOpenLinks(): Boolean =
        if (isInitialized()) getBoolean(KEY_CONFIRM_OPEN_LINKS, false) else false

    @JvmStatic
    fun setConfirmOpenLinks(value: Boolean) = setBoolean(KEY_CONFIRM_OPEN_LINKS, value)

    // --- Typed Stage 4: Chats & Media getters/setters ---
    @JvmStatic
    fun getStickerSizeDp(): Int =
        if (isInitialized()) getInt(KEY_STICKER_SIZE_DP, DEFAULT_STICKER_SIZE_DP).coerceIn(100, 220) else DEFAULT_STICKER_SIZE_DP

    @JvmStatic
    fun setStickerSizeDp(sizeDp: Int) = setInt(KEY_STICKER_SIZE_DP, sizeDp.coerceIn(100, 220))

    @JvmStatic
    fun getStickerShape(): Int =
        if (isInitialized()) getInt(KEY_STICKER_SHAPE, STICKER_SHAPE_DEFAULT).coerceIn(0, 2) else STICKER_SHAPE_DEFAULT

    @JvmStatic
    fun setStickerShape(shape: Int) = setInt(KEY_STICKER_SHAPE, shape.coerceIn(0, 2))

    @JvmStatic
    fun isStickerShowTime(): Boolean =
        if (isInitialized()) getBoolean(KEY_STICKER_SHOW_TIME, true) else true

    @JvmStatic
    fun setStickerShowTime(value: Boolean) = setBoolean(KEY_STICKER_SHOW_TIME, value)

    @JvmStatic
    fun isUnlimitedRecentStickers(): Boolean =
        if (isInitialized()) getBoolean(KEY_UNLIMITED_RECENT_STICKERS, false) else false

    @JvmStatic
    fun setUnlimitedRecentStickers(value: Boolean) = setBoolean(KEY_UNLIMITED_RECENT_STICKERS, value)

    @JvmStatic
    fun isHideReactions(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_REACTIONS, false) else false

    @JvmStatic
    fun setHideReactions(value: Boolean) = setBoolean(KEY_HIDE_REACTIONS, value)

    @JvmStatic
    fun getDoubleTapIncoming(): DoubleTapAction {
        val raw = if (isInitialized()) getString(KEY_DOUBLE_TAP_INCOMING, DoubleTapAction.REACTION.key) else DoubleTapAction.REACTION.key
        return DoubleTapAction.fromKey(raw)
    }

    @JvmStatic
    fun setDoubleTapIncoming(action: DoubleTapAction) = setString(KEY_DOUBLE_TAP_INCOMING, action.key)

    @JvmStatic
    fun getDoubleTapOutgoing(): DoubleTapAction {
        val raw = if (isInitialized()) getString(KEY_DOUBLE_TAP_OUTGOING, DoubleTapAction.REACTION.key) else DoubleTapAction.REACTION.key
        return DoubleTapAction.fromKey(raw)
    }

    @JvmStatic
    fun setDoubleTapOutgoing(action: DoubleTapAction) = setString(KEY_DOUBLE_TAP_OUTGOING, action.key)

    @JvmStatic
    fun getSwipeAction(): SwipeAction {
        val first = getSwipeEnabledActions().firstOrNull()
        if (first != null) return first
        val raw = if (isInitialized()) getString(KEY_SWIPE_ACTION, SwipeAction.REPLY.key) else SwipeAction.REPLY.key
        return SwipeAction.fromKey(raw)
    }

    @JvmStatic
    fun setSwipeAction(action: SwipeAction) {
        setString(KEY_SWIPE_ACTION, action.key)
        val enabled = getSwipeEnabledActions().toMutableList()
        enabled.remove(action)
        enabled.add(0, action)
        val disabled = getSwipeDisabledActions().filter { it != action }
        setSwipeActionsLists(enabled, disabled)
    }

    @JvmStatic
    fun isSwipeLoop(): Boolean =
        if (isInitialized()) getBoolean(KEY_SWIPE_LOOP, false) else false

    @JvmStatic
    fun setSwipeLoop(value: Boolean) = setBoolean(KEY_SWIPE_LOOP, value)

    @JvmStatic
    fun isSwipeReverseScroll(): Boolean =
        if (isInitialized()) getBoolean(KEY_SWIPE_REVERSE_SCROLL, false) else false

    @JvmStatic
    fun setSwipeReverseScroll(value: Boolean) = setBoolean(KEY_SWIPE_REVERSE_SCROLL, value)

    private fun parseSwipeList(raw: String): List<SwipeAction> {
        if (raw.isBlank()) return emptyList()
        val seen = LinkedHashSet<SwipeAction>()
        raw.split(',').forEach { token ->
            val t = token.trim()
            if (t.isNotEmpty()) {
                val match = SwipeAction.values().firstOrNull { it.key == t }
                if (match != null) seen.add(match)
            }
        }
        return seen.toList()
    }

    @JvmStatic
    fun getSwipeEnabledActions(): List<SwipeAction> {
        if (!isInitialized()) return parseSwipeList(DEFAULT_SWIPE_ENABLED)
        if (!contains(KEY_SWIPE_ENABLED_ACTIONS)) {
            return parseSwipeList(DEFAULT_SWIPE_ENABLED)
        }
        return parseSwipeList(getString(KEY_SWIPE_ENABLED_ACTIONS, DEFAULT_SWIPE_ENABLED))
    }

    @JvmStatic
    fun getSwipeDisabledActions(): List<SwipeAction> {
        val enabledSet = getSwipeEnabledActions().toSet()
        val saved = if (isInitialized() && contains(KEY_SWIPE_DISABLED_ACTIONS)) {
            parseSwipeList(getString(KEY_SWIPE_DISABLED_ACTIONS, DEFAULT_SWIPE_DISABLED))
        } else {
            parseSwipeList(DEFAULT_SWIPE_DISABLED)
        }
        val out = ArrayList<SwipeAction>()
        for (a in saved) {
            if (a !in enabledSet && a !in out) out.add(a)
        }
        for (a in SwipeAction.values()) {
            if (a !in enabledSet && a !in out) out.add(a)
        }
        return out
    }

    @JvmStatic
    fun setSwipeActionsLists(enabled: List<SwipeAction>, disabled: List<SwipeAction>) {
        val cleanEnabled = enabled.distinct()
        val enabledSet = cleanEnabled.toSet()
        val cleanDisabled = disabled.filter { it !in enabledSet }.distinct().toMutableList()
        for (a in SwipeAction.values()) {
            if (a !in enabledSet && a !in cleanDisabled) cleanDisabled.add(a)
        }
        setString(KEY_SWIPE_ENABLED_ACTIONS, cleanEnabled.joinToString(",") { it.key })
        setString(KEY_SWIPE_DISABLED_ACTIONS, cleanDisabled.joinToString(",") { it.key })
        cleanEnabled.firstOrNull()?.let { setString(KEY_SWIPE_ACTION, it.key) }
    }

    @JvmStatic
    fun getPrimarySwipeAction(): SwipeAction? = getSwipeEnabledActions().firstOrNull()

    // --- Message menu settings ---
    @JvmStatic
    fun getMessageMenuStyle(): MessageMenuStyle {
        val raw = if (isInitialized()) getString(KEY_MSG_MENU_STYLE, MessageMenuStyle.GLASS.key) else MessageMenuStyle.GLASS.key
        return MessageMenuStyle.fromKey(raw)
    }

    @JvmStatic
    fun setMessageMenuStyle(style: MessageMenuStyle) = setString(KEY_MSG_MENU_STYLE, style.key)

    @JvmStatic
    fun isMsgMenuLiftMessage(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_LIFT_MESSAGE, true) else true

    @JvmStatic
    fun setMsgMenuLiftMessage(value: Boolean) = setBoolean(KEY_MSG_MENU_LIFT_MESSAGE, value)

    @JvmStatic
    fun isMsgMenuGroupActions(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_GROUP_ACTIONS, true) else true

    @JvmStatic
    fun setMsgMenuGroupActions(value: Boolean) = setBoolean(KEY_MSG_MENU_GROUP_ACTIONS, value)

    @JvmStatic
    fun isMsgMenuTts(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_TTS, true) else true

    @JvmStatic
    fun setMsgMenuTts(value: Boolean) = setBoolean(KEY_MSG_MENU_TTS, value)

    @JvmStatic
    fun isMsgMenuStt(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_STT, true) else true

    @JvmStatic
    fun setMsgMenuStt(value: Boolean) = setBoolean(KEY_MSG_MENU_STT, value)

    @JvmStatic
    fun isMsgMenuAi(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_AI, true) else true

    @JvmStatic
    fun setMsgMenuAi(value: Boolean) = setBoolean(KEY_MSG_MENU_AI, value)

    @JvmStatic
    fun isMsgMenuTranslate(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_TRANSLATE, true) else true

    @JvmStatic
    fun setMsgMenuTranslate(value: Boolean) = setBoolean(KEY_MSG_MENU_TRANSLATE, value)

    @JvmStatic
    fun isMsgMenuPin(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_PIN, true) else true

    @JvmStatic
    fun setMsgMenuPin(value: Boolean) = setBoolean(KEY_MSG_MENU_PIN, value)

    @JvmStatic
    fun isMsgMenuCopyLink(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_COPY_LINK, true) else true

    @JvmStatic
    fun setMsgMenuCopyLink(value: Boolean) = setBoolean(KEY_MSG_MENU_COPY_LINK, value)

    @JvmStatic
    fun isMsgMenuCopyPhoto(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_COPY_PHOTO, true) else true

    @JvmStatic
    fun setMsgMenuCopyPhoto(value: Boolean) = setBoolean(KEY_MSG_MENU_COPY_PHOTO, value)

    @JvmStatic
    fun isMsgMenuSave(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_SAVE, true) else true

    @JvmStatic
    fun setMsgMenuSave(value: Boolean) = setBoolean(KEY_MSG_MENU_SAVE, value)

    @JvmStatic
    fun isMsgMenuRepeat(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_REPEAT, true) else true

    @JvmStatic
    fun setMsgMenuRepeat(value: Boolean) = setBoolean(KEY_MSG_MENU_REPEAT, value)

    @JvmStatic
    fun isMsgMenuClear(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_CLEAR, true) else true

    @JvmStatic
    fun setMsgMenuClear(value: Boolean) = setBoolean(KEY_MSG_MENU_CLEAR, value)

    @JvmStatic
    fun isMsgMenuHistory(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_HISTORY, true) else true

    @JvmStatic
    fun setMsgMenuHistory(value: Boolean) = setBoolean(KEY_MSG_MENU_HISTORY, value)

    @JvmStatic
    fun isMsgMenuReport(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_REPORT, true) else true

    @JvmStatic
    fun setMsgMenuReport(value: Boolean) = setBoolean(KEY_MSG_MENU_REPORT, value)

    @JvmStatic
    fun isMsgMenuDetails(): Boolean =
        if (isInitialized()) getBoolean(KEY_MSG_MENU_DETAILS, true) else true

    @JvmStatic
    fun setMsgMenuDetails(value: Boolean) = setBoolean(KEY_MSG_MENU_DETAILS, value)

    @JvmStatic
    fun isUnlimitedSelectionEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_UNLIMITED_SELECTION, true) else true

    @JvmStatic
    fun setUnlimitedSelectionEnabled(value: Boolean) = setBoolean(KEY_UNLIMITED_SELECTION, value)

    @JvmStatic
    fun isRemoveMessageTail(): Boolean =
        if (isInitialized()) getBoolean(KEY_REMOVE_MESSAGE_TAIL, false) else false

    @JvmStatic
    fun setRemoveMessageTail(value: Boolean) = setBoolean(KEY_REMOVE_MESSAGE_TAIL, value)

    @JvmStatic
    fun isEditedAsIcon(): Boolean =
        if (isInitialized()) getBoolean(KEY_EDITED_AS_ICON, false) else false

    @JvmStatic
    fun setEditedAsIcon(value: Boolean) = setBoolean(KEY_EDITED_AS_ICON, value)

    @JvmStatic
    fun isShowOnlineIndicator(): Boolean =
        if (isInitialized()) getBoolean(KEY_SHOW_ONLINE_INDICATOR, false) else false

    @JvmStatic
    fun setShowOnlineIndicator(value: Boolean) = setBoolean(KEY_SHOW_ONLINE_INDICATOR, value)

    @JvmStatic
    fun isShowForwardCount(): Boolean =
        if (isInitialized()) getBoolean(KEY_SHOW_FORWARD_COUNT, false) else false

    @JvmStatic
    fun setShowForwardCount(value: Boolean) = setBoolean(KEY_SHOW_FORWARD_COUNT, value)

    @JvmStatic
    fun isHideShareButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SHARE_BUTTON, false) else false

    @JvmStatic
    fun setHideShareButton(value: Boolean) = setBoolean(KEY_HIDE_SHARE_BUTTON, value)

    @JvmStatic
    fun isPollResultsBeforeVote(): Boolean =
        if (isInitialized()) getBoolean(KEY_POLL_RESULTS_BEFORE_VOTE, false) else false

    @JvmStatic
    fun setPollResultsBeforeVote(value: Boolean) = setBoolean(KEY_POLL_RESULTS_BEFORE_VOTE, value)

    @JvmStatic
    fun isWideChannelPosts(): Boolean =
        if (isInitialized()) getBoolean(KEY_WIDE_CHANNEL_POSTS, false) else false

    @JvmStatic
    fun setWideChannelPosts(value: Boolean) = setBoolean(KEY_WIDE_CHANNEL_POSTS, value)

    @JvmStatic
    fun isHideKeyboardOnScroll(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_KEYBOARD_ON_SCROLL, false) else false

    @JvmStatic
    fun setHideKeyboardOnScroll(value: Boolean) = setBoolean(KEY_HIDE_KEYBOARD_ON_SCROLL, value)

    @JvmStatic
    fun isInteractiveKeyboardScrollEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_INTERACTIVE_KEYBOARD_SCROLL, true) else true

    @JvmStatic
    fun setInteractiveKeyboardScrollEnabled(value: Boolean) = setBoolean(KEY_INTERACTIVE_KEYBOARD_SCROLL, value)

    @JvmStatic
    fun isQuickAdminActions(): Boolean =
        if (isInitialized()) getBoolean(KEY_QUICK_ADMIN_ACTIONS, false) else false

    @JvmStatic
    fun setQuickAdminActions(value: Boolean) = setBoolean(KEY_QUICK_ADMIN_ACTIONS, value)

    @JvmStatic
    fun isHideGreetingSticker(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_GREETING_STICKER, false) else false

    @JvmStatic
    fun setHideGreetingSticker(value: Boolean) = setBoolean(KEY_HIDE_GREETING_STICKER, value)

    @JvmStatic
    fun isCommaAfterMention(): Boolean =
        if (isInitialized()) getBoolean(KEY_COMMA_AFTER_MENTION, true) else true

    @JvmStatic
    fun setCommaAfterMention(value: Boolean) = setBoolean(KEY_COMMA_AFTER_MENTION, value)

    @JvmStatic
    fun isHideSendAsButton(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SEND_AS_BUTTON, false) else false

    @JvmStatic
    fun setHideSendAsButton(value: Boolean) = setBoolean(KEY_HIDE_SEND_AS_BUTTON, value)

    // Camera, Photo & Video
    @JvmStatic
    fun isUseCameraX(): Boolean =
        if (isInitialized()) getBoolean(KEY_USE_CAMERAX, false) else false

    @JvmStatic
    fun setUseCameraX(value: Boolean) = setBoolean(KEY_USE_CAMERAX, value)

    @JvmStatic
    fun getVideoMsgCamera(): VideoMsgCamera {
        val raw = if (isInitialized()) getString(KEY_VIDEO_MSG_CAMERA, VideoMsgCamera.FRONT.key) else VideoMsgCamera.FRONT.key
        return VideoMsgCamera.fromKey(raw)
    }

    @JvmStatic
    fun setVideoMsgCamera(camera: VideoMsgCamera) = setString(KEY_VIDEO_MSG_CAMERA, camera.key)

    @JvmStatic
    fun isRememberLastCamera(): Boolean =
        if (isInitialized()) getBoolean(KEY_REMEMBER_LAST_CAMERA, false) else false

    @JvmStatic
    fun setRememberLastCamera(value: Boolean) = setBoolean(KEY_REMEMBER_LAST_CAMERA, value)

    @JvmStatic
    fun isShowZoomSlider(): Boolean =
        if (isInitialized()) getBoolean(KEY_SHOW_ZOOM_SLIDER, true) else true

    @JvmStatic
    fun setShowZoomSlider(value: Boolean) = setBoolean(KEY_SHOW_ZOOM_SLIDER, value)

    @JvmStatic
    fun isStaticZoom(): Boolean =
        if (isInitialized()) getBoolean(KEY_STATIC_ZOOM, false) else false

    @JvmStatic
    fun setStaticZoom(value: Boolean) = setBoolean(KEY_STATIC_ZOOM, value)

    @JvmStatic
    fun isAlwaysSendHd(): Boolean =
        if (isInitialized()) getBoolean(KEY_ALWAYS_SEND_HD, false) else false

    @JvmStatic
    fun setAlwaysSendHd(value: Boolean) = setBoolean(KEY_ALWAYS_SEND_HD, value)

    @JvmStatic
    fun isHideCameraTile(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_CAMERA_TILE, false) else false

    @JvmStatic
    fun setHideCameraTile(value: Boolean) = setBoolean(KEY_HIDE_CAMERA_TILE, value)

    @JvmStatic
    fun getDoubleTapSeekSeconds(): Int {
        val raw = if (isInitialized()) getInt(KEY_DOUBLE_TAP_SEEK_SECONDS, DEFAULT_DOUBLE_TAP_SEEK_SECONDS) else DEFAULT_DOUBLE_TAP_SEEK_SECONDS
        return when (raw) {
            5, 10, 15 -> raw
            else -> DEFAULT_DOUBLE_TAP_SEEK_SECONDS
        }
    }

    @JvmStatic
    fun setDoubleTapSeekSeconds(seconds: Int) {
        val s = when {
            seconds <= 7 -> 5
            seconds <= 12 -> 10
            else -> 15
        }
        setInt(KEY_DOUBLE_TAP_SEEK_SECONDS, s)
    }

    @JvmStatic
    fun isPreferOriginalQuality(): Boolean =
        if (isInitialized()) getBoolean(KEY_PREFER_ORIGINAL_QUALITY, false) else false

    @JvmStatic
    fun setPreferOriginalQuality(value: Boolean) = setBoolean(KEY_PREFER_ORIGINAL_QUALITY, value)

    @JvmStatic
    fun isPipOnSwipe(): Boolean =
        if (isInitialized()) getBoolean(KEY_PIP_ON_SWIPE, false) else false

    @JvmStatic
    fun setPipOnSwipe(value: Boolean) = setBoolean(KEY_PIP_ON_SWIPE, value)

    @JvmStatic
    fun isUnmuteWithVolume(): Boolean =
        if (isInitialized()) getBoolean(KEY_UNMUTE_WITH_VOLUME, true) else true

    @JvmStatic
    fun setUnmuteWithVolume(value: Boolean) = setBoolean(KEY_UNMUTE_WITH_VOLUME, value)

    @JvmStatic
    fun isVideoAutoPause(): Boolean =
        isVideoAutoPauseChat() || isVideoAutoPauseBackground() || isVideoAutoPausePip()

    @JvmStatic
    fun setVideoAutoPause(value: Boolean) {
        setBoolean(KEY_VIDEO_AUTO_PAUSE, value)
        setBoolean(KEY_VIDEO_AUTO_PAUSE_CHAT, value)
    }

    @JvmStatic
    fun isVideoAutoPauseChat(): Boolean =
        if (isInitialized()) getBoolean(KEY_VIDEO_AUTO_PAUSE_CHAT, getBoolean(KEY_VIDEO_AUTO_PAUSE, true)) else true

    @JvmStatic
    fun setVideoAutoPauseChat(value: Boolean) {
        setBoolean(KEY_VIDEO_AUTO_PAUSE_CHAT, value)
        setBoolean(KEY_VIDEO_AUTO_PAUSE, value)
    }

    @JvmStatic
    fun isVideoAutoPauseBackground(): Boolean =
        if (isInitialized()) getBoolean(KEY_VIDEO_AUTO_PAUSE_BACKGROUND, false) else false

    @JvmStatic
    fun setVideoAutoPauseBackground(value: Boolean) = setBoolean(KEY_VIDEO_AUTO_PAUSE_BACKGROUND, value)

    @JvmStatic
    fun isVideoAutoPausePip(): Boolean =
        if (isInitialized()) getBoolean(KEY_VIDEO_AUTO_PAUSE_PIP, false) else false

    @JvmStatic
    fun setVideoAutoPausePip(value: Boolean) = setBoolean(KEY_VIDEO_AUTO_PAUSE_PIP, value)

    // --- Typed Stage 4: Extra Appearance / Interface Tweaks ---
    @JvmStatic
    fun isUnifiedCornerRadius(): Boolean =
        if (isInitialized()) getBoolean(KEY_UNIFIED_CORNER_RADIUS, false) else false

    @JvmStatic
    fun setUnifiedCornerRadius(value: Boolean) = setBoolean(KEY_UNIFIED_CORNER_RADIUS, value)

    @JvmStatic
    fun isCenterTitle(): Boolean =
        if (isInitialized()) getBoolean(KEY_CENTER_TITLE, false) else false

    @JvmStatic
    fun setCenterTitle(value: Boolean) = setBoolean(KEY_CENTER_TITLE, value)

    @JvmStatic
    fun isHideSearchBar(): Boolean =
        if (isInitialized()) getBoolean(KEY_HIDE_SEARCH_BAR, false) else false

    @JvmStatic
    fun setHideSearchBar(value: Boolean) = setBoolean(KEY_HIDE_SEARCH_BAR, value)

    @JvmStatic
    fun isMiniSenderAvatars(): Boolean =
        if (isInitialized()) getBoolean(KEY_MINI_SENDER_AVATARS, false) else false

    @JvmStatic
    fun setMiniSenderAvatars(value: Boolean) = setBoolean(KEY_MINI_SENDER_AVATARS, value)

    @JvmStatic
    fun getFolderTitlesStyle(): Int =
        if (isInitialized()) getInt(KEY_FOLDER_TITLES_STYLE, FOLDER_TITLES_ICON_AND_TEXT).coerceIn(0, 2) else FOLDER_TITLES_ICON_AND_TEXT

    @JvmStatic
    fun setFolderTitlesStyle(style: Int) = setInt(KEY_FOLDER_TITLES_STYLE, style.coerceIn(0, 2))

    @JvmStatic
    fun isShowFolderCounters(): Boolean =
        if (isInitialized()) getBoolean(KEY_SHOW_FOLDER_COUNTERS, true) else true

    @JvmStatic
    fun setShowFolderCounters(value: Boolean) = setBoolean(KEY_SHOW_FOLDER_COUNTERS, value)

    @JvmStatic
    fun getSectionCornerRadiusDp(): Int =
        if (isInitialized()) getInt(KEY_SECTION_CORNER_RADIUS_DP, DEFAULT_SECTION_CORNER_RADIUS_DP).coerceIn(0, 28) else DEFAULT_SECTION_CORNER_RADIUS_DP

    @JvmStatic
    fun setSectionCornerRadiusDp(radiusDp: Int) = setInt(KEY_SECTION_CORNER_RADIUS_DP, radiusDp.coerceIn(0, 28))

    @JvmStatic
    fun isSystemEmoji(): Boolean =
        if (isInitialized()) getBoolean(KEY_SYSTEM_EMOJI, false) else false

    @JvmStatic
    fun setSystemEmoji(value: Boolean) = setBoolean(KEY_SYSTEM_EMOJI, value)

    @JvmStatic
    fun isPerChatThemes(): Boolean =
        if (isInitialized()) getBoolean(KEY_PER_CHAT_THEMES, true) else true

    @JvmStatic
    fun setPerChatThemes(value: Boolean) = setBoolean(KEY_PER_CHAT_THEMES, value)

    // --- Typed Stage 4: Privacy ---
    @JvmStatic
    fun isHideBotsInBlocked(): Boolean = privacyBool(KEY_HIDE_BOTS_IN_BLOCKED, false)

    @JvmStatic
    fun setHideBotsInBlocked(value: Boolean) = setBoolean(KEY_HIDE_BOTS_IN_BLOCKED, value)

    // --- Typed Stage 5.1: AI Assistant ---
    @JvmStatic
    fun isAiEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_ENABLED, false) else false

    @JvmStatic
    fun setAiEnabled(value: Boolean) = setBoolean(KEY_AI_ENABLED, value)

    @JvmStatic
    fun getAiProvider(): AiProvider =
        if (isInitialized()) AiProvider.fromKey(getString(KEY_AI_PROVIDER, AiProvider.OPENAI_COMPAT.key)) else AiProvider.OPENAI_COMPAT

    @JvmStatic
    fun setAiProvider(provider: AiProvider) = setString(KEY_AI_PROVIDER, provider.key)

    @JvmStatic
    fun getAiPreset(): AiPreset =
        if (isInitialized()) AiPreset.fromKey(getString(KEY_AI_PRESET, AiPreset.OPENAI.key)) else AiPreset.OPENAI

    @JvmStatic
    fun setAiPreset(preset: AiPreset) = setString(KEY_AI_PRESET, preset.key)

    @JvmStatic
    fun getAiBaseUrl(): String {
        val fallback = getAiPreset().defaultBaseUrl.ifEmpty { AiPreset.OPENAI.defaultBaseUrl }
        val raw = if (isInitialized()) getString(KEY_AI_BASE_URL, fallback).trim() else fallback
        return raw.ifEmpty { fallback }
    }

    @JvmStatic
    fun setAiBaseUrl(value: String) = setString(KEY_AI_BASE_URL, value.trim())

    @JvmStatic
    fun getAiApiKey(): String = getSecretValue(KEY_AI_API_KEY)

    @JvmStatic
    fun setAiApiKey(value: String) = setSecretValue(KEY_AI_API_KEY, value)

    @JvmStatic
    fun getAiModel(): String {
        val fallback = getAiPreset().defaultModel
        val raw = if (isInitialized()) getString(KEY_AI_MODEL, fallback).trim() else fallback
        return raw.ifEmpty { fallback }
    }

    @JvmStatic
    fun setAiModel(value: String) = setString(KEY_AI_MODEL, value.trim())

    @JvmStatic
    fun getAiSystemPrompt(): String {
        val raw = if (isInitialized()) getString(KEY_AI_SYSTEM_PROMPT, DEFAULT_AI_SYSTEM_PROMPT) else DEFAULT_AI_SYSTEM_PROMPT
        return raw.ifBlank { DEFAULT_AI_SYSTEM_PROMPT }
    }

    @JvmStatic
    fun setAiSystemPrompt(value: String) =
        setString(KEY_AI_SYSTEM_PROMPT, value.trim().ifEmpty { DEFAULT_AI_SYSTEM_PROMPT })

    @JvmStatic
    fun getAiTemperaturePercent(): Int =
        if (isInitialized()) getInt(KEY_AI_TEMPERATURE_PERCENT, DEFAULT_AI_TEMPERATURE_PERCENT).coerceIn(0, 200) else DEFAULT_AI_TEMPERATURE_PERCENT

    @JvmStatic
    fun setAiTemperaturePercent(value: Int) = setInt(KEY_AI_TEMPERATURE_PERCENT, value.coerceIn(0, 200))

    @JvmStatic
    fun getAiTemperature(): Float = getAiTemperaturePercent() / 100f

    @JvmStatic
    fun getAiServicesJson(): String {
        if (!isInitialized()) return ""
        val raw = getString(KEY_AI_SERVICES_JSON, "")
        val ctx = appContext
        return if (ctx != null) hydrateAiServiceKeys(ctx, raw) else raw
    }

    @JvmStatic
    fun setAiServicesJson(json: String) {
        val ctx = appContext
        val sanitized = if (ctx != null) (stripAndStoreAiServiceKeys(ctx, json) ?: json) else json
        setString(KEY_AI_SERVICES_JSON, sanitized)
    }

    @JvmStatic
    fun getAiActiveServiceId(): String =
        if (isInitialized()) getString(KEY_AI_ACTIVE_SERVICE_ID, "") else ""

    @JvmStatic
    fun setAiActiveServiceId(id: String) = setString(KEY_AI_ACTIVE_SERVICE_ID, id.trim())

    @JvmStatic
    fun isAiAutoRetryParams(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_AUTO_RETRY_PARAMS, true) else true

    @JvmStatic
    fun setAiAutoRetryParams(value: Boolean) = setBoolean(KEY_AI_AUTO_RETRY_PARAMS, value)

    @JvmStatic
    fun getAiRolesJson(): String =
        if (isInitialized()) getString(KEY_AI_ROLES_JSON, "") else ""

    @JvmStatic
    fun setAiRolesJson(json: String) = setString(KEY_AI_ROLES_JSON, json)

    @JvmStatic
    fun getAiActiveRoleId(): String =
        if (isInitialized()) getString(KEY_AI_ACTIVE_ROLE_ID, "assistant").ifBlank { "assistant" } else "assistant"

    @JvmStatic
    fun setAiActiveRoleId(id: String) = setString(KEY_AI_ACTIVE_ROLE_ID, id.trim().ifBlank { "assistant" })

    @JvmStatic
    fun getAiHistoryLimit(): Int =
        if (isInitialized()) getInt(KEY_AI_HISTORY_LIMIT, 10).coerceIn(0, 20) else 10

    @JvmStatic
    fun setAiHistoryLimit(limit: Int) = setInt(KEY_AI_HISTORY_LIMIT, limit.coerceIn(0, 20))

    @JvmStatic
    fun isAiTgEditorEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_TG_EDITOR_ENABLED, false) else false

    @JvmStatic
    fun setAiTgEditorEnabled(value: Boolean) = setBoolean(KEY_AI_TG_EDITOR_ENABLED, value)

    @JvmStatic
    fun isAiTgSummaryEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_TG_SUMMARY_ENABLED, false) else false

    @JvmStatic
    fun setAiTgSummaryEnabled(value: Boolean) = setBoolean(KEY_AI_TG_SUMMARY_ENABLED, value)

    @JvmStatic
    fun isAiStreaming(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_STREAMING, true) else true

    @JvmStatic
    fun setAiStreaming(value: Boolean) = setBoolean(KEY_AI_STREAMING, value)

    @JvmStatic
    fun isAiResponseOnly(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_RESPONSE_ONLY, false) else false

    @JvmStatic
    fun setAiResponseOnly(value: Boolean) = setBoolean(KEY_AI_RESPONSE_ONLY, value)

    @JvmStatic
    fun isAiReplyAsQuote(): Boolean =
        if (isInitialized()) getBoolean(KEY_AI_REPLY_AS_QUOTE, true) else true

    @JvmStatic
    fun setAiReplyAsQuote(value: Boolean) = setBoolean(KEY_AI_REPLY_AS_QUOTE, value)

    // --- Typed Stage 5.2: Speech (STT & TTS) ---
    @JvmStatic
    fun isSttEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_STT_ENABLED, false) else false

    @JvmStatic
    fun setSttEnabled(value: Boolean) = setBoolean(KEY_STT_ENABLED, value)

    @JvmStatic
    fun getSttEngine(): SttEngine =
        if (isInitialized()) SttEngine.fromKey(getString(KEY_STT_ENGINE, SttEngine.GROQ.key)) else SttEngine.GROQ

    @JvmStatic
    fun setSttEngine(engine: SttEngine) = setString(KEY_STT_ENGINE, engine.key)

    @JvmStatic
    fun getSttGroqApiKey(): String = getSecretValue(KEY_STT_GROQ_API_KEY)

    @JvmStatic
    fun setSttGroqApiKey(key: String) = setSecretValue(KEY_STT_GROQ_API_KEY, key)

    @JvmStatic
    fun getSttGroqModel(): SttGroqModel =
        if (isInitialized()) SttGroqModel.fromId(getString(KEY_STT_GROQ_MODEL, SttGroqModel.TURBO.id)) else SttGroqModel.TURBO

    @JvmStatic
    fun setSttGroqModel(model: SttGroqModel) = setString(KEY_STT_GROQ_MODEL, model.id)

    @JvmStatic
    fun getSttLanguage(): SttLanguage =
        if (isInitialized()) SttLanguage.fromCode(getString(KEY_STT_LANGUAGE, SttLanguage.AUTO.code)) else SttLanguage.AUTO

    @JvmStatic
    fun setSttLanguage(language: SttLanguage) = setString(KEY_STT_LANGUAGE, language.code)

    @JvmStatic
    fun getSttLocalModelPath(): String =
        if (isInitialized()) getString(KEY_STT_LOCAL_MODEL_PATH, "").trim() else ""

    @JvmStatic
    fun setSttLocalModelPath(path: String) = setString(KEY_STT_LOCAL_MODEL_PATH, path.trim())

    @JvmStatic
    fun getSttLocalModelName(): String =
        if (isInitialized()) getString(KEY_STT_LOCAL_MODEL_NAME, "").trim() else ""

    @JvmStatic
    fun setSttLocalModelName(name: String) = setString(KEY_STT_LOCAL_MODEL_NAME, name.trim())

    @JvmStatic
    fun isTtsEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_TTS_ENABLED, false) else false

    @JvmStatic
    fun setTtsEnabled(value: Boolean) = setBoolean(KEY_TTS_ENABLED, value)

    @JvmStatic
    fun getTtsVoiceName(): String =
        if (isInitialized()) getString(KEY_TTS_VOICE_NAME, "").trim() else ""

    @JvmStatic
    fun setTtsVoiceName(name: String) = setString(KEY_TTS_VOICE_NAME, name.trim())

    @JvmStatic
    fun getTtsSpeechRatePercent(): Int =
        if (isInitialized()) getInt(KEY_TTS_SPEECH_RATE_PERCENT, DEFAULT_TTS_RATE_PERCENT).coerceIn(50, 200) else DEFAULT_TTS_RATE_PERCENT

    @JvmStatic
    fun setTtsSpeechRatePercent(percent: Int) = setInt(KEY_TTS_SPEECH_RATE_PERCENT, percent.coerceIn(50, 200))

    @JvmStatic
    fun getTtsSpeechRate(): Float = getTtsSpeechRatePercent() / 100f

    @JvmStatic
    fun getTtsPitchPercent(): Int =
        if (isInitialized()) getInt(KEY_TTS_PITCH_PERCENT, DEFAULT_TTS_PITCH_PERCENT).coerceIn(50, 150) else DEFAULT_TTS_PITCH_PERCENT

    @JvmStatic
    fun setTtsPitchPercent(percent: Int) = setInt(KEY_TTS_PITCH_PERCENT, percent.coerceIn(50, 150))

    @JvmStatic
    fun getTtsPitch(): Float = getTtsPitchPercent() / 100f

    // --- Independent Ad Hiding ---
    @JvmStatic
    fun isHideAdsEnabled(): Boolean =
        if (isInitialized()) {
            when {
                contains(KEY_HIDE_ADS) -> getBoolean(KEY_HIDE_ADS, false)
                contains(KEY_LOCAL_PREMIUM_HIDE_ADS) -> getBoolean(KEY_LOCAL_PREMIUM_HIDE_ADS, false)
                else -> false
            }
        } else {
            false
        }

    @JvmStatic
    fun setHideAdsEnabled(value: Boolean) {
        setBoolean(KEY_HIDE_ADS, value)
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

    // --- Typed Stage 6: Analytics & Crashlogs ---
    @JvmStatic
    fun isAnalyticsEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_ANALYTICS_ENABLED, false) else false

    @JvmStatic
    fun setAnalyticsEnabled(value: Boolean) = setBoolean(KEY_ANALYTICS_ENABLED, value)

    @JvmStatic
    fun isTelemetryConsentShown(): Boolean =
        if (isInitialized()) getBoolean(KEY_TELEMETRY_CONSENT_SHOWN, false) else false

    @JvmStatic
    fun setTelemetryConsentShown(value: Boolean) = setBoolean(KEY_TELEMETRY_CONSENT_SHOWN, value)

    // --- Typed Stage 2: Ayu DB encryption & retention TTL ---
    @JvmStatic
    fun isAyuDbEncryptionEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_AYU_DB_ENCRYPTION_ENABLED, false) else false

    @JvmStatic
    fun setAyuDbEncryptionEnabled(value: Boolean) = setBoolean(KEY_AYU_DB_ENCRYPTION_ENABLED, value)

    @JvmStatic
    fun getAyuRetentionDays(): Int =
        if (isInitialized()) getInt(KEY_AYU_RETENTION_DAYS, DEFAULT_AYU_RETENTION_DAYS).coerceIn(0, 3650) else DEFAULT_AYU_RETENTION_DAYS

    @JvmStatic
    fun setAyuRetentionDays(days: Int) = setInt(KEY_AYU_RETENTION_DAYS, days.coerceIn(0, 3650))

    @JvmStatic
    fun getAyuLastPruneMs(): Long =
        if (isInitialized()) getLong(KEY_AYU_LAST_PRUNE_MS, 0L) else 0L

    @JvmStatic
    fun setAyuLastPruneMs(timestampMs: Long) = setLong(KEY_AYU_LAST_PRUNE_MS, timestampMs.coerceAtLeast(0L))

    @JvmStatic
    fun getAnalyticsInstallId(): String =
        if (isInitialized()) getString(KEY_ANALYTICS_INSTALL_ID, "") else ""

    @JvmStatic
    fun setAnalyticsInstallId(value: String) = setString(KEY_ANALYTICS_INSTALL_ID, value.trim())

    @JvmStatic
    fun getAnalyticsLastAppStart(): Long =
        if (isInitialized()) getLong(KEY_ANALYTICS_LAST_APP_START, 0L) else 0L

    @JvmStatic
    fun setAnalyticsLastAppStart(timestampMs: Long) = setLong(KEY_ANALYTICS_LAST_APP_START, timestampMs)

    @JvmStatic
    fun getAnalyticsLastSentDate(): String =
        if (isInitialized()) getString(KEY_ANALYTICS_LAST_SENT_DATE, "") else ""

    @JvmStatic
    fun setAnalyticsLastSentDate(utcDate: String) = setString(KEY_ANALYTICS_LAST_SENT_DATE, utcDate)

    @JvmStatic
    fun getAnalyticsLastAttemptMs(): Long =
        if (isInitialized()) getLong(KEY_ANALYTICS_LAST_ATTEMPT_MS, 0L) else 0L

    @JvmStatic
    fun setAnalyticsLastAttemptMs(timestampMs: Long) = setLong(KEY_ANALYTICS_LAST_ATTEMPT_MS, timestampMs)

    @JvmStatic
    fun getAnalyticsLastError(): String =
        if (isInitialized()) getString(KEY_ANALYTICS_LAST_ERROR, "") else ""

    @JvmStatic
    fun setAnalyticsLastError(error: String) = setString(KEY_ANALYTICS_LAST_ERROR, error)

    @JvmStatic
    fun getAnalyticsLastSource(): String =
        if (isInitialized()) getString(KEY_ANALYTICS_LAST_SOURCE, "") else ""

    @JvmStatic
    fun setAnalyticsLastSource(source: String) = setString(KEY_ANALYTICS_LAST_SOURCE, source)

    // --- Noise suppression ---
    @JvmStatic
    fun isNoiseSuppressionEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_NOISE_SUPPRESSION_ENABLED, false) else false

    @JvmStatic
    fun setNoiseSuppressionEnabled(enabled: Boolean) = setBoolean(KEY_NOISE_SUPPRESSION_ENABLED, enabled)

    @JvmStatic
    fun getNoiseSuppressionLevel(): NoiseSuppressionLevel =
        if (isInitialized()) {
            NoiseSuppressionLevel.fromKey(getString(KEY_NOISE_SUPPRESSION_LEVEL, NoiseSuppressionLevel.MEDIUM.key))
        } else {
            NoiseSuppressionLevel.MEDIUM
        }

    @JvmStatic
    fun setNoiseSuppressionLevel(level: NoiseSuppressionLevel) =
        setString(KEY_NOISE_SUPPRESSION_LEVEL, level.key)

    @JvmStatic
    fun getNoiseSuppressionStrengthPercent(): Int = getNoiseSuppressionLevel().strengthPercent

    // --- Round video front-camera screen flash ---
    @JvmStatic
    fun isRoundVideoFlashEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_ROUND_VIDEO_FLASH_ENABLED, false) else false

    @JvmStatic
    fun setRoundVideoFlashEnabled(enabled: Boolean) = setBoolean(KEY_ROUND_VIDEO_FLASH_ENABLED, enabled)

    @JvmStatic
    fun getRoundVideoFlashColor(): RoundVideoFlashColor =
        if (isInitialized()) {
            RoundVideoFlashColor.fromKey(getString(KEY_ROUND_VIDEO_FLASH_COLOR, RoundVideoFlashColor.WHITE.key))
        } else {
            RoundVideoFlashColor.WHITE
        }

    @JvmStatic
    fun setRoundVideoFlashColor(color: RoundVideoFlashColor) {
        setString(KEY_ROUND_VIDEO_FLASH_COLOR, color.key)
        setBoolean(KEY_ROUND_VIDEO_FLASH_USE_CUSTOM, false)
    }

    @JvmStatic
    fun isRoundVideoFlashUseCustom(): Boolean =
        if (isInitialized()) getBoolean(KEY_ROUND_VIDEO_FLASH_USE_CUSTOM, false) else false

    @JvmStatic
    fun getRoundVideoFlashCustomColor(): Int =
        if (isInitialized()) getInt(KEY_ROUND_VIDEO_FLASH_CUSTOM_COLOR, 0xFFFF4D9E.toInt()) else 0xFFFF4D9E.toInt()

    @JvmStatic
    fun setRoundVideoFlashCustomColor(argb: Int) {
        setInt(KEY_ROUND_VIDEO_FLASH_CUSTOM_COLOR, argb or 0xFF000000.toInt())
        setBoolean(KEY_ROUND_VIDEO_FLASH_USE_CUSTOM, true)
    }

    @JvmStatic
    fun getRoundVideoFlashEffectiveColor(): Int =
        if (isRoundVideoFlashUseCustom()) {
            getRoundVideoFlashCustomColor() or 0xFF000000.toInt()
        } else {
            getRoundVideoFlashColor().colorArgb or 0xFF000000.toInt()
        }

    @JvmStatic
    fun isNoticeDismissed(noticeId: String): Boolean {
        if (!isInitialized() || noticeId.isBlank()) return false
        val raw = getString(KEY_DISMISSED_NOTICE_IDS, "")
        if (raw.isBlank()) return false
        return raw.split('\n').contains(noticeId.trim())
    }

    @JvmStatic
    fun dismissNoticeId(noticeId: String) {
        if (!isInitialized() || noticeId.isBlank()) return
        val cur = getString(KEY_DISMISSED_NOTICE_IDS, "")
            .split('\n')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toMutableSet()
        cur.add(noticeId.trim())
        // Keep last 50 dismissed IDs
        val trimmed = if (cur.size > 50) cur.toList().takeLast(50) else cur.toList()
        setString(KEY_DISMISSED_NOTICE_IDS, trimmed.joinToString("\n"))
    }

    @JvmStatic
    fun getAnalyticsLastStatus(): String =
        if (isInitialized()) getString(KEY_ANALYTICS_LAST_STATUS, "") else ""

    @JvmStatic
    fun setAnalyticsLastStatus(status: String) = setString(KEY_ANALYTICS_LAST_STATUS, status)

    @JvmStatic
    fun isCrashUploadEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_CRASH_UPLOAD_ENABLED, false) else false

    @JvmStatic
    fun setCrashUploadEnabled(value: Boolean) = setBoolean(KEY_CRASH_UPLOAD_ENABLED, value)

    @JvmStatic
    fun getCrashLastSentFile(): String =
        if (isInitialized()) getString(KEY_CRASH_LAST_SENT_FILE, "") else ""

    @JvmStatic
    fun setCrashLastSentFile(fileName: String) = setString(KEY_CRASH_LAST_SENT_FILE, fileName.trim())

    // --- Typed Run B: Advanced Music Player ---
    @JvmStatic
    fun isPlayerAdaptiveBg(): Boolean =
        if (isInitialized()) getBoolean(KEY_PLAYER_ADAPTIVE_BG, true) else true

    @JvmStatic
    fun setPlayerAdaptiveBg(value: Boolean) = setBoolean(KEY_PLAYER_ADAPTIVE_BG, value)

    @JvmStatic
    fun isPlayerQuickBar(): Boolean =
        if (isInitialized()) getBoolean(KEY_PLAYER_QUICK_BAR, true) else true

    @JvmStatic
    fun setPlayerQuickBar(value: Boolean) = setBoolean(KEY_PLAYER_QUICK_BAR, value)

    @JvmStatic
    fun isPlayerSaveLongPos(): Boolean =
        if (isInitialized()) getBoolean(KEY_PLAYER_SAVE_LONG_POS, true) else true

    @JvmStatic
    fun setPlayerSaveLongPos(value: Boolean) = setBoolean(KEY_PLAYER_SAVE_LONG_POS, value)

    @JvmStatic
    fun getPlayerLongPosThresholdMin(): Int =
        if (isInitialized()) getInt(KEY_PLAYER_LONG_POS_THRESHOLD_MIN, 10).coerceIn(1, 30) else 10

    @JvmStatic
    fun setPlayerLongPosThresholdMin(minutes: Int) =
        setInt(KEY_PLAYER_LONG_POS_THRESHOLD_MIN, minutes.coerceIn(1, 30))

    @JvmStatic
    fun isPlayerRecapTracking(): Boolean =
        if (isInitialized()) getBoolean(KEY_PLAYER_RECAP_TRACKING, true) else true

    @JvmStatic
    fun setPlayerRecapTracking(value: Boolean) = setBoolean(KEY_PLAYER_RECAP_TRACKING, value)

    @JvmStatic
    fun isDynamicMusicPlayerEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_DYNAMIC_MUSIC_PLAYER, true) else true

    @JvmStatic
    fun setDynamicMusicPlayerEnabled(value: Boolean) = setBoolean(KEY_DYNAMIC_MUSIC_PLAYER, value)

    // --- Typed Run B: Wallet Card Customization ---
    @JvmStatic
    fun getWalletCardCustomJson(): String =
        if (isInitialized()) getString(KEY_WALLET_CARD_CUSTOM_JSON, "") else ""

    @JvmStatic
    fun setWalletCardCustomJson(json: String) = setString(KEY_WALLET_CARD_CUSTOM_JSON, json)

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

    // --- Typed Element Ordering (Dock, Drawer, Dialogs Menu / Header) ---
    private fun normalizeOrder(raw: String, defaults: List<String>): List<String> {
        if (raw.isBlank()) return defaults
        val allowed = defaults.toHashSet()
        val result = ArrayList<String>(defaults.size)
        val seen = HashSet<String>(defaults.size)
        for (part in raw.split(',')) {
            val key = part.trim()
            if (key.isNotEmpty() && allowed.contains(key) && seen.add(key)) {
                result.add(key)
            }
        }
        for (def in defaults) {
            if (seen.add(def)) {
                result.add(def)
            }
        }
        return result
    }

    @JvmStatic
    fun getDockOrderCsv(): String =
        if (isInitialized()) getString(KEY_DOCK_ORDER, DEFAULT_DOCK_ORDER.joinToString(","))
        else DEFAULT_DOCK_ORDER.joinToString(",")

    @JvmStatic
    fun getDockOrder(): List<String> = normalizeOrder(getDockOrderCsv(), DEFAULT_DOCK_ORDER)

    @JvmStatic
    fun setDockOrder(keys: List<String>) {
        val norm = normalizeOrder(keys.joinToString(","), DEFAULT_DOCK_ORDER)
        setString(KEY_DOCK_ORDER, norm.joinToString(","))
    }

    @JvmStatic
    fun resetDockOrder() = setString(KEY_DOCK_ORDER, DEFAULT_DOCK_ORDER.joinToString(","))

    @JvmStatic
    fun getDrawerOrderCsv(): String =
        if (isInitialized()) getString(KEY_DRAWER_ORDER, DEFAULT_DRAWER_ORDER.joinToString(","))
        else DEFAULT_DRAWER_ORDER.joinToString(",")

    @JvmStatic
    fun getDrawerOrder(): List<String> = normalizeOrder(getDrawerOrderCsv(), DEFAULT_DRAWER_ORDER)

    @JvmStatic
    fun setDrawerOrder(keys: List<String>) {
        val norm = normalizeOrder(keys.joinToString(","), DEFAULT_DRAWER_ORDER)
        setString(KEY_DRAWER_ORDER, norm.joinToString(","))
    }

    @JvmStatic
    fun resetDrawerOrder() = setString(KEY_DRAWER_ORDER, DEFAULT_DRAWER_ORDER.joinToString(","))

    @JvmStatic
    fun getDialogsMenuOrderCsv(): String =
        if (isInitialized()) getString(KEY_DIALOGS_MENU_ORDER, DEFAULT_DIALOGS_MENU_ORDER.joinToString(","))
        else DEFAULT_DIALOGS_MENU_ORDER.joinToString(",")

    @JvmStatic
    fun getDialogsMenuOrder(): List<String> =
        normalizeOrder(getDialogsMenuOrderCsv(), DEFAULT_DIALOGS_MENU_ORDER)

    @JvmStatic
    fun setDialogsMenuOrder(keys: List<String>) {
        val norm = normalizeOrder(keys.joinToString(","), DEFAULT_DIALOGS_MENU_ORDER)
        setString(KEY_DIALOGS_MENU_ORDER, norm.joinToString(","))
    }

    @JvmStatic
    fun resetDialogsMenuOrder() =
        setString(KEY_DIALOGS_MENU_ORDER, DEFAULT_DIALOGS_MENU_ORDER.joinToString(","))

    // --- Typed No Referral ---
    @JvmStatic
    fun isNoRefHighlightEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_NOREF_HIGHLIGHT_ENABLED, false) else false

    @JvmStatic
    fun setNoRefHighlightEnabled(value: Boolean) = setBoolean(KEY_NOREF_HIGHLIGHT_ENABLED, value)

    @JvmStatic
    fun getNoRefHighlightColor(): Int =
        if (isInitialized()) getInt(KEY_NOREF_HIGHLIGHT_COLOR, DEFAULT_NOREF_HIGHLIGHT_COLOR)
        else DEFAULT_NOREF_HIGHLIGHT_COLOR

    @JvmStatic
    fun setNoRefHighlightColor(color: Int) = setInt(KEY_NOREF_HIGHLIGHT_COLOR, color)

    @JvmStatic
    fun isNoRefAskOnOpen(): Boolean =
        if (isInitialized()) getBoolean(KEY_NOREF_ASK_ON_OPEN, true) else true

    @JvmStatic
    fun setNoRefAskOnOpen(value: Boolean) = setBoolean(KEY_NOREF_ASK_ON_OPEN, value)

    @JvmStatic
    fun isNoRefOpenBotWithoutRef(): Boolean =
        if (isInitialized()) getBoolean(KEY_NOREF_OPEN_BOT_WITHOUT_REF, true) else true

    @JvmStatic
    fun setNoRefOpenBotWithoutRef(value: Boolean) = setBoolean(KEY_NOREF_OPEN_BOT_WITHOUT_REF, value)

    @JvmStatic
    fun isNoRefOnlySelectedChats(): Boolean =
        if (isInitialized()) getBoolean(KEY_NOREF_ONLY_SELECTED_CHATS, false) else false

    @JvmStatic
    fun setNoRefOnlySelectedChats(value: Boolean) = setBoolean(KEY_NOREF_ONLY_SELECTED_CHATS, value)

    @JvmStatic
    fun getNoRefChatIds(): String =
        if (isInitialized()) getString(KEY_NOREF_CHAT_IDS, "") else ""

    @JvmStatic
    fun setNoRefChatIds(csv: String) = setString(KEY_NOREF_CHAT_IDS, csv.trim())

    // --- Typed Seasonal & Holiday decorations ---
    @JvmStatic
    fun isSeasonalDecorationsEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_SEASONAL_DECORATIONS_ENABLED, true) else true

    @JvmStatic
    fun setSeasonalDecorationsEnabled(enabled: Boolean) =
        setBooleanCommit(KEY_SEASONAL_DECORATIONS_ENABLED, enabled)

    @JvmStatic
    fun hasSeasonalCache(): Boolean =
        isInitialized() && contains(KEY_SEASONAL_MODE) && getString(KEY_SEASONAL_MODE, "").isNotBlank()

    @JvmStatic
    fun getSeasonalMode(): String =
        if (isInitialized()) getString(KEY_SEASONAL_MODE, "auto").ifBlank { "auto" } else "auto"

    @JvmStatic
    fun getSeasonalTheme(): String =
        if (isInitialized()) getString(KEY_SEASONAL_THEME, "none").ifBlank { "none" } else "none"

    @JvmStatic
    fun getSeasonalResolvedTheme(): String =
        if (isInitialized()) getString(KEY_SEASONAL_RESOLVED_THEME, "") else ""

    @JvmStatic
    fun getSeasonalLastSyncMs(): Long =
        if (isInitialized()) getLong(KEY_SEASONAL_LAST_SYNC_MS, 0L) else 0L

    @JvmStatic
    fun setSeasonalCache(mode: String, theme: String, resolvedTheme: String, syncTimeMs: Long) {
        if (!isInitialized()) return
        requirePrefs().edit()
            .putString(KEY_SEASONAL_MODE, mode.trim().lowercase())
            .putString(KEY_SEASONAL_THEME, theme.trim().lowercase())
            .putString(KEY_SEASONAL_RESOLVED_THEME, resolvedTheme.trim().lowercase())
            .putLong(KEY_SEASONAL_LAST_SYNC_MS, syncTimeMs)
            .commit()
        notifyChanged(KEY_SEASONAL_RESOLVED_THEME)
    }

    // --- Typed Global Icon Packs ---
    @JvmStatic
    fun getIconPackId(): String =
        if (isInitialized()) getString(KEY_ICON_PACK_ID, DEFAULT_ICON_PACK_ID).trim().ifEmpty { DEFAULT_ICON_PACK_ID } else DEFAULT_ICON_PACK_ID

    @JvmStatic
    fun setIconPackId(packId: String) =
        setStringCommit(KEY_ICON_PACK_ID, packId.trim().lowercase().ifEmpty { DEFAULT_ICON_PACK_ID })

    @JvmStatic
    fun isSeasonalIconsSyncEnabled(): Boolean =
        if (isInitialized()) getBoolean(KEY_SEASONAL_ICONS_SYNC, true) else true

    @JvmStatic
    fun setSeasonalIconsSyncEnabled(enabled: Boolean) =
        setBooleanCommit(KEY_SEASONAL_ICONS_SYNC, enabled)
}
