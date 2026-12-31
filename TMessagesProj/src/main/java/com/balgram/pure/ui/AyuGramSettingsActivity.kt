package com.balgram.pure.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.ayu.AyuDatabaseHelper
import com.balgram.pure.data.ayu.AyuGhostManager
import com.balgram.pure.data.ayu.AyuMediaManager
import com.balgram.pure.data.ayu.AyuMessageManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemeManager
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.UserConfig
import org.telegram.messenger.UserObject
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.CheckBox2
import org.telegram.ui.Components.LayoutHelper
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.Executors

/**
 * Rebuilt "Призрак и история" settings screen inspired by AyuGram:
 * - Clean segmented cards with explanatory text placed underneath cards (zero truncation).
 * - Compact 5-option expandable Ghost Mode row with long-press lock/pin support.
 * - Independent action toggles (read on action, scheduled +10s, silent mode selector, story prompt).
 * - Message history (Spy): deleted, edits, attachments with cache limit slider, read/last-seen dates.
 * - Compact deleted bubble preview (no clipping) + PureColorPickerDialog for label color.
 * - Privacy & database card with export, import, clear, and complete disable/purge actions.
 */
class AyuGramSettingsActivity : BaseFragment() {

    companion object {
        private const val REQUEST_EXPORT_DB = 9401
        private const val REQUEST_IMPORT_DB = 9402
        private val CACHE_LIMIT_STEPS_MB = intArrayOf(300, 1024, 2048, 5120, 16384, -1)
    }

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private val ioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-ayu-db-io").apply { isDaemon = true }
    }

    private var ghostExpanded = false
    private var deletedExpanded = false
    private var editedExpanded = false
    private var mediaExpanded = false
    private var savedMediaMask: BooleanArray? = null

    private var deletedBubble: LinearLayout? = null
    private var deletedMetaRow: LinearLayout? = null
    private var statsTextView: TextView? = null
    private var mediaUsageText: TextView? = null

    private fun rawBool(key: String, default: Boolean): Boolean =
        if (BalgramConfig.isInitialized()) BalgramConfig.getBoolean(key, default) else default

    private fun countGhostActive(): Int {
        var c = 0
        if (rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_READ_MESSAGES, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_READ_STORIES, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_SEND_ONLINE, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_SEND_TYPING, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_GHOST_AUTO_OFFLINE, true)) c++
        return c
    }

    private fun countDeletedTypesActive(): Int {
        var c = 0
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_PRIVATE, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_GROUPS, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_CHANNELS, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_BOT_MESSAGES, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_BOT_CHATS, true)) c++
        return c
    }

    private fun countEditedTypesActive(): Int {
        var c = 0
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_PRIVATE, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_GROUPS, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_CHANNELS, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_BOT_MESSAGES, true)) c++
        if (rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_BOT_CHATS, true)) c++
        return c
    }

    private fun currentMediaMask(): BooleanArray = booleanArrayOf(
        rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PRIVATE, true),
        rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS, false),
        rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS, true),
        rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS, false),
        rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS, true)
    )

    private fun applyMediaMask(mask: BooleanArray) {
        BalgramConfig.setAyuSaveMediaPrivate(mask[0])
        BalgramConfig.setAyuSaveMediaPublicChannels(mask[1])
        BalgramConfig.setAyuSaveMediaPrivateChannels(mask[2])
        BalgramConfig.setAyuSaveMediaPublicGroups(mask[3])
        BalgramConfig.setAyuSaveMediaPrivateGroups(mask[4])
    }

    private fun countMediaActive(): Int = currentMediaMask().count { it }

    private fun silentModeLabel(mode: Int): String = when (mode) {
        BalgramConfig.SILENT_MODE_GHOST -> BalgramLocale.tr("В режиме призрака", "In ghost mode")
        BalgramConfig.SILENT_MODE_ALWAYS -> BalgramLocale.tr("Всегда", "Always")
        else -> BalgramLocale.tr("Никогда", "Never")
    }

    private fun cacheLimitLabel(mb: Int): String = when {
        mb < 0 -> "∞"
        mb >= 1024 -> "${mb / 1024} GB"
        else -> "$mb MB"
    }

    private fun cacheLimitIndex(mb: Int): Int {
        val exact = CACHE_LIMIT_STEPS_MB.indexOf(mb)
        if (exact >= 0) return exact
        if (mb < 0) return CACHE_LIMIT_STEPS_MB.lastIndex
        var best = 2
        var bestDiff = Int.MAX_VALUE
        for (i in 0 until CACHE_LIMIT_STEPS_MB.lastIndex) {
            val diff = kotlin.math.abs(CACHE_LIMIT_STEPS_MB[i] - mb)
            if (diff < bestDiff) {
                bestDiff = diff
                best = i
            }
        }
        return best
    }

    private fun mediaUsageString(): String {
        val used = AndroidUtilities.formatFileSize(AyuMediaManager.getCacheSizeBytes())
        val limit = cacheLimitLabel(BalgramConfig.getAyuMediaCacheLimitMb())
        return BalgramLocale.trFmt("Занято %s из %s", "Used %s of %s", used, limit)
    }

    override fun onFragmentDestroy() {
        ioExecutor.shutdownNow()
        super.onFragmentDestroy()
    }

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Призрак и история", "Ghost & history"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Призрак и история", "Ghost & history"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 28)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    override fun onActivityResultFragment(requestCode: Int, resultCode: Int, data: Intent?) {
        if (resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        val ctx = parentActivity ?: return
        when (requestCode) {
            REQUEST_EXPORT_DB -> exportDatabaseToUri(ctx, uri)
            REQUEST_IMPORT_DB -> importDatabaseFromUri(ctx, uri)
        }
    }

    private fun launchExportDb() {
        try {
            val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "application/octet-stream"
                putExtra(Intent.EXTRA_TITLE, "balgram_history_backup.db")
            }
            startActivityForResult(intent, REQUEST_EXPORT_DB)
        } catch (_: Throwable) {
            parentActivity?.let {
                Toast.makeText(
                    it,
                    BalgramLocale.tr("Не удалось открыть сохранение файла", "Failed to open file saver"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun launchImportDb() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivityForResult(intent, REQUEST_IMPORT_DB)
        } catch (_: Throwable) {
            parentActivity?.let {
                Toast.makeText(
                    it,
                    BalgramLocale.tr("Не удалось открыть выбор файла", "Failed to open file picker"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    private fun exportDatabaseToUri(context: Context, uri: Uri) {
        ioExecutor.execute {
            val result = try {
                val dbFile: File = context.applicationContext.getDatabasePath(AyuDatabaseHelper.DB_NAME)
                if (!dbFile.exists() || dbFile.length() == 0L) {
                    Result.failure(IllegalStateException(BalgramLocale.tr("База данных пуста", "Database is empty")))
                } else {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(dbFile).use { input ->
                            input.copyTo(out)
                        }
                    } ?: throw IllegalStateException("Cannot open output stream")
                    Result.success(dbFile.length())
                }
            } catch (t: Throwable) {
                Result.failure(t)
            }
            AndroidUtilities.runOnUIThread {
                if (parentActivity == null) return@runOnUIThread
                result.onSuccess { bytes ->
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt(
                            "База экспортирована (%s)",
                            "Database exported (%s)",
                            AndroidUtilities.formatFileSize(bytes)
                        ),
                        Toast.LENGTH_SHORT
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: BalgramLocale.tr("Ошибка экспорта базы данных", "Database export failed"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun importDatabaseFromUri(context: Context, uri: Uri) {
        ioExecutor.execute {
            val result = try {
                val appCtx = context.applicationContext
                val dbFile = appCtx.getDatabasePath(AyuDatabaseHelper.DB_NAME)
                val tmpFile = File(appCtx.cacheDir, "ayu_import_tmp.db")
                appCtx.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(tmpFile).use { out ->
                        input.copyTo(out)
                    }
                } ?: throw IllegalStateException("Cannot open input stream")

                // Basic SQLite header check: "SQLite format 3\u0000"
                val header = ByteArray(16)
                FileInputStream(tmpFile).use { it.read(header) }
                val sig = String(header, 0, 15, Charsets.US_ASCII)
                if (sig != "SQLite format 3") {
                    tmpFile.delete()
                    throw IllegalArgumentException(
                        BalgramLocale.tr("Файл не является базой данных SQLite", "Selected file is not a valid SQLite database")
                    )
                }

                dbFile.parentFile?.mkdirs()
                FileInputStream(tmpFile).use { input ->
                    FileOutputStream(dbFile).use { out ->
                        input.copyTo(out)
                    }
                }
                tmpFile.delete()
                Result.success(dbFile.length())
            } catch (t: Throwable) {
                Result.failure(t)
            }
            AndroidUtilities.runOnUIThread {
                if (parentActivity == null) return@runOnUIThread
                result.onSuccess {
                    statsTextView?.text = buildStatsText()
                    Toast.makeText(
                        context,
                        BalgramLocale.tr(
                            "База импортирована. Перезапустите приложение для применения.",
                            "Database imported. Restart the app to reload."
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                }.onFailure { err ->
                    Toast.makeText(
                        context,
                        err.message ?: BalgramLocale.tr("Ошибка импорта базы данных", "Database import failed"),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun modeText(mode: Int): String =
        if (mode == BalgramConfig.AYU_MODE_INCLUDE) {
            BalgramLocale.tr("Только выбранные", "Only selected")
        } else {
            BalgramLocale.tr("Кроме выбранных", "All except selected")
        }

    private fun botAccountLabel(): String {
        val acc = BalgramConfig.getAyuBotAccount()
        if (acc < 0) return BalgramLocale.tr("Текущий", "Current")
        val uc = UserConfig.getInstance(acc)
        return if (uc.isClientActivated && uc.currentUser != null) {
            "${acc + 1}. ${UserObject.getUserName(uc.currentUser)}"
        } else {
            BalgramLocale.trFmt("Аккаунт #%d", "Account #%d", acc + 1)
        }
    }

    private fun buildStatsText(): String {
        val stats = AyuMessageManager.getStats()
        val mediaSize = AndroidUtilities.formatFileSize(AyuMediaManager.getCacheSizeBytes())
        val mediaCount = AyuMediaManager.getCacheFileCount()
        return BalgramLocale.trFmt(
            "Удалённых: %d · Правок: %d\nДат визита: %d · Прочтений: %d · Вложения: %d (%s)",
            "Deleted: %d · Edits: %d\nLast seen: %d · Read dates: %d · Media: %d (%s)",
            stats.deletedCount,
            stats.editedCount,
            stats.activityCount,
            stats.readDatesCount,
            mediaCount,
            mediaSize
        )
    }

    /**
     * Compact bubble preview on a clean tinted card surface (zero text clipping).
     */
    private fun createCompactDeletedPreview(context: Context): LinearLayout {
        val palette = PureThemeManager.getActivePalette()
        val isDark = BalgramSettingsUi.isDark()
        val accent = BalgramSettingsUi.accentColor()
        val baseBg = palette?.background ?: BalgramSettingsUi.screenBackgroundColor()
        val backdrop = PureThemePalette.mix(baseBg, accent, if (isDark) 0.14f else 0.06f)
        val inBg = palette?.inBubble ?: Theme.getColor(Theme.key_chat_inBubble)
        val inText = palette?.inBubbleText ?: Theme.getColor(Theme.key_chat_messageTextIn)
        val bubbleRadius = if (BalgramSettingsUi.isOldClassic()) 8f else 16f
        val tailRadius = if (BalgramSettingsUi.isOldClassic()) 2f else 5f

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = PureDrawableFactory.createRoundedRect(backdrop, 14f)
            setPadding(AndroidUtilities.dp(14f), AndroidUtilities.dp(12f), AndroidUtilities.dp(14f), AndroidUtilities.dp(12f))
        }

        val delBubble = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = PureDrawableFactory.createRoundedRect(inBg, bubbleRadius, bubbleRadius, bubbleRadius, tailRadius)
            setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(8f), AndroidUtilities.dp(12f), AndroidUtilities.dp(7f))
            addView(TextView(context).apply {
                text = BalgramLocale.tr("Удалённое сообщение сохранено", "Deleted message saved")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                setTextColor(inText)
                maxLines = 2
            })
        }
        val delMeta = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
        }
        deletedMetaRow = delMeta
        delBubble.addView(
            delMeta,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                gravity = Gravity.END
                topMargin = AndroidUtilities.dp(4f)
            }
        )
        deletedBubble = delBubble
        container.addView(
            delBubble,
            LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.START)
        )
        updateDeletedPreview(context)
        return container
    }

    private fun updateDeletedPreview(context: Context) {
        val textSecondary = BalgramSettingsUi.textSecondary()
        val saveDeleted = BalgramConfig.isAyuSaveDeleted()
        val delColor = BalgramConfig.getAyuDeletedMarkColor()
        val delAlpha = BalgramConfig.getAyuDeletedAlphaPercent() / 100f
        val markStyle = BalgramConfig.getAyuDeletedMarkStyle()

        deletedBubble?.alpha = if (saveDeleted) delAlpha else 0.4f
        deletedMetaRow?.let { meta ->
            meta.removeAllViews()
            if (saveDeleted) {
                when (markStyle) {
                    BalgramConfig.DeletedMarkStyle.NONE -> {}
                    BalgramConfig.DeletedMarkStyle.TEXT -> {
                        meta.addView(TextView(context).apply {
                            text = BalgramLocale.tr("удалено", "deleted")
                            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f)
                            typeface = AndroidUtilities.bold()
                            setTextColor(delColor)
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                            rightMargin = AndroidUtilities.dp(5f)
                        })
                    }
                    else -> {
                        val iconView = View(context).apply {
                            background = AyuMessageManager.DeletedMarkDrawable(markStyle, AndroidUtilities.dp(12f), delColor)
                        }
                        meta.addView(iconView, LinearLayout.LayoutParams(AndroidUtilities.dp(12f), AndroidUtilities.dp(12f)).apply {
                            rightMargin = AndroidUtilities.dp(4f)
                        })
                    }
                }
            }
            meta.addView(TextView(context).apply {
                text = "14:20"
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 10.5f)
                setTextColor(PureThemeManager.getActivePalette()?.inBubbleSecondary ?: textSecondary)
            })
        }
        statsTextView?.text = buildStatsText()
        mediaUsageText?.text = mediaUsageString()
    }

    private fun createGhostCheckRow(
        context: Context,
        title: String,
        checked: Boolean,
        lockBit: Int,
        showDivider: Boolean,
        onToggle: (Boolean) -> Unit
    ): LinearLayout {
        var isChecked = checked
        var isLocked = BalgramConfig.isAyuGhostOptionLocked(lockBit)
        val accent = BalgramSettingsUi.accentColor()

        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = AndroidUtilities.dp(50f)
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(10f), AndroidUtilities.dp(16f), AndroidUtilities.dp(10f))
        }
        val cb = CheckBox2(context, 21).apply {
            setColor(Theme.key_checkboxSquareBackground, Theme.key_checkboxSquareBackground, Theme.key_checkboxCheck)
            setChecked(isChecked, false)
            isClickable = false
            isFocusable = false
        }
        row.addView(cb, LinearLayout.LayoutParams(AndroidUtilities.dp(24f), AndroidUtilities.dp(24f)).apply {
            rightMargin = AndroidUtilities.dp(14f)
        })
        row.addView(TextView(context).apply {
            text = title
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_TITLE_SP)
            setTextColor(BalgramSettingsUi.textPrimary())
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))

        val lockTag = BalgramSettingsUi.createTag(
            context = context,
            text = BalgramLocale.tr("ЗАКР.", "PIN"),
            bgColor = PureThemePalette.withAlpha(accent, if (BalgramSettingsUi.isDark()) 0x28 else 0x16),
            textColor = accent
        ).apply {
            visibility = if (isLocked) View.VISIBLE else View.GONE
        }
        row.addView(lockTag, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = AndroidUtilities.dp(8f)
        })

        wrap.setOnClickListener {
            if (isLocked) {
                wrap.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                Toast.makeText(
                    context,
                    BalgramLocale.tr(
                        "Опция зафиксирована. Удерживайте, чтобы снять фиксацию.",
                        "Option is locked. Long-press to unlock."
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                return@setOnClickListener
            }
            wrap.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            isChecked = !isChecked
            cb.setChecked(isChecked, true)
            onToggle(isChecked)
        }
        wrap.setOnLongClickListener {
            wrap.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            isLocked = BalgramConfig.toggleAyuGhostOptionLocked(lockBit)
            lockTag.visibility = if (isLocked) View.VISIBLE else View.GONE
            Toast.makeText(
                context,
                if (isLocked) {
                    BalgramLocale.tr("Значение зафиксировано", "Value pinned")
                } else {
                    BalgramLocale.tr("Фиксация снята", "Value unpinned")
                },
                Toast.LENGTH_SHORT
            ).show()
            true
        }

        wrap.addView(row)
        if (showDivider) {
            wrap.addView(BalgramSettingsUi.createDivider(context, 54f))
        }
        return wrap
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Призрак и история", "Ghost & history"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val masterEnabled = BalgramConfig.isPrivacyEngineEnabled()

        // Master module switch (single place inside this tab, explanation cleanly underneath)
        val masterCard = BalgramSettingsUi.createCard(context)
        masterCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Модуль «Призрак и история»", "Ghost & history module"),
                checked = masterEnabled,
                showDivider = false
            ) { on ->
                val wasHideOnline = AyuGhostManager.shouldHideOwnOnline()
                BalgramConfig.setPrivacyEngineEnabled(on)
                val nowHideOnline = AyuGhostManager.shouldHideOwnOnline()
                if (wasHideOnline != nowHideOnline) {
                    AyuGhostManager.onGhostModeStateChanged(nowHideOnline)
                }
                AyuMessageManager.notifyPhoneVisibilityChanged()
                rebuildUi(context)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, masterCard, topDp = 8f)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Выключение временно останавливает все перехваты без удаления локальной базы данных.",
                    "Turning off pauses all hooks without deleting your local database."
                ),
                topDp = 6f,
                bottomDp = 4f
            )
        )

        // Dependent view refs
        lateinit var mediaExpandable: BalgramSettingsUi.ExpandableSwitchRow
        lateinit var archiveSwitchRow: LinearLayout
        lateinit var appearHeader: TextView
        lateinit var appearCard: LinearLayout

        fun syncHistoryLocks() {
            val saveDel = masterEnabled && rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED, true)
            val saveEd = masterEnabled && rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED, true)
            BalgramSettingsUi.setSectionEnabled(mediaExpandable.root, saveDel)
            BalgramSettingsUi.setSectionEnabled(archiveSwitchRow, saveDel || saveEd)
            BalgramSettingsUi.setSectionEnabled(appearHeader, saveDel)
            BalgramSettingsUi.setSectionEnabled(appearCard, saveDel)
        }

        // 1. Секция «Режим Призрака»
        val ghostHeader = BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Режим Призрака", "Ghost Mode"), topDp = 12f)
        container.addView(ghostHeader)
        BalgramSettingsUi.setSectionEnabled(ghostHeader, masterEnabled)

        val ghostMainCard = BalgramSettingsUi.createCard(context)
        var ghostRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val ghostRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Режим призрака", "Ghost mode"),
            counterText = "${countGhostActive()}/5",
            checked = rawBool(BalgramConfig.KEY_AYU_GHOST_ENABLED, false),
            expandedInitial = ghostExpanded,
            showDivider = false,
            onExpandedChanged = { ghostExpanded = it },
            onCheckedChanged = { on ->
                val wasHideOnline = AyuGhostManager.shouldHideOwnOnline()
                BalgramConfig.setAyuGhostEnabled(on)
                val nowHideOnline = AyuGhostManager.shouldHideOwnOnline()
                if (wasHideOnline != nowHideOnline) {
                    AyuGhostManager.onGhostModeStateChanged(nowHideOnline)
                }
            }
        ) { body ->
            body.addView(
                createGhostCheckRow(
                    context = context,
                    title = BalgramLocale.tr("Не читать сообщения", "Don't read messages"),
                    checked = rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_READ_MESSAGES, true),
                    lockBit = 0,
                    showDivider = true
                ) {
                    BalgramConfig.setAyuGhostDontReadMessages(it)
                    ghostRowRef?.updateCounter("${countGhostActive()}/5")
                }
            )
            body.addView(
                createGhostCheckRow(
                    context = context,
                    title = BalgramLocale.tr("Не читать истории", "Don't read stories"),
                    checked = rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_READ_STORIES, true),
                    lockBit = 1,
                    showDivider = true
                ) {
                    BalgramConfig.setAyuGhostDontReadStories(it)
                    ghostRowRef?.updateCounter("${countGhostActive()}/5")
                }
            )
            body.addView(
                createGhostCheckRow(
                    context = context,
                    title = BalgramLocale.tr("Не отправлять «онлайн»", "Don't send online"),
                    checked = rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_SEND_ONLINE, true),
                    lockBit = 2,
                    showDivider = true
                ) {
                    val wasHideOnline = AyuGhostManager.shouldHideOwnOnline()
                    BalgramConfig.setAyuGhostDontSendOnline(it)
                    val nowHideOnline = AyuGhostManager.shouldHideOwnOnline()
                    if (wasHideOnline != nowHideOnline) {
                        AyuGhostManager.onGhostModeStateChanged(nowHideOnline)
                    }
                    ghostRowRef?.updateCounter("${countGhostActive()}/5")
                }
            )
            body.addView(
                createGhostCheckRow(
                    context = context,
                    title = BalgramLocale.tr("Не отправлять «печатает»", "Don't send typing"),
                    checked = rawBool(BalgramConfig.KEY_AYU_GHOST_DONT_SEND_TYPING, true),
                    lockBit = 3,
                    showDivider = true
                ) {
                    BalgramConfig.setAyuGhostDontSendTyping(it)
                    ghostRowRef?.updateCounter("${countGhostActive()}/5")
                }
            )
            body.addView(
                createGhostCheckRow(
                    context = context,
                    title = BalgramLocale.tr("Автоматический «офлайн»", "Auto offline"),
                    checked = rawBool(BalgramConfig.KEY_AYU_GHOST_AUTO_OFFLINE, true),
                    lockBit = 4,
                    showDivider = false
                ) {
                    BalgramConfig.setAyuGhostAutoOffline(it)
                    ghostRowRef?.updateCounter("${countGhostActive()}/5")
                }
            )
        }
        ghostRowRef = ghostRow
        ghostMainCard.addView(ghostRow.root)
        BalgramSettingsUi.setSectionEnabled(ghostMainCard, masterEnabled)
        BalgramSettingsUi.addCardWithEdges(container, ghostMainCard)
        val ghostHint = BalgramSettingsUi.createHintText(
            context,
            BalgramLocale.tr(
                "Значок призрака появится в шапке списка чатов. Удерживайте опцию внутри, чтобы зафиксировать её значение.",
                "Ghost icon appears in the chat list header. Long-press any option inside to pin its value."
            ),
            topDp = 6f,
            bottomDp = 8f
        )
        BalgramSettingsUi.setSectionEnabled(ghostHint, masterEnabled)
        container.addView(ghostHint)

        // Independent ghost behaviors
        val readOnActionCard = BalgramSettingsUi.createCard(context)
        readOnActionCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Читать при действиях", "Mark read on action"),
                checked = rawBool(BalgramConfig.KEY_AYU_GHOST_MARK_READ_ON_INTERACT, true),
                showDivider = false
            ) { BalgramConfig.setAyuGhostMarkReadOnInteract(it) }
        )
        BalgramSettingsUi.setSectionEnabled(readOnActionCard, masterEnabled)
        BalgramSettingsUi.addCardWithEdges(container, readOnActionCard)
        val readOnActionHint = BalgramSettingsUi.createHintText(
            context,
            BalgramLocale.tr(
                "Автоматически читает сообщение при отправке нового или при реакции.",
                "Automatically marks a message as read when you send a reply or react."
            ),
            topDp = 5f,
            bottomDp = 8f
        )
        BalgramSettingsUi.setSectionEnabled(readOnActionHint, masterEnabled)
        container.addView(readOnActionHint)

        val schedCard = BalgramSettingsUi.createCard(context)
        schedCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Использовать отложку", "Use scheduled messages"),
                checked = rawBool(BalgramConfig.KEY_AYU_GHOST_SEND_SCHEDULED, false),
                showDivider = false
            ) { BalgramConfig.setAyuGhostSendScheduled(it) }
        )
        BalgramSettingsUi.setSectionEnabled(schedCard, masterEnabled)
        BalgramSettingsUi.addCardWithEdges(container, schedCard)
        val schedHint = BalgramSettingsUi.createHintText(
            context,
            BalgramLocale.tr(
                "Отправляет сообщения с задержкой ~10–12 сек. без выхода в сеть.",
                "Sends messages via a ~10–12 sec schedule without appearing online."
            ),
            topDp = 5f,
            bottomDp = 8f
        )
        BalgramSettingsUi.setSectionEnabled(schedHint, masterEnabled)
        container.addView(schedHint)

        val ghostExtraCard = BalgramSettingsUi.createCard(context)
        val curSilentMode = BalgramConfig.getAyuGhostSilentMode()
        ghostExtraCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Отправлять без звука", "Send silently"),
                value = silentModeLabel(curSilentMode),
                valueColor = accent,
                showDivider = true
            ) {
                val labels = arrayOf(
                    silentModeLabel(BalgramConfig.SILENT_MODE_NEVER),
                    silentModeLabel(BalgramConfig.SILENT_MODE_GHOST),
                    silentModeLabel(BalgramConfig.SILENT_MODE_ALWAYS)
                )
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Отправлять без звука", "Send silently"),
                    labels,
                    curSilentMode
                ) { which ->
                    BalgramConfig.setAyuGhostSilentMode(which)
                    rebuildUi(context)
                }
            }
        )
        ghostExtraCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Предлагать призрака для сторис", "Suggest ghost for stories"),
                checked = rawBool(BalgramConfig.KEY_AYU_GHOST_ASK_BEFORE_STORY, true),
                showDivider = false
            ) { BalgramConfig.setAyuGhostAskBeforeStory(it) }
        )
        BalgramSettingsUi.setSectionEnabled(ghostExtraCard, masterEnabled)
        BalgramSettingsUi.addCardWithEdges(container, ghostExtraCard)

        // 2. Секция «История сообщений (Шпион)»
        val historyHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("История сообщений (Шпион)", "Message history (Spy)")
        )
        container.addView(historyHeader)
        BalgramSettingsUi.setSectionEnabled(historyHeader, masterEnabled)

        val historyCard = BalgramSettingsUi.createCard(context)

        var deletedRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val deletedRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Сохранять удалённые", "Save deleted messages"),
            counterText = "${countDeletedTypesActive()}/5",
            checked = rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED, true),
            expandedInitial = deletedExpanded,
            showDivider = true,
            onExpandedChanged = { deletedExpanded = it },
            onCheckedChanged = { on ->
                BalgramConfig.setAyuSaveDeleted(on)
                updateDeletedPreview(context)
                syncHistoryLocks()
            }
        ) { body ->
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Личные чаты", "Private chats"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_PRIVATE, true), showDivider = true) {
                BalgramConfig.setAyuSaveDeletedPrivate(it); deletedRowRef?.updateCounter("${countDeletedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Группы", "Groups"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_GROUPS, true), showDivider = true) {
                BalgramConfig.setAyuSaveDeletedGroups(it); deletedRowRef?.updateCounter("${countDeletedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Каналы", "Channels"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_CHANNELS, true), showDivider = true) {
                BalgramConfig.setAyuSaveDeletedChannels(it); deletedRowRef?.updateCounter("${countDeletedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Сообщения ботов", "Bot messages"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_BOT_MESSAGES, true), showDivider = true) {
                BalgramConfig.setAyuSaveDeletedBotMessages(it); deletedRowRef?.updateCounter("${countDeletedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Чаты с ботами", "Bot chats"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_DELETED_BOT_CHATS, true), showDivider = true) {
                BalgramConfig.setAyuSaveDeletedBotChats(it); deletedRowRef?.updateCounter("${countDeletedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Режим исключений", "Exception mode"),
                value = modeText(BalgramConfig.getAyuDeletedExcludeMode()),
                valueColor = accent,
                showDivider = true
            ) {
                val next = if (BalgramConfig.getAyuDeletedExcludeMode() == BalgramConfig.AYU_MODE_EXCLUDE) {
                    BalgramConfig.AYU_MODE_INCLUDE
                } else BalgramConfig.AYU_MODE_EXCLUDE
                BalgramConfig.setAyuDeletedExcludeMode(next)
                rebuildUi(context)
            })
            body.addView(BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Управление исключениями", "Manage exceptions"),
                value = BalgramConfig.getAyuDeletedExceptions().size.toString(),
                valueColor = accent,
                showDivider = false
            ) { presentFragment(AyuChatExceptionsActivity(isForEdited = false)) })
        }
        deletedRowRef = deletedRow
        historyCard.addView(deletedRow.root)

        var editedRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val editedRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("История правок", "Edit history"),
            counterText = "${countEditedTypesActive()}/5",
            checked = rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED, true),
            expandedInitial = editedExpanded,
            showDivider = true,
            onExpandedChanged = { editedExpanded = it },
            onCheckedChanged = { on ->
                BalgramConfig.setAyuSaveEdited(on)
                syncHistoryLocks()
            }
        ) { body ->
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Личные чаты", "Private chats"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_PRIVATE, true), showDivider = true) {
                BalgramConfig.setAyuSaveEditedPrivate(it); editedRowRef?.updateCounter("${countEditedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Группы", "Groups"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_GROUPS, true), showDivider = true) {
                BalgramConfig.setAyuSaveEditedGroups(it); editedRowRef?.updateCounter("${countEditedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Каналы", "Channels"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_CHANNELS, true), showDivider = true) {
                BalgramConfig.setAyuSaveEditedChannels(it); editedRowRef?.updateCounter("${countEditedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Сообщения ботов", "Bot messages"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_BOT_MESSAGES, true), showDivider = true) {
                BalgramConfig.setAyuSaveEditedBotMessages(it); editedRowRef?.updateCounter("${countEditedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Чаты с ботами", "Bot chats"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_EDITED_BOT_CHATS, true), showDivider = true) {
                BalgramConfig.setAyuSaveEditedBotChats(it); editedRowRef?.updateCounter("${countEditedTypesActive()}/5")
            })
            body.addView(BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Режим исключений", "Exception mode"),
                value = modeText(BalgramConfig.getAyuEditedExcludeMode()),
                valueColor = accent,
                showDivider = true
            ) {
                val next = if (BalgramConfig.getAyuEditedExcludeMode() == BalgramConfig.AYU_MODE_EXCLUDE) {
                    BalgramConfig.AYU_MODE_INCLUDE
                } else BalgramConfig.AYU_MODE_EXCLUDE
                BalgramConfig.setAyuEditedExcludeMode(next)
                rebuildUi(context)
            })
            body.addView(BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Управление исключениями", "Manage exceptions"),
                value = BalgramConfig.getAyuEditedExceptions().size.toString(),
                valueColor = accent,
                showDivider = false
            ) { presentFragment(AyuChatExceptionsActivity(isForEdited = true)) })
        }
        editedRowRef = editedRow
        historyCard.addView(editedRow.root)

        var mediaRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        mediaExpandable = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Сохранять вложения", "Save attachments"),
            counterText = "${countMediaActive()}/5",
            checked = countMediaActive() > 0,
            expandedInitial = mediaExpanded,
            showDivider = true,
            onExpandedChanged = { mediaExpanded = it },
            onCheckedChanged = { on ->
                if (!on) {
                    val prev = currentMediaMask()
                    if (prev.any { it }) savedMediaMask = prev
                    applyMediaMask(booleanArrayOf(false, false, false, false, false))
                } else {
                    val restore = savedMediaMask?.takeIf { it.any { b -> b } }
                        ?: booleanArrayOf(true, false, true, false, true)
                    applyMediaMask(restore)
                }
                mediaRowRef?.updateCounter("${countMediaActive()}/5")
                rebuildUi(context)
            }
        ) { body ->
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Личные чаты", "Private chats"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PRIVATE, true), showDivider = true) {
                BalgramConfig.setAyuSaveMediaPrivate(it); val c = countMediaActive(); mediaRowRef?.updateCounter("$c/5")
                if (c == 0) mediaRowRef?.setChecked(false, animate = true, notify = false)
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Публичные каналы", "Public channels"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PUBLIC_CHANNELS, false), showDivider = true) {
                BalgramConfig.setAyuSaveMediaPublicChannels(it); val c = countMediaActive(); mediaRowRef?.updateCounter("$c/5")
                if (c == 0) mediaRowRef?.setChecked(false, animate = true, notify = false)
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Частные каналы", "Private channels"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PRIVATE_CHANNELS, true), showDivider = true) {
                BalgramConfig.setAyuSaveMediaPrivateChannels(it); val c = countMediaActive(); mediaRowRef?.updateCounter("$c/5")
                if (c == 0) mediaRowRef?.setChecked(false, animate = true, notify = false)
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Публичные группы", "Public groups"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PUBLIC_GROUPS, false), showDivider = true) {
                BalgramConfig.setAyuSaveMediaPublicGroups(it); val c = countMediaActive(); mediaRowRef?.updateCounter("$c/5")
                if (c == 0) mediaRowRef?.setChecked(false, animate = true, notify = false)
            })
            body.addView(BalgramSettingsUi.createSwitchRow(context, BalgramLocale.tr("Частные группы", "Private groups"), checked = rawBool(BalgramConfig.KEY_AYU_SAVE_MEDIA_PRIVATE_GROUPS, true), showDivider = true) {
                BalgramConfig.setAyuSaveMediaPrivateGroups(it); val c = countMediaActive(); mediaRowRef?.updateCounter("$c/5")
                if (c == 0) mediaRowRef?.setChecked(false, animate = true, notify = false)
            })

            // Cache limit stepped slider
            val limitWrap = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(12f), AndroidUtilities.dp(16f), AndroidUtilities.dp(12f))
            }
            val limitHeader = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            limitHeader.addView(TextView(context).apply {
                text = BalgramLocale.tr("Лимит кэша", "Cache limit")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
                setTextColor(BalgramSettingsUi.textPrimary())
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val curLimitMb = BalgramConfig.getAyuMediaCacheLimitMb()
            val limitValTv = TextView(context).apply {
                text = cacheLimitLabel(curLimitMb)
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(accent)
            }
            limitHeader.addView(limitValTv)
            limitWrap.addView(limitHeader)

            val usageTv = TextView(context).apply {
                text = mediaUsageString()
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                setTextColor(BalgramSettingsUi.textSecondary())
            }
            mediaUsageText = usageTv
            limitWrap.addView(usageTv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(2f)
            })

            val seek = SeekBar(context).apply {
                max = CACHE_LIMIT_STEPS_MB.lastIndex
                progress = cacheLimitIndex(curLimitMb)
                progressTintList = android.content.res.ColorStateList.valueOf(accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(accent)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        val mb = CACHE_LIMIT_STEPS_MB[progress.coerceIn(0, CACHE_LIMIT_STEPS_MB.lastIndex)]
                        BalgramConfig.setAyuMediaCacheLimitMb(mb)
                        limitValTv.text = cacheLimitLabel(mb)
                        usageTv.text = mediaUsageString()
                    }
                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                })
            }
            limitWrap.addView(seek, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(6f)
            })
            body.addView(limitWrap)
        }
        mediaRowRef = mediaExpandable
        historyCard.addView(mediaExpandable.root)

        archiveSwitchRow = BalgramSettingsUi.createSwitchRow(
            context = context,
            title = BalgramLocale.tr("Сохранять в архиве", "Save in archived chats"),
            checked = rawBool(BalgramConfig.KEY_AYU_SAVE_IN_ARCHIVED, true),
            showDivider = true
        ) { BalgramConfig.setAyuSaveInArchived(it) }
        historyCard.addView(archiveSwitchRow)

        historyCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Сохранять дату чтения", "Save read date"),
                checked = rawBool(BalgramConfig.KEY_AYU_SAVE_READ_DATE, true),
                showDivider = true
            ) { BalgramConfig.setAyuSaveReadDate(it) }
        )
        historyCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Сохранять последний онлайн", "Save last seen"),
                checked = rawBool(BalgramConfig.KEY_AYU_SAVE_LAST_SEEN, true),
                showDivider = false
            ) { BalgramConfig.setAyuSaveLastSeen(it) }
        )
        BalgramSettingsUi.setSectionEnabled(historyCard, masterEnabled)
        BalgramSettingsUi.addCardWithEdges(container, historyCard)
        val spyHint = BalgramSettingsUi.createHintText(
            context,
            BalgramLocale.tr(
                "Фиксирует время прочтения исходящих и последний онлайн скрытых контактов локально на устройстве.",
                "Records outgoing read timestamps and last-seen times of hidden contacts locally on this device."
            ),
            topDp = 6f,
            bottomDp = 4f
        )
        BalgramSettingsUi.setSectionEnabled(spyHint, masterEnabled)
        container.addView(spyHint)

        // 3. Секция «Оформление удалённых»
        appearHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Оформление удалённых", "Deleted appearance")
        )
        container.addView(appearHeader)

        appearCard = BalgramSettingsUi.createCard(context)
        val previewBox = createCompactDeletedPreview(context)
        val previewWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(12f), AndroidUtilities.dp(12f), AndroidUtilities.dp(12f), AndroidUtilities.dp(12f))
            addView(previewBox, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        }
        BalgramSettingsUi.markSegmentRow(previewWrap)
        appearCard.addView(previewWrap)
        appearCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Метка удалённых", "Deleted label"),
                value = BalgramConfig.getAyuDeletedMarkStyle().title,
                valueColor = accent,
                showDivider = true
            ) {
                val styles = BalgramConfig.DeletedMarkStyle.values()
                val labels = styles.map { it.title }.toTypedArray()
                val currentIdx = styles.indexOf(BalgramConfig.getAyuDeletedMarkStyle()).coerceAtLeast(0)
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Метка удалённых", "Deleted label"),
                    labels,
                    currentIdx
                ) { which ->
                    BalgramConfig.setAyuDeletedMarkStyle(styles[which])
                    updateDeletedPreview(context)
                    rebuildUi(context)
                }
            }
        )
        appearCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Непрозрачность удалённых", "Deleted opacity"),
                value = "${BalgramConfig.getAyuDeletedAlphaPercent()}%",
                valueColor = accent,
                showDivider = true
            ) {
                AyuDialogs.showDeletedAlphaDialog(context, BalgramConfig.getAyuDeletedAlphaPercent()) { percent ->
                    BalgramConfig.setAyuDeletedAlphaPercent(percent)
                    updateDeletedPreview(context)
                    rebuildUi(context)
                }
            }
        )
        appearCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Цвет метки", "Label color"),
                value = AyuDialogs.formatHexColor(BalgramConfig.getAyuDeletedMarkColor()),
                valueColor = BalgramConfig.getAyuDeletedMarkColor(),
                showDivider = true
            ) {
                PureColorPickerDialog.show(
                    context = context,
                    initialColor = BalgramConfig.getAyuDeletedMarkColor(),
                    title = BalgramLocale.tr("Цвет метки удалённых", "Deleted label color")
                ) { color ->
                    BalgramConfig.setAyuDeletedMarkColor(color)
                    updateDeletedPreview(context)
                    rebuildUi(context)
                }
            }
        )
        appearCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Ответ цитатой", "Reply as quote"),
                checked = rawBool(BalgramConfig.KEY_AYU_REPLY_DELETED_AS_QUOTE, true),
                showDivider = false
            ) { BalgramConfig.setAyuReplyDeletedAsQuote(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, appearCard)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "При ответе на удалённое сообщение его текст автоматически подставится как цитата.",
                    "When replying to a deleted message, its text is inserted as a quote."
                ),
                topDp = 6f,
                bottomDp = 4f
            )
        )

        syncHistoryLocks()

        // 4. Секция «Приватность и база данных»
        val privacyHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Приватность и база данных", "Privacy & database")
        )
        container.addView(privacyHeader)

        val privacyCard = BalgramSettingsUi.createCard(context)
        privacyCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Обход запрета пересылки", "Bypass forward restriction"),
                checked = rawBool(BalgramConfig.KEY_AYU_BYPASS_NO_FORWARDS, false),
                showDivider = true
            ) { BalgramConfig.setAyuBypassNoForwards(it) }
        )
        privacyCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть номер телефона", "Hide phone number"),
                checked = rawBool(BalgramConfig.KEY_AYU_HIDE_PHONE_NUMBER, false),
                showDivider = true
            ) {
                BalgramConfig.setAyuHidePhoneNumber(it)
                AyuMessageManager.notifyPhoneVisibilityChanged()
            }
        )
        privacyCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрывать ботов в ЧС", "Hide bots in blocked"),
                checked = rawBool(BalgramConfig.KEY_HIDE_BOTS_IN_BLOCKED, false),
                showDivider = true
            ) { BalgramConfig.setHideBotsInBlocked(it) }
        )
        privacyCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Аккаунт для ботов", "Account for bots"),
                value = botAccountLabel(),
                valueColor = accent,
                showDivider = false
            ) {
                AyuDialogs.showBotAccountPickerDialog(context, BalgramConfig.getAyuBotAccount()) { acc ->
                    BalgramConfig.setAyuBotAccount(acc)
                    rebuildUi(context)
                }
            }
        )
        BalgramSettingsUi.setSectionEnabled(privacyCard, masterEnabled)
        BalgramSettingsUi.addCardWithEdges(container, privacyCard, bottomDp = 10f)

        // Compact database card
        val dbCard = BalgramSettingsUi.createCard(context)
        val statsTv = TextView(context).apply {
            text = buildStatsText()
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(BalgramSettingsUi.textSecondary())
            setLineSpacing(AndroidUtilities.dpf2(2f), 1f)
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(12f), AndroidUtilities.dp(16f), AndroidUtilities.dp(12f))
        }
        BalgramSettingsUi.markSegmentRow(statsTv)
        statsTextView = statsTv
        dbCard.addView(statsTv, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        dbCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Экспорт базы данных", "Export database"),
                iconRes = R.drawable.msg_download,
                iconTint = accent,
                showDivider = true
            ) { launchExportDb() }
        )
        dbCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Импорт базы данных", "Import database"),
                iconRes = R.drawable.msg_filled_data_files,
                iconTint = accent,
                showDivider = true
            ) { launchImportDb() }
        )
        dbCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Очистить", "Clear"),
                titleColor = BalgramSettingsUi.dangerColor(),
                showDivider = true
            ) {
                AlertDialog.Builder(context)
                    .setTitle(BalgramLocale.tr("Очистить данные?", "Clear data?"))
                    .setItems(
                        arrayOf(
                            BalgramLocale.tr("Очистить историю сообщений", "Clear message history"),
                            BalgramLocale.tr("Очистить кэш вложений", "Clear attachments cache"),
                            BalgramLocale.tr("Очистить всё", "Clear everything")
                        )
                    ) { _, which ->
                        when (which) {
                            0 -> {
                                AyuMessageManager.clearDatabase()
                                Toast.makeText(context, BalgramLocale.tr("История очищена", "History cleared"), Toast.LENGTH_SHORT).show()
                            }
                            1 -> {
                                AyuMediaManager.clearCache()
                                Toast.makeText(context, BalgramLocale.tr("Кэш вложений очищен", "Cache cleared"), Toast.LENGTH_SHORT).show()
                            }
                            2 -> {
                                AyuMessageManager.clearDatabase()
                                AyuMediaManager.clearCache()
                                Toast.makeText(context, BalgramLocale.tr("Данные очищены", "All data cleared"), Toast.LENGTH_SHORT).show()
                            }
                        }
                        updateDeletedPreview(context)
                    }
                    .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
                    .show()
            }
        )
        dbCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Отключить и удалить БД", "Disable & delete DB"),
                titleColor = BalgramSettingsUi.dangerColor(),
                showDivider = false
            ) {
                AlertDialog.Builder(context)
                    .setTitle(BalgramLocale.tr("Полностью отключить модуль?", "Completely disable module?"))
                    .setMessage(
                        BalgramLocale.tr(
                            "Все перехваты будут остановлены, локальные файлы БД удалённых сообщений, правок и кэша медиа будут полностью удалены с устройства. Раздел скроется из главного меню настроек.",
                            "All hooks will stop and local database files for deleted messages, edits, and cached media will be permanently removed. This section will be hidden from the main menu."
                        )
                    )
                    .setPositiveButton(BalgramLocale.tr("Отключить и удалить", "Disable & delete")) { _, _ ->
                        AyuMessageManager.destroyAndPurgeAll(context)
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Модуль полностью отключён", "Module completely disabled"),
                            Toast.LENGTH_SHORT
                        ).show()
                        finishFragment()
                    }
                    .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
                    .show()
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, dbCard)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Вся история хранится локально на устройстве и никуда не отправляется.",
                    "All history is stored locally on this device and never uploaded."
                ),
                topDp = 6f,
                bottomDp = 8f
            )
        )
    }
}
