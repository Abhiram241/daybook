package com.daybook.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The break sweep's decisions on an in-memory occurrence table: pending slots in the window become
 * SKIPPED, missing ones are minted as SKIPPED, everything else is untouched, and a second run
 * changes nothing (idempotence), at any later clock.
 */
class ReconcileDecisionTest {

    private val utc = ZoneId.of("UTC")
    private fun at(d: Int, h: Int): Long =
        ZonedDateTime.of(2026, 11, d, h, 0, 0, 0, utc).toInstant().toEpochMilli()

    private enum class St { PENDING, COMPLETED, SKIPPED }

    /** Mirror of what sweepHabit does against the DAO, on a map scheduledFor -> status. */
    private fun sweep(table: MutableMap<Long, St>, start: Long, until: Long, now: Long, times: String): Int {
        val w = breakSkipWindow(start, until, now) ?: return 0
        var changes = 0
        for ((k, v) in table.toMap()) {
            if (v == St.PENDING && k >= w.fromMs && k < w.toMs) { table[k] = St.SKIPPED; changes++ }
        }
        val slots = slotsBetween(
            times, "",
            java.time.Instant.ofEpochMilli(w.fromMs).atZone(utc).toLocalDate(),
            java.time.Instant.ofEpochMilli(w.toMs - 1).atZone(utc).toLocalDate(), utc
        )
        for (m in slotsToMint(slots, w, table.keys)) { table[m] = St.SKIPPED; changes++ }
        return changes
    }

    @Test fun secondRunWritesNothing() {
        val table = mutableMapOf(at(10, 9) to St.PENDING, at(11, 9) to St.COMPLETED)
        val start = at(10, 0); val until = at(13, 0); val now = at(14, 0)
        val first = sweep(table, start, until, now, "09:00")
        assertEquals(2, first)   // 10th pending -> skipped, 12th minted; 11th is COMPLETED and untouched
        assertEquals(St.COMPLETED, table[at(11, 9)])
        assertEquals(St.SKIPPED, table[at(10, 9)])
        assertEquals(St.SKIPPED, table[at(12, 9)])
        assertEquals(0, sweep(table, start, until, now, "09:00"))
        assertEquals(0, sweep(table, start, until, at(30, 0), "09:00"))
    }

    @Test fun slotsOutsideWindowUntouched() {
        val table = mutableMapOf(at(9, 9) to St.PENDING, at(13, 9) to St.PENDING)
        sweep(table, at(10, 0), at(13, 0), at(20, 0), "09:00")
        assertEquals(St.PENDING, table[at(9, 9)])
        assertEquals(St.PENDING, table[at(13, 9)])
    }

    @Test fun midBreakSweepStopsAtNow_thenEndCompletesIt() {
        val table = mutableMapOf<Long, St>()
        val start = at(10, 0); val until = at(14, 0)
        sweep(table, start, until, now = at(11, 12), times = "09:00")
        assertEquals(setOf(at(10, 9), at(11, 9)), table.keys)
        sweep(table, start, until, now = at(20, 0), times = "09:00")
        assertEquals(setOf(at(10, 9), at(11, 9), at(12, 9), at(13, 9)), table.keys)
        assertTrue(table.values.all { it == St.SKIPPED })
    }

    @Test fun endEarlySweepsOnlyElapsedPart() {
        val table = mutableMapOf<Long, St>()
        val start = at(10, 0); val declaredUntil = at(20, 0); val endNow = at(11, 12)
        // endBreak passes min(until, now) as the effective end.
        sweep(table, start, minOf(declaredUntil, endNow), endNow, "09:00")
        assertEquals(setOf(at(10, 9), at(11, 9)), table.keys)
    }

    @Test fun slotAtExactEndBelongsToTheResumedSchedule() {
        val table = mutableMapOf<Long, St>()
        sweep(table, at(10, 0), until = at(12, 9), now = at(30, 0), times = "09:00")
        assertTrue(at(12, 9) !in table)
        assertEquals(setOf(at(10, 9), at(11, 9)), table.keys)
    }

    @Test fun activeDaysAreRespected() {
        val monday = LocalDate.of(2026, 11, 9)
        val slots = slotsBetween("09:00", "MONDAY", monday, monday.plusDays(13), utc)
        assertEquals(2, slots.size)
    }
}
