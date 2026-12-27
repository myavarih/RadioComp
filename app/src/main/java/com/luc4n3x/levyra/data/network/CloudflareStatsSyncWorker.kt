package com.luc4n3x.levyra.data.network

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit
import timber.log.Timber

class CloudflareStatsSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = CloudflareStatsSync.readSettings(applicationContext)
        if (!settings.enabled || !CloudflareStatsSync.isValidSyncId(settings.syncId)) {
            return Result.success()
        }
        val result = CloudflareStatsSync.syncNow(applicationContext)
        return if (result.ok) {
            Result.success()
        } else if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
            Result.retry()
        } else {
            Result.failure()
        }
    }

    companion object {
        private const val UNIQUE_ONE_OFF_WORK = "levyra_cf_stats_sync_flush"
        private const val UNIQUE_PERIODIC_WORK = "levyra_cf_stats_sync_periodic"
        private const val MAX_RETRY_ATTEMPTS = 4

        fun enqueueFlush(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = OneTimeWorkRequestBuilder<CloudflareStatsSyncWorker>()
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniqueWork(UNIQUE_ONE_OFF_WORK, ExistingWorkPolicy.REPLACE, request)
            }.onFailure { Timber.w(it, "Failed to enqueue CloudflareStatsSyncWorker flush") }
        }

        fun ensurePeriodic(context: Context) {
            runCatching {
                val constraints = Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
                val request = PeriodicWorkRequestBuilder<CloudflareStatsSyncWorker>(15, TimeUnit.MINUTES)
                    .setConstraints(constraints)
                    .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                    .build()
                WorkManager.getInstance(context.applicationContext)
                    .enqueueUniquePeriodicWork(UNIQUE_PERIODIC_WORK, ExistingPeriodicWorkPolicy.KEEP, request)
            }.onFailure { Timber.w(it, "Failed to schedule periodic CloudflareStatsSyncWorker") }
        }
    }
}
