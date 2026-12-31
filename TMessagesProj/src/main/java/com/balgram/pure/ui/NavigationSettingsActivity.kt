package com.balgram.pure.ui

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.ClassicDrawerHelper
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureGraphicsHelper
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.Switch
import java.util.Collections

/**
 * "Навигация" sub-screen under "Интерфейс".
 * Manages bottom dock bar, side drawer, and chat list overflow menu (order + visibility).
 */
class NavigationSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    private var dockExpanded = false
    private var drawerExpanded = false
    private var menuExpanded = false

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Навигация", "Navigation"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Навигация", "Navigation"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 32)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun countDockActiveTabs(): Int {
        var c = 1 // Chats is always active
        if (BalgramConfig.isDockShowContacts()) c++
        if (BalgramConfig.isDockShowMusic()) c++
        if (BalgramConfig.isDockShowSaved()) c++
        if (BalgramConfig.isDockShowCalls()) c++
        if (BalgramConfig.isDockShowSettings()) c++
        if (BalgramConfig.isDockShowPure()) c++
        if (BalgramConfig.isDockShowProfile()) c++
        return c
    }

    private fun countDrawerActive(): Int {
        var c = 0
        if (BalgramConfig.isDrawerShowProfile()) c++
        if (BalgramConfig.isDrawerShowNewGroup()) c++
        if (BalgramConfig.isDrawerShowContacts()) c++
        if (BalgramConfig.isDrawerShowCalls()) c++
        if (BalgramConfig.isDrawerShowSaved()) c++
        if (BalgramConfig.isDrawerShowSettings()) c++
        if (BalgramConfig.isDrawerShowInvite()) c++
        if (BalgramConfig.isDrawerShowFeatures()) c++
        if (BalgramConfig.isDrawerShowBalgram()) c++
        if (BalgramConfig.isDrawerShowThemeToggle()) c++
        if (BalgramConfig.isDrawerShowAccountSwitch()) c++
        return c
    }

    private fun countMenuActive(): Int {
        var c = 0
        if (BalgramConfig.isMenuAddBalgram()) c++
        if (BalgramConfig.isMenuAddThemeToggle()) c++
        if (BalgramConfig.isMenuAddProxyToggle()) c++
        if (BalgramConfig.isMenuAddGhostToggle()) c++
        if (BalgramConfig.isMenuAddSaved()) c++
        if (BalgramConfig.isMenuAddReadAll()) c++
        return c
    }

    private data class ReorderToggleItem(
        val key: String,
        val label: String,
        var checked: Boolean,
        val lockedOn: Boolean = false,
        val onToggle: (Boolean) -> Unit = {}
    )

    private fun populateReorderableList(
        context: Context,
        body: LinearLayout,
        items: List<ReorderToggleItem>,
        accent: Int,
        onOrderChanged: (List<String>) -> Unit,
        onResetOrder: () -> Unit
    ) {
        val mutableItems = ArrayList(items)
        lateinit var touchHelper: ItemTouchHelper

        val rv = RecyclerView(context).apply {
            layoutManager = LinearLayoutManager(context).apply {
                isAutoMeasureEnabled = true
            }
            isNestedScrollingEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            itemAnimator = null
        }

        val adapter = object : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
            override fun getItemCount(): Int = mutableItems.size

            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
                val root = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = RecyclerView.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                }
                return object : RecyclerView.ViewHolder(root) {}
            }

            override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
                val item = mutableItems[position]
                val wrap = holder.itemView as LinearLayout
                wrap.removeAllViews()
                wrap.setBackgroundColor(Color.TRANSPARENT)

                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = BalgramSettingsUi.createRowRipple()
                    minimumHeight = AndroidUtilities.dp(44f)
                    setPadding(
                        AndroidUtilities.dp(15f),
                        AndroidUtilities.dp(7f),
                        AndroidUtilities.dp(8f),
                        AndroidUtilities.dp(7f)
                    )
                    isClickable = !item.lockedOn
                    isFocusable = !item.lockedOn
                    if (item.lockedOn) alpha = 0.7f
                }

                row.addView(
                    TextView(context).apply {
                        text = item.label
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, BalgramSettingsUi.ROW_TITLE_SP)
                        setTextColor(BalgramSettingsUi.textPrimary())
                        maxLines = 1
                    },
                    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                )

                val sw = Switch(context).apply {
                    setColors(
                        Theme.key_switchTrack,
                        Theme.key_switchTrackChecked,
                        Theme.key_windowBackgroundWhite,
                        Theme.key_windowBackgroundWhite
                    )
                    setChecked(item.checked, false)
                    isClickable = false
                    isFocusable = false
                }
                row.addView(
                    sw,
                    LinearLayout.LayoutParams(AndroidUtilities.dp(38f), AndroidUtilities.dp(22f)).apply {
                        leftMargin = AndroidUtilities.dp(10f)
                        rightMargin = AndroidUtilities.dp(8f)
                    }
                )

                if (!item.lockedOn) {
                    row.setOnClickListener {
                        item.checked = !item.checked
                        sw.setChecked(item.checked, true)
                        item.onToggle(item.checked)
                    }
                }

                val handle = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    val barColor = PureThemePalette.withAlpha(BalgramSettingsUi.textSecondary(), 0x99)
                    for (b in 0 until 3) {
                        addView(
                            View(context).apply { background = PureDrawableFactory.createPill(barColor, 1f) },
                            LinearLayout.LayoutParams(
                                AndroidUtilities.dp(15f),
                                AndroidUtilities.dpf2(1.8f).toInt().coerceAtLeast(2)
                            ).apply {
                                if (b > 0) topMargin = AndroidUtilities.dp(3f)
                            }
                        )
                    }
                    setPadding(
                        AndroidUtilities.dp(8f),
                        AndroidUtilities.dp(8f),
                        AndroidUtilities.dp(8f),
                        AndroidUtilities.dp(8f)
                    )
                    setOnTouchListener { _, ev ->
                        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
                            touchHelper.startDrag(holder)
                        }
                        false
                    }
                }
                row.addView(handle, LinearLayout.LayoutParams(AndroidUtilities.dp(34f), AndroidUtilities.dp(34f)))
                wrap.addView(row)
                if (position < mutableItems.lastIndex) {
                    wrap.addView(BalgramSettingsUi.createDivider(context, 15f))
                }
            }
        }
        rv.adapter = adapter

        var dragging = false
        val callback = object : ItemTouchHelper.SimpleCallback(
            ItemTouchHelper.UP or ItemTouchHelper.DOWN,
            0
        ) {
            override fun isLongPressDragEnabled(): Boolean = true

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val from = viewHolder.adapterPosition
                val to = target.adapterPosition
                if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) return false
                Collections.swap(mutableItems, from, to)
                adapter.notifyItemMoved(from, to)
                return true
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder != null) {
                    dragging = true
                    rv.parent?.requestDisallowInterceptTouchEvent(true)
                    rootScroll?.requestDisallowInterceptTouchEvent(true)
                    viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    viewHolder.itemView.setBackgroundColor(BalgramSettingsUi.elevatedSurfaceColor())
                    viewHolder.itemView.animate()
                        .scaleX(1.02f)
                        .scaleY(1.02f)
                        .translationZ(AndroidUtilities.dpf2(6f))
                        .alpha(0.95f)
                        .setDuration(110L)
                        .start()
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                rv.parent?.requestDisallowInterceptTouchEvent(false)
                rootScroll?.requestDisallowInterceptTouchEvent(false)
                viewHolder.itemView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .translationZ(0f)
                    .alpha(1f)
                    .setDuration(110L)
                    .withEndAction {
                        viewHolder.itemView.setBackgroundColor(Color.TRANSPARENT)
                    }
                    .start()
                if (dragging) {
                    dragging = false
                    onOrderChanged(mutableItems.map { it.key })
                    adapter.notifyDataSetChanged()
                }
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}
        }
        touchHelper = ItemTouchHelper(callback)
        touchHelper.attachToRecyclerView(rv)

        body.addView(rv, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        body.addView(BalgramSettingsUi.createDivider(context, 15f))
        body.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Сбросить порядок", "Reset order"),
                titleColor = accent,
                showDivider = false
            ) { onResetOrder() }
        )
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Навигация", "Navigation"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()

        // 1. Вкладки и меню
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Панели и меню", "Bars & menus"),
                topDp = 10f
            )
        )
        val navCard = BalgramSettingsUi.createCard(context)

        var dockCounterRef: TextView? = null
        val (dockRow, dockCounterTv) = BalgramSettingsUi.createCollapsibleRow(
            context = context,
            title = BalgramLocale.tr("Нижняя док-панель", "Bottom dock bar"),
            subtitle = BalgramLocale.tr(
                "Порядок и состав вкладок внизу",
                "Order and visibility of bottom tabs"
            ),
            counterText = "${countDockActiveTabs()}",
            expandedInitial = dockExpanded,
            showDivider = true,
            onToggle = { dockExpanded = it }
        ) { body ->
            val dockOrder = BalgramConfig.getDockOrder().filter { it != "news" }
            val dockMeta = mapOf(
                "chats" to Triple(BalgramLocale.tr("Чаты", "Chats"), true, true),
                "contacts" to Triple(BalgramLocale.tr("Контакты", "Contacts"), BalgramConfig.isDockShowContacts(), false),
                "music" to Triple(BalgramLocale.tr("Музыка", "Music"), BalgramConfig.isDockShowMusic(), false),
                "saved" to Triple(BalgramLocale.tr("Избранное", "Saved Messages"), BalgramConfig.isDockShowSaved(), false),
                "calls" to Triple(BalgramLocale.tr("Звонки", "Calls"), BalgramConfig.isDockShowCalls(), false),
                "settings" to Triple(BalgramLocale.tr("Настройки", "Settings"), BalgramConfig.isDockShowSettings(), false),
                "pure" to Triple("balGram Pure", BalgramConfig.isDockShowPure(), false),
                "profile" to Triple(BalgramLocale.tr("Профиль", "Profile"), BalgramConfig.isDockShowProfile(), false)
            )
            val dockItems = dockOrder.mapNotNull { key ->
                val (label, checked, locked) = dockMeta[key] ?: return@mapNotNull null
                ReorderToggleItem(key, label, checked, lockedOn = locked) { on ->
                    when (key) {
                        "contacts" -> BalgramConfig.setDockShowContacts(on)
                        "music" -> BalgramConfig.setDockShowMusic(on)
                        "saved" -> BalgramConfig.setDockShowSaved(on)
                        "calls" -> BalgramConfig.setDockShowCalls(on)
                        "settings" -> BalgramConfig.setDockShowSettings(on)
                        "pure" -> BalgramConfig.setDockShowPure(on)
                        "profile" -> BalgramConfig.setDockShowProfile(on)
                    }
                    val activeTabs = countDockActiveTabs()
                    dockCounterRef?.text = "$activeTabs"
                    if (on && activeTabs > 5) {
                        Toast.makeText(
                            context,
                            BalgramLocale.tr(
                                "Рекомендуется не более 5 вкладок",
                                "Up to 5 tabs recommended"
                            ),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                    PureGraphicsHelper.notifyUiReload(false)
                }
            }
            populateReorderableList(
                context = context,
                body = body,
                items = dockItems,
                accent = accent,
                onOrderChanged = { newOrder ->
                    val hiddenTail = BalgramConfig.getDockOrder().filter { !newOrder.contains(it) }
                    BalgramConfig.setDockOrder(newOrder + hiddenTail)
                    PureGraphicsHelper.notifyUiReload(false)
                },
                onResetOrder = {
                    BalgramConfig.resetDockOrder()
                    PureGraphicsHelper.notifyUiReload(false)
                    rebuildUi(context)
                }
            )
        }
        dockCounterRef = dockCounterTv
        navCard.addView(dockRow)

        var drawerCounterRef: TextView? = null
        val (drawerRow, drawerCounterTv) = BalgramSettingsUi.createCollapsibleRow(
            context = context,
            title = BalgramLocale.tr("Боковое меню", "Side drawer"),
            subtitle = BalgramLocale.tr(
                "Пункты шторки и быстрые кнопки",
                "Drawer items and quick toggles"
            ),
            counterText = "${countDrawerActive()}/11",
            expandedInitial = drawerExpanded,
            showDivider = true,
            onToggle = { drawerExpanded = it }
        ) { body ->
            val drawerOrder = BalgramConfig.getDrawerOrder()
            val drawerMeta = mapOf(
                "profile" to (BalgramLocale.tr("Мой профиль", "My Profile") to BalgramConfig.isDrawerShowProfile()),
                "new_group" to (BalgramLocale.tr("Новая группа", "New Group") to BalgramConfig.isDrawerShowNewGroup()),
                "contacts" to (BalgramLocale.tr("Контакты", "Contacts") to BalgramConfig.isDrawerShowContacts()),
                "calls" to (BalgramLocale.tr("Звонки", "Calls") to BalgramConfig.isDrawerShowCalls()),
                "saved" to (BalgramLocale.tr("Избранное", "Saved Messages") to BalgramConfig.isDrawerShowSaved()),
                "settings" to (BalgramLocale.tr("Настройки", "Settings") to BalgramConfig.isDrawerShowSettings()),
                "invite" to (BalgramLocale.tr("Пригласить друзей", "Invite Friends") to BalgramConfig.isDrawerShowInvite()),
                "features" to (BalgramLocale.tr("Возможности Telegram", "Telegram Features") to BalgramConfig.isDrawerShowFeatures()),
                "balgram" to ("balGram Pure" to BalgramConfig.isDrawerShowBalgram())
            )
            val drawerItems = drawerOrder.mapNotNull { key ->
                val (label, checked) = drawerMeta[key] ?: return@mapNotNull null
                ReorderToggleItem(key, label, checked) { on ->
                    when (key) {
                        "profile" -> BalgramConfig.setDrawerShowProfile(on)
                        "new_group" -> BalgramConfig.setDrawerShowNewGroup(on)
                        "contacts" -> BalgramConfig.setDrawerShowContacts(on)
                        "calls" -> BalgramConfig.setDrawerShowCalls(on)
                        "saved" -> BalgramConfig.setDrawerShowSaved(on)
                        "settings" -> BalgramConfig.setDrawerShowSettings(on)
                        "invite" -> BalgramConfig.setDrawerShowInvite(on)
                        "features" -> BalgramConfig.setDrawerShowFeatures(on)
                        "balgram" -> BalgramConfig.setDrawerShowBalgram(on)
                    }
                    drawerCounterRef?.text = "${countDrawerActive()}/11"
                    ClassicDrawerHelper.refreshDrawer()
                }
            }
            populateReorderableList(
                context = context,
                body = body,
                items = drawerItems,
                accent = accent,
                onOrderChanged = { newOrder ->
                    BalgramConfig.setDrawerOrder(newOrder)
                    ClassicDrawerHelper.refreshDrawer()
                },
                onResetOrder = {
                    BalgramConfig.resetDrawerOrder()
                    ClassicDrawerHelper.refreshDrawer()
                    rebuildUi(context)
                }
            )
            body.addView(BalgramSettingsUi.createDivider(context, 15f))
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Переключатель темы", "Theme toggle"),
                    checked = BalgramConfig.isDrawerShowThemeToggle(),
                    showDivider = true
                ) { on ->
                    BalgramConfig.setDrawerShowThemeToggle(on)
                    drawerCounterRef?.text = "${countDrawerActive()}/11"
                    ClassicDrawerHelper.refreshDrawer()
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Смена аккаунта", "Account switcher"),
                    checked = BalgramConfig.isDrawerShowAccountSwitch(),
                    showDivider = false
                ) { on ->
                    BalgramConfig.setDrawerShowAccountSwitch(on)
                    drawerCounterRef?.text = "${countDrawerActive()}/11"
                    ClassicDrawerHelper.refreshDrawer()
                }
            )
        }
        drawerCounterRef = drawerCounterTv
        navCard.addView(drawerRow)

        var menuCounterRef: TextView? = null
        val (menuRow, menuCounterTv) = BalgramSettingsUi.createCollapsibleRow(
            context = context,
            title = BalgramLocale.tr("Меню ⋮ списка чатов", "Chat list ⋮ menu"),
            subtitle = BalgramLocale.tr(
                "Быстрые действия в шапке чатов",
                "Quick actions in the chat list menu"
            ),
            counterText = "${countMenuActive()}/6",
            expandedInitial = menuExpanded,
            showDivider = false,
            onToggle = { menuExpanded = it }
        ) { body ->
            val menuOrder = BalgramConfig.getDialogsMenuOrder()
            val menuMeta = mapOf(
                "balgram" to ("balGram Pure" to BalgramConfig.isMenuAddBalgram()),
                "theme" to (BalgramLocale.tr("Переключить тему", "Toggle theme") to BalgramConfig.isMenuAddThemeToggle()),
                "proxy" to (BalgramLocale.tr("Обход блокировок", "Toggle proxy") to BalgramConfig.isMenuAddProxyToggle()),
                "ghost" to (BalgramLocale.tr("Режим призрака", "Ghost mode") to BalgramConfig.isMenuAddGhostToggle()),
                "saved" to (BalgramLocale.tr("Избранное", "Saved Messages") to BalgramConfig.isMenuAddSaved()),
                "read_all" to (BalgramLocale.tr("Прочитать все", "Mark all read") to BalgramConfig.isMenuAddReadAll())
            )
            val menuItems = menuOrder.mapNotNull { key ->
                val (label, checked) = menuMeta[key] ?: return@mapNotNull null
                ReorderToggleItem(key, label, checked) { on ->
                    when (key) {
                        "balgram" -> BalgramConfig.setMenuAddBalgram(on)
                        "theme" -> BalgramConfig.setMenuAddThemeToggle(on)
                        "proxy" -> BalgramConfig.setMenuAddProxyToggle(on)
                        "ghost" -> BalgramConfig.setMenuAddGhostToggle(on)
                        "saved" -> BalgramConfig.setMenuAddSaved(on)
                        "read_all" -> BalgramConfig.setMenuAddReadAll(on)
                    }
                    menuCounterRef?.text = "${countMenuActive()}/6"
                }
            }
            populateReorderableList(
                context = context,
                body = body,
                items = menuItems,
                accent = accent,
                onOrderChanged = { newOrder ->
                    BalgramConfig.setDialogsMenuOrder(newOrder)
                    PureGraphicsHelper.notifyUiReload(false)
                },
                onResetOrder = {
                    BalgramConfig.resetDialogsMenuOrder()
                    PureGraphicsHelper.notifyUiReload(false)
                    rebuildUi(context)
                }
            )
        }
        menuCounterRef = menuCounterTv
        navCard.addView(menuRow)
        BalgramSettingsUi.addCardWithEdges(container, navCard)

        // 2. Вид док-панели
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Поведение док-панели", "Dock behavior")
            )
        )
        val dockStyleCard = BalgramSettingsUi.createCard(context)
        val labelsHidden = BalgramConfig.isDockIconOnly() ||
            (BalgramSettingsUi.isPill() && BalgramConfig.isMinimalPillHideDockLabels())
        dockStyleCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть подписи вкладок", "Hide tab labels"),
                subtitle = BalgramLocale.tr(
                    "Адаптивно оставляет только иконки в текущем стиле панели",
                    "Adaptively shows icons only in the active dock style"
                ),
                checked = labelsHidden,
                showDivider = true
            ) { on ->
                BalgramConfig.setDockIconOnly(on)
                BalgramConfig.setMinimalPillHideDockLabels(on)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        dockStyleCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Компактная панель", "Compact dock"),
                subtitle = BalgramLocale.tr(
                    "Уменьшает высоту нижней панели",
                    "Reduces bottom dock bar height"
                ),
                checked = BalgramConfig.isDockCompact(),
                showDivider = true
            ) { on ->
                BalgramConfig.setDockCompact(on)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        dockStyleCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Не прятать при скролле", "Keep visible on scroll"),
                subtitle = BalgramLocale.tr(
                    "Если выкл., панель прячется при прокрутке вниз",
                    "When off, dock hides while scrolling down"
                ),
                checked = BalgramConfig.isDockKeepVisibleOnScroll(),
                showDivider = false
            ) { on ->
                BalgramConfig.setDockKeepVisibleOnScroll(on)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, dockStyleCard)
    }
}
