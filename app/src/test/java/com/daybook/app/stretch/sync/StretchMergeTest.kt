package com.daybook.app.stretch.sync

import com.daybook.app.data.backup.DayEntry
import com.daybook.app.data.backup.Definitions
import com.daybook.app.data.backup.StretchBackupMapper
import com.daybook.app.data.backup.StretchBackupMapper.withStretches
import com.daybook.app.data.backup.StretchRunLog
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.data.model.StretchTombstone
import com.daybook.app.data.sync.MonthPartitioner
import com.daybook.app.stretch.StretchLimits
import com.daybook.app.stretch.StretchStarters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchMergeTest {
    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000L * day

    /** Small test offsets are shifted to 10 days before [now] so nothing is TTL-expired by accident. */
    private val base = now - 10 * day
    private fun st(id: String, upd: Long, name: String = id) = Stretch(id, name, 30, null, null, false, 0, base + upd)
    private fun rt(id: String, upd: Long) = StretchRoutine(id, id, 5, 0, base + upd)
    private fun item(id: String, r: String, s: String, o: Int) = StretchRoutineItem(id, r, s, o, null)
    private fun ts(id: String, at: Long, kind: String = StretchTombstone.KIND_STRETCH) = StretchTombstone(id, kind, base + at)
    private fun raw(id: String, at: Long) = StretchTombstone(id, StretchTombstone.KIND_STRETCH, at)
    private fun snap(
        s: List<Stretch> = emptyList(), r: List<StretchRoutine> = emptyList(),
        i: List<StretchRoutineItem> = emptyList(), t: List<StretchTombstone> = emptyList(),
    ) = StretchSnapshot(s, r, i, t)

    @Test fun union_keepsBothSides() {
        val m = StretchMerge.merge(snap(s = listOf(st("a", 1))), snap(s = listOf(st("b", 1))), now)
        assertEquals(listOf("a", "b"), m.stretches.map { it.id })
    }

    @Test fun newerUpdatedAtWins_tieGoesLocal() {
        val m = StretchMerge.merge(
            snap(s = listOf(st("a", 5, "local"), st("b", 5, "local"))),
            snap(s = listOf(st("a", 9, "remote"), st("b", 5, "remote"))), now)
        assertEquals("remote", m.stretches.first { it.id == "a" }.name)
        assertEquals("local", m.stretches.first { it.id == "b" }.name)
    }

    @Test fun absentRemotely_isNeverPruned() {
        val m = StretchMerge.merge(
            snap(s = listOf(st("a", 1)), r = listOf(rt("r", 1)), i = listOf(item("i", "r", "a", 0))), snap(), now)
        assertEquals(1, m.stretches.size); assertEquals(1, m.routines.size); assertEquals(1, m.items.size)
    }

    @Test fun tombstone_removesOlderOrEqualItem_keepsLaterEdit() {
        val m = StretchMerge.merge(snap(s = listOf(st("a", 5), st("b", 5))),
            snap(t = listOf(ts("a", 5), ts("b", 4))), now)
        assertEquals(listOf("b"), m.stretches.map { it.id })
    }

    @Test fun resurrection_editAfterDeleteSurvives_andTombstoneKept() {
        val m = StretchMerge.merge(snap(s = listOf(st("a", 10))), snap(t = listOf(ts("a", 9))), now)
        assertEquals(listOf("a"), m.stretches.map { it.id })
        assertEquals(1, m.tombstones.size)
    }

    @Test fun tombstoneUnion_keepsMaxDeletedAt() {
        val m = StretchMerge.merge(snap(t = listOf(StretchTombstone("a", StretchTombstone.KIND_STRETCH, 950 * day))), snap(t = listOf(StretchTombstone("a", StretchTombstone.KIND_STRETCH, 960 * day))), now)
        assertEquals(960 * day, m.tombstones.single().deletedAt)
    }

    @Test fun tombstoneKinds_doNotCollide() {
        val m = StretchMerge.merge(snap(r = listOf(rt("x", 1)), s = listOf(st("x", 1))),
            snap(t = listOf(ts("x", 5, StretchTombstone.KIND_ROUTINE))), now)
        assertEquals(1, m.stretches.size); assertEquals(0, m.routines.size)
    }

    @Test fun tombstonePrune_90dayBoundary() {
        val at = now - StretchMerge.TOMBSTONE_TTL_MS
        val m = StretchMerge.merge(snap(), snap(t = listOf(raw("old", at - 1), raw("edge", at), raw("new", now))), now)
        assertEquals(setOf("edge", "new"), m.tombstones.map { it.id }.toSet())
        assertTrue(StretchMerge.isExpired(raw("old", at - 1), now))
        assertFalse(StretchMerge.isExpired(raw("edge", at), now))
        assertEquals(1, StretchMerge.pruneTombstones(listOf(raw("old", at - 1), raw("n", now)), now).size)
    }

    @Test fun starterTombstone_neverExpires_andBlocksStarter() {
        val old = raw("starter-neck", 1)
        assertFalse(StretchMerge.isExpired(old, now))
        val starter = StretchStarters.stretches.first { it.id == "starter-neck" }
        val m = StretchMerge.merge(snap(s = listOf(starter)), snap(t = listOf(old)), now)
        assertTrue(m.stretches.none { it.id == "starter-neck" })
        val again = StretchMerge.merge(m, snap(s = listOf(starter)), now + 400 * day)
        assertTrue(again.stretches.none { it.id == "starter-neck" })
    }

    @Test fun starterSeededOnTwoDevices_noDuplicates() {
        val a = snap(s = StretchStarters.stretches)
        val m = StretchMerge.merge(a, a, now)
        assertEquals(StretchStarters.stretches.size, m.stretches.size)
    }

    @Test fun routineItems_travelWithWinningRoutine() {
        val local = snap(r = listOf(rt("r", 1)), i = listOf(item("l1", "r", "a", 0), item("l2", "r", "b", 1)))
        val remote = snap(r = listOf(rt("r", 2)), i = listOf(item("r1", "r", "c", 0)))
        assertEquals(listOf("r1"), StretchMerge.merge(local, remote, now).items.map { it.id })
        assertEquals(listOf("r1"), StretchMerge.merge(remote, local, now).items.map { it.id })
    }

    @Test fun routineTombstone_dropsRoutineAndItems_danglingStretchItemsStay() {
        val local = snap(s = listOf(st("s", 1)), r = listOf(rt("r", 1), rt("k", 1)),
            i = listOf(item("i1", "r", "s", 0), item("i2", "k", "s", 0)))
        val m = StretchMerge.merge(local, snap(t = listOf(ts("r", 5, StretchTombstone.KIND_ROUTINE), ts("s", 5))), now)
        assertEquals(listOf("k"), m.routines.map { it.id })
        assertEquals(listOf("i2"), m.items.map { it.id })
    }

    @Test fun caps_applied() {
        val many = (0 until 250).map { st("s%03d".format(it), it.toLong()) }
        assertEquals(StretchLimits.MAX_STRETCHES, StretchMerge.merge(snap(), snap(s = many), now).stretches.size)
        val tombs = (0 until 700).map { ts("t$it", now - it) }
        assertEquals(StretchLimits.MAX_TOMBSTONES, StretchMerge.merge(snap(), snap(t = tombs), now).tombstones.size)
        val items = (0 until 80).map { item("i$it", "r", "s", it) }
        assertEquals(StretchLimits.MAX_ITEMS_PER_ROUTINE,
            StretchMerge.merge(snap(), snap(r = listOf(rt("r", 1)), i = items), now).items.size)
        val longName = StretchMerge.merge(snap(), snap(s = listOf(st("x", 1, "n".repeat(200)))), now)
        assertEquals(StretchLimits.NAME_MAX, longName.stretches.single().name.length)
    }

    @Test fun pingPong_converges_andIsIdempotent() {
        val a = snap(s = listOf(st("a", 1), st("b", 3)), t = listOf(ts("c", 2)))
        val b = snap(s = listOf(st("b", 4, "B2"), st("c", 1)), t = listOf(ts("a", 1)))
        val ab = StretchMerge.merge(a, b, now)
        val ba = StretchMerge.merge(b, a, now)
        assertTrue(StretchMerge.sameState(ab, ba))
        assertTrue(StretchMerge.sameState(ab, StretchMerge.merge(ab, ab, now)))
        assertEquals(listOf("b"), ab.stretches.map { it.id })
    }

    @Test fun emptyMerge_isEmpty() {
        assertTrue(StretchMerge.sameState(StretchMerge.merge(snap(), snap(), now), snap()))
    }

    @Test fun definitionsBytesStable_whenListsEmpty_andRunsChangeMonthHash() {
        val base = Definitions()
        val d = base.withStretches(StretchBackupMapper.DefsPart(emptyList(), emptyList(), emptyList(), emptyList()))
        assertEquals(MonthPartitioner.encodeDefinitionsJson(base), MonthPartitioner.encodeDefinitionsJson(d))
        val run = StretchRunLog("r1", 1, 2, null, "Quick", "COMPLETED", 3, 3, 90, 90, 1)
        val days = listOf(DayEntry(date = "2026-03-30", stretchRuns = listOf(run)), DayEntry(date = "2026-04-01"))
        val byMonth = MonthPartitioner.partition(days)
        assertTrue(byMonth.getValue("2026-03").single().stretchRuns.isNotEmpty())
        val h1 = MonthPartitioner.hashes(byMonth)
        val h2 = MonthPartitioner.hashes(MonthPartitioner.partition(listOf(DayEntry(date = "2026-03-30"))))
        assertNotEquals(h1["2026-03"], h2["2026-03"])
    }
}
