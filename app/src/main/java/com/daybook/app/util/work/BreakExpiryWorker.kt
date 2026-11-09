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
 * after the end is already armed during the break (arm-through; the scheduler mints that slot even
 * when it lies past the 7-day window), so this is not what makes reminders resume. It records the break's Skipped slots, clears the ended window and re-arms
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
        // Re-point under the OTHER unique name: REPLACE on our own name would cancel this running
        // worker. The next run flips back, so the two names alternate.
        scheduler.scheduleBreakExpiry(fromWorkerNamed = if (tags.contains(UNIQUE_NAME)) UNIQUE_NAME else UNIQUE_NAME_ALT)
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
        const val UNIQUE_NAME_ALT = "daybook-break-expiry-b"
        private const val MAX_RETRIES = 3

        /**
         * Replaces any queued run with one at [untilMillis] + a few seconds. Idempotent.
         * [runningName] is the unique name of the worker calling this (null = not a worker): the
         * new request goes under the other name so the caller is never cancelled by its own REPLACE,
         * and the stale queued run under the caller's own name is not touched until it finishes.
         */
        fun enqueueNext(
            context: Context,
            untilMillis: Long,
            now: Long = System.currentTimeMillis(),
            runningName: String? = null
        ) {
            val name = if (runningName == UNIQUE_NAME) UNIQUE_NAME_ALT else UNIQUE_NAME
            val request = OneTimeWorkRequestBuilder<BreakExpiryWorker>()
                .setInitialDelay(expiryDelayMs(untilMillis, now), TimeUnit.MILLISECONDS)
                .addTag(name)
                .build()
            val wm = WorkManager.getInstance(context)
            wm.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, request)
            // Drop the other name's queued run (a non-worker caller); a running worker is its own.
            if (runningName == null) wm.cancelUniqueWork(if (name == UNIQUE_NAME) UNIQUE_NAME_ALT else UNIQUE_NAME)
        }

        fun cancel(context: Context) {
            val wm = WorkManager.getInstance(context)
            wm.cancelUniqueWork(UNIQUE_NAME)
            wm.cancelUniqueWork(UNIQUE_NAME_ALT)
        }
    }
}
