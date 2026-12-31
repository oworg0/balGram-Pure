package com.balgram.pure.pillstack

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import com.balgram.pure.ui.theme.PureUiStyleHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.FragmentSearchField
import org.telegram.ui.Components.ItemOptions
import kotlin.math.abs

/**
 * Interactive compact pill widget rendered inside either FragmentSearchField (default)
 * or the ActionBar right slot (before the overflow button) in DialogsActivity.
 * - Vertical swipe (up/down, default) or horizontal swipe (left/right) switches active widgets.
 * - Tap triggers the widget's configured action (refresh / open URL / copy / edit / pure toggle).
 * - Long press opens quick context menu: Refresh, Copy, Edit.
 */
@SuppressLint("ViewConstructor")
class PillStackBadgeView(
    context: Context,
    private val hostFragment: BaseFragment?,
    private var searchField: FragmentSearchField?,
    private val isPreview: Boolean = false
) : FrameLayout(context), PillStackManager.Listener {

    private val pillContainer = LinearLayout(context)
    private val iconView = ImageView(context)
    private val labelView = TextView(context)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()

    private var previewWidget: PillWidget? = null
    private var previewState: PillRuntimeState? = null
    private var searchOpenHidden = false
    private var headerCompact = false
    private var lastReportedVisible: Boolean? = null
    private var onVisibilityChanged: Runnable? = null

    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var longPressTriggered = false
    private var switching = false
    private val longPressRunnable = Runnable {
        if (!isPreview && !dragging && isAttachedToWindow) {
            longPressTriggered = true
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            showQuickMenu()
        }
    }

    init {
        clipChildren = false
        clipToPadding = false

        pillContainer.orientation = LinearLayout.HORIZONTAL
        pillContainer.gravity = Gravity.CENTER_VERTICAL
        pillContainer.setPadding(
            AndroidUtilities.dp(10f),
            AndroidUtilities.dp(4f),
            AndroidUtilities.dp(11f),
            AndroidUtilities.dp(4f)
        )

        iconView.scaleType = ImageView.ScaleType.FIT_CENTER
        pillContainer.addView(
            iconView,
            LinearLayout.LayoutParams(AndroidUtilities.dp(14f), AndroidUtilities.dp(14f)).apply {
                rightMargin = AndroidUtilities.dp(5f)
            }
        )

        labelView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
        labelView.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        labelView.fontFeatureSettings = "tnum"
        labelView.maxLines = 1
        labelView.ellipsize = TextUtils.TruncateAt.END
        labelView.maxWidth = AndroidUtilities.dp(132f)
        pillContainer.addView(
            labelView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        )

        addView(
            pillContainer,
            LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                AndroidUtilities.dp(30f),
                Gravity.CENTER
            )
        )
        minimumHeight = AndroidUtilities.dp(30f)
        if (!isPreview) {
            isClickable = true
            isFocusable = true
        }
        renderCurrent()
    }

    fun setSearchField(field: FragmentSearchField?) {
        searchField = field
    }

    fun setHeaderCompact(compact: Boolean) {
        if (headerCompact == compact) return
        headerCompact = compact
        if (compact) {
            pillContainer.setPadding(
                AndroidUtilities.dp(9f),
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(4f)
            )
            labelView.maxWidth = AndroidUtilities.dp(104f)
        } else {
            pillContainer.setPadding(
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(11f),
                AndroidUtilities.dp(4f)
            )
            labelView.maxWidth = AndroidUtilities.dp(132f)
        }
        requestLayout()
    }

    fun setOnVisibilityChangedListener(listener: Runnable?) {
        onVisibilityChanged = listener
    }

    fun shouldDisplay(): Boolean {
        if (isPreview) return true
        return PillStackManager.isEnabled() &&
            !searchOpenHidden &&
            PillStackManager.getActiveWidgets().isNotEmpty()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!isPreview) {
            PillStackManager.addListener(this)
            PillStackManager.refreshActiveIfStale()
            renderCurrent()
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        if (!isPreview) {
            PillStackManager.removeListener(this)
        }
        super.onDetachedFromWindow()
    }

    override fun onPillStackChanged() {
        renderCurrent()
    }

    fun setSearchModeActive(searching: Boolean) {
        if (searchOpenHidden == searching) return
        searchOpenHidden = searching
        renderCurrent()
    }

    fun updatePreview(widget: PillWidget, state: PillRuntimeState) {
        previewWidget = widget
        previewState = state
        renderCurrent()
    }

    fun refreshState() {
        renderCurrent()
    }

    private fun currentWidget(): PillWidget? {
        if (isPreview) return previewWidget
        val actives = PillStackManager.getActiveWidgets()
        if (actives.isEmpty()) return null
        val idx = PillStackManager.getSelectedIndex().coerceIn(0, actives.lastIndex)
        return actives[idx]
    }

    private fun notifyVisibilityIfChanged(nowVisible: Boolean) {
        if (isPreview) return
        if (lastReportedVisible == null || nowVisible != lastReportedVisible) {
            lastReportedVisible = nowVisible
            onVisibilityChanged?.run()
        }
    }

    fun renderCurrent() {
        if (!isPreview) {
            val shouldShow = shouldDisplay()
            if (!shouldShow) {
                visibility = View.GONE
                searchField?.updateEndOverlayPadding()
                notifyVisibilityIfChanged(false)
                return
            }
            visibility = View.VISIBLE
        } else {
            visibility = View.VISIBLE
        }

        val widget = currentWidget() ?: run {
            visibility = View.GONE
            searchField?.updateEndOverlayPadding()
            notifyVisibilityIfChanged(false)
            return
        }
        val state = if (isPreview) {
            previewState ?: PillRuntimeState(text = "—", colorArgb = widget.colorArgb, iconKey = widget.iconKey)
        } else {
            PillStackManager.getState(widget)
        }

        val isDark = BalgramSettingsUi.isDark()
        val baseText = Theme.getColor(Theme.key_windowBackgroundWhiteBlackText)
        val effColor = if (state.colorArgb != 0) state.colorArgb else widget.colorArgb
        val pillBg: Int
        val fgColor: Int
        if (effColor != 0) {
            pillBg = PureThemePalette.withAlpha(effColor, if (isDark) 0x30 else 0x1F)
            fgColor = if (isDark) PureThemePalette.mix(effColor, Color.WHITE, 0.25f) else PureThemePalette.mix(effColor, Color.BLACK, 0.15f)
        } else {
            pillBg = PureThemePalette.withAlpha(baseText, if (isDark) 0x1A else 0x0E)
            fgColor = baseText
        }

        pillContainer.background = PureDrawableFactory.createPill(pillBg, 15f)
        val iconKey = state.iconKey.ifBlank { widget.iconKey }
        iconView.setImageDrawable(PillStackIcons.createGlyph(context, iconKey, fgColor))
        val txt = when {
            state.isLoading && state.updatedAtMs == 0L -> "…"
            state.text.isNotBlank() -> state.text
            else -> "—"
        }
        labelView.text = txt
        labelView.setTextColor(fgColor)
        alpha = if (state.isLoading) 0.72f else 1f
        contentDescription = "${widget.displayName(BalgramLocale.isRussian())}: $txt"
        searchField?.updateEndOverlayPadding()
        notifyVisibilityIfChanged(true)
    }

    private fun setParentsDisallowIntercept(disallow: Boolean) {
        var p = parent
        while (p != null) {
            p.requestDisallowInterceptTouchEvent(disallow)
            p = p.parent
        }
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (!isPreview && visibility == View.VISIBLE) {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    setParentsDisallowIntercept(true)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    setParentsDisallowIntercept(false)
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (isPreview || visibility != View.VISIBLE) return false
        val vertical = PillStackManager.isVerticalScroll()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                dragging = false
                longPressTriggered = false
                setParentsDisallowIntercept(true)
                postDelayed(longPressRunnable, longPressTimeout)
                pillContainer.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90L).start()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = event.x - downX
                val dy = event.y - downY
                val primary = if (vertical) dy else dx
                val secondary = if (vertical) dx else dy
                if (!dragging && abs(primary) > touchSlop && abs(primary) > abs(secondary) * 0.85f) {
                    dragging = true
                    removeCallbacks(longPressRunnable)
                    setParentsDisallowIntercept(true)
                }
                if (dragging) {
                    if (vertical) {
                        pillContainer.translationY = (dy * 0.42f).coerceIn(-AndroidUtilities.dpf2(18f), AndroidUtilities.dpf2(18f))
                        pillContainer.translationX = 0f
                        pillContainer.alpha = (1f - abs(dy) / AndroidUtilities.dpf2(72f)).coerceIn(0.42f, 1f)
                    } else {
                        pillContainer.translationX = (dx * 0.45f).coerceIn(-AndroidUtilities.dpf2(26f), AndroidUtilities.dpf2(26f))
                        pillContainer.translationY = 0f
                        pillContainer.alpha = (1f - abs(dx) / AndroidUtilities.dpf2(110f)).coerceIn(0.45f, 1f)
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                setParentsDisallowIntercept(false)
                pillContainer.animate().scaleX(1f).scaleY(1f).setDuration(110L).start()
                val primary = if (vertical) (event.y - downY) else (event.x - downX)
                if (dragging) {
                    val threshold = AndroidUtilities.dpf2(if (vertical) 16f else 22f)
                    if (abs(primary) >= threshold) {
                        switchWidget(if (primary < 0) 1 else -1, vertical)
                    } else {
                        pillContainer.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(140L).start()
                    }
                    dragging = false
                } else if (!longPressTriggered) {
                    performClick()
                    handleTap()
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                setParentsDisallowIntercept(false)
                dragging = false
                pillContainer.animate().scaleX(1f).scaleY(1f).translationX(0f).translationY(0f).alpha(1f).setDuration(120L).start()
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun switchWidget(delta: Int, vertical: Boolean) {
        if (switching) return
        val actives = PillStackManager.getActiveWidgets()
        if (actives.size <= 1) {
            pillContainer.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(140L).start()
            return
        }
        val cur = PillStackManager.getSelectedIndex().coerceIn(0, actives.lastIndex)
        var next = cur + delta
        if (PillStackManager.isInfiniteLoop()) {
            if (next < 0) next = actives.lastIndex
            if (next >= actives.size) next = 0
        } else {
            next = next.coerceIn(0, actives.lastIndex)
            if (next == cur) {
                pillContainer.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(140L).start()
                return
            }
        }
        switching = true
        val distance = AndroidUtilities.dpf2(if (vertical) 14f else 18f)
        val slideOut = if (delta > 0) -distance else distance
        val animOut = pillContainer.animate().alpha(0f).setDuration(95L)
        if (vertical) animOut.translationY(slideOut) else animOut.translationX(slideOut)
        animOut.withEndAction {
            PillStackManager.setSelectedIndex(next)
            if (vertical) {
                pillContainer.translationY = -slideOut
                pillContainer.translationX = 0f
            } else {
                pillContainer.translationX = -slideOut
                pillContainer.translationY = 0f
            }
            renderCurrent()
            pillContainer.animate()
                .translationX(0f)
                .translationY(0f)
                .alpha(1f)
                .setDuration(140L)
                .withEndAction { switching = false }
                .start()
        }.start()
    }

    private fun handleTap() {
        val widget = currentWidget() ?: return
        val state = PillStackManager.getState(widget)
        if (widget.tapAction == PillTapAction.TOGGLE_PURE || isPureInteractivePreset(widget.presetKind)) {
            handlePureWidgetTap(widget)
            return
        }
        when (widget.tapAction) {
            PillTapAction.REFRESH -> {
                PillStackManager.refreshWidget(widget, force = true)
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Обновление…", "Refreshing…"),
                    Toast.LENGTH_SHORT
                ).show()
            }
            PillTapAction.COPY -> copyValue(widget, state)
            PillTapAction.OPEN_URL -> {
                val target = widget.actionUrl.trim().ifEmpty { widget.url.trim() }
                if (target.isNotEmpty()) {
                    try {
                        Browser.openUrl(context, target)
                    } catch (_: Throwable) {
                    }
                } else {
                    copyValue(widget, state)
                }
            }
            PillTapAction.EDIT -> openEditor(widget)
            PillTapAction.TOGGLE_PURE -> handlePureWidgetTap(widget)
        }
    }

    private fun isPureInteractivePreset(kind: PillPresetKind): Boolean = when (kind) {
        PillPresetKind.PURE_GHOST,
        PillPresetKind.PURE_PROXY,
        PillPresetKind.PURE_UPDATE,
        PillPresetKind.PURE_THEME,
        PillPresetKind.PURE_SLEEP,
        PillPresetKind.UNREAD_MENTIONS -> true
        else -> false
    }

    private fun handlePureWidgetTap(widget: PillWidget) {
        when (widget.presetKind) {
            PillPresetKind.PURE_GHOST -> {
                val wasHideOnline = com.balgram.pure.data.ayu.AyuGhostManager.shouldHideOwnOnline()
                val next = !com.balgram.pure.config.BalgramConfig.isAyuGhostEnabled()
                com.balgram.pure.config.BalgramConfig.setAyuGhostEnabled(next)
                val nowHideOnline = com.balgram.pure.data.ayu.AyuGhostManager.shouldHideOwnOnline()
                if (wasHideOnline != nowHideOnline) {
                    com.balgram.pure.data.ayu.AyuGhostManager.onGhostModeStateChanged(nowHideOnline)
                }
                Toast.makeText(
                    context,
                    BalgramLocale.tr(
                        if (next) "Режим призрака включён" else "Режим призрака выключен",
                        if (next) "Ghost mode enabled" else "Ghost mode disabled"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                renderCurrent()
            }
            PillPresetKind.PURE_PROXY, PillPresetKind.PROXY -> {
                val next = !com.balgram.pure.config.BalgramConfig.isTgWsEnabled()
                com.balgram.pure.config.BalgramConfig.setTgWsEnabled(next)
                com.balgram.pure.network.TgWsProxyManager.onSettingsChanged(true)
                Toast.makeText(
                    context,
                    BalgramLocale.tr(
                        if (next) "Обход блокировок включён" else "Обход блокировок выключен",
                        if (next) "Proxy bypass enabled" else "Proxy bypass disabled"
                    ),
                    Toast.LENGTH_SHORT
                ).show()
                renderCurrent()
            }
            PillPresetKind.PURE_UPDATE -> {
                val upd = com.balgram.pure.about.BalgramUpdateChecker.getAvailableUpdate(includeDismissed = true)
                if (upd != null) {
                    val cleanVer = upd.tag.trim().removePrefix("v").removePrefix("V")
                    org.telegram.ui.ActionBar.AlertDialog.Builder(context)
                        .setTitle(BalgramLocale.tr("Доступно обновление v$cleanVer", "Update v$cleanVer available"))
                        .setMessage(upd.releaseNotes.ifBlank {
                            BalgramLocale.tr("Вышла новая версия balGram Pure на GitHub.", "A new version of balGram Pure is available on GitHub.")
                        })
                        .setPositiveButton(BalgramLocale.tr("Скачать", "Download")) { _, _ ->
                            Browser.openUrl(context, upd.apkDownloadUrl)
                        }
                        .setNeutralButton(BalgramLocale.tr("О приложении", "About")) { _, _ ->
                            hostFragment?.presentFragment(com.balgram.pure.ui.AboutBalgramActivity())
                        }
                        .setNegativeButton(BalgramLocale.tr("Закрыть", "Close"), null)
                        .show()
                } else {
                    hostFragment?.presentFragment(com.balgram.pure.ui.AboutBalgramActivity())
                }
            }
            PillPresetKind.PURE_THEME -> {
                val current = com.balgram.pure.config.BalgramConfig.getPureThemeMode()
                val next = when (current) {
                    com.balgram.pure.config.BalgramConfig.PureThemeMode.SYSTEM -> com.balgram.pure.config.BalgramConfig.PureThemeMode.BLACK
                    com.balgram.pure.config.BalgramConfig.PureThemeMode.BLACK -> com.balgram.pure.config.BalgramConfig.PureThemeMode.WHITE
                    com.balgram.pure.config.BalgramConfig.PureThemeMode.WHITE -> com.balgram.pure.config.BalgramConfig.PureThemeMode.EMERALD
                    com.balgram.pure.config.BalgramConfig.PureThemeMode.EMERALD -> com.balgram.pure.config.BalgramConfig.PureThemeMode.BLACK
                }
                com.balgram.pure.config.BalgramConfig.setPureThemeMode(next)
                com.balgram.pure.ui.theme.PureThemeManager.syncNativeThemeForMode(context, next)
                com.balgram.pure.ui.theme.PureThemeManager.applyChanges(context, false)
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Тема: ${next.title}", "Theme: ${next.title}"),
                    Toast.LENGTH_SHORT
                ).show()
                renderCurrent()
            }
            PillPresetKind.PURE_SLEEP -> {
                com.balgram.pure.player.BalgramSleepTimer.showSleepTimerDialog(context) {
                    renderCurrent()
                }
            }
            PillPresetKind.UNREAD_MENTIONS -> {
                val mc = org.telegram.messenger.MessagesController.getInstance(
                    org.telegram.messenger.UserConfig.selectedAccount
                )
                var mentionDialogId = 0L
                var unreadDialogId = 0L
                val dialogs = mc.allDialogs
                for (i in 0 until dialogs.size) {
                    val d = dialogs[i]
                    if (mentionDialogId == 0L && d.unread_mentions_count > 0) {
                        mentionDialogId = d.id
                        break
                    }
                    if (unreadDialogId == 0L && (d.unread_count > 0 || d.unread_mark)) {
                        unreadDialogId = d.id
                    }
                }
                val targetId = if (mentionDialogId != 0L) mentionDialogId else unreadDialogId
                if (targetId != 0L) {
                    val args = android.os.Bundle()
                    if (targetId > 0L) {
                        args.putLong("user_id", targetId)
                    } else {
                        args.putLong("chat_id", -targetId)
                    }
                    hostFragment?.presentFragment(org.telegram.ui.ChatActivity(args))
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Всё прочитано", "All read"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
            else -> {
                PillStackManager.refreshWidget(widget, force = true)
                renderCurrent()
            }
        }
    }

    private fun copyValue(widget: PillWidget, state: PillRuntimeState) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(
                ClipData.newPlainText(
                    widget.displayName(BalgramLocale.isRussian()),
                    state.text
                )
            )
            Toast.makeText(
                context,
                BalgramLocale.tr("Скопировано: ${state.text}", "Copied: ${state.text}"),
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Throwable) {
        }
    }

    private fun openEditor(widget: PillWidget) {
        hostFragment?.presentFragment(PillWidgetEditorActivity(widget.id))
    }

    private fun showQuickMenu() {
        val widget = currentWidget() ?: return
        val state = PillStackManager.getState(widget)
        val frag = hostFragment ?: return
        try {
            val io = ItemOptions.makeOptions(frag, pillContainer)
            io.add(R.drawable.msg_retry, BalgramLocale.tr("Обновить", "Refresh")) {
                PillStackManager.refreshWidget(widget, force = true)
            }
            io.add(R.drawable.msg_copy, BalgramLocale.tr("Копировать", "Copy")) {
                copyValue(widget, state)
            }
            io.add(R.drawable.msg_edit, BalgramLocale.tr("Изменить", "Edit")) {
                openEditor(widget)
            }
            io.show()
        } catch (_: Throwable) {
            openEditor(widget)
        }
    }
}
