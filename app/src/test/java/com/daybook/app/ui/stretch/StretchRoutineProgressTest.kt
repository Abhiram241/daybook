package com.daybook.app.ui.stretch

import com.daybook.app.stretch.engine.PauseReason
import com.daybook.app.stretch.engine.PausedKind
import com.daybook.app.stretch.engine.Phase
import com.daybook.app.stretch.engine.RoutinePlan
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.stretch.engine.StretchStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StretchRoutineProgressTest {
    private val plan = RoutinePlan(
        "r", "rid", "Morning",
        listOf(
            StretchStep("a", "A", durationSec = 30, prepSec = 5),
            StretchStep("b", "B", durationSec = 20, prepSec = 5),
            StretchStep("c", "C", durationSec = 40, prepSec = 0),
        )
    )

    private fun active(index: Int, phase: Phase, done: Set<Int> = emptySet()) = StretchState.Active(
        plan = plan, index = index, phase = phase, startedAtMs = 0, lastActiveAtMs = 0, activeMs = 0, completedSteps = done
    )

    @Test fun totalIsPrepPlusDurations() = assertEquals(100, StretchLogic.routineTotalSec(plan))

    @Test fun speakingCountsFullCurrentStep() {
        val s = active(0, Phase.Speaking(0, 1))
        assertEquals(100, StretchLogic.routineRemainingSec(s, 0))
    }

    @Test fun prepCountsRestOfPrepPlusDuration() {
        val s = active(0, Phase.Prep(endsAtMs = 3_000))
        assertEquals(3 + 30 + 25 + 40, StretchLogic.routineRemainingSec(s, 0))
    }

    @Test fun timerCountsRemainingThenLaterSteps() {
        val s = active(1, Phase.Timer(endsAtMs = 12_500, lastBeepRemaining = Int.MAX_VALUE))
        // 13 s left (rounded up) + step C 40
        assertEquals(13 + 40, StretchLogic.routineRemainingSec(s, 0))
    }

    @Test fun pausedTimerUsesFrozenRemaining() {
        val s = active(2, Phase.Paused(PausedKind.TIMER, 7_200, Int.MAX_VALUE, PauseReason.USER))
        assertEquals(8, StretchLogic.routineRemainingSec(s, 99_999))
    }

    @Test fun pausedPrepUsesFrozenRemainingPlusDuration() {
        val s = active(0, Phase.Paused(PausedKind.PREP, 2_000, Int.MAX_VALUE, PauseReason.USER))
        assertEquals(2 + 30 + 25 + 40, StretchLogic.routineRemainingSec(s, 0))
    }

    @Test fun expiredDeadlineNeverNegative() {
        val s = active(2, Phase.Timer(endsAtMs = 1_000, lastBeepRemaining = Int.MAX_VALUE))
        assertEquals(0, StretchLogic.routineRemainingSec(s, 5_000))
    }

    @Test fun progressZeroAtStartAndGrows() {
        assertEquals(0f, StretchLogic.routineProgress(active(0, Phase.Speaking(0, 1)), 0), 0.0001f)
        val later = active(2, Phase.Timer(endsAtMs = 20_000, lastBeepRemaining = Int.MAX_VALUE))
        assertEquals(1f - 20f / 100f, StretchLogic.routineProgress(later, 0), 0.0001f)
    }

    @Test fun rowStatuses() {
        val s = active(2, Phase.Timer(endsAtMs = 10_000, lastBeepRemaining = Int.MAX_VALUE), done = setOf(0))
        val rows = StretchLogic.stepRows(s, 0)
        assertEquals(
            listOf(StretchLogic.RowStatus.DONE, StretchLogic.RowStatus.SKIPPED, StretchLogic.RowStatus.CURRENT),
            rows.map { it.status }
        )
        assertEquals(10, rows[2].countdownSec)
        assertNull(rows[0].countdownSec)
    }

    @Test fun upcomingRows() {
        val rows = StretchLogic.stepRows(active(0, Phase.Speaking(0, 1)), 0)
        assertEquals(StretchLogic.RowStatus.CURRENT, rows[0].status)
        assertEquals(StretchLogic.RowStatus.UPCOMING, rows[1].status)
        assertEquals(StretchLogic.RowStatus.UPCOMING, rows[2].status)
    }
}
