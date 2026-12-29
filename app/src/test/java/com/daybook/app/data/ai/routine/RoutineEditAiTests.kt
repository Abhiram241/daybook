package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.WeightUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RoutineEditAiTests {

    private fun item(key: String, name: String, id: String?, sets: Int = 3, reps: Int? = 10, kg: Float? = 50f, rest: Int? = 60, mode: String = "WEIGHT_REPS") =
        PreviewItem(key, name, id, null, mode, sets, reps, kg, null, null, rest, null)

    private val before = RoutinePreview(
        "Push", null,
        listOf(item("a", "Bench Press", "b1"), item("b", "Push Up", "p1", kg = null, mode = "REPS_ONLY"), item("c", "Plank", "pl", reps = null, kg = null, mode = "DURATION").copy(durationSeconds = 30))
    )

    @Test fun diffDetectsAddedRemovedChanged() {
        val after = RoutinePreview(
            "Push", null,
            listOf(
                item("x", "Bench Press", "b1", sets = 4, kg = 52.5f),
                item("y", "Push Up", "p1", kg = null, mode = "REPS_ONLY"),
                item("z", "Lateral Raise", "lr")
            )
        )
        val d = RoutineDiff.compute(before, after)
        assertEquals(DiffStatus.CHANGED, d.rows[0].status)
        assertEquals("a", d.rows[0].beforeKey)
        assertEquals(listOf("Sets", "Weight"), d.rows[0].changes.map { it.label })
        assertEquals("3", d.rows[0].changes[0].before); assertEquals("4", d.rows[0].changes[0].after)
        assertEquals(DiffStatus.UNCHANGED, d.rows[1].status)
        assertEquals(DiffStatus.ADDED, d.rows[2].status)
        assertEquals(listOf("Plank"), d.removed.map { it.name })
        assertEquals(1, d.addedCount); assertEquals(1, d.changedCount)
        assertTrue(!d.isEmpty)
    }

    @Test fun diffIdenticalIsEmptyAndDetectsMoves() {
        assertTrue(RoutineDiff.compute(before, before).isEmpty)
        val swapped = before.copy(items = listOf(before.items[1], before.items[0], before.items[2]))
        val d = RoutineDiff.compute(before, swapped)
        assertTrue(d.rows.any { it.status == DiffStatus.MOVED })
        assertTrue(!d.isEmpty)
    }

    @Test fun diffPairsDuplicatesInOrderAndNamesNewByName() {
        val b = RoutinePreview("R", null, listOf(item("1", "Curl", "c"), item("2", "Curl", "c", sets = 5), item("3", "Custom Move", null)))
        val a = RoutinePreview("R", null, listOf(item("n1", "Curl", "c"), item("n2", "Curl", "c", sets = 5), item("n3", "custom move", null)))
        val d = RoutineDiff.compute(b, a)
        assertEquals(listOf("1", "2", "3"), d.rows.map { it.beforeKey })
        assertTrue(d.isEmpty)
    }

    @Test fun routineJsonRoundTripsThroughValidator() {
        val json = RoutineAiPrompts.routineToJson(before.copy(name = "Push \"A\""), WeightUnit.KG)
        val parsed = RoutineValidator.parse(json, WeightUnit.KG) as ParsedReply.Routine
        assertEquals("Push \"A\"", parsed.routine.name)
        assertEquals(3, parsed.routine.exercises.size)
        assertEquals(50f, parsed.routine.exercises[0].weightKg!!, 0.01f)
        assertEquals(30, parsed.routine.exercises[2].durationSeconds)
    }

    @Test fun briefMessageMentionsChoices() {
        val m = RoutineBrief(goal = "Hypertrophy", level = "Beginner", equipment = setOf("Dumbbells", "Bands"), minutes = 30, daysPerWeek = 3, freeText = "sore knee").toUserMessage()
        assertTrue("Hypertrophy" in m && "Beginner" in m && "Bands, Dumbbells" in m && "30 minutes" in m && "sore knee" in m)
        assertTrue(!RoutineBrief().isMeaningful)
    }

    @Test fun editorRetriesOnInvalidJsonThenSucceeds() = runBlocking {
        val fake = FakeAiProvider("sorry, here you go", ROUTINE_JSON)
        val r = RoutineAiEditor(fake).edit("k", "m", before, "make it 4 sets", testCatalog.map { it.name }, WeightUnit.KG)
        assertTrue(r is EditResult.Proposal)
        assertEquals(2, fake.calls.size)
        assertTrue(fake.calls[1].last().content.contains("invalid"))
        assertTrue(fake.calls[0].first().content.contains("FULL updated routine"))
        assertTrue(fake.calls[0][1].content.contains("make it 4 sets"))
    }

    @Test fun editorTreatsQuestionAsRetryAndGivesUp() = runBlocking {
        val q = """{"type":"question","questions":["how long?"]}"""
        val r = RoutineAiEditor(FakeAiProvider(q, q, q)).edit("k", "m", before, "x", emptyList(), WeightUnit.KG)
        assertTrue(r is EditResult.Failure)
    }

    @Test fun editorPropagatesProviderFailure() = runBlocking {
        val r = RoutineAiEditor(FakeAiProvider()).edit("k", "m", before, "x", emptyList(), WeightUnit.KG)
        assertEquals("no more replies", (r as EditResult.Failure).message)
    }

    @Test fun alternativesParseObjectsStringsAndExclusions() {
        val t = """```json
{"type":"alternatives","alternatives":[{"name":"Dumbbell Press","reason":"same chest"},"Push Up","bench press",{"name":"Dumbbell Press"}]}
```"""
        val a = AlternativesParser.parse(t, exclude = listOf("Bench Press"))
        assertEquals(listOf("Dumbbell Press", "Push Up"), a.map { it.name })
        assertEquals("same chest", a[0].reason)
        assertTrue(AlternativesParser.parse("nope").isEmpty())
    }

    @Test fun alternativesRepairRetry() = runBlocking {
        val fake = FakeAiProvider("garbage", """{"alternatives":["Push Up"]}""")
        val r = RoutineAiEditor(fake).alternatives("k", "m", "Bench Press", "CHEST", "BARBELL", listOf("Bench Press"), "", emptyList())
        assertEquals("Push Up", (r as AlternativesResult.Found).items.single().name)
        assertNotNull(fake.calls[1])
    }

    @Test fun generateEngineUsesCoachPromptAndNeverAsks() = runBlocking {
        val fake = FakeAiProvider(ROUTINE_JSON)
        val e = AiRoutineEngine(fake, generate = true)
        val res = e.run("k", "m", listOf(ChatTurn(com.daybook.app.data.ai.AiChatRole.USER, "Goal: Build muscle")), testCatalog.map { it.name }, WeightUnit.KG)
        assertTrue(res is EngineResult.Routine)
        val sys = fake.calls[0].first().content
        assertTrue("coach" in sys && "Do NOT ask questions" in sys)
    }
}
