package com.balgram.pure.ui

import android.content.Context
import android.content.DialogInterface
import android.text.InputType
import android.util.TypedValue
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.badges.BalgramBadgeManager.BadgeEntry
import com.balgram.pure.badges.BalgramBadgeManager.BadgeType
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.relay.BalgramBanManager
import com.balgram.pure.relay.BalgramRelayConfig
import com.balgram.pure.relay.DevAdminAuth
import com.balgram.pure.ui.common.BalgramSettingsUi
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ActionBar.BaseFragment
import org.telegram.ui.ActionBar.Theme
import java.util.concurrent.Executors

/**
 * Helper dialogs for Developer Admin authentication gate and editing a user/channel badge.
 * No password is ever stored inside the APK.
 */
object DevAdminUiHelper {

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-admin-ui").apply { isDaemon = true }
    }

    /**
     * Opens DevAdminActivity if this device is already authorized; otherwise prompts for the
     * server password -> POST /api/admin/auth -> stores admin_device_token locally.
     */
    @JvmStatic
    fun openAdminPanel(fragment: BaseFragment) {
        val context = fragment.parentActivity ?: return
        if (DevAdminAuth.isDeviceAuthorized(context)) {
            fragment.presentFragment(DevAdminActivity())
            return
        }
        val input = EditText(context).apply {
            hint = BalgramLocale.tr("Пароль разработчика", "Developer password")
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(12f), AndroidUtilities.dp(20f), AndroidUtilities.dp(12f))
        }
        val dialog = AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Вход в панель управления", "Admin panel sign-in"))
            .setMessage(
                BalgramLocale.tr(
                    "Введите серверный пароль для авторизации этого устройства. Токен хранится только локально.",
                    "Enter the server password to authorize this device. The token is stored strictly on this device."
                )
            )
            .setView(input)
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .setPositiveButton(BalgramLocale.tr("Войти", "Sign in")) { _, _ ->
                val pwd = input.text?.toString().orEmpty()
                if (pwd.isBlank()) return@setPositiveButton
                val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
                progress.setCanCancel(false)
                progress.show()
                DevAdminAuth.authenticate(context, pwd) { ok, err ->
                    try { progress.dismiss() } catch (_: Throwable) {}
                    if (ok) {
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Устройство авторизовано", "Device authorized"),
                            Toast.LENGTH_SHORT
                        ).show()
                        fragment.presentFragment(DevAdminActivity())
                    } else {
                        Toast.makeText(
                            context,
                            BalgramLocale.trFmt("Ошибка входа: %s", "Sign-in failed: %s", err),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
            .create()
        fragment.showDialog(dialog)
    }

    /**
     * Dialog to grant, edit, or remove all balGram Pure badges for a Telegram user/channel/hash.
     * Callable from ProfileActivity `⋮` menu (strictly when DevAdminAuth.isDeviceAuthorized())
     * and from DevAdminActivity.
     */
    @JvmStatic
    @JvmOverloads
    fun showEditBadgeDialog(
        context: Context,
        targetId: Long,
        defaultName: String = "",
        existingType: BadgeType? = null,
        existingParticle: Int = 0,
        existingHof: Boolean = false,
        existingSince: String = "",
        onUpdated: (() -> Unit)? = null,
        username: String = "",
        targetHash: String = ""
    ) {
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        val cleanUsername = username.trim().trimStart('@')
        val cleanHash = targetHash.trim().lowercase()

        if (token.isEmpty()) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Требуется авторизация устройства", "Device authorization required"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (targetId == 0L && cleanHash.isEmpty() && cleanUsername.isEmpty()) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Не указан ID, username или хэш пользователя", "User ID, username, or hash is required"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val currentEntry = when {
            targetId > 0L -> BalgramBadgeManager.getBadgeEntryForUser(targetId)
            targetId < 0L -> BalgramBadgeManager.getBadgeEntryForChat(targetId)
            cleanHash.isNotEmpty() -> BalgramBadgeManager.getBadgeEntryForHash(cleanHash)
            else -> null
        }

        var selectedType: BadgeType = existingType ?: currentEntry?.type ?: BadgeType.SUPPORTER
        var selectedParticle: Int = (if (existingParticle > 0) existingParticle else currentEntry?.particle ?: 0).coerceIn(0, 6)

        val scroll = ScrollView(context)
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(8f))
        }
        scroll.addView(wrap)

        val idLabel = buildString {
            when {
                targetId != 0L -> append("ID: $targetId")
                cleanHash.isNotEmpty() -> append("Hash: ${cleanHash.take(16)}")
                else -> append(BalgramLocale.tr("По username", "By username"))
            }
            if (cleanUsername.isNotEmpty()) {
                append(" · @$cleanUsername")
            }
        }
        wrap.addView(TextView(context).apply {
            text = idLabel
            setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13f)
            setTextColor(BalgramSettingsUi.textSecondary())
        })

        val roleBtn = BalgramSettingsUi.createSecondaryButton(
            context,
            "${BalgramLocale.tr("Роль", "Role")}: ${selectedType.title}",
            selectedType.colorArgb
        ) {}
        roleBtn.setOnClickListener {
            val all = BadgeType.values()
            AlertDialog.Builder(context)
                .setTitle(BalgramLocale.tr("Выберите роль", "Select role"))
                .setItems(all.map { it.title }.toTypedArray()) { _, which ->
                    selectedType = all[which]
                    rebuildLabel(roleBtn, "${BalgramLocale.tr("Роль", "Role")}: ${selectedType.title}")
                }
                .show()
        }
        wrap.addView(roleBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(10f)
        })

        val particleBtn = BalgramSettingsUi.createSecondaryButton(
            context,
            "${BalgramLocale.tr("Частицы", "Particles")}: ${BalgramBadgeManager.particleTitle(selectedParticle)}",
            BalgramSettingsUi.accentColor()
        ) {}
        particleBtn.setOnClickListener {
            val labels = (0..6).map { "$it · ${BalgramBadgeManager.particleTitle(it)}" }.toTypedArray()
            AlertDialog.Builder(context)
                .setTitle(BalgramLocale.tr("Стиль частиц", "Particle style"))
                .setItems(labels) { _, which ->
                    selectedParticle = which
                    rebuildLabel(particleBtn, "${BalgramLocale.tr("Частицы", "Particles")}: ${BalgramBadgeManager.particleTitle(selectedParticle)}")
                }
                .show()
        }
        wrap.addView(particleBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(8f)
        })

        val hofCheck = CheckBox(context).apply {
            text = BalgramLocale.tr("Отображать в Списке славы", "Show in Hall of Fame")
            isChecked = existingHof || currentEntry?.hof == true
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
        }
        wrap.addView(hofCheck, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(10f)
        })

        val nameInput = EditText(context).apply {
            hint = BalgramLocale.tr("Имя в Списке славы", "Hall of Fame name")
            setText((currentEntry?.effectiveDisplayName.orEmpty()).ifBlank { defaultName })
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        wrap.addView(nameInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(6f)
        })

        val sinceInput = EditText(context).apply {
            hint = BalgramLocale.tr("Дата since (например 2025-05)", "Since date (e.g. 2025-05)")
            setText(existingSince.ifBlank { currentEntry?.since.orEmpty() })
            setSingleLine(true)
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        wrap.addView(sinceInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(6f)
        })

        val dialog = AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Значок balGram", "balGram badge"))
            .setView(scroll)
            .setPositiveButton(BalgramLocale.tr("Сохранить", "Save"), null)
            .setNeutralButton(BalgramLocale.tr("Снять все значки", "Remove all badges"), null)
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .create()

        var inFlight = false
        val setButtonsEnabled: (Boolean) -> Unit = { enabled ->
            dialog.setCancelable(enabled)
            dialog.setCanceledOnTouchOutside(enabled)
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.isEnabled = enabled
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.isEnabled = enabled
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.isEnabled = enabled
            dialog.getButton(DialogInterface.BUTTON_POSITIVE)?.alpha = if (enabled) 1f else 0.45f
            dialog.getButton(DialogInterface.BUTTON_NEUTRAL)?.alpha = if (enabled) 1f else 0.45f
            dialog.getButton(DialogInterface.BUTTON_NEGATIVE)?.alpha = if (enabled) 1f else 0.45f
        }

        dialog.setOnShowListener {
            val posBtn = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            val neuBtn = dialog.getButton(DialogInterface.BUTTON_NEUTRAL)
            if (neuBtn is TextView) {
                neuBtn.setTextColor(BalgramSettingsUi.dangerColor())
            }

            posBtn?.setOnClickListener {
                if (inFlight) return@setOnClickListener
                inFlight = true
                setButtonsEnabled(false)

                val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
                progress.setCanCancel(false)
                progress.show()

                val chosenType = selectedType
                val chosenParticle = selectedParticle
                val chosenHof = hofCheck.isChecked
                val chosenHofName = nameInput.text?.toString().orEmpty().trim()
                val chosenDisplayName = chosenHofName.ifBlank { defaultName.trim() }
                val chosenSince = sinceInput.text?.toString().orEmpty().trim()

                executor.execute {
                    val payload = JSONObject().apply {
                        put("device_id", deviceId)
                        if (targetId != 0L) {
                            put("id", targetId)
                            put("user_id", targetId)
                        }
                        if (cleanHash.isNotEmpty()) {
                            put("hash", cleanHash)
                            put("user_hash", cleanHash)
                        }
                        if (cleanUsername.isNotEmpty()) {
                            put("username", cleanUsername)
                        }
                        put("type", chosenType.key)
                        put("particle", chosenParticle)
                        put("hof", chosenHof)
                        put("hof_name", chosenHofName)
                        if (chosenDisplayName.isNotEmpty()) {
                            put("display_name", chosenDisplayName)
                        }
                        put("since", chosenSince)
                    }
                    val resp = BalgramRelayConfig.post(
                        "/api/admin/badge/set",
                        payload,
                        bearerToken = token,
                        extraHeaders = headers
                    )
                    AndroidUtilities.runOnUIThread {
                        inFlight = false
                        try { progress.dismiss() } catch (_: Throwable) {}
                        if (resp.ok) {
                            val respHash = resp.json?.optString("hash", cleanHash).orEmpty()
                            val respUid = resp.json?.optLong("user_id", targetId) ?: targetId
                            val applied = BalgramBadgeManager.applyServerBadgesResponse(
                                resp.json,
                                targetId = respUid,
                                fallbackHash = respHash
                            )
                            if (!applied) {
                                BalgramBadgeManager.applyLocalBadgeMutation(
                                    targetId = respUid,
                                    rawHash = respHash,
                                    entry = BadgeEntry(
                                        type = chosenType,
                                        particle = chosenParticle,
                                        hof = chosenHof,
                                        hofName = chosenDisplayName,
                                        since = chosenSince,
                                        numericId = 0L,
                                        hash = respHash,
                                        displayName = chosenDisplayName
                                    )
                                )
                            }
                            Toast.makeText(
                                context,
                                BalgramLocale.trFmt("Значок сохранён: %s", "Badge saved: %s", chosenType.title),
                                Toast.LENGTH_SHORT
                            ).show()
                            try { dialog.dismiss() } catch (_: Throwable) {}
                            onUpdated?.invoke()
                        } else {
                            setButtonsEnabled(true)
                            if (resp.httpCode == 401) {
                                DevAdminAuth.logoutLocal(context)
                                try { dialog.dismiss() } catch (_: Throwable) {}
                            }
                            val errText = resp.error.ifBlank { "HTTP ${resp.httpCode}" }
                            Toast.makeText(
                                context,
                                BalgramLocale.trFmt("Ошибка сохранения: %s", "Save failed: %s", errText),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                }
            }

            neuBtn?.setOnClickListener {
                if (inFlight) return@setOnClickListener
                inFlight = true
                setButtonsEnabled(false)
                executeRemoveAllForUser(
                    context = context,
                    targetId = targetId,
                    username = cleanUsername,
                    targetHash = cleanHash,
                    onDone = { ok ->
                        inFlight = false
                        if (ok) {
                            try { dialog.dismiss() } catch (_: Throwable) {}
                            onUpdated?.invoke()
                        } else {
                            setButtonsEnabled(true)
                        }
                    }
                )
            }
        }

        dialog.show()
    }

    /**
     * Shows a confirmation AlertDialog and removes all badges for the given user/channel/hash.
     */
    @JvmStatic
    @JvmOverloads
    fun confirmAndRemoveAllForUser(
        context: Context,
        targetId: Long,
        displayLabel: String,
        username: String = "",
        targetHash: String = "",
        onUpdated: (() -> Unit)? = null
    ) {
        val alert = AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Снять все значки?", "Remove all badges?"))
            .setMessage(
                BalgramLocale.trFmt(
                    "Все значки пользователя «%s» будут удалены из badges.json.",
                    "All badges for “%s” will be removed from badges.json.",
                    displayLabel
                )
            )
            .setPositiveButton(BalgramLocale.tr("Снять все", "Remove all")) { _, _ ->
                executeRemoveAllForUser(
                    context = context,
                    targetId = targetId,
                    username = username.trim().trimStart('@'),
                    targetHash = targetHash.trim().lowercase(),
                    onDone = { ok ->
                        if (ok) onUpdated?.invoke()
                    }
                )
            }
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .create()
        alert.show()
        (alert.getButton(DialogInterface.BUTTON_POSITIVE) as? TextView)?.setTextColor(
            BalgramSettingsUi.dangerColor()
        )
    }

    private fun executeRemoveAllForUser(
        context: Context,
        targetId: Long,
        username: String,
        targetHash: String,
        onDone: (Boolean) -> Unit
    ) {
        val token = DevAdminAuth.getToken(context)
        val deviceId = DevAdminAuth.getDeviceId(context)
        val headers = DevAdminAuth.adminHeaders(context)
        if (token.isEmpty()) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Требуется авторизация устройства", "Device authorization required"),
                Toast.LENGTH_SHORT
            ).show()
            onDone(false)
            return
        }

        val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER)
        progress.setCanCancel(false)
        progress.show()

        executor.execute {
            val payload = JSONObject().apply {
                put("device_id", deviceId)
                if (targetId != 0L) {
                    put("id", targetId)
                    put("user_id", targetId)
                    put("target_id_or_hash", targetId.toString())
                }
                if (targetHash.isNotEmpty()) {
                    put("hash", targetHash)
                    put("user_hash", targetHash)
                    if (targetId == 0L) put("target_id_or_hash", targetHash)
                }
                if (username.isNotEmpty()) {
                    put("username", username)
                }
            }
            // Use POST instead of DELETE with body to avoid Android HttpURLConnection dropping request body
            val resp = BalgramRelayConfig.post(
                "/api/admin/badge/remove",
                payload,
                bearerToken = token,
                extraHeaders = headers
            )
            AndroidUtilities.runOnUIThread {
                try { progress.dismiss() } catch (_: Throwable) {}
                val serverRemoved = resp.json?.optBoolean("removed", true) ?: true
                if (resp.ok && serverRemoved) {
                    val respHash = resp.json?.optString("hash", targetHash).orEmpty()
                    val applied = BalgramBadgeManager.applyServerBadgesResponse(
                        resp.json,
                        targetId = targetId,
                        fallbackHash = respHash
                    )
                    if (!applied) {
                        BalgramBadgeManager.applyLocalBadgeMutation(
                            targetId = targetId,
                            rawHash = respHash,
                            entry = null
                        )
                    }
                    val okMsg = resp.json?.optString("message", "").orEmpty()
                        .ifBlank { BalgramLocale.tr("Значок снят", "Badge removed") }
                    Toast.makeText(context, okMsg, Toast.LENGTH_SHORT).show()
                    onDone(true)
                } else {
                    if (resp.httpCode == 404 && resp.json?.has("badges") == true) {
                        BalgramBadgeManager.applyServerBadgesResponse(
                            resp.json,
                            targetId = targetId,
                            fallbackHash = targetHash
                        )
                    }
                    if (resp.httpCode == 401) {
                        DevAdminAuth.logoutLocal(context)
                    }
                    val errText = when {
                        resp.error.isNotBlank() -> resp.error
                        !serverRemoved -> BalgramLocale.tr("Запись не найдена в badges.json", "Entry not found in badges.json")
                        else -> "HTTP ${resp.httpCode}"
                    }
                    Toast.makeText(
                        context,
                        BalgramLocale.trFmt("Ошибка снятия: %s", "Remove failed: %s", errText),
                        Toast.LENGTH_LONG
                    ).show()
                    onDone(false)
                }
            }
        }
    }

    /**
     * Dialog allowing a developer admin to ban a user by account only or account + device.
     * Callable from ProfileActivity `⋮` menu (strictly when DevAdminAuth.isDeviceAuthorized()
     * and target is not a developer) and from DevAdminActivity.
     */
    @JvmStatic
    @JvmOverloads
    fun showBanUserDialog(
        context: Context,
        targetUserId: Long = 0L,
        targetUsername: String = "",
        displayLabel: String = "",
        onDone: (() -> Unit)? = null
    ) {
        if (!DevAdminAuth.isDeviceAuthorized(context)) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Требуется авторизация устройства", "Device authorization required"),
                Toast.LENGTH_SHORT
            ).show()
            return
        }
        if (targetUserId > 0L && BalgramBanManager.isDeveloperUser(targetUserId)) {
            Toast.makeText(
                context,
                BalgramLocale.tr("Нельзя заблокировать аккаунт разработчика", "Cannot ban a developer account"),
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val cleanUsername = targetUsername.trim().trimStart('@')
        val scroll = ScrollView(context)
        val wrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(AndroidUtilities.dp(20f), AndroidUtilities.dp(8f), AndroidUtilities.dp(20f), AndroidUtilities.dp(8f))
        }
        scroll.addView(wrap)

        val targetInput = if (targetUserId <= 0L && cleanUsername.isEmpty()) {
            EditText(context).apply {
                hint = BalgramLocale.tr("Telegram user_id или @username", "Telegram user_id or @username")
                setSingleLine(true)
                setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
                setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
            }.also { wrap.addView(it) }
        } else {
            val label = buildString {
                if (displayLabel.isNotBlank()) append(displayLabel)
                if (cleanUsername.isNotEmpty()) {
                    if (isNotEmpty()) append(" · ")
                    append("@$cleanUsername")
                }
                if (targetUserId > 0L) {
                    if (isNotEmpty()) append(" · ")
                    append("ID $targetUserId")
                }
            }
            wrap.addView(TextView(context).apply {
                text = label
                setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13.5f)
                setTextColor(BalgramSettingsUi.textSecondary())
            })
            null
        }

        val scopeGroup = RadioGroup(context).apply {
            orientation = RadioGroup.VERTICAL
        }
        val rbAccount = RadioButton(context).apply {
            id = android.view.View.generateViewId()
            text = BalgramLocale.tr("Только аккаунт", "Account only")
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            isChecked = true
        }
        val rbDevice = RadioButton(context).apply {
            id = android.view.View.generateViewId()
            text = BalgramLocale.tr("Аккаунт + устройство", "Account + device")
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
        }
        scopeGroup.addView(rbAccount)
        scopeGroup.addView(rbDevice)
        wrap.addView(scopeGroup, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(10f)
        })

        val reasonInput = EditText(context).apply {
            hint = BalgramLocale.tr("Причина блокировки", "Ban reason")
            minLines = 1
            maxLines = 3
            setTextColor(Theme.getColor(Theme.key_dialogTextBlack))
            setHintTextColor(Theme.getColor(Theme.key_dialogTextHint))
        }
        wrap.addView(reasonInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = AndroidUtilities.dp(8f)
        })

        val dialog = AlertDialog.Builder(context)
            .setTitle(BalgramLocale.tr("Заблокировать в balGram", "Ban in balGram"))
            .setView(scroll)
            .setNegativeButton(BalgramLocale.tr("Отмена", "Cancel"), null)
            .setPositiveButton(BalgramLocale.tr("Заблокировать", "Ban"), null)
            .create()

        dialog.setOnShowListener {
            val pos = dialog.getButton(DialogInterface.BUTTON_POSITIVE)
            (pos as? TextView)?.setTextColor(BalgramSettingsUi.dangerColor())
            pos?.setOnClickListener {
                var uid = targetUserId
                var uname = cleanUsername
                if (targetInput != null) {
                    val raw = targetInput.text?.toString().orEmpty().trim()
                    val parsedId = raw.toLongOrNull()
                    if (parsedId != null && parsedId > 0L) {
                        uid = parsedId
                    } else if (Regex("^@?[a-zA-Z0-9_]{3,32}$").matches(raw)) {
                        uname = raw.trimStart('@')
                    } else {
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Введите корректный user_id или @username", "Enter a valid user_id or @username"),
                            Toast.LENGTH_SHORT
                        ).show()
                        return@setOnClickListener
                    }
                }
                if (uid > 0L && BalgramBanManager.isDeveloperUser(uid)) {
                    Toast.makeText(
                        context,
                        BalgramLocale.tr("Нельзя заблокировать аккаунт разработчика", "Cannot ban a developer account"),
                        Toast.LENGTH_LONG
                    ).show()
                    return@setOnClickListener
                }
                val banDevice = rbDevice.isChecked
                val reason = reasonInput.text?.toString().orEmpty().trim()
                val progress = AlertDialog(context, AlertDialog.ALERT_TYPE_SPINNER).apply {
                    setCanCancel(false)
                    show()
                }
                BalgramBanManager.banUser(
                    context = context,
                    userId = uid,
                    username = uname,
                    reason = reason,
                    banDevice = banDevice
                ) { ok, _, httpCode, err ->
                    try { progress.dismiss() } catch (_: Throwable) {}
                    if (ok) {
                        Toast.makeText(
                            context,
                            BalgramLocale.tr("Пользователь заблокирован", "User banned"),
                            Toast.LENGTH_SHORT
                        ).show()
                        try { dialog.dismiss() } catch (_: Throwable) {}
                        onDone?.invoke()
                    } else {
                        if (httpCode == 401) {
                            DevAdminAuth.logoutLocal(context)
                            try { dialog.dismiss() } catch (_: Throwable) {}
                        }
                        Toast.makeText(
                            context,
                            BalgramLocale.trFmt("Ошибка блокировки: %s", "Ban failed: %s", err.ifBlank { "HTTP $httpCode" }),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        dialog.show()
    }

    private fun rebuildLabel(view: android.view.View, text: String) {
        if (view is TextView) {
            view.text = text
        } else if (view is ViewGroup && view.childCount > 0) {
            val child = view.getChildAt(0)
            if (child is TextView) child.text = text
        }
    }
}
