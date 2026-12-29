package com.balgram.pure.ui

import android.app.ActivityManager
import android.content.Context
import android.content.DialogInterface
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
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
import com.balgram.pure.about.BalgramBuildInfo
import com.balgram.pure.analytics.BalgramAnalyticsManager
import com.balgram.pure.badges.BalgramBadgeDrawable
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.badges.BalgramBadgeManager.BadgeType
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.crash.BalgramCrashHandler
import com.balgram.pure.data.gid.GidScamBaseManager
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.icons.BalgramIconManager
import com.balgram.pure.network.TgWsProxyEngine
import com.balgram.pure.relay.BalgramRelayConfig
import com.balgram.pure.relay.ConnectionDiagnosticsChecker
import com.balgram.pure.relay.DevAdminAuth
import com.balgram.pure.ui.common.BalgramSettingsUi
import com.balgram.pure.ui.theme.PureDrawableFactory
import com.balgram.pure.ui.theme.PureThemePalette
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.messenger.MessagesController
import org.telegram.messenger.R
import org.telegram.tgnet.ConnectionsManager
import org.telegram.tgnet.TLRPC
import org.telegram.ui.ActionBar.ActionBar
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.BottomSheet
import org.telegram.ui.ActionBar.Theme
import org.telegram.ui.Components.LayoutHelper
import org.telegram.ui.ProfileActivity
import java.io.File
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Developer Admin Panel (strictly device-authorized via DevAdminAuth).
 * Sections:
 * 1. Badges & Hall of Fame management (GET /api/admin/badges, search, grant/edit/revoke)
 * 2. Feature Voting polls management (POST /api/admin/polls/save)
 * 3. Test sends to @balgramappbot (crash log, device info, forced daily stats, connections report)
 * 4. Security (logout on this device, revoke all devices)
 */
class DevAdminActivity : BaseFragment() {

    private data class AdminBadgeRow(
        val id: Long,
        val hash: String,
        val username: String,
        val type: BadgeType,
        val particle: Int,
        val hof: Boolean,
        val hofName: String,
        val since: String
    )

    private var rootScroll: ScrollView? = null
    private var contentLayout: LinearLayout? = null
    private var badgeListCard: LinearLayout? = null
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-dev-admin").apply { isDaemon = true }
    }

    private var badges: List<AdminBadgeRow> = emptyList()
    private var searchQuery: String = ""
    private var loadingBadges = false
    private var clearAllBusy = false
    private var lastTestResult: String = ""
    private var testBusy = false

    override fun onFragmentDestroy() {
        executor.shutdownNow()
        super.onFragmentDestroy()
    }

    override fun onResume() {
        super.onResume()
        val ctx = parentActivity ?: return
        if (!DevAdminAuth.isDeviceAuthorized(ctx)) {
            finishFragment()
            return
        }
        rebuildUi(ctx)
    }

    override fun createView(context: Context): View {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back)
        actionBar.setAllowOverlayTitle(true)
        actionBar.setTitle(BalgramLocale.tr("Панель управления", "Admin Panel"))
        actionBar.setActionBarMenuOnItemClick(object : ActionBar.ActionBarMenuOnItemClick() {
            override fun onItemClick(id: Int) {
                if (id == -1) finishFragment()
            }
        })

        val (scroll, content) = BalgramSettingsUi.createScrollRoot(context, actionBar, bottomExtraDp = 36)
        rootScroll = scroll
        contentLayout = content
        fragmentView = scroll

        rebuildUi(context)
        fetchAdminBadges()
        return scroll
    }

    private fun parseAdminBadgeRows(json: JSONObject?): List<AdminBadgeRow> {
        val list = ArrayList<AdminBadgeRow>()
        val arr: JSONArray = json?.optJSONArray("badges")
            ?: json?.optJSONArray("entries")
            ?: JSONArray()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val type = BadgeType.fromKey(o.optString("type", o.optString("badge"))) ?: continue
            list.add(
                AdminBadgeRow(
                    id = o.optLong("user_id", o.optLong("id", 0L)),
                    hash = o.optString("hash", ""),
                    username = o.optString("username", "").trim().trimStart('@'),
                    type = type,
                    particle = o.optInt("particle", 0),
                    hof = o.optBoolean("hof", false),
                    hofName = o.optString("hof_name", ""),
                    since = o.optString("since", "")
                )
            )
        }
        return list
    }

    private fun fetchAdminBadges() {
        val ctx = parentActivity ?: return
        val token = DevAdminAuth.getToken(ctx)
        val headers = DevAdminAuth.adminHeaders(ctx)
        if (token.isEmpty() || loadingBadges) return
        loadingBadges = true
        executor.execute {
            val resp = BalgramRelayConfig.get(
                "/api/admin/badges?refresh=1",
                bearerToken = token,
                extraHeaders = headers
            )
            val list = if (resp.ok) parseAdminBadgeRows(resp.json) else emptyList()
            AndroidUtilities.runOnUIThread {
                loadingBadges = false
                if (resp.ok) {
                    badges = list
                    BalgramBadgeManager.applyServerBadgesResponse(resp.json)
                } else if (resp.httpCode == 401) {
                    parentActivity?.let { DevAdminAuth.logoutLocal(it) }
                    finishFragment()
                    return@runOnUIThread
                } else {
                    parentActivity?.let {
                        Toast.makeText(
                            it,
                            BalgramLocale.trFmt("Ошибка загрузки значков: %s", "Failed to load badges: %s", resp.error),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
                parentActivity?.let { renderBadgeListItems(it) }
            }
        }
    }

    private fun confirmClearAllBadges(context: Context) {
        if (clearAllBusy || !BalgramBadgeManager.isCurrentUserDeveloper()) return
        val alert = AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Удалить все значки?", "Delete all badges?"))
            .setMessage(
                BalgramLocale.tr(
                    "Будут удалены все значки у всех пользователей из badges.json. Аккаунты с ролью developer сохранятся, чтобы не потерять доступ к панели управления.",
                    "All badges for all users will be removed from badges.json. Accounts with the developer role will be preserved so you keep access to the Admin Panel."
                )
            )
            .setPositiveButton(BalgramLocale.tr("Удалить все", "Delete all")) { _, _ ->
                executeClearAllBadges(context)
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .create()
        alert.show()
        (alert.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView)?.setTextColor(
            BalgramSettingsUi.dangerColor()
        )
    }

    private fun executeClearAllBadges(context: Context) {
        if (clearAllBusy) return
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Требуется авторизация устройства", "Device authorization required"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        clearAllBusy = true
        val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
        progress.setCanCancel(false)
        progress.show()
        executor.execute {
            val payload = JSONObject()
                .put("device_id", deviceId)
                .put("keep_developers", true)
            val resp = BalgramRelayConfig.post(
                "/api/admin/badges/clear_all",
                payload,
                bearerToken = token,
                extraHeaders = headers
            )
            val updatedList = if (resp.ok && resp.json?.has("badges") == true) {
                parseAdminBadgeRows(resp.json)
            } else null
            AndroidUtilities.runOnUIThread {
                clearAllBusy = false
                try { progress.dismiss() } catch (_: Throwable) {}
                if (resp.ok) {
                    val removedCount = resp.json?.optInt("removed_count", 0) ?: 0
                    val keptCount = resp.json?.optInt("kept_count", 0) ?: 0
                    val applied = BalgramBadgeManager.applyServerBadgesResponse(resp.json)
                    if (!applied) {
                        BalgramBadgeManager.applyLocalClearAll(keepDevelopers = true)
                    }
                    badges = updatedList ?: badges.filter { it.type == BadgeType.DEVELOPER }
                    renderBadgeListItems(context)
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt(
                            "Удалено значков: %d (сохранено developer: %d)",
                            "Removed badges: %d (developers kept: %d)",
                            removedCount,
                            keptCount
                        ),
                        Toast.LENGTH_LONG
                    ).show()
                } else {
                    if (resp.httpCode == 401) {
                        DevAdminAuth.logoutLocal(context)
                        finishFragment()
                        return@runOnUIThread
                    }
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt("Ошибка очистки: %s", "Clear failed: %s", resp.error.ifBlank { "HTTP ${resp.httpCode}" }),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    private fun showResultToastAndLog(title: String, ok: Boolean, httpCode: Int, details: String) {
        val status = if (ok) "OK" else "ERR"
        val codeStr = if (httpCode > 0) " HTTP $httpCode" else ""
        lastTestResult = "$title: $status$codeStr\n$details"
        val toastText = if (ok || details.isBlank()) {
            "$title: $status$codeStr"
        } else {
            "$title: $details"
        }
        parentActivity?.let { ctx ->
            Toast.makeText(ctx, toastText, Toast.LENGTH_LONG).show()
            rebuildUi(ctx)
        }
    }

    private fun sendTestCrash(context: Context) {
        if (testBusy) return
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) return
        testBusy = true
        lastTestResult = BalgramLocale.tr("Отправка тестового крашлога…", "Sending test crash log…")
        rebuildUi(context)
        executor.execute {
            val localOk = try {
                val f = File(File(context.filesDir, BalgramCrashHandler.CRASH_DIR_NAME), "_selftest.tmp")
                f.parentFile?.mkdirs()
                f.writeText("ok", Charsets.UTF_8)
                val readOk = f.readText(Charsets.UTF_8) == "ok"
                f.delete()
                readOk
            } catch (_: Throwable) {
                false
            }
            val (verName, verCode) = BalgramAnalyticsManager.getAppVersionInfo(context)
            val payload = JSONObject().apply {
                put("test", true)
                put("device_id", deviceId)
                put("local_logger_ok", localOk)
                put("app_version", verName)
                put("version_code", verCode)
                put("build", BalgramBuildInfo.VERSION_NAME)
                put("abi", BalgramAnalyticsManager.getPrimaryAbi())
                put("android", BalgramAnalyticsManager.getAndroidVersionLabel())
                put("device", BalgramAnalyticsManager.getDeviceModelLabel())
                put("stacktrace", "java.lang.RuntimeException: balGram Pure Admin Self-Test\n\tat com.balgram.pure.ui.DevAdminActivity.sendTestCrash(DevAdminActivity.kt:1)")
            }
            val resp = BalgramRelayConfig.post("/api/admin/test/crash", payload, bearerToken = token, extraHeaders = headers)
            AndroidUtilities.runOnUIThread {
                testBusy = false
                showResultToastAndLog(
                    BalgramLocale.tr("Тест крашлог", "Test crash log"),
                    resp.ok,
                    resp.httpCode,
                    if (resp.ok) "local_logger=$localOk · ${resp.latencyMs} ms" else resp.error
                )
            }
        }
    }

    private fun sendTestDeviceInfo(context: Context) {
        if (testBusy) return
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) return
        testBusy = true
        lastTestResult = BalgramLocale.tr("Отправка данных об устройстве…", "Sending device info…")
        rebuildUi(context)
        executor.execute {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val dm = context.resources.displayMetrics
            val payload = JSONObject().apply {
                put("test", true)
                put("device_id", deviceId)
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("android_sdk", Build.VERSION.SDK_INT)
                put("android_release", Build.VERSION.RELEASE)
                put("abi", BalgramAnalyticsManager.getPrimaryAbi())
                put("ram_total_mb", memInfo.totalMem / (1024L * 1024L))
                put("ram_avail_mb", memInfo.availMem / (1024L * 1024L))
                put("screen", "${dm.widthPixels}x${dm.heightPixels} @${dm.densityDpi}dpi")
                put("design_style", BalgramConfig.getDesignStyle().key)
                put("theme_mode", BalgramConfig.getPureThemeMode().key)
                put("accent_hex", String.format(Locale.US, "#%06X", 0xFFFFFF and com.balgram.pure.ui.theme.PureThemeManager.getEffectiveAccentColor()))
                put("app_icon", BalgramIconManager.getActiveIcon(context).id)
                put("proxy_enabled", BalgramConfig.isTgWsEnabled())
                put("proxy_state", TgWsProxyEngine.getSnapshot().state.name)
                put("badges_count", BalgramBadgeManager.getTotalBadgeCount())
                put("badges_updated", BalgramBadgeManager.formatLastUpdated())
                put("gid_count", GidScamBaseManager.getCachedCount())
                put("gid_updated", GidScamBaseManager.formatLastUpdated())
            }
            val resp = BalgramRelayConfig.post("/api/admin/test/device", payload, bearerToken = token, extraHeaders = headers)
            AndroidUtilities.runOnUIThread {
                testBusy = false
                showResultToastAndLog(
                    BalgramLocale.tr("Тест устройства", "Test device info"),
                    resp.ok,
                    resp.httpCode,
                    if (resp.ok) "${resp.latencyMs} ms" else resp.error
                )
            }
        }
    }

    private fun forceSendDailyStats(context: Context) {
        if (testBusy) return
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) return
        testBusy = true
        lastTestResult = BalgramLocale.tr("Принудительная отправка статистики…", "Force-sending daily stats…")
        rebuildUi(context)
        // 1. Trigger real stats pipeline (updates DiagnosticsActivity timestamp & status)
        BalgramAnalyticsManager.forceSendDailyStatsNow(context) { statsRes ->
            // 2. Also notify admin bot endpoint explicitly via relay with forced = true
            executor.execute {
                val payload = BalgramAnalyticsManager.buildPayloadJson(context, "daily_stats_forced").apply {
                    put("forced", true)
                    put("device_id", deviceId)
                }
                val resp = BalgramRelayConfig.post("/api/admin/test/stats", payload, bearerToken = token, extraHeaders = headers)
                AndroidUtilities.runOnUIThread {
                    testBusy = false
                    val ok = resp.ok || statsRes.success
                    val code = if (resp.httpCode > 0) resp.httpCode else statsRes.httpCode
                    val detail = "relay=${if (resp.ok) "OK" else resp.error}, pipeline=${if (statsRes.success) "OK" else statsRes.errorMessage}"
                    showResultToastAndLog(
                        BalgramLocale.tr("Ежедневная статистика", "Daily stats"),
                        ok,
                        code,
                        detail
                    )
                }
            }
        }
    }

    private fun sendConnectionsReportToBot(context: Context) {
        if (testBusy) return
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) return
        testBusy = true
        lastTestResult = BalgramLocale.tr("Проверка соединений и отправка…", "Running checks and sending…")
        rebuildUi(context)
        executor.execute {
            val report = ConnectionDiagnosticsChecker.runAllChecksBlocking(context)
            val payload = report.toJson().apply { put("device_id", deviceId) }
            val resp = BalgramRelayConfig.post("/api/admin/test/connections", payload, bearerToken = token, extraHeaders = headers)
            AndroidUtilities.runOnUIThread {
                testBusy = false
                showResultToastAndLog(
                    BalgramLocale.tr("Отчёт соединений", "Connections report"),
                    resp.ok,
                    resp.httpCode,
                    if (resp.ok) "${report.items.size} checks · ${resp.latencyMs} ms" else resp.error
                )
            }
        }
    }

    private fun showPollEditorDialog(context: Context) {
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) return
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(4f))
        }
        val idInput = EditText(context).apply {
            hint = BalgramLocale.tr("ID опроса (пусто = новый)", "Poll ID (blank = new)")
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        val titleInput = EditText(context).apply {
            hint = BalgramLocale.tr("Заголовок опроса", "Poll title")
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        val optsInput = EditText(context).apply {
            hint = BalgramLocale.tr("Варианты (каждый с новой строки)", "Options (one per line)")
            minLines = 3
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        wrap.addView(idInput)
        wrap.addView(titleInput)
        wrap.addView(optsInput)

        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Создать / закрыть опрос", "Create / close poll"))
            .setView(wrap)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save")) { _, _ ->
                val title = titleInput.text?.toString().orEmpty().trim()
                val options = optsInput.text?.toString().orEmpty()
                    .lines().map { it.trim() }.filter { it.isNotEmpty() }
                val pollId = idInput.text?.toString().orEmpty().trim()
                if (title.isEmpty() || options.size < 2) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Укажите заголовок и минимум 2 варианта", "Enter title and at least 2 options"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setPositiveButton
                }
                executor.execute {
                    val optsArr = JSONArray()
                    options.forEachIndexed { idx, lbl ->
                        optsArr.put(JSONObject().put("id", "opt_${idx + 1}").put("label", lbl))
                    }
                    val payload = JSONObject().apply {
                        put("device_id", deviceId)
                        if (pollId.isNotEmpty()) put("id", pollId)
                        put("title", title)
                        put("options", optsArr)
                        put("closed", false)
                    }
                    val resp = BalgramRelayConfig.post("/api/admin/polls/save", payload, bearerToken = token, extraHeaders = headers)
                    AndroidUtilities.runOnUIThread {
                        showResultToastAndLog(
                            BalgramLocale.tr("Сохранение опроса", "Save poll"),
                            resp.ok,
                            resp.httpCode,
                            if (resp.ok) title else resp.error
                        )
                    }
                }
            }
            .setNeutralButton(BalgramLocale.tr("Закрыть по ID", "Close by ID")) { _, _ ->
                val pollId = idInput.text?.toString().orEmpty().trim()
                if (pollId.isEmpty()) return@setNeutralButton
                executor.execute {
                    val payload = JSONObject()
                        .put("device_id", deviceId)
                        .put("id", pollId)
                        .put("closed", true)
                    val resp = BalgramRelayConfig.post("/api/admin/polls/save", payload, bearerToken = token, extraHeaders = headers)
                    AndroidUtilities.runOnUIThread {
                        showResultToastAndLog(
                            BalgramLocale.tr("Закрытие опроса", "Close poll"),
                            resp.ok,
                            resp.httpCode,
                            if (resp.ok) pollId else resp.error
                        )
                    }
                }
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun showGrantByIdDialog(context: Context) {
        val input = EditText(context).apply {
            hint = BalgramLocale.tr("Telegram user_id, chat_id или @username", "Telegram user_id, chat_id, or @username")
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Выдать / изменить значок", "Grant / edit badge"))
            .setView(input)
            .setPositiveButton(BalgramLocale.tr("Далее", "Next")) { _, _ ->
                val raw = input.text?.toString().orEmpty().trim()
                if (raw.isEmpty()) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Введите user_id или @username", "Enter user_id or @username"),
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setPositiveButton
                }
                val id = raw.toLongOrNull()
                if (id != null && id != 0L) {
                    DevAdminUiHelper.showEditBadgeDialog(
                        context = context,
                        targetId = id,
                        onUpdated = { fetchAdminBadges() }
                    )
                } else {
                    val uname = raw.trimStart('@')
                    if (Regex("^[a-zA-Z0-9_]{3,32}$").matches(uname)) {
                        val mc = MessagesController.getInstance(currentAccount)
                        val cached = mc.getUserOrChat(uname)
                        val resolvedId = when (cached) {
                            is TLRPC.User -> cached.id
                            is TLRPC.Chat -> -cached.id
                            else -> 0L
                        }
                        val resolvedName = when (cached) {
                            is TLRPC.User -> org.telegram.messenger.UserObject.getUserName(cached)
                            is TLRPC.Chat -> cached.title.orEmpty()
                            else -> ""
                        }
                        DevAdminUiHelper.showEditBadgeDialog(
                            context = context,
                            targetId = resolvedId,
                            defaultName = resolvedName,
                            onUpdated = { fetchAdminBadges() },
                            username = uname
                        )
                    } else {
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Некорректный ID или @username", "Invalid ID or @username"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .show()
    }

    private fun copyTextAndToast(context: Context, value: String, message: String) {
        AndroidUtilities.addToClipboard(value)
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }

    private fun openUserProfile(row: AdminBadgeRow) {
        val ctx = parentActivity ?: return
        val mc = MessagesController.getInstance(currentAccount)

        if (row.id > 0L) {
            val cachedUser = mc.getUser(row.id)
            if (cachedUser != null) {
                presentFragment(ProfileActivity(Bundle().apply { putLong("user_id", row.id) }))
                return
            }
        } else if (row.id < 0L) {
            val rawChatId = if (row.id < -1000000000000L) -row.id - 1000000000000L else -row.id
            val cachedChat = mc.getChat(rawChatId)
            if (cachedChat != null) {
                presentFragment(ProfileActivity(Bundle().apply { putLong("chat_id", rawChatId) }))
                return
            }
        }

        if (row.username.isNotBlank()) {
            mc.openByUserName(row.username, this, 0)
            return
        }

        if (row.id > 0L) {
            val progress = AlertDialog(ctx, AlertDialog.ALERT_TYPE_SPINNER)
            progress.setCanCancel(true)
            progress.show()
            val req = TLRPC.TL_users_getUsers().apply {
                id.add(TLRPC.TL_inputUser().apply {
                    user_id = row.id
                    access_hash = 0L
                })
            }
            val reqId = ConnectionsManager.getInstance(currentAccount).sendRequest(req) { response, error ->
                AndroidUtilities.runOnUIThread {
                    try { progress.dismiss() } catch (_: Throwable) {}
                    if (error == null && response is org.telegram.tgnet.Vector<*>) {
                        val user = response.objects.firstOrNull { it is TLRPC.User } as? TLRPC.User
                        if (user != null) {
                            mc.putUser(user, false)
                            presentFragment(ProfileActivity(Bundle().apply { putLong("user_id", user.id) }))
                            return@runOnUIThread
                        }
                    }
                    copyTextAndToast(
                        ctx,
                        row.id.toString(),
                        BalgramLocale.trFmt(
                            "Telegram не отдал профиль без username — ID скопирован: %d",
                            "Telegram couldn't open profile without username — ID copied: %d",
                            row.id
                        )
                    )
                }
            }
            progress.setOnCancelListener {
                ConnectionsManager.getInstance(currentAccount).cancelRequest(reqId, true)
            }
            return
        }

        if (row.id < 0L) {
            copyTextAndToast(
                ctx,
                row.id.toString(),
                BalgramLocale.trFmt(
                    "Чат не найден в кэше — ID скопирован: %d",
                    "Chat not found in cache — ID copied: %d",
                    row.id
                )
            )
            return
        }

        copyTextAndToast(
            ctx,
            row.hash,
            BalgramLocale.trFmt(
                "В записи нет user_id/@username — хэш скопирован: %s",
                "Entry has no user_id/@username — hash copied: %s",
                row.hash.take(16)
            )
        )
    }

    private fun showBadgeUserActionsSheet(context: Context, row: AdminBadgeRow) {
        val displayTitle = row.hofName.ifBlank {
            when {
                row.username.isNotBlank() -> "@${row.username}"
                row.id != 0L -> "ID ${row.id}"
                else -> row.hash.take(16)
            }
        }
        val subtitleParts = ArrayList<String>().apply {
            add(row.type.title)
            if (row.username.isNotBlank()) add("@${row.username}")
            if (row.id != 0L) add("ID ${row.id}") else add(row.hash.take(12))
            if (row.since.isNotBlank()) add(row.since)
        }

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BalgramSettingsUi.cardBackgroundColor())
            setPadding(0, AndroidUtilities.dp(14f), 0, AndroidUtilities.dp(12f))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(4f),
                AndroidUtilities.dp(18f),
                AndroidUtilities.dp(12f)
            )
        }
        val iconFrame = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
            background = PureDrawableFactory.createCircle(
                PureThemePalette.withAlpha(row.type.colorArgb, if (BalgramSettingsUi.isDark()) 0x26 else 0x16)
            )
            addView(ImageView(context).apply {
                setImageDrawable(
                    BalgramBadgeDrawable.create(
                        row.type,
                        sizeDp = 24f,
                        context = context,
                        particleStyle = row.particle
                    )
                )
                scaleType = ImageView.ScaleType.CENTER_INSIDE
            }, FrameLayout.LayoutParams(AndroidUtilities.dp(32f), AndroidUtilities.dp(32f), Gravity.CENTER))
        }
        header.addView(iconFrame, LinearLayout.LayoutParams(AndroidUtilities.dp(42f), AndroidUtilities.dp(42f)).apply {
            rightMargin = AndroidUtilities.dp(12f)
        })
        val headerCol = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        headerCol.addView(TextView(context).apply {
            text = displayTitle
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 16.5f)
            typeface = AndroidUtilities.bold()
            setTextColor(BalgramSettingsUi.textPrimary())
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        headerCol.addView(TextView(context).apply {
            text = subtitleParts.joinToString(" · ")
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
            setTextColor(BalgramSettingsUi.textSecondary())
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(2f)
        })
        header.addView(headerCol, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        root.addView(header)
        root.addView(BalgramSettingsUi.createDivider(context, 16f))

        val builder = BottomSheet.Builder(context)
        builder.setCustomView(root)
        val sheet = builder.create()

        root.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Открыть профиль", "Open profile"),
                subtitle = if (row.id != 0L || row.username.isNotBlank()) {
                    null
                } else {
                    BalgramLocale.tr("Скопирует хэш (в записи нет user_id/@username)", "Copies hash (no user_id/@username stored)")
                },
                iconRes = R.drawable.msg_openprofile,
                iconTint = BalgramSettingsUi.accentColor(),
                showChevron = true,
                showDivider = true
            ) {
                sheet.dismiss()
                openUserProfile(row)
            }
        )
        root.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Изменить значок", "Edit badge"),
                iconRes = R.drawable.msg_edit,
                iconTint = row.type.colorArgb,
                showChevron = false,
                showDivider = true
            ) {
                sheet.dismiss()
                DevAdminUiHelper.showEditBadgeDialog(
                    context = context,
                    targetId = row.id,
                    defaultName = row.hofName,
                    existingType = row.type,
                    existingParticle = row.particle,
                    existingHof = row.hof,
                    existingSince = row.since,
                    onUpdated = { fetchAdminBadges() },
                    username = row.username,
                    targetHash = row.hash
                )
            }
        )
        root.addView(
            BalgramSettingsUi.createNavRow(
                context = context,
                title = BalgramLocale.tr("Снять все значки", "Remove all badges"),
                iconRes = R.drawable.msg_delete,
                iconTint = BalgramSettingsUi.dangerColor(),
                titleColor = BalgramSettingsUi.dangerColor(),
                showChevron = false,
                showDivider = false
            ) {
                sheet.dismiss()
                DevAdminUiHelper.confirmAndRemoveAllForUser(
                    context = context,
                    targetId = row.id,
                    displayLabel = displayTitle,
                    username = row.username,
                    targetHash = row.hash,
                    onUpdated = { fetchAdminBadges() }
                )
            }
        )

        showDialog(sheet)
    }

    private fun disableChildTouchInterception(view: View) {
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                val child = view.getChildAt(i)
                child.isClickable = false
                child.isFocusable = false
                child.isLongClickable = false
                disableChildTouchInterception(child)
            }
        }
    }

    private fun renderBadgeListItems(context: Context) {
        val listCard = badgeListCard ?: return
        listCard.removeAllViews()
        val textSecondary = BalgramSettingsUi.textSecondary()

        val q = searchQuery.trim().lowercase(Locale.ROOT)
        val filtered = badges.filter {
            q.isEmpty() ||
                it.id.toString().contains(q) ||
                it.username.lowercase(Locale.ROOT).contains(q) ||
                it.hofName.lowercase(Locale.ROOT).contains(q) ||
                it.type.key.contains(q) ||
                it.hash.lowercase(Locale.ROOT).contains(q)
        }
        if (loadingBadges && badges.isEmpty()) {
            listCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Загрузка списка…", "Loading list…")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                setTextColor(textSecondary)
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(14f), AndroidUtilities.dp(16f), AndroidUtilities.dp(14f))
            })
        } else if (filtered.isEmpty()) {
            listCard.addView(TextView(context).apply {
                text = BalgramLocale.tr("Записей не найдено", "No entries found")
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 14f)
                setTextColor(textSecondary)
                setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(14f), AndroidUtilities.dp(16f), AndroidUtilities.dp(14f))
            })
        } else {
            val shown = filtered.take(100)
            shown.forEachIndexed { idx, row ->
                val title = row.hofName.ifBlank {
                    when {
                        row.username.isNotBlank() -> "@${row.username}"
                        row.id != 0L -> "ID ${row.id}"
                        else -> row.hash.take(12)
                    }
                }
                val sub = buildString {
                    append(row.type.title)
                    append(" · P${row.particle}")
                    if (row.username.isNotBlank() && row.hofName.isNotBlank()) append(" · @${row.username}")
                    if (row.id != 0L) append(" · ID ${row.id}")
                    if (row.hof) append(" · HOF")
                    if (row.since.isNotBlank()) append(" · ${row.since}")
                }
                val rowView = BalgramSettingsUi.createNavRow(
                    context = context,
                    title = title,
                    subtitle = sub,
                    value = row.type.key,
                    valueColor = row.type.colorArgb,
                    showDivider = idx < shown.lastIndex
                ) {
                    showBadgeUserActionsSheet(context, row)
                }
                disableChildTouchInterception(rowView)
                rowView.isClickable = true
                rowView.isFocusable = true
                rowView.isLongClickable = true
                rowView.setOnClickListener { showBadgeUserActionsSheet(context, row) }
                rowView.setOnLongClickListener {
                    DevAdminUiHelper.showEditBadgeDialog(
                        context = context,
                        targetId = row.id,
                        defaultName = row.hofName,
                        existingType = row.type,
                        existingParticle = row.particle,
                        existingHof = row.hof,
                        existingSince = row.since,
                        onUpdated = { fetchAdminBadges() },
                        username = row.username,
                        targetHash = row.hash
                    )
                    true
                }
                listCard.addView(rowView)
            }
        }
    }

    private fun rebuildUi(context: Context) {
        val container = contentLayout ?: return
        container.removeAllViews()
        actionBar.setTitle(BalgramLocale.tr("Панель управления", "Admin Panel"))
        BalgramSettingsUi.refreshScaffold(rootScroll, actionBar)

        val accent = BalgramSettingsUi.accentColor()
        val textSecondary = BalgramSettingsUi.textSecondary()

        // 1. Test sends to @balgramappbot
        container.addView(
            BalgramSettingsUi.createSectionHeader(
                context,
                BalgramLocale.tr("Тест-отправки в @${BalgramRelayConfig.SERVICE_BOT_USERNAME}", "Test sends to @${BalgramRelayConfig.SERVICE_BOT_USERNAME}"),
                topDp = 10f
            )
        )
        val testsCard = BalgramSettingsUi.createCard(context)
        testsCard.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Отправить тест крашлог", "Send test crash log"),
                BalgramLocale.tr("Проверка релея и локального логгера", "Verify relay and local crash logger"),
                titleColor = accent,
                showDivider = true
            ) { sendTestCrash(context) }
        )
        testsCard.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Отправить тест данных об устройстве", "Send test device info"),
                BalgramLocale.tr("Модель, SDK, RAM, тема, иконка, кэши", "Model, SDK, RAM, theme, icon, caches"),
                titleColor = accent,
                showDivider = true
            ) { sendTestDeviceInfo(context) }
        )
        testsCard.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Принудительно отправить ежедневную статистику", "Force send daily stats"),
                BalgramLocale.tr("Обходит 24ч-таймер (forced = true)", "Bypasses 24h timer (forced = true)"),
                titleColor = accent,
                showDivider = true
            ) { forceSendDailyStats(context) }
        )
        testsCard.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Отправить отчёт проверки соединений в бота", "Send connections check report to bot"),
                BalgramLocale.tr("Полный аудит внешних сервисов", "Full audit of external endpoints"),
                titleColor = accent,
                showDivider = false
            ) { sendConnectionsReportToBot(context) }
        )
        BalgramSettingsUi.addCardWithEdges(container, testsCard)

        if (lastTestResult.isNotBlank()) {
            val resCard = BalgramSettingsUi.createCard(context).apply {
                setPadding(AndroidUtilities.dp(14f), AndroidUtilities.dp(12f), AndroidUtilities.dp(14f), AndroidUtilities.dp(12f))
            }
            resCard.addView(TextView(context).apply {
                text = lastTestResult
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12.5f)
                setTextColor(BalgramSettingsUi.textPrimary())
                setTextIsSelectable(true)
            })
            BalgramSettingsUi.addCardWithEdges(container, resCard, topDp = 8f)
        }

        // 2. Polls management
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Голосование", "Voting")))
        val pollsCard = BalgramSettingsUi.createCard(context)
        pollsCard.addView(
            BalgramSettingsUi.createNavRow(
                context,
                BalgramLocale.tr("Создать или закрыть опрос", "Create or close poll"),
                BalgramLocale.tr("Управление опросами на сервере", "Manage polls on relay"),
                showDivider = true
            ) { showPollEditorDialog(context) }
        )
        pollsCard.addView(
            BalgramSettingsUi.createNavRow(
                context,
                BalgramLocale.tr("Открыть экран голосования", "Open voting screen"),
                showDivider = false
            ) { presentFragment(FeatureVotingActivity()) }
        )
        BalgramSettingsUi.addCardWithEdges(container, pollsCard)

        // 3. Badges & Hall of Fame management
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Значки и Список славы", "Badges & Hall of Fame")))
        val badgeActions = BalgramSettingsUi.createCard(context)
        badgeActions.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Выдать / изменить значок по ID", "Grant / edit badge by ID"),
                titleColor = accent,
                showDivider = true
            ) { showGrantByIdDialog(context) }
        )
        if (BalgramBadgeManager.isCurrentUserDeveloper()) {
            badgeActions.addView(
                BalgramSettingsUi.createActionRow(
                    context,
                    BalgramLocale.tr("Удалить все значки", "Delete all badges"),
                    BalgramLocale.tr("Очистит все значки кроме developer", "Clears all badges except developer"),
                    titleColor = BalgramSettingsUi.dangerColor(),
                    showDivider = true
                ) { confirmClearAllBadges(context) }
            )
        }
        val searchBox = EditText(context).apply {
            hint = BalgramLocale.tr("Поиск по ID, @username, имени или роли…", "Search by ID, @username, name, or role…")
            setText(searchQuery)
            setSelection(text.length)
            setSingleLine(true)
            setTextColor(BalgramSettingsUi.textPrimary())
            setHintTextColor(textSecondary)
            background = null
            setPadding(AndroidUtilities.dp(16f), AndroidUtilities.dp(11f), AndroidUtilities.dp(16f), AndroidUtilities.dp(11f))
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    searchQuery = s?.toString().orEmpty()
                    renderBadgeListItems(context)
                }
            })
        }
        badgeActions.addView(searchBox)
        BalgramSettingsUi.addCardWithEdges(container, badgeActions)

        val listCard = BalgramSettingsUi.createCard(context)
        badgeListCard = listCard
        renderBadgeListItems(context)
        BalgramSettingsUi.addCardWithEdges(container, listCard, topDp = 8f)

        // 4. Security
        container.addView(BalgramSettingsUi.createSectionHeader(context, BalgramLocale.tr("Безопасность", "Security")))
        val secCard = BalgramSettingsUi.createCard(context)
        secCard.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Выйти на этом устройстве", "Sign out on this device"),
                titleColor = BalgramSettingsUi.warningColor(),
                showDivider = true
            ) {
                DevAdminAuth.logoutLocal(context)
                Toast.makeText(context, BalgramLocale.tr("Токен удалён с устройства", "Token removed from device"), Toast.LENGTH_SHORT).show()
                finishFragment()
            }
        )
        secCard.addView(
            BalgramSettingsUi.createActionRow(
                context,
                BalgramLocale.tr("Отозвать доступ со всех устройств", "Revoke access on all devices"),
                titleColor = BalgramSettingsUi.dangerColor(),
                showDivider = false
            ) {
                AlertDialog.Builder(context)
                    .setTitle(BalgramLocale.tr("Отозвать все устройства?", "Revoke all devices?"))
                    .setMessage(
                        BalgramLocale.tr(
                            "Все выданные токены панели управления станут недействительными.",
                            "All issued admin panel tokens will be invalidated."
                        )
                    )
                    .setPositiveButton(BalgramLocale.tr("Отозвать", "Revoke")) { _, _ ->
                        DevAdminAuth.revokeAllDevices(context) { ok, err ->
                            if (ok) {
                                Toast.makeText(context, BalgramLocale.tr("Доступ отозван", "Access revoked"), Toast.LENGTH_SHORT).show()
                                finishFragment()
                            } else {
                                Toast.makeText(context, BalgramLocale.trFmt("Ошибка: %s", "Error: %s", err), Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
                    .show()
            }
        )
        BalgramSettingsUi.addCardWithEdges(container, secCard, bottomDp = 16f)
    }
}
