package com.balgram.pure.ui

import android.content.Context
import android.graphics.Color
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.pillstack.PillStackSettingsActivity
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.ClassicDrawerHelper
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureGraphicsHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment

/**
 * "Interface elements" settings screen (bilingual RU/EN).
 * Controls visibility and quick additions across navigation, chat list,
 * chats/profiles, Telegram AI, Telegram Premium, Telegram settings,
 * and Telegram sub-settings screens (Chat Settings, Language, Privacy, Data & Storage).
 */
class InterfaceElementsSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    private var dockExpanded = false
    private var drawerExpanded = false
    private var menuExpanded = false
    private var aiExpanded = false
    private var premiumExpanded = false
    private var settingsExpanded = false

    private var savedAiMask: BooleanArray? = null
    private var savedPremiumMask: BooleanArray? = null
    private var savedSettingsMask: BooleanArray? = null

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Элементы интерфейса", "Interface elements"))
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

    private fun currentAiMask(): BooleanArray = booleanArrayOf(
        BalgramConfig.isHideAiEditor(),
        BalgramConfig.isHideAiSummary(),
        BalgramConfig.isHideAiIvSummary()
    )

    private fun applyAiMask(mask: BooleanArray) {
        BalgramConfig.setHideAiEditor(mask[0])
        BalgramConfig.setHideAiSummary(mask[1])
        BalgramConfig.setHideAiIvSummary(mask[2])
    }

    private fun currentPremiumMask(): BooleanArray = booleanArrayOf(
        BalgramConfig.isHideEmojiStatus(),
        BalgramConfig.isHideAnimatedAvatars(),
        BalgramConfig.isHideStarReactions(),
        BalgramConfig.isHideStickerEffects(),
        BalgramConfig.isHideBoostCounter()
    )

    private fun applyPremiumMask(mask: BooleanArray) {
        BalgramConfig.setHideEmojiStatus(mask[0])
        BalgramConfig.setHideAnimatedAvatars(mask[1])
        BalgramConfig.setHideStarReactions(mask[2])
        BalgramConfig.setHideStickerEffects(mask[3])
        BalgramConfig.setHideBoostCounter(mask[4])
    }

    private fun currentSettingsMask(): BooleanArray = booleanArrayOf(
        BalgramConfig.isHideSettingsPremium(),
        BalgramConfig.isHideSettingsStarsWallet(),
        BalgramConfig.isHideSettingsBusiness(),
        BalgramConfig.isHideSettingsGift(),
        BalgramConfig.isHideSettingsPower(),
        BalgramConfig.isHideSettingsAskQuestion(),
        BalgramConfig.isHideSettingsFaq(),
        BalgramConfig.isHideSettingsPrivacyPolicy(),
        BalgramConfig.isHideSettingsFeatures()
    )

    private fun applySettingsMask(mask: BooleanArray) {
        BalgramConfig.setHideSettingsPremium(mask[0])
        BalgramConfig.setHideSettingsStarsWallet(mask[1])
        BalgramConfig.setHideSettingsBusiness(mask[2])
        BalgramConfig.setHideSettingsGift(mask[3])
        BalgramConfig.setHideSettingsPower(mask[4])
        BalgramConfig.setHideSettingsAskQuestion(mask[5])
        BalgramConfig.setHideSettingsFaq(mask[6])
        BalgramConfig.setHideSettingsPrivacyPolicy(mask[7])
        BalgramConfig.setHideSettingsFeatures(mask[8])
    }

    private fun createOrderMoveBtn(
        context: Context,
        symbol: String,
        enabled: Boolean,
        accent: Int,
        onClick: () -> Unit
    ): TextView = TextView(context).apply {
        text = symbol
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
        typeface = AndroidUtilities.bold()
        gravity = Gravity.CENTER
        setTextColor(if (enabled) accent else BalgramSettingsUi.textHint())
        alpha = if (enabled) 1f else 0.32f
        isEnabled = enabled
        isClickable = enabled
        background = if (enabled) {
            PureDrawableFactory.createRoundedRect(
                Color.argb(24, Color.red(accent), Color.green(accent), Color.blue(accent)),
                8f
            )
        } else null
        setOnClickListener { if (enabled) onClick() }
    }

    private data class ReorderToggleItem(
        val key: String,
        val label: String,
        val checked: Boolean,
        val lockedOn: Boolean = false,
        val onToggle: (Boolean) -> Unit = {}
    )

    private fun populateReorderableList(
        context: Context,
        body: LinearLayout,
        items: List<ReorderToggleItem>,
        accent: Int,
        onSwap: (Int, Int) -> Unit,
        onResetOrder: () -> Unit
    ) {
        items.forEachIndexed { idx, item ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(AndroidUtilities.dp(10f), AndroidUtilities.dp(2f), AndroidUtilities.dp(12f), AndroidUtilities.dp(2f))
            }

            val controlsCol = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            controlsCol.addView(
                createOrderMoveBtn(context, "↑", idx > 0, accent) { onSwap(idx, idx - 1) },
                LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f)).apply {
                    rightMargin = AndroidUtilities.dp(3f)
                }
            )
            controlsCol.addView(
                createOrderMoveBtn(context, "↓", idx < items.lastIndex, accent) { onSwap(idx, idx + 1) },
                LinearLayout.LayoutParams(AndroidUtilities.dp(28f), AndroidUtilities.dp(28f))
            )
            row.addView(controlsCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                rightMargin = AndroidUtilities.dp(4f)
            })

            val switchRow = BalgramSettingsUi.createSwitchRow(
                context = context,
                title = item.label,
                checked = item.checked,
                showDivider = false
            ) { on ->
                if (!item.lockedOn) {
                    item.onToggle(on)
                }
            }
            if (item.lockedOn) {
                BalgramSettingsUi.setSectionEnabled(switchRow, false, disabledAlpha = 0.65f)
            }
            row.addView(switchRow, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            body.addView(row)
            body.addView(BalgramSettingsUi.createDivider(context, 16f))
        }

        body.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Сбросить порядок", "Reset order"),
                titleColor = accent,
                showDivider = false
            ) { onResetOrder() }
        )
    }

    private fun swapKeys(order: List<String>, fromIdx: Int, toIdx: Int): List<String> {
        val m = order.toMutableList()
        val tmp = m[fromIdx]
        m[fromIdx] = m[toIdx]
        m[toIdx] = tmp
        return m
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)
        actionBar.setTitle(BalgramLocale.tr("Элементы интерфейса", "Interface elements"))

        val accent = BalgramSettingsUi.accentColor()

        // 0. Pill Stack quick link
        val pillCard = BalgramSettingsUi.createCard(context)
        val pillRow = BalgramSettingsUi.createNavRow(
            context = context,
            title = "Pill Stack",
            subtitle = BalgramLocale.tr(
                "Виджеты в строке поиска",
                "Widgets inside the search bar"
            ),
            showDivider = false
        ) { presentFragment(PillStackSettingsActivity()) }
        if (BalgramConfig.isHideSearchBar()) {
            BalgramSettingsUi.setSectionEnabled(pillRow, false)
        }
        pillCard.addView(pillRow)
        BalgramSettingsUi.addCardWithEdges(container, pillCard, topDp = 10f)

        // 1. Navigation
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Навигация", "Navigation")))
        val navCard = BalgramSettingsUi.createCard(context)

        var dockCounterRef: TextView? = null
        val (dockRow, dockCounterTv) = BalgramSettingsUi.createCollapsibleRow(
            context = context,
            title = BalgramLocale.tr("Нижняя док-панель", "Bottom dock bar"),
            counterText = "${countDockActiveTabs()}",
            subtitle = BalgramLocale.tr(
                "Чаты всегда видны · порядок ↑/↓ · лучше до 5 вкладок",
                "Chats always shown · order ↑/↓ · up to 5 tabs best"
            ),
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
                        android.widget.Toast.makeText(
                            context,
                            BalgramLocale.tr(
                                "Рекомендуется не более 5 вкладок, чтобы не сжимать док",
                                "Up to 5 tabs recommended to avoid crowding the dock"
                            ),
                            android.widget.Toast.LENGTH_SHORT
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
                onSwap = { from, to ->
                    val fullOrder = BalgramConfig.getDockOrder().toMutableList()
                    val kFrom = dockItems[from].key
                    val kTo = dockItems[to].key
                    val i1 = fullOrder.indexOf(kFrom)
                    val i2 = fullOrder.indexOf(kTo)
                    if (i1 >= 0 && i2 >= 0) {
                        BalgramConfig.setDockOrder(swapKeys(fullOrder, i1, i2))
                        PureGraphicsHelper.notifyUiReload(false)
                        rebuildUi(context)
                    }
                },
                onResetOrder = {
                    BalgramConfig.resetDockOrder()
                    PureGraphicsHelper.notifyUiReload(false)
                    rebuildUi(context)
                }
            )
            body.addView(BalgramSettingsUi.createDivider(context, 16f))
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Только иконки (без подписей)", "Icons only (no labels)"),
                    checked = BalgramConfig.isDockIconOnly(),
                    showDivider = true
                ) { on ->
                    BalgramConfig.setDockIconOnly(on)
                    PureGraphicsHelper.notifyUiReload(false)
                }
            )
            body.addView(
                BalgramSettingsUi.createSwitchRow(
                    context = context,
                    title = BalgramLocale.tr("Компактная док-панель", "Compact dock bar"),
                    checked = BalgramConfig.isDockCompact(),
                    showDivider = false
                ) { on ->
                    BalgramConfig.setDockCompact(on)
                    PureGraphicsHelper.notifyUiReload(false)
                }
            )
        }
        dockCounterRef = dockCounterTv
        navCard.addView(dockRow)

        var drawerCounterRef: TextView? = null
        val (drawerRow, drawerCounterTv) = BalgramSettingsUi.createCollapsibleRow(
            context = context,
            title = BalgramLocale.tr("Боковое меню", "Side drawer"),
            subtitle = BalgramLocale.tr("Только для Old Classic · порядок ↑/↓", "Old Classic only · order ↑/↓"),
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
                onSwap = { from, to ->
                    BalgramConfig.setDrawerOrder(swapKeys(drawerOrder, from, to))
                    ClassicDrawerHelper.refreshDrawer()
                    rebuildUi(context)
                },
                onResetOrder = {
                    BalgramConfig.resetDrawerOrder()
                    ClassicDrawerHelper.refreshDrawer()
                    rebuildUi(context)
                }
            )
            body.addView(BalgramSettingsUi.createDivider(context, 16f))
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
            subtitle = BalgramLocale.tr("Порядок пунктов и быстрых кнопок ↑/↓", "Order of items & quick buttons ↑/↓"),
            counterText = "${countMenuActive()}/6",
            expandedInitial = menuExpanded,
            showDivider = false,
            onToggle = { menuExpanded = it }
        ) { body ->
            val menuOrder = BalgramConfig.getDialogsMenuOrder()
            val menuMeta = mapOf(
                "balgram" to (BalgramLocale.tr("Настройки balGram Pure", "balGram Pure settings") to BalgramConfig.isMenuAddBalgram()),
                "theme" to (BalgramLocale.tr("Переключить тему", "Toggle theme") to BalgramConfig.isMenuAddThemeToggle()),
                "proxy" to (BalgramLocale.tr("Переключить обход блокировок", "Toggle proxy bypass") to BalgramConfig.isMenuAddProxyToggle()),
                "ghost" to (BalgramLocale.tr("Режим призрака", "Ghost mode") to BalgramConfig.isMenuAddGhostToggle()),
                "saved" to (BalgramLocale.tr("Избранное", "Saved Messages") to BalgramConfig.isMenuAddSaved()),
                "read_all" to (BalgramLocale.tr("Прочитать все чаты", "Mark all as read") to BalgramConfig.isMenuAddReadAll())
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
                onSwap = { from, to ->
                    BalgramConfig.setDialogsMenuOrder(swapKeys(menuOrder, from, to))
                    PureGraphicsHelper.notifyUiReload(false)
                    rebuildUi(context)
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

        // 2. Chat list (hide elements)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Список чатов", "Chat list")))
        val listHideCard = BalgramSettingsUi.createCard(context)
        listHideCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть истории", "Hide Stories"),
                checked = BalgramConfig.isHideStoriesPanel(),
                showDivider = true
            ) {
                BalgramConfig.setHideStoriesPanel(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listHideCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть строку поиска", "Hide search bar"),
                subtitle = BalgramLocale.tr(
                    "Оставляет иконку лупы в шапке (скрывает Pill Stack)",
                    "Keeps search icon in the header (hides Pill Stack)"
                ),
                checked = BalgramConfig.isHideSearchBar(),
                showDivider = true
            ) {
                BalgramConfig.setHideSearchBar(it)
                BalgramSettingsUi.setSectionEnabled(pillRow, !it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listHideCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть кнопку нового чата", "Hide new chat button"),
                checked = BalgramConfig.isHideFabButton(),
                showDivider = true
            ) {
                BalgramConfig.setHideFabButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listHideCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть кнопку камеры", "Hide camera button"),
                checked = BalgramConfig.isHideMainCameraButton(),
                showDivider = true
            ) {
                BalgramConfig.setHideMainCameraButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listHideCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть вкладку «Все чаты»", "Hide “All Chats” tab"),
                subtitle = BalgramLocale.tr("При наличии папок", "When folders are present"),
                checked = BalgramConfig.isHideAllChatsTab(),
                showDivider = true
            ) {
                BalgramConfig.setHideAllChatsTab(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listHideCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть архив из списка чатов", "Hide archive from chat list"),
                checked = BalgramConfig.isHideArchive(),
                showDivider = false
            ) {
                BalgramConfig.setHideArchive(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, listHideCard)

        // 3. Chats & profiles
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Чаты и профили", "Chats & profiles")))
        val chatsCard = BalgramSettingsUi.createCard(context)
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть приветственный стикер", "Hide greeting sticker"),
                subtitle = BalgramLocale.tr("В новых диалогах", "In new dialogs"),
                checked = BalgramConfig.isHideGreetingSticker(),
                showDivider = true
            ) {
                BalgramConfig.setHideGreetingSticker(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть стикеры в пустых группах", "Hide empty group stickers"),
                checked = BalgramConfig.isHideEmptyGroupStickers(),
                showDivider = true
            ) {
                BalgramConfig.setHideEmptyGroupStickers(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть кнопки звонков", "Hide call buttons"),
                subtitle = BalgramLocale.tr("В шапке чата и профилях", "In chat headers and profiles"),
                checked = BalgramConfig.isHideChatCallButton(),
                showDivider = true
            ) {
                BalgramConfig.setHideChatCallButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть кнопки подарков", "Hide gift buttons"),
                subtitle = BalgramLocale.tr("В поле ввода и профилях", "In input bar and profiles"),
                checked = BalgramConfig.isHideGiftButton(),
                showDivider = true
            ) {
                BalgramConfig.setHideGiftButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть похожие каналы", "Hide similar channels"),
                checked = BalgramConfig.isHideSimilarChannels(),
                showDivider = true
            ) {
                BalgramConfig.setHideSimilarChannels(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрывать похожих ботов", "Hide similar bots"),
                subtitle = BalgramLocale.tr(
                    "Не запрашивает и не показывает вкладку похожих ботов",
                    "Stops loading and hides the similar bots tab"
                ),
                checked = BalgramConfig.isHideSimilarBots(),
                showDivider = true
            ) {
                BalgramConfig.setHideSimilarBots(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Кнопка «К первому сообщению»", "“Go to first message” button"),
                subtitle = BalgramLocale.tr("В меню чата", "In chat menu"),
                checked = BalgramConfig.isAddScrollToFirstButton(),
                showDivider = true
            ) {
                BalgramConfig.setAddScrollToFirstButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )

        val idDcMode = BalgramConfig.getShowIdAndDcMode()
        val idDcOn = idDcMode != BalgramConfig.ID_DC_OFF
        lateinit var idDcExtras: LinearLayout
        chatsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Показывать ID и DC в профиле", "Show ID & DC in profile"),
                subtitle = BalgramLocale.tr(
                    "Две строки: ID и DC, город, страна",
                    "Two lines: ID and DC, city, country"
                ),
                checked = idDcOn,
                showDivider = true
            ) { on ->
                BalgramConfig.setShowIdAndDcMode(
                    if (on) BalgramConfig.ID_DC_BOT_API else BalgramConfig.ID_DC_OFF
                )
                BalgramSettingsUi.setSectionEnabled(idDcExtras, on)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        idDcExtras = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        idDcExtras.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Быстрое копирование ID", "Quick copy ID"),
                subtitle = BalgramLocale.tr("Копировать только ID нажатием по строке", "Tap row to copy numeric ID only"),
                checked = BalgramConfig.isFastCopyIdInProfile(),
                showDivider = false
            ) {
                BalgramConfig.setFastCopyIdInProfile(it)
            }
        )
        BalgramSettingsUi.setSectionEnabled(idDcExtras, idDcOn)
        chatsCard.addView(idDcExtras)
        BalgramSettingsUi.addCardWithEdges(container, chatsCard)

        // 4. Built-in Telegram AI (hide)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Встроенный AI Telegram", "Built-in Telegram AI")))
        val aiCard = BalgramSettingsUi.createCard(context)
        val aiMask = currentAiMask()
        var aiRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val aiRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Скрыть AI Telegram", "Hide Telegram AI"),
            counterText = "${aiMask.count { it }}/3",
            checked = aiMask.any { it },
            expandedInitial = aiExpanded,
            showDivider = false,
            onExpandedChanged = { aiExpanded = it },
            onCheckedChanged = { on ->
                if (!on) {
                    val prev = currentAiMask()
                    if (prev.any { it }) savedAiMask = prev
                    applyAiMask(BooleanArray(3) { false })
                } else {
                    val restore = savedAiMask?.takeIf { it.any { b -> b } } ?: BooleanArray(3) { true }
                    applyAiMask(restore)
                }
                PureGraphicsHelper.notifyUiReload(false)
                rebuildUi(context)
            }
        ) { body ->
            val items = listOf(
                Triple(BalgramLocale.tr("AI-редактор текста", "AI text editor"), BalgramLocale.tr("В поле ввода и контекстном меню", "In input bar and context menu")) { v: Boolean -> BalgramConfig.setHideAiEditor(v) },
                Triple(BalgramLocale.tr("Саммари сообщений", "Message summaries"), BalgramLocale.tr("Кнопка краткого пересказа Telegram", "Telegram summary button")) { v: Boolean -> BalgramConfig.setHideAiSummary(v) },
                Triple(BalgramLocale.tr("Саммари в Instant View", "Instant View summaries"), null) { v: Boolean -> BalgramConfig.setHideAiIvSummary(v) }
            )
            val states = currentAiMask()
            items.forEachIndexed { idx, (label, sub, setter) ->
                body.addView(
                    BalgramSettingsUi.createSwitchRow(
                        context = context,
                        title = label,
                        subtitle = sub,
                        checked = states[idx],
                        showDivider = idx < items.lastIndex
                    ) { on ->
                        setter(on)
                        val c = currentAiMask().count { it }
                        aiRowRef?.updateCounter("$c/3")
                        if (c == 0) aiRowRef?.setChecked(false, animate = true, notify = false)
                        PureGraphicsHelper.notifyUiReload(false)
                    }
                )
            }
        }
        aiRowRef = aiRow
        aiCard.addView(aiRow.root)
        BalgramSettingsUi.addCardWithEdges(container, aiCard)

        // 5. Telegram Premium elements (hide)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Элементы Telegram Premium", "Telegram Premium elements")))
        val premiumCard = BalgramSettingsUi.createCard(context)
        val premMask = currentPremiumMask()
        var premRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val premRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Скрыть элементы Premium", "Hide Premium elements"),
            counterText = "${premMask.count { it }}/5",
            checked = premMask.any { it },
            expandedInitial = premiumExpanded,
            showDivider = false,
            onExpandedChanged = { premiumExpanded = it },
            onCheckedChanged = { on ->
                if (!on) {
                    val prev = currentPremiumMask()
                    if (prev.any { it }) savedPremiumMask = prev
                    applyPremiumMask(BooleanArray(5) { false })
                } else {
                    val restore = savedPremiumMask?.takeIf { it.any { b -> b } } ?: BooleanArray(5) { true }
                    applyPremiumMask(restore)
                }
                PureGraphicsHelper.notifyUiReload(false)
                rebuildUi(context)
            }
        ) { body ->
            val items = listOf(
                Triple(BalgramLocale.tr("Эмодзи-статусы", "Emoji statuses"), BalgramLocale.tr("Возле имён в списке, шапке и профиле", "Next to names in lists, headers & profiles")) { v: Boolean -> BalgramConfig.setHideEmojiStatus(v) },
                Triple(BalgramLocale.tr("Анимированные аватары", "Animated avatars"), BalgramLocale.tr("Показывать статичный кадр", "Show static frame instead")) { v: Boolean -> BalgramConfig.setHideAnimatedAvatars(v) },
                Triple(BalgramLocale.tr("Звёзды в реакциях", "Star reactions"), BalgramLocale.tr("Скрывать платные звёздные реакции", "Hide paid star reactions")) { v: Boolean -> BalgramConfig.setHideStarReactions(v) },
                Triple(BalgramLocale.tr("Эффекты стикеров", "Sticker effects"), BalgramLocale.tr("Без полноэкранных эффектов", "Disable fullscreen effects")) { v: Boolean -> BalgramConfig.setHideStickerEffects(v) },
                Triple(BalgramLocale.tr("Счётчик бустов", "Boost counter"), null) { v: Boolean -> BalgramConfig.setHideBoostCounter(v) }
            )
            val states = currentPremiumMask()
            items.forEachIndexed { idx, (label, sub, setter) ->
                body.addView(
                    BalgramSettingsUi.createSwitchRow(
                        context = context,
                        title = label,
                        subtitle = sub,
                        checked = states[idx],
                        showDivider = idx < items.lastIndex
                    ) { on ->
                        setter(on)
                        val c = currentPremiumMask().count { it }
                        premRowRef?.updateCounter("$c/5")
                        if (c == 0) premRowRef?.setChecked(false, animate = true, notify = false)
                        PureGraphicsHelper.notifyUiReload(false)
                    }
                )
            }
        }
        premRowRef = premRow
        premiumCard.addView(premRow.root)
        BalgramSettingsUi.addCardWithEdges(container, premiumCard)

        // 6. Telegram Settings (hide top-level rows)
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Настройки Telegram", "Telegram settings")))
        val settingsCard = BalgramSettingsUi.createCard(context)
        val setMask = currentSettingsMask()
        var setRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val setRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Скрываемые пункты", "Hidden rows"),
            counterText = "${setMask.count { it }}/9",
            checked = setMask.any { it },
            expandedInitial = settingsExpanded,
            showDivider = false,
            onExpandedChanged = { settingsExpanded = it },
            onCheckedChanged = { on ->
                if (!on) {
                    val prev = currentSettingsMask()
                    if (prev.any { it }) savedSettingsMask = prev
                    applySettingsMask(BooleanArray(9) { false })
                } else {
                    val restore = savedSettingsMask?.takeIf { it.any { b -> b } } ?: BooleanArray(9) { true }
                    applySettingsMask(restore)
                }
                PureGraphicsHelper.notifyUiReload(false)
                rebuildUi(context)
            }
        ) { body ->
            val items = listOf(
                Pair("Telegram Premium") { v: Boolean -> BalgramConfig.setHideSettingsPremium(v) },
                Pair(BalgramLocale.tr("Telegram Stars / Кошелёк", "Telegram Stars / Wallet")) { v: Boolean -> BalgramConfig.setHideSettingsStarsWallet(v) },
                Pair(BalgramLocale.tr("Telegram для бизнеса", "Telegram Business")) { v: Boolean -> BalgramConfig.setHideSettingsBusiness(v) },
                Pair(BalgramLocale.tr("Отправить подарок", "Send a Gift")) { v: Boolean -> BalgramConfig.setHideSettingsGift(v) },
                Pair(BalgramLocale.tr("Энергосбережение", "Power Saving")) { v: Boolean -> BalgramConfig.setHideSettingsPower(v) },
                Pair(BalgramLocale.tr("Задать вопрос", "Ask a Question")) { v: Boolean -> BalgramConfig.setHideSettingsAskQuestion(v) },
                Pair(BalgramLocale.tr("Вопросы о Telegram", "Telegram FAQ")) { v: Boolean -> BalgramConfig.setHideSettingsFaq(v) },
                Pair(BalgramLocale.tr("Политика конфиденциальности", "Privacy Policy")) { v: Boolean -> BalgramConfig.setHideSettingsPrivacyPolicy(v) },
                Pair(BalgramLocale.tr("Возможности Telegram", "Telegram Features")) { v: Boolean -> BalgramConfig.setHideSettingsFeatures(v) }
            )
            val states = currentSettingsMask()
            items.forEachIndexed { idx, (label, setter) ->
                body.addView(
                    BalgramSettingsUi.createSwitchRow(
                        context = context,
                        title = label,
                        checked = states[idx],
                        showDivider = idx < items.lastIndex
                    ) { on ->
                        setter(on)
                        val c = currentSettingsMask().count { it }
                        setRowRef?.updateCounter("$c/9")
                        if (c == 0) setRowRef?.setChecked(false, animate = true, notify = false)
                        PureGraphicsHelper.notifyUiReload(false)
                    }
                )
            }
        }
        setRowRef = setRow
        settingsCard.addView(setRow.root)
        BalgramSettingsUi.addCardWithEdges(container, settingsCard)

        // 7. Telegram sub-settings (hide inside child screens)
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Поднастройки Telegram (скрытие)", "Telegram sub-settings (hide)")
            )
        )
        val subCard = BalgramSettingsUi.createCard(context)
        subCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Баннеры и подсказки", "Banners & hints"),
                subtitle = BalgramLocale.tr(
                    "В настройках чатов",
                    "In Chat Settings"
                ),
                checked = BalgramConfig.isHideSubThemeBanners(),
                showDivider = true
            ) {
                BalgramConfig.setHideSubThemeBanners(it)
            }
        )
        subCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Дублирующие разделы", "Duplicate sections"),
                subtitle = BalgramLocale.tr(
                    "В настройках чатов: вид списка и иконки",
                    "In Chat Settings: list view & icons"
                ),
                checked = BalgramConfig.isHideSubThemeDuplicates(),
                showDivider = true
            ) {
                BalgramConfig.setHideSubThemeDuplicates(it)
            }
        )
        subCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Перевод в разделе «Язык»", "Translate block in Language"),
                subtitle = BalgramLocale.tr(
                    "Если перевод настраивается здесь",
                    "When configured in balGram Pure"
                ),
                checked = BalgramConfig.isHideSubLangTranslate(),
                showDivider = true
            ) {
                BalgramConfig.setHideSubLangTranslate(it)
            }
        )
        subCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Промо и бизнес-пункты", "Promo & business rows"),
                subtitle = BalgramLocale.tr(
                    "В «Конфиденциальности»: подарки, музыка и Premium-строки",
                    "In Privacy: gifts, music & Premium-locked rows"
                ),
                checked = BalgramConfig.isHideSubPrivacyPromo(),
                showDivider = true
            ) {
                BalgramConfig.setHideSubPrivacyPromo(it)
            }
        )
        subCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Обычный «Прокси»", "Default “Proxy”"),
                subtitle = BalgramLocale.tr(
                    "В «Данных и памяти», если включён встроенный обход",
                    "In Data & Storage when built-in bypass is used"
                ),
                checked = BalgramConfig.isHideSubDataProxy(),
                showDivider = false
            ) {
                BalgramConfig.setHideSubDataProxy(it)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, subCard)
    }
}
