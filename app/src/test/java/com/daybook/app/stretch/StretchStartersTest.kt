package com.daybook.app.stretch

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchStartersTest {

    @Test fun deterministicContent() {
        assertEquals(6, StretchStarters.stretches.size)
        assertEquals(
            listOf("starter-neck", "starter-shoulders", "starter-hamstrings", "starter-quads", "starter-hip-flexors", "starter-calves"),
            StretchStarters.stretches.map { it.id }
        )
        assertEquals(StretchStarters.items.map { it.stretchId }, StretchStarters.stretches.map { it.id })
        assertEquals((0..5).map { "starter-routine-quick:$it" }, StretchStarters.items.map { it.id })
        assertTrue(StretchStarters.stretches.all { it.isStarter && it.durationSeconds == 30 })
        assertEquals(5, StretchStarters.routine.prepSeconds)
    }

    @Test fun freshDeviceSeedsEverything() {
        val p = StretchStarters.plan(hasAnyStretchData = false, tombstonedIds = emptySet())
        assertEquals(6, p.stretches.size)
        assertEquals(1, p.routines.size)
        assertEquals(6, p.items.size)
    }

    @Test fun deviceWithData_seedsNothing() {
        assertTrue(StretchStarters.plan(true, emptySet()).isEmpty)
    }

    @Test fun tombstonedStarterIsNeverReseeded() {
        val p = StretchStarters.plan(false, setOf("starter-quads"))
        assertTrue(p.stretches.none { it.id == "starter-quads" })
        assertTrue(p.items.none { it.stretchId == "starter-quads" })
        assertEquals(listOf(0, 1, 2, 3, 4), p.items.map { it.orderIndex })
        assertEquals(5, p.stretches.size)
    }

    @Test fun tombstonedRoutineIsNeverReseeded() {
        val p = StretchStarters.plan(false, setOf(StretchStarters.ROUTINE_ID))
        assertEquals(6, p.stretches.size)
        assertTrue(p.routines.isEmpty() && p.items.isEmpty())
    }

    @Test fun allStartersTombstoned_seedsNothing() {
        assertTrue(StretchStarters.plan(false, StretchStarters.allIds).isEmpty)
    }

    @Test fun planIsRepeatable() {
        val a = StretchStarters.plan(false, emptySet())
        val b = StretchStarters.plan(false, emptySet())
        assertEquals(a.stretches, b.stretches)
        assertEquals(a.items, b.items)
    }
}
