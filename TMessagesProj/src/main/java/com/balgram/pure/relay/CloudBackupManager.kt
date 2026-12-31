package com.balgram.pure.relay

import android.content.Context
import com.balgram.pure.about.BalgramBackupManager
import com.balgram.pure.badges.BalgramBadgeManager
import com.balgram.pure.config.BalgramConfig
import com.balgram.pure.i18n.BalgramLocale
import com.balgram.pure.ui.theme.PureThemeManager
import org.json.JSONArray
import org.json.JSONObject
import org.telegram.messenger.AndroidUtilities
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Cloud settings backup manager backed by Google Drive via balgram-relay.
 * Available strictly to GOLD, DIAMOND, EMERALD, and DEVELOPER tiers.
 *
 * Strictly strips all device-bound tokens, passwords, and personal API keys on BOTH upload and restore.
 */
object CloudBackupManager {

    data class BackupMeta(
        val exists: Boolean,
        val updatedAtMs: Long,
        val updatedAtText: String,
        val sizeBytes: Long,
        val httpCode: Int,
        val error: String = ""
    )

    private val EXCLUDED_EXACT_KEYS = setOf(
        BalgramConfig.KEY_AI_API_KEY,
        BalgramConfig.KEY_AI_SERVICES_JSON,
        BalgramConfig.KEY_STT_GROQ_API_KEY,
        BalgramConfig.KEY_TGWS_CF_WORKER_SECRET,
        BalgramConfig.KEY_ANALYTICS_INSTALL_ID,
        BalgramConfig.KEY_LAST_CLOUD_BACKUP_MS,
        BalgramConfig.KEY_LAST_CLOUD_BACKUP_SIZE
    )

    private val EXCLUDED_SUBSTRINGS = listOf(
        "token",
        "secret",
        "password",
        "api_key",
        "apikey",
        "admin_",
        "donor_",
        "credential",
        "auth_code"
    )

    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "balgram-cloud-backup").apply { isDaemon = true }
    }

    @JvmStatic
    fun isEligible(): Boolean = BalgramBadgeManager.isCurrentUserDonorOrDev()

    @JvmStatic
    fun isExcludedKey(key: String): Boolean {
        val lower = key.lowercase(Locale.ROOT)
        if (EXCLUDED_EXACT_KEYS.contains(key) || EXCLUDED_EXACT_KEYS.contains(lower)) return true
        return EXCLUDED_SUBSTRINGS.any { lower.contains(it) }
    }

    @JvmStatic
    fun formatLastBackup(): String {
        val ms = if (BalgramConfig.isInitialized()) BalgramConfig.getLastCloudBackupMs() else 0L
        if (ms <= 0L) return BalgramLocale.tr("Нет данных", "No backup yet")
        return try {
            SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(ms))
        } catch (_: Throwable) {
            "—"
        }
    }

    /**
     * Builds a sanitized JSON snapshot of all BalgramConfig preferences
     * (including Pill Stack presets, themes, wallpapers, round video glow,
     * local Telegram Business templates, and privacy settings).
     * Device tokens, secrets, and personal API keys are strictly omitted.
     */
    @JvmStatic
    fun buildSanitizedBackupJson(context: Context): JSONObject {
        val full = BalgramBackupManager.buildConfigJson(context)
        val settings = full.optJSONObject("settings") ?: JSONObject()
        val types = full.optJSONObject("types") ?: JSONObject()
        val cleanSettings = JSONObject()
        val cleanTypes = JSONObject()

        val keys = settings.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (isExcludedKey(k)) continue
            cleanSettings.put(k, settings.get(k))
            if (types.has(k)) cleanTypes.put(k, types.get(k))
        }

        full.put("settings", cleanSettings)
        full.put("types", cleanTypes)
        full.put("cloud_backup", true)
        return full
    }

    private fun stripExcludedFromRestoreJson(rawJson: String): String {
        val root = JSONObject(rawJson.removePrefix("\uFEFF").trim())
        val settings = root.optJSONObject("settings") ?: return rawJson
        val types = root.optJSONObject("types")
        val removeList = ArrayList<String>()
        val keys = settings.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (isExcludedKey(k)) removeList.add(k)
        }
        removeList.forEach { k ->
            settings.remove(k)
            types?.remove(k)
        }
        return root.toString()
    }

    @JvmStatic
    fun fetchMeta(context: Context, onComplete: (BackupMeta) -> Unit) {
        val token = DonorAuthManager.getToken(context)
        if (!DonorAuthManager.isLinked(context) || token.isEmpty()) {
            AndroidUtilities.runOnUIThread {
                onComplete(
                    BackupMeta(
                        exists = false,
                        updatedAtMs = 0L,
                        updatedAtText = "",
                        sizeBytes = 0L,
                        httpCode = 0,
                        error = BalgramLocale.tr("Требуется привязка устройства", "Device linking required")
                    )
                )
            }
            return
        }
        executor.execute {
            val deviceId = DeviceSecureStorage.getOrCreateDeviceId(context)
            val resp = BalgramRelayConfig.get(
                "/api/donor/backup/meta",
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId)
            )
            val meta = if (resp.ok && resp.json != null) {
                val j = resp.json.optJSONObject("backup") ?: resp.json
                val rawUpdated = if (j.has("updated_at") && !j.isNull("updated_at")) j.optString("updated_at", "").trim() else ""
                val updatedMs = j.optLong("updated_at_ms", 0L).takeIf { it > 0L } ?: parseIsoMillis(rawUpdated)
                val exists = j.optBoolean("exists", updatedMs > 0L || rawUpdated.isNotBlank())
                val updatedStr = if (updatedMs > 0L) {
                    SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(updatedMs))
                } else rawUpdated
                val size = j.optLong("size_bytes", j.optLong("size", 0L))
                if (exists && updatedMs > 0L && BalgramConfig.isInitialized()) {
                    BalgramConfig.setLastCloudBackupMs(updatedMs)
                    if (size > 0L) BalgramConfig.setLastCloudBackupSize(size)
                }
                BackupMeta(exists, updatedMs, updatedStr, size, resp.httpCode)
            } else {
                BackupMeta(false, 0L, "", 0L, resp.httpCode, resp.error)
            }
            AndroidUtilities.runOnUIThread { onComplete(meta) }
        }
    }

    @JvmStatic
    fun uploadBackup(context: Context, onComplete: (Boolean, String) -> Unit) {
        val appCtx = context.applicationContext
        val token = DonorAuthManager.getToken(appCtx)
        if (!DonorAuthManager.isLinked(appCtx) || token.isEmpty()) {
            onComplete(false, BalgramLocale.tr("Требуется привязка устройства", "Device linking required"))
            return
        }
        executor.execute {
            val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
            val backupJson = buildSanitizedBackupJson(appCtx)
            val payload = JSONObject().apply {
                put("backup", backupJson)
                put("device_id", deviceId)
                put("device_name", BalgramRelayConfig.getDeviceName())
            }
            val resp = BalgramRelayConfig.post(
                "/api/donor/backup/upload",
                payload,
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId),
                timeoutMs = 25_000
            )
            if (resp.ok) {
                val now = System.currentTimeMillis()
                val size = backupJson.toString().toByteArray(Charsets.UTF_8).size.toLong()
                if (BalgramConfig.isInitialized()) {
                    BalgramConfig.setLastCloudBackupMs(now)
                    BalgramConfig.setLastCloudBackupSize(size)
                }
            }
            AndroidUtilities.runOnUIThread {
                if (resp.ok) {
                    onComplete(true, BalgramLocale.tr("Настройки сохранены в облако", "Settings saved to cloud"))
                } else {
                    if (resp.httpCode == 401) DonorAuthManager.unlink(appCtx)
                    onComplete(false, resp.error)
                }
            }
        }
    }

    @JvmStatic
    fun downloadAndRestore(context: Context, onComplete: (Int, String) -> Unit) {
        val appCtx = context.applicationContext
        val token = DonorAuthManager.getToken(appCtx)
        if (!DonorAuthManager.isLinked(appCtx) || token.isEmpty()) {
            onComplete(-1, BalgramLocale.tr("Требуется привязка устройства", "Device linking required"))
            return
        }
        executor.execute {
            val deviceId = DeviceSecureStorage.getOrCreateDeviceId(appCtx)
            val resp = BalgramRelayConfig.get(
                "/api/donor/backup/download",
                bearerToken = token,
                extraHeaders = mapOf("X-Device-Id" to deviceId),
                timeoutMs = 25_000
            )
            if (!resp.ok) {
                AndroidUtilities.runOnUIThread {
                    if (resp.httpCode == 401) DonorAuthManager.unlink(appCtx)
                    onComplete(-1, resp.error)
                }
                return@execute
            }
            val backupStr = resp.json?.optJSONObject("data")?.toString()
                ?: resp.json?.let { if (it.has("data") && !it.isNull("data")) it.optString("data", "") else "" }?.takeIf { it.isNotBlank() }
                ?: resp.json?.optString("backup_json", "")?.takeIf { it.isNotBlank() }
                ?: resp.json?.optJSONObject("backup")?.takeIf { it.has("settings") }?.toString()
                ?: resp.body
            val restored = try {
                val sanitized = stripExcludedFromRestoreJson(backupStr)
                BalgramBackupManager.importSettingsJson(appCtx, sanitized)
            } catch (_: Throwable) {
                -1
            }
            AndroidUtilities.runOnUIThread {
                if (restored >= 0) {
                    PureThemeManager.applyChanges(appCtx, rebuildAll = false)
                    onComplete(
                        restored,
                        BalgramLocale.trFmt("Восстановлено параметров: %d", "Restored settings: %d", restored)
                    )
                } else {
                    onComplete(-1, BalgramLocale.tr("Некорректный формат облачной копии", "Invalid cloud backup format"))
                }
            }
        }
    }

    private fun parseIsoMillis(raw: String): Long {
        if (raw.isBlank()) return 0L
        val patterns = arrayOf("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", "yyyy-MM-dd'T'HH:mm:ss'Z'")
        for (p in patterns) {
            try {
                val sdf = SimpleDateFormat(p, Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(raw)?.time ?: 0L
                if (parsed > 0L) return parsed
            } catch (_: Throwable) {
            }
        }
        return 0L
    }

    @JvmStatic
    fun formatSizeBytes(bytes: Long): String = when {
        bytes <= 0L -> ""
        bytes < 1024L -> "$bytes B"
        bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
    }
}
