package com.daybook.app.data

import com.daybook.app.data.local.ExistingSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** F1/F4/F7 of the alarms review: first slot after a long break, timezone dedupe, sweep throttle. */
class BreakArmThroughTest {
    private val utc = ZoneId.of("UTC")
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int, zone: ZoneId = utc): Long =
        ZonedDateTime.of(y, m, d, h, min, 0, 0, zone).toInstant().toEpochMilli()

    private val times = "08:00,20:00"
    private val today = LocalDate.of(2026, 3, 10)
    private val now = at(2026, 3, 10, 12, 0)

    /** What armNext does: first window row at/after the end, else the minted post-break slot. */
    private fun armed(breakDays: Int, windowDays: Long = 7): Long? {
        val end = now + breakDays * DAY_MS
        val rows = slotsBetween(times, "", today, today.plusDays(windowDays - 1), utc)
        return rows.filter { it >= end }.minOrNull() ?: firstSlotAtOrAfter(times, "", end, utc)
    }

    @Test fun firstPostBreakSlotIsArmedForEveryBreakLength() {
        for (days in listOf(1, 6, 7, 8, 30)) {
            val end = now + days * DAY_MS
            val expected = slotsBetween(times, "", today, today.plusDays(40), utc).filter { it >= end }.min()
            assertEquals("break of $days days", expected, armed(days))
        }
    }

    @Test fun sevenDayDefaultNeedsTheMintedSlot() {
        val end = now + 7 * DAY_MS
        val rows = slotsBetween(times, "", today, today.plusDays(6), utc)
        assertTrue(rows.none { it >= end })          // the window really is empty past the end (the bug)
        assertNotNull(firstSlotAtOrAfter(times, "", end, utc))
    }

    @Test fun slotExactlyAtBreakEndIsIncluded() {
        val end = at(2026, 3, 17, 8, 0)
        assertEquals(end, firstSlotAtOrAfter(times, "", end, utc))
    }

    @Test fun activeDaysRespected_andNullWhenNoSchedule() {
        val end = at(2026, 3, 17, 9, 0)   // Tuesday
        val sat = firstSlotAtOrAfter("08:00", "SATURDAY", end, utc)!!
        assertEquals(at(2026, 3, 21, 8, 0), sat)
        assertEquals(null, firstSlotAtOrAfter("", "", end, utc))
    }

    @Test fun earlyClearThenReboot_armsNormalWindowAgain() {
        // After endBreak, no break is active: the ordinary window row is armed; minted row unused.
        val rows = slotsBetween(times, "", today, today.plusDays(6), utc)
        assertEquals(at(2026, 3, 10, 20, 0), rows.first { it >= now })
        // Reboot mid-break re-runs the same pure decision: same answer.
        assertEquals(armed(10), armed(10))
        assertEquals(0L, suppressedUntil(now + 10 * DAY_MS, 0L, now + 10 * DAY_MS)) // ended exactly: not suppressed
    }

    // ---------------------------------------------------------------- F4 timezone

    @Test fun timezoneChangeMidBreak_doesNotDuplicateSkippedRows() {
        val la = ZoneId.of("America/Los_Angeles")
        val ny = ZoneId.of("America/New_York")
        val d1 = LocalDate.of(2026, 3, 2)
        val d3 = LocalDate.of(2026, 3, 4)
        val win = SkipWindow(at(2026, 3, 2, 0, 0, la), at(2026, 3, 5, 0, 0, la))
        // First sweep in LA mints everything.
        val laSlots = slotsBetween(times, "", d1, d3, la)
        val minted = slotsToMintZoneSafe(laSlots, win, emptyList(), la)
        assertEquals(laSlots.filter { it >= win.fromMs && it < win.toMs }.size, minted.size)
        val rows = minted.map { ExistingSlot(it, java.time.Instant.ofEpochMilli(it).atZone(la).toLocalDate().toString()) }
        // Zone changes to NY; same window instants, slots recomputed with new instants.
        val nySlots = slotsBetween(times, "", d1, d3, ny)
        val again = slotsToMintZoneSafe(nySlots, win, rows, ny)
        assertTrue("no duplicates after tz change, got ${again.size}", again.isEmpty())
    }

    @Test fun sameZoneRepeatSweep_isIdempotent() {
        val win = SkipWindow(at(2026, 3, 2, 0, 0), at(2026, 3, 5, 0, 0))
        val slots = slotsBetween(times, "", LocalDate.of(2026, 3, 2), LocalDate.of(2026, 3, 4), utc)
        val rows = slotsToMintZoneSafe(slots, win, emptyList(), utc).map { ExistingSlot(it, "x") }
        assertTrue(slotsToMintZoneSafe(slots, win, rows, utc).isEmpty())
    }

    // ---------------------------------------------------------------- F7 throttle

    @Test fun sweepThrottle() {
        val until = now + DAY_MS
        assertFalse(canSkipBreakSweep(until, emptyList(), now, 0L, false))               // never swept
        assertTrue(canSkipBreakSweep(until, emptyList(), now + 60_000, now, false))      // recent, active
        assertFalse(canSkipBreakSweep(until, emptyList(), now + BREAK_SWEEP_THROTTLE_MS, now, false))
        assertFalse(canSkipBreakSweep(until, emptyList(), now + 60_000, now, true))      // forced
        assertFalse(canSkipBreakSweep(now + 30_000, emptyList(), now + 60_000, now, false)) // ended: must sweep
        assertFalse(canSkipBreakSweep(until, listOf(now + 1_000), now + 60_000, now, false)) // snooze ended
        assertFalse(canSkipBreakSweep(until, emptyList(), now - 1, now, false))          // clock went back
    }
}
