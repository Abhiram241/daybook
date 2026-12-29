package com.daybook.app.ui

import com.daybook.app.ui.components.scheduledCaption
import com.daybook.app.ui.components.scheduledTimeText
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduledTextTest {
    private val zone = ZoneId.of("UTC")
    private fun ms(h: Int, m: Int) =
        LocalDate.of(2026, 1, 5).atTime(LocalTime.of(h, m)).atZone(zone).toInstant().toEpochMilli()

    @Test fun untimedSentinelIsAllDay() {
        assertEquals("All day", scheduledTimeText(ms(23, 59), true, zone) { "x" })
    }

    @Test fun untimedNonSentinelFallsBackToClock() {
        assertEquals("clock", scheduledTimeText(ms(9, 0), true, zone) { "clock" })
    }

    @Test fun timedHabitAt2359StaysClock() {
        assertEquals("clock", scheduledTimeText(ms(23, 59), false, zone) { "clock" })
    }

    @Test fun captionPrefix() {
        assertEquals("All day", scheduledCaption("All day"))
        assertEquals("Scheduled 9:00 AM", scheduledCaption("9:00 AM"))
    }
}
