package com.polaraicoach.data.sync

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
import androidx.work.workDataOf
import com.polaraicoach.PolarCoachApp
import com.polaraicoach.domain.source.SyncTrigger
import com.polaraicoach.domain.source.TypeSyncOutcome
import java.util.concurrent.TimeUnit

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as PolarCoachApp).container
        if (!container.polarSource.isConnected()) return Result.success()
        val trigger = runCatching { SyncTrigger.valueOf(inputData.getString(KEY_TRIGGER) ?: "") }.getOrDefault(SyncTrigger.PERIODIC)
        val r = container.runSync(trigger)
        val rateLimited = r.perType.values.any { it is TypeSyncOutcome.Failed && it.httpCode == 429 }
        return if (rateLimited && runAttemptCount < 3) Result.retry() else Result.success()
    }

    companion object {
        const val KEY_TRIGGER = "trigger"
        private const val PERIODIC = "polar_periodic_sync"
        private const val ONE_TIME = "polar_one_time_sync"

        private fun constraints(wifiOnly: Boolean) = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()

        fun schedulePeriodic(context: Context, hours: Int, wifiOnly: Boolean) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(hours.toLong().coerceAtLeast(1), TimeUnit.HOURS)
                .setConstraints(constraints(wifiOnly))
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_TRIGGER to SyncTrigger.PERIODIC.name))
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.UPDATE, req)
        }

        fun runNow(context: Context, trigger: SyncTrigger) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setInputData(workDataOf(KEY_TRIGGER to trigger.name))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(ONE_TIME, ExistingWorkPolicy.KEEP, req)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(ONE_TIME)
        }
    }
}
