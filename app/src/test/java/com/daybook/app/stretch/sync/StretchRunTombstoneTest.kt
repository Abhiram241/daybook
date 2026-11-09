package com.daybook.app.stretch.sync

import com.daybook.app.data.model.StretchTombstone
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchRunTombstoneTest {
    private val now = 1_000L * 24 * 60 * 60 * 1000
    private fun runTomb(runId: String, at: Long) =
        StretchTombstone(StretchMerge.runTombstoneId(runId), StretchTombstone.KIND_STRETCH, at)

    @Test fun deletedRunNotResurrectedFromMonthPayload() {
        val tombs = listOf(runTomb("r1", now - 1000))
        val incoming = listOf("r1", "r2")
        assertEquals(listOf("r2"), StretchMerge.filterLiveRuns(incoming, { it }, tombs))
    }

    @Test fun noTombstones_listUnchanged() {
        val incoming = listOf("r1", "r2")
        assertEquals(incoming, StretchMerge.filterLiveRuns(incoming, { it }, emptyList()))
    }

    @Test fun runTombstoneSurvivesMergeFromEitherSide() {
        val a = StretchSnapshot(emptyList(), emptyList(), emptyList(), listOf(runTomb("r1", now - 5000)))
        val b = StretchSnapshot(emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(setOf("r1"), StretchMerge.deadRunIds(StretchMerge.merge(a, b, now).tombstones))
        assertEquals(setOf("r1"), StretchMerge.deadRunIds(StretchMerge.merge(b, a, now).tombstones))
    }

    @Test fun plainStretchTombstoneIsNotARunTombstone() {
        val t = StretchTombstone("run", StretchTombstone.KIND_STRETCH, now)
        assertTrue(StretchMerge.deadRunIds(listOf(t)).isEmpty())
        assertFalse(StretchMerge.deadRunIds(listOf(runTomb("x", now))).isEmpty())
    }

    // ---- L4
    @Test fun importWithoutStretchData_preservesLocal() {
        val empty = StretchSnapshot(emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(StretchMerge.preserveStretchesOnImport(empty, 0))
        assertFalse(StretchMerge.preserveStretchesOnImport(empty, 1))
        val withTomb = StretchSnapshot(emptyList(), emptyList(), emptyList(), listOf(runTomb("r", now)))
        assertFalse(StretchMerge.preserveStretchesOnImport(withTomb, 0))
    }
}
