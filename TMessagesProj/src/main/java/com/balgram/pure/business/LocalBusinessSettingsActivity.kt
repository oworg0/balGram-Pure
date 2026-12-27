package com.balgram.pure.business

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment

/**
 * Full settings UI for the client-side Local Telegram Business module.
 * Zero mentions of forbidden third-party client names in visible UI.
 * All strings strictly routed through BalgramLocale.tr(ru, en).
 */
class LocalBusinessSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Локальный Telegram Business", "Local Telegram Business"))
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

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar.setTitle(BalgramLocale.tr("Локальный Telegram Business", "Local Telegram Business"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val enabled = BalgramConfig.isLocalBusinessEnabled()
        val data = BalgramBusinessManager.getData()
        val accent = BalgramSettingsUi.accentColor()
        val textSecondary = BalgramSettingsUi.textSecondary()
        val dependentViews = ArrayList<View>()

        // 0. Master switch
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Основное", "General"),
                topDp = 10f
            )
        )
        val masterCard = BalgramSettingsUi.createCard(context)
        masterCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Включить локальный Business", "Enable Local Business"),
                subtitle = BalgramLocale.tr(
                    "Работает полностью на устройстве без серверной подписки",
                    "Runs entirely on-device without a server subscription"
                ),
                checked = enabled,
                showDivider = false
            ) { on ->
                BalgramConfig.setLocalBusinessEnabled(on)
                dependentViews.forEach { BalgramSettingsUi.setSectionEnabled(it, on) }
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, masterCard)

        // Ghost-mode safety notice (visible whenever Ghost Mode pauses auto-replies)
        if (BalgramBusinessManager.isGhostBlockingAutoReplies()) {
            val warnCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(14f),
                    AndroidUtilities.dp(12f)
                )
            }
            warnCard.addView(TextView(context).apply {
                text = BalgramLocale.tr(
                    "Режим призрака активен (скрытие онлайна или отложенная отправка). Автоответы «Приветствие» и «Нет на месте» временно приостановлены для сохранения приватности.",
                    "Ghost mode is active (hidden online status or delayed sending). Greeting and Away auto-replies are paused to protect your privacy."
                )
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(BalgramSettingsUi.warningColor())
                setLineSpacing(AndroidUtilities.dpf2(2f), 1.0f)
            })
            BalgramSettingsUi.addCardWithEdges(container, warnCard, topDp = 8f, bottomDp = 0f)
            dependentViews.add(warnCard)
        }

        // 1. Quick Replies
        val qrHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Быстрые ответы", "Quick Replies")
        )
        container.addView(qrHeader)
        dependentViews.add(qrHeader)

        val qrCard = BalgramSettingsUi.createCard(context)
        data.quickReplies.forEach { reply ->
            val preview = reply.text.replace('\n', ' ').trim()
            qrCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = reply.command,
                    subtitle = preview,
                    showChevron = true,
                    showDivider = true
                ) {
                    showQuickReplyEditorDialog(context, reply)
                }
            )
        }
        if (data.card.isFilled() && data.quickReplies.none { it.command == "/card" }) {
            qrCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = "/card",
                    subtitle = BalgramLocale.tr(
                        "Автоматически из заполненной визитки",
                        "Auto-generated from your business card"
                    ),
                    value = BalgramLocale.tr("Авто", "Auto"),
                    valueColor = accent,
                    showChevron = false,
                    showDivider = true
                ) {
                    AndroidUtilities.addToClipboard(data.card.formatText())
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Визитка скопирована", "Business card copied"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
        }
        qrCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("+ Добавить быстрый ответ", "+ Add quick reply"),
                subtitle = BalgramLocale.tr(
                    "Введите / в чате, чтобы подставить шаблон в поле ввода",
                    "Type / in any chat to insert a template into the input box"
                ),
                titleColor = accent,
                showDivider = false
            ) {
                showQuickReplyEditorDialog(context, null)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, qrCard)
        dependentViews.add(qrCard)

        // 2. Greeting Message
        val greetHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Приветственное сообщение", "Greeting Message")
        )
        container.addView(greetHeader)
        dependentViews.add(greetHeader)

        val greetCard = BalgramSettingsUi.createCard(context)
        val greetedCount = BalgramBusinessManager.getGreetedCount(currentAccount)
        greetCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Автоприветствие", "Auto-greeting"),
                subtitle = BalgramLocale.tr(
                    "Отправляется один раз на свежее личное сообщение (≤60 с)",
                    "Sent once on a fresh private incoming message (≤60s)"
                ),
                checked = data.greeting.enabled,
                showDivider = true
            ) { on ->
                BalgramBusinessManager.updateData { d -> d.copy(greeting = d.greeting.copy(enabled = on)) }
            }
        )
        greetCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Текст приветствия", "Greeting text"),
                subtitle = data.greeting.text.ifBlank { BalgramLocale.tr("Не задан", "Not set") },
                showChevron = true,
                showDivider = true
            ) {
                showSingleTextEditorDialog(
                    context = context,
                    title = BalgramLocale.tr("Текст приветствия", "Greeting text"),
                    hint = BalgramLocale.tr("Введите сообщение…", "Enter message…"),
                    initial = data.greeting.text
                ) { updated ->
                    BalgramBusinessManager.updateData { d -> d.copy(greeting = d.greeting.copy(text = updated)) }
                    rebuildUi(context)
                }
            }
        )
        greetCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Исключать контакты", "Exclude contacts"),
                subtitle = BalgramLocale.tr(
                    "Не отправлять приветствие сохранённым контактам",
                    "Do not greet users in your contacts"
                ),
                checked = data.greeting.excludeContacts,
                showDivider = true
            ) { on ->
                BalgramBusinessManager.updateData { d -> d.copy(greeting = d.greeting.copy(excludeContacts = on)) }
            }
        )
        greetCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Сбросить список поприветствованных", "Reset greeted users list"),
                subtitle = BalgramLocale.tr(
                    "Сохранено пользователей: $greetedCount",
                    "Stored users: $greetedCount"
                ),
                titleColor = if (greetedCount > 0) BalgramSettingsUi.dangerColor() else textSecondary,
                showDivider = false
            ) {
                if (greetedCount == 0) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Список уже пуст", "The list is already empty"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@createActionRow
                }
                val dlg = AlertDialog.Builder(context)
                    .setTitle(BalgramLocale.tr("Сбросить список?", "Reset greeted list?"))
                    .setMessage(
                        BalgramLocale.tr(
                            "Сбросить отметки о приветствии для $greetedCount пользователей?",
                            "Clear greeting records for $greetedCount users?"
                        )
                    )
                    .setPositiveButton(BalgramLocale.tr("Сбросить", "Reset")) { _, _ ->
                        BalgramBusinessManager.resetGreetedUsers(currentAccount)
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Список очищен", "Greeted list cleared"),
                            Toast.LENGTH_SHORT
                        ).show()
                        rebuildUi(context)
                    }
                    .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
                    .create()
                showDialog(dlg)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, greetCard)
        dependentViews.add(greetCard)

        // 3. Away Message
        val awayHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Сообщение «Нет на месте»", "Away Message")
        )
        container.addView(awayHeader)
        dependentViews.add(awayHeader)

        val awayCard = BalgramSettingsUi.createCard(context)
        val away = data.away
        awayCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Автоответ «Нет на месте»", "Away auto-reply"),
                subtitle = BalgramLocale.tr(
                    "Срабатывает только на свежие личные сообщения (≤60 с)",
                    "Triggers only on fresh private incoming messages (≤60s)"
                ),
                checked = away.enabled,
                showDivider = true
            ) { on ->
                BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(enabled = on)) }
            }
        )
        awayCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Текст ответа", "Reply text"),
                subtitle = away.text.ifBlank { BalgramLocale.tr("Не задан", "Not set") },
                showChevron = true,
                showDivider = true
            ) {
                showSingleTextEditorDialog(
                    context = context,
                    title = BalgramLocale.tr("Сообщение «Нет на месте»", "Away message"),
                    hint = BalgramLocale.tr("Введите сообщение…", "Enter message…"),
                    initial = away.text
                ) { updated ->
                    BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(text = updated)) }
                    rebuildUi(context)
                }
            }
        )
        awayCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Расписание", "Schedule"),
                value = if (away.alwaysOn) {
                    BalgramLocale.tr("Всегда", "Always")
                } else {
                    BalgramLocale.tr("По часам", "By hours")
                },
                valueColor = accent,
                showChevron = true,
                showDivider = true
            ) {
                val options = arrayOf(
                    BalgramLocale.tr("Всегда", "Always"),
                    BalgramLocale.tr("По часам", "By hours")
                )
                BalgramSettingsUi.showSingleChoiceDialog(
                    context = context,
                    title = BalgramLocale.tr("Расписание ответа", "Away schedule"),
                    items = options,
                    selectedIndex = if (away.alwaysOn) 0 else 1
                ) { idx ->
                    val always = idx == 0
                    BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(alwaysOn = always)) }
                    rebuildUi(context)
                }
            }
        )
        if (!away.alwaysOn) {
            awayCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Начало", "Start time"),
                    value = BalgramBusinessManager.formatMinutes(away.startMinutes),
                    valueColor = accent,
                    showChevron = true,
                    showDivider = true
                ) {
                    showTimePicker(context, away.startMinutes) { mins ->
                        BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(startMinutes = mins)) }
                        rebuildUi(context)
                    }
                }
            )
            awayCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = BalgramLocale.tr("Конец", "End time"),
                    value = BalgramBusinessManager.formatMinutes(away.endMinutes),
                    valueColor = accent,
                    showChevron = true,
                    showDivider = true
                ) {
                    showTimePicker(context, away.endMinutes) { mins ->
                        BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(endMinutes = mins)) }
                        rebuildUi(context)
                    }
                }
            )
        }
        awayCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Кулдаун на собеседника", "Per-chat cooldown"),
                subtitle = BalgramLocale.tr(
                    "Защита от повторного автоответа одному и тому же контакту",
                    "Prevents repeating the auto-reply to the same person"
                ),
                value = BalgramBusinessManager.formatCooldown(away.cooldownHours),
                valueColor = accent,
                showChevron = true,
                showDivider = true
            ) {
                val options = BalgramBusinessManager.COOLDOWN_OPTIONS_HOURS.map {
                    BalgramBusinessManager.formatCooldown(it)
                }.toTypedArray()
                val curIdx = BalgramBusinessManager.COOLDOWN_OPTIONS_HOURS.indexOf(away.cooldownHours).coerceAtLeast(0)
                BalgramSettingsUi.showSingleChoiceDialog(
                    context = context,
                    title = BalgramLocale.tr("Интервал между автоответами", "Cooldown interval"),
                    items = options,
                    selectedIndex = curIdx
                ) { idx ->
                    val hours = BalgramBusinessManager.COOLDOWN_OPTIONS_HOURS[idx]
                    BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(cooldownHours = hours)) }
                    rebuildUi(context)
                }
            }
        )
        awayCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Исключать контакты", "Exclude contacts"),
                subtitle = BalgramLocale.tr(
                    "Не отвечать автоматически сохранённым контактам",
                    "Do not auto-reply to users in your contacts"
                ),
                checked = away.excludeContacts,
                showDivider = false
            ) { on ->
                BalgramBusinessManager.updateData { d -> d.copy(away = d.away.copy(excludeContacts = on)) }
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, awayCard)
        dependentViews.add(awayCard)

        // 4. Business Chat Links
        val linksHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Бизнес-ссылки", "Chat Links")
        )
        container.addView(linksHeader)
        dependentViews.add(linksHeader)

        val linksCard = BalgramSettingsUi.createCard(context)
        val activeUsername = BalgramBusinessManager.getActiveUsername(currentAccount)
        if (activeUsername.isNullOrBlank()) {
            val hintWrap = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(12f),
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(12f)
                )
            }
            hintWrap.addView(TextView(context).apply {
                text = BalgramLocale.tr(
                    "У аккаунта не задан @username. Установите публичное имя пользователя в настройках Telegram, чтобы формировать ссылки https://t.me/<username>?text=…",
                    "No @username is set on this account. Set a public username in Telegram settings to build https://t.me/<username>?text=… links."
                )
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
                setTextColor(BalgramSettingsUi.warningColor())
                setLineSpacing(AndroidUtilities.dpf2(2f), 1.0f)
            })
            linksCard.addView(hintWrap)
            linksCard.addView(BalgramSettingsUi.createDivider(context))
        }
        data.chatLinks.forEach { link ->
            val urlPreview = if (!activeUsername.isNullOrBlank()) {
                link.buildUrl(activeUsername)
            } else {
                link.text.replace('\n', ' ').trim()
            }
            linksCard.addView(
                BalgramSettingsUi.createNavRow(
                    context = context,
                    title = link.title,
                    subtitle = urlPreview,
                    showChevron = true,
                    showDivider = true
                ) {
                    showChatLinkActionsDialog(context, link, activeUsername)
                }
            )
        }
        linksCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("+ Создать ссылку", "+ Create link"),
                subtitle = BalgramLocale.tr(
                    "Ссылка с предзаполненным сообщением для быстрого старта диалога",
                    "Link with pre-filled message to start a chat faster"
                ),
                titleColor = accent,
                showDivider = false
            ) {
                showChatLinkEditorDialog(context, null)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, linksCard)
        dependentViews.add(linksCard)

        // 5. Business Card & Hours
        val cardHeader = BalgramSettingsUi.createSectionHeader(
            context,
            BalgramLocale.tr("Визитка и часы работы", "Business Card & Hours")
        )
        container.addView(cardHeader)
        dependentViews.add(cardHeader)

        val bizCard = BalgramSettingsUi.createCard(context)
        val c = data.card
        bizCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Название / описание", "Name / description"),
                subtitle = c.name.ifBlank { BalgramLocale.tr("Не заполнено", "Not set") },
                showChevron = true,
                showDivider = true
            ) {
                showSingleTextEditorDialog(
                    context = context,
                    title = BalgramLocale.tr("Название / описание", "Name / description"),
                    hint = BalgramLocale.tr("Например: Студия дизайна", "Example: Design studio"),
                    initial = c.name
                ) { updated ->
                    BalgramBusinessManager.updateData { d -> d.copy(card = d.card.copy(name = updated)) }
                    rebuildUi(context)
                }
            }
        )
        bizCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Часы работы", "Working hours"),
                subtitle = c.workHours.ifBlank { BalgramLocale.tr("Не указаны", "Not set") },
                showChevron = true,
                showDivider = true
            ) {
                showSingleTextEditorDialog(
                    context = context,
                    title = BalgramLocale.tr("Часы работы", "Working hours"),
                    hint = BalgramLocale.tr("Например: Пн–Пт 10:00–19:00", "Example: Mon–Fri 10:00–19:00"),
                    initial = c.workHours
                ) { updated ->
                    BalgramBusinessManager.updateData { d -> d.copy(card = d.card.copy(workHours = updated)) }
                    rebuildUi(context)
                }
            }
        )
        bizCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Адрес / контакты", "Address / contacts"),
                subtitle = c.contacts.ifBlank { BalgramLocale.tr("Не указаны", "Not set") },
                showChevron = true,
                showDivider = true
            ) {
                showSingleTextEditorDialog(
                    context = context,
                    title = BalgramLocale.tr("Адрес / контакты", "Address / contacts"),
                    hint = BalgramLocale.tr("Город, адрес, сайт или телефон", "City, address, website, or phone"),
                    initial = c.contacts
                ) { updated ->
                    BalgramBusinessManager.updateData { d -> d.copy(card = d.card.copy(contacts = updated)) }
                    rebuildUi(context)
                }
            }
        )
        bizCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Скопировать визитку", "Copy business card"),
                subtitle = if (c.isFilled()) {
                    BalgramLocale.tr(
                        "Также доступна в чатах по команде /card",
                        "Also available in chats via /card"
                    )
                } else {
                    BalgramLocale.tr(
                        "Заполните хотя бы одно поле выше",
                        "Fill in at least one field above"
                    )
                },
                titleColor = if (c.isFilled()) accent else textSecondary,
                showDivider = false
            ) {
                if (!c.isFilled()) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Визитка пока пуста", "Business card is empty"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@createActionRow
                }
                AndroidUtilities.addToClipboard(c.formatText())
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Визитка скопирована", "Business card copied"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, bizCard)
        dependentViews.add(bizCard)

        dependentViews.forEach { BalgramSettingsUi.setSectionEnabled(it, enabled) }

        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Все шаблоны, ссылки и правила хранятся локально на устройстве. Автоответы отправляются только на свежие входящие сообщения (не старше 60 секунд) в личных чатах и не срабатывают на ботов, каналы, группы или ваши сообщения.",
                    "All templates, links, and rules stay local on this device. Auto-replies trigger only on fresh private incoming messages (≤60 seconds old) and skip bots, channels, groups, and your own messages."
                ),
                topDp = 12f,
                bottomDp = 8f
            )
        )
    }

    private fun createStyledEditText(
        context: Context,
        hint: String,
        initial: String,
        multiline: Boolean
    ): EditText {
        return EditText(context).apply {
            setHint(hint)
            setText(initial)
            setSelection(text.length)
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15f)
            setTextColor(BalgramSettingsUi.textPrimary())
            setHintTextColor(BalgramSettingsUi.textHint())
            background = PureDrawableFactory.createRoundedRect(
                PureThemePalette.withAlpha(BalgramSettingsUi.textPrimary(), if (BalgramSettingsUi.isDark()) 0x14 else 0x0A),
                10f
            )
            setPadding(
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(10f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(10f)
            )
            if (multiline) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
                minLines = 3
                maxLines = 6
                gravity = Gravity.TOP or Gravity.START
            } else {
                inputType = InputType.TYPE_CLASS_TEXT
                isSingleLine = true
            }
        }
    }

    private fun showSingleTextEditorDialog(
        context: Context,
        title: String,
        hint: String,
        initial: String,
        onSave: (String) -> Unit
    ) {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(4f))
        }
        val input = createStyledEditText(context, hint, initial, multiline = true)
        wrap.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val dlg = AlertDialog.Builder(context)
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                onSave(input.text.toString().trim())
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .create()
        showDialog(dlg)
    }

    private fun showQuickReplyEditorDialog(
        context: Context,
        existing: BalgramBusinessManager.QuickReply?
    ) {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(4f))
        }
        val cmdInput = createStyledEditText(
            context,
            BalgramLocale.tr("Команда, например /price", "Command, e.g. /price"),
            existing?.command ?: "/",
            multiline = false
        )
        val textInput = createStyledEditText(
            context,
            BalgramLocale.tr("Текст ответа", "Reply text"),
            existing?.text ?: "",
            multiline = true
        )
        wrap.addView(cmdInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        wrap.addView(
            textInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            }
        )

        val builder = AlertDialog.Builder(context)
            .setTitle(
                if (existing == null) {
                    BalgramLocale.tr("Новый быстрый ответ", "New quick reply")
                } else {
                    BalgramLocale.tr("Редактировать ответ", "Edit quick reply")
                }
            )
            .setView(wrap)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                val ok = BalgramBusinessManager.upsertQuickReply(
                    id = existing?.id,
                    rawCommand = cmdInput.text.toString(),
                    rawText = textInput.text.toString()
                )
                if (!ok) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Укажите команду и текст ответа", "Enter both command and reply text"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)

        if (existing != null) {
            builder.setNeutralButton(BalgramLocale.tr("Удалить", "Delete")) { _, _ ->
                BalgramBusinessManager.deleteQuickReply(existing.id)
                rebuildUi(context)
            }
        }
        showDialog(builder.create())
    }

    private fun showChatLinkEditorDialog(
        context: Context,
        existing: BalgramBusinessManager.ChatLink?
    ) {
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(4f))
        }
        val titleInput = createStyledEditText(
            context,
            BalgramLocale.tr("Название ссылки", "Link title"),
            existing?.title ?: "",
            multiline = false
        )
        val textInput = createStyledEditText(
            context,
            BalgramLocale.tr("Предзаполненный текст сообщения", "Pre-filled message text"),
            existing?.text ?: "",
            multiline = true
        )
        wrap.addView(titleInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        wrap.addView(
            textInput,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = AndroidUtilities.dp(10f)
            }
        )

        val builder = AlertDialog.Builder(context)
            .setTitle(
                if (existing == null) {
                    BalgramLocale.tr("Новая бизнес-ссылка", "New chat link")
                } else {
                    BalgramLocale.tr("Изменить ссылку", "Edit chat link")
                }
            )
            .setView(wrap)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                val ok = BalgramBusinessManager.upsertChatLink(
                    id = existing?.id,
                    title = titleInput.text.toString(),
                    text = textInput.text.toString()
                )
                if (!ok) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Введите текст сообщения", "Enter message text"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)

        if (existing != null) {
            builder.setNeutralButton(BalgramLocale.tr("Удалить", "Delete")) { _, _ ->
                BalgramBusinessManager.deleteChatLink(existing.id)
                rebuildUi(context)
            }
        }
        showDialog(builder.create())
    }

    private fun showChatLinkActionsDialog(
        context: Context,
        link: BalgramBusinessManager.ChatLink,
        username: String?
    ) {
        val url = if (!username.isNullOrBlank()) link.buildUrl(username) else null
        val items = arrayOf(
            BalgramLocale.tr("Копировать ссылку", "Copy link"),
            BalgramLocale.tr("Поделиться", "Share"),
            BalgramLocale.tr("Изменить", "Edit"),
            BalgramLocale.tr("Удалить", "Delete")
        )
        val dlg = AlertDialog.Builder(context)
            .setTitle(link.title)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        if (url == null) {
                            Toast.makeText(
                                context,
                                BalgramLocale.tr("Сначала задайте @username в профиле", "Set a @username in your profile first"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            AndroidUtilities.addToClipboard(url)
                            Toast.makeText(
                                context,
                                BalgramLocale.tr("Ссылка скопирована", "Link copied"),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    1 -> {
                        if (url == null) {
                            Toast.makeText(
                                context,
                                BalgramLocale.tr("Сначала задайте @username в профиле", "Set a @username in your profile first"),
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            try {
                                val intent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, url)
                                }
                                context.startActivity(Intent.createChooser(intent, link.title))
                            } catch (_: Throwable) {
                            }
                        }
                    }
                    2 -> showChatLinkEditorDialog(context, link)
                    3 -> {
                        BalgramBusinessManager.deleteChatLink(link.id)
                        rebuildUi(context)
                    }
                }
            }
            .setNegativeButton(BalgramLocale.tr("Закрыть", "Close"), null)
            .create()
        showDialog(dlg)
    }

    private fun showTimePicker(context: Context, initialMinutes: Int, onPicked: (Int) -> Unit) {
        val norm = ((initialMinutes % 1440) + 1440) % 1440
        val initH = norm / 60
        val initM = norm % 60
        val picker = TimePickerDialog(
            context,
            { _, hourOfDay, minute ->
                onPicked(hourOfDay * 60 + minute)
            },
            initH,
            initM,
            true
        )
        showDialog(picker)
    }
}
