package com.balgram.pure.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.MessageMenuStyle
import com.balgram.pure.data.ayu.AyuMessageManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.AyuDialogs
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.ApplicationLoader
import org.telegram.messenger.FileLoader
import org.telegram.messenger.MessageObject
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.ui.ActionBar.ActionBarPopupWindow
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import java.io.File

/**
 * Isolated helper for ChatActivity message context menu:
 * - filters menu items by BalgramConfig toggles
 * - appends custom items: Copy photo, Repeat (+1), Clear, Details
 * - applies Glass / Classic / Compact visual styles
 * - lifts or flattens the message above the blurred scrim
 * - groups Reply / Delete / Copy / Forward into a bottom pill bar
 */
object MessageMenuHelper {

    data class GroupedAction(
        val option: Int,
        val iconRes: Int,
        val label: String,
        val isDanger: Boolean
    )

    data class LiftLayout(
        val popupY: Int,
        val messageLiftOffsetY: Float,
        val spacerHeight: Int,
        val maxMenuHeight: Int,
        val clipTop: Float,
        val clipBottom: Float,
        val totalPopupHeight: Int
    )

    @JvmStatic
    fun shouldLiftMessage(): Boolean =
        if (BalgramConfig.isInitialized()) BalgramConfig.isMsgMenuLiftMessage() else true

    @JvmStatic
    fun shouldBlurBehind(): Boolean {
        if (!BalgramConfig.isInitialized()) return true
        if (!BalgramConfig.isAnimUiBlur()) return false
        val perf = org.telegram.messenger.SharedConfig.getDevicePerformanceClass()
        if (perf == org.telegram.messenger.SharedConfig.PERFORMANCE_CLASS_LOW ||
            org.telegram.messenger.LiteMode.isPowerSaverApplied()
        ) {
            return false
        }
        return getMenuStyle() == MessageMenuStyle.GLASS || shouldLiftMessage()
    }

    /**
     * Computes exact vertical geometry so the context menu ALWAYS renders in strict order:
     *   Reactions bar -> Lifted message (entire bubble if possible) -> Menu list -> Bottom quick actions pill.
     *
     * Never places the menu over/beside the bubble and never pushes reactions under the status bar.
     * For very tall messages, caps the visible menu slot (ActionBarPopupWindowLayout scrolls internally)
     * and clips the message bottom right above the menu list.
     */
    @JvmStatic
    fun computeLiftLayout(
        contentHeight: Int,
        topSafeY: Int,
        bottomSafeY: Int,
        origMsgTop: Int,
        origMsgHeight: Int,
        reactionsSlotHeight: Int,
        menuNaturalHeight: Int,
        bottomExtrasHeight: Int
    ): LiftLayout {
        val gapMsgToMenu = AndroidUtilities.dp(8f)
        val availH = (bottomSafeY - topSafeY).coerceAtLeast(AndroidUtilities.dp(240f))
        val safeMsgH = origMsgHeight.coerceAtLeast(AndroidUtilities.dp(36f))
        val safeReactionsH = reactionsSlotHeight.coerceAtLeast(0)
        val safeExtrasH = bottomExtrasHeight.coerceAtLeast(0)
        val safeMenuNatural = menuNaturalHeight.coerceAtLeast(AndroidUtilities.dp(44f))
        val minMenuH = minOf(safeMenuNatural, AndroidUtilities.dp(156f))

        val totalNeeded = safeReactionsH + safeMsgH + gapMsgToMenu + safeMenuNatural + safeExtrasH

        val desiredMsgTop: Int
        val visibleMsgH: Int
        val maxMenuH: Int

        if (totalNeeded <= availH) {
            // Case 1: Everything fits without cropping or scrolling menu.
            visibleMsgH = safeMsgH
            maxMenuH = safeMenuNatural
            val minMsgTop = topSafeY + safeReactionsH
            val maxMsgTop = bottomSafeY - (visibleMsgH + gapMsgToMenu + maxMenuH + safeExtrasH)
            desiredMsgTop = origMsgTop.coerceIn(minMsgTop, maxOf(minMsgTop, maxMsgTop))
        } else {
            // Case 2: Tall message or tall menu — pin reactions safely below status bar.
            desiredMsgTop = topSafeY + safeReactionsH
            val spaceBelowMsg = bottomSafeY - (desiredMsgTop + safeMsgH + gapMsgToMenu + safeExtrasH)
            if (spaceBelowMsg >= minMenuH) {
                // Full message stays visible; menu scrolls inside the remaining space.
                visibleMsgH = safeMsgH
                maxMenuH = minOf(safeMenuNatural, spaceBelowMsg)
            } else {
                // Very tall message: keep top portion visible and reserve space for scrollable menu.
                val maxVisibleMsg = (availH - safeReactionsH - gapMsgToMenu - minMenuH - safeExtrasH)
                    .coerceAtLeast(AndroidUtilities.dp(96f))
                visibleMsgH = minOf(safeMsgH, maxVisibleMsg)
                maxMenuH = (bottomSafeY - (desiredMsgTop + visibleMsgH + gapMsgToMenu + safeExtrasH))
                    .coerceIn(AndroidUtilities.dp(96f), safeMenuNatural)
            }
        }

        val spacerH = visibleMsgH + gapMsgToMenu
        val popupY = (desiredMsgTop - safeReactionsH).coerceAtLeast(topSafeY)
        val messageLiftOffsetY = (desiredMsgTop - origMsgTop).toFloat()
        val clipTop = desiredMsgTop.toFloat() - AndroidUtilities.dp(4f)
        val clipBottom = (desiredMsgTop + visibleMsgH).toFloat() + AndroidUtilities.dp(4f)
        val totalPopupH = (safeReactionsH + spacerH + maxMenuH + safeExtrasH + AndroidUtilities.dp(12f))
            .coerceAtMost(availH)

        return LiftLayout(
            popupY = popupY,
            messageLiftOffsetY = messageLiftOffsetY,
            spacerHeight = spacerH,
            maxMenuHeight = maxMenuH,
            clipTop = clipTop,
            clipBottom = clipBottom,
            totalPopupHeight = totalPopupH
        )
    }

    /**
     * Adjusts popup Y fallback when lift spacer layout is not used.
     */
    @JvmStatic
    fun computeLiftedPopupY(
        listY: Float,
        cellTop: Int,
        cellHeight: Int,
        popupTotalHeight: Int,
        minY: Int,
        maxY: Int,
        fallbackY: Int
    ): Int {
        if (!shouldLiftMessage()) return fallbackY
        val gap = AndroidUtilities.dp(10f)
        val cellScreenTop = (listY + cellTop).toInt()
        val cellScreenBottom = cellScreenTop + cellHeight
        val belowY = cellScreenBottom + gap
        if (belowY <= maxY) {
            return belowY.coerceAtLeast(minY)
        }
        val aboveY = cellScreenTop - popupTotalHeight - gap
        if (aboveY >= minY) {
            return aboveY.coerceAtMost(maxY)
        }
        return fallbackY
    }

    @JvmStatic
    fun getMenuStyle(): MessageMenuStyle =
        if (BalgramConfig.isInitialized()) BalgramConfig.getMessageMenuStyle() else MessageMenuStyle.GLASS

    @JvmStatic
    fun shouldGroupActions(): Boolean =
        if (BalgramConfig.isInitialized()) BalgramConfig.isMsgMenuGroupActions() else true

    @JvmStatic
    fun filterAndAppendMenuItems(
        chatActivity: ChatActivity,
        selectedObject: MessageObject?,
        selectedGroup: MessageObject.GroupedMessages?,
        allowChatActions: Boolean,
        noforwardsOrPaidMedia: Boolean,
        icons: ArrayList<Int>,
        items: ArrayList<CharSequence>,
        options: ArrayList<Int>
    ) {
        if (!BalgramConfig.isInitialized() || selectedObject == null) return

        val showSave = BalgramConfig.isMsgMenuSave()
        val showReport = BalgramConfig.isMsgMenuReport()
        val showTranslate = BalgramConfig.isMsgMenuTranslate()
        val showPin = BalgramConfig.isMsgMenuPin()
        val showCopyLink = BalgramConfig.isMsgMenuCopyLink()

        var i = options.size - 1
        while (i >= 0) {
            val opt = options[i]
            val remove = (!showSave && (
                opt == ChatActivity.OPTION_SAVE_TO_GALLERY ||
                    opt == ChatActivity.OPTION_SAVE_TO_GALLERY2 ||
                    opt == ChatActivity.OPTION_SAVE_TO_DOWNLOADS_OR_MUSIC
                )) || (!showReport && (
                opt == ChatActivity.OPTION_REPORT_CHAT ||
                    opt == ChatActivity.OPTION_REPORT_AD
                )) || (!showTranslate && opt == ChatActivity.OPTION_TRANSLATE) ||
                (!showPin && opt == ChatActivity.OPTION_PIN) ||
                (!showCopyLink && opt == ChatActivity.OPTION_COPY_LINK)
            if (remove) {
                options.removeAt(i)
                items.removeAt(i)
                icons.removeAt(i)
            }
            i--
        }

        // Remove stock history/info/AI/speech items if turned off in Message Menu settings or privacy subsystem is disabled
        if (!BalgramConfig.isMsgMenuHistory() || BalgramConfig.isPrivacySubsystemDisabled()) {
            removeOption(ChatActivity.OPTION_AYU_EDIT_HISTORY, icons, items, options)
        }
        if (!BalgramConfig.isMsgMenuDetails()) {
            removeOption(ChatActivity.OPTION_AYU_INFO, icons, items, options)
        }
        if (!BalgramConfig.isMsgMenuTts()) {
            removeOption(ChatActivity.OPTION_BALGRAM_TTS, icons, items, options)
        }
        if (!BalgramConfig.isMsgMenuStt()) {
            removeOption(ChatActivity.OPTION_BALGRAM_STT, icons, items, options)
        }
        if (!BalgramConfig.isMsgMenuAi()) {
            removeOption(ChatActivity.OPTION_BALGRAM_AI, icons, items, options)
        }

        val isPhoto = selectedObject.messageOwner?.media?.photo != null &&
            !selectedObject.isSecretMedia &&
            !selectedObject.needDrawBluredPreview()
        if (isPhoto && BalgramConfig.isMsgMenuCopyPhoto() && !noforwardsOrPaidMedia) {
            items.add(BalgramLocale.tr("Копировать фото", "Copy photo"))
            options.add(ChatActivity.OPTION_BALGRAM_COPY_PHOTO)
            icons.add(R.drawable.msg_photos)
        }

        if (allowChatActions && BalgramConfig.isMsgMenuRepeat() && selectedObject.id > 0 && !selectedObject.isSponsored) {
            items.add(BalgramLocale.tr("Повторить (+1)", "Repeat (+1)"))
            options.add(ChatActivity.OPTION_BALGRAM_REPEAT)
            icons.add(R.drawable.msg_retry)
        }

        val selfId = org.telegram.messenger.UserConfig.getInstance(chatActivity.currentAccount).clientUserId
        if (!noforwardsOrPaidMedia && options.contains(ChatActivity.OPTION_FORWARD) && chatActivity.dialogId != selfId && selectedObject.id > 0) {
            val fwdIdx = options.indexOf(ChatActivity.OPTION_FORWARD)
            val insertAt = if (fwdIdx >= 0) fwdIdx + 1 else options.size
            items.add(insertAt, BalgramLocale.tr("В Избранное без автора", "Save without author"))
            options.add(insertAt, ChatActivity.OPTION_BALGRAM_SAVE_NO_AUTHOR)
            icons.add(insertAt, R.drawable.msg_saved)
        }

        if (BalgramConfig.isMsgMenuClear() && selectedObject.id > 0 && !selectedObject.isSponsored) {
            items.add(BalgramLocale.tr("Очистить", "Clear"))
            options.add(ChatActivity.OPTION_BALGRAM_CLEAR)
            icons.add(R.drawable.msg_clear)
        }

        if (BalgramConfig.isMsgMenuDetails() && !options.contains(ChatActivity.OPTION_AYU_INFO) && selectedObject.id > 0) {
            items.add(BalgramLocale.tr("Детали", "Details"))
            options.add(ChatActivity.OPTION_AYU_INFO)
            icons.add(R.drawable.msg_info)
        }

        if (selectedObject.isMusic && !selectedObject.isVoiceOnce && !selectedObject.isRoundOnce) {
            items.add(BalgramLocale.tr("Воспроизвести следующим", "Play next"))
            options.add(ChatActivity.OPTION_BALGRAM_PLAY_NEXT)
            icons.add(R.drawable.msg_round_play_m)

            items.add(BalgramLocale.tr("Добавить в очередь", "Add to queue"))
            options.add(ChatActivity.OPTION_BALGRAM_ADD_QUEUE)
            icons.add(R.drawable.msg_list)

            items.add(BalgramLocale.tr("Добавить в плейлист", "Add to playlist"))
            options.add(ChatActivity.OPTION_BALGRAM_ADD_PLAYLIST)
            icons.add(R.drawable.msg_filled_data_music)
        }

        if ((selectedObject.isAnyKindOfSticker || selectedObject.isAnimatedEmoji) && selectedObject.document != null) {
            items.add(
                if (selectedObject.isAnimatedEmoji) {
                    BalgramLocale.tr("Сохранить эмодзи", "Save emoji")
                } else {
                    BalgramLocale.tr("Сохранить стикер", "Save sticker")
                }
            )
            options.add(ChatActivity.OPTION_BALGRAM_SAVE_STICKER_EMOJI)
            icons.add(R.drawable.msg_download)
        }
    }

    private fun removeOption(
        target: Int,
        icons: ArrayList<Int>,
        items: ArrayList<CharSequence>,
        options: ArrayList<Int>
    ) {
        val idx = options.indexOf(target)
        if (idx >= 0) {
            options.removeAt(idx)
            items.removeAt(idx)
            icons.removeAt(idx)
        }
    }

    /**
     * When "Группировать меню сообщения" is enabled, extracts Reply / Delete / Copy / Forward
     * from the vertical list and returns them ordered for the bottom quick-actions pill.
     */
    @JvmStatic
    fun extractGroupedActions(
        icons: ArrayList<Int>,
        items: ArrayList<CharSequence>,
        options: ArrayList<Int>
    ): ArrayList<GroupedAction>? {
        if (!shouldGroupActions()) return null
        val order = intArrayOf(
            ChatActivity.OPTION_REPLY,
            ChatActivity.OPTION_DELETE,
            ChatActivity.OPTION_COPY,
            ChatActivity.OPTION_FORWARD
        )
        val extracted = ArrayList<GroupedAction>(4)
        for (opt in order) {
            val idx = options.indexOf(opt)
            if (idx >= 0) {
                val shortLabel = when (opt) {
                    ChatActivity.OPTION_REPLY -> BalgramLocale.tr("Ответить", "Reply")
                    ChatActivity.OPTION_DELETE -> BalgramLocale.tr("Удалить", "Delete")
                    ChatActivity.OPTION_COPY -> BalgramLocale.tr("Копир.", "Copy")
                    ChatActivity.OPTION_FORWARD -> BalgramLocale.tr("Пересл.", "Fwd")
                    else -> items[idx].toString()
                }
                extracted.add(
                    GroupedAction(
                        option = opt,
                        iconRes = icons[idx],
                        label = shortLabel,
                        isDanger = opt == ChatActivity.OPTION_DELETE
                    )
                )
            }
        }
        if (extracted.size < 2) return null

        // Remove extracted actions from the vertical popup list
        for (g in extracted) {
            val idx = options.indexOf(g.option)
            if (idx >= 0) {
                options.removeAt(idx)
                items.removeAt(idx)
                icons.removeAt(idx)
            }
        }
        return extracted
    }

    @JvmStatic
    fun applyPopupStyle(popupLayout: ActionBarPopupWindow.ActionBarPopupWindowLayout) {
        if (!BalgramConfig.isInitialized()) return
        val style = getMenuStyle()
        val isDark = BalgramSettingsUi.isDark()
        val palette = com.balgram.pure.ui.theme.PureThemeManager.getActivePalette()
        val baseSurface = palette?.surfaceElevated ?: if (isDark) 0xFF1E1E22.toInt() else 0xFFFFFFFF.toInt()
        when (style) {
            MessageMenuStyle.GLASS -> {
                // High opacity (95%) prevents underlying keyboard/text bleed-through
                val bgColor = PureThemePalette.withAlpha(baseSurface, 0xF2)
                val strokeColor = palette?.divider ?: PureThemePalette.withAlpha(
                    if (isDark) Color.WHITE else Color.BLACK,
                    if (isDark) 0x26 else 0x14
                )
                popupLayout.background = PureDrawableFactory.createStrokeRoundedRect(bgColor, strokeColor, 0.9f, 18f)
                popupLayout.elevation = AndroidUtilities.dp(10f).toFloat()
            }
            MessageMenuStyle.CLASSIC -> {
                popupLayout.background = PureDrawableFactory.createRoundedRect(baseSurface, 12f)
                popupLayout.elevation = AndroidUtilities.dp(8f).toFloat()
            }
            MessageMenuStyle.COMPACT -> {
                popupLayout.background = PureDrawableFactory.createRoundedRect(baseSurface, 14f)
                popupLayout.elevation = AndroidUtilities.dp(8f).toFloat()
            }
        }
    }

    @JvmStatic
    fun createThinDivider(
        context: Context,
        resourcesProvider: Theme.ResourcesProvider?
    ): View {
        val palette = com.balgram.pure.ui.theme.PureThemeManager.getActivePalette()
        val isDark = BalgramSettingsUi.isDark()
        val color = palette?.divider ?: PureThemePalette.withAlpha(
            if (isDark) Color.WHITE else Color.BLACK,
            if (isDark) 0x22 else 0x16
        )
        return View(context).apply {
            setBackgroundColor(color)
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, AndroidUtilities.dp(0.75f).coerceAtLeast(1)).apply {
                topMargin = AndroidUtilities.dp(4f)
                bottomMargin = AndroidUtilities.dp(4f)
                marginStart = AndroidUtilities.dp(12f)
                marginEnd = AndroidUtilities.dp(12f)
            }
            layoutParams = lp
        }
    }

    @JvmStatic
    fun adjustMenuItemHeightIfCompact(item: View) {
        if (!BalgramConfig.isInitialized() || getMenuStyle() != MessageMenuStyle.COMPACT) return
        if (item is org.telegram.ui.ActionBar.ActionBarMenuSubItem) {
            item.setItemHeight(40)
            item.textView?.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
        }
    }

    /**
     * Compact icon-only bottom capsule for Reply / Delete / Copy / Forward
     * (no truncated text labels like "Копир." / "Пересл.").
     */
    @JvmStatic
    fun buildGroupedActionsBar(
        context: Context,
        actions: List<GroupedAction>,
        isReactionsAvailable: Boolean,
        onClick: (Int) -> Unit
    ): LinearLayout = buildGroupedActionsBar(context, actions, isReactionsAvailable, onClick, null)

    @JvmStatic
    fun buildGroupedActionsBar(
        context: Context,
        actions: List<GroupedAction>,
        isReactionsAvailable: Boolean,
        onClick: (Int) -> Unit,
        onLongClick: ((Int) -> Boolean)?
    ): LinearLayout {
        val style = getMenuStyle()
        val isDark = BalgramSettingsUi.isDark()
        val palette = com.balgram.pure.ui.theme.PureThemeManager.getActivePalette()
        val baseSurface = palette?.surfaceElevated ?: if (isDark) 0xFF1E1E22.toInt() else 0xFFFFFFFF.toInt()
        val surface = when (style) {
            MessageMenuStyle.GLASS -> PureThemePalette.withAlpha(baseSurface, 0xF2)
            MessageMenuStyle.CLASSIC -> baseSurface
            MessageMenuStyle.COMPACT -> baseSurface
        }
        val stroke = if (style == MessageMenuStyle.GLASS) {
            palette?.divider ?: PureThemePalette.withAlpha(if (isDark) Color.WHITE else Color.BLACK, if (isDark) 0x26 else 0x14)
        } else {
            0
        }
        val textColor = BalgramSettingsUi.textPrimary()
        val dangerColor = BalgramSettingsUi.dangerColor()
        val radiusDp = 24f

        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = if (stroke != 0) {
                PureDrawableFactory.createStrokeRoundedRect(surface, stroke, 0.9f, radiusDp)
            } else {
                PureDrawableFactory.createPill(surface, radiusDp)
            }
            elevation = AndroidUtilities.dp(10f).toFloat()
            val padH = AndroidUtilities.dp(8f)
            val padV = AndroidUtilities.dp(if (style == MessageMenuStyle.COMPACT) 4f else 5f)
            setPadding(padH, padV, padH, padV)
        }
        val ripple = Theme.createSelectorDrawable(
            PureThemePalette.withAlpha(if (isDark) Color.WHITE else Color.BLACK, 0x1F),
            Theme.RIPPLE_MASK_CIRCLE_20DP
        )
        for (a in actions) {
            val iconTint = if (a.isDanger) dangerColor else textColor
            val btn = ImageView(context).apply {
                setImageResource(a.iconRes)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(iconTint)
                contentDescription = when (a.option) {
                    ChatActivity.OPTION_REPLY -> BalgramLocale.tr("Ответить", "Reply")
                    ChatActivity.OPTION_DELETE -> BalgramLocale.tr("Удалить", "Delete")
                    ChatActivity.OPTION_COPY -> BalgramLocale.tr("Копировать", "Copy")
                    ChatActivity.OPTION_FORWARD -> BalgramLocale.tr("Переслать", "Forward")
                    else -> a.label
                }
                background = ripple.constantState?.newDrawable()?.mutate() ?: BalgramSettingsUi.createRowRipple()
                isClickable = true
                isFocusable = true
                setPadding(AndroidUtilities.dp(10f), AndroidUtilities.dp(10f), AndroidUtilities.dp(10f), AndroidUtilities.dp(10f))
                setOnClickListener { onClick(a.option) }
                if (onLongClick != null) {
                    setOnLongClickListener { onLongClick(a.option) }
                }
            }
            bar.addView(btn, LinearLayout.LayoutParams(0, AndroidUtilities.dp(42f), 1f))
        }
        return bar
    }

    @JvmStatic
    fun handleCustomOption(
        chatActivity: ChatActivity,
        option: Int,
        selectedObject: MessageObject?,
        selectedGroup: MessageObject.GroupedMessages?
    ): Boolean {
        val context = chatActivity.parentActivity ?: return false
        val account = chatActivity.currentAccount
        val dialogId = chatActivity.dialogId
        if (selectedObject == null) return false

        return when (option) {
            ChatActivity.OPTION_BALGRAM_REPEAT -> {
                val list = ArrayList<MessageObject>()
                if (selectedGroup != null && selectedGroup.messages.isNotEmpty()) {
                    list.addAll(selectedGroup.messages)
                } else {
                    list.add(selectedObject)
                }
                SendMessagesHelper.getInstance(account).sendMessage(
                    list,
                    dialogId,
                    true,
                    false,
                    true,
                    0,
                    0L
                )
                true
            }
            ChatActivity.OPTION_BALGRAM_COPY_PHOTO -> {
                copyPhotoToClipboard(context, account, selectedObject)
                true
            }
            ChatActivity.OPTION_BALGRAM_CLEAR -> {
                AlertDialog.Builder(context)
                    .setTitle(BalgramLocale.tr("Очистить историю чата?", "Clear chat history?"))
                    .setMessage(BalgramLocale.tr("Удалить все сообщения в этом чате для вас?", "Delete all messages in this chat for you?"))
                    .setPositiveButton(BalgramLocale.tr("Очистить", "Clear")) { _, _ ->
                        MessagesController.getInstance(account).deleteDialog(dialogId, 2)
                    }
                    .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
                    .show()
                true
            }
            ChatActivity.OPTION_BALGRAM_PLAY_NEXT -> {
                com.balgram.pure.player.BalgramQueueManager.playNext(context, selectedObject)
                true
            }
            ChatActivity.OPTION_BALGRAM_ADD_QUEUE -> {
                com.balgram.pure.player.BalgramQueueManager.addToQueue(context, selectedObject)
                true
            }
            ChatActivity.OPTION_BALGRAM_ADD_PLAYLIST -> {
                com.balgram.pure.player.BalgramPlaylistManager.showAddToPlaylistDialog(context, selectedObject)
                true
            }
            ChatActivity.OPTION_BALGRAM_SAVE_STICKER_EMOJI -> {
                com.balgram.pure.utils.StickerEmojiSaver.saveDocument(
                    context,
                    account,
                    selectedObject.document,
                    selectedObject,
                    selectedObject.isAnimatedEmoji
                )
                true
            }
            ChatActivity.OPTION_BALGRAM_SAVE_NO_AUTHOR -> {
                com.balgram.pure.utils.BalgramChatUtils.saveToSavedMessagesNoAuthor(
                    chatActivity,
                    account,
                    selectedObject,
                    selectedGroup
                )
                true
            }
            else -> false
        }
    }

    private fun copyPhotoToClipboard(context: Context, account: Int, msg: MessageObject) {
        try {
            val file: File? = FileLoader.getInstance(account).getPathToMessage(msg.messageOwner)
            if (file == null || !file.exists()) {
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Фото ещё не загружено", "Photo is not downloaded yet"),
                    Toast.LENGTH_SHORT
                ).show()
                return
            }
            val uri = FileProvider.getUriForFile(
                context,
                ApplicationLoader.getApplicationId() + ".provider",
                file
            )
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newUri(context.contentResolver, "Photo", uri))
            Toast.makeText(
                context,
                BalgramLocale.tr("Фото скопировано", "Photo copied"),
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Throwable) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Не удалось скопировать фото", "Failed to copy photo"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    @JvmStatic
    fun showDetailsOrEditHistoryFallback(
        context: Context,
        account: Int,
        dialogId: Long,
        msg: MessageObject
    ) {
        AyuDialogs.showMessageInfoDialog(context, account, dialogId, msg)
    }

    @JvmStatic
    fun isDeletedOrHasEdits(account: Int, dialogId: Long, msg: MessageObject): Boolean {
        return AyuMessageManager.isMessageDeleted(msg) ||
            AyuMessageManager.hasEditHistory(account, dialogId, msg.id)
    }
}
