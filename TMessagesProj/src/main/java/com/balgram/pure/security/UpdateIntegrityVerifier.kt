package com.balgram.pure.security

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.net.URL
import java.security.MessageDigest
import java.util.Locale

/**
 * Integrity verification hooks for downloaded update APKs.
 *
 * No release signing keys, keystores, or credentials are stored in this repository.
 * Set [EXPECTED_SIGNING_CERT_SHA256] via release build pipeline once official
 * certificate fingerprints are pinned.
 *
 * TODO(needs-device-verify): Verify PackageManager archive signing cert retrieval
 * across API 23-36 and wire into in-app APK installer if one is added.
 */
object UpdateIntegrityVerifier {

    /**
     * Lowercase hex SHA-256 fingerprints of official release signing certificates.
     * Empty by default (no release signing key material committed to repo).
     * When empty, [verifyApkSigningCertificate] falls back to matching the currently
     * installed app's own signing certificate fingerprint.
     */
    val EXPECTED_SIGNING_CERT_SHA256: Set<String> = emptySet()

    private val TRUSTED_UPDATE_HOSTS = setOf(
        "github.com",
        "api.github.com",
        "objects.githubusercontent.com",
        "release-assets.githubusercontent.com"
    )

    private val SHA256_HEX_REGEX = Regex("^[0-9a-f]{64}$")
    private val SHA256_LINE_REGEX = Regex(
        pattern = """(?im)(?:sha-?256\s*[:=]\s*|^\s*)([0-9a-f]{64})(?:\s+\*?\S*\.apk|\s*$)"""
    )

    enum class Status {
        VERIFIED,
        SKIPPED_NO_PIN,
        HASH_MISMATCH,
        CERT_MISMATCH,
        ERROR
    }

    data class VerificationResult(
        val ok: Boolean,
        val status: Status,
        val actualHash: String = "",
        val expectedHash: String = "",
        val detail: String = ""
    )

    @JvmStatic
    fun isTrustedUpdateUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        return try {
            val u = URL(rawUrl.trim())
            if (!u.protocol.equals("https", ignoreCase = true)) return false
            val host = u.host.lowercase(Locale.ROOT)
            TRUSTED_UPDATE_HOSTS.any { host == it }
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun normalizeSha256(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val cleaned = raw.trim().lowercase(Locale.ROOT)
            .removePrefix("sha256:")
            .replace(":", "")
            .replace(" ", "")
        return if (SHA256_HEX_REGEX.matches(cleaned)) cleaned else ""
    }

    @JvmStatic
    fun parseSha256FromReleaseNotes(notes: String?, apkFileName: String? = null): String {
        if (notes.isNullOrBlank()) return ""
        if (!apkFileName.isNullOrBlank()) {
            val lowerName = apkFileName.lowercase(Locale.ROOT)
            for (line in notes.lineSequence()) {
                if (line.lowercase(Locale.ROOT).contains(lowerName)) {
                    val m = SHA256_LINE_REGEX.find(line)
                    if (m != null) {
                        val candidate = normalizeSha256(m.groupValues[1])
                        if (candidate.isNotEmpty()) return candidate
                    }
                }
            }
        }
        val match = SHA256_LINE_REGEX.find(notes) ?: return ""
        return normalizeSha256(match.groupValues[1])
    }

    @JvmStatic
    fun computeFileSha256(file: File): String {
        if (!file.exists() || !file.isFile) return ""
        return try {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(32 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    md.update(buf, 0, n)
                }
            }
            bytesToHex(md.digest())
        } catch (_: Throwable) {
            ""
        }
    }

    @JvmStatic
    fun verifyDownloadedApkHash(apkFile: File, expectedSha256: String?): VerificationResult {
        val expected = normalizeSha256(expectedSha256)
        if (expected.isEmpty()) {
            return VerificationResult(
                ok = true,
                status = Status.SKIPPED_NO_PIN,
                detail = "no_expected_sha256"
            )
        }
        val actual = computeFileSha256(apkFile)
        if (actual.isEmpty()) {
            return VerificationResult(false, Status.ERROR, expectedHash = expected, detail = "hash_compute_failed")
        }
        val match = MessageDigest.isEqual(
            actual.toByteArray(Charsets.US_ASCII),
            expected.toByteArray(Charsets.US_ASCII)
        )
        return if (match) {
            VerificationResult(true, Status.VERIFIED, actualHash = actual, expectedHash = expected)
        } else {
            VerificationResult(false, Status.HASH_MISMATCH, actualHash = actual, expectedHash = expected, detail = "sha256_mismatch")
        }
    }

    @JvmStatic
    @JvmOverloads
    fun verifyApkSigningCertificate(
        context: Context,
        apkFile: File,
        expectedCertSha256s: Set<String> = EXPECTED_SIGNING_CERT_SHA256
    ): VerificationResult {
        if (!apkFile.exists() || !apkFile.isFile) {
            return VerificationResult(false, Status.ERROR, detail = "apk_missing")
        }
        val archiveCerts = getArchiveSigningCertSha256(context, apkFile)
        if (archiveCerts.isEmpty()) {
            return VerificationResult(false, Status.ERROR, detail = "archive_cert_unreadable")
        }
        val pins = if (expectedCertSha256s.isNotEmpty()) {
            expectedCertSha256s.mapNotNull { normalizeSha256(it).takeIf(String::isNotEmpty) }.toSet()
        } else {
            // Fall back to pinning against the currently installed build's own signing cert.
            getInstalledSigningCertSha256(context)
        }
        if (pins.isEmpty()) {
            return VerificationResult(
                ok = true,
                status = Status.SKIPPED_NO_PIN,
                actualHash = archiveCerts.first(),
                detail = "no_pinned_cert"
            )
        }
        val matched = archiveCerts.any { cert ->
            pins.any { pin ->
                MessageDigest.isEqual(
                    cert.toByteArray(Charsets.US_ASCII),
                    pin.toByteArray(Charsets.US_ASCII)
                )
            }
        }
        return if (matched) {
            VerificationResult(true, Status.VERIFIED, actualHash = archiveCerts.first())
        } else {
            VerificationResult(
                false,
                Status.CERT_MISMATCH,
                actualHash = archiveCerts.first(),
                expectedHash = pins.first(),
                detail = "signing_cert_mismatch"
            )
        }
    }

    /**
     * Runs both SHA-256 hash verification (when provided) and signing-certificate matching.
     */
    @JvmStatic
    fun verifyDownloadedApk(
        context: Context,
        apkFile: File,
        expectedSha256: String?,
        expectedCertSha256s: Set<String> = EXPECTED_SIGNING_CERT_SHA256
    ): VerificationResult {
        val hashRes = verifyDownloadedApkHash(apkFile, expectedSha256)
        if (!hashRes.ok) return hashRes
        val certRes = verifyApkSigningCertificate(context, apkFile, expectedCertSha256s)
        if (!certRes.ok) return certRes
        return if (hashRes.status == Status.VERIFIED || certRes.status == Status.VERIFIED) {
            VerificationResult(
                ok = true,
                status = Status.VERIFIED,
                actualHash = hashRes.actualHash.ifEmpty { certRes.actualHash },
                expectedHash = hashRes.expectedHash.ifEmpty { certRes.expectedHash }
            )
        } else {
            certRes
        }
    }

    @Suppress("DEPRECATION")
    private fun getInstalledSigningCertSha256(context: Context): Set<String> {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = pm.getPackageInfo(context.packageName, flags) ?: return emptySet()
            extractCertHashes(info)
        } catch (_: Throwable) {
            emptySet()
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchiveSigningCertSha256(context: Context, apkFile: File): Set<String> {
        return try {
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = pm.getPackageArchiveInfo(apkFile.absolutePath, flags) ?: return emptySet()
            extractCertHashes(info)
        } catch (_: Throwable) {
            emptySet()
        }
    }

    @Suppress("DEPRECATION")
    private fun extractCertHashes(info: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val si = info.signingInfo ?: return emptySet()
            if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        } else {
            info.signatures
        } ?: return emptySet()

        val md = MessageDigest.getInstance("SHA-256")
        val out = HashSet<String>(sigs.size)
        for (sig in sigs) {
            if (sig == null) continue
            md.reset()
            out.add(bytesToHex(md.digest(sig.toByteArray())))
        }
        return out
    }

    private fun bytesToHex(bytes: ByteArray): String {
        val alphabet = "0123456789abcdef"
        val hex = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            hex[i * 2] = alphabet[v ushr 4]
            hex[i * 2 + 1] = alphabet[v and 0x0F]
        }
        return String(hex)
    }
}
