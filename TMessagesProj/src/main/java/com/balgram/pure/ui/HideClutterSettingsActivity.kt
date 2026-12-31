package com.balgram.pure.ui

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureGraphicsHelper
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment

/**
 * "Скрыть лишнее" sub-screen under "Интерфейс".
 * Consolidates ALL hide toggles in one clear screen with 4 logical cards:
 * 1. Список чатов (истории, поиск, кнопка нового чата, камера, вкладка «Все чаты», архив, звонки)
 * 2. Чаты и профили (подарки, приветственный стикер, стикеры пустых групп, похожие каналы, похожие боты)
 * 3. Промо и AI Telegram (встроенный AI Telegram, элементы Premium)
 * 4. Меню настроек Telegram (пункты главного меню + поднастройки)
 */
class HideClutterSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    private var aiExpanded = false
    private var premiumExpanded = false
    private var settingsExpanded = false

    private var savedAiMask: BooleanArray? = null
    private var savedPremiumMask: BooleanArray? = null
    private var savedSettingsMask: BooleanArray? = null

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Скрыть лишнее", "Hide clutter"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Скрыть лишнее", "Hide clutter"))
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

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Скрыть лишнее", "Hide clutter"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        // 1. Список чатов
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Список чатов", "Chat list"),
                topDp = 10f
            )
        )
        val listCard = BalgramSettingsUi.createCard(context)
        listCard.addView(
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
        listCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть строку поиска", "Hide search bar"),
                subtitle = BalgramLocale.tr(
                    "Оставит иконку лупы в шапке и скроет Pill Stack",
                    "Keeps the header search icon and hides Pill Stack"
                ),
                checked = BalgramConfig.isHideSearchBar(),
                showDivider = true
            ) {
                BalgramConfig.setHideSearchBar(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть кнопку чата", "Hide new chat button"),
                subtitle = BalgramLocale.tr(
                    "Убирает круглую кнопку создания диалога",
                    "Hides the floating compose button"
                ),
                checked = BalgramConfig.isHideFabButton(),
                showDivider = true
            ) {
                BalgramConfig.setHideFabButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listCard.addView(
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
        listCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть «Все чаты»", "Hide “All Chats” tab"),
                subtitle = BalgramLocale.tr(
                    "Прячет вкладку при наличии папок",
                    "Hidden when chat folders are configured"
                ),
                checked = BalgramConfig.isHideAllChatsTab(),
                showDivider = true
            ) {
                BalgramConfig.setHideAllChatsTab(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть архив", "Hide archive"),
                subtitle = BalgramLocale.tr(
                    "Убирает строку архива из списка чатов",
                    "Removes the archive row from the chat list"
                ),
                checked = BalgramConfig.isHideArchive(),
                showDivider = true
            ) {
                BalgramConfig.setHideArchive(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        listCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Скрыть звонки", "Hide call buttons"),
                subtitle = BalgramLocale.tr(
                    "В шапке чата и профилях",
                    "In chat headers and user profiles"
                ),
                checked = BalgramConfig.isHideChatCallButton(),
                showDivider = false
            ) {
                BalgramConfig.setHideChatCallButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, listCard)

        // 2. Чаты и профили
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Чаты и профили", "Chats & profiles")
            )
        )
        val chatCard = BalgramSettingsUi.createCard(context)
        chatCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Кнопки подарков", "Gift buttons"),
                subtitle = BalgramLocale.tr(
                    "В поле ввода и профилях",
                    "In input bar and profiles"
                ),
                checked = BalgramConfig.isHideGiftButton(),
                showDivider = true
            ) {
                BalgramConfig.setHideGiftButton(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Приветственный стикер", "Greeting sticker"),
                subtitle = BalgramLocale.tr(
                    "Скрывать в новых пустых диалогах",
                    "Hide in new empty dialogs"
                ),
                checked = BalgramConfig.isHideGreetingSticker(),
                showDivider = true
            ) {
                BalgramConfig.setHideGreetingSticker(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Стикеры пустых групп", "Empty group stickers"),
                subtitle = BalgramLocale.tr(
                    "Скрывать подсказки-стикеры в новых группах",
                    "Hide placeholder stickers in new groups"
                ),
                checked = BalgramConfig.isHideEmptyGroupStickers(),
                showDivider = true
            ) {
                BalgramConfig.setHideEmptyGroupStickers(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Похожие каналы", "Similar channels"),
                subtitle = BalgramLocale.tr(
                    "Скрывает рекомендации под каналами",
                    "Hides recommended channels below channels"
                ),
                checked = BalgramConfig.isHideSimilarChannels(),
                showDivider = true
            ) {
                BalgramConfig.setHideSimilarChannels(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        chatCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Похожие боты", "Similar bots"),
                subtitle = BalgramLocale.tr(
                    "Не загружает вкладку похожих ботов",
                    "Stops loading the similar bots tab"
                ),
                checked = BalgramConfig.isHideSimilarBots(),
                showDivider = false
            ) {
                BalgramConfig.setHideSimilarBots(it)
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, chatCard)

        // 3. Промо и AI Telegram
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Промо и AI Telegram", "Telegram AI & promos")
            )
        )
        val promoCard = BalgramSettingsUi.createCard(context)

        val aiMask = currentAiMask()
        var aiRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val aiRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Встроенный AI Telegram", "Built-in Telegram AI"),
            subtitle = BalgramLocale.tr(
                "Редактор текста и краткий пересказ",
                "Text editor & message summaries"
            ),
            counterText = "${aiMask.count { it }}/3",
            checked = aiMask.any { it },
            expandedInitial = aiExpanded,
            showDivider = true,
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
                Triple(
                    BalgramLocale.tr("AI-редактор", "AI editor"),
                    BalgramLocale.tr("В поле ввода и меню текста", "In input bar and text menu")
                ) { v: Boolean -> BalgramConfig.setHideAiEditor(v) },
                Triple(
                    BalgramLocale.tr("Пересказ сообщений", "Message summaries"),
                    BalgramLocale.tr("Кнопка краткого пересказа", "Telegram summary button")
                ) { v: Boolean -> BalgramConfig.setHideAiSummary(v) },
                Triple(
                    BalgramLocale.tr("Пересказ Instant View", "Instant View summaries"),
                    null
                ) { v: Boolean -> BalgramConfig.setHideAiIvSummary(v) }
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
        promoCard.addView(aiRow.root)

        val premMask = currentPremiumMask()
        var premRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val premRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Элементы Premium", "Premium elements"),
            subtitle = BalgramLocale.tr(
                "Статусы, анимации, звёзды и бусты",
                "Statuses, avatars, stars & boosts"
            ),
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
                Triple(
                    BalgramLocale.tr("Эмодзи-статусы", "Emoji statuses"),
                    BalgramLocale.tr("Возле имён в списках и профилях", "Next to names in lists & profiles")
                ) { v: Boolean -> BalgramConfig.setHideEmojiStatus(v) },
                Triple(
                    BalgramLocale.tr("Живые аватары", "Animated avatars"),
                    BalgramLocale.tr("Показывать статичный кадр", "Show a static frame instead")
                ) { v: Boolean -> BalgramConfig.setHideAnimatedAvatars(v) },
                Triple(
                    BalgramLocale.tr("Звёзды в реакциях", "Star reactions"),
                    BalgramLocale.tr("Скрывает платные реакции", "Hides paid star reactions")
                ) { v: Boolean -> BalgramConfig.setHideStarReactions(v) },
                Triple(
                    BalgramLocale.tr("Эффекты стикеров", "Sticker effects"),
                    BalgramLocale.tr("Без полноэкранных анимаций", "Disables fullscreen effects")
                ) { v: Boolean -> BalgramConfig.setHideStickerEffects(v) },
                Triple(
                    BalgramLocale.tr("Счётчик бустов", "Boost counter"),
                    null
                ) { v: Boolean -> BalgramConfig.setHideBoostCounter(v) }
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
        promoCard.addView(premRow.root)
        BalgramSettingsUi.addCardWithEdges(container, promoCard)

        // 3. Меню настроек Telegram
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Меню настроек Telegram", "Telegram settings menu")
            )
        )
        val settingsCard = BalgramSettingsUi.createCard(context)

        val setMask = currentSettingsMask()
        var setRowRef: BalgramSettingsUi.ExpandableSwitchRow? = null
        val setRow = BalgramSettingsUi.createExpandableSwitchRow(
            context = context,
            title = BalgramLocale.tr("Пункты главного меню", "Main menu items"),
            subtitle = BalgramLocale.tr(
                "Скрытие строк в настройках Telegram",
                "Hide rows in Telegram settings"
            ),
            counterText = "${setMask.count { it }}/9",
            checked = setMask.any { it },
            expandedInitial = settingsExpanded,
            showDivider = true,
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
                Pair(BalgramLocale.tr("Stars и Кошелёк", "Stars & Wallet")) { v: Boolean -> BalgramConfig.setHideSettingsStarsWallet(v) },
                Pair(BalgramLocale.tr("Telegram Business", "Telegram Business")) { v: Boolean -> BalgramConfig.setHideSettingsBusiness(v) },
                Pair(BalgramLocale.tr("Отправить подарок", "Send a Gift")) { v: Boolean -> BalgramConfig.setHideSettingsGift(v) },
                Pair(BalgramLocale.tr("Энергосбережение", "Power Saving")) { v: Boolean -> BalgramConfig.setHideSettingsPower(v) },
                Pair(BalgramLocale.tr("Задать вопрос", "Ask a Question")) { v: Boolean -> BalgramConfig.setHideSettingsAskQuestion(v) },
                Pair(BalgramLocale.tr("Вопросы о Telegram", "Telegram FAQ")) { v: Boolean -> BalgramConfig.setHideSettingsFaq(v) },
                Pair(BalgramLocale.tr("Политика данных", "Privacy Policy")) { v: Boolean -> BalgramConfig.setHideSettingsPrivacyPolicy(v) },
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

        settingsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Баннеры и подсказки", "Banners & hints"),
                subtitle = BalgramLocale.tr(
                    "Внутри настроек чатов Telegram",
                    "Inside Telegram Chat Settings"
                ),
                checked = BalgramConfig.isHideSubThemeBanners(),
                showDivider = true
            ) { BalgramConfig.setHideSubThemeBanners(it) }
        )
        settingsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Повторы в чатах", "Chat setting repeats"),
                subtitle = BalgramLocale.tr(
                    "Скрывает вид списка и иконки, доступные здесь",
                    "Hides list view & icons already managed here"
                ),
                checked = BalgramConfig.isHideSubThemeDuplicates(),
                showDivider = true
            ) { BalgramConfig.setHideSubThemeDuplicates(it) }
        )
        settingsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Перевод в «Языке»", "Translate in Language"),
                subtitle = BalgramLocale.tr(
                    "Если перевод настраиваете в balGram Pure",
                    "When configured in balGram Pure instead"
                ),
                checked = BalgramConfig.isHideSubLangTranslate(),
                showDivider = true
            ) { BalgramConfig.setHideSubLangTranslate(it) }
        )
        settingsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Промо в приватности", "Promos in Privacy"),
                subtitle = BalgramLocale.tr(
                    "Подарки, музыка и платные пункты",
                    "Gifts, music & Premium-locked rows"
                ),
                checked = BalgramConfig.isHideSubPrivacyPromo(),
                showDivider = true
            ) { BalgramConfig.setHideSubPrivacyPromo(it) }
        )
        settingsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Обычный «Прокси»", "Default “Proxy”"),
                subtitle = BalgramLocale.tr(
                    "В «Данных и памяти», при встроенном обходе",
                    "In Data & Storage when using built-in bypass"
                ),
                checked = BalgramConfig.isHideSubDataProxy(),
                showDivider = false
            ) { BalgramConfig.setHideSubDataProxy(it) }
        )
        BalgramSettingsUi.addCardWithEdges(container, settingsCard)
    }
}
