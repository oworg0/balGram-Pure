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
 * (`admin_device_token`, `donor_user_token`, `device_id`).
 *
 * Stored under `context.noBackupFilesDir` so Android Auto Backup never uploads it,
 * and completely separate from `BalgramConfig` SharedPreferences so local/cloud backups
 * never touch it.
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

    private fun persistLocked(context: Context, obj: JSONObject) {
        cached = obj
        try {
            val file = storeFile(context)
            val plaintext = obj.toString().toByteArray(Charsets.UTF_8)
            val key = getOrCreateKey()
            val serialized = if (key != null) {
                val cipher = Cipher.getInstance(CIPHER_TRANSFORM)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = Base64.encodeToString(cipher.iv, Base64.NO_WRAP)
                val ct = Base64.encodeToString(cipher.doFinal(plaintext), Base64.NO_WRAP)
                "$iv:$ct"
            } else {
                String(plaintext, Charsets.UTF_8)
            }
            file.writeText(serialized, Charsets.UTF_8)
        } catch (_: Throwable) {
        }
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
    fun saveAdminAuth(context: Context, token: String, userId: Long) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.put(FIELD_ADMIN_TOKEN, token.trim())
        obj.put(FIELD_ADMIN_USER_ID, userId)
        persistLocked(context, obj)
    }

    @JvmStatic
    fun clearAdminAuth(context: Context) = synchronized(lock) {
        val obj = loadLocked(context)
        obj.remove(FIELD_ADMIN_TOKEN)
        obj.remove(FIELD_ADMIN_USER_ID)
        persistLocked(context, obj)
    }
}
