package com.balgram.pure.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.pillstack.PillStackManager
import com.balgram.pure.pillstack.PillStackSettingsActivity
import com.balgram.pure.ui.common.BalgramSettingsUi
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment

/**
 * Clean 3-row "Интерфейс" hub:
 * - Навигация
 * - Pill Stack
 * - Скрыть лишнее (all hide toggles in one place)
 *
 * List appearance moved to Appearance ("Внешний вид").
 * "Профили и ID" removed; ID & DC selector moved to Useful features ("Полезные функции").
 */
class InterfaceHubSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Интерфейс", "Interface"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Интерфейс", "Interface"))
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

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Интерфейс", "Interface"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val searchHidden = BalgramConfig.isHideSearchBar()
        val pillCount = PillStackManager.getActiveWidgets().size
        val pillValue = when {
            searchHidden -> BalgramLocale.tr("Скрыт", "Hidden")
            PillStackManager.isEnabled() -> BalgramLocale.trFmt("Вкл. · %d", "On · %d", pillCount)
            else -> BalgramLocale.tr("Выкл.", "Off")
        }

        // No redundant top hero card — ActionBar already displays "Интерфейс".
        val card = BalgramSettingsUi.createCard(context)
        card.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Навигация", "Navigation"),
                subtitle = BalgramLocale.tr(
                    "Нижняя панель, боковое меню и меню списка",
                    "Bottom dock, side drawer & chat list menu"
                ),
                iconRes = R.drawable.msg_list,
                iconTint = accent,
                showDivider = true
            ) { presentFragment(NavigationSettingsActivity()) }
        )

        val pillRow = BalgramSettingsUi.createNavRow(
            context = context,
            title = "Pill Stack",
            subtitle = BalgramLocale.tr(
                "Виджеты внутри строки поиска",
                "Interactive widgets in the search bar"
            ),
            value = pillValue,
            valueColor = if (searchHidden) BalgramSettingsUi.textSecondary() else accent,
            valueAsBadge = !searchHidden && PillStackManager.isEnabled(),
            iconRes = R.drawable.msg_stats,
            iconTint = accent,
            showDivider = true
        ) { presentFragment(PillStackSettingsActivity()) }
        if (searchHidden) {
            BalgramSettingsUi.setSectionEnabled(pillRow, false)
        }
        card.addView(pillRow)

        card.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Скрыть лишнее", "Hide clutter"),
                subtitle = BalgramLocale.tr(
                    "Список чатов, подарки, похожие, AI, промо и меню",
                    "Chat list, gifts, similar, AI, promos & menus"
                ),
                iconRes = R.drawable.msg_block2,
                iconTint = accent,
                showDivider = false
            ) { presentFragment(HideClutterSettingsActivity()) }
        )

        BalgramSettingsUi.addCardWithEdges(container, card, topDp = 8f)

        if (searchHidden) {
            container.addView(
                BalgramSettingsUi.createHintText(
                    context,
                    BalgramLocale.tr(
                        "Pill Stack недоступен, пока скрыта строка поиска.",
                        "Pill Stack is unavailable while the search bar is hidden."
                    ),
                    topDp = 8f
                )
            )
        }
    }
}
