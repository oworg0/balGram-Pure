package com.balgram.pure.config

/**
 * Ghost mode, Ayu history saving, retention TTL, and DB encryption settings.
 *
 * Part of the Stage 4 BalgramConfig decomposition; all call sites may continue using
 * [BalgramConfig] as the backward-compatible facade.
 */
object BalgramGhostConfig {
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


    // --- Privacy & History master switch ---
    @JvmStatic
    fun isPrivacySubsystemDisabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_PRIVACY_SUBSYSTEM_DISABLED, false) else false

    @JvmStatic
    fun setPrivacySubsystemDisabled(value: Boolean) {
        BalgramConfigStore.setBooleanCommit(KEY_PRIVACY_SUBSYSTEM_DISABLED, value)
        if (value) {
            BalgramConfigStore.setBooleanCommit(KEY_PRIVACY_ENGINE_ENABLED, false)
            BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_ENABLED, false)
        }
    }

    @JvmStatic
    fun isPrivacyEngineEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized() && !isPrivacySubsystemDisabled()) BalgramConfigStore.getBoolean(KEY_PRIVACY_ENGINE_ENABLED, true) else false

    @JvmStatic
    fun setPrivacyEngineEnabled(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_PRIVACY_ENGINE_ENABLED, value)

    private fun privacyBool(key: String, default: Boolean): Boolean =
        if (BalgramConfigStore.isInitialized() && isPrivacyEngineEnabled()) BalgramConfigStore.getBoolean(key, default) else false


    // --- Typed Ghost & History getters/setters ---
    @JvmStatic
    fun isAyuGhostEnabled(): Boolean = privacyBool(KEY_AYU_GHOST_ENABLED, false)

    @JvmStatic
    fun setAyuGhostEnabled(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_ENABLED, value)

    @JvmStatic
    fun isAyuGhostDontReadMessages(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_READ_MESSAGES, true)

    @JvmStatic
    fun setAyuGhostDontReadMessages(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_DONT_READ_MESSAGES, value)

    @JvmStatic
    fun isAyuGhostDontSendTyping(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_SEND_TYPING, true)

    @JvmStatic
    fun setAyuGhostDontSendTyping(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_DONT_SEND_TYPING, value)

    @JvmStatic
    fun isAyuGhostDontSendOnline(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_SEND_ONLINE, true)

    @JvmStatic
    fun setAyuGhostDontSendOnline(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_DONT_SEND_ONLINE, value)

    @JvmStatic
    fun isAyuGhostDontReadStories(): Boolean = privacyBool(KEY_AYU_GHOST_DONT_READ_STORIES, true)

    @JvmStatic
    fun setAyuGhostDontReadStories(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_DONT_READ_STORIES, value)

    @JvmStatic
    fun isAyuGhostAskBeforeStory(): Boolean = privacyBool(KEY_AYU_GHOST_ASK_BEFORE_STORY, true)

    @JvmStatic
    fun setAyuGhostAskBeforeStory(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_ASK_BEFORE_STORY, value)

    @JvmStatic
    fun isAyuGhostMarkReadOnInteract(): Boolean = privacyBool(KEY_AYU_GHOST_MARK_READ_ON_INTERACT, true)

    @JvmStatic
    fun setAyuGhostMarkReadOnInteract(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_MARK_READ_ON_INTERACT, value)

    @JvmStatic
    fun isAyuGhostSendSilent(): Boolean = when (getAyuGhostSilentMode()) {
        SILENT_MODE_ALWAYS -> true
        SILENT_MODE_GHOST -> isAyuGhostEnabled()
        else -> false
    }

    @JvmStatic
    fun setAyuGhostSendSilent(value: Boolean) {
        BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_SEND_SILENT, value)
        BalgramConfigStore.setInt(KEY_AYU_GHOST_SEND_SILENT_MODE, if (value) SILENT_MODE_ALWAYS else SILENT_MODE_NEVER)
    }

    @JvmStatic
    fun getAyuGhostSilentMode(): Int {
        if (!BalgramConfigStore.isInitialized()) return SILENT_MODE_NEVER
        if (BalgramConfigStore.contains(KEY_AYU_GHOST_SEND_SILENT_MODE)) {
            return BalgramConfigStore.getInt(KEY_AYU_GHOST_SEND_SILENT_MODE, SILENT_MODE_NEVER).coerceIn(0, 2)
        }
        return if (privacyBool(KEY_AYU_GHOST_SEND_SILENT, false)) SILENT_MODE_ALWAYS else SILENT_MODE_NEVER
    }

    @JvmStatic
    fun setAyuGhostSilentMode(mode: Int) {
        val m = mode.coerceIn(0, 2)
        BalgramConfigStore.setInt(KEY_AYU_GHOST_SEND_SILENT_MODE, m)
        BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_SEND_SILENT, m == SILENT_MODE_ALWAYS)
    }

    @JvmStatic
    fun isAyuGhostSendScheduled(): Boolean = privacyBool(KEY_AYU_GHOST_SEND_SCHEDULED, false)

    @JvmStatic
    fun setAyuGhostSendScheduled(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_SEND_SCHEDULED, value)

    @JvmStatic
    fun isAyuGhostAutoOffline(): Boolean = privacyBool(KEY_AYU_GHOST_AUTO_OFFLINE, true)

    @JvmStatic
    fun setAyuGhostAutoOffline(value: Boolean) = BalgramConfigStore.setBooleanCommit(KEY_AYU_GHOST_AUTO_OFFLINE, value)

    @JvmStatic
    fun getAyuGhostLockedMask(): Int = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_GHOST_LOCKED_MASK, 0) else 0

    @JvmStatic
    fun setAyuGhostLockedMask(mask: Int) = BalgramConfigStore.setInt(KEY_AYU_GHOST_LOCKED_MASK, mask)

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
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_MEDIA_CACHE_LIMIT_MB, 2048) else 2048

    @JvmStatic
    fun setAyuMediaCacheLimitMb(mb: Int) = BalgramConfigStore.setInt(KEY_AYU_MEDIA_CACHE_LIMIT_MB, mb)

    // Message history
    @JvmStatic
    fun isAyuSaveDeleted(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED, true)

    @JvmStatic
    fun setAyuSaveDeleted(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_DELETED, value)

    @JvmStatic
    fun isAyuSaveDeletedPrivate(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_PRIVATE, true)

    @JvmStatic
    fun setAyuSaveDeletedPrivate(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_DELETED_PRIVATE, value)

    @JvmStatic
    fun isAyuSaveDeletedGroups(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_GROUPS, true)

    @JvmStatic
    fun setAyuSaveDeletedGroups(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_DELETED_GROUPS, value)

    @JvmStatic
    fun isAyuSaveDeletedChannels(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_CHANNELS, true)

    @JvmStatic
    fun setAyuSaveDeletedChannels(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_DELETED_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveDeletedBotMessages(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_BOT_MESSAGES, true)

    @JvmStatic
    fun setAyuSaveDeletedBotMessages(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_DELETED_BOT_MESSAGES, value)

    @JvmStatic
    fun isAyuSaveDeletedBotChats(): Boolean = privacyBool(KEY_AYU_SAVE_DELETED_BOT_CHATS, true)

    @JvmStatic
    fun setAyuSaveDeletedBotChats(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_DELETED_BOT_CHATS, value)

    @JvmStatic
    fun getAyuDeletedExcludeMode(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_DELETED_EXCLUDE_MODE, AYU_MODE_EXCLUDE) else AYU_MODE_EXCLUDE

    @JvmStatic
    fun setAyuDeletedExcludeMode(mode: Int) = BalgramConfigStore.setInt(KEY_AYU_DELETED_EXCLUDE_MODE, if (mode == AYU_MODE_INCLUDE) AYU_MODE_INCLUDE else AYU_MODE_EXCLUDE)

    @JvmStatic
    fun isAyuSaveEdited(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED, true)

    @JvmStatic
    fun setAyuSaveEdited(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_EDITED, value)

    @JvmStatic
    fun isAyuSaveEditedPrivate(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_PRIVATE, true)

    @JvmStatic
    fun setAyuSaveEditedPrivate(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_EDITED_PRIVATE, value)

    @JvmStatic
    fun isAyuSaveEditedGroups(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_GROUPS, true)

    @JvmStatic
    fun setAyuSaveEditedGroups(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_EDITED_GROUPS, value)

    @JvmStatic
    fun isAyuSaveEditedChannels(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_CHANNELS, true)

    @JvmStatic
    fun setAyuSaveEditedChannels(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_EDITED_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveEditedBotMessages(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_BOT_MESSAGES, true)

    @JvmStatic
    fun setAyuSaveEditedBotMessages(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_EDITED_BOT_MESSAGES, value)

    @JvmStatic
    fun isAyuSaveEditedBotChats(): Boolean = privacyBool(KEY_AYU_SAVE_EDITED_BOT_CHATS, true)

    @JvmStatic
    fun setAyuSaveEditedBotChats(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_EDITED_BOT_CHATS, value)

    @JvmStatic
    fun getAyuEditedExcludeMode(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_EDITED_EXCLUDE_MODE, AYU_MODE_EXCLUDE) else AYU_MODE_EXCLUDE

    @JvmStatic
    fun setAyuEditedExcludeMode(mode: Int) = BalgramConfigStore.setInt(KEY_AYU_EDITED_EXCLUDE_MODE, if (mode == AYU_MODE_INCLUDE) AYU_MODE_INCLUDE else AYU_MODE_EXCLUDE)

    @JvmStatic
    fun isAyuSaveInArchived(): Boolean = privacyBool(KEY_AYU_SAVE_IN_ARCHIVED, true)

    @JvmStatic
    fun setAyuSaveInArchived(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_IN_ARCHIVED, value)

    // Media saving
    @JvmStatic
    fun isAyuSaveMediaPrivate(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PRIVATE, true)

    @JvmStatic
    fun setAyuSaveMediaPrivate(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_MEDIA_PRIVATE, value)

    @JvmStatic
    fun isAyuSaveMediaPublicChannels(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS, false)

    @JvmStatic
    fun setAyuSaveMediaPublicChannels(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveMediaPrivateChannels(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS, true)

    @JvmStatic
    fun setAyuSaveMediaPrivateChannels(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS, value)

    @JvmStatic
    fun isAyuSaveMediaPublicGroups(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS, false)

    @JvmStatic
    fun setAyuSaveMediaPublicGroups(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS, value)

    @JvmStatic
    fun isAyuSaveMediaPrivateGroups(): Boolean = privacyBool(KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS, true)

    @JvmStatic
    fun setAyuSaveMediaPrivateGroups(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS, value)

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
        if (!BalgramConfigStore.isInitialized()) return emptySet()
        deletedExceptionsCache?.let { return it }
        return parseDialogIdSet(BalgramConfigStore.getString(KEY_AYU_DELETED_EXCEPTIONS, "")).also {
            deletedExceptionsCache = it
        }
    }

    @JvmStatic
    fun setAyuDeletedExceptions(ids: Set<Long>) {
        deletedExceptionsCache = HashSet(ids)
        BalgramConfigStore.setString(KEY_AYU_DELETED_EXCEPTIONS, serializeDialogIdSet(ids))
    }

    @JvmStatic
    fun getAyuEditedExceptions(): Set<Long> {
        if (!BalgramConfigStore.isInitialized()) return emptySet()
        editedExceptionsCache?.let { return it }
        return parseDialogIdSet(BalgramConfigStore.getString(KEY_AYU_EDITED_EXCEPTIONS, "")).also {
            editedExceptionsCache = it
        }
    }

    @JvmStatic
    fun setAyuEditedExceptions(ids: Set<Long>) {
        editedExceptionsCache = HashSet(ids)
        BalgramConfigStore.setString(KEY_AYU_EDITED_EXCEPTIONS, serializeDialogIdSet(ids))
    }

    // Deleted appearance
    @JvmStatic
    fun isAyuReplyDeletedAsQuote(): Boolean = privacyBool(KEY_AYU_REPLY_DELETED_AS_QUOTE, true)

    @JvmStatic
    fun setAyuReplyDeletedAsQuote(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_REPLY_DELETED_AS_QUOTE, value)

    @JvmStatic
    fun getAyuDeletedAlphaPercent(): Int {
        val raw = if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_DELETED_ALPHA, DEFAULT_AYU_DELETED_ALPHA) else DEFAULT_AYU_DELETED_ALPHA
        return raw.coerceIn(30, 100)
    }

    @JvmStatic
    fun setAyuDeletedAlphaPercent(percent: Int) = BalgramConfigStore.setInt(KEY_AYU_DELETED_ALPHA, percent.coerceIn(30, 100))

    @JvmStatic
    fun getAyuDeletedAlpha(): Float = getAyuDeletedAlphaPercent() / 100f

    @JvmStatic
    fun isAyuDeletedIconInsteadOfText(): Boolean =
        when (getAyuDeletedMarkStyle()) {
            BalgramConfig.DeletedMarkStyle.TEXT, BalgramConfig.DeletedMarkStyle.NONE -> false
            else -> true
        }

    @JvmStatic
    fun setAyuDeletedIconInsteadOfText(value: Boolean) {
        setAyuDeletedMarkStyle(if (value) BalgramConfig.DeletedMarkStyle.TRASH else BalgramConfig.DeletedMarkStyle.TEXT)
    }

    @JvmStatic
    fun getAyuDeletedMarkStyle(): BalgramConfig.DeletedMarkStyle {
        if (!BalgramConfigStore.isInitialized()) return BalgramConfig.DeletedMarkStyle.TEXT
        if (BalgramConfigStore.contains(KEY_AYU_DELETED_MARK_STYLE)) {
            return BalgramConfig.DeletedMarkStyle.fromKey(BalgramConfigStore.getString(KEY_AYU_DELETED_MARK_STYLE, BalgramConfig.DeletedMarkStyle.TEXT.key))
        }
        return if (BalgramConfigStore.getBoolean(KEY_AYU_DELETED_ICON_INSTEAD_OF_TEXT, false)) {
            BalgramConfig.DeletedMarkStyle.TRASH
        } else {
            BalgramConfig.DeletedMarkStyle.TEXT
        }
    }

    @JvmStatic
    fun setAyuDeletedMarkStyle(style: BalgramConfig.DeletedMarkStyle) {
        BalgramConfigStore.setString(KEY_AYU_DELETED_MARK_STYLE, style.key)
        BalgramConfigStore.setBoolean(KEY_AYU_DELETED_ICON_INSTEAD_OF_TEXT, style != BalgramConfig.DeletedMarkStyle.TEXT && style != BalgramConfig.DeletedMarkStyle.NONE)
    }

    @JvmStatic
    fun getAyuDeletedMarkColor(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_DELETED_MARK_COLOR, DEFAULT_AYU_DELETED_MARK_COLOR) else DEFAULT_AYU_DELETED_MARK_COLOR

    @JvmStatic
    fun setAyuDeletedMarkColor(color: Int) = BalgramConfigStore.setInt(KEY_AYU_DELETED_MARK_COLOR, color)

    // Activity
    @JvmStatic
    fun isAyuSaveLastSeen(): Boolean = privacyBool(KEY_AYU_SAVE_LAST_SEEN, true)

    @JvmStatic
    fun setAyuSaveLastSeen(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_LAST_SEEN, value)

    @JvmStatic
    fun isAyuSaveReadDate(): Boolean = privacyBool(KEY_AYU_SAVE_READ_DATE, true)

    @JvmStatic
    fun setAyuSaveReadDate(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_SAVE_READ_DATE, value)

    // Protected chats
    @JvmStatic
    fun isAyuBypassNoForwards(): Boolean = privacyBool(KEY_AYU_BYPASS_NO_FORWARDS, false)

    @JvmStatic
    fun setAyuBypassNoForwards(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_BYPASS_NO_FORWARDS, value)

    // Security
    @JvmStatic
    fun isAyuHidePhoneNumber(): Boolean = privacyBool(KEY_AYU_HIDE_PHONE_NUMBER, false)

    @JvmStatic
    fun setAyuHidePhoneNumber(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_HIDE_PHONE_NUMBER, value)

    @JvmStatic
    fun getAyuBotAccount(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_BOT_ACCOUNT, DEFAULT_AYU_BOT_ACCOUNT) else DEFAULT_AYU_BOT_ACCOUNT

    @JvmStatic
    fun setAyuBotAccount(account: Int) = BalgramConfigStore.setInt(KEY_AYU_BOT_ACCOUNT, account)


    // --- Typed Stage 2: Ayu DB encryption & retention TTL ---
    @JvmStatic
    fun isAyuDbEncryptionEnabled(): Boolean =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getBoolean(KEY_AYU_DB_ENCRYPTION_ENABLED, false) else false

    @JvmStatic
    fun setAyuDbEncryptionEnabled(value: Boolean) = BalgramConfigStore.setBoolean(KEY_AYU_DB_ENCRYPTION_ENABLED, value)

    @JvmStatic
    fun getAyuRetentionDays(): Int =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getInt(KEY_AYU_RETENTION_DAYS, DEFAULT_AYU_RETENTION_DAYS).coerceIn(0, 3650) else DEFAULT_AYU_RETENTION_DAYS

    @JvmStatic
    fun setAyuRetentionDays(days: Int) = BalgramConfigStore.setInt(KEY_AYU_RETENTION_DAYS, days.coerceIn(0, 3650))

    @JvmStatic
    fun getAyuLastPruneMs(): Long =
        if (BalgramConfigStore.isInitialized()) BalgramConfigStore.getLong(KEY_AYU_LAST_PRUNE_MS, 0L) else 0L

    @JvmStatic
    fun setAyuLastPruneMs(timestampMs: Long) = BalgramConfigStore.setLong(KEY_AYU_LAST_PRUNE_MS, timestampMs.coerceAtLeast(0L))

}
