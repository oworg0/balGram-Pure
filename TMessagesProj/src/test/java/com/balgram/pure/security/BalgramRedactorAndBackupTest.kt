package com.balgram.pure.security

import com.balgram.pure.about.BalgramBackupManager
import com.balgram.pure.config.BalgramConfig
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for [BalgramRedactor] sanitization and [BalgramBackupManager]
 * secret/legacy key filtering rules.
 */
class BalgramRedactorAndBackupTest {

    @Test
    fun redactsAuthorizationHeadersAndQuerySecrets() {
        val raw = "Authorization: Bearer super_secret_token_12345 url=https://example.com/api?key=AIzaSyA1234567890abcdefghij&ok=1"
        val redacted = BalgramRedactor.redact(raw)
        assertFalse(redacted.contains("super_secret_token_12345"))
        assertFalse(redacted.contains("AIzaSyA1234567890abcdefghij"))
        assertTrue(redacted.contains("[REDACTED]"))
        assertTrue(redacted.contains("&ok=1"))
    }

    @Test
    fun redactsKnownTokenPrefixesAndKeyValueSecrets() {
        val raw = """
            api_key="sk-1234567890abcdef123456"
            groq=gsk_abcdefghijkl123456
            donor=bg_live_9876543210xy
            tgws_cf_worker_secret=my_worker_secret
        """.trimIndent()
        val redacted = BalgramRedactor.redact(raw)
        assertFalse(redacted.contains("sk-1234567890abcdef123456"))
        assertFalse(redacted.contains("gsk_abcdefghijkl123456"))
        assertFalse(redacted.contains("bg_live_9876543210xy"))
        assertFalse(redacted.contains("my_worker_secret"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun redactsPhonesTelegramIdsAndMessageBodies() {
        val raw = """phone="+7 999 123-45-67" user_id=123456789 message="private secret chat""""
        val redacted = BalgramRedactor.redact(raw)
        assertFalse(redacted.contains("999 123-45-67"))
        assertFalse(redacted.contains("123456789"))
        assertFalse(redacted.contains("private secret chat"))
        assertTrue(redacted.contains("[PHONE]"))
        assertTrue(redacted.contains("[ID]"))
        assertTrue(redacted.contains("[MESSAGE_REDACTED]"))
    }

    @Test
    fun crashReportRedactionKeepsHeadersAndStripsSecretsAndStandaloneIds() {
        val report = """
            === balGram Pure Crash ===
            TimestampMs: 1700000000000
            AppVersion: 13.4.6
            Exception: java.lang.IllegalStateException: user 9876543210 token=sk-abcdefghijklmnop1234
            --- Stacktrace ---
            at com.example.Foo(Foo.kt:42) uid=555666777
        """.trimIndent()
        val cleaned = BalgramRedactor.redactCrashReport(report)
        assertTrue(cleaned.contains("TimestampMs: 1700000000000"))
        assertTrue(cleaned.contains("AppVersion: 13.4.6"))
        assertFalse(cleaned.contains("9876543210"))
        assertFalse(cleaned.contains("sk-abcdefghijklmnop1234"))
        assertFalse(cleaned.contains("555666777"))
        assertTrue(cleaned.contains("[ID]"))
        assertTrue(cleaned.contains("[REDACTED]"))
    }

    @Test
    fun backupManagerExcludesSecretAndLegacyPremiumKeys() {
        assertTrue(BalgramBackupManager.shouldExcludeFromExport(BalgramConfig.KEY_AI_API_KEY))
        assertTrue(BalgramBackupManager.shouldExcludeFromExport(BalgramConfig.KEY_STT_GROQ_API_KEY))
        assertTrue(BalgramBackupManager.shouldExcludeFromExport(BalgramConfig.KEY_TGWS_CF_WORKER_SECRET))
        assertFalse(BalgramBackupManager.shouldExcludeFromExport(BalgramConfig.KEY_PURE_THEME_MODE))
        assertFalse(BalgramBackupManager.shouldExcludeFromExport(BalgramConfig.KEY_ANALYTICS_ENABLED))

        assertTrue(BalgramBackupManager.isIgnoredLegacyImportKey("pure_local_premium_enabled"))
        assertTrue(BalgramBackupManager.isIgnoredLegacyImportKey("pure_local_business_hours"))
        assertFalse(BalgramBackupManager.isIgnoredLegacyImportKey(BalgramConfig.KEY_HIDE_ADS))
    }
}
