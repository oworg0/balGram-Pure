package com.balgram.pure.relay

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed encrypted key-value store for sensitive device-bound tokens
 * (`admin_device_token`, `donor_user_token`, `device_id`) and migrated API secrets
 * (`ai_api_key`, `stt_groq_api_key`, `tgws_cf_worker_secret`, per-profile AI keys).
 *
 * Stored under `context.noBackupFilesDir` so Android Auto Backup never uploads it,
 * and completely separate from `BalgramConfig` SharedPreferences so local/cloud backups
 * never touch it.
 *
 * TODO(needs-device-verify): Test AndroidKeyStore persistence and legacy migration on API 23-36.
 */
object DeviceSecureStorage {

    private const val KEY_ALIAS = "balgram_pure_device_secure_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val CIPHER_TRANSFORM = "AES/GCM/NoPadding"
    private const val STORE_FILE_NAME = "balgram_device_vault.bin"
    private const val GCM_TAG_BITS = 128

    private const val FIELD_DEVICE_ID = "device_id"
    private const val FIELD_DONOR_TOKEN = "donor_user_token"
    private const val FIELD_DONOR_USER_ID = "donor_user_id"
    private const val FIELD_ADMIN_TOKEN = "admin_device_token"
    private const val FIELD_ADMIN_USER_ID = "admin_user_id"
    private const val FIELD_ADMIN_SERVER_VERIFIED = "admin_server_verified"
    private const val FIELD_ADMIN_VERIFIED_AT_MS = "admin_verified_at_ms"
    private const val FIELD_SECRETS = "secrets"

    const val SECRET_AI_API_KEY = "ai_api_key"
    const val SECRET_STT_GROQ_API_KEY = "stt_groq_api_key"
    const val SECRET_TGWS_CF_WORKER_SECRET = "tgws_cf_worker_secret"
    const val SECRET_AI_SERVICE_KEY_PREFIX = "ai_service_key:"

    private val lock = Any()

    @Volatile
    private var cached: JSONObject? = null

    private fun storeFile(context: Context): File {
        val dir = context.applicationContext.noBackupFilesDir ?: context.applicationContext.filesDir
        return File(dir, STORE_FILE_NAME)
    }

    private fun getOrCreateKey(): SecretKey? {
        return try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return null
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getKey(KEY_ALIAS, null)
            if (existing is SecretKey) return existing
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            generator.generateKey()
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadLocked(context: Context): JSONObject {
        cached?.let { return it }
        val file = storeFile(context)
        val obj = try {
            if (!file.exists()) {
                JSONObject()
            } else {
                val raw = file.readText(Charsets.UTF_8).trim()
                if (raw.isEmpty()) {
                    JSONObject()
                } else {
                    val key = getOrCreateKey()
                    if (key != null && raw.contains(':')) {
                        val parts = raw.split(':', limit = 2)
                        val iv = Base64.decode(parts[0], Base64.NO_WRAP)
                        val ct = Base64.decode(parts[1], Base64.NO_WRAP)
                        val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                        JSONObject(String(cipher.doFinal(ct), Charsets.UTF_8))
                    } else if (raw.startsWith("{")) {
                        // Legacy plaintext vault migration path: will re-encrypt on next persistLocked.
                        JSONObject(raw)
                    } else {
                        JSONObject()
                    }
                }
            }
        } catch (_: Throwable) {
            JSONObject()
        }
        cached = obj
        return obj
    }

    /**
     * Persists vault atomically encrypted with AndroidKeyStore AES-256-GCM.
     * Refuses to write plaintext secrets to disk on API 23+ if KeyStore is unavailable.
     */
    private fun persistLocked(context: Context, obj: JSONObject): Boolean {
        cached = obj
        return try {
            val key = getOrCreateKey() ?: return false
            val plaintext = obj.toString().toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
            val ct = Base64.encodeToString(cipher.doFinal(plaintext), Base64.NO_WRAP)
            val serialized = "$iv:$ct"

            val file = storeFile(context)
            val parent = file.parentFile
            if (parent != null && !parent.exists()) {
                parent.mkdirs()
            }
            val tmpFile = File(parent ?: file.absoluteFile.parentFile, "$STORE_FILE_NAME.tmp")
            tmpFile.writeText(serialized, Charsets.UTF_8)
            if (file.exists()) {
                file.delete()
            }
            if (!tmpFile.renameTo(file)) {
                tmpFile.copyTo(file, overwrite = true)
                tmpFile.delete()
            }
            true
        } catch (_: Throwable) {
            false
        }
    }

    private fun getOrCreateSecretsObject(root: JSONObject): JSONObject {
        return root.optJSONObject(FIELD_SECRETS) ?: JSONObject().also { root.put(FIELD_SECRETS, it) }
    }

    @JvmStatic
    fun getSecret(context: Context, key: String): String = synchronized(lock) {
        if (key.isBlank()) return ""
        val secrets = loadLocked(context).optJSONObject(FIELD_SECRETS) ?: return ""
        secrets.optString(key, "").trim()
    }

    @JvmStatic
    fun hasSecret(context: Context, key: String): Boolean = synchronized(lock) {
        if (key.isBlank()) return false
        val secrets = loadLocked(context).optJSONObject(FIELD_SECRETS) ?: return false
        secrets.optString(key, "").trim().isNotEmpty()
    }

    @JvmStatic
    fun putSecret(context: Context, key: String, value: String): Boolean = synchronized(lock) {
        if (key.isBlank()) return false
        val obj = loadLocked(context)
        val secrets = getOrCreateSecretsObject(obj)
        val clean = value.trim()
        if (clean.isEmpty()) {
            secrets.remove(key)
        } else {
            secrets.put(key, clean)
        }
        persistLocked(context, obj)
    }

    @JvmStatic
    fun removeSecret(context: Context, key: String): Boolean = synchronized(lock) {
        if (key.isBlank()) return false
        val obj = loadLocked(context)
        val secrets = obj.optJSONObject(FIELD_SECRETS) ?: return true
        if (!secrets.has(key)) return true
        secrets.remove(key)
        persistLocked(context, obj)
    }

    @JvmStatic
    fun getSecretKeysWithPrefix(context: Context, prefix: String): Set<String> = synchronized(lock) {
        val secrets = loadLocked(context).optJSONObject(FIELD_SECRETS) ?: return emptySet()
        val out = HashSet<String>()
        val keys = secrets.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (k.startsWith(prefix)) {
                out.add(k)
            }
        }
        out
    }

    @JvmStatic
    fun getOrCreateDeviceId(context: Context): String = synchronized(lock) {
        val obj = loadLocked(context)
        val existing = obj.optString(FIELD_DEVICE_ID, "").trim()
        if (existing.isNotEmpty()) return existing
        val fresh = UUID.randomUUID().toString()
        obj.put(FIELD_DEVICE_ID, fresh)
        persistLocked(context, obj)
        fresh
    }

    @JvmStatic
    fun getDonorToken(context: Context): String = synchronized(lock) {
        loadLocked(context).optString(FIELD_DONOR_TOKEN, "").trim()
    }

    @JvmStatic
    fun getDonorUserId(context: Context): Long = synchronized(lock) {
        loadLocked(context).optLong(FIELD_DONOR_USER_ID, 0L)
    }

    @JvmStatic
    fun saveDonorAuth(context: Context, token: String, userId: Long) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.put(FIELD_DONOR_TOKEN, token.trim())
        obj.put(FIELD_DONOR_USER_ID, userId)
        persistLocked(context, obj)
    }

    @JvmStatic
    fun clearDonorAuth(context: Context) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.remove(FIELD_DONOR_TOKEN)
        obj.remove(FIELD_DONOR_USER_ID)
        persistLocked(context, obj)
    }

    @JvmStatic
    fun getAdminToken(context: Context): String = synchronized(lock) {
        loadLocked(context).optString(FIELD_ADMIN_TOKEN, "").trim()
    }

    @JvmStatic
    fun getAdminUserId(context: Context): Long = synchronized(lock) {
        loadLocked(context).optLong(FIELD_ADMIN_USER_ID, 0L)
    }

    @JvmStatic
    fun isAdminServerVerified(context: Context): Boolean = synchronized(lock) {
        loadLocked(context).optBoolean(FIELD_ADMIN_SERVER_VERIFIED, false)
    }

    @JvmStatic
    fun getAdminVerifiedAtMs(context: Context): Long = synchronized(lock) {
        loadLocked(context).optLong(FIELD_ADMIN_VERIFIED_AT_MS, 0L)
    }

    @JvmStatic
    @JvmOverloads
    fun saveAdminAuth(
        context: Context,
        token: String,
        userId: Long,
        serverVerified: Boolean = true
    ) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.put(FIELD_ADMIN_TOKEN, token.trim())
        obj.put(FIELD_ADMIN_USER_ID, userId)
        obj.put(FIELD_ADMIN_SERVER_VERIFIED, serverVerified)
        obj.put(FIELD_ADMIN_VERIFIED_AT_MS, if (serverVerified) System.currentTimeMillis() else 0L)
        persistLocked(context, obj)
    }

    @JvmStatic
    fun setAdminServerVerified(context: Context, verified: Boolean) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.put(FIELD_ADMIN_SERVER_VERIFIED, verified)
        obj.put(FIELD_ADMIN_VERIFIED_AT_MS, if (verified) System.currentTimeMillis() else 0L)
        persistLocked(context, obj)
    }

    @JvmStatic
    fun clearAdminAuth(context: Context) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.remove(FIELD_ADMIN_TOKEN)
        obj.remove(FIELD_ADMIN_USER_ID)
        obj.remove(FIELD_ADMIN_SERVER_VERIFIED)
        obj.remove(FIELD_ADMIN_VERIFIED_AT_MS)
        persistLocked(context, obj)
    }
}
