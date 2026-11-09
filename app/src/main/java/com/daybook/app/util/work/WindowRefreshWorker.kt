package com.daybook.app.util.work

import android.content.Context
import android.util.Log
import androidx.hilt.work.HiltWorker
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import androidx.work.WorkManager
import com.daybook.app.data.HealthRepository
import com.daybook.app.data.OccurrenceScheduler
import com.daybook.app.data.WorkoutRepository
import com.daybook.app.data.sync.CloudSyncRepository
import com.daybook.app.util.runCatchingCancellable
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.concurrent.TimeUnit

/**
 * Runs ~once a day to regenerate the rolling occurrence window and re-arm alarms (REV-06).
 *
 * `MainActivity` and `BootCompletedReceiver` only refresh the window on launch / reboot, so a
 * user who answers reminders purely from the notification shade would hit silence once the
 * 7-day window drains. WorkManager survives reboot and app-standby buckets, so this keeps the
 * window topped up regardless of whether the app is ever opened.
 */
@HiltWorker
class WindowRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val scheduler: OccurrenceScheduler,
    private val cloudSync: CloudSyncRepository,
    private val healthRepository: HealthRepository,
    private val workoutRepository: WorkoutRepository
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = try {
        scheduler.syncAll()
        // v0.5.3 Phase 1 (S3): month eviction now runs here (off the hot push path) — plus, in a
        // later phase, the retention sweep.
        // BATT-011 fix — cancellable variants: plain `runCatching` boxed the CancellationException of a
        // stopped worker (constraint lost / 10-minute limit) and carried on into the next step.
        runCatchingCancellable { cloudSync.runMaintenance() }
        // Round B (§6.3 cadence 2) — the daily Health Connect pull is folded into this existing
        // worker rather than a new `HealthPullWorker` (C7 — one fewer scheduled job). Failure-inert
        // and silent-but-visible: HealthRepository already records the outcome to its own status
        // line (C9.4); a failure here must not fail the whole window-refresh pass.
        runCatchingCancellable { healthRepository.pullDaily() }
        // Item 12 — cheap insurance against every explicit cleanup path above missing a photo
        // file (a crash between the row delete and the file delete, or one of the bulk-wipe/
        // eviction paths that only clean up rows and rely on this sweep for the files — see
        // `WorkoutPhotoStore.sweepOrphans`'s KDoc).
        runCatchingCancellable { workoutRepository.sweepOrphanedSessionPhotos() }
        Result.success()
    } catch (c: kotlinx.coroutines.CancellationException) {
        throw c
    } catch (t: Throwable) {
        Log.e(TAG, "window refresh failed", t)
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 10 (C-18) — the second of the two named
        // "AlarmReceiver/worker catch(Throwable)" sites the plan calls out.
        com.daybook.app.util.recordUnhandledException(t)
        // BATT-011 fix — a persistent failure used to retry with exponential backoff forever, each
        // attempt repeating the whole sequence. A periodic worker runs again next period anyway.
        if (retryOrGiveUp(runAttemptCount, MAX_RETRIES) == RetryDecision.GIVE_UP) Result.success() else Result.retry()
    }

    companion object {
        private const val TAG = "WindowRefreshWorker"
        private const val UNIQUE_NAME = "daybook-window-refresh"
        private const val MAX_RETRIES = 3

        /** Idempotent: safe to call from every process start / reboot. */
        fun enqueue(context: Context) {
            // B-4 fix (AUDIT_2026-09-20.md) — this is the heaviest scheduled job in the app
            // (health pull + full-DB maintenance export + photo sweep) and had no `Constraints` at
            // all. `setRequiresBatteryNotLow` is free and stops it from firing at 3%.
            val request = PeriodicWorkRequestBuilder<WindowRefreshWorker>(
                24, TimeUnit.HOURS,
                6, TimeUnit.HOURS
            ).setConstraints(
                Constraints.Builder().setRequiresBatteryNotLow(true).build()
            ).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                UNIQUE_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
