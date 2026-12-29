package com.daybook.app.data.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimedSessionLogicTest {

    private fun s(id: String, done: Boolean = false, target: Int? = 30) = TimedSetPlan(id, done, target)
    private fun b(id: String, rest: Int?, vararg sets: TimedSetPlan, mode: String = "DURATION") =
        TimedBlockPlan(id, mode, rest, sets.toList())

    // ---------------------------------------------------------------- adjustTimer

    @Test fun adjust_addTenMovesEndAndTotal() {
        val r = adjustTimer(endsAtMillis = 40_000, totalSeconds = 30, deltaSeconds = 10, nowMillis = 10_000)
        assertEquals(50_000L, r.endsAtMillis)
        assertEquals(40, r.totalSeconds)
        assertFalse(r.finished)
    }

    @Test fun adjust_repeatedTapsAccumulate() {
        var ends = 40_000L; var total = 30
        repeat(3) { val r = adjustTimer(ends, total, 10, 10_000); ends = r.endsAtMillis; total = r.totalSeconds }
        assertEquals(70_000L, ends)
        assertEquals(60, total)
    }

    @Test fun adjust_subtractWithinRemaining() {
        val r = adjustTimer(40_000, 30, -10, 10_000)
        assertEquals(30_000L, r.endsAtMillis)
        assertEquals(20, r.totalSeconds)
        assertFalse(r.finished)
    }

    @Test fun adjust_subtractPastZeroClampsToNowAndFinishes() {
        val r = adjustTimer(endsAtMillis = 15_000, totalSeconds = 30, deltaSeconds = -10, nowMillis = 10_000)
        assertEquals(10_000L, r.endsAtMillis)
        assertTrue(r.finished)
        assertTrue(r.totalSeconds >= 0)
    }

    @Test fun adjust_subtractExactlyToZeroFinishes() {
        val r = adjustTimer(20_000, 30, -10, 10_000)
        assertEquals(10_000L, r.endsAtMillis)
        assertTrue(r.finished)
    }

    @Test fun adjust_totalNeverNegativeNorBelowRemaining() {
        val r = adjustTimer(endsAtMillis = 100_000, totalSeconds = 5, deltaSeconds = -10, nowMillis = 10_000)
        // remaining after: 80s; total must not be less than remaining
        assertEquals(80, r.totalSeconds)
        val r2 = adjustTimer(11_000, 5, -30, 10_000)
        assertEquals(0, r2.totalSeconds)
    }

    @Test fun adjust_alreadyPastEndStaysAtNow() {
        val r = adjustTimer(5_000, 10, 0, 10_000)
        assertEquals(10_000L, r.endsAtMillis)
        assertTrue(r.finished)
    }

    @Test fun remainingCeil() {
        assertEquals(0L, remainingSecondsCeil(1_000, 5_000))
        assertEquals(1L, remainingSecondsCeil(5_001, 5_000))
        assertEquals(3L, remainingSecondsCeil(8_000, 5_000))
        assertEquals(4L, remainingSecondsCeil(8_001, 5_000))
    }

    // ---------------------------------------------------------------- remainingSessionSeconds

    @Test fun remaining_sumsTargetsAndRestBetweenSetsNoTrailingRest() {
        // 3 x 30s with 10s rest: 90 + 2 rests = 110
        val blocks = listOf(b("b1", 10, s("a"), s("b"), s("c")))
        assertEquals(110L, remainingSessionSeconds(blocks, null, 0, null))
    }

    @Test fun remaining_skipsCompletedSets() {
        val blocks = listOf(b("b1", 10, s("a", done = true), s("b"), s("c")))
        assertEquals(70L, remainingSessionSeconds(blocks, null, 0, null))
    }

    @Test fun remaining_runningSetUsesLiveRemaining() {
        val blocks = listOf(b("b1", 10, s("a"), s("b")))
        // running a with 12s left: 12 + 10 rest + 30
        assertEquals(52L, remainingSessionSeconds(blocks, "a", 12, null))
    }

    @Test fun remaining_reflectsAdjustment() {
        val blocks = listOf(b("b1", 10, s("a"), s("b")))
        val before = remainingSessionSeconds(blocks, "a", 20, null)
        val after = remainingSessionSeconds(blocks, "a", 30, null)
        assertEquals(10L, after - before)
    }

    @Test fun remaining_acrossBlocksUsesEachBlocksRest() {
        val blocks = listOf(
            b("b1", 10, s("a", target = 20)),
            b("b2", 5, s("b", target = 40), s("c", target = 40))
        )
        // work 100; rests: after a (10) + after b (5), none after final c
        assertEquals(115L, remainingSessionSeconds(blocks, null, 0, null))
    }

    @Test fun remaining_nonTimedBlocksAndTargetlessSetsContributeNothing() {
        val blocks = listOf(
            b("w", 60, s("x", target = 12), mode = "WEIGHT_REPS"),
            b("t", 10, s("a", target = null), s("b", target = 0), s("c", target = 30))
        )
        assertEquals(30L, remainingSessionSeconds(blocks, null, 0, null))
    }

    @Test fun remaining_activeRestIsAddedWhileWorkRemains() {
        val blocks = listOf(b("b1", 10, s("b")))
        assertEquals(30L + 7L, remainingSessionSeconds(blocks, null, 0, 7L))
    }

    @Test fun remaining_activeRestIgnoredWhenNothingLeft() {
        val blocks = listOf(b("b1", 10, s("a", done = true)))
        assertEquals(0L, remainingSessionSeconds(blocks, null, 0, 7L))
        assertEquals(0L, remainingSessionSeconds(emptyList(), null, 0, null))
    }

    @Test fun remaining_runningSetAtZeroStillNonNegative() {
        val blocks = listOf(b("b1", 10, s("a")))
        assertEquals(0L, remainingSessionSeconds(blocks, "a", -5, null))
    }

    @Test fun remaining_nullRestIsZero() {
        val blocks = listOf(b("b1", null, s("a"), s("b")))
        assertEquals(60L, remainingSessionSeconds(blocks, null, 0, null))
    }

    @Test fun hasTimed() {
        assertTrue(hasTimedBlocks(listOf(b("t", 0, s("a")))))
        assertFalse(hasTimedBlocks(listOf(b("w", 0, s("a"), mode = "REPS_ONLY"))))
    }

    // ---------------------------------------------------------------- exercise list

    @Test fun progress_firstNotDoneIsCurrent() {
        val p = exerciseProgress(listOf(listOf(true, true), listOf(true, false), listOf(false)), null)
        assertEquals(listOf(ExerciseProgress.DONE, ExerciseProgress.CURRENT, ExerciseProgress.UPCOMING), p)
    }

    @Test fun progress_runningIndexWins() {
        val p = exerciseProgress(listOf(listOf(false), listOf(false), listOf(false)), 2)
        assertEquals(listOf(ExerciseProgress.UPCOMING, ExerciseProgress.UPCOMING, ExerciseProgress.CURRENT), p)
    }

    @Test fun progress_allDoneAndEmptyBlocks() {
        assertEquals(listOf(ExerciseProgress.DONE), exerciseProgress(listOf(listOf(true)), null))
        assertEquals(listOf(ExerciseProgress.CURRENT), exerciseProgress(listOf(emptyList()), null))
    }

    @Test fun targetLabel() {
        assertEquals("3 × 30s", exerciseTargetLabel("DURATION", listOf(30, 30, 30)))
        assertEquals("2 sets", exerciseTargetLabel("DURATION", listOf(30, 45)))
        assertEquals("1 set", exerciseTargetLabel("WEIGHT_REPS", listOf(null)))
        assertEquals("No sets", exerciseTargetLabel("DURATION", emptyList()))
    }
}
