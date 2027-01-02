package com.balgram.pure.security

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.URL
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Locale

/**
 * Validates transport scheme, payload size, schema bounds, and optional ECDSA P-256
 * signatures for remote config feeds (`badges.json` and `scambase.json`).
 *
 * No signing keys or private secrets are embedded in the repository. When a pinned
 * Base64-encoded SPKI public key is configured (e.g. injected at release build time),
 * verification fails closed on missing or invalid signatures.
 *
 * TODO(needs-device-verify): Populate release SPKI public keys via build config once
 * relay / release pipeline signs `badges.json` and `scambase.json`.
 */
object RemoteManifestVerifier {

    const val HEADER_SIGNATURE = "X-Balgram-Signature"
    const val HEADER_KEY_ID = "X-Balgram-Key-Id"

    /** Optional Base64 X.509/SPKI EC P-256 public key for `badges.json` (empty = unpinned). */
    const val BADGES_SIGNING_PUBKEY_SPKI_B64 = ""

    /** Optional Base64 X.509/SPKI EC P-256 public key for `scambase.json` (empty = unpinned). */
    const val SCAMBASE_SIGNING_PUBKEY_SPKI_B64 = ""

    const val BADGES_MAX_BYTES = 2 * 1024 * 1024
    const val BADGES_MAX_ENTRIES = 10_000

    const val SCAMBASE_MAX_BYTES = 10 * 1024 * 1024
    const val SCAMBASE_MAX_ENTRIES = 250_000
    const val SCAMBASE_MAX_REASON_CHARS = 500

    private val ALLOWED_BADGE_TYPES = setOf(
        "developer", "supporter", "official", "gold", "diamond", "emerald"
    )
    private val HEX_HASH_REGEX = Regex("^[0-9a-f]{16,64}$")
    private val NUMERIC_ID_REGEX = Regex("^-?\\d{1,20}$")

    enum class SignatureStatus {
        VERIFIED,
        UNPINNED_KEY,
        MISSING_SIGNATURE,
        INVALID_SIGNATURE,
        ERROR
    }

    data class ValidationResult(
        val valid: Boolean,
        val signatureStatus: SignatureStatus = SignatureStatus.UNPINNED_KEY,
        val error: String = ""
    )

    @JvmStatic
    fun isHttpsUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val u = URL(rawUrl.trim())
            u.protocol.equals("https", ignoreCase = true) && !u.host.isNullOrBlank()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Verifies detached SHA256withECDSA signature over raw payload bytes.
     * - If [pinnedPublicKeySpkiB64] is blank, returns [SignatureStatus.UNPINNED_KEY]
     *   (never falsely reports verified).
     * - If a key IS pinned, returns [SignatureStatus.VERIFIED] only when the signature
     *   is present and cryptographically valid.
     */
    @JvmStatic
    fun verifyDetachedSignature(
        payloadBytes: ByteArray,
        signatureHeaderB64: String?,
        pinnedPublicKeySpkiB64: String
    ): SignatureStatus {
        val pubB64 = pinnedPublicKeySpkiB64.trim()
        if (pubB64.isEmpty()) {
            return SignatureStatus.UNPINNED_KEY
        }
        val sigB64 = signatureHeaderB64?.trim().orEmpty()
        if (sigB64.isEmpty()) {
            return SignatureStatus.MISSING_SIGNATURE
        }
        return try {
            val keyBytes = Base64.decode(pubB64, Base64.DEFAULT)
            val sigBytes = Base64.decode(sigB64, Base64.DEFAULT)
            val pubKey = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(keyBytes))
            val verifier = Signature.getInstance("SHA256withECDSA")
            verifier.initVerify(pubKey)
            verifier.update(payloadBytes)
            if (verifier.verify(sigBytes)) {
                SignatureStatus.VERIFIED
            } else {
                SignatureStatus.INVALID_SIGNATURE
            }
        } catch (_: Throwable) {
            SignatureStatus.ERROR
        }
    }

    @JvmStatic
    fun isSignatureAcceptable(status: SignatureStatus): Boolean =
        status == SignatureStatus.VERIFIED || status == SignatureStatus.UNPINNED_KEY

    /**
     * Validates `badges.json` size, optional signature, and v1/v2 schema bounds.
     */
    @JvmStatic
    @JvmOverloads
    fun validateBadgesPayload(
        rawContent: String,
        signatureHeaderB64: String? = null,
        pinnedPublicKeySpkiB64: String = BADGES_SIGNING_PUBKEY_SPKI_B64,
        maxBytes: Int = BADGES_MAX_BYTES,
        maxEntries: Int = BADGES_MAX_ENTRIES
    ): ValidationResult {
        val rawBytes = rawContent.toByteArray(Charsets.UTF_8)
        if (rawBytes.isEmpty()) {
            return ValidationResult(false, error = "empty_payload")
        }
        if (rawBytes.size > maxBytes) {
            return ValidationResult(false, error = "payload_too_large")
        }
        val sigStatus = verifyDetachedSignature(rawBytes, signatureHeaderB64, pinnedPublicKeySpkiB64)
        if (!isSignatureAcceptable(sigStatus)) {
            return ValidationResult(false, sigStatus, error = "signature_${sigStatus.name.lowercase(Locale.ROOT)}")
        }

        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        if (!trimmed.startsWith("{") && !trimmed.startsWith("[")) {
            return ValidationResult(false, sigStatus, error = "invalid_json_root")
        }

        return try {
            val root = JSONTokener(trimmed).nextValue()
            var entryCount = 0
            when (root) {
                is JSONArray -> {
                    entryCount = root.length()
                    if (entryCount > maxEntries) {
                        return ValidationResult(false, sigStatus, error = "too_many_entries")
                    }
                    for (i in 0 until entryCount) {
                        val obj = root.optJSONObject(i) ?: return ValidationResult(false, sigStatus, error = "invalid_entry")
                        if (!isValidBadgeObject(obj, allowMissingId = false)) {
                            return ValidationResult(false, sigStatus, error = "invalid_badge_schema")
                        }
                    }
                }
                is JSONObject -> {
                    val arr = root.optJSONArray("badges") ?: root.optJSONArray("entries")
                    if (arr != null) {
                        entryCount = arr.length()
                        if (entryCount > maxEntries) {
                            return ValidationResult(false, sigStatus, error = "too_many_entries")
                        }
                        for (i in 0 until entryCount) {
                            val obj = arr.optJSONObject(i) ?: return ValidationResult(false, sigStatus, error = "invalid_entry")
                            if (!isValidBadgeObject(obj, allowMissingId = false)) {
                                return ValidationResult(false, sigStatus, error = "invalid_badge_schema")
                            }
                        }
                    } else {
                        val keys = root.keys()
                        while (keys.hasNext()) {
                            val k = keys.next().trim()
                            if (k == "version" || k == "schema" || k == "updated_at" || k == "signature" || k == "sig") {
                                continue
                            }
                            if (!NUMERIC_ID_REGEX.matches(k) && !HEX_HASH_REGEX.matches(k.lowercase(Locale.ROOT))) {
                                return ValidationResult(false, sigStatus, error = "invalid_badge_key")
                            }
                            entryCount++
                            if (entryCount > maxEntries) {
                                return ValidationResult(false, sigStatus, error = "too_many_entries")
                            }
                            val v = root.opt(k)
                            val ok = when (v) {
                                is String -> ALLOWED_BADGE_TYPES.contains(v.trim().lowercase(Locale.ROOT))
                                is JSONObject -> isValidBadgeObject(v, allowMissingId = true)
                                else -> false
                            }
                            if (!ok) {
                                return ValidationResult(false, sigStatus, error = "invalid_badge_value")
                            }
                        }
                    }
                }
                else -> return ValidationResult(false, sigStatus, error = "invalid_json_type")
            }
            ValidationResult(true, sigStatus)
        } catch (_: Throwable) {
            ValidationResult(false, sigStatus, error = "json_parse_error")
        }
    }

    private fun isValidBadgeObject(obj: JSONObject, allowMissingId: Boolean): Boolean {
        val typeStr = obj.optString("type", obj.optString("badge", "")).trim().lowercase(Locale.ROOT)
        if (!ALLOWED_BADGE_TYPES.contains(typeStr)) return false
        if (obj.has("particle")) {
            val p = obj.optInt("particle", -1)
            if (p !in 0..6) return false
        }
        val disp = obj.optString("display_name", "")
        val hofName = obj.optString("hof_name", "")
        val since = obj.optString("since", "")
        if (disp.length > 80 || hofName.length > 80 || since.length > 32) return false
        if (!allowMissingId) {
            val hasNum = obj.optLong("id", obj.optLong("user_id", obj.optLong("peer_id", 0L))) != 0L
            val rawHash = obj.optString("user_hash", obj.optString("hash", obj.optString("id", "")))
                .trim().lowercase(Locale.ROOT)
            if (!hasNum && !HEX_HASH_REGEX.matches(rawHash)) return false
        }
        return true
    }

    /**
     * Validates `scambase.json` (or line-based scam ID list) size, optional signature, and schema bounds.
     */
    @JvmStatic
    @JvmOverloads
    fun validateScambasePayload(
        rawContent: String,
        signatureHeaderB64: String? = null,
        pinnedPublicKeySpkiB64: String = SCAMBASE_SIGNING_PUBKEY_SPKI_B64,
        maxBytes: Int = SCAMBASE_MAX_BYTES,
        maxEntries: Int = SCAMBASE_MAX_ENTRIES
    ): ValidationResult {
        val rawBytes = rawContent.toByteArray(Charsets.UTF_8)
        if (rawBytes.isEmpty()) {
            return ValidationResult(false, error = "empty_payload")
        }
        if (rawBytes.size > maxBytes) {
            return ValidationResult(false, error = "payload_too_large")
        }
        val sigStatus = verifyDetachedSignature(rawBytes, signatureHeaderB64, pinnedPublicKeySpkiB64)
        if (!isSignatureAcceptable(sigStatus)) {
            return ValidationResult(false, sigStatus, error = "signature_${sigStatus.name.lowercase(Locale.ROOT)}")
        }

        val trimmed = rawContent.removePrefix("\uFEFF").trim()
        if (trimmed.isEmpty()) {
            return ValidationResult(false, sigStatus, error = "empty_payload")
        }
        if (trimmed.startsWith("<")) {
            // Reject HTML error / captive-portal pages.
            return ValidationResult(false, sigStatus, error = "unexpected_html")
        }

        if (trimmed.startsWith("[") || trimmed.startsWith("{")) {
            return try {
                val root = JSONTokener(trimmed).nextValue()
                val validCount = when (root) {
                    is JSONArray -> {
                        if (root.length() > maxEntries) {
                            return ValidationResult(false, sigStatus, error = "too_many_entries")
                        }
                        root.length()
                    }
                    is JSONObject -> {
                        val wrapperKeys = arrayOf("users", "ids", "entries", "data", "scammers", "list", "items")
                        var total = 0
                        var foundWrapper = false
                        for (k in wrapperKeys) {
                            val arr = root.optJSONArray(k) ?: continue
                            foundWrapper = true
                            total += arr.length()
                            if (total > maxEntries) {
                                return ValidationResult(false, sigStatus, error = "too_many_entries")
                            }
                        }
                        if (!foundWrapper) {
                            var mapCount = 0
                            val keys = root.keys()
                            while (keys.hasNext()) {
                                val k = keys.next().trim()
                                if (k == "version" || k == "schema" || k == "updated_at" || k == "signature" || k == "sig") {
                                    continue
                                }
                                if (k.toLongOrNull()?.let { it > 0L } != true) continue
                                mapCount++
                                if (mapCount > maxEntries) {
                                    return ValidationResult(false, sigStatus, error = "too_many_entries")
                                }
                            }
                            total = mapCount
                        }
                        total
                    }
                    else -> return ValidationResult(false, sigStatus, error = "invalid_json_root")
                }
                if (validCount <= 0) {
                    ValidationResult(false, sigStatus, error = "no_valid_entries")
                } else {
                    ValidationResult(true, sigStatus)
                }
            } catch (_: Throwable) {
                ValidationResult(false, sigStatus, error = "json_parse_error")
            }
        }

        // Line-based format: check line count cap.
        var lines = 0
        for (line in trimmed.lineSequence()) {
            val l = line.trim()
            if (l.isEmpty() || l.startsWith("#") || l.startsWith("//")) continue
            lines++
            if (lines > maxEntries) {
                return ValidationResult(false, sigStatus, error = "too_many_entries")
            }
        }
        return if (lines > 0) {
            ValidationResult(true, sigStatus)
        } else {
            ValidationResult(false, sigStatus, error = "no_valid_entries")
        }
    }
}
