package com.daybook.app.data.backup

import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.data.model.StretchRun
import com.daybook.app.data.model.StretchTombstone
import com.daybook.app.data.sync.ContentHash
import com.daybook.app.stretch.StretchLimits
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stretches hash stability + export/import round trip through the pure mapper. */
class StretchBackupTest {

    private val canonical = Json { prettyPrint = false; encodeDefaults = true; explicitNulls = false }
    private val lenient = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    private fun stretches() = listOf(
        Stretch("s1", "Neck", 30, "3 times", "Slow", false, 10, 20),
        Stretch("s2", "Calf", 45, null, null, true, 0, 0),
    )
    private val routine = StretchRoutine("r1", "Quick", 7, 10, 20)
    private val items = listOf(
        StretchRoutineItem("i2", "r1", "s2", 1, 3),
        StretchRoutineItem("i1", "r1", "s1", 0, null),
    )
    private val tombs = listOf(
        StretchTombstone("sx", StretchTombstone.KIND_STRETCH, 99),
        StretchTombstone("rx", StretchTombstone.KIND_ROUTINE, 98),
    )
    private val run = StretchRun("u1", "2026-02-03", 1000, 2000, "r1", "Quick", "COMPLETED", 2, 2, 75, 80, 3000)

    @Test fun emptyDefinitions_encodeToPreStretchBytes() {
        assertEquals(
            """{"habits":[],"intakeReminders":[],"customCategories":[],"customPrompts":[]}""",
            canonical.encodeToString(Definitions.serializer(), Definitions())
        )
    }

    @Test fun emptyDay_encodesToPreStretchBytes() {
        assertEquals(
            """{"date":"2026-01-01","habitLogs":[],"intakeLogs":[]}""",
            canonical.encodeToString(DayEntry.serializer(), DayEntry(date = "2026-01-01"))
        )
    }

    @Test fun nonEmpty_changesHashes() {
        val part = StretchBackupMapper.toDefs(stretches(), listOf(routine), items, tombs)
        val defs = with(StretchBackupMapper) { Definitions().withStretches(part) }
        assertNotEquals(ContentHash.ofDefinitions(Definitions()), ContentHash.ofDefinitions(defs))
        val day = DayEntry("2026-02-03", stretchRuns = StretchBackupMapper.runsByDate(listOf(run))["2026-02-03"]!!)
        assertNotEquals(ContentHash.ofDays(listOf(DayEntry("2026-02-03"))), ContentHash.ofDays(listOf(day)))
    }

    @Test fun oldJsonWithoutKeys_decodes() {
        val d = lenient.decodeFromString(Definitions.serializer(), """{"habits":[],"intakeReminders":[]}""")
        assertTrue(d.stretches.isEmpty() && d.stretchRoutines.isEmpty() && d.deletedStretchIds.isEmpty())
        val day = lenient.decodeFromString(DayEntry.serializer(), """{"date":"2026-01-01"}""")
        assertTrue(day.stretchRuns.isEmpty())
    }

    @Test fun roundTrip_throughJson_restoresEverythingInOrder() {
        val part = StretchBackupMapper.toDefs(stretches(), listOf(routine), items, tombs)
        val defs = with(StretchBackupMapper) { Definitions().withStretches(part) }
        val days = listOf(DayEntry("2026-02-03", stretchRuns = StretchBackupMapper.runsByDate(listOf(run))["2026-02-03"]!!))
        val backup = DaybookBackup(BackupMeta(exportedAt = "x", appVersionName = "t"), defs, days)
        val back = lenient.decodeFromString(DaybookBackup.serializer(), canonical.encodeToString(DaybookBackup.serializer(), backup))
        val r = StretchBackupMapper.fromDefs(back.definitions)
        assertEquals(stretches().sortedBy { it.id }, r.stretches.sortedBy { it.id })
        assertEquals(listOf(routine), r.routines)
        assertEquals(listOf("i1", "i2"), r.items.map { it.id })
        assertEquals(listOf(0, 1), r.items.map { it.orderIndex })
        assertEquals(listOf(null, 3), r.items.map { it.prepOverrideSeconds })
        assertEquals(tombs.sortedBy { it.id }, r.tombstones.sortedBy { it.id })
        assertEquals(listOf(run), StretchBackupMapper.runsFromDays(back.days))
    }

    @Test fun exportIsDeterministicRegardlessOfInputOrder() {
        val a = StretchBackupMapper.toDefs(stretches(), listOf(routine), items, tombs)
        val b = StretchBackupMapper.toDefs(stretches().reversed(), listOf(routine), items.reversed(), tombs.reversed())
        assertEquals(a, b)
    }

    @Test fun import_capsAndSanitises() {
        val many = (0 until 250).map {
            StretchDef("s$it", "  " + "n".repeat(100), 99999, "r".repeat(50), "x".repeat(900), false, 1, 1)
        }
        val routines = (0 until 60).map {
            StretchRoutineDef("r$it", "R", 5000, 1, 1, (0 until 80).map { i -> StretchRoutineItemDef("r$it:$i", "s0", i) })
        }
        val tomb = (0 until 700).map { Tombstone("t$it", it.toLong()) }
        val r = StretchBackupMapper.fromDefs(Definitions(stretches = many, stretchRoutines = routines, deletedStretchIds = tomb))
        assertEquals(StretchLimits.MAX_STRETCHES, r.stretches.size)
        assertEquals(StretchLimits.MAX_ROUTINES, r.routines.size)
        assertEquals(StretchLimits.MAX_ITEMS_PER_ROUTINE * StretchLimits.MAX_ROUTINES, r.items.size)
        assertEquals(StretchLimits.MAX_TOMBSTONES, r.tombstones.size)
        assertTrue(r.stretches.all { it.name.length <= StretchLimits.NAME_MAX && it.durationSeconds == StretchLimits.MAX_DURATION_SECONDS })
        assertTrue(r.stretches.all { it.repeats!!.length == StretchLimits.REPEATS_MAX && it.notes!!.length == StretchLimits.NOTES_MAX })
        assertTrue(r.routines.all { it.prepSeconds == StretchLimits.MAX_PREP_SECONDS })
    }

    @Test fun runStatusUnknown_becomesPartial() {
        val d = DayEntry("2026-02-03", stretchRuns = listOf(StretchRunLog("a", 1, 2, null, "R", "WEIRD", 1, 0, 1, 1, 1)))
        val run = StretchBackupMapper.runsFromDays(listOf(d)).single()
        assertEquals("PARTIAL", run.status)
        assertNull(run.routineId)
    }
}
