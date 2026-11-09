package com.daybook.app.data

import com.daybook.app.data.local.ExistingSlot
import com.daybook.app.util.DateTimeUtils
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transformLatest
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/*
 * Pure (no Android, no Room) decision functions for the notification break and the per-item snooze.
 * They take every input as a parameter, including "now", so JVM tests drive them with a fake clock.
 * See BreakLogicTest.
 */

internal const val DAY_MS = 86_400_000L

/** A sweep never looks further back than this, however long the break was. */
internal const val MAX_BREAK_SWEEP_DAYS = 31L

/** Slider bounds for both the global break and a per-item snooze. */
internal const val MIN_BREAK_DAYS = 1
internal const val MAX_BREAK_DAYS = 30

internal fun clampBreakDays(days: Int): Int = days.coerceIn(MIN_BREAK_DAYS, MAX_BREAK_DAYS)

/**
 * The instant before which an item must stay silent: the later of the global break end and the
 * item's own snooze end, counting only windows still in the future. 0 = not suppressed.
 * A window ending exactly at [now] is over (the alarm that fires at its end must not be eaten).
 */
internal fun suppressedUntil(globalUntil: Long, itemUntil: Long, now: Long): Long {
    val g = if (globalUntil > now) globalUntil else 0L
    val i = if (itemUntil > now) itemUntil else 0L
    return maxOf(g, i)
}

/** Half-open `[fromMs, toMs)` range of scheduled times that count as "inside the break so far". */
internal data class SkipWindow(val fromMs: Long, val toMs: Long)

/**
 * The part of a break that has already happened and so can be swept to SKIPPED.
 * - `toMs` = min(now, until): never the future, never past the end.
 * - `fromMs` = max(start, toMs - 31 days, notBefore): bounded, and never before the item existed.
 * Returns null when the break was never started (start or until <= 0) or nothing is left to sweep.
 */
internal fun breakSkipWindow(start: Long, until: Long, now: Long, notBefore: Long = 0L): SkipWindow? {
    if (start <= 0L || until <= 0L) return null
    val to = minOf(now, until)
    val from = maxOf(start, to - MAX_BREAK_SWEEP_DAYS * DAY_MS, notBefore)
    return if (from < to) SkipWindow(from, to) else null
}

/**
 * First instant at or after [fromMs] that is a [hhmm] check-in time in [zone]. A garbled [hhmm]
 * falls back to 21:00. Used to arm the batch check-in for the first slot after a break ends.
 */
internal fun nextCheckinAtOrAfter(fromMs: Long, hhmm: String?, zone: ZoneId): Long {
    val time = runCatching { LocalTime.parse(hhmm) }.getOrDefault(LocalTime.of(21, 0))
    var date = java.time.Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
    repeat(4) {
        val candidate = date.atTime(time).atZone(zone).toInstant().toEpochMilli()
        if (candidate >= fromMs) return candidate
        date = date.plusDays(1)
    }
    return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
}

/**
 * Every slot instant for dates `[fromDate, toDate]` (inclusive) matching [timesJson] x
 * [activeDaysJson] (empty days = every day). [OccurrenceScheduler] uses it for the rolling window
 * and the break sweep, so there is one definition of "a slot".
 */
internal fun slotsBetween(
    timesJson: String,
    activeDaysJson: String,
    fromDate: LocalDate,
    toDate: LocalDate,
    zone: ZoneId
): List<Long> {
    val times = DateTimeUtils.jsonToTimes(timesJson)
    if (times.isEmpty()) return emptyList()
    val activeDays = DateTimeUtils.jsonToDays(activeDaysJson)
    val out = ArrayList<Long>()
    var date = fromDate
    while (!date.isAfter(toDate)) {
        if (activeDays.isEmpty() || activeDays.any { it.name == date.dayOfWeek.name }) {
            for (t in times) out += date.atTime(t).atZone(zone).toInstant().toEpochMilli()
        }
        date = date.plusDays(1)
    }
    return out
}

/**
 * Earliest end among the windows that are set (> 0), or 0 when none. Drives the expiry worker.
 * Windows already past still count: the worker then runs at once and the sweep clears them.
 */
internal fun earliestBreakEnd(globalUntil: Long, itemUntils: List<Long>): Long =
    (itemUntils + globalUntil).filter { it > 0L }.minOrNull() ?: 0L

/** Delay for the expiry worker: until the end plus a small cushion, never negative. */
internal fun expiryDelayMs(untilMs: Long, now: Long, cushionMs: Long = 5_000L): Long =
    (untilMs - now + cushionMs).coerceAtLeast(cushionMs)

/**
 * Slots inside [window] that have no occurrence row yet, i.e. the ones the sweep must create as
 * SKIPPED. Already-present rows (any status) are never touched, which is what makes the sweep
 * idempotent: a second run finds the rows the first run created and returns an empty list.
 */
internal fun slotsToMint(slots: List<Long>, window: SkipWindow, existingScheduled: Set<Long>): List<Long> =
    slots.filter { it >= window.fromMs && it < window.toMs && it !in existingScheduled }

/**
 * Turns a stream of stored break end times into the ACTIVE end time: emits the end while it is in
 * the future, then emits 0 by itself when [now] reaches it (no other database write needed), and
 * 0 for none/cleared. [now] is a parameter so tests use virtual time.
 */
internal fun activeUntilFlow(stored: Flow<Long>, now: () -> Long): Flow<Long> =
    stored.distinctUntilChanged().transformLatest { until ->
        val remaining = until - now()
        if (until > 0L && remaining > 0L) {
            emit(until)
            delay(remaining)
        }
        emit(0L)
    }.distinctUntilChanged()

/**
 * First slot at or after [fromMs] (e.g. the end of a break), looking up to [searchDays] days ahead.
 * The rolling occurrence window is only 7 days, so a break of 7+ days leaves no row at/after its
 * end; [OccurrenceScheduler] mints this one so the first post-break reminder is armed exactly.
 * Null when the schedule has no slot in range.
 */
internal fun firstSlotAtOrAfter(
    timesJson: String,
    activeDaysJson: String,
    fromMs: Long,
    zone: ZoneId,
    searchDays: Long = 14L
): Long? {
    val from = java.time.Instant.ofEpochMilli(fromMs).atZone(zone).toLocalDate()
    return slotsBetween(timesJson, activeDaysJson, from, from.plusDays(searchDays), zone)
        .filter { it >= fromMs }.minOrNull()
}

/**
 * Zone-independent variant of [slotsToMint]. A timezone change mid-break re-computes the same
 * wall-clock slots as different instants, so an exact-millis check would mint a second SKIPPED row
 * for a slot that already has one. Rows are matched by their stored local_date: for each date, the
 * missing slots are reduced by the number of rows that date already has which match no slot exactly
 * ("foreign" rows, i.e. the same slot recorded under the old zone).
 */
internal fun slotsToMintZoneSafe(
    slots: List<Long>,
    window: SkipWindow,
    existing: List<ExistingSlot>,
    zone: ZoneId
): List<Long> {
    val exact = existing.mapTo(HashSet()) { it.scheduledFor }
    val slotSet = slots.toHashSet()
    val missing = slots.filter { it >= window.fromMs && it < window.toMs && it !in exact }.sorted()
    if (missing.isEmpty()) return emptyList()
    val foreignPerDate = HashMap<String, Int>()
    for (e in existing) {
        if (e.scheduledFor in slotSet) continue
        val d = e.localDate ?: continue
        foreignPerDate[d] = (foreignPerDate[d] ?: 0) + 1
    }
    if (foreignPerDate.isEmpty()) return missing
    val out = ArrayList<Long>()
    val dropLeft = HashMap(foreignPerDate)
    for (m in missing) {
        val d = java.time.Instant.ofEpochMilli(m).atZone(zone).toLocalDate().toString()
        val left = dropLeft[d] ?: 0
        if (left > 0) dropLeft[d] = left - 1 else out += m
    }
    return out
}

/** Sweeps are throttled while a break is running; this is the minimum gap between two of them. */
internal const val BREAK_SWEEP_THROTTLE_MS = 10L * 60 * 1000

/**
 * True when a break/snooze sweep can be skipped: nothing ended (every set end is still ahead of
 * [now]), no forced end, and the last sweep was less than [BREAK_SWEEP_THROTTLE_MS] ago.
 */
internal fun canSkipBreakSweep(
    globalUntil: Long,
    itemUntils: List<Long>,
    now: Long,
    lastSweepAt: Long,
    forced: Boolean
): Boolean {
    if (forced || lastSweepAt <= 0L || now < lastSweepAt) return false
    val anyEnded = (itemUntils + globalUntil).any { it in 1..now }
    return !anyEnded && now - lastSweepAt < BREAK_SWEEP_THROTTLE_MS
}
