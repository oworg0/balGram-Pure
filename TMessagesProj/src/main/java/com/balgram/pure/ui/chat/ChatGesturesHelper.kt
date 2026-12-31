package com.balgram.pure.ui.chat

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.drawable.Drawable
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.config.BalgramConfig.DoubleTapAction
import com.balgram.pure.config.BalgramConfig.SwipeAction
import com.balgram.pure.data.ayu.AyuMessageManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessageObject
import org.telegram.messenger.R
import org.telegram.messenger.SendMessagesHelper
import org.telegram.messenger.UserConfig
import org.telegram.ui.ActionBar.ActionBarPopupWindow
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.ChatActivity
import org.telegram.ui.Components.LayoutHelper
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Coordinates double-tap, multi-swipe vertical action carousel in ChatActivity,
 * and icon/popup builders for ChatsSettingsActivity & SwipeActionsSettingsActivity.
 */
object ChatGesturesHelper {

    private val CAROUSEL_STEP_PX get() = AndroidUtilities.dpf2(40f)
    private val CAROUSEL_THRESHOLD_PX get() = AndroidUtilities.dpf2(50f)

    // --- Active multi-swipe vertical carousel state ---
    private var carouselActions: List<SwipeAction> = emptyList()
    private var carouselActive = false
    private var carouselThresholdReached = false
    private var carouselAnchorY = 0f
    private var carouselFloatPos = 0f
    private var carouselSelectedIndex = 0
    private var carouselLastHapticIndex = 0
    private var carouselMessageId = 0

    private val carouselCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val carouselRingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = AndroidUtilities.dpf2(1.4f)
    }

    @JvmStatic
    fun getDoubleTapIconRes(action: DoubleTapAction): Int = when (action) {
        DoubleTapAction.NONE -> R.drawable.msg_cancel
        DoubleTapAction.REACTION -> R.drawable.msg_reactions2
        DoubleTapAction.REPLY -> R.drawable.menu_reply
        DoubleTapAction.COPY -> R.drawable.msg_copy
        DoubleTapAction.FORWARD -> R.drawable.msg_forward
        DoubleTapAction.SAVE -> R.drawable.outline_saved_24
        DoubleTapAction.REPEAT -> R.drawable.msg_retry
        DoubleTapAction.DELETE -> R.drawable.msg_delete
        DoubleTapAction.TRANSLATE -> R.drawable.msg_translate
    }

    @JvmStatic
    fun getSwipeIconRes(action: SwipeAction): Int = when (action) {
        SwipeAction.REPLY -> R.drawable.menu_reply
        SwipeAction.REACTION -> R.drawable.msg_reactions2
        SwipeAction.COPY -> R.drawable.msg_copy
        SwipeAction.FORWARD -> R.drawable.msg_forward
        SwipeAction.EDIT -> R.drawable.msg_edit
        SwipeAction.SAVE -> R.drawable.outline_saved_24
        SwipeAction.REPEAT -> R.drawable.msg_retry
        SwipeAction.DELETE -> R.drawable.msg_delete
        SwipeAction.TRANSLATE -> R.drawable.msg_translate
    }

    @JvmStatic
    fun getDoubleTapActionForMessage(messageObject: MessageObject?): DoubleTapAction {
        if (messageObject == null) return DoubleTapAction.NONE
        return if (messageObject.isOutOwner) {
            BalgramConfig.getDoubleTapOutgoing()
        } else {
            BalgramConfig.getDoubleTapIncoming()
        }
    }

    @JvmStatic
    fun checkHasDoubleTap(messageObject: MessageObject?): Int {
        if (!BalgramConfig.isInitialized() || messageObject == null) return 0
        if (messageObject.isDateObject || messageObject.isSending || messageObject.isEditing || messageObject.isSponsored) {
            return -1
        }
        return when (getDoubleTapActionForMessage(messageObject)) {
            DoubleTapAction.NONE -> -1
            DoubleTapAction.REACTION -> 0
            else -> 1
        }
    }

    @JvmStatic
    fun handleDoubleTap(chatActivity: ChatActivity, messageObject: MessageObject?): Boolean {
        if (!BalgramConfig.isInitialized() || messageObject == null) return false
        val action = getDoubleTapActionForMessage(messageObject)
        return when (action) {
            DoubleTapAction.NONE -> true
            DoubleTapAction.REACTION -> false
            DoubleTapAction.REPLY -> {
                chatActivity.showFieldPanelForReply(messageObject)
                true
            }
            DoubleTapAction.COPY -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_COPY)
                true
            }
            DoubleTapAction.FORWARD -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_FORWARD)
                true
            }
            DoubleTapAction.SAVE -> {
                saveToSavedMessages(chatActivity, messageObject)
                true
            }
            DoubleTapAction.REPEAT -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_BALGRAM_REPEAT)
                true
            }
            DoubleTapAction.DELETE -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_DELETE)
                true
            }
            DoubleTapAction.TRANSLATE -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_TRANSLATE)
                true
            }
        }
    }

    // --- Per-message filtered swipe action list ---

    private fun hasMessageText(messageObject: MessageObject): Boolean {
        val mt = messageObject.messageText
        if (mt != null && mt.toString().isNotBlank() && messageObject.type != MessageObject.TYPE_FILE) {
            return true
        }
        val cap = messageObject.caption
        return cap != null && cap.toString().isNotBlank()
    }

    @JvmStatic
    fun getAvailableSwipeActions(chatActivity: ChatActivity, messageObject: MessageObject?): List<SwipeAction> {
        if (!BalgramConfig.isInitialized() || messageObject == null) return listOf(SwipeAction.REPLY)
        val configured = BalgramConfig.getSwipeEnabledActions()
        if (configured.isEmpty()) return emptyList()

        val currentChat = chatActivity.currentChat
        val noForwards = !AyuMessageManager.isNoForwardsBypassed() &&
            (chatActivity.isPeerNoForwards || (messageObject.messageOwner != null && messageObject.messageOwner.noforwards))
        val inSchedule = chatActivity.chatMode == ChatActivity.MODE_SCHEDULED
        val hasText = hasMessageText(messageObject)
        val isSent = !messageObject.isSending && !messageObject.isEditing && !messageObject.isSponsored

        return configured.filter { action ->
            when (action) {
                SwipeAction.REPLY -> true
                SwipeAction.REACTION -> isSent && !messageObject.isSecretMedia && !messageObject.isDateObject
                SwipeAction.COPY -> hasText && !noForwards
                SwipeAction.FORWARD -> isSent && !noForwards && !messageObject.isSecretMedia
                SwipeAction.EDIT -> messageObject.canEditMessage(currentChat) &&
                    messageObject.type != MessageObject.TYPE_STORY &&
                    messageObject.type != MessageObject.TYPE_POLL &&
                    !messageObject.isSponsored
                SwipeAction.SAVE -> isSent && !noForwards && !messageObject.isSecretMedia
                SwipeAction.REPEAT -> isSent && messageObject.id > 0
                SwipeAction.DELETE -> messageObject.canDeleteMessage(inSchedule, currentChat)
                SwipeAction.TRANSLATE -> hasText
            }
        }
    }

    // --- Multi-swipe vertical carousel lifecycle ---

    @JvmStatic
    fun resetSwipeCarousel() {
        carouselActions = emptyList()
        carouselActive = false
        carouselThresholdReached = false
        carouselAnchorY = 0f
        carouselFloatPos = 0f
        carouselSelectedIndex = 0
        carouselLastHapticIndex = 0
        carouselMessageId = 0
    }

    @JvmStatic
    fun onSwipeMove(
        chatActivity: ChatActivity,
        hostView: View,
        messageObject: MessageObject?,
        dx: Float,
        rawY: Float
    ) {
        if (!BalgramConfig.isInitialized() || messageObject == null) {
            resetSwipeCarousel()
            return
        }
        val absDx = abs(dx)
        val msgId = messageObject.id
        if (carouselActions.isEmpty() || carouselMessageId != msgId) {
            carouselActions = getAvailableSwipeActions(chatActivity, messageObject)
            carouselMessageId = msgId
            carouselSelectedIndex = 0
            carouselLastHapticIndex = 0
            carouselFloatPos = 0f
            carouselThresholdReached = false
        }
        carouselActive = true

        if (absDx >= CAROUSEL_THRESHOLD_PX) {
            if (!carouselThresholdReached) {
                carouselThresholdReached = true
                carouselAnchorY = rawY
                carouselFloatPos = 0f
                carouselSelectedIndex = 0
                carouselLastHapticIndex = 0
            }
            val size = carouselActions.size
            if (size > 1) {
                val dy = rawY - carouselAnchorY
                val signedDy = if (BalgramConfig.isSwipeReverseScroll()) dy else -dy
                val rawSteps = signedDy / CAROUSEL_STEP_PX
                val loop = BalgramConfig.isSwipeLoop()
                val newFloatPos = if (loop) {
                    rawSteps
                } else {
                    rawSteps.coerceIn(0f, (size - 1).toFloat())
                }
                carouselFloatPos = newFloatPos
                val newIdx = if (loop) {
                    ((newFloatPos.roundToInt() % size) + size) % size
                } else {
                    newFloatPos.roundToInt().coerceIn(0, size - 1)
                }
                carouselSelectedIndex = newIdx
                if (newIdx != carouselLastHapticIndex) {
                    carouselLastHapticIndex = newIdx
                    try {
                        hostView.performHapticFeedback(
                            HapticFeedbackConstants.KEYBOARD_TAP,
                            HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING
                        )
                    } catch (_: Throwable) {
                    }
                }
            }
        } else {
            carouselThresholdReached = false
            carouselFloatPos = 0f
            carouselSelectedIndex = 0
            carouselLastHapticIndex = 0
        }
    }

    @JvmStatic
    fun shouldDrawCustomCarousel(messageObject: MessageObject?): Boolean {
        if (!BalgramConfig.isInitialized() || messageObject == null) return false
        if (!carouselActive || carouselActions.isEmpty()) return false
        return carouselActions.size > 1 || carouselActions[0] != SwipeAction.REPLY
    }

    /**
     * Draws the active circular action button and smoothly faded/scaled neighbor icons
     * directly above and below it as a vertical carousel.
     */
    @JvmStatic
    fun drawSwipeCarousel(
        context: Context,
        canvas: Canvas,
        centerX: Float,
        centerY: Float,
        iconProgress: Float,
        reachProgress: Float,
        scale: Float,
        accentColor: Int,
        isDark: Boolean
    ): Boolean {
        val actions = carouselActions
        if (actions.isEmpty() || iconProgress <= 0.01f) return false

        val size = actions.size
        val loop = BalgramConfig.isSwipeLoop() && size > 1
        val stepPx = CAROUSEL_STEP_PX
        val activeRadius = AndroidUtilities.dpf2(16f) * scale.coerceIn(0.6f, 1.18f)
        val neighborBaseRadius = AndroidUtilities.dpf2(13.5f)
        val onAccent = BalgramSettingsUi.onAccentColor(accentColor)
        val neutralBg = if (isDark) 0xCC1E1E22.toInt() else 0xCCF2F3F5.toInt()
        val neutralIcon = if (isDark) 0xFFFFFFFF.toInt() else 0xFF1A1A1D.toInt()

        // Show carousel neighbors smoothly once user reaches the trigger threshold
        val showNeighbors = carouselThresholdReached && size > 1
        val indicesToDraw = if (showNeighbors) (-2..2) else (0..0)
        val anchorFloat = carouselFloatPos
        val baseIdx = if (loop) {
            ((anchorFloat.roundToInt() % size) + size) % size
        } else {
            anchorFloat.roundToInt().coerceIn(0, size - 1)
        }
        val frac = if (loop) {
            anchorFloat - anchorFloat.roundToInt()
        } else {
            anchorFloat - baseIdx
        }

        // Draw neighbors first, active icon last so it stays crisply on top
        for (rel in indicesToDraw) {
            if (rel == 0 && showNeighbors) continue
            val logicalIdx = baseIdx + rel
            val resolvedIdx = if (loop) {
                ((logicalIdx % size) + size) % size
            } else {
                if (logicalIdx !in 0 until size) continue
                logicalIdx
            }
            val dist = abs(rel - frac)
            if (dist > 2.1f) continue
            drawCarouselItem(
                context = context,
                canvas = canvas,
                action = actions[resolvedIdx],
                cx = centerX,
                cy = centerY + (rel - frac) * stepPx,
                dist = dist,
                isCenter = false,
                iconProgress = iconProgress,
                reachProgress = reachProgress,
                activeRadius = activeRadius,
                neighborRadius = neighborBaseRadius,
                accentColor = accentColor,
                onAccent = onAccent,
                neutralBg = neutralBg,
                neutralIcon = neutralIcon
            )
        }

        // Active center item
        val activeAction = actions[carouselSelectedIndex.coerceIn(0, size - 1)]
        drawCarouselItem(
            context = context,
            canvas = canvas,
            action = activeAction,
            cx = centerX,
            cy = centerY - frac * (if (showNeighbors) stepPx * 0.16f else 0f),
            dist = 0f,
            isCenter = true,
            iconProgress = iconProgress,
            reachProgress = reachProgress,
            activeRadius = activeRadius,
            neighborRadius = neighborBaseRadius,
            accentColor = accentColor,
            onAccent = onAccent,
            neutralBg = neutralBg,
            neutralIcon = neutralIcon
        )
        return true
    }

    private fun drawCarouselItem(
        context: Context,
        canvas: Canvas,
        action: SwipeAction,
        cx: Float,
        cy: Float,
        dist: Float,
        isCenter: Boolean,
        iconProgress: Float,
        reachProgress: Float,
        activeRadius: Float,
        neighborRadius: Float,
        accentColor: Int,
        onAccent: Int,
        neutralBg: Int,
        neutralIcon: Int
    ) {
        val isDanger = action == SwipeAction.DELETE
        val itemScale: Float
        val itemAlpha: Float
        val r: Float
        if (isCenter) {
            itemScale = 1f
            itemAlpha = iconProgress
            r = activeRadius
        } else {
            itemScale = (0.82f - 0.16f * (dist - 1f).coerceAtLeast(0f)).coerceIn(0.54f, 0.82f)
            itemAlpha = iconProgress * (0.62f * (1f - (dist - 0.7f) / 1.45f)).coerceIn(0f, 0.62f)
            r = neighborRadius * itemScale
        }
        if (itemAlpha <= 0.02f) return

        val bgColor = when {
            isCenter && isDanger -> BalgramSettingsUi.dangerColor()
            isCenter && reachProgress >= 0.99f -> accentColor
            isCenter -> PureThemePalette.mix(neutralBg, accentColor, reachProgress * 0.45f)
            else -> neutralBg
        }
        carouselCirclePaint.color = PureThemePalette.withAlpha(bgColor, (Color.alpha(bgColor) * itemAlpha).toInt().coerceIn(0, 255))
        canvas.drawCircle(cx, cy, r, carouselCirclePaint)

        if (isCenter && reachProgress < 0.99f) {
            carouselRingPaint.color = PureThemePalette.withAlpha(accentColor, (200f * iconProgress).toInt().coerceIn(0, 255))
            canvas.drawCircle(cx, cy, r, carouselRingPaint)
        }

        val iconRes = getSwipeIconRes(action)
        val d: Drawable = ContextCompat.getDrawable(context, iconRes)?.mutate() ?: return
        val iconColor = when {
            isCenter && isDanger -> Color.WHITE
            isCenter && reachProgress >= 0.99f -> onAccent
            isCenter -> neutralIcon
            isDanger -> BalgramSettingsUi.dangerColor()
            else -> neutralIcon
        }
        d.colorFilter = PorterDuffColorFilter(iconColor, PorterDuff.Mode.SRC_IN)
        d.alpha = (255f * itemAlpha).toInt().coerceIn(0, 255)
        val iconHalf = (AndroidUtilities.dpf2(if (isCenter) 9.5f else 8f) * itemScale).toInt()
        d.setBounds(
            (cx - iconHalf).toInt(),
            (cy - iconHalf).toInt(),
            (cx + iconHalf).toInt(),
            (cy + iconHalf).toInt()
        )
        d.draw(canvas)
    }

    /**
     * Executes the currently selected carousel action (or top filtered action).
     * Always resets carousel state before returning.
     * Returns true if consumed, false to fall through to stock reply-swipe logic.
     */
    @JvmStatic
    fun handleSwipeAction(
        chatActivity: ChatActivity,
        messageObject: MessageObject?,
        cellView: View?
    ): Boolean = handleSwipeAction(chatActivity, messageObject, cellView, 0f)

    @JvmStatic
    fun handleSwipeAction(
        chatActivity: ChatActivity,
        messageObject: MessageObject?,
        cellView: View?,
        offsetPx: Float
    ): Boolean {
        val chosen: SwipeAction? = if (carouselActive && carouselActions.isNotEmpty() && messageObject?.id == carouselMessageId) {
            carouselActions[carouselSelectedIndex.coerceIn(0, carouselActions.size - 1)]
        } else if (BalgramConfig.isInitialized() && messageObject != null) {
            getAvailableSwipeActions(chatActivity, messageObject).firstOrNull()
        } else {
            null
        }
        resetSwipeCarousel()

        if (!BalgramConfig.isInitialized() || messageObject == null) return false
        if (chosen == null) return true // all disabled or unavailable for this message

        return when (chosen) {
            SwipeAction.REPLY -> false // let stock Telegram reply-swipe run cleanly
            SwipeAction.REACTION -> {
                if (cellView != null) {
                    chatActivity.triggerBalgramQuickReaction(cellView, messageObject)
                }
                true
            }
            SwipeAction.COPY -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_COPY)
                true
            }
            SwipeAction.FORWARD -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_FORWARD)
                true
            }
            SwipeAction.EDIT -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_EDIT)
                true
            }
            SwipeAction.SAVE -> {
                saveToSavedMessages(chatActivity, messageObject)
                true
            }
            SwipeAction.REPEAT -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_BALGRAM_REPEAT)
                true
            }
            SwipeAction.DELETE -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_DELETE)
                true
            }
            SwipeAction.TRANSLATE -> {
                chatActivity.performBalgramMenuOption(messageObject, null, ChatActivity.OPTION_TRANSLATE)
                true
            }
        }
    }

    @JvmStatic
    fun saveToSavedMessages(chatActivity: ChatActivity, messageObject: MessageObject) {
        val account = chatActivity.currentAccount
        val selfId = UserConfig.getInstance(account).clientUserId
        if (selfId == 0L) return
        val list = ArrayList<MessageObject>(1)
        list.add(messageObject)
        SendMessagesHelper.getInstance(account).sendMessage(
            list,
            selfId,
            false,
            false,
            false,
            0,
            0L
        )
        chatActivity.parentActivity?.let {
            Toast.makeText(
                it,
                BalgramLocale.tr("Сохранено в Избранное", "Saved to Saved Messages"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    /**
     * Anchored dropdown popup menu with native outline icons and checkmark for Double Tap selection.
     */
    @JvmStatic
    fun showDoubleTapDropdown(
        context: Context,
        anchor: View,
        selected: DoubleTapAction,
        onSelected: (DoubleTapAction) -> Unit
    ) {
        val accent = BalgramSettingsUi.accentColor()
        val textPrimary = BalgramSettingsUi.textPrimary()
        val iconColor = BalgramSettingsUi.textSecondary()

        val popupLayout = ActionBarPopupWindow.ActionBarPopupWindowLayout(context)
        popupLayout.setBackgroundColor(BalgramSettingsUi.elevatedSurfaceColor())
        val popupWindow = ActionBarPopupWindow(
            popupLayout,
            AndroidUtilities.dp(220f),
            LayoutHelper.WRAP_CONTENT
        ).apply {
            setAnimationEnabled(true)
            setAnimationStyle(R.style.PopupContextAnimation2)
            setOutsideTouchable(true)
            setClippingEnabled(true)
            setInputMethodMode(ActionBarPopupWindow.INPUT_METHOD_NOT_NEEDED)
            isFocusable = true
        }

        DoubleTapAction.values().forEach { action ->
            val isSelected = action == selected
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = BalgramSettingsUi.createRowRipple()
                isClickable = true
                isFocusable = true
                setPadding(
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(10f),
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(10f)
                )
                minimumHeight = AndroidUtilities.dp(44f)
                setOnClickListener {
                    popupWindow.dismiss()
                    onSelected(action)
                }
            }
            row.addView(ImageView(context).apply {
                setImageResource(getDoubleTapIconRes(action))
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(if (isSelected) accent else iconColor)
            }, LinearLayout.LayoutParams(AndroidUtilities.dp(21f), AndroidUtilities.dp(21f)).apply {
                rightMargin = AndroidUtilities.dp(13f)
            })
            row.addView(TextView(context).apply {
                text = action.title
                textSize = 15f
                setTextColor(if (isSelected) accent else textPrimary)
                typeface = if (isSelected) AndroidUtilities.bold() else null
            }, LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f))
            if (isSelected) {
                row.addView(ImageView(context).apply {
                    setImageResource(R.drawable.msg_text_check)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setColorFilter(accent)
                }, LinearLayout.LayoutParams(AndroidUtilities.dp(18f), AndroidUtilities.dp(18f)).apply {
                    leftMargin = AndroidUtilities.dp(8f)
                })
            }
            popupLayout.addView(row, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        }

        popupWindow.showAsDropDown(anchor, anchor.width - AndroidUtilities.dp(232f), -anchor.height / 2)
    }
}
