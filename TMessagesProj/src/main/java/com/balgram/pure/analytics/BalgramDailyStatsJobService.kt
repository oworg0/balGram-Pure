package com.balgram.pure.analytics

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.Build

/**
 * Daily background JobService that delivers anonymized balGram Pure telemetry once per day
 * when the device has network connectivity. Works without WorkManager dependency (API 23+).
 */
class BalgramDailyStatsJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        val appCtx = applicationContext
        if (!BalgramAnalyticsManager.shouldAttemptBackgroundSend(appCtx)) {
            return false
        }
        BalgramAnalyticsManager.sendDailyStatsIfDue(appCtx, BalgramAnalyticsManager.SOURCE_AUTO_JOB) { result ->
            try {
                // Request JobScheduler reschedule/backoff if the outbound POST failed.
                jobFinished(params, !result.success)
            } catch (_: Throwable) {
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        // Retry later if the OS stopped the job before completion.
        return true
    }

    companion object {
        private const val JOB_ID = 0x42475354 // "BGST"
        private const val PERIOD_MS = 24L * 60L * 60L * 1000L
        private const val FLEX_MS = 60L * 60L * 1000L
        private const val BACKOFF_MS = 15L * 60L * 1000L

        @JvmStatic
        fun schedule(context: Context) {
            try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                val component = ComponentName(context, BalgramDailyStatsJobService::class.java)
                val existing = try {
                    scheduler.getPendingJob(JOB_ID)
                } catch (_: Throwable) {
                    null
                }
                if (existing != null) return

                val builder = JobInfo.Builder(JOB_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setBackoffCriteria(BACKOFF_MS, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                    .setPersisted(false)

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    builder.setPeriodic(PERIOD_MS, FLEX_MS)
                } else {
                    builder.setPeriodic(PERIOD_MS)
                }
                scheduler.schedule(builder.build())
            } catch (_: Throwable) {
            }
        }

        @JvmStatic
        fun cancel(context: Context) {
            try {
                val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
                scheduler.cancel(JOB_ID)
            } catch (_: Throwable) {
            }
        }
    }
}
