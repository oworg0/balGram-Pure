package com.balgram.pure.config

/**
 * Advanced music player configuration keys and accessors.
 *
 * Part of the Stage 4 BalgramConfig decomposition; all call sites may continue using
 * [BalgramConfig] as the backward-compatible facade.
 */
object BalgramPlayerConfig {
    // --- Run B: Advanced Music Player keys ---
    const val KEY_PLAYER_ADAPTIVE_BG = "pure_player_adaptive_bg"

    const val KEY_PLAYER_QUICK_BAR = "pure_player_quick_bar"

    const val KEY_PLAYER_SAVE_LONG_POS = "pure_player_save_long_pos"

    const val KEY_PLAYER_LONG_POS_THRESHOLD_MIN = "pure_player_long_pos_threshold_min"

    const val KEY_PLAYER_RECAP_TRACKING = "pure_player_recap_tracking"

    const val KEY_DYNAMIC_MUSIC_PLAYER = "pure_dynamic_music_player"


    // --- Typed Run B: Advanced Music Player ---
    @JvmStatic
    fun isPlayerAdaptiveBg(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_PLAYER_ADAPTIVE_BG, true) else true

    @JvmStatic
    fun setPlayerAdaptiveBg(value: Boolean) = BalgramConfigStore.setBoolean(KEY_PLAYER_ADAPTIVE_BG, value)

    @JvmStatic
    fun isPlayerQuickBar(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_PLAYER_QUICK_BAR, true) else true

    @JvmStatic
    fun setPlayerQuickBar(value: Boolean) = BalgramConfigStore.setBoolean(KEY_PLAYER_QUICK_BAR, value)

    @JvmStatic
    fun isPlayerSaveLongPos(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_PLAYER_SAVE_LONG_POS, true) else true

    @JvmStatic
    fun setPlayerSaveLongPos(value: Boolean) = BalgramConfigStore.setBoolean(KEY_PLAYER_SAVE_LONG_POS, value)

    @JvmStatic
    fun getPlayerLongPosThresholdMin(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_PLAYER_LONG_POS_THRESHOLD_MIN, 10).coerceIn(1, 30) else 10

    @JvmStatic
    fun setPlayerLongPosThresholdMin(minutes: Int) =
        BalgramConfigStore.setInt(KEY_PLAYER_LONG_POS_THRESHOLD_MIN, minutes.coerceIn(1, 30))

    @JvmStatic
    fun isPlayerRecapTracking(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_PLAYER_RECAP_TRACKING, true) else true

    @JvmStatic
    fun setPlayerRecapTracking(value: Boolean) = BalgramConfigStore.setBoolean(KEY_PLAYER_RECAP_TRACKING, value)

    @JvmStatic
    fun isDynamicMusicPlayerEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_DYNAMIC_MUSIC_PLAYER, true) else true

    @JvmStatic
    fun setDynamicMusicPlayerEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_DYNAMIC_MUSIC_PLAYER, value)

}
