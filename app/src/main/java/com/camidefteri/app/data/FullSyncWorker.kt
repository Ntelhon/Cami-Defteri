package com.camidefteri.app.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.camidefteri.app.CamiDefteriApp
import java.util.concurrent.TimeUnit

/**
 * Downloads all of Istanbul's mosques in the background. WorkManager keeps it going if
 * the app is closed, waits for a network connection, and retries with backoff.
 */
class FullSyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val repo = (applicationContext as CamiDefteriApp).repository
        val willRetry = runAttemptCount < MAX_ATTEMPTS
        if (repo.syncFromOsm(willRetry)) return Result.success()
        return if (willRetry) Result.retry() else Result.failure()
    }

    companion object {
        private const val NAME = "full-sync"
        private const val MAX_ATTEMPTS = 6

        /** [force]: the user asked for it, so restart even if one is already queued. */
        fun enqueue(context: Context, force: Boolean = false) {
            val request = OneTimeWorkRequestBuilder<FullSyncWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                // 30 s, 1 min, 2 min, ... between attempts; each one resumes where the last stopped.
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                NAME,
                if (force) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP,
                request,
            )
        }
    }
}
