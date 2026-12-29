package com.daybook.app.data

import com.daybook.app.data.model.DayOfWeek
import com.daybook.app.data.model.HabitType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

/** Habits optional-time round (plan §8) — pure scheduler decisions for untimed habits. */
class UntimedHabitSchedulerTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 3, 2) // a Monday

    @Test fun untimedNeverArmsAlarm() {
        assertFalse(armsOwnAlarm(HabitType.INDIVIDUAL, isUntimed = true))
        assertFalse(armsOwnAlarm(HabitType.JOURNAL, isUntimed = true))
    }

    @Test fun timedStillArms() {
        assertTrue(armsOwnAlarm(HabitType.INDIVIDUAL, isUntimed = false))
        assertTrue(armsOwnAlarm(HabitType.JOURNAL, isUntimed = false))
        assertTrue(armsOwnAlarm(HabitType.INDIVIDUAL))
    }

    @Test fun batchAndStreakUnchangedRegardlessOfFlag() {
        assertFalse(armsOwnAlarm(HabitType.BATCH, isUntimed = false))
        assertFalse(armsOwnAlarm(HabitType.STREAK, isUntimed = false))
        assertFalse(habitIsEffectivelyUntimed(HabitType.BATCH, true))
        assertFalse(habitIsEffectivelyUntimed(HabitType.STREAK, true))
        assertTrue(habitIsEffectivelyUntimed(HabitType.INDIVIDUAL, true))
        assertTrue(habitIsEffectivelyUntimed(HabitType.JOURNAL, true))
        assertFalse(habitIsEffectivelyUntimed(HabitType.INDIVIDUAL, false))
    }

    @Test fun oneSentinelSlotPerDayAt2359() {
        val slots = untimedSlots(emptyList(), today, 7, zone)
        assertEquals(7, slots.size)
        assertEquals(slots.size, slots.toSet().size) // unique (habit_id, scheduled_for)
        assertTrue(slots.all { isUntimedSentinelMillis(it, zone) })
        val first = java.time.Instant.ofEpochMilli(slots[0]).atZone(zone)
        assertEquals(today, first.toLocalDate())
        assertEquals(23, first.hour); assertEquals(59, first.minute)
    }

    @Test fun activeDaysRespected() {
        val slots = untimedSlots(listOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), today, 7, zone)
        assertEquals(2, slots.size)
    }

    @Test fun resolvedDatesSkipped() {
        val slots = untimedSlots(emptyList(), today, 3, zone, skipDates = setOf("2026-03-02"))
        assertEquals(2, slots.size)
        assertEquals(today.plusDays(1), java.time.Instant.ofEpochMilli(slots[0]).atZone(zone).toLocalDate())
    }

    @Test fun sentinelDetectionIgnoresNormalTimes() {
        val nine = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli()
        assertFalse(isUntimedSentinelMillis(nine, zone))
    }

    @Test fun occurrenceIdMillisParses() {
        assertEquals(123L, occurrenceIdMillis("abc-def:123"))
        assertEquals(null, occurrenceIdMillis("abc"))
    }

    @Test fun staleIdsAreThoseOutsideSchedule() {
        val retire = pendingIdsOutsideSchedule(listOf("h:1", "h:2", "h:3"), setOf("h:2"))
        assertEquals(listOf("h:1", "h:3"), retire)
        assertTrue(pendingIdsOutsideSchedule(listOf("h:2"), setOf("h:2")).isEmpty())
    }
}
