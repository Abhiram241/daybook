package com.daybook.app.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** Pure break/snooze decisions, all driven by explicit "now" values (a fake clock). */
@OptIn(ExperimentalCoroutinesApi::class)
class BreakLogicTest {

    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId = utc): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    // ---------------------------------------------------------------- suppressedUntil

    @Test fun suppressed_noneActive_isZero() {
        assertEquals(0L, suppressedUntil(0L, 0L, 1_000L))
    }

    @Test fun suppressed_globalOnly() {
        assertEquals(5_000L, suppressedUntil(5_000L, 0L, 1_000L))
    }

    @Test fun suppressed_itemOnly() {
        assertEquals(7_000L, suppressedUntil(0L, 7_000L, 1_000L))
    }

    @Test fun suppressed_bothActive_takesLater() {
        assertEquals(9_000L, suppressedUntil(5_000L, 9_000L, 1_000L))
        assertEquals(9_000L, suppressedUntil(9_000L, 5_000L, 1_000L))
    }

    @Test fun suppressed_itemEarlierThanGlobal_stillGlobal() {
        assertEquals(9_000L, suppressedUntil(9_000L, 2_000L, 1_000L))
    }

    @Test fun suppressed_endingExactlyNow_isOver() {
        assertEquals(0L, suppressedUntil(1_000L, 1_000L, 1_000L))
    }

    @Test fun suppressed_expiredWindowIgnored_otherStillCounts() {
        assertEquals(8_000L, suppressedUntil(500L, 8_000L, 1_000L))
    }

    @Test fun suppressed_negativeValuesAreNotActive() {
        assertEquals(0L, suppressedUntil(-5L, -1L, 0L))
    }

    // ---------------------------------------------------------------- clamp

    @Test fun clamp_days() {
        assertEquals(1, clampBreakDays(0))
        assertEquals(1, clampBreakDays(-4))
        assertEquals(7, clampBreakDays(7))
        assertEquals(30, clampBreakDays(31))
        assertEquals(30, clampBreakDays(Int.MAX_VALUE))
    }

    // ---------------------------------------------------------------- breakSkipWindow

    @Test fun window_notStarted_isNull() {
        assertNull(breakSkipWindow(0L, 10 * DAY_MS, 5 * DAY_MS))
        assertNull(breakSkipWindow(1L, 0L, 5 * DAY_MS))
    }

    @Test fun window_startInFuture_isNull() {
        assertNull(breakSkipWindow(start = 10 * DAY_MS, until = 20 * DAY_MS, now = 5 * DAY_MS))
    }

    @Test fun window_midBreak_endsAtNow() {
        val w = breakSkipWindow(start = 2 * DAY_MS, until = 9 * DAY_MS, now = 4 * DAY_MS)!!
        assertEquals(2 * DAY_MS, w.fromMs)
        assertEquals(4 * DAY_MS, w.toMs)
    }

    @Test fun window_afterEnd_endsAtUntil() {
        val w = breakSkipWindow(start = 2 * DAY_MS, until = 9 * DAY_MS, now = 50 * DAY_MS)!!
        assertEquals(9 * DAY_MS, w.toMs)
    }

    @Test fun window_clampedTo31Days() {
        val w = breakSkipWindow(start = 1L, until = 200 * DAY_MS, now = 200 * DAY_MS)!!
        assertEquals(31 * DAY_MS, w.toMs - w.fromMs)
    }

    @Test fun window_notBeforeItemCreation() {
        val w = breakSkipWindow(start = DAY_MS, until = 9 * DAY_MS, now = 9 * DAY_MS, notBefore = 6 * DAY_MS)!!
        assertEquals(6 * DAY_MS, w.fromMs)
    }

    @Test fun window_itemCreatedAfterEnd_isNull() {
        assertNull(breakSkipWindow(start = DAY_MS, until = 9 * DAY_MS, now = 20 * DAY_MS, notBefore = 15 * DAY_MS))
    }

    // ---------------------------------------------------------------- nextCheckinAtOrAfter

    @Test fun checkin_beforeToday_isToday() {
        val from = at(2026, 11, 9, 8, 0)
        assertEquals(at(2026, 11, 9, 21, 0), nextCheckinAtOrAfter(from, "21:00", utc))
    }

    @Test fun checkin_afterToday_isTomorrow() {
        val from = at(2026, 11, 9, 22, 0)
        assertEquals(at(2026, 11, 10, 21, 0), nextCheckinAtOrAfter(from, "21:00", utc))
    }

    @Test fun checkin_exactlyAtBoundary_isThatInstant() {
        val from = at(2026, 11, 9, 21, 0)
        assertEquals(from, nextCheckinAtOrAfter(from, "21:00", utc))
    }

    @Test fun checkin_garbledOrNull_fallsBackTo2100() {
        val from = at(2026, 11, 9, 8, 0)
        assertEquals(at(2026, 11, 9, 21, 0), nextCheckinAtOrAfter(from, "banana", utc))
        assertEquals(at(2026, 11, 9, 21, 0), nextCheckinAtOrAfter(from, null, utc))
    }

    @Test fun checkin_dstGapDay_landsAtOrAfterRequestedWallTime() {
        // 2026-03-08 02:30 does not exist in New York; the result must still be at/after `from`.
        val ny = ZoneId.of("America/New_York")
        val from = at(2026, 3, 8, 0, 0, ny)
        val r = nextCheckinAtOrAfter(from, "02:30", ny)
        assertTrue(r >= from)
        assertTrue(r - from < 3 * 3_600_000L)
    }

    // ---------------------------------------------------------------- slotsBetween

    @Test fun slots_everyDay_multipleTimes() {
        val r = slotsBetween("08:00,20:00", "", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 10), utc)
        assertEquals(listOf(at(2026, 11, 9, 8, 0), at(2026, 11, 9, 20, 0), at(2026, 11, 10, 8, 0), at(2026, 11, 10, 20, 0)), r)
    }

    @Test fun slots_activeDaysFilter() {
        // 2026-11-09 is a Monday.
        val r = slotsBetween("08:00", "TUESDAY", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 11), utc)
        assertEquals(listOf(at(2026, 11, 10, 8, 0)), r)
    }

    @Test fun slots_emptyTimes_isEmpty() {
        assertTrue(slotsBetween("", "", LocalDate.of(2026, 11, 9), LocalDate.of(2026, 11, 12), utc).isEmpty())
    }

    @Test fun slots_fromAfterTo_isEmpty() {
        assertTrue(slotsBetween("08:00", "", LocalDate.of(2026, 11, 10), LocalDate.of(2026, 11, 9), utc).isEmpty())
    }

    @Test fun slots_sevenDayWindowMatchesOldShape() {
        val today = LocalDate.of(2026, 11, 9)
        val r = slotsBetween("09:00", "", today, today.plusDays(6), utc)
        assertEquals(7, r.size)
        assertEquals(at(2026, 11, 15, 9, 0), r.last())
    }

    // ---------------------------------------------------------------- slotsToMint

    @Test fun mint_onlyInsideWindowAndNotExisting() {
        val w = SkipWindow(100L, 400L)
        val slots = listOf(50L, 100L, 200L, 399L, 400L, 500L)
        assertEquals(listOf(100L, 399L), slotsToMint(slots, w, existingScheduled = setOf(200L)))
    }

    // ---------------------------------------------------------------- misc

    @Test fun earliestEnd_picksSmallestPositive() {
        assertEquals(0L, earliestBreakEnd(0L, emptyList()))
        assertEquals(5L, earliestBreakEnd(9L, listOf(5L, 0L, 7L)))
        assertEquals(9L, earliestBreakEnd(9L, listOf(0L)))
        assertEquals(3L, earliestBreakEnd(0L, listOf(3L)))
    }

    @Test fun expiryDelay_neverNegative_addsCushion() {
        assertEquals(10_000L, expiryDelayMs(untilMs = 15_000L, now = 10_000L))
        assertEquals(5_000L, expiryDelayMs(untilMs = 1L, now = 10_000L))
    }

    // ---------------------------------------------------------------- ticker (virtual time)

    @Test fun ticker_emitsActiveThenZeroAtEnd() = runTest {
        val stored = MutableStateFlow(10_000L)
        val seen = ArrayList<Long>()
        val job = launch { activeUntilFlow(stored) { testScheduler.currentTime }.toList(seen) }
        advanceTimeBy(9_000L); testScheduler.runCurrent()
        assertEquals(listOf(10_000L), seen)
        advanceTimeBy(1_001L); testScheduler.runCurrent()
        assertEquals(listOf(10_000L, 0L), seen)
        job.cancel()
    }

    @Test fun ticker_clearEarlyEmitsZeroOnce_noLateEmission() = runTest {
        val stored = MutableStateFlow(60_000L)
        val seen = ArrayList<Long>()
        val job = launch { activeUntilFlow(stored) { testScheduler.currentTime }.toList(seen) }
        advanceTimeBy(1_000L); testScheduler.runCurrent()
        stored.value = 0L
        testScheduler.runCurrent()
        advanceTimeBy(120_000L); testScheduler.runCurrent()
        assertEquals(listOf(60_000L, 0L), seen)
        job.cancel()
    }

    @Test fun ticker_alreadyExpiredEmitsZeroOnly() = runTest {
        val seen = ArrayList<Long>()
        val job = launch { activeUntilFlow(MutableStateFlow(500L)) { 1_000L }.toList(seen) }
        testScheduler.runCurrent()
        assertEquals(listOf(0L), seen)
        job.cancel()
    }
}
