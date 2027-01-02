package com.balgram.pure.about

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.balgram.pure.config.BalgramConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test skeleton for balGram Pure backup/restore and secret stripping.
 *
 * TODO(needs-device-verify): Run on an Android device / emulator via:
 * `./gradlew :TMessagesProj_AppTests:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.balgram.pure.about.BalgramBackupRestoreInstrumentedTest`
 */
@RunWith(AndroidJUnit4::class)
class BalgramBackupRestoreInstrumentedTest {

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        BalgramConfig.init(ctx)
    }

    @Test
    @Ignore("needs-device-verify: requires Android SharedPreferences + KeyStore")
    fun exportExcludesSecretsAndPreservesNonSecretSettings() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        BalgramConfig.setAiApiKey("sk-test-secret-should-not-export")
        BalgramConfig.setSttGroqApiKey("gsk_test_secret_should_not_export")
        BalgramConfig.setTgWsCfWorkerSecret("cf_secret_should_not_export")
        BalgramConfig.setAnalyticsEnabled(false)

        val json = BalgramBackupManager.buildConfigJson(ctx)
        val settings = json.getJSONObject("settings")
        assertFalse(settings.has(BalgramConfig.KEY_AI_API_KEY))
        assertFalse(settings.has(BalgramConfig.KEY_STT_GROQ_API_KEY))
        assertFalse(settings.has(BalgramConfig.KEY_TGWS_CF_WORKER_SECRET))
        assertTrue(settings.has(BalgramConfig.KEY_ANALYTICS_ENABLED))
        assertFalse(settings.getBoolean(BalgramConfig.KEY_ANALYTICS_ENABLED))
    }

    @Test
    @Ignore("needs-device-verify: requires Android SharedPreferences + FileProvider")
    fun importRestoresTypedSettingsAndIgnoresLegacyPremiumKeys() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val raw = """
            {
              "schema_version": 1,
              "types": {
                "pure_analytics_enabled": "bool",
                "ayu_retention_days": "int",
                "pure_local_premium_enabled": "bool"
              },
              "settings": {
                "pure_analytics_enabled": false,
                "ayu_retention_days": 30,
                "pure_local_premium_enabled": true
              }
            }
        """.trimIndent()
        val restored = BalgramBackupManager.importSettingsJson(ctx, raw)
        assertEquals(2, restored)
        assertFalse(BalgramConfig.isAnalyticsEnabled())
        assertEquals(30, BalgramConfig.getAyuRetentionDays())
    }
}
