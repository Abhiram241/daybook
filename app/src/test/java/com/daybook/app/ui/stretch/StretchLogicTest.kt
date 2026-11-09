package com.daybook.app.ui.stretch

import com.daybook.app.data.StretchRoutineDetail
import com.daybook.app.data.StretchRoutineSlot
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.stretch.engine.PauseReason
import com.daybook.app.stretch.engine.PausedKind
import com.daybook.app.stretch.engine.Phase
import com.daybook.app.stretch.engine.RoutinePlan
import com.daybook.app.stretch.engine.StretchState
import com.daybook.app.stretch.engine.StretchStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StretchLogicTest {

    @Test fun parseDurationSecondsAndClock() {
        assertEquals(45, StretchLogic.parseDuration("45"))
        assertEquals(45, StretchLogic.parseDuration(" 45 "))
        assertEquals(90, StretchLogic.parseDuration("1:30"))
        assertEquals(5, StretchLogic.parseDuration("0:05"))
        assertEquals(65, StretchLogic.parseDuration("1:5"))
        assertEquals(3600, StretchLogic.parseDuration("60:00"))
        assertEquals(1, StretchLogic.parseDuration("1"))
    }

    @Test fun parseDurationRejectsInvalid() {
        listOf("", "  ", "abc", "0", "0:00", "-5", "1:60", "1:2:3", ":30", "1:", "3601", "99999", "100000", "61:00", "4.5", "1:300")
            .forEach { assertNull("'$it'", StretchLogic.parseDuration(it)) }
    }

    @Test fun parsePrep() {
        assertEquals(0, StretchLogic.parsePrep("0"))
        assertEquals(5, StretchLogic.parsePrep("5"))
        assertEquals(600, StretchLogic.parsePrep("600"))
        assertNull(StretchLogic.parsePrep("601"))
        assertNull(StretchLogic.parsePrep(""))
        assertNull(StretchLogic.parsePrep("-1"))
        assertNull(StretchLogic.parsePrep("1:0"))
    }

    @Test fun formatting() {
        assertEquals("0:05", StretchLogic.formatClock(5))
        assertEquals("1:30", StretchLogic.formatClock(90))
        assertEquals("0:00", StretchLogic.formatClock(-3))
        assertEquals("45 s", StretchLogic.formatDurationLabel(45))
        assertEquals("1:00", StretchLogic.formatDurationLabel(60))
        assertEquals("45", StretchLogic.durationFieldText(45))
        assertEquals("1:30", StretchLogic.durationFieldText(90))
        assertEquals(90, StretchLogic.parseDuration(StretchLogic.durationFieldText(90)))
    }

    @Test fun validateStretch() {
        val (ok, err) = StretchLogic.validateStretch("  Neck ", "30", " 3 times ", " ")
        assertNull(err)
        assertEquals(StretchLogic.StretchFormResult("Neck", 30, "3 times", null), ok)
        assertEquals(StretchLogic.StretchFormError.NameBlank, StretchLogic.validateStretch(" ", "30", "", "").second)
        assertEquals(StretchLogic.StretchFormError.DurationInvalid, StretchLogic.validateStretch("A", "x", "", "").second)
        assertEquals(StretchLogic.StretchFormError.NameBlank, StretchLogic.validateStretch("", "x", "", "").second)
    }

    @Test fun reorder() {
        val l = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "a", "c", "d"), StretchLogic.moved(l, 1, 0))
        assertEquals(listOf("a", "c", "d", "b"), StretchLogic.moved(l, 1, 3))
        assertEquals(l, StretchLogic.moved(l, 0, -1))
        assertEquals(l, StretchLogic.moved(l, 3, 4))
        assertEquals(l, StretchLogic.moved(l, 2, 2))
    }

    private fun stretch(id: String, sec: Int = 30, repeats: String? = null, notes: String? = null) =
        Stretch(id, "N-$id", sec, repeats, notes, false, 0, 0)

    private fun slot(i: Int, s: Stretch?, over: Int? = null) =
        StretchRoutineSlot(StretchRoutineItem("i$i", "r", s?.id ?: "gone", i, over), s)

    @Test fun buildPlanResolvesPrepAndSkipsDangling() {
        val routine = StretchRoutine("r", "Morning", 5, 0, 0)
        val detail = StretchRoutineDetail(
            routine,
            listOf(
                slot(0, stretch("a", 30, "3 times", "hold")),
                slot(1, null),
                slot(2, stretch("b", 45), over = 12),
                slot(3, stretch("c", 4), over = 0),
            )
        )
        val plan = StretchLogic.buildPlan(detail, "run1")!!
        assertEquals("run1", plan.runId)
        assertEquals("Morning", plan.routineName)
        assertEquals("r", plan.routineId)
        assertEquals(listOf("a", "b", "c"), plan.steps.map { it.id })
        assertEquals(listOf(5, 12, 0), plan.steps.map { it.prepSec })
        assertEquals(listOf(30, 45, 4), plan.steps.map { it.durationSec })
        assertEquals("3 times", plan.steps[0].repeatsLabel)
        assertEquals("hold", plan.steps[0].notes)
    }

    @Test fun buildPlanEmptyOrAllDanglingIsNull() {
        val routine = StretchRoutine("r", "R", 5, 0, 0)
        assertNull(StretchLogic.buildPlan(StretchRoutineDetail(routine, emptyList()), "x"))
        assertNull(StretchLogic.buildPlan(StretchRoutineDetail(routine, listOf(slot(0, null))), "x"))
        assertNotNull(StretchLogic.buildPlan(StretchRoutineDetail(routine, listOf(slot(0, stretch("a")))), "x"))
    }

    private fun active(phase: Phase): StretchState.Active {
        val plan = RoutinePlan("r", null, "R", listOf(StretchStep("a", "A", 30, 5), StretchStep("b", "B", 20, 5)))
        return StretchState.Active(plan, 0, phase, 0, 0, 0)
    }

    @Test fun displayPerPhase() {
        val sp = StretchLogic.display(active(Phase.Speaking(0, 1)), 100)
        assertEquals(StretchLogic.RunnerPhase.SPEAKING, sp.phase)
        assertEquals(30, sp.countdownSec)
        val pr = StretchLogic.display(active(Phase.Prep(5_000)), 1_200)
        assertEquals(StretchLogic.RunnerPhase.PREP, pr.phase)
        assertEquals(4, pr.countdownSec) // 3.8 s rounds up
        val go = StretchLogic.display(active(Phase.Timer(30_000, Int.MAX_VALUE)), 29_001)
        assertEquals(StretchLogic.RunnerPhase.GO, go.phase)
        assertEquals(1, go.countdownSec)
        assertEquals(0, StretchLogic.display(active(Phase.Timer(1_000, Int.MAX_VALUE)), 2_000).countdownSec)
    }

    @Test fun displayWhenPausedUsesStoredRemaining() {
        val p = StretchLogic.display(active(Phase.Paused(PausedKind.TIMER, 12_300, 5, PauseReason.USER)), 999_999)
        assertEquals(StretchLogic.RunnerPhase.GO, p.phase)
        assertEquals(13, p.countdownSec)
        assertEquals(true, p.paused)
        val pp = StretchLogic.display(active(Phase.Paused(PausedKind.PREP, 2_000, 5, PauseReason.CALL)), 0)
        assertEquals(StretchLogic.RunnerPhase.PREP, pp.phase)
        assertEquals(2, pp.countdownSec)
        val ps = StretchLogic.display(active(Phase.Paused(PausedKind.SPEAKING, 0, 5, PauseReason.USER)), 0)
        assertEquals(30, ps.countdownSec)
    }

    @Test fun upNextAndActiveLabel() {
        assertEquals("B", StretchLogic.upNext(active(Phase.Prep(1))))
        assertEquals("45 s", StretchLogic.formatActive(45_900))
        assertEquals("2 min 5 s", StretchLogic.formatActive(125_000))
    }

    @Test fun languageTags() {
        assertEquals(listOf("de-DE", "en-US"), languageTagsOf(listOf("en-US", "de-DE", "en-US", "")))
    }
}
