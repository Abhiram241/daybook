package com.daybook.app.ui.workout

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A5 (§3.6.6) — the two load-bearing invariants, made explicit instead of incidental. */
class WorkoutRoutesTest {

    @Test fun navFirstIsHome() {
        assertEquals(WorkoutRoutes.HOME, WorkoutRoutes.NAV.first())
    }

    @Test fun navHasFourTabsWithStretchesLastAndExitHoldOnFirst() {
        assertEquals(listOf(WorkoutRoutes.HOME, WorkoutRoutes.HISTORY, WorkoutRoutes.LIBRARY, WorkoutRoutes.STRETCHES), WorkoutRoutes.NAV)
        assertEquals(4, WorkoutRoutes.NAV.size)
    }

    @Test fun stretchRoutesAreInAllForAccentGate() {
        assertTrue(
            setOf(WorkoutRoutes.STRETCHES, WorkoutRoutes.STRETCH_ROUTINE_EDIT, WorkoutRoutes.STRETCH_EDIT, WorkoutRoutes.STRETCH_RUN)
                .all { it in WorkoutRoutes.ALL }
        )
    }

    @Test fun stretchBuildersProduceParsableRoutes() {
        assertEquals("stretch_routine_edit?routineId=r1", WorkoutRoutes.stretchRoutineEdit("r1"))
        assertEquals("stretch_routine_edit", WorkoutRoutes.stretchRoutineEdit(null))
        assertEquals("stretch_edit?stretchId=s1", WorkoutRoutes.stretchEdit("s1"))
        assertEquals("stretch_edit", WorkoutRoutes.stretchEdit(null))
    }

    @Test fun everyNavRouteIsInAll() {
        assertTrue(WorkoutRoutes.NAV.all { it in WorkoutRoutes.ALL })
    }

    @Test fun allHasNoDuplicates() {
        assertEquals(WorkoutRoutes.ALL.size, WorkoutRoutes.ALL.toList().distinct().size)
    }

    @Test fun helperBuildersProduceParsableRoutes() {
        assertEquals("workout_session/abc", WorkoutRoutes.session("abc"))
        assertEquals("workout_detail/abc", WorkoutRoutes.detail("abc"))
        assertEquals("routine_edit?routineId=r1", WorkoutRoutes.routineEdit("r1"))
        assertEquals("routine_edit", WorkoutRoutes.routineEdit(null))
        assertEquals("edit_exercise/ex1", WorkoutRoutes.editExercise("ex1"))
    }
}
