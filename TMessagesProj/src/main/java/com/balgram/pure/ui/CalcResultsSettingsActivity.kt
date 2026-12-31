package com.balgram.pure.ui

import android.content.Context
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.smarttext.SmartConverterEngine
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureGraphicsHelper
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.BaseFragment

/**
 * Dedicated "Результаты вычислений" screen under "Чаты и медиа".
 * Controls inline `=` calculation suggestions, message highlighting, formatting options,
 * and includes 5 expandable cheat-sheet rows whose examples copy to clipboard on tap.
 */
class CalcResultsSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private val expandedCheat = BooleanArray(5)

    override fun onResume() {
        super.onResume()
        actionBar?.setTitle(BalgramLocale.tr("Результаты вычислений", "Calculation results"))
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Результаты вычислений", "Calculation results"))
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

    private fun decimalFormatLabel(mode: Int): String = when (mode) {
        BalgramConfig.CALC_DECIMAL_DOT -> BalgramLocale.tr("Точка", "Dot")
        BalgramConfig.CALC_DECIMAL_COMMA -> BalgramLocale.tr("Запятая", "Comma")
        else -> BalgramLocale.tr("Авто", "Auto")
    }

    private fun angleUnitLabel(mode: Int): String = when (mode) {
        BalgramConfig.CALC_ANGLE_RADIANS -> BalgramLocale.tr("Радианы", "Radians")
        else -> BalgramLocale.tr("Градусы", "Degrees")
    }

    private fun unitSystemLabel(mode: Int): String = when (mode) {
        BalgramConfig.CALC_UNITS_METRIC -> BalgramLocale.tr("Метрическая", "Metric")
        BalgramConfig.CALC_UNITS_IMPERIAL -> BalgramLocale.tr("Имперская", "Imperial")
        else -> BalgramLocale.tr("Авто", "Auto")
    }

    private fun defaultCurrencyLabel(): String {
        val code = BalgramConfig.getCalcDefaultCurrency()
        return if (code == "auto") {
            val resolved = SmartConverterEngine.resolveDefaultCurrencyCode()
            BalgramLocale.trFmt("Авто (%s)", "Auto (%s)", resolved)
        } else {
            code.uppercase()
        }
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar?.setTitle(BalgramLocale.tr("Результаты вычислений", "Calculation results"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val masterOn = BalgramConfig.isSmartInputEnabled()

        // Top master switch
        val masterCard = BalgramSettingsUi.createCard(context)
        masterCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Показывать результат", "Show results"),
                checked = masterOn,
                showDivider = false
            ) { on ->
                BalgramConfig.setSmartInputEnabled(on)
                SmartConverterEngine.invalidateCache()
                rebuildUi(context)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, masterCard, topDp = 8f)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Результат появляется серым после «=». Пробел или нажатие вставляет его, а удаление сразу после вставки отменяет её.",
                    "Results appear in gray after “=”. Press Space or tap to insert, and Backspace right after to undo."
                ),
                topDp = 6f,
                bottomDp = 4f
            )
        )

        // Block: Функции
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Функции", "Features"),
                topDp = 12f
            )
        )
        val featuresCard = BalgramSettingsUi.createCard(context)
        featuresCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Калькулятор", "Calculator"),
                checked = BalgramConfig.isCalcMathEnabled(),
                iconRes = R.drawable.msg_stats,
                showDivider = true
            ) {
                BalgramConfig.setCalcMathEnabled(it)
                SmartConverterEngine.invalidateCache()
            }
        )
        featuresCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Валюты", "Currencies"),
                checked = BalgramConfig.isCalcCurrencyEnabled(),
                iconRes = R.drawable.settings_wallet,
                showDivider = true
            ) {
                BalgramConfig.setCalcCurrencyEnabled(it)
                SmartConverterEngine.invalidateCache()
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        featuresCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Единицы измерения", "Units"),
                checked = BalgramConfig.isCalcUnitsEnabled(),
                iconRes = R.drawable.msg_customize,
                showDivider = true
            ) {
                BalgramConfig.setCalcUnitsEnabled(it)
                SmartConverterEngine.invalidateCache()
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        featuresCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Часовые пояса", "Time zones"),
                checked = BalgramConfig.isCalcTimezoneEnabled(),
                iconRes = R.drawable.msg_retry,
                showDivider = false
            ) {
                BalgramConfig.setCalcTimezoneEnabled(it)
                SmartConverterEngine.invalidateCache()
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, featuresCard, bottomDp = 10f)

        val highlightCard = BalgramSettingsUi.createCard(context)
        highlightCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Подсветка в сообщениях", "Highlight in messages"),
                checked = BalgramConfig.isSmartHighlightEnabled(),
                showDivider = false
            ) {
                BalgramConfig.setSmartHighlightEnabled(it)
                SmartConverterEngine.invalidateCache()
                PureGraphicsHelper.notifyUiReload(false)
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, highlightCard)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Подсвечивает в чатах только включённые выше категории. Нажатие открывает быстрый пересчёт.",
                    "Highlights only the categories enabled above. Tap any highlighted value for instant conversion."
                ),
                topDp = 6f,
                bottomDp = 4f
            )
        )

        // Block: Настройки
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Настройки", "Preferences")
            )
        )
        val prefsCard = BalgramSettingsUi.createCard(context)
        prefsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Разделять разряды", "Group thousands"),
                checked = BalgramConfig.isCalcGroupThousands(),
                showDivider = true
            ) {
                BalgramConfig.setCalcGroupThousands(it)
                SmartConverterEngine.invalidateCache()
            }
        )
        prefsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Формат чисел", "Number format"),
                value = decimalFormatLabel(BalgramConfig.getCalcDecimalFormat()),
                valueColor = accent,
                showDivider = true
            ) {
                val labels = arrayOf(
                    decimalFormatLabel(BalgramConfig.CALC_DECIMAL_AUTO),
                    decimalFormatLabel(BalgramConfig.CALC_DECIMAL_DOT),
                    decimalFormatLabel(BalgramConfig.CALC_DECIMAL_COMMA)
                )
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Формат чисел", "Number format"),
                    labels,
                    BalgramConfig.getCalcDecimalFormat()
                ) { which ->
                    BalgramConfig.setCalcDecimalFormat(which)
                    SmartConverterEngine.invalidateCache()
                    rebuildUi(context)
                }
            }
        )
        prefsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Углы в sin, cos, tan", "Angles in sin, cos, tan"),
                value = angleUnitLabel(BalgramConfig.getCalcAngleUnit()),
                valueColor = accent,
                showDivider = true
            ) {
                val labels = arrayOf(
                    angleUnitLabel(BalgramConfig.CALC_ANGLE_DEGREES),
                    angleUnitLabel(BalgramConfig.CALC_ANGLE_RADIANS)
                )
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Углы в sin, cos, tan", "Angles in sin, cos, tan"),
                    labels,
                    BalgramConfig.getCalcAngleUnit()
                ) { which ->
                    BalgramConfig.setCalcAngleUnit(which)
                    rebuildUi(context)
                }
            }
        )
        prefsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Валюта по умолчанию", "Default currency"),
                value = defaultCurrencyLabel(),
                valueColor = accent,
                showDivider = true
            ) {
                val codes = arrayOf("auto", "RUB", "USD", "EUR", "UAH", "KZT", "BYN", "GBP", "TRY", "CNY", "JPY", "PLN", "AED", "TON", "BTC")
                val labels = codes.map { c ->
                    if (c == "auto") {
                        BalgramLocale.tr("Авто (по префиксу номера)", "Auto (by phone prefix)")
                    } else c
                }.toTypedArray()
                val curIdx = codes.indexOfFirst { it.equals(BalgramConfig.getCalcDefaultCurrency(), ignoreCase = true) }.coerceAtLeast(0)
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Валюта по умолчанию", "Default currency"),
                    labels,
                    curIdx
                ) { which ->
                    BalgramConfig.setCalcDefaultCurrency(codes[which])
                    SmartConverterEngine.invalidateCache()
                    PureGraphicsHelper.notifyUiReload(false)
                    rebuildUi(context)
                }
            }
        )
        prefsCard.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Система мер", "Unit system"),
                value = unitSystemLabel(BalgramConfig.getCalcUnitSystem()),
                valueColor = accent,
                showDivider = false
            ) {
                val labels = arrayOf(
                    unitSystemLabel(BalgramConfig.CALC_UNITS_AUTO),
                    unitSystemLabel(BalgramConfig.CALC_UNITS_METRIC),
                    unitSystemLabel(BalgramConfig.CALC_UNITS_IMPERIAL)
                )
                BalgramSettingsUi.showSingleChoiceDialog(
                    context,
                    BalgramLocale.tr("Система мер", "Unit system"),
                    labels,
                    BalgramConfig.getCalcUnitSystem()
                ) { which ->
                    BalgramConfig.setCalcUnitSystem(which)
                    SmartConverterEngine.invalidateCache()
                    rebuildUi(context)
                }
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, prefsCard)

        // Block: Возможности (5 collapsible cheat-sheet rows; tap any example to copy)
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Возможности", "Capabilities")
            )
        )
        val cheatCard = BalgramSettingsUi.createCard(context)
        val cheatSections: List<Pair<String, List<Pair<String, String>>>> = listOf(
            BalgramLocale.tr("Арифметика и функции", "Arithmetic & functions") to listOf(
                "(125 + 375) * 4=" to "2 000",
                "sqrt(144) + pow(2, 8)=" to "268",
                "sin(30)=" to "0.5",
                "avg(10; 20; 30)=" to "20",
                "round(pi, 3)=" to "3.142"
            ),
            BalgramLocale.tr("Проценты и сокращения", "Percentages & shorthand") to listOf(
                "1200 + 15%=" to "1 380",
                "5000 - 20%=" to "4 000",
                "2^10=" to "1 024",
                "max(12; 45; 8)=" to "45"
            ),
            BalgramLocale.tr("Валюты", "Currencies") to listOf(
                "150 USD=" to BalgramLocale.tr("В валюту по умолчанию", "To default currency"),
                "500 тыс ₽=" to BalgramLocale.tr("Поддержка тыс / млн / млрд", "Supports k / m / b"),
                "$99.99=" to BalgramLocale.tr("Символы $, €, ₽, £, ₴, ₸", "Symbols $, €, ₽, £, ₴, ₸"),
                "100 TON=" to BalgramLocale.tr("Крипто: TON, USDT, BTC", "Crypto: TON, USDT, BTC")
            ),
            BalgramLocale.tr("Единицы измерения", "Units") to listOf(
                "100 km=" to "62.14 mi",
                "75 kg=" to "165.35 lb",
                "25 °C=" to "77 °F",
                "2048 MB=" to "2 GB",
                "120 km/h=" to "74.56 mph"
            ),
            BalgramLocale.tr("Часовые пояса", "Time zones") to listOf(
                "15:00 MSK=" to BalgramLocale.tr("Локальное время", "Local time"),
                "18:30 UTC=" to BalgramLocale.tr("Мгновенный пересчёт", "Instant conversion"),
                "10:00 EST=" to BalgramLocale.tr("Поддержка MSK, UTC, EST, PST, CET", "Supports MSK, UTC, EST, PST, CET")
            )
        )

        cheatSections.forEachIndexed { idx, (title, examples) ->
            val (row, _) = BalgramSettingsUi.createCollapsibleRow(
                context = context,
                title = title,
                counterText = "${examples.size}",
                expandedInitial = expandedCheat[idx],
                showDivider = idx < cheatSections.lastIndex,
                onToggle = { expandedCheat[idx] = it }
            ) { body ->
                examples.forEachIndexed { eIdx, (expr, note) ->
                    val exRow = LinearLayout(context).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = BalgramSettingsUi.createRowRipple()
                        isClickable = true
                        isFocusable = true
                        setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(11f), AndroidUtilities.dp(16f), AndroidUtilities.dp(11f))
                        setOnClickListener {
                            AndroidUtilities.addToClipboard(expr)
                            Toast.makeText(
                                context,
                                BalgramLocale.trFmt("Скопировано: %s", "Copied: %s", expr),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                    exRow.addView(TextView(context).apply {
                        text = expr
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14.5f)
                        typeface = android.graphics.Typeface.MONOSPACE
                        setTextColor(accent)
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    exRow.addView(TextView(context).apply {
                        text = note
                        setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                        setTextColor(BalgramSettingsUi.textSecondary())
                        gravity = Gravity.END
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        leftMargin = AndroidUtilities.dp(10f)
                    })
                    body.addView(exRow)
                    if (eIdx < examples.lastIndex) {
                        body.addView(BalgramSettingsUi.createDivider(context, 16f))
                    }
                }
            }
            cheatCard.addView(row)
        }
        BalgramSettingsUi.addCardWithEdges(container, cheatCard)
        container.addView(
            BalgramSettingsUi.createHintText(
                context,
                BalgramLocale.tr(
                    "Нажмите на любой пример, чтобы скопировать его в буфер обмена.",
                    "Tap any example to copy it to the clipboard."
                ),
                topDp = 6f,
                bottomDp = 8f
            )
        )
    }
}
