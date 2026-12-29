package com.daybook.app.data.ai.routine

import com.daybook.app.data.model.Stretch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class StretchAiEditTests {
    private fun lib(vararg s: Triple<String, Int, String?>) = s.mapIndexed { i, (n, d, notes) ->
        Stretch(id = "id$i", name = n, durationSeconds = d, notes = notes, createdAt = 0, updatedAt = 0)
    }
    private fun snap(vararg v: ValidStretch, name: String = "R", prep: Int = 5) = StretchSnapshot(name, prep, v.toList())

    @Test fun goalRequestComposesAllFields() {
        val t = StretchGoalRequest("Post-run legs", 10, listOf("Hips", "Calves"), "Gentle").compose()
        assertTrue(t.contains("Post-run legs") && t.contains("10 minutes") && t.contains("Hips, Calves") && t.contains("Gentle"))
        assertFalse(StretchGoalRequest(" ", 10).valid)
        assertTrue(StretchGoalRequest("", 10, notes = "tight hips").valid)
        assertTrue(StretchGoalRequest("", 10, hold = "Long (about 45 s)").compose().contains("Long"))
    }

    @Test fun routineJsonRoundTripsThroughParser() {
        val json = StretchAiJson.routine("Desk", 7, listOf(ValidStretch("Neck", 30, "2 times", "Relax shoulders", 3), ValidStretch("Chest", 20)))
        val r = (StretchAiValidator.parse(json) as StretchParsedReply.Routine).routine
        assertEquals("Desk", r.name); assertEquals(7, r.prepSeconds)
        assertEquals(ValidStretch("Neck", 30, "2 times", "Relax shoulders", 3), r.items[0])
        assertNull(r.items[1].notes)
    }

    @Test fun diffFindsAddedRemovedChangedAndRoutineFields() {
        val b = snap(ValidStretch("Neck", 30), ValidStretch("Chest", 20), ValidStretch("Calf", 30))
        val a = snap(ValidStretch("neck stretch", 45, notes = "Slow"), ValidStretch("Calf", 30), ValidStretch("Hip opener", 40), name = "R2", prep = 8)
        val c = StretchDiff.compute(b, a)
        assertTrue(c.any { it is StretchChange.RoutineField && it.label == "Name" })
        assertTrue(c.any { it is StretchChange.RoutineField && it.label == "Prep" })
        assertTrue(c.any { it is StretchChange.Removed && it.item.name == "Chest" })
        assertTrue(c.any { it is StretchChange.Added && it.item.name == "Hip opener" })
        val ch = c.filterIsInstance<StretchChange.Changed>().single()
        assertTrue(ch.details.any { it.contains("30 s to 45 s") } && ch.details.any { it.contains("cue added") })
        assertFalse(c.any { it is StretchChange.Reordered })
        assertEquals("1 added, 1 removed, 3 changed", StretchDiff.summary(c))
    }

    @Test fun diffHandlesSidesAndReorderAndNoChange() {
        val l = ValidStretch("Hamstring (left)", 30); val r = ValidStretch("Hamstring (right)", 30)
        assertTrue(StretchDiff.compute(snap(l, r), snap(l, r)).isEmpty())
        assertTrue(StretchDiff.compute(snap(l, r), snap(r, l)).any { it is StretchChange.Reordered })
        val twice = ValidStretch("Neck", 30)
        val c = StretchDiff.compute(snap(twice, twice), snap(twice))
        assertEquals(1, c.filterIsInstance<StretchChange.Removed>().size)
        assertEquals("No changes", StretchDiff.summary(emptyList()))
    }

    @Test fun editModeUpdatesLibraryOnlyForExactMatches() {
        val library = lib(Triple("Neck stretch", 30, null), Triple("Hip opener stretch", 30, "old"))
        val p = StretchAiResolver.resolve(
            ValidStretchRoutine("R", 5, listOf(ValidStretch("Neck stretch", 45, notes = "Slow"), ValidStretch("Hip opener", 99, notes = "new"))),
            library, mode = StretchMergeMode.EDIT
        )
        val plan = StretchAiResolver.toSavePlan(p, library)
        assertEquals(2, plan.updates.size) // both match exactly once the filler word "stretch" is dropped
        // a loose match (substring overlap) is shown with library values and never updates
        val loose = StretchAiResolver.resolve(
            ValidStretchRoutine("R", 5, listOf(ValidStretch("Hip openers", 99))), library, mode = StretchMergeMode.EDIT
        )
        assertEquals(30, loose.items[0].stretch.durationSeconds)
        assertTrue(StretchAiResolver.toSavePlan(loose, library).updates.isEmpty())
    }

    @Test fun generateModeKeepsExistingCueAndLegacyNeverUpdates() {
        val library = lib(Triple("Neck", 30, "mine"), Triple("Chest", 30, null))
        val rt = ValidStretchRoutine("R", 5, listOf(ValidStretch("Neck", 60, notes = "ai"), ValidStretch("Chest", 30, notes = "ai cue")))
        val gen = StretchAiResolver.toSavePlan(StretchAiResolver.resolve(rt, library, mode = StretchMergeMode.GENERATE), library)
        assertEquals("mine", gen.updates.single { it.id == "id0" }.notes)
        assertEquals(60, gen.updates.single { it.id == "id0" }.durationSeconds)
        assertEquals("ai cue", gen.updates.single { it.id == "id1" }.notes)
        assertTrue(StretchAiResolver.toSavePlan(StretchAiResolver.resolve(rt, library), library).updates.isEmpty())
    }

    @Test fun holdNudgeClamps() {
        val p = StretchAiResolver.resolve(ValidStretchRoutine("R", 5, listOf(ValidStretch("A", 30))), emptyList())
        assertEquals(1, p.withHold("s0", -5).items[0].stretch.durationSeconds)
        assertEquals(3600, p.withHold("s0", 99999).items[0].stretch.durationSeconds)
    }

    @Test fun singleParserValidatesAndClamps() {
        val ok = StretchSingleParser.parse("```json\n{\"type\":\"stretch\",\"name\":\"Pigeon\",\"durationSeconds\":\"45\",\"notes\":\"Square hips\"}\n```")
        assertEquals(ValidStretch("Pigeon", 45, null, "Square hips"), (ok as StretchSingleParser.Result.Ok).stretch)
        assertTrue(StretchSingleParser.parse("""{"name":"X"}""") is StretchSingleParser.Result.Bad)
        assertTrue(StretchSingleParser.parse("nope") is StretchSingleParser.Result.Bad)
        assertEquals(3600, ((StretchSingleParser.parse("""{"name":"X","seconds":99999}""")) as StretchSingleParser.Result.Ok).stretch.durationSeconds)
    }

    @Test fun promptsPerModeDiffer() {
        assertTrue(StretchAiPrompts.system(StretchAiMode.GENERATE, listOf("Neck"), true).contains("from a goal"))
        val edit = StretchAiPrompts.system(StretchAiMode.EDIT, listOf("Neck"), true)
        assertTrue(edit.contains("COMPLETE new routine") && edit.contains("Do NOT ask"))
        assertTrue(StretchAiPrompts.system(StretchAiMode.PASTE, emptyList(), false).contains("pasted"))
    }
}
