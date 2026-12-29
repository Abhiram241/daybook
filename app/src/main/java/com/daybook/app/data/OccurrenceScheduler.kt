package com.daybook.app.data

import android.content.Context
import android.util.Log
import androidx.room.withTransaction
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.local.PendingAlarmRef
import com.daybook.app.data.model.AppSettings
import com.daybook.app.data.model.FoodMedTask
import com.daybook.app.data.model.ItemSnooze
import com.daybook.app.data.model.Event
import com.daybook.app.data.model.FoodMedEvent
import com.daybook.app.data.model.FoodMedOccurrence
import com.daybook.app.data.model.Habit
import com.daybook.app.data.model.HabitEvent
import com.daybook.app.data.model.HabitOccurrence
import com.daybook.app.data.model.HabitType
import com.daybook.app.data.model.Occurrence
import com.daybook.app.util.DateTimeUtils
import com.daybook.app.util.notification.NotificationIdSequence
import com.daybook.app.util.notification.NotificationUtils
import com.daybook.app.util.work.BreakExpiryWorker
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Turns a Habit / FoodMedTask (fixed clock times x active weekdays) into concrete
 * occurrence rows and keeps exactly one "next" AlarmManager alarm armed per item.
 *
 * Re-nagging while an occurrence is unresolved is handled by [AlarmReceiver] scheduling
 * an "is-refire" alarm every snooze interval; the *next* occurrence is only armed once
 * the current one is resolved (logged / skipped / completed) or on a full [syncAll].
 *
 * Concurrency: the public entry points ([syncTask], [syncHabit], [cancelTask], [cancelHabit],
 * the resolve actions) run under [syncMutex]. Each per-item row rewrite is additionally wrapped
 * in a DB transaction so a concurrent sync can never observe the deleted-but-not-yet-reinserted
 * window and arm an alarm for a row that no longer exists (REV-15). Alarms are armed *after* the
 * transaction commits, since AlarmManager is not part of the transaction.
 */
/**
 * v0.5.5 — pure: is this a "no-schedule" habit type? STREAK ("Ongoing") generates zero
 * occurrences and arms zero alarms; [OccurrenceScheduler.syncHabitInternal] early-returns via
 * the cancel path (which also tears down any prior INDIVIDUAL/BATCH schedule). See
 * `OngoingSchedulerDecisionTest`.
 */
fun isNoScheduleHabit(type: HabitType): Boolean = type == HabitType.STREAK

/**
 * Journal-as-habit round (B4) — pure: which habit types arm their OWN per-time "next" alarm
 * (as opposed to BATCH, surfaced only by the single app-wide check-in alarm, or STREAK, which
 * arms nothing at all). Used by [OccurrenceScheduler.syncHabitInternal]'s post-sync arm call.
 * See `HabitJournalSchedulerTest`.
 */
fun armsOwnAlarm(type: HabitType, isUntimed: Boolean = false): Boolean =
    (type == HabitType.INDIVIDUAL || type == HabitType.JOURNAL) && !isUntimed

/**
 * Habits optional-time round (plan §8) — the fixed local time an untimed ("All day") habit's
 * occurrence row is stored at. Never armed, never notified; displayed as "All day".
 */
val UNTIMED_SENTINEL_TIME: java.time.LocalTime = java.time.LocalTime.of(23, 59)

/**
 * Plan §8 — pure: is this habit effectively untimed? Only INDIVIDUAL / JOURNAL can be untimed;
 * a stray `is_untimed` flag on BATCH / STREAK is ignored so those types are never affected.
 */
fun habitIsEffectivelyUntimed(type: HabitType, isUntimed: Boolean): Boolean =
    isUntimed && (type == HabitType.INDIVIDUAL || type == HabitType.JOURNAL)

/** Plan §8 — pure: is [millis] the all-day sentinel instant (local 23:59) in [zone]? */
fun isUntimedSentinelMillis(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean {
    val t = java.time.Instant.ofEpochMilli(millis).atZone(zone).toLocalTime()
    return t.hour == UNTIMED_SENTINEL_TIME.hour && t.minute == UNTIMED_SENTINEL_TIME.minute
}

/** Plan §8 — pure: occurrence ids are `"$habitId:$millis"`; recovers `millis`, or null. */
fun occurrenceIdMillis(occurrenceId: String): Long? =
    occurrenceId.substringAfterLast(':', "").toLongOrNull()

/**
 * Plan §8 — pure: the one-per-active-day sentinel instants for an untimed habit over
 * [windowDays] days from [today]. Empty [activeDays] means every day. Dates in
 * [skipDates] (local dates that already hold a resolved occurrence, e.g. a completed timed row from
 * before a timed->untimed switch) get no row, so a day never shows twice.
 */
fun untimedSlots(
    activeDays: Collection<com.daybook.app.data.model.DayOfWeek>,
    today: LocalDate,
    windowDays: Long,
    zone: ZoneId,
    skipDates: Set<String> = emptySet()
): List<Long> {
    val out = ArrayList<Long>()
    for (d in 0 until windowDays) {
        val date = today.plusDays(d)
        if (activeDays.isNotEmpty() && activeDays.none { it.name == date.dayOfWeek.name }) continue
        if (date.toString() in skipDates) continue
        out += date.atTime(UNTIMED_SENTINEL_TIME).atZone(zone).toInstant().toEpochMilli()
    }
    return out
}

/**
 * Plan §8 — pure: among a habit's still-pending occurrences from the start of today ([pendingIds] =
 * `"$habitId:$millis"`), the ones no longer in the (re)generated schedule ([scheduleIds]). A
 * time removal/change or a timed<->untimed switch must cancel and delete exactly these, so no
 * stale alarm or posted notification survives an edit.
 */
fun pendingIdsOutsideSchedule(pendingIds: List<String>, scheduleIds: Set<String>): List<String> =
    pendingIds.filter { it !in scheduleIds }

/**
 * UX overhaul item 3 — pure: should a per-occurrence ("individual") habit notification be posted
 * for an occurrence of this habit type? A [HabitType.BATCH] habit is surfaced ONLY by the single
 * consolidated check-in notification ([com.daybook.app.util.notification.NotificationUtils.showBatchHabitNotification]),
 * so its per-item occurrences must never post their own — that was the duplicate. INDIVIDUAL /
 * JOURNAL are unaffected; STREAK has no occurrences at all. See
 * `ShouldPostIndividualHabitNotificationTest`.
 */
fun shouldPostIndividualHabitNotification(type: HabitType): Boolean = type != HabitType.BATCH

/**
 * LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 9 (C-4, High): the outcome of a journal/backfill save.
 * [OccurrenceScheduler.logFoodMed], [OccurrenceScheduler.logJournal],
 * [OccurrenceScheduler.logHabitJournal], [OccurrenceScheduler.backfillFoodMed] and
 * [OccurrenceScheduler.backfillHabitJournal] used to early-return silently (a bare `Log.w` or a
 * no-op `return@withLock`) on a `canBackfill` rejection, a not-yet-resident month, or a missing
 * occurrence row — every caller then unconditionally set `saved`/`done = true`, so the UI showed
 * "Saved" over data that was actually dropped. Every call site now threads this back to an
 * explicit UI state instead, modelled on `SettingsViewModel.exportRange`'s existing
 * `HydrateResult.Offline` pattern.
 */
sealed class LogResult {
    data object Success : LogResult()
    data class Rejected(val reason: String) : LogResult()
    /**
     * LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-7): distinct from [Rejected] — the occurrence
     * exists and is fine, it's just already answered. Returned only by
     * [OccurrenceScheduler.logFoodMedFromNotificationReply].
     */
    data object AlreadyResolved : LogResult()
}

@Singleton
class OccurrenceScheduler @Inject constructor(
    private val db: AppDatabase,
    private val notificationUtils: NotificationUtils,
    private val notificationIds: NotificationIdSequence,
    // Provider, not a direct dependency: CloudSyncRepository depends on OccurrenceScheduler, so a
    // direct injection here would be a Hilt cycle. Used only by the §9 backfill month-residency guard.
    private val cloudSyncProvider: javax.inject.Provider<com.daybook.app.data.sync.CloudSyncRepository>,
    // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-3): persists `batchSnoozeUntil` — no Hilt cycle
    // risk, SyncStateStore only depends on Context.
    private val syncState: com.daybook.app.data.sync.SyncStateStore,
    // v40: the BreakExpiryWorker is enqueued from here (start/end of a break or item snooze).
    @ApplicationContext private val context: Context
) {
    private companion object {
        const val TAG = "OccurrenceScheduler"
        const val WINDOW_DAYS = 7L
        const val STALE_AFTER_MS = 24L * 60 * 60 * 1000  // auto-skip prompts older than this
        /** B-2 fix (AUDIT_2026-09-16.md) — caps `AlarmReceiver`'s automatic re-nag chain. Before
         *  this, an ignored reminder re-armed itself unconditionally, waking the device every
         *  snooze interval (floor 10 min) for as long as [STALE_AFTER_MS] — up to ~48h and
         *  ~150-300 exact wakeups, since the 24h clock only starts ticking down from when the
         *  occurrence was first due, not from when refiring began. This bounds it independently:
         *  whichever of "N refires" or "STALE_AFTER_MS since due" is reached first stops the chain. */
        const val MAX_AUTO_REFIRES = 12
        const val CATCHUP_DELAY_MS = 5_000L
        /** Fallback when app_settings has no row / an unparseable "HH:mm". */
        const val DEFAULT_CHECKIN = "21:00"

        /**
         * How far into the past `armNext*` will still look. Anything older is a genuine miss and
         * must never be armed, or it head-blocks the queue and today's real reminder never fires.
         */
        const val CATCHUP_WINDOW_MS = 60L * 60 * 1000
    }

    /** Serialises every mutation so delete+reinsert+arm for one item can't interleave with another. */
    private val syncMutex = Mutex()

    private fun occId(itemId: String, epochMillis: Long) = "$itemId:$epochMillis"

    /**
     * rec 5 (N1 / SD-3) — push a would-fire-now trigger past the quiet-hours window if one is
     * enabled and the instant falls inside it. Identity no-op when quiet hours is off, so every
     * existing arm/snooze/batch path is byte-for-byte unchanged for a user who never enables it.
     */
    private suspend fun quietDefer(triggerAtMillis: Long): Long {
        val s = db.appSettingsDao().getSettings() ?: return triggerAtMillis
        return deferIfInsideQuietHours(
            triggerAtMillis, s.quietHoursEnabled, s.quietStart, s.quietEnd
        )
    }

    /**
     * LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 7 (N-1): a public entry point onto [quietDefer] so
     * `AlarmReceiver`'s refire arm — the one arm path that used to bypass quiet hours entirely —
     * can apply the exact same defer every other arm path already gets. Identity no-op when quiet
     * hours is off, so every existing arm/snooze/batch path stays byte-for-byte unchanged.
     */
    suspend fun deferForQuietHours(triggerAtMillis: Long): Long = quietDefer(triggerAtMillis)

    /**
     * The times-json a habit's occurrence rows are generated from. INDIVIDUAL habits carry their
     * own; a BATCH habit carries none and borrows the single app-wide check-in time, so its
     * per-habit occurrence rows (streaks, the Today card) work exactly as an INDIVIDUAL's do.
     * Shared by [syncHabitInternal] and the §9 backfill path so the two cannot diverge.
     */
    private fun effectiveTimesJson(habit: Habit, checkinTime: String): String =
        if (habit.type == HabitType.BATCH) checkinTime else habit.timesJson

    /** Plan §8 — local dates already holding a RESOLVED (non-pending) occurrence for [habitId]. */
    private suspend fun resolvedLocalDates(habitId: String): Set<String> =
        db.habitOccurrenceDao().getScheduledStatusesForHabit(habitId)
            .filter { it.status != Occurrence.Status.PENDING }
            .map { it.localDate ?: DateTimeUtils.timestampToLocalDate(it.scheduledFor).toString() }
            .toHashSet()

    /** All wall-clock instants for the next [WINDOW_DAYS] days matching the schedule. */
    private fun slots(timesJson: String, activeDaysJson: String): List<Long> {
        val today = LocalDate.now()
        return slotsBetween(timesJson, activeDaysJson, today, today.plusDays(WINDOW_DAYS - 1), ZoneId.systemDefault())
    }

    // ------------------------------------------------------------------ Food / Med

    suspend fun syncTask(taskId: String) = syncMutex.withLock { syncTaskInternal(taskId) }

    private suspend fun syncTaskInternal(taskId: String) {
        val task = db.foodMedTaskDao().getTaskById(taskId)
        val dao = db.foodMedOccurrenceDao()
        if (task == null || task.isArchived) {
            cancelTaskInternal(taskId)
            return
        }
        val now = System.currentTimeMillis()
        val taskSlots = slots(task.timesJson, task.activeDaysJson)
        Log.i(TAG, "syncTask($taskId) slots=${taskSlots.size}")
        // v0.5.3 Phase 3 (A2): the occurrence id ("$taskId:$millis") is deterministic, but the
        // notification_id was minted fresh on every sweep and the previously-armed PendingIntent
        // (keyed on the old id's request code) was never cancelled — a leaked armed alarm per item
        // per sweep, after every remote apply / boot / tz change / permission grant / daily worker.
        // Fix: keep the rows for slots still in the schedule (their notification_id, and therefore
        // their armed alarm, survive), delete only genuinely removed slots. `dao.insert` is
        // OnConflictStrategy.IGNORE, so a surviving row is never overwritten by the loop below.
        val wantedIds = taskSlots.filter { it >= now - 60_000L }.map { occId(taskId, it) }
        // Audit finding #16 fix — a slot dropped from the new schedule (a times edit, or a
        // timezone change shifting which slots fall in-window) could be the currently-armed
        // alarm; cancel each dropped row's alarm BEFORE the delete below removes it, so it can't
        // fire later for a row that no longer exists.
        db.foodMedOccurrenceDao().futurePendingAlarmRefsExceptForTask(taskId, now, wantedIds)
            .forEach { notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = false) }
        // Audit finding #22 fix — read once, up front, so the insert loop below can skip minting
        // (a persistent SharedPreferences write) for a slot that already has a row.
        val existingIds = dao.existingIdsForTask(taskId).toHashSet()
        // One transaction: the window is never observed half-rewritten by a concurrent reader.
        val orphaned = db.withTransaction {
            dao.deleteFuturePendingExcept(taskId, now, wantedIds)
            for (millis in taskSlots) {
                if (millis < now - 60_000L) continue
                val id = occId(taskId, millis)
                if (id in existingIds) continue   // survives with its existing notification_id/alarm
                dao.insert(
                    FoodMedOccurrence(
                        id = id,
                        taskId = taskId,
                        scheduledFor = millis,
                        status = Occurrence.Status.PENDING,
                        notificationId = notificationIds.next(),
                        // v0.5.3 Phase 2 (S17): persist the local calendar date at insert time.
                        localDate = DateTimeUtils.timestampToLocalDate(millis).toString()
                    )
                )
            }
            // Auto-skip *every* long-missed prompt in one statement so we don't burst-notify after a
            // long gap and — more importantly — so a backlog can't head-block the queue.
            // Grab their notification ids first: once retired, nothing else would ever clear the
            // notifications they left in the shade (L3).
            val stale = dao.staleNotificationIdsForTask(taskId, now - STALE_AFTER_MS)
            dao.skipStaleForTask(taskId, now - STALE_AFTER_MS)
            stale
        }
        orphaned.forEach { notificationUtils.cancelNotification(it) }
        armNextTaskInternal(taskId)
    }

    /**
     * Arms the next pending occurrence for [taskId].
     *
     * v0.5.1 §G/§H. [allowCatchup] controls whether an occurrence that is already *in the past*
     * may be selected and re-fired at `now + CATCHUP_DELAY_MS`:
     *
     *  - `true` (the sweep paths — [syncTaskInternal] and therefore [syncAll], boot, the
     *    WorkManager window refresh) — a genuine miss from the last hour still deserves a prompt.
     *  - `false` (the resolve paths — [finishFoodMed]) — resolving one occurrence must arm the
     *    *next scheduled* one, never immediately re-fire a different overdue one. That re-fire is
     *    what made an answered reminder look like it "never cleared": five seconds after the user
     *    replied in-app, the next overdue slot posted its own notification.
     *
     * Independently, an occurrence already in the past that has a `SHOWN` event is never re-armed:
     * it fired once already and [com.daybook.app.util.alarm.AlarmReceiver]'s own refire chain is
     * still carrying it. Without this, any `syncAll()` (MainActivity.onResume, WindowRefreshWorker)
     * re-armed a still-`PENDING` row as a *non-refire* alarm, producing a second `SHOWN` event row
     * and a second notification post.
     *
     * v0.5.3 Phase 3 (A2): no logic change here. Arming the same `next` row now re-uses the same
     * `notification_id` — hence the same request code, so `FLAG_UPDATE_CURRENT` replaces rather
     * than stacks — because [syncTaskInternal]'s window rewrite spares (rather than deletes and
     * re-mints) the rows for slots still in the schedule.
     */
    private suspend fun armNextTaskInternal(taskId: String, allowCatchup: Boolean = true) {
        val now = System.currentTimeMillis()
        // Break "arm-through": never skip arming during a break. Cancel whatever is armed for a slot
        // inside the break, then arm the first slot at/after its end, so the alarm fires on time
        // with no worker. `breakEnd` also covers a window that has ended but not been swept yet, so
        // a slot from inside the break is never caught up as a "recent miss".
        val (globalEnd, itemEnd) = rawBreakEnds(taskId)
        val active = suppressedUntil(globalEnd, itemEnd, now)
        if (active > 0L) {
            db.foodMedOccurrenceDao().pendingAlarmRefsBetween(taskId, 0L, active)
                .forEach { notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = false) }
            Log.i(TAG, "armNextTask($taskId): break until $active — arming first slot after it")
        }
        val floor = maxOf(if (allowCatchup) now - CATCHUP_WINDOW_MS else now, globalEnd, itemEnd)
        var next = db.foodMedOccurrenceDao().getNextPendingForTask(taskId, floor)
        if (next == null && active > 0L) {
            // The 7-day window can end before the break does: mint the first slot at/after its end.
            val task = db.foodMedTaskDao().getTaskById(taskId)?.takeIf { !it.isArchived }
            val at = task?.let { firstSlotAtOrAfter(it.timesJson, it.activeDaysJson, floor, ZoneId.systemDefault()) }
            if (at != null) {
                db.foodMedOccurrenceDao().insert(
                    FoodMedOccurrence(
                        id = occId(taskId, at), taskId = taskId, scheduledFor = at,
                        status = Occurrence.Status.PENDING, notificationId = notificationIds.next(),
                        localDate = DateTimeUtils.timestampToLocalDate(at).toString()
                    )
                )
                next = db.foodMedOccurrenceDao().getNextPendingForTask(taskId, floor)
            }
        }
        if (next == null) {
            Log.w(TAG, "armNextTask($taskId, catchup=$allowCatchup): no pending occurrence in window — nothing armed")
            return
        }
        if (next.scheduledFor <= now && db.foodMedEventDao().hasShownEvent(next.id)) {
            Log.i(TAG, "armNextTask($taskId): occ=${next.id} already SHOWN and overdue — leaving it to the refire chain")
            return
        }
        val triggerAt = quietDefer(if (next.scheduledFor > now) next.scheduledFor else now + CATCHUP_DELAY_MS)
        Log.i(TAG, "armNextTask($taskId): occ=${next.id} scheduledFor=${next.scheduledFor} triggerAt=$triggerAt catchup=$allowCatchup")
        notificationUtils.scheduleReminderAlarm(next.id, next.notificationId, isHabit = false, triggerAtMillis = triggerAt)
    }

    /**
     * Build 57 — make sure TODAY's slots for [taskId] exist as PENDING rows even if their clock
     * time has already gone by, without arming anything.
     *
     * [syncTaskInternal] deliberately skips any slot older than `now - 60s`, so a task whose row is
     * created (or repaired) later in the day gets NO occurrence for today at all — its first row is
     * tomorrow's. For an ordinary food/med reminder that is right: a reminder you never had should
     * not retroactively appear as missed. For Hydration it is wrong, and it is the second half of
     * the "not on Today" report: install the fix at 11pm, hydration's 9pm slot is already past, so
     * Today stays empty until the next calendar day even though everything else is now correct.
     * Hydration is a thing you log, not a prompt you answer, and the owner asked to be able to log
     * it at any hour — "at least it should show in case I want to log early" cuts both ways.
     *
     * Deliberately does NOT arm an alarm: the row is for the Today/Intake list only, so healing an
     * already-past slot can never fire a surprise late-night notification. `insert` is
     * OnConflictStrategy.IGNORE, so an existing row (including a resolved one) is never disturbed,
     * which also makes this safe to call on every launch.
     */
    suspend fun ensureTodaySlots(taskId: String) = syncMutex.withLock {
        val task = db.foodMedTaskDao().getTaskById(taskId) ?: return@withLock
        if (task.isArchived) return@withLock
        val times = DateTimeUtils.jsonToTimes(task.timesJson)
        if (times.isEmpty()) return@withLock
        val today = LocalDate.now()
        val activeDays = DateTimeUtils.jsonToDays(task.activeDaysJson)   // empty => every day
        if (activeDays.isNotEmpty() && activeDays.none { it.name == today.dayOfWeek.name }) return@withLock
        val zone = ZoneId.systemDefault()
        val dao = db.foodMedOccurrenceDao()
        for (t in times) {
            val millis = today.atTime(t).atZone(zone).toInstant().toEpochMilli()
            dao.insert(
                FoodMedOccurrence(
                    id = occId(taskId, millis),
                    taskId = taskId,
                    scheduledFor = millis,
                    status = Occurrence.Status.PENDING,
                    notificationId = notificationIds.next(),
                    localDate = DateTimeUtils.timestampToLocalDate(millis).toString()
                )
            )
        }
    }

    suspend fun cancelTask(taskId: String) = syncMutex.withLock { cancelTaskInternal(taskId) }

    private suspend fun cancelTaskInternal(taskId: String) {
        val dao = db.foodMedOccurrenceDao()
        // Audit finding #16 fix — used to cancel only getNextPendingForTask's single earliest
        // pending row (which can be an overdue refire row, not necessarily the one actually
        // armed), then delete every future pending row regardless — leaking that other row's
        // alarm. Cancel every future pending row's alarm individually first; AlarmManager.cancel
        // on a PendingIntent that was never actually armed is a harmless no-op.
        val refs = dao.futurePendingAlarmRefsForTask(taskId, 0L)
        refs.forEach { notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = false) }
        dao.getNextPendingForTask(taskId, 0L)?.let {
            notificationUtils.cancelNotification(it.notificationId)
        }
        dao.deleteFuturePendingForTask(taskId, 0L)
    }

    // ------------------------------------------------------------------ Habits

    suspend fun syncHabit(habitId: String) = syncMutex.withLock { syncHabitInternal(habitId) }

    private suspend fun syncHabitInternal(habitId: String) {
        val habit = db.habitDao().getHabitById(habitId)
        val dao = db.habitOccurrenceDao()
        if (habit == null || habit.isArchived) {
            cancelHabitInternal(habitId)
            return
        }
        // v0.5.5: STREAK ("Ongoing") is a no-schedule type — it generates no occurrences and arms
        // no alarms. If this row was previously INDIVIDUAL/BATCH, tear its schedule down: the
        // existing cancel path cancels the next armed alarm + shade notification and deletes every
        // future PENDING occurrence row.
        if (isNoScheduleHabit(habit.type)) {
            cancelHabitInternal(habitId)
            return
        }
        val now = System.currentTimeMillis()
        val checkinTime = db.appSettingsDao().getSettings()?.habitCheckinTime ?: DEFAULT_CHECKIN
        val untimed = habitIsEffectivelyUntimed(habit.type, habit.isUntimed)
        val timesJson = effectiveTimesJson(habit, checkinTime)
        val zone = ZoneId.systemDefault()
        val habitSlots = if (untimed) {
            // Plan §8: one sentinel (23:59) row per active day, skipping days already resolved.
            untimedSlots(
                DateTimeUtils.jsonToDays(habit.activeDaysJson), LocalDate.now(), WINDOW_DAYS.toLong(), zone,
                skipDates = resolvedLocalDates(habitId)
            )
        } else {
            slots(timesJson, habit.activeDaysJson)
        }
        // Plan §8.3(5): time removed/changed or timed<->untimed switch — cancel (alarm, refire alarm
        // AND posted shade notification) and delete every unresolved row from the start of today
        // that is no longer in the schedule, incl. today's already-fired ones. Resolved rows stay.
        run {
            val scheduleIds = habitSlots.map { occId(habitId, it) }.toHashSet()
            val pendingRefs = db.habitOccurrenceDao().futurePendingAlarmRefsForHabit(habitId, startOfTodayMillis())
            val retire = pendingIdsOutsideSchedule(pendingRefs.map { it.id }, scheduleIds).toHashSet()
            if (retire.isNotEmpty()) {
                pendingRefs.filter { it.id in retire }.forEach {
                    notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = true)
                    notificationUtils.cancelNotification(it.notificationId)
                }
                db.habitOccurrenceDao().deleteByIds(retire.toList())
            }
        }
        Log.i(TAG, "syncHabit($habitId) title='${habit.title}' type=${habit.type} untimed=$untimed times='$timesJson' days='${habit.activeDaysJson}' slots=${habitSlots.size}")
        // v0.5.3 Phase 3 (A2) — see [syncTaskInternal]: spare the rows for slots still in the
        // schedule so their notification_id (and armed alarm) is reused, not leaked and re-minted.
        val wantedIds = habitSlots.filter { it >= now - 60_000L }.map { occId(habitId, it) }
        // Audit finding #16 fix — see syncTaskInternal's identical fix.
        db.habitOccurrenceDao().futurePendingAlarmRefsExceptForHabit(habitId, now, wantedIds)
            .forEach { notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = true) }
        // Audit finding #22 fix — see syncTaskInternal's identical fix.
        val existingIds = dao.existingIdsForHabit(habitId).toHashSet()
        val orphaned = db.withTransaction {
            dao.deleteFuturePendingExcept(habitId, now, wantedIds)
            for (millis in habitSlots) {
                if (millis < now - 60_000L) continue
                val id = occId(habitId, millis)
                if (id in existingIds) continue   // survives with its existing notification_id/alarm
                dao.insert(
                    HabitOccurrence(
                        id = id,
                        habitId = habitId,
                        scheduledFor = millis,
                        status = Occurrence.Status.PENDING,
                        notificationId = notificationIds.next(),
                        // v0.5.3 Phase 2 (S17): persist the local calendar date at insert time.
                        localDate = DateTimeUtils.timestampToLocalDate(millis).toString()
                    )
                )
            }
            val stale = dao.staleNotificationIdsForHabit(habitId, now - STALE_AFTER_MS)
            dao.skipStaleForHabit(habitId, now - STALE_AFTER_MS)
            stale
        }
        orphaned.forEach { notificationUtils.cancelNotification(it) }
        // Journal-as-habit round (B4): JOURNAL schedules exactly like INDIVIDUAL — own per-time
        // alarms, no BATCH substitution (already excluded above via effectiveTimesJson).
        // Plan §8: untimed habits never arm (armsOwnAlarm is untimed-aware; armNext re-checks).
        if (armsOwnAlarm(habit.type, habit.isUntimed)) armNextHabitInternal(habitId)
        // BATCH habits are surfaced by the single app-wide check-in alarm, armed by armBatchCheckIn().
    }

    /** See [armNextTaskInternal] — identical contract, habit side (v0.5.1 §G/§H). v0.5.3 Phase 3
     *  (A2): re-arming the same row re-uses its surviving `notification_id`, so no alarm is leaked. */
    private suspend fun armNextHabitInternal(habitId: String, allowCatchup: Boolean = true) {
        // UX overhaul item 3 — belt-and-braces: BATCH (and STREAK) habits never arm a per-time
        // "next" alarm. Only the app-wide check-in alarm surfaces BATCH. Guards every caller,
        // including resolveHabit / logHabitJournal, not just the type-gated call in syncHabitInternal.
        val owner = db.habitDao().getHabitById(habitId)
        if (owner != null && !armsOwnAlarm(owner.type, owner.isUntimed)) {
            Log.i(TAG, "armNextHabit($habitId): type=${owner.type} untimed=${owner.isUntimed} does not arm its own alarm — skipping")
            return
        }
        val now = System.currentTimeMillis()
        // Arm-through, see armNextTaskInternal.
        val (globalEnd, itemEnd) = rawBreakEnds(habitId)
        val active = suppressedUntil(globalEnd, itemEnd, now)
        if (active > 0L) {
            db.habitOccurrenceDao().pendingAlarmRefsBetween(habitId, 0L, active)
                .forEach { notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = true) }
            Log.i(TAG, "armNextHabit($habitId): break until $active — arming first slot after it")
        }
        val floor = maxOf(if (allowCatchup) now - CATCHUP_WINDOW_MS else now, globalEnd, itemEnd)
        var next = db.habitOccurrenceDao().getNextPendingForHabit(habitId, floor)
        if (next == null && active > 0L) {
            // See armNextTaskInternal: the window may end before the break; mint the first slot after it.
            val at = owner?.let { firstSlotAtOrAfter(it.timesJson, it.activeDaysJson, floor, ZoneId.systemDefault()) }
            if (at != null) {
                db.habitOccurrenceDao().insert(
                    HabitOccurrence(
                        id = occId(habitId, at), habitId = habitId, scheduledFor = at,
                        status = Occurrence.Status.PENDING, notificationId = notificationIds.next(),
                        localDate = DateTimeUtils.timestampToLocalDate(at).toString()
                    )
                )
                next = db.habitOccurrenceDao().getNextPendingForHabit(habitId, floor)
            }
        }
        if (next == null) {
            Log.w(TAG, "armNextHabit($habitId, catchup=$allowCatchup): no pending occurrence in window — nothing armed")
            return
        }
        if (next.scheduledFor <= now && db.habitEventDao().hasShownEvent(next.id)) {
            Log.i(TAG, "armNextHabit($habitId): occ=${next.id} already SHOWN and overdue — leaving it to the refire chain")
            return
        }
        val triggerAt = quietDefer(if (next.scheduledFor > now) next.scheduledFor else now + CATCHUP_DELAY_MS)
        Log.i(TAG, "armNextHabit($habitId): occ=${next.id} scheduledFor=${next.scheduledFor} triggerAt=$triggerAt catchup=$allowCatchup")
        notificationUtils.scheduleReminderAlarm(next.id, next.notificationId, isHabit = true, triggerAtMillis = triggerAt)
    }

    suspend fun cancelHabit(habitId: String) = syncMutex.withLock { cancelHabitInternal(habitId) }

    /**
     * v0.5.3 Phase 1 (D3): cancel every armed reminder alarm and shade notification. Called by
     * [com.daybook.app.data.sync.CloudSyncRepository.wipeLocalForSignOut] **before** the Room
     * tables are wiped — the cancel path needs the occurrence rows to find the armed alarms.
     */
    suspend fun cancelAllReminders() = syncMutex.withLock {
        db.foodMedTaskDao().observeAllTasks().first().forEach { cancelTaskInternal(it.id) }
        db.habitDao().observeAllHabits().first().forEach { cancelHabitInternal(it.id) }
        notificationUtils.cancelBatchCheckInAlarm()
        notificationUtils.cancelNotification(NotificationUtils.BATCH_NOTIFICATION_ID)
    }

    private suspend fun cancelHabitInternal(habitId: String) {
        val dao = db.habitOccurrenceDao()
        // Audit finding #16 fix — see cancelTaskInternal's identical fix.
        val refs = dao.futurePendingAlarmRefsForHabit(habitId, 0L)
        refs.forEach { notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = true) }
        dao.getNextPendingForHabit(habitId, 0L)?.let {
            notificationUtils.cancelNotification(it.notificationId)
        }
        dao.deleteFuturePendingForHabit(habitId, 0L)
    }

    // ------------------------------------------------------------------ audit finding #19 fix

    /**
     * Audit finding #19 fix — atomically checks-and-records the SHOWN event for a food/med
     * occurrence, under the same [syncMutex] [armNextTaskInternal]'s `hasShownEvent` check uses.
     * [AlarmReceiver.fireFoodMed] used to do this check-then-insert directly against `db` with no
     * lock at all, which could race a concurrent `syncTask()` sweep for the SAME occurrence — most
     * concretely, a cold start where the hydration alarm itself is what woke the process: the
     * receiver's `fireFoodMed` and `DaybookApplication`'s hydration self-heal
     * (`HydrationIntakeSync.sync` → `syncTask` → `armNextTaskInternal`) both run as independent
     * coroutines right after `Application.onCreate()`, unsynchronized. If `armNextTaskInternal`'s
     * check landed between `fireFoodMed`'s post and its (previously unlocked) SHOWN insert, it
     * would see "not shown yet" and arm a second "catch-up" alarm for the same overdue occurrence
     * — a duplicate notification plus an extra wakeup. Returns true only when this call is the one
     * that recorded it (i.e. it was not already shown) — callers use this instead of their own
     * hasShownEvent check.
     */
    suspend fun recordFoodMedShown(occurrenceId: String, taskId: String): Boolean = syncMutex.withLock {
        if (db.foodMedEventDao().hasShownEvent(occurrenceId)) return@withLock false
        db.foodMedEventDao().insert(FoodMedEvent(occurrenceId = occurrenceId, action = Event.Action.SHOWN, itemId = taskId))
        true
    }

    /** Audit finding #19 fix — see [recordFoodMedShown]; habit side ([AlarmReceiver.fireHabit] /
     *  `fireBatch`'s identical race). */
    suspend fun recordHabitShown(occurrenceId: String, habitId: String): Boolean = syncMutex.withLock {
        if (db.habitEventDao().hasShownEvent(occurrenceId)) return@withLock false
        db.habitEventDao().insert(HabitEvent(occurrenceId = occurrenceId, action = Event.Action.SHOWN, itemId = habitId))
        true
    }

    // ------------------------------------------------------------------ bulk

    suspend fun syncAll() {
        // Break bookkeeping first: sweep elapsed break slots to SKIPPED and clear ended windows, so
        // the per-item arm below never sees a slot from inside a break as a recent miss.
        reconcileBreaks()
        // Per-item locking (not one lock for the whole sweep) so a notification action can still
        // slip between items instead of waiting out the entire pass.
        db.foodMedTaskDao().getActiveTasks().first().forEach { syncTask(it.id) }
        val activeHabits = db.habitDao().getActiveHabits().first()
        activeHabits.forEach { syncHabit(it.id) }
        // UX overhaul item 3 — stale-alarm cleanup. A habit created as INDIVIDUAL and later
        // switched to BATCH may still have a leaked per-occurrence "next" alarm armed (the arm
        // path that armed it no longer runs, but syncHabit doesn't cancel it). Cancel any such
        // alarm so BATCH is surfaced ONLY by the consolidated check-in notification.
        activeHabits.filter { it.type == HabitType.BATCH }.forEach { habit ->
            syncMutex.withLock {
                db.habitOccurrenceDao().getNextPendingForHabit(habit.id, 0L)?.let { occ ->
                    notificationUtils.cancelReminderAlarm(occ.id, occ.notificationId, isHabit = true)
                    notificationUtils.cancelNotification(occ.notificationId)
                }
            }
        }
        // v0.5.2: one app-wide alarm covers every BATCH habit. Every existing re-arm trigger
        // (launch, boot, package replace, tz change, WindowRefreshWorker) reaches syncAll(), so
        // no new WorkManager worker is needed.
        armBatchCheckIn()
    }

    // ------------------------------------------------------------------ notification break + item snooze (DB v40)

    /** Raw ends of the global break and of [itemId]'s snooze (0 = none), even if already past. */
    private suspend fun rawBreakEnds(itemId: String?): Pair<Long, Long> {
        val global = db.appSettingsDao().getSettings()?.cooldownUntilEpoch ?: 0L
        val item = itemId?.let { db.itemSnoozeDao().get(it)?.untilEpoch } ?: 0L
        return global to item
    }

    /** > 0 while the global break or [itemId]'s own snooze is active: the instant it ends. */
    suspend fun suppressedUntilFor(itemId: String): Long {
        val (g, i) = rawBreakEnds(itemId)
        return suppressedUntil(g, i, System.currentTimeMillis())
    }

    /** True while the global break is active. */
    suspend fun isGlobalBreakActive(): Boolean =
        (db.appSettingsDao().getSettings()?.cooldownUntilEpoch ?: 0L) > System.currentTimeMillis()

    /** Starts (or restarts) the global break for [days] (clamped 1..30), then re-arms everything. */
    suspend fun startBreak(days: Int) {
        val d = clampBreakDays(days)
        // Bank + replace under one lock hold, so a concurrent reconcile that read the old (expired)
        // window cannot clear the new one afterwards.
        syncMutex.withLock {
            reconcileBreaksInternal(force = true)
            val now = System.currentTimeMillis()
            val dao = db.appSettingsDao()
            dao.insertIfAbsent(AppSettings())
            val current = dao.getSettings()
            val keepStart = current != null && current.cooldownUntilEpoch > now && current.cooldownStartedEpoch > 0L
            dao.startCooldown(d, if (keepStart) current!!.cooldownStartedEpoch else now, now + d * DAY_MS)
            lastBreakSweepAt = 0L
        }
        syncAll()
        scheduleBreakExpiry()
    }

    /** Ends the global break now: sweeps the elapsed part to SKIPPED once, clears it, re-arms. */
    suspend fun endBreak() {
        syncMutex.withLock { reconcileBreaksInternal(endGlobalNow = true) }
        syncAll()
        scheduleBreakExpiry()
    }

    /** Snoozes one habit/task for [days] (clamped 1..30). Hydration is a task. */
    suspend fun startItemSnooze(itemId: String, itemType: String, days: Int) {
        val d = clampBreakDays(days)
        syncMutex.withLock {
            reconcileBreaksInternal(force = true)
            val now = System.currentTimeMillis()
            val existing = db.itemSnoozeDao().get(itemId)
            val keepStart = existing != null && existing.untilEpoch > now && existing.startedEpoch > 0L
            db.itemSnoozeDao().upsert(
                ItemSnooze(itemId, itemType, if (keepStart) existing!!.startedEpoch else now, now + d * DAY_MS)
            )
            lastBreakSweepAt = 0L
        }
        resyncItem(itemId, itemType)
        scheduleBreakExpiry()
    }

    /** Ends one item's snooze now (sweep first, then clear), and re-arms just that item. */
    suspend fun endItemSnooze(itemId: String) {
        val type = db.itemSnoozeDao().get(itemId)?.itemType ?: return
        syncMutex.withLock { reconcileBreaksInternal(endItemNow = itemId) }
        resyncItem(itemId, type)
        scheduleBreakExpiry()
    }

    private suspend fun resyncItem(itemId: String, itemType: String) {
        if (itemType == ItemSnooze.TYPE_HABIT) syncHabit(itemId) else syncTask(itemId)
    }

    /** Points [BreakExpiryWorker] at the earliest remaining end, or cancels it when none is left. */
    suspend fun scheduleBreakExpiry(fromWorkerNamed: String? = null) {
        val global = db.appSettingsDao().getSettings()?.cooldownUntilEpoch ?: 0L
        val next = earliestBreakEnd(global, db.itemSnoozeDao().getAll().map { it.untilEpoch })
        runCatching {
            if (next == 0L) BreakExpiryWorker.cancel(context)
            else BreakExpiryWorker.enqueueNext(context, next, runningName = fromWorkerNamed)
        }.onFailure { Log.w(TAG, "scheduleBreakExpiry failed", it) }
    }

    /**
     * Records the elapsed part of every break/snooze as SKIPPED and clears the ended ones.
     * Idempotent: a second run finds nothing left to change. Called at the top of [syncAll], so
     * launch, boot, clock change and the expiry worker all reach it.
     */
    suspend fun reconcileBreaks() = syncMutex.withLock { reconcileBreaksInternal() }

    private class SweepResult {
        val habitRefs = ArrayList<PendingAlarmRef>()
        val taskRefs = ArrayList<PendingAlarmRef>()
    }

    /** Process-local time of the last full sweep; throttles sweeps while a break is merely running. */
    @Volatile private var lastBreakSweepAt = 0L

    private suspend fun reconcileBreaksInternal(
        endGlobalNow: Boolean = false,
        endItemNow: String? = null,
        force: Boolean = false
    ) {
        val now = System.currentTimeMillis()
        val settings = db.appSettingsDao().getSettings()
        val snoozes = db.itemSnoozeDao().getAll()
        val globalUntil = settings?.cooldownUntilEpoch ?: 0L
        if (globalUntil <= 0L && snoozes.isEmpty()) return
        // Cheap early exit: while a break is still running (nothing ended, nothing forced) the sweep
        // only needs to catch up every few minutes, not on every app resume.
        if (canSkipBreakSweep(globalUntil, snoozes.map { it.untilEpoch }, now, lastBreakSweepAt,
                force || endGlobalNow || endItemNow != null)) return
        lastBreakSweepAt = now
        val checkin = settings?.habitCheckinTime ?: DEFAULT_CHECKIN
        val hydrationId = settings?.hydrationTaskId
        val result = SweepResult()
        // Read before the transaction: collecting a Flow inside withTransaction can deadlock Room.
        val allHabits = if (globalUntil > 0L) db.habitDao().getActiveHabits().first() else emptyList()
        val allTasks = if (globalUntil > 0L) db.foodMedTaskDao().getActiveTasks().first() else emptyList()
        db.withTransaction {
            if (settings != null && globalUntil > 0L) {
                val start = settings.cooldownStartedEpoch.takeIf { it > 0L }
                    ?: (globalUntil - settings.cooldownDays * DAY_MS)   // break begun before v40
                val until = if (endGlobalNow) minOf(globalUntil, now) else globalUntil
                for (h in allHabits) sweepHabit(h, start, until, now, checkin, result)
                for (t in allTasks) sweepTask(t, start, until, now, hydrationId, result)
                if (until <= now) db.appSettingsDao().clearCooldownWindow()
            }
            for (sn in snoozes) {
                val until = if (sn.itemId == endItemNow) minOf(sn.untilEpoch, now) else sn.untilEpoch
                val found = if (sn.itemType == ItemSnooze.TYPE_HABIT) {
                    db.habitDao().getHabitById(sn.itemId)?.takeIf { !it.isArchived }
                        ?.also { sweepHabit(it, sn.startedEpoch, until, now, checkin, result) } != null
                } else {
                    db.foodMedTaskDao().getTaskById(sn.itemId)?.takeIf { !it.isArchived }
                        ?.also { sweepTask(it, sn.startedEpoch, until, now, hydrationId, result) } != null
                }
                if (!found || until <= now) db.itemSnoozeDao().delete(sn.itemId)
            }
        }
        // Alarms and shade notifications are outside the DB transaction; do them after it commits.
        result.habitRefs.forEach {
            notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = true)
            notificationUtils.cancelNotification(it.notificationId)
        }
        result.taskRefs.forEach {
            notificationUtils.cancelReminderAlarm(it.id, it.notificationId, isHabit = false)
            notificationUtils.cancelNotification(it.notificationId)
        }
        if (result.habitRefs.isNotEmpty() || result.taskRefs.isNotEmpty()) {
            Log.i(TAG, "reconcileBreaks: swept ${result.habitRefs.size} habit + ${result.taskRefs.size} task slots to SKIPPED")
        }
    }

    private suspend fun sweepHabit(h: Habit, start: Long, until: Long, now: Long, checkin: String, out: SweepResult) {
        if (isNoScheduleHabit(h.type)) return
        val w = breakSkipWindow(start, until, now, notBefore = h.createdAt) ?: return
        val dao = db.habitOccurrenceDao()
        out.habitRefs += dao.pendingAlarmRefsBetween(h.id, w.fromMs, w.toMs)
        dao.skipPendingBetween(h.id, w.fromMs, w.toMs)
        val slots = slotsBetween(
            effectiveTimesJson(h, checkin), h.activeDaysJson,
            DateTimeUtils.timestampToLocalDate(w.fromMs), DateTimeUtils.timestampToLocalDate(w.toMs - 1),
            ZoneId.systemDefault()
        )
        val existing = dao.existingSlotsInRange(h.id, w.fromMs - DAY_MS, w.toMs + DAY_MS)
        for (millis in slotsToMintZoneSafe(slots, w, existing, ZoneId.systemDefault())) {
            dao.insert(
                HabitOccurrence(
                    id = occId(h.id, millis), habitId = h.id, scheduledFor = millis,
                    status = Occurrence.Status.SKIPPED, notificationId = notificationIds.next(),
                    localDate = DateTimeUtils.timestampToLocalDate(millis).toString()
                )
            )
        }
    }

    private suspend fun sweepTask(t: FoodMedTask, start: Long, until: Long, now: Long, hydrationId: String?, out: SweepResult) {
        val w = breakSkipWindow(start, until, now, notBefore = t.createdAt) ?: return
        val dao = db.foodMedOccurrenceDao()
        out.taskRefs += dao.pendingAlarmRefsBetween(t.id, w.fromMs, w.toMs)
        dao.skipPendingBetween(t.id, w.fromMs, w.toMs)
        // Hydration is a log, not a prompt you answer: existing pending rows are retired but no
        // "missed" rows are invented for it.
        if (t.id == hydrationId) return
        val slots = slotsBetween(
            t.timesJson, t.activeDaysJson,
            DateTimeUtils.timestampToLocalDate(w.fromMs), DateTimeUtils.timestampToLocalDate(w.toMs - 1),
            ZoneId.systemDefault()
        )
        val existing = dao.existingSlotsInRange(t.id, w.fromMs - DAY_MS, w.toMs + DAY_MS)
        for (millis in slotsToMintZoneSafe(slots, w, existing, ZoneId.systemDefault())) {
            dao.insert(
                FoodMedOccurrence(
                    id = occId(t.id, millis), taskId = t.id, scheduledFor = millis,
                    status = Occurrence.Status.SKIPPED, notificationId = notificationIds.next(),
                    localDate = DateTimeUtils.timestampToLocalDate(millis).toString()
                )
            )
        }
    }

    // ------------------------------------------------------------------ BATCH habit check-in (v0.5.2)

    /**
     * Arms the single app-wide BATCH check-in alarm for the next occurrence of the configured
     * check-in time (today if it is still ahead, else tomorrow). Idempotent — the PendingIntent is
     * keyed on a fixed reserved id, so re-arming replaces rather than stacks.
     */
    suspend fun armBatchCheckIn() = syncMutex.withLock { armBatchCheckInInternal() }

    private suspend fun armBatchCheckInInternal() {
        val hhmm = db.appSettingsDao().getSettings()?.habitCheckinTime ?: DEFAULT_CHECKIN
        val time = runCatching { java.time.LocalTime.parse(hhmm) }.getOrDefault(java.time.LocalTime.of(21, 0))
        val zone = ZoneId.systemDefault()
        val now = System.currentTimeMillis()
        var trigger = LocalDate.now().atTime(time).atZone(zone).toInstant().toEpochMilli()
        if (trigger <= now) trigger = LocalDate.now().plusDays(1).atTime(time).atZone(zone).toInstant().toEpochMilli()
        // Global break: the first check-in at/after its end (arm-through, as for per-item alarms).
        val breakEnd = db.appSettingsDao().getSettings()?.cooldownUntilEpoch ?: 0L
        if (breakEnd > now) trigger = nextCheckinAtOrAfter(breakEnd, hhmm, zone)
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-3): an in-flight snooze (persisted, survives
        // this call) must win over the next scheduled check-in — otherwise any `syncAll()` sweep
        // that re-arms this alarm (a routine sweep, not just a user action) would silently discard
        // it. A snooze already in the past is stale and ignored.
        //
        // SB-1 fix (AUDIT_2026-09-16.md) — this used to be `maxOf(trigger, snooze)`, which is only
        // correct when `trigger` is still TODAY's check-in time. Once today's check-in has already
        // passed, `trigger` above has already rolled to TOMORROW — so `maxOf` picked tomorrow over
        // an in-flight snooze for later TODAY, discarding it, exactly the opposite of this
        // comment's own stated intent. The fix: an active (still-future) snooze must always win
        // over the next scheduled check-in, whichever of today/tomorrow that is — use `minOf` so
        // the SOONER of the two fires, and only when the snooze is still ahead of `now`.
        val snooze = syncState.batchSnoozeUntil
        // A snooze that lands inside a break is ignored (the break wins).
        trigger = if (snooze > now && !(breakEnd > now && snooze < breakEnd)) minOf(trigger, snooze) else trigger
        notificationUtils.scheduleBatchCheckInAlarm(quietDefer(trigger))
    }

    /** Every BATCH-habit occurrence still PENDING for the local day containing [atMillis]. */
    suspend fun unresolvedBatchOccurrencesFor(atMillis: Long): List<HabitOccurrence> {
        val date = DateTimeUtils.timestampToLocalDate(atMillis)
        val dayStart = DateTimeUtils.startOfDay(date)
        val dayEnd = DateTimeUtils.startOfDay(date.plusDays(1))
        val now = System.currentTimeMillis()
        val snoozedIds = db.itemSnoozeDao().getAll().filter { it.untilEpoch > now }.map { it.itemId }.toSet()
        val habits = db.habitDao().getActiveHabits().first().filter { it.id !in snoozedIds }
        if (habits.none { it.type == HabitType.BATCH }) return emptyList()
        val occs = db.habitOccurrenceDao()
            .getAllOccurrencesInTimeRange(dayStart, dayEnd - 1)
            .first()
        return unresolvedBatch(habits, occs, dayStart, dayEnd)
    }

    /** "Done" on the combined notification: resolve every unresolved BATCH occurrence for today. */
    suspend fun completeAllBatchToday() = syncMutex.withLock {
        val now = System.currentTimeMillis()
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-8): the whole-day mutation now runs in one
        // transaction — previously each occurrence's status update + event insert were separate
        // writes, so a mid-loop crash/kill could leave the day half-resolved (some occurrences
        // COMPLETED, others still PENDING with no matching event). The notification is only
        // cancelled after the transaction commits, so a failed/aborted batch never clears the
        // combined notification while leaving unresolved occurrences behind.
        db.withTransaction {
            for (occ in unresolvedBatchOccurrencesFor(now)) {
                db.habitOccurrenceDao().updateStatusResponded(occ.id, Occurrence.Status.COMPLETED.name, now)
                db.habitEventDao().insert(HabitEvent(occurrenceId = occ.id, action = Event.Action.COMPLETED, itemId = occ.habitId))  // v0.5.3 Phase 2 (A4)
            }
        }
        notificationUtils.cancelNotification(NotificationUtils.BATCH_NOTIFICATION_ID)
    }

    /** SB-1 fix (AUDIT_2026-09-16.md) — called from `fireBatch`'s `finally` once the alarm that
     *  just fired (whether the regular check-in or a snoozed one) has been handled, so a consumed
     *  snooze can never leak into a later `armBatchCheckInInternal` re-arm decision. */
    suspend fun clearBatchSnooze() = syncMutex.withLock {
        syncState.batchSnoozeUntil = 0L
    }

    /** Snooze on the combined notification: re-post after the global default interval. */
    suspend fun snoozeBatchCheckIn() = syncMutex.withLock {
        // During a global break nothing re-fires: drop the notification, leave the (arm-through) alarm.
        if ((db.appSettingsDao().getSettings()?.cooldownUntilEpoch ?: 0L) > System.currentTimeMillis()) {
            notificationUtils.cancelNotification(NotificationUtils.BATCH_NOTIFICATION_ID)
            return@withLock
        }
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-3): take syncMutex for symmetry with
        // completeAllBatchToday (both mutate the same batch-check-in state) and PERSIST the snooze
        // so a later armBatchCheckIn() call (from any syncAll() sweep) doesn't silently discard it.
        val minutes = (db.appSettingsDao().getSettings()?.defaultSnoozeMinutes ?: 10).coerceAtLeast(10)
        val snoozeUntil = System.currentTimeMillis() + minutes * 60_000L
        syncState.batchSnoozeUntil = snoozeUntil
        notificationUtils.cancelNotification(NotificationUtils.BATCH_NOTIFICATION_ID)
        notificationUtils.scheduleBatchCheckInAlarm(quietDefer(snoozeUntil))
    }

    /**
     * The detail-screen nav target `(itemType, itemId)` for a tapped notification's occurrence,
     * or null if the row is gone. `itemType` matches DetailViewModel's `"habit"` / `"food_med"`.
     */
    suspend fun detailTargetFor(occurrenceId: String, isHabit: Boolean): Pair<String, String>? =
        if (isHabit) {
            db.habitOccurrenceDao().getOccurrenceById(occurrenceId)?.let { "habit" to it.habitId }
        } else {
            db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId)?.let { "food_med" to it.taskId }
        }

    // ------------------------------------------------------------------ B-2 fix: bounded re-nag

    /** B-2 fix (AUDIT_2026-09-16.md) — called from `AlarmReceiver.fireHabit` before it re-arms a
     *  refire. Returns `true` when another refire may be armed; `false` when the chain must stop
     *  here, having already marked [occ] SKIPPED (same shape as the periodic stale sweep: status
     *  only, no event, no `responded_at` — this was never answered, so it is not a response). */
    suspend fun shouldRefireHabit(occ: HabitOccurrence): Boolean = syncMutex.withLock {
        if (occ.snoozeCount >= MAX_AUTO_REFIRES || System.currentTimeMillis() - occ.scheduledFor > STALE_AFTER_MS) {
            db.habitOccurrenceDao().autoSkipOccurrence(occ.id)
            false
        } else {
            db.habitOccurrenceDao().bumpSnooze(occ.id)
            true
        }
    }

    /** See [shouldRefireHabit] — identical contract, `food_med_occurrences` side. */
    suspend fun shouldRefireFoodMed(occ: FoodMedOccurrence): Boolean = syncMutex.withLock {
        if (occ.snoozeCount >= MAX_AUTO_REFIRES || System.currentTimeMillis() - occ.scheduledFor > STALE_AFTER_MS) {
            db.foodMedOccurrenceDao().autoSkipOccurrence(occ.id)
            false
        } else {
            db.foodMedOccurrenceDao().bumpSnooze(occ.id)
            true
        }
    }

    /** v0.5.2 §3: true when this food/med occurrence belongs to a JOURNAL task — the notification
     *  tap and the Today card both route to the journal page instead of the detail screen. */
    suspend fun isJournalOccurrence(occurrenceId: String): Boolean =
        db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId)
            ?.let { db.foodMedTaskDao().getTaskById(it.taskId)?.type == com.daybook.app.data.model.TaskType.JOURNAL } == true

    /** Journal-as-habit round: true when this HABIT occurrence belongs to a JOURNAL-type habit —
     *  the notification tap and Home/Detail both route to the chat/edit-form instead of a generic
     *  Complete/Skip card. Habit-side counterpart of [isJournalOccurrence]. */
    suspend fun isHabitJournalOccurrence(occurrenceId: String): Boolean =
        db.habitOccurrenceDao().getOccurrenceById(occurrenceId)
            ?.let { db.habitDao().getHabitById(it.habitId)?.type == HabitType.JOURNAL } == true

    // ------------------------------------------------------------------ resolve actions
    // Shared by the notification action receiver and the in-app "Today" screen so both
    // paths write the same rows / events and advance to the next occurrence identically.
    //
    // v0.5.3 Phase 2 (S17): the resolve/edit paths below never touch `scheduled_for`, and
    // `local_date` was written from it at insert time, so it stays correct without a rewrite here.
    // v0.5.3 Phase 2 (A4): every event insert below carries `itemId` = the owning habit/task id.

    suspend fun logFoodMed(
        occurrenceId: String,
        text: String,
        redFlag: com.daybook.app.data.model.RedFlag? = null,
        suspectedFood: String? = null,
        outsideFood: Boolean? = null,
        // Journal Mode edit-in-place: true when re-saving an already-resolved log. Belt-and-braces
        // — the status check below also catches a caller that forgets to pass it.
        isEdit: Boolean = false
    ): LogResult = syncMutex.withLock {
        val occ = db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId)
        // L3: dismiss the posted reminder *first*, ahead of every early-return and every DB write.
        // A row that is already resolved (answered in-app, double-tapped, stale-swept) must still
        // clear its shade notification; the old order left it posted forever.
        occ?.let { notificationUtils.cancelNotification(it.notificationId) }
        if (occ == null) {
            // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 9 (C-4): was a silent return@withLock — the
            // caller then unconditionally reported "saved".
            Log.w(TAG, "logFoodMed: no occurrence row for $occurrenceId")
            return@withLock LogResult.Rejected("That reminder is no longer available.")
        }
        // v0.5.4: FOOD logs carry an optional red-flag + suspected-trigger note. NONE is stored as
        // NULL so an unflagged log is indistinguishable from a pre-v0.5.4 row.
        val flagName = redFlag?.takeIf { it != com.daybook.app.data.model.RedFlag.NONE }?.name
        val suspected = suspectedFood?.trim()?.takeIf { it.isNotBlank() }
        // v0.5.2 build 8: true -> true; false/null -> null (unset == pre-build-8 row).
        val outside = outsideFood?.takeIf { it }

        // Journal Mode edit-in-place: an already-resolved occurrence is being re-saved. Update the
        // payload columns only; leave responded_at / status alone; append NO event; do NOT re-run
        // the finish/arm dance (this slot's alarm is long gone, the next slot is already armed).
        if (isFoodMedEdit(occ.status, isEdit)) {
            db.foodMedOccurrenceDao().editFoodResponse(occurrenceId, text, flagName, suspected, outside)
            return@withLock LogResult.Success
        }

        db.foodMedOccurrenceDao()
            .logFoodResponse(occurrenceId, text, flagName, suspected, outside, System.currentTimeMillis())
        db.foodMedEventDao().insert(FoodMedEvent(occurrenceId = occurrenceId, action = Event.Action.REPLIED, itemId = occ.taskId))  // v0.5.3 Phase 2 (A4)
        finishFoodMed(occ.id, occ.taskId, occ.notificationId)
        LogResult.Success
    }

    /**
     * LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 12 (N-7): the notification-Reply-specific entry point.
     * `isFoodMedEdit(status, callerSaysEdit) = callerSaysEdit || status != PENDING` is correctly
     * generic for every in-app caller (an already-resolved row reopened in the editable form IS an
     * edit) — but the reply action always passes `isEdit=false`, and that same generic predicate
     * still routes it into the edit-in-place branch the instant `status` is no longer PENDING,
     * silently overwriting an already-answered reminder with whatever text arrives from a stale/
     * duplicate notification action. This checks PENDING status *before* calling [logFoodMed] at
     * all, so a reply on an already-resolved occurrence is a deliberate no-op instead — the general
     * [isFoodMedEdit] predicate itself is unchanged for every other caller.
     */
    suspend fun logFoodMedFromNotificationReply(occurrenceId: String, text: String): LogResult {
        val occ = db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId)
            ?: return LogResult.Rejected("That reminder is no longer available.")
        if (occ.status != Occurrence.Status.PENDING) return LogResult.AlreadyResolved
        return logFoodMed(occurrenceId, text, isEdit = false)
    }

    /** v0.5.4 Phase 2 (D3): JOURNAL reply — modelled on [logFoodMed]. [text] is the newline-joined
     *  non-blank answers; [qaJson] is the ordered `[{"q":…,"a":…}]` snapshot (now the unbounded
     *  field). `description` is retired for journals — the DAO sets it NULL. */
    suspend fun logJournal(
        occurrenceId: String,
        text: String,
        qaJson: String?,
        isEdit: Boolean = false   // Journal Mode edit-in-place — see [logFoodMed].
    ): LogResult = syncMutex.withLock {
        val occ = db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId)
        occ?.let { notificationUtils.cancelNotification(it.notificationId) }   // L3: cancel FIRST
        if (occ == null) {
            // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 9 (C-4) — see logFoodMed's identical guard.
            Log.w(TAG, "logJournal: no occurrence row for $occurrenceId")
            return@withLock LogResult.Rejected("That reminder is no longer available.")
        }
        // v0.5.4 Phase 2 (S9): cap the only unbounded field at the input layer (pasted, not typed).
        val qa = qaJson?.take(MAX_JOURNAL_CHARS)?.takeIf { it.isNotBlank() }

        if (isFoodMedEdit(occ.status, isEdit)) {
            db.foodMedOccurrenceDao().editJournalResponse(occurrenceId, text, qa)
            return@withLock LogResult.Success
        }

        db.foodMedOccurrenceDao().logJournalResponse(
            occurrenceId, text, qa, System.currentTimeMillis()
        )
        db.foodMedEventDao().insert(FoodMedEvent(occurrenceId = occurrenceId, action = Event.Action.REPLIED, itemId = occ.taskId))  // v0.5.3 Phase 2 (A4)
        finishFoodMed(occ.id, occ.taskId, occ.notificationId)
        LogResult.Success
    }

    suspend fun skipFoodMed(occurrenceId: String) = syncMutex.withLock {
        val occ = db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId)
        occ?.let { notificationUtils.cancelNotification(it.notificationId) }
        if (occ == null) return@withLock
        db.foodMedOccurrenceDao().updateStatusResponded(occurrenceId, Occurrence.Status.SKIPPED.name, System.currentTimeMillis())
        db.foodMedEventDao().insert(FoodMedEvent(occurrenceId = occurrenceId, action = Event.Action.SKIPPED, itemId = occ.taskId))  // v0.5.3 Phase 2 (A4)
        finishFoodMed(occ.id, occ.taskId, occ.notificationId)
    }

    suspend fun snoozeFoodMed(occurrenceId: String) = syncMutex.withLock {
        val occ = db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId) ?: return@withLock
        db.foodMedOccurrenceDao().bumpSnooze(occurrenceId)
        db.foodMedEventDao().insert(FoodMedEvent(occurrenceId = occurrenceId, action = Event.Action.USER_SNOOZED, itemId = occ.taskId))  // v0.5.3 Phase 2 (A4)
        val task = db.foodMedTaskDao().getTaskById(occ.taskId)
        // Floor at 10 min: Doze rate-limits setExactAndAllowWhileIdle to ~one per app per ~10 min.
        val snoozeMs = (task?.snoozeIntervalMinutes ?: 10).coerceAtLeast(10) * 60_000L
        notificationUtils.cancelNotification(occ.notificationId)
        // A break or item snooze that is active now owns the schedule: no re-fire inside it.
        if (suppressedUntilFor(occ.taskId) > 0L) return@withLock
        notificationUtils.scheduleReminderAlarm(occ.id, occ.notificationId, isHabit = false, triggerAtMillis = quietDefer(System.currentTimeMillis() + snoozeMs), isRefire = true)
    }

    private suspend fun finishFoodMed(occurrenceId: String, taskId: String, notificationId: Int) {
        notificationUtils.cancelNotification(notificationId)
        notificationUtils.cancelReminderAlarm(occurrenceId, notificationId, isHabit = false)
        // v0.5.1 §G: allowCatchup = false. Resolving this occurrence must arm the *next scheduled*
        // one — not immediately re-fire a different overdue slot 5 s from now, which is what made
        // an answered reminder look like it never cleared.
        armNextTaskInternal(taskId, allowCatchup = false)
        // Belt and braces: cancel again after the arm, so no ordering can leave a post-after-cancel.
        notificationUtils.cancelNotification(notificationId)
    }

    suspend fun completeHabit(occurrenceId: String) = resolveHabit(occurrenceId, Occurrence.Status.COMPLETED, Event.Action.COMPLETED)
    suspend fun skipHabit(occurrenceId: String) = resolveHabit(occurrenceId, Occurrence.Status.SKIPPED, Event.Action.SKIPPED)

    private suspend fun resolveHabit(occurrenceId: String, status: Occurrence.Status, event: Event.Action) = syncMutex.withLock {
        val occ = db.habitOccurrenceDao().getOccurrenceById(occurrenceId)
        // L3: cancel ahead of the early-return / the writes — see logFoodMed.
        occ?.let { notificationUtils.cancelNotification(it.notificationId) }
        if (occ == null) return@withLock
        db.habitOccurrenceDao().updateStatusResponded(occurrenceId, status.name, System.currentTimeMillis())
        db.habitEventDao().insert(HabitEvent(occurrenceId = occurrenceId, action = event, itemId = occ.habitId))  // v0.5.3 Phase 2 (A4)
        notificationUtils.cancelReminderAlarm(occ.id, occ.notificationId, isHabit = true)
        // v0.5.1 §G — see finishFoodMed.
        armNextHabitInternal(occ.habitId, allowCatchup = false)
        notificationUtils.cancelNotification(occ.notificationId)
    }

    /**
     * Journal-as-habit round: a Journal habit's chat/edit-form reply — modelled on [logJournal] but
     * on the habit side, using the Phase 1 `HabitOccurrenceDao` methods. [qaJson] is the ordered
     * `[{"q":…,"a":…}]` snapshot; there is no separate `response_text` column on `HabitOccurrence`
     * (see Phase 1's DataModel note) — any "preview text" a caller wants is derived from
     * `JournalQa.decode(qaJson)` at render time, not persisted a second time.
     */
    suspend fun logHabitJournal(occurrenceId: String, qaJson: String?, isEdit: Boolean = false): LogResult = syncMutex.withLock {
        val occ = db.habitOccurrenceDao().getOccurrenceById(occurrenceId)
        occ?.let { notificationUtils.cancelNotification(it.notificationId) }   // L3: cancel FIRST
        if (occ == null) {
            // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 9 (C-4) — see logFoodMed's identical guard.
            Log.w(TAG, "logHabitJournal: no occurrence row for $occurrenceId")
            return@withLock LogResult.Rejected("That reminder is no longer available.")
        }
        val qa = qaJson?.take(MAX_JOURNAL_CHARS)?.takeIf { it.isNotBlank() }

        if (isFoodMedEdit(occ.status, isEdit)) {
            db.habitOccurrenceDao().editJournalResponse(occurrenceId, qa)
            return@withLock LogResult.Success
        }

        db.habitOccurrenceDao().logJournalResponse(occurrenceId, qa, System.currentTimeMillis())
        db.habitEventDao().insert(HabitEvent(occurrenceId = occurrenceId, action = Event.Action.REPLIED, itemId = occ.habitId))
        // finish: mirrors finishFoodMed but on the habit side (cancel, cancel-alarm, arm-next-no-catchup)
        notificationUtils.cancelNotification(occ.notificationId)
        notificationUtils.cancelReminderAlarm(occ.id, occ.notificationId, isHabit = true)
        armNextHabitInternal(occ.habitId, allowCatchup = false)
        notificationUtils.cancelNotification(occ.notificationId)
        LogResult.Success
    }

    /** Draft auto-save (B1) — persists the in-progress chat answer snapshot without resolving the
     *  slot; a no-op if the occurrence has moved on (e.g. auto-skipped while the chat was open). */
    suspend fun saveHabitJournalDraft(occurrenceId: String, qaJson: String) {
        db.habitOccurrenceDao().saveJournalDraft(occurrenceId, qaJson.take(MAX_JOURNAL_CHARS))
    }

    suspend fun snoozeHabit(occurrenceId: String) = syncMutex.withLock {
        val occ = db.habitOccurrenceDao().getOccurrenceById(occurrenceId) ?: return@withLock
        db.habitOccurrenceDao().incrementSnooze(occurrenceId, System.currentTimeMillis())
        db.habitEventDao().insert(HabitEvent(occurrenceId = occurrenceId, action = Event.Action.USER_SNOOZED, itemId = occ.habitId))  // v0.5.3 Phase 2 (A4)
        val habit = db.habitDao().getHabitById(occ.habitId)
        val snoozeMs = (habit?.snoozeIntervalMinutes ?: 10).coerceAtLeast(10) * 60_000L
        notificationUtils.cancelNotification(occ.notificationId)
        // See snoozeFoodMed.
        if (suppressedUntilFor(occ.habitId) > 0L) return@withLock
        // Plan §8: an untimed habit never gets an alarm, not even a snooze one.
        if (habit != null && habitIsEffectivelyUntimed(habit.type, habit.isUntimed)) return@withLock
        notificationUtils.scheduleReminderAlarm(occ.id, occ.notificationId, isHabit = true, triggerAtMillis = quietDefer(System.currentTimeMillis() + snoozeMs), isRefire = true)
    }

    // ------------------------------------------------------------------ undo / revert (v0.5.3)

    /**
     * v0.5.3 undo. Reverts one occurrence to a blank PENDING state from the UI. Idempotent.
     *  - status -> PENDING, responded_at -> null, snooze_count -> 0 (habit)
     *    plus response_text -> "", description -> null (food/med)
     *  - the original COMPLETED/SKIPPED/REPLIED event row is LEFT in place (append-only history)
     *  - re-arm: only when the slot is today or in the future. A past slot must not acquire an
     *    alarm (it becomes "Missed"/backfillable again) — same rule as backfill.
     */
    suspend fun revertHabit(occurrenceId: String) = syncMutex.withLock {
        val occ = db.habitOccurrenceDao().getOccurrenceById(occurrenceId) ?: return@withLock
        notificationUtils.cancelNotification(occ.notificationId)
        db.habitOccurrenceDao().revertToPending(occurrenceId)
        if (revertShouldRearm(occ.scheduledFor, startOfTodayMillis())) syncHabitInternal(occ.habitId)
    }

    suspend fun revertFoodMed(occurrenceId: String) = syncMutex.withLock {
        val occ = db.foodMedOccurrenceDao().getOccurrenceById(occurrenceId) ?: return@withLock
        notificationUtils.cancelNotification(occ.notificationId)
        db.foodMedOccurrenceDao().revertToPending(occurrenceId)
        if (revertShouldRearm(occ.scheduledFor, startOfTodayMillis())) syncTaskInternal(occ.taskId)
    }

    private fun startOfTodayMillis(): Long =
        LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    // ------------------------------------------------------------------ §9 past-day backfill (v0.5.2)

    private fun monthResident(date: LocalDate): Boolean =
        cloudSyncProvider.get().isMonthResident(YearMonth.from(date).toString())

    /**
     * Resolves an arbitrary past slot for [habitId], creating the occurrence row on demand when
     * none exists. Never arms, cancels, or posts anything — a past slot has no alarm and must not
     * acquire one. Written terminal-in-one-transaction: a row that was briefly PENDING could be
     * caught by `skipStaleForHabit` and silently overwritten.
     */
    // BUG_AUDIT_REPORT.md §1.4 fix: used to return Unit with three silent `return@withLock` early
    // exits, so `completeItem`/`skipItem` in HomeViewModel could never tell a rejection from a
    // save. Now returns LogResult like its two siblings (backfillHabitJournal, backfillFoodMed).
    suspend fun backfillHabit(
        habitId: String,
        slotMillis: Long,
        status: Occurrence.Status,
        action: Event.Action
    ): LogResult = syncMutex.withLock {
        val habit = db.habitDao().getHabitById(habitId)
            ?: return@withLock LogResult.Rejected("That habit no longer exists.")
        val date = DateTimeUtils.timestampToLocalDate(slotMillis)
        if (!canBackfill(date, LocalDate.now(), habit.createdAt, habit.activeDaysJson, habit.isArchived)) {
            Log.w(TAG, "backfillHabit($habitId, $slotMillis): rejected by canBackfill")
            return@withLock LogResult.Rejected("That date can't be logged for this habit.")
        }
        if (!monthResident(date)) {
            Log.w(TAG, "backfillHabit($habitId, $slotMillis): month not resident — refusing")
            return@withLock LogResult.Rejected("That month isn't loaded yet — connect and retry.")
        }
        val id = occId(habitId, slotMillis)
        val now = System.currentTimeMillis()
        db.withTransaction {
            val existing = db.habitOccurrenceDao().getOccurrenceById(id)
            if (existing == null) {
                db.habitOccurrenceDao().insertAll(
                    HabitOccurrence(
                        id = id, habitId = habitId, scheduledFor = slotMillis,
                        status = status, respondedAt = now,
                        notificationId = notificationIds.next(),
                        localDate = date.toString()   // v0.5.3 Phase 2 (S17) — `date` computed above
                    )
                )
            } else {
                db.habitOccurrenceDao().updateStatusResponded(id, status.name, now)
            }
            // v0.5.3 Phase 2 (A4): denormalise the owning habit id onto the event.
            db.habitEventDao().insert(HabitEvent(occurrenceId = id, action = action, itemId = habitId))
        }
        LogResult.Success
    }

    /**
     * Journal-as-habit round: habit-side counterpart of [backfillHabit] combined with
     * [backfillFoodMed]'s LOGGED branch — resolves a missed past Journal-habit slot, creating the
     * occurrence row on demand. Never arms/cancels anything (past slots have no alarm), exactly
     * like every other backfill path. Re-opening an ALREADY-backfilled (LOGGED) slot is an edit —
     * routes through [HabitOccurrenceDao.editJournalResponse], appending no duplicate event.
     */
    suspend fun backfillHabitJournal(habitId: String, slotMillis: Long, qaJson: String?): LogResult = syncMutex.withLock {
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 9 (C-4): every early return below used to be a
        // silent no-op — the caller then unconditionally reported "saved" over data that was
        // actually dropped.
        val habit = db.habitDao().getHabitById(habitId)
            ?: return@withLock LogResult.Rejected("That habit no longer exists.")
        val date = DateTimeUtils.timestampToLocalDate(slotMillis)
        if (!canBackfill(date, LocalDate.now(), habit.createdAt, habit.activeDaysJson, habit.isArchived)) {
            Log.w(TAG, "backfillHabitJournal($habitId, $slotMillis): rejected by canBackfill")
            return@withLock LogResult.Rejected("That date can't be logged for this habit.")
        }
        if (!monthResident(date)) {
            Log.w(TAG, "backfillHabitJournal($habitId, $slotMillis): month not resident — refusing")
            return@withLock LogResult.Rejected("That month isn't loaded yet — connect and retry.")
        }
        val id = occId(habitId, slotMillis)
        val now = System.currentTimeMillis()
        val qa = qaJson?.take(MAX_JOURNAL_CHARS)?.takeIf { it.isNotBlank() }
        db.withTransaction {
            val existing = db.habitOccurrenceDao().getOccurrenceById(id)
            val isBackfillEdit = existing != null && existing.status != Occurrence.Status.PENDING
            if (existing == null) {
                db.habitOccurrenceDao().insertAll(
                    HabitOccurrence(
                        id = id, habitId = habitId, scheduledFor = slotMillis,
                        status = Occurrence.Status.LOGGED, qaJson = qa, respondedAt = now,
                        notificationId = notificationIds.next(), localDate = date.toString()
                    )
                )
            } else if (isBackfillEdit) {
                db.habitOccurrenceDao().editJournalResponse(id, qa)
            } else {
                db.habitOccurrenceDao().logJournalResponse(id, qa, now)
            }
            if (!isBackfillEdit) {
                db.habitEventDao().insert(HabitEvent(occurrenceId = id, action = Event.Action.REPLIED, itemId = habitId))
            }
        }
        LogResult.Success
    }

    /** Intake / journal counterpart. [qaJson] is non-null only for a JOURNAL task (the ordered
     *  `[{"q":…,"a":…}]` snapshot — v0.5.4 Phase 2); [redFlag]/[suspectedFood] are only set for a
     *  FOOD task's retroactive inline log (v0.5.4). */
    suspend fun backfillFoodMed(
        taskId: String,
        slotMillis: Long,
        status: Occurrence.Status,
        text: String,
        qaJson: String? = null,
        action: Event.Action,
        redFlag: com.daybook.app.data.model.RedFlag? = null,
        suspectedFood: String? = null,
        outsideFood: Boolean? = null
    ): LogResult = syncMutex.withLock {
        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 9 (C-4) — see backfillHabitJournal's identical note.
        val task = db.foodMedTaskDao().getTaskById(taskId)
            ?: return@withLock LogResult.Rejected("That reminder no longer exists.")
        val date = DateTimeUtils.timestampToLocalDate(slotMillis)
        if (!canBackfill(date, LocalDate.now(), task.createdAt, task.activeDaysJson, task.isArchived)) {
            Log.w(TAG, "backfillFoodMed($taskId, $slotMillis): rejected by canBackfill")
            return@withLock LogResult.Rejected("That date can't be logged for this reminder.")
        }
        if (!monthResident(date)) {
            Log.w(TAG, "backfillFoodMed($taskId, $slotMillis): month not resident — refusing")
            return@withLock LogResult.Rejected("That month isn't loaded yet — connect and retry.")
        }
        val id = occId(taskId, slotMillis)
        val now = System.currentTimeMillis()
        val flagName = redFlag?.takeIf { it != com.daybook.app.data.model.RedFlag.NONE }?.name
        val suspected = suspectedFood?.trim()?.takeIf { it.isNotBlank() }
        val outside = outsideFood?.takeIf { it }
        // v0.5.4 Phase 2 (S9): cap the qa_json blob at the input layer. `description` is retired.
        val qa = qaJson?.take(MAX_JOURNAL_CHARS)?.takeIf { it.isNotBlank() }
        db.withTransaction {
            val existing = db.foodMedOccurrenceDao().getOccurrenceById(id)
            // Journal Mode edit-in-place: a backfilled slot that is already resolved is being
            // re-saved. Update the payload columns only — keep the original responded_at, append
            // NO event (the append-only history already holds the first REPLIED row).
            val isBackfillEdit = existing != null &&
                existing.status != Occurrence.Status.PENDING &&
                status == Occurrence.Status.LOGGED
            if (existing == null) {
                db.foodMedOccurrenceDao().insertAll(
                    FoodMedOccurrence(
                        id = id, taskId = taskId, scheduledFor = slotMillis,
                        status = status,
                        responseText = text,
                        description = null,   // v0.5.4 Phase 2 (D3): retired for journals
                        qaJson = qa,
                        redFlag = redFlag?.takeIf { it != com.daybook.app.data.model.RedFlag.NONE },
                        suspectedFood = suspected,
                        outsideFood = outside,
                        respondedAt = now,
                        notificationId = notificationIds.next(),
                        localDate = date.toString()   // v0.5.3 Phase 2 (S17) — `date` computed above
                    )
                )
            } else if (isBackfillEdit) {
                if (flagName != null || suspected != null || outside != null) {
                    db.foodMedOccurrenceDao().editFoodResponse(id, text, flagName, suspected, outside)
                } else {
                    db.foodMedOccurrenceDao().editJournalResponse(id, text, qa)
                }
            } else {
                if (status == Occurrence.Status.LOGGED) {
                    db.foodMedOccurrenceDao().logJournalResponse(id, text, qa, now)
                    if (flagName != null || suspected != null || outside != null) {
                        db.foodMedOccurrenceDao().logFoodResponse(id, text, flagName, suspected, outside, now)
                    }
                } else {
                    db.foodMedOccurrenceDao().updateStatusResponded(id, status.name, now)
                }
            }
            if (!isBackfillEdit) {
                // v0.5.3 Phase 2 (A4): denormalise the owning task id onto the event.
                db.foodMedEventDao().insert(FoodMedEvent(occurrenceId = id, action = action, itemId = taskId))
            }
        }
        LogResult.Success
    }
}

/**
 * v0.5.3 Phase 1 (S9): hard cap for the unbounded journal string in a month payload. Not reachable
 * by typing; is by pasting. Enforced at every input site ([OccurrenceScheduler.logJournal],
 * [OccurrenceScheduler.backfillFoodMed], [com.daybook.app.ui.journal.journalQaPayload]).
 *
 * v0.5.4 Phase 2 (S9): this now caps the `qa_json` blob total, not the retired `description` field.
 * Value unchanged (32_000).
 */
internal const val MAX_JOURNAL_CHARS = 32_000

/**
 * v0.5.2 §9 / SD-i. A past date may be backfilled for an item when all three hold:
 *   - it is not in the future (today counts as normal, not backfill);
 *   - it is on or after the item's creation date (you cannot log what did not exist);
 *   - the item's schedule covers that weekday (empty activeDaysJson = every day);
 *   - and the item is not archived.
 */
internal fun canBackfill(
    date: LocalDate,
    today: LocalDate,
    createdAtMillis: Long,
    activeDaysJson: String,
    isArchived: Boolean
): Boolean {
    if (isArchived) return false
    if (date.isAfter(today)) return false
    if (date.isBefore(DateTimeUtils.timestampToLocalDate(createdAtMillis))) return false
    return DateTimeUtils.isDateActive(date, activeDaysJson)
}

/**
 * v0.5.3 undo — pure decision: after reverting an occurrence to PENDING, may it re-acquire an
 * alarm? Only when the slot is today or in the future. A past slot must stay alarm-less (it
 * becomes "Missed"/backfillable again) — the same rule the backfill path uses.
 */
internal fun revertShouldRearm(scheduledFor: Long, startOfTodayMillis: Long): Boolean =
    scheduledFor >= startOfTodayMillis

/**
 * Journal Mode edit-in-place — pure decision: re-saving a food/med or journal occurrence updates it
 * in place (no new event, keep responded_at, no alarm re-arm) exactly when it is already resolved
 * OR the caller explicitly says so.
 */
internal fun isFoodMedEdit(status: Occurrence.Status, callerSaysEdit: Boolean): Boolean =
    callerSaysEdit || status != Occurrence.Status.PENDING

/**
 * v0.5.2 — pure decision: "which BATCH occurrences are still unresolved within [dayStart, dayEnd)".
 * Top-level so it is unit-testable without a Room instance. This is the pre-completion suppression
 * rule and SD-e ("post nothing when empty") expressed as a function:
 *  - only BATCH, non-archived habits' occurrences count;
 *  - only PENDING (anything already ticked on the Today card is excluded);
 *  - only the given local day's window.
 */
internal fun unresolvedBatch(
    habits: List<Habit>,
    occurrences: List<HabitOccurrence>,
    dayStart: Long,
    dayEnd: Long
): List<HabitOccurrence> {
    val batchIds = habits.filter { it.type == HabitType.BATCH && !it.isArchived }.mapTo(HashSet()) { it.id }
    return occurrences.filter {
        it.habitId in batchIds && it.status == Occurrence.Status.PENDING &&
            it.scheduledFor >= dayStart && it.scheduledFor < dayEnd
    }
}
