package com.daybook.app.ui.stretch.meditate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MeditateLogicTest {
    @Test fun fadeStartsNearSilent() {
        assertTrue(MeditateLogic.fadeGain(0, 8000, 0.6f) < 0.05f)
        assertTrue(MeditateLogic.fadeGain(50, 8000, 1f) < 0.05f)
    }

    @Test fun fadeEndsAtTarget() {
        assertEquals(0.6f, MeditateLogic.fadeGain(8000, 8000, 0.6f), 1e-6f)
        assertEquals(0.6f, MeditateLogic.fadeGain(20000, 8000, 0.6f), 1e-6f)
    }

    @Test fun fadeMonotonicAndBounded() {
        var prev = -1f
        for (t in 0..8000 step 50) {
            val g = MeditateLogic.fadeGain(t.toLong(), 8000, 0.6f)
            assertTrue(g >= prev)
            assertTrue(g in 0f..0.6f)
            prev = g
        }
    }

    @Test fun clockFormatting() {
        assertEquals("0:00", MeditateLogic.clock(0))
        assertEquals("0:01", MeditateLogic.clock(1))
        assertEquals("10:00", MeditateLogic.clock(600_000))
        assertEquals("9:59", MeditateLogic.clock(599_000))
        assertEquals("1:05:09", MeditateLogic.clock((3600 + 5 * 60 + 9) * 1000L))
    }

    @Test fun durationLabels() {
        assertEquals("5 min", MeditateLogic.durationLabel(5))
        assertEquals("1 h", MeditateLogic.durationLabel(60))
        assertEquals("1 h 30 min", MeditateLogic.durationLabel(90))
        assertEquals(180, MeditateLogic.clampMinutes(999))
        assertEquals(1, MeditateLogic.clampMinutes(0))
    }

    @Test fun countsTodayAndWeek() {
        val day = 86_400_000L
        val now = 10 * day + 1000
        val (today, week) = MeditateLogic.counts(listOf(now, now - 2 * day, now - 7 * day), now, 0L)
        assertEquals(1, today)
        assertEquals(2, week)
    }

    @Test fun intervalBells() {
        assertEquals(1, MeditateLogic.intervalBellsDue(299, 300, 1200, 5))
        assertEquals(0, MeditateLogic.intervalBellsDue(300, 301, 1200, 5))
        assertEquals(0, MeditateLogic.intervalBellsDue(1100, 1200, 1200, 0))
        assertEquals(0, MeditateLogic.intervalBellsDue(599, 600, 600, 5)) // not at the very end
    }
}
