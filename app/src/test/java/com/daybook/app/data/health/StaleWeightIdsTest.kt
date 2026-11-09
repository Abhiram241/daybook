package com.daybook.app.data.health

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StaleWeightIdsTest {
    private val hc = setOf("a", "b")

    @Test fun failedDaysVetoes() = assertTrue(staleWeightIds(hc, emptySet(), 1, false).isEmpty())
    @Test fun incompleteReadVetoes() = assertTrue(staleWeightIds(hc, emptySet(), 0, true).isEmpty())
    @Test fun synthesizedNeverReturned() =
        assertTrue(staleWeightIds(listOf("2026-09-01:123"), emptySet(), 0, false).isEmpty())
    @Test fun unfetchedHcIdReturned() =
        assertEquals(setOf("b"), staleWeightIds(hc + "2026-09-01:1", setOf("a"), 0, false))
    @Test fun allFetchedEmpty() = assertTrue(staleWeightIds(hc, hc, 0, false).isEmpty())
}
