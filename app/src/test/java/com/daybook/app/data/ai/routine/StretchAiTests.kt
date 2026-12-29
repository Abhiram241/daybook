package com.daybook.app.data.ai.routine

import com.daybook.app.data.model.Stretch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StretchAiTests {

    private fun existing(vararg names: String) = names.mapIndexed { i, n ->
        Stretch(id = "id$i", name = n, durationSeconds = 30, createdAt = 0, updatedAt = 0)
    }

    private fun routine(json: String) = StretchAiValidator.parse(json) as StretchParsedReply.Routine

    @Test fun parsesFencedRoutineAndClamps() {
        val r = routine(
            "Sure!\n```json\n{\"type\":\"routine\",\"name\":\"Morning\",\"prepSeconds\":9999," +
                "\"items\":[{\"name\":\"Hamstring stretch\",\"durationSeconds\":99999,\"repeats\":\"2 times\"}," +
                "{\"name\":\"Neck\",\"durationSeconds\":\"20\",\"prepSeconds\":3}]}\n```"
        ).routine
        assertEquals("Morning", r.name)
        assertEquals(600, r.prepSeconds)
        assertEquals(3600, r.items[0].durationSeconds)
        assertEquals("2 times", r.items[0].repeats)
        assertEquals(20, r.items[1].durationSeconds)
        assertEquals(3, r.items[1].prepOverrideSeconds)
    }

    @Test fun missingDurationDefaultsAndWarns() {
        val p = routine("""{"type":"routine","items":[{"name":"Child's pose"}]}""")
        assertEquals(StretchAiLimits.DURATION_DEFAULT, p.routine.items[0].durationSeconds)
        assertEquals(StretchAiLimits.ROUTINE_NAME_DEFAULT, p.routine.name)
        assertTrue(p.warnings.isNotEmpty())
    }

    @Test fun nameLessItemsSkippedAndAllBadIsInvalid() {
        val ok = routine("""{"type":"routine","items":[{"durationSeconds":30},{"name":"A","durationSeconds":10}]}""")
        assertEquals(1, ok.routine.items.size)
        assertTrue(StretchAiValidator.parse("""{"type":"routine","items":[{"durationSeconds":30}]}""") is StretchParsedReply.Invalid)
    }

    @Test fun questionsParsedAndCapped() {
        val q = StretchAiValidator.parse("""{"type":"question","questions":["a","b","c","d","e"," "]}""")
        assertEquals(4, (q as StretchParsedReply.Question).questions.size)
        assertTrue(StretchAiValidator.parse("""{"type":"question","questions":[]}""") is StretchParsedReply.Invalid)
    }

    @Test fun garbageIsInvalid() {
        assertTrue(StretchAiValidator.parse("not json at all") is StretchParsedReply.Invalid)
        assertTrue(StretchAiValidator.parse("""{"type":"banana"}""") is StretchParsedReply.Invalid)
    }

    @Test fun capsItemCount() {
        val items = (1..80).joinToString(",") { """{"name":"S$it","durationSeconds":10}""" }
        val p = routine("""{"type":"routine","items":[$items]}""")
        assertEquals(StretchAiLimits.MAX_ITEMS, p.routine.items.size)
    }

    @Test fun resolverMatchesExistingIgnoringCaseAndFillerWord() {
        val lib = existing("Hamstring Stretch", "Neck rolls")
        val p = StretchAiResolver.resolve(
            ValidStretchRoutine("r", 5, listOf(ValidStretch("hamstring"), ValidStretch("NECK ROLLS!"), ValidStretch("Calf raise hold"))),
            lib
        )
        assertEquals("id0", p.items[0].matchedId)
        assertEquals("id1", p.items[1].matchedId)
        assertNull(p.items[2].matchedId)
        assertTrue(p.items[2].isNew)
    }

    @Test fun resolverDoesNotMatchLooseSubstrings() {
        val p = StretchAiResolver.resolve(
            ValidStretchRoutine("r", 5, listOf(ValidStretch("Hip flexor stretch"))), existing("Hip")
        )
        assertNull(p.items[0].matchedId)
    }

    @Test fun savePlanDedupesSameNewNameAndKeepsOrder() {
        val p = StretchAiResolver.resolve(
            ValidStretchRoutine(
                "r", 5,
                listOf(ValidStretch("Quad stretch"), ValidStretch("Hamstring", prepOverrideSeconds = 2), ValidStretch("quad Stretch!"))
            ),
            existing("Hamstring stretch")
        )
        val plan = StretchAiResolver.toSavePlan(p)
        assertEquals(1, plan.newStretches.size)
        assertEquals(3, plan.slots.size)
        assertEquals(plan.slots[0].newTempKey, plan.slots[2].newTempKey)
        assertEquals("id0", plan.slots[1].existingId)
        assertEquals(2, plan.slots[1].prepOverrideSeconds)
    }

    @Test fun previewEditingAndCanSave() {
        val p = StretchAiResolver.resolve(ValidStretchRoutine("r", 5, listOf(ValidStretch("A"), ValidStretch("B"))), emptyList())
        val moved = p.moved("s0", 1)
        assertEquals("B", moved.items[0].stretch.name)
        assertEquals("A", moved.moved("s0", 5).items[1].stretch.name) // out of range = no-op
        val empty = p.removed("s0").removed("s1")
        assertFalse(empty.canSave)
        assertFalse(p.withName(" ").canSave)
    }

    @Test fun rematchAfterRename() {
        val lib = existing("Cat cow")
        val item = StretchAiResolver.resolve(ValidStretchRoutine("r", 5, listOf(ValidStretch("Zzz"))), lib).items[0]
        assertTrue(item.isNew)
        assertEquals("id0", StretchAiResolver.rematch(item, "cat cow", lib).matchedId)
    }

    @Test fun promptListsNamesAndQuestionRule() {
        val on = StretchPromptBuilder.systemPrompt(listOf("Cat cow"), true)
        assertTrue(on.contains("Cat cow") && on.contains("Ask questions only"))
        assertTrue(StretchPromptBuilder.systemPrompt(emptyList(), false).contains("Do NOT ask questions"))
    }
}
