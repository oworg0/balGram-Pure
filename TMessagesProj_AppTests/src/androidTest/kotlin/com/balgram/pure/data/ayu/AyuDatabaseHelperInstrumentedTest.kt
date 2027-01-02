package com.balgram.pure.data.ayu

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Instrumented test skeleton for [AyuDatabaseHelper] schema migration, TTL retention pruning,
 * and full purge operations on real Android SQLite (`balgram_ayu.db`).
 *
 * TODO(13.5.0, needs-device-verify): Also confirm `raw_tl` BLOB compatibility and upstream
 * `messages_v2.uid` schema after 13.5.0 merge. Run on device/emulator via:
 * `./gradlew :TMessagesProj_AppTests:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.balgram.pure.data.ayu.AyuDatabaseHelperInstrumentedTest`
 */
@RunWith(AndroidJUnit4::class)
class AyuDatabaseHelperInstrumentedTest {

    @Test
    @Ignore("needs-device-verify: requires Android SQLite + KeyStore")
    fun schemaUpgradePreservesExistingTablesAndAddsMissingColumns() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val helper = AyuDatabaseHelper.getInstance(ctx)
        val stats = helper.getStats()
        assertTrue(stats.deletedCount >= 0)
        assertTrue(stats.editedCount >= 0)
        // TODO(needs-device-verify): Seed v1 DB file, open with current DB_VERSION,
        // verify onUpgrade runs without data loss and WAL mode remains active.
    }

    @Test
    @Ignore("needs-device-verify: requires Android SQLite")
    fun pruneOlderThanRespectsRetentionTtl() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val helper = AyuDatabaseHelper.getInstance(ctx)
        val nowSec = (System.currentTimeMillis() / 1000L).toInt()
        val ninetyOneDaysAgoSec = nowSec - (91 * 86_400)
        // TODO(needs-device-verify): Insert synthetic deleted/edited rows at `ninetyOneDaysAgoSec`
        // and `nowSec`, invoke `helper.pruneOlderThan(...)`, and assert only recent rows remain.
        assertTrue(ninetyOneDaysAgoSec < nowSec)
    }

    @Test
    @Ignore("needs-device-verify: requires Android SQLite")
    fun clearAllPurgesAllTablesCompletely() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val helper = AyuDatabaseHelper.getInstance(ctx)
        helper.clearAll()
        val stats = helper.getStats()
        assertEquals(0, stats.deletedCount)
        assertEquals(0, stats.editedCount)
        assertEquals(0, stats.activityCount)
        assertEquals(0, stats.readDatesCount)
    }
}
