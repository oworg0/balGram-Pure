package com.balgram.pure.ui

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.about.BalgramSupportConfig
import com.balgram.pure.about.BalgramUpdateChecker
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.data.gid.GidScamBaseManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.network.TgWsProxyEngine
import com.balgram.pure.network.TgWsProxyManager
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.search.BalgramSettingsSearchIndex
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.messenger.browser.Browser
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.ActionBarMenuItem
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper

/**
 * Compact, clean main settings hub for balGram Pure.
 * Right side of rows stays completely clean (version shown ONLY on "О balGram Pure").
 * Secondary and infrequent modules are grouped inside [MoreFeaturesSettingsActivity].
 */
class BalgramPureSettingsActivity : BaseFragment(),
    TgWsProxyManager.StatusListener,
    GidScamBaseManager.Listener,
    BalgramUpdateChecker.Listener {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var searchItem: ActionBarMenuItem? = null
    private var searchQuery: String = ""

    override fun onFragmentCreate(): Boolean {
        TgWsProxyManager.addStatusListener(this)
        GidScamBaseManager.addListener(this)
        BalgramUpdateChecker.addListener(this)
        return super.onFragmentCreate()
    }

    override fun onFragmentDestroy() {
        TgWsProxyManager.removeStatusListener(this)
        GidScamBaseManager.removeListener(this)
        BalgramUpdateChecker.removeListener(this)
        super.onFragmentDestroy()
    }

    override fun onUpdateStateChanged() {
        val ctx = parentActivity ?: return
        AndroidUtilities.runOnUIThread {
            if (parentActivity != null) rebuildUi(ctx)
        }
    }

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle("balGram Pure")
        searchItem?.setSearchFieldHint(BalgramLocale.tr("Поиск по настройкам…", "Search settings…"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun onStatusChanged() {
        val ctx = parentActivity ?: return
        AndroidUtilities.runOnUIThread {
            if (parentActivity != null) rebuildUi(ctx)
        }
    }

    override fun onCacheUpdated(count: Int, lastUpdatedMillis: Long) {
        val ctx = parentActivity ?: return
        AndroidUtilities.runOnUIThread {
            if (parentActivity != null) rebuildUi(ctx)
        }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle("balGram Pure")
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val menu = actionBar.createMenu()
        val item = menu.addItem(1, R.drawable.outline_header_search)
            .setIsSearchField(true)
            .setActionBarMenuItemSearchListener(object : ActionBarMenuItem.ActionBarMenuItemSearchListener() {
                override fun onSearchExpand() {
                    searchQuery = ""
                    parentActivity?.let { rebuildUi(it) }
                }

                override fun onSearchCollapse() {
                    searchQuery = ""
                    parentActivity?.let { rebuildUi(it) }
                }

                override fun onTextChanged(editText: EditText?) {
                    searchQuery = editText?.text?.toString().orEmpty()
                    parentActivity?.let { rebuildUi(it) }
                }
            })
        item.setSearchFieldHint(BalgramLocale.tr("Поиск по настройкам…", "Search settings…"))
        searchItem = item

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 30)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        return scroll
    }

    private fun proxyDotColor(): Int {
        if (!BalgramConfig.isTgWsEnabled()) return BalgramSettingsUi.neutralDotColor()
        if (TgWsProxyManager.getPauseReason() != TgWsProxyManager.PauseReason.NONE) {
            return BalgramSettingsUi.warningColor()
        }
        return when (TgWsProxyEngine.getSnapshot().state) {
            TgWsProxyEngine.State.RUNNING -> BalgramSettingsUi.successColor()
            TgWsProxyEngine.State.STARTING -> BalgramSettingsUi.warningColor()
            TgWsProxyEngine.State.ERROR -> BalgramSettingsUi.dangerColor()
            TgWsProxyEngine.State.STOPPED -> BalgramSettingsUi.neutralDotColor()
        }
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle("balGram Pure")
        searchItem?.setSearchFieldHint(BalgramLocale.tr("Поиск по настройкам…", "Search settings…"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val onAccent = BalgramSettingsUi.onAccentColor(accent)
        val textPrimary = BalgramSettingsUi.textPrimary()
        val textSecondary = BalgramSettingsUi.textSecondary()

        // Search mode: live filtered index across all balGram Pure sections
        if (searchQuery.isNotBlank()) {
            val privacyDisabled = BalgramConfig.isPrivacySubsystemDisabled()
            val results = BalgramSettingsSearchIndex.search(searchQuery)
                .filterNot { privacyDisabled && it.targetQuery.contains("призрак", true) }
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    if (results.isEmpty()) {
                        BalgramLocale.tr("Ничего не найдено", "Nothing found")
                    } else {
                        BalgramLocale.tr("Результаты (${results.size})", "Results (${results.size})")
                    },
                    topDp = 8f
                )
            )
            if (results.isEmpty()) {
                container.addView(
                    BalgramSettingsUi.createHintText(
                        context,
                        BalgramLocale.tr(
                            "По запросу «${searchQuery.trim()}» настроек не найдено. Попробуйте: «тема», «иконки», «прокси», «шрифты».",
                            "No settings found for “${searchQuery.trim()}”. Try: “theme”, “icons”, “proxy”, “fonts”."
                        ),
                        topDp = 8f,
                        bottomDp = 12f
                    )
                )
            } else {
                val searchCard = BalgramSettingsUi.createCard(context)
                results.forEachIndexed { idx, entry ->
                    searchCard.addView(
                        BalgramSettingsUi.createNavRow(
                            context = context,
                            title = entry.title,
                            subtitle = "${entry.section} · ${entry.subtitle}",
                            iconRes = entry.iconRes,
                            iconTint = accent,
                            showDivider = idx < results.lastIndex
                        ) {
                            val customAction = entry.action
                            if (customAction != null) {
                                customAction(this)
                            } else {
                                BalgramSettingsSearchIndex.setPendingHighlight(entry.targetQuery)
                                presentFragment(entry.fragmentFactory())
                            }
                        }
                    )
                }
                BalgramSettingsUi.addCardWithEdges(container, searchCard)
            }
            return
        }

        // Optional update banner when GitHub release is newer
        val pendingUpdate = BalgramUpdateChecker.getAvailableUpdate(includeDismissed = false)
        if (pendingUpdate != null) {
            val updCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(12f)
                )
            }
            val topLine = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val dot = BalgramSettingsUi.createStatusDot(context, accent, 8f)
            (dot.layoutParams as LinearLayout.LayoutParams).rightMargin = AndroidUtilities.dp(8f)
            topLine.addView(dot)
            topLine.addView(TextView(context).apply {
                text = BalgramLocale.tr(
                    "Доступно обновление ${pendingUpdate.tag}",
                    "Update ${pendingUpdate.tag} available"
                )
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(textPrimary)
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            updCard.addView(topLine)
            val btnRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            btnRow.addView(
                BalgramSettingsUi.createPrimaryButton(
                    context = context,
                    label = BalgramLocale.tr("Скачать", "Download"),
                    bgColor = accent,
                    fgColor = onAccent
                ) { Browser.openUrl(context, pendingUpdate.apkDownloadUrl) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    rightMargin = AndroidUtilities.dp(8f)
                }
            )
            btnRow.addView(
                BalgramSettingsUi.createSecondaryButton(context, BalgramLocale.tr("Скрыть", "Dismiss"), textSecondary) {
                    BalgramUpdateChecker.dismissCurrentBanner()
                    rebuildUi(context)
                },
                LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
            updCard.addView(btnRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            })
            BalgramSettingsUi.addCardWithEdges(container, updCard, topDp = 6f, bottomDp = 2f)
        }

        // Compact Hero Card
        val heroCard = BalgramSettingsUi.createCard(context).apply {
            setPadding(
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(16f),
                AndroidUtilities.dp(14f)
            )
        }

        val heroTop = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = BalgramSettingsUi.createRowRipple()
            isClickable = true
            isFocusable = true
            setOnClickListener { presentFragment(AboutBalgramActivity()) }
        }

        val logoBox = FrameLayout(context).apply {
            val radius = if (BalgramSettingsUi.isOldClassic()) 8f else 14f
            background = PureDrawableFactory.createRoundedRect(accent, radius)
            addView(ImageView(context).apply {
                setImageResource(R.drawable.balgram_logo_mark)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setColorFilter(onAccent)
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(26f), AndroidUtilities.dp(26f), Gravity.CENTER))
        }
        heroTop.addView(logoBox, LinearLayout.LayoutParams(AndroidUtilities.dp(48f), AndroidUtilities.dp(48f)).apply {
            rightMargin = AndroidUtilities.dp(14f)
        })

        val heroTextCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        heroTextCol.addView(TextView(context).apply {
            text = "balGram Pure"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 18.5f)
            typeface = AndroidUtilities.bold()
            setTextColor(textPrimary)
        }, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))
        heroTextCol.addView(TextView(context).apply {
            text = "${BalgramConfig.getDesignStyle().title} · ${BalgramConfig.getPureThemeMode().title}"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(textSecondary)
            maxLines = 1
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        heroTop.addView(heroTextCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        heroCard.addView(heroTop, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        // Quick toggle chips
        val chipsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val proxyOn = BalgramConfig.isTgWsEnabled()
        val proxyColor = proxyDotColor()
        chipsRow.addView(
            BalgramSettingsUi.createQuickChip(
                context = context,
                label = BalgramLocale.tr("Прокси", "Proxy"),
                active = proxyOn,
                dotColor = proxyColor,
                activeAccent = proxyColor
            ) {
                val next = TgWsProxyManager.toggle()
                Toast.makeText(
                    context,
                    if (next) {
                        BalgramLocale.tr("Обход блокировок включён", "Proxy bypass enabled")
                    } else {
                        BalgramLocale.tr("Обход блокировок выключен", "Proxy bypass disabled")
                    },
                    Toast.LENGTH_SHORT
                ).show()
                rebuildUi(context)
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                rightMargin = AndroidUtilities.dp(6f)
            }
        )

        val privacyDisabled = BalgramConfig.isPrivacySubsystemDisabled()
        if (!privacyDisabled) {
            val ghostOn = BalgramConfig.isAyuGhostEnabled()
            chipsRow.addView(
                BalgramSettingsUi.createQuickChip(
                    context = context,
                    label = BalgramLocale.tr("Призрак", "Ghost"),
                    active = ghostOn,
                    dotColor = if (ghostOn) BalgramSettingsUi.successColor() else BalgramSettingsUi.neutralDotColor(),
                    activeAccent = if (ghostOn) BalgramSettingsUi.successColor() else accent
                ) {
                    val next = !BalgramConfig.isAyuGhostEnabled()
                    BalgramConfig.setAyuGhostEnabled(next)
                    Toast.makeText(
                        context,
                        if (next) {
                            BalgramLocale.tr("Режим призрака включён", "Ghost mode enabled")
                        } else {
                            BalgramLocale.tr("Режим призрака выключен", "Ghost mode disabled")
                        },
                        Toast.LENGTH_SHORT
                    ).show()
                    rebuildUi(context)
                },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    leftMargin = AndroidUtilities.dp(3f)
                    rightMargin = AndroidUtilities.dp(3f)
                }
            )
        }

        val gidActive = BalgramConfig.isGidEnabled() && GidScamBaseManager.getCachedCount() > 0
        chipsRow.addView(
            BalgramSettingsUi.createQuickChip(
                context = context,
                label = "GiD",
                active = gidActive,
                dotColor = if (gidActive) BalgramSettingsUi.successColor() else BalgramSettingsUi.neutralDotColor(),
                activeAccent = if (gidActive) BalgramSettingsUi.successColor() else accent
            ) {
                presentFragment(GidSettingsActivity())
            },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                leftMargin = AndroidUtilities.dp(6f)
            }
        )

        heroCard.addView(chipsRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = AndroidUtilities.dp(14f) })

        BalgramSettingsUi.addCardWithEdges(container, heroCard, topDp = 6f, bottomDp = 2f)

        // Primary compact menu (8 items max, clean right side, version ONLY on "О balGram Pure")
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Настройки", "Settings")))
        val mainCard = BalgramSettingsUi.createCard(context)

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Оформление", "Appearance"),
                subtitle = BalgramLocale.tr("Темы, иконки, шрифты", "Themes, icons, fonts"),
                iconRes = R.drawable.msg_palette,
                iconTint = accent,
                showDivider = true
            ) { presentFragment(AppearanceSettingsActivity()) }
        )

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Элементы интерфейса", "Interface elements"),
                subtitle = BalgramLocale.tr("Док, шторка, список чатов, Pill Stack", "Dock, drawer, chat list, Pill Stack"),
                iconRes = R.drawable.msg_customize,
                iconTint = 0xFF14B8A6.toInt(),
                showDivider = true
            ) { presentFragment(InterfaceElementsSettingsActivity()) }
        )

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Чаты и сообщения", "Chats & messages"),
                subtitle = BalgramLocale.tr("Фон ввода, меню, жесты, стикеры", "Input background, menu, gestures, stickers"),
                iconRes = R.drawable.msg_message,
                iconTint = 0xFF0EA5E9.toInt(),
                showDivider = true
            ) { presentFragment(ChatsSettingsActivity()) }
        )

        if (!privacyDisabled) {
            mainCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Приватность и история", "Privacy & history"),
                    subtitle = BalgramLocale.tr("Призрак, удалённые сообщения, правки", "Ghost mode, deleted messages, edits"),
                    iconRes = R.drawable.msg_stories_stealth2,
                    iconTint = 0xFF6366F1.toInt(),
                    showDivider = true
                ) { presentFragment(AyuGramSettingsActivity()) }
            )
        }

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Локальный Premium и Business", "Local Premium & Business"),
                subtitle = BalgramLocale.tr("Оформление, иконки, автоответы, визитка", "Appearance, icons, auto-replies, card"),
                iconRes = R.drawable.settings_premium,
                iconTint = 0xFFA855F7.toInt(),
                showDivider = true
            ) { presentFragment(LocalPremiumSettingsActivity()) }
        )

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Обход блокировок", "Connection bypass"),
                subtitle = BalgramLocale.tr("Встроенный прокси и маршруты", "Built-in proxy and routing"),
                iconRes = R.drawable.settings_data,
                iconTint = 0xFF10B981.toInt(),
                showDivider = true
            ) { presentFragment(TgWsProxySettingsActivity()) }
        )

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Дополнительно", "More features"),
                subtitle = BalgramLocale.tr("ИИ, речь, медиа, плеер, кошелёк, диагностика", "AI, speech, media, player, wallet, diagnostics"),
                iconRes = R.drawable.msg_settings,
                iconTint = 0xFF64748B.toInt(),
                showDivider = true
            ) { presentFragment(MoreFeaturesSettingsActivity()) }
        )

        mainCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("О balGram Pure", "About balGram Pure"),
                subtitle = BalgramLocale.tr("Обновления, поддержка, резервные копии", "Updates, support, backups"),
                value = "v${BalgramSupportConfig.BALGRAM_VERSION_NAME}",
                valueColor = accent,
                iconRes = R.drawable.balgram_logo_mark,
                iconTint = accent,
                showDivider = false
            ) { presentFragment(AboutBalgramActivity()) }
        )

        BalgramSettingsUi.addCardWithEdges(container, mainCard)

        if (com.balgram.pure.relay.CloudBackupManager.isEligible()) {
            container.addView(
                BalgramSettingsUi.createSectionHeader(
                    context,
                    BalgramLocale.tr("Облачный бэкап настроек", "Cloud settings backup")
                )
            )
            val cloudCard = BalgramSettingsUi.createCard(context)
            cloudCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Сохранить / восстановить в облаке", "Save / restore in cloud"),
                    subtitle = BalgramLocale.trFmt(
                        "Последняя копия: %s",
                        "Last backup: %s",
                        com.balgram.pure.relay.CloudBackupManager.formatLastBackup()
                    ),
                    iconRes = R.drawable.settings_data,
                    iconTint = accent,
                    showDivider = false
                ) { presentFragment(AboutBalgramActivity()) }
            )
            BalgramSettingsUi.addCardWithEdges(container, cloudCard)
        }

        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Все модули работают локально. Classic повторяет стоковый Telegram.",
                    "All modules run locally. Classic matches stock Telegram."
                ),
                topDp = 12f,
                bottomDp = 8f
            )
        )
    }
}
