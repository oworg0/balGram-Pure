package com.balgram.pure.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.FileProvider
import com.balgram.pure.analytics.BalgramAnalyticsManager
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.crash.BalgramCrashHandler
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.ConnectionDiagnosticsChecker
import com.balgram.pure.ui.common.BalgramSettingsUi
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.R
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.Components.LayoutHelper
import java.io.File

/**
 * "System & Diagnostics" settings screen (bilingual RU/EN).
 * Contains anonymized telemetry controls, real JSON payload inspector,
 * test report button with clear status, and local crashlog viewer/export.
 */
class DiagnosticsSettingsActivity : BaseFragment() {

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var testStatusText: String? = null
    private var testingReport = false
    private var checkingConnections = false
    private var lastConnReport: ConnectionDiagnosticsChecker.DiagnosticsReport? = null

    override fun onResume() {
        super.onResume()
        parentActivity?.let { rebuildUi(it) }
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Диагностика и статистика", "Diagnostics & stats"))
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
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)
        actionBar.setTitle(BalgramLocale.tr("Диагностика и статистика", "Diagnostics & stats"))

        val accent = BalgramSettingsUi.accentColor()
        val textSecondary = BalgramSettingsUi.textSecondary()

        // 1. Anonymized analytics
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Анонимная статистика", "Anonymous statistics"),
                topDp = 10f
            )
        )
        val analyticsCard = BalgramSettingsUi.createCard(context)
        val analyticsOn = BalgramConfig.isAnalyticsEnabled()
        val dependentAnalyticsViews = ArrayList<View>()

        analyticsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Отправлять статистику", "Share statistics"),
                subtitle = BalgramLocale.tr(
                    "Устройство и режимы, раз в сутки",
                    "Device & modes, once a day"
                ),
                checked = analyticsOn,
                showDivider = true
            ) { on ->
                BalgramConfig.setAnalyticsEnabled(on)
                BalgramAnalyticsManager.syncScheduler(context)
                if (on) {
                    BalgramAnalyticsManager.scheduleAndCheckDailyStats(context, BalgramAnalyticsManager.SOURCE_LAUNCH)
                }
                dependentAnalyticsViews.forEach { BalgramSettingsUi.setSectionEnabled(it, on) }
            }
        )

        analyticsCard.addView(
            BalgramSettingsUi.createSwitchRow(
                context = context,
                title = BalgramLocale.tr("Отправлять крашлоги", "Upload crash logs"),
                subtitle = BalgramLocale.tr(
                    "Автоотправка последнего сбоя при запуске",
                    "Auto-send latest crash on launch"
                ),
                checked = BalgramConfig.isCrashUploadEnabled(),
                showDivider = true
            ) { on ->
                BalgramConfig.setCrashUploadEnabled(on)
            }
        )

        val inspectRow = BalgramSettingsUi.createNavRow(
            context = context,
            title = BalgramLocale.tr("Просмотр данных (JSON)", "View JSON payload"),
            subtitle = BalgramLocale.tr(
                "Без номеров, ников и чатов",
                "No phone, username, or chats"
            ),
            showDivider = true
        ) { showPayloadDialog(context) }
        analyticsCard.addView(inspectRow)
        dependentAnalyticsViews.add(inspectRow)

        val testRow = BalgramSettingsUi.createActionRow(
            context = context,
            title = if (testingReport) {
                BalgramLocale.tr("Отправка тестового отчёта…", "Sending test report…")
            } else {
                BalgramLocale.tr("Отправить тестовый отчёт", "Send test report")
            },
            subtitle = testStatusText ?: BalgramLocale.tr(
                "Проверка адреса и ответа сервера",
                "Check endpoint and server response"
            ),
            titleColor = accent,
            showDivider = true
        ) {
            if (testingReport) return@createActionRow
            testingReport = true
            testStatusText = BalgramLocale.tr("Выполняется запрос…", "Sending request…")
            rebuildUi(context)
            BalgramAnalyticsManager.sendTestReportAsync(context) { res ->
                testingReport = false
                testStatusText = if (res.success) {
                    BalgramLocale.trFmt(
                        "HTTP %d · %d мс (попыток: %d)",
                        "HTTP %d · %d ms (attempts: %d)",
                        res.httpCode,
                        res.latencyMs,
                        res.attempts
                    )
                } else {
                    res.errorMessage
                }
                Toast.makeText(context, testStatusText, Toast.LENGTH_LONG).show()
                rebuildUi(context)
            }
        }
        analyticsCard.addView(testRow)
        dependentAnalyticsViews.add(testRow)

        val installIdRow = BalgramSettingsUi.createNavRow(
            context = context,
            title = BalgramLocale.tr("Сбросить ID установки", "Reset install ID"),
            subtitle = BalgramLocale.tr(
                "Случайный идентификатор устройства",
                "Random device identifier"
            ),
            value = BalgramAnalyticsManager.getShortInstallId(),
            valueColor = accent,
            showDivider = false
        ) { confirmResetInstallId(context) }
        analyticsCard.addView(installIdRow)
        dependentAnalyticsViews.add(installIdRow)
        BalgramSettingsUi.addCardWithEdges(container, analyticsCard)

        val lastErr = BalgramAnalyticsManager.getLastErrorDetail()
        val statusHint = if (BalgramAnalyticsManager.ANALYTICS_ENDPOINT_URL.isBlank()) {
            BalgramLocale.trFmt(
                "Сервер статистики не подключён. Последняя отправка: %s.",
                "Analytics server isn't configured. Last sent: %s.",
                BalgramAnalyticsManager.getLastSentFormatted()
            )
        } else {
            val base = BalgramLocale.trFmt(
                "Статус: %s · Последняя успешная отправка: %s\nПоследняя попытка: %s (%s)",
                "Status: %s · Last successful send: %s\nLast attempt: %s (%s)",
                BalgramAnalyticsManager.getStatusSummary(),
                BalgramAnalyticsManager.getLastSentFormatted(),
                BalgramAnalyticsManager.getLastAttemptFormatted(),
                BalgramAnalyticsManager.getLastSourceLabel()
            )
            if (lastErr.isNotBlank()) {
                base + BalgramLocale.trFmt("\nОшибка: %s", "\nError: %s", lastErr)
            } else {
                base
            }
        }
        val hintView = BalgramSettingsUi.createHintText(context, statusHint, topDp = 6f, bottomDp = 2f)
        container.addView(hintView)
        dependentAnalyticsViews.add(hintView)
        dependentAnalyticsViews.forEach { BalgramSettingsUi.setSectionEnabled(it, analyticsOn) }

        // 2. External connections check
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Проверка соединений", "Connection checks")
            )
        )
        val connCard = BalgramSettingsUi.createCard(context)
        val report = lastConnReport
        connCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = when {
                    checkingConnections -> BalgramLocale.tr("Проверка всех соединений…", "Checking all connections…")
                    report != null -> BalgramLocale.tr("Перепроверить", "Recheck")
                    else -> BalgramLocale.tr("Проверить все соединения", "Check all connections")
                },
                subtitle = BalgramLocale.tr(
                    "Реестр значков, база GiD, релей, обновления, облако, Pill Stack, прокси, ИИ",
                    "Badges, GiD DB, relay, updates, cloud, Pill Stack, proxy, AI"
                ),
                titleColor = accent,
                showDivider = report != null
            ) {
                if (checkingConnections) return@createActionRow
                checkingConnections = true
                rebuildUi(context)
                ConnectionDiagnosticsChecker.runAllChecksAsync(context) { res ->
                    checkingConnections = false
                    lastConnReport = res
                    parentActivity?.let { rebuildUi(it) }
                }
            }
        )
        if (report != null) {
            report.items.forEachIndexed { idx, item ->
                val statusLabel = when (item.status) {
                    ConnectionDiagnosticsChecker.Status.OK -> "OK"
                    ConnectionDiagnosticsChecker.Status.ERROR -> BalgramLocale.tr("Ошибка", "Error")
                    ConnectionDiagnosticsChecker.Status.NOT_CONFIGURED -> BalgramLocale.tr("Не настроено", "Not configured")
                }
                val statusColor = when (item.status) {
                    ConnectionDiagnosticsChecker.Status.OK -> BalgramSettingsUi.successColor()
                    ConnectionDiagnosticsChecker.Status.ERROR -> BalgramSettingsUi.dangerColor()
                    ConnectionDiagnosticsChecker.Status.NOT_CONFIGURED -> textSecondary
                }
                val valueParts = ArrayList<String>()
                valueParts.add(statusLabel)
                if (item.httpCode > 0) valueParts.add("${item.httpCode}")
                if (item.latencyMs > 0L) valueParts.add("${item.latencyMs}ms")
                connCard.addView(
                    BalgramSettingsUi.createNavRow(
                        context = context,
                        title = item.title,
                        subtitle = item.details,
                        value = valueParts.joinToString(" · "),
                        valueColor = statusColor,
                        showChevron = false,
                        showDivider = true
                    )
                )
            }
            connCard.addView(
                BalgramSettingsUi.createActionRow(
                    context = context,
                    title = BalgramLocale.tr("Скопировать отчёт", "Copy report"),
                    subtitle = BalgramLocale.tr(
                        "Чистый текст для отправки в @balgrambot",
                        "Plain text report for @balgrambot support"
                    ),
                    titleColor = accent,
                    showDivider = false
                ) {
                    copyToClipboard(context, "balGram Pure Connections Report", report.toPlainTextReport())
                }
            )
        }
        BalgramSettingsUi.addCardWithEdges(container, connCard)

        // 3. Crash logs
        val logs = BalgramCrashHandler.listLogs(context)
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.trFmt("Журнал сбоев · %d/%d", "Crash logs · %d/%d", logs.size, BalgramCrashHandler.MAX_CRASH_LOGS)
            )
        )

        if (logs.isEmpty()) {
            val emptyCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(16f),
                    AndroidUtilities.dp(16f)
                )
            }
            emptyCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Сбоев не зафиксировано", "No crashes recorded")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 15.5f)
                typeface = AndroidUtilities.bold()
                setTextColor(BalgramSettingsUi.textPrimary())
            })
            emptyCard.addView(
                BalgramSettingsUi.createBodyText(
                    context,
                    BalgramLocale.tr(
                        "Отчёты о сбоях сохраняются локально на устройстве.",
                        "Crash reports are saved locally on this device."
                    ),
                    sizeSp = 13f,
                    color = textSecondary
                ),
                LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = AndroidUtilities.dp(3f) }
            )
            BalgramSettingsUi.addCardWithEdges(container, emptyCard)
        } else {
            val logsCard = BalgramSettingsUi.createCard(context)
            logs.forEachIndexed { idx, entry ->
                val dateLabel = BalgramCrashHandler.formatDateTime(entry.timestampMillis)
                val sizeLabel = BalgramCrashHandler.formatSize(entry.sizeBytes)
                logsCard.addView(
                    BalgramSettingsUi.createNavRow(
                        context = context,
                        title = dateLabel,
                        subtitle = entry.reason,
                        value = sizeLabel,
                        valueColor = textSecondary,
                        showDivider = idx < logs.lastIndex
                    ) { showCrashLogViewer(context, entry) }
                )
            }
            BalgramSettingsUi.addCardWithEdges(container, logsCard)
        }

        val actionsCard = BalgramSettingsUi.createCard(context)
        actionsCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Экспортировать все", "Export all"),
                subtitle = BalgramLocale.tr(
                    "Все отчёты одним файлом",
                    "All reports in one file"
                ),
                titleColor = accent,
                showDivider = true
            ) {
                val exportFile = BalgramCrashHandler.buildExportFile(context)
                if (exportFile != null) {
                    shareFile(context, exportFile, BalgramLocale.tr("Крашлоги balGram Pure", "balGram Pure Crash Logs"))
                } else {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Нет файлов для экспорта", "No files to export"),
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
        actionsCard.addView(
            BalgramSettingsUi.createActionRow(
                context = context,
                title = BalgramLocale.tr("Очистить журнал", "Clear logs"),
                subtitle = BalgramLocale.tr(
                    "Удалить отчёты с устройства",
                    "Delete saved reports"
                ),
                titleColor = BalgramSettingsUi.dangerColor(),
                showDivider = false
            ) { confirmClearLogs(context, logs.size) }
        )
        BalgramSettingsUi.setSectionEnabled(actionsCard, logs.isNotEmpty())
        BalgramSettingsUi.addCardWithEdges(container, actionsCard, topDp = 10f)
    }

    private fun showPayloadDialog(context: Context) {
        val jsonText = BalgramAnalyticsManager.getPrettyPayloadPreview(context)
        val scrollV = ScrollView(context)
        val scrollH = HorizontalScrollView(context)
        val tv = TextView(context).apply {
            text = jsonText
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
            setTextColor(BalgramSettingsUi.textPrimary())
            setTextIsSelectable(true)
            setPadding(
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(12f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(12f)
            )
        }
        scrollH.addView(tv)
        scrollV.addView(scrollH)

        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Отправляемые данные (JSON)", "Outbound payload (JSON)"))
            .setView(scrollV)
            .setNeutralButton(BalgramLocale.tr("Копировать", "Copy")) { _, _ ->
                copyToClipboard(context, "balGram Pure Analytics JSON", jsonText)
            }
            .setPositiveButton(BalgramLocale.tr("Закрыть", "Close"), null)
            .show()
    }

    private fun confirmResetInstallId(context: Context) {
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Сбросить ID установки?", "Reset install ID?"))
            .setMessage(
                BalgramLocale.tr(
                    "Создать новый ID установки? Старый удалится.",
                    "Create a new install ID? The old one will be removed."
                )
            )
            .setPositiveButton(BalgramLocale.tr("Сбросить", "Reset")) { _, _ ->
                BalgramAnalyticsManager.resetInstallId()
                Toast.makeText(
                    context,
                    BalgramLocale.tr("ID установки обновлён", "Install ID regenerated"),
                    Toast.LENGTH_SHORT
                ).show()
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun showCrashLogViewer(context: Context, entry: BalgramCrashHandler.CrashLogEntry) {
        val fullText = BalgramCrashHandler.readLog(entry)
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }
        header.addView(TextView(context).apply {
            text = "${entry.fileName} · ${BalgramCrashHandler.formatSize(entry.sizeBytes)}"
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12f)
            setTextColor(BalgramSettingsUi.textSecondary())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            setPadding(
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(6f)
            )
        })

        val scrollV = ScrollView(context)
        val scrollH = HorizontalScrollView(context)
        val tv = TextView(context).apply {
            text = fullText
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 11f)
            setTextColor(BalgramSettingsUi.textPrimary())
            setTextIsSelectable(true)
            setPadding(
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(6f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(14f)
            )
        }
        scrollH.addView(tv)
        scrollV.addView(scrollH)
        header.addView(scrollV, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT))

        AlertDialog.Builder(context)
            .setTitle(BalgramCrashHandler.formatDateTime(entry.timestampMillis))
            .setView(header)
            .setNeutralButton(BalgramLocale.tr("Копировать", "Copy")) { _, _ ->
                copyToClipboard(context, entry.fileName, fullText)
            }
            .setNegativeButton(BalgramLocale.tr("Поделиться", "Share")) { _, _ ->
                shareFile(context, entry.file, entry.fileName)
            }
            .setPositiveButton(BalgramLocale.tr("Закрыть", "Close"), null)
            .show()
    }

    private fun confirmClearLogs(context: Context, count: Int) {
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Очистить журнал сбоев?", "Clear crash logs?"))
            .setMessage(
                BalgramLocale.trFmt(
                    "Удалить все отчёты о сбоях (%d)?",
                    "Delete all crash logs (%d)?",
                    count
                )
            )
            .setPositiveButton(BalgramLocale.tr("Очистить", "Clear")) { _, _ ->
                val deleted = BalgramCrashHandler.clearAllLogs(context)
                Toast.makeText(
                    context,
                    BalgramLocale.tr("Удалено файлов: $deleted", "Deleted files: $deleted"),
                    Toast.LENGTH_SHORT
                ).show()
                rebuildUi(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun copyToClipboard(context: Context, label: String, text: String) {
        try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText(label, text))
            Toast.makeText(
                context,
                BalgramLocale.tr("Скопировано в буфер обмена", "Copied to clipboard"),
                Toast.LENGTH_SHORT
            ).show()
        } catch (_: Throwable) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Не удалось скопировать", "Failed to copy"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun shareFile(context: Context, file: File, subject: String) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(
                Intent.createChooser(intent, BalgramLocale.tr("Поделиться логом", "Share log"))
            )
        } catch (_: Throwable) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Не удалось поделиться файлом", "Failed to share file"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }
}
