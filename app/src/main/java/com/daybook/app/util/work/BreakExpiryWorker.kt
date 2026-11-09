package com.daybook.app.util.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.daybook.app.data.OccurrenceScheduler
import com.daybook.app.data.expiryDelayMs
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Backstop for the end of a notification break or per-item snooze. The alarm for the first slot
 * after the end is already armed during the break (arm-through), so this is not what makes
 * reminders resume. It records the break's Skipped slots, clears the ended window and re-arms
 * everything, via [OccurrenceScheduler.syncAll] (whose first step is the break sweep), then points
 * itself at the next remaining end. If the process is killed or the worker is lost, the next
 * launch, boot or daily refresh runs the same idempotent sweep.
 */
@HiltWorker
class BreakExpiryWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val scheduler: OccurrenceScheduler
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        scheduler.syncAll()
        scheduler.scheduleBreakExpiry()
        Result.success()
    } catch (c: kotlinx.coroutines.CancellationException) {
        throw c
    } catch (t: Throwable) {
        Log.e(TAG, "break expiry failed", t)
        if (retryOrGiveUp(runAttemptCount, MAX_RETRIES) == RetryDecision.GIVE_UP) Result.success() else Result.retry()
    }

    companion object {
        private const val TAG = "BreakExpiryWorker"
        const val UNIQUE_NAME = "daybook-break-expiry"
        private const val MAX_RETRIES = 3

        /** Replaces any queued run with one at [untilMillis] + a few seconds. Idempotent. */
        fun enqueueNext(context: Context, untilMillis: Long, now: Long = System.currentTimeMillis()) {
            val request = OneTimeWorkRequestBuilder<BreakExpiryWorker>()
                .setInitialDelay(expiryDelayMs(untilMillis, now), TimeUnit.MILLISECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_NAME, ExistingWorkPolicy.REPLACE, request)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(UNIQUE_NAME)
        }
    }
}
