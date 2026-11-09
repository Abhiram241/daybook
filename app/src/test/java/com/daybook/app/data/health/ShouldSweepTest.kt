package com.daybook.app.data.health

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShouldSweepTest {
    private val h20 = 20L * 3600_000

    @Test fun dailyWorkerAlways() = assertTrue(shouldSweep(true, false, 0, 0, h20))
    @Test fun manualNever() = assertFalse(shouldSweep(false, true, 10 * h20, 0, h20))
    @Test fun foregroundBeforeInterval() = assertFalse(shouldSweep(false, false, h20 - 1, 0, h20))
    @Test fun foregroundAtBoundary() = assertTrue(shouldSweep(false, false, h20, 0, h20))
}
