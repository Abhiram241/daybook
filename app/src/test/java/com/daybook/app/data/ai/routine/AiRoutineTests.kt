package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatRole
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.data.workout.WeightUnit
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiJsonExtractorTest {
    @Test fun plainJson() = assertNotNull(AiJsonExtractor.extractObject("""{"a":1}"""))
    @Test fun fenced() {
        val o = AiJsonExtractor.extractObject("Sure!\n```json\n{\"type\":\"question\",\"questions\":[\"x\"]}\n```\nbye")
        assertNotNull(o)
    }
    @Test fun proseWrapped() {
        val o = AiJsonExtractor.extractObject("Here you go: {\"name\":\"a } b\",\"n\":{\"z\":1}} thanks")
        assertEquals("a } b", (o!!["name"] as kotlinx.serialization.json.JsonPrimitive).content)
    }
    @Test fun skipsBrokenBraceThenFindsObject() = assertNotNull(AiJsonExtractor.extractObject("{oops then {\"a\":2}"))
    @Test fun noneAndBlank() {
        assertNull(AiJsonExtractor.extractObject("no json here"))
        assertNull(AiJsonExtractor.extractObject("   "))
    }
}

class RoutineValidatorTest {
    private fun routine(json: String, unit: WeightUnit = WeightUnit.KG) =
        (RoutineValidator.parse(json, unit) as ParsedReply.Routine).routine

    @Test fun clampsNumbers() {
        val r = routine("""{"type":"routine","exercises":[{"name":"X","sets":99,"reps":500,"restSeconds":9999,"durationSeconds":1,"weight":-5}]}""")
        val e = r.exercises.single()
        assertEquals(20, e.sets); assertEquals(100, e.reps); assertEquals(600, e.restSeconds)
        assertEquals(5, e.durationSeconds); assertEquals(0f, e.weightKg!!, 0f)
    }
    @Test fun stringNumbersRangesAndDurations() {
        val e = routine("""{"type":"routine","exercises":[{"name":"X","sets":"3","reps":"8-12","durationSeconds":"2 min"},{"name":"Y","duration":"1:30"}]}""").exercises
        assertEquals(3, e[0].sets); assertEquals(8, e[0].reps); assertEquals(120, e[0].durationSeconds)
        assertEquals(90, e[1].durationSeconds)
    }
    @Test fun poundsConvertToKg() {
        val e = routine("""{"type":"routine","exercises":[{"name":"X","weight":100,"weightUnit":"lb"}]}""").exercises.single()
        assertEquals(45.4f, e.weightKg!!, 0.05f)
        val d = routine("""{"type":"routine","exercises":[{"name":"X","weight":100}]}""", WeightUnit.LB).exercises.single()
        assertEquals(45.4f, d.weightKg!!, 0.05f)
        val k = routine("""{"type":"routine","exercises":[{"name":"X","weight":100,"weightUnit":"kg"}]}""", WeightUnit.LB).exercises.single()
        assertEquals(100f, k.weightKg!!, 0f)
    }
    @Test fun invalidEnumIsFatalWithHelpfulMessage() {
        val r = RoutineValidator.parse("""{"type":"routine","exercises":[{"name":"X","muscle":"WINGS","trackingMode":"SPEED"}]}""", WeightUnit.KG)
        val errs = (r as ParsedReply.Invalid).errors
        assertTrue(errs.any { "muscle" in it && "CHEST" in it })
        assertTrue(errs.any { "trackingMode" in it })
    }
    @Test fun aliasesAccepted() {
        val e = routine("""{"type":"routine","exercises":[{"name":"X","muscle":"abs","equipment":"bodyweight"}]}""").exercises.single()
        assertEquals(MuscleGroup.ABDOMINALS, e.muscle); assertEquals(Equipment.NONE, e.equipment)
    }
    @Test fun structuralErrors() {
        assertTrue(RoutineValidator.parse("", WeightUnit.KG) is ParsedReply.Invalid)
        assertTrue(RoutineValidator.parse("""{"type":"banana"}""", WeightUnit.KG) is ParsedReply.Invalid)
        assertTrue(RoutineValidator.parse("""{"type":"routine","exercises":[]}""", WeightUnit.KG) is ParsedReply.Invalid)
        assertTrue(RoutineValidator.parse("""{"type":"routine","exercises":[{"sets":3}]}""", WeightUnit.KG) is ParsedReply.Invalid)
        assertTrue(RoutineValidator.parse("""{"type":"question","questions":[]}""", WeightUnit.KG) is ParsedReply.Invalid)
    }
    @Test fun capsExerciseCountAndDefaultsName() {
        val ex = (1..60).joinToString(",") { """{"name":"E$it"}""" }
        val r = routine("""{"type":"routine","exercises":[$ex]}""")
        assertEquals(40, r.exercises.size); assertEquals("AI routine", r.name)
    }
}

class RoutineResolverTest {
    private fun resolve(json: String) =
        RoutineResolver.resolve((RoutineValidator.parse(json, WeightUnit.KG) as ParsedReply.Routine).routine, testCatalog)

    @Test fun existingMatchedNotCreated() {
        val p = resolve(ROUTINE_JSON)
        val i = p.items.single()
        assertEquals("builtin:bench-press-barbell", i.existingId); assertFalse(i.isNew)
        assertEquals(60f, i.weightKg!!, 0f)
        assertTrue(p.toSavePlan().newExercises.isEmpty())
    }
    @Test fun fuzzyTokenSetMatchAndPlural() {
        assertEquals("builtin:push-up", RoutineResolver.matchName("Push-ups", testCatalog)?.id)
        assertEquals("builtin:lateral-raise", RoutineResolver.matchName("Dumbbell Lateral Raises", testCatalog)?.id)
    }
    @Test fun containmentIsNotAMatch() {
        assertNull(RoutineResolver.matchName("Incline Bench Press", testCatalog))
        assertNull(RoutineResolver.matchName("Close Grip Push Up", testCatalog))
    }
    @Test fun unknownBecomesCustomWithSpec() {
        val p = resolve("""{"type":"routine","exercises":[{"name":"Cossack Squat","muscle":"QUADRICEPS","equipment":"NONE","trackingMode":"REPS_ONLY","reps":8,"howTo":"Sit to one side."}]}""")
        val i = p.items.single()
        assertTrue(i.isNew)
        val spec = i.newSpec!!
        assertEquals(MuscleGroup.QUADRICEPS, spec.muscle); assertEquals(Equipment.NONE, spec.equipment)
        assertEquals("REPS_ONLY", spec.trackingMode); assertEquals("Sit to one side.", spec.notes)
    }
    @Test fun stretchBecomesDurationEvenIfModelOmitsOrMisdeclaresMode() {
        val p = resolve("""{"type":"routine","exercises":[
            {"name":"Pigeon Stretch","muscle":"GLUTES","durationSeconds":45,"sets":2},
            {"name":"Doorway Chest Stretch","muscle":"CHEST","trackingMode":"WEIGHT_REPS","durationSeconds":30}]}""")
        p.items.forEach {
            assertEquals("DURATION", it.trackingMode); assertNull(it.reps); assertNull(it.weightKg)
        }
        assertEquals(45, p.items[0].durationSeconds)
        assertEquals("DURATION", p.items[0].newSpec!!.trackingMode)
    }
    @Test fun existingDurationExerciseDropsReps() {
        val i = resolve("""{"type":"routine","exercises":[{"name":"Plank","reps":10}]}""").items.single()
        assertEquals("DURATION", i.trackingMode); assertNull(i.reps); assertEquals(30, i.durationSeconds)
    }
    @Test fun sameNewExerciseSharedAcrossRows() {
        val p = resolve("""{"type":"routine","exercises":[{"name":"Zercher Squat"},{"name":"zercher  squat"}]}""")
        val plan = p.toSavePlan()
        assertEquals(1, plan.newExercises.size)
        assertEquals(plan.slots[0].newTempId, plan.slots[1].newTempId)
    }
    @Test fun editHelpers() {
        var p = resolve("""{"type":"routine","exercises":[{"name":"A1"},{"name":"B2"},{"name":"C3"}]}""")
        val keys = p.items.map { it.key }
        p = p.moved(keys[0], 1); assertEquals(listOf("B2", "A1", "C3"), p.items.map { it.name })
        p = p.moved(keys[2], 1); assertEquals(listOf("B2", "A1", "C3"), p.items.map { it.name })
        p = p.removed(keys[0]); assertEquals(listOf("B2", "C3"), p.items.map { it.name })
    }
    @Test fun renameRematchesToLibrary() {
        val item = resolve("""{"type":"routine","exercises":[{"name":"Weird Press"}]}""").items.single()
        assertTrue(item.isNew)
        val renamed = RoutineResolver.rename(item, "Bench Press", testCatalog)
        assertFalse(renamed.isNew); assertEquals("builtin:bench-press-barbell", renamed.existingId)
    }
}

class AiRoutineEngineTest {
    private val unit = WeightUnit.KG
    private fun history(vararg t: String) = t.mapIndexed { i, s -> ChatTurn(if (i % 2 == 0) AiChatRole.USER else AiChatRole.ASSISTANT, s) }

    @Test fun routineOnFirstTry() = runBlocking {
        val p = FakeAiProvider("```json\n$ROUTINE_JSON\n```")
        val r = AiRoutineEngine(p).run("k", "m", history("push day"), listOf("Bench Press (Barbell)"), unit)
        assertTrue(r is EngineResult.Routine)
        assertEquals(1, p.calls.size)
        val sys = p.calls[0][0]
        assertEquals(AiChatRole.SYSTEM, sys.role)
        assertTrue("Bench Press (Barbell)" in sys.content)
        assertTrue("DURATION" in sys.content)
    }
    @Test fun questionThenRoutineFlow() = runBlocking {
        val p = FakeAiProvider("""{"type":"question","questions":["How many sets?"]}""", ROUTINE_JSON)
        val session = AiRoutineSession(AiRoutineEngine(p), testCatalog, unit)
        val w = FakeWriter()
        val s1 = session.submit("bench press", "k", "m")
        assertTrue(s1 is SessionStep.Asked)
        assertEquals(listOf("How many sets?"), (s1 as SessionStep.Asked).questions)
        val s2 = session.submit("4 sets", "k", "m")
        assertTrue(s2 is SessionStep.Preview)
        // second call saw the whole conversation
        assertEquals(listOf(AiChatRole.SYSTEM, AiChatRole.USER, AiChatRole.ASSISTANT, AiChatRole.USER), p.calls[1].map { it.role })
        assertTrue(w.saved.isEmpty())
    }
    @Test fun retryOnInvalidFeedsErrorsBack() = runBlocking {
        val p = FakeAiProvider("not json at all", """{"type":"routine","exercises":[{"name":"X","muscle":"WINGS"}]}""", ROUTINE_JSON)
        val r = AiRoutineEngine(p).run("k", "m", history("x"), emptyList(), unit)
        assertTrue(r is EngineResult.Routine)
        assertEquals(3, p.calls.size)
        val last = p.calls[2].last().content
        assertTrue("invalid" in last && "WINGS" in last)
        assertEquals(AiChatRole.ASSISTANT, p.calls[2][p.calls[2].size - 2].role)
    }
    @Test fun retryExhausted() = runBlocking {
        val p = FakeAiProvider("garbage", "", "{}")
        val r = AiRoutineEngine(p, maxRetries = 2).run("k", "m", history("x"), emptyList(), unit)
        assertTrue(r is EngineResult.Failure); assertEquals(3, p.calls.size)
    }
    @Test fun providerFailureNotRetriedAndRolledBack() = runBlocking {
        val p = FakeAiProvider(mutableListOf(AiResult.Failure("No internet")))
        val session = AiRoutineSession(AiRoutineEngine(p), testCatalog, unit)
        val s = session.submit("push", "k", "m")
        assertEquals("No internet", (s as SessionStep.Failed).message)
        assertEquals(1, p.calls.size)
        assertTrue(session.turns.isEmpty())
    }
    @Test fun questionCapForcesRoutine() = runBlocking {
        val q = """{"type":"question","questions":["more?"]}"""
        val h = history("a", q, "b", q, "c", q, "d")
        val p = FakeAiProvider(q, ROUTINE_JSON)
        val r = AiRoutineEngine(p).run("k", "m", h, emptyList(), unit)
        assertTrue(r is EngineResult.Routine)
        assertTrue("Do NOT ask questions" in p.calls[0][0].content)
        assertEquals(2, p.calls.size)
    }
    @Test fun catalogNamesBoundedAndRelevantFirst() {
        val names = (1..2000).map { "Exercise Number $it" } + "Zottman Curl"
        val sel = RoutinePromptBuilder.selectCatalogNames(names, "zottman curl please")
        assertTrue(sel.size <= RoutineLimits.CATALOG_NAMES_MAX)
        assertTrue(sel.sumOf { it.length + 1 } <= RoutineLimits.CATALOG_CHARS_MAX)
        assertEquals("Zottman Curl", sel.first())
    }
}

class AiRoutineSaveTest {
    @Test fun nothingSavedUntilConfirm() = runBlocking {
        val p = FakeAiProvider("""{"type":"routine","exercises":[{"name":"Cossack Squat","muscle":"QUADRICEPS","equipment":"NONE","trackingMode":"REPS_ONLY"},{"name":"Plank","durationSeconds":40}]}""")
        val w = FakeWriter()
        val session = AiRoutineSession(AiRoutineEngine(p), testCatalog, WeightUnit.KG)
        val step = session.submit("my routine", "k", "m") as SessionStep.Preview
        val edited = step.preview.withName("Mine").removed(step.preview.items[1].key)
        assertTrue(w.saved.isEmpty())
        val id = session.confirm(w, edited)
        assertEquals("routine-1", id)
        assertEquals(1, w.saved.size)
        val plan = w.saved.single()
        assertEquals("Mine", plan.routineName); assertEquals(1, plan.slots.size); assertEquals(1, plan.newExercises.size)
    }
    @Test fun confirmRejectsEmptyPreview() {
        val session = AiRoutineSession(AiRoutineEngine(FakeAiProvider()), testCatalog, WeightUnit.KG)
        val w = FakeWriter()
        val ex = runCatching { runBlocking { session.confirm(w, RoutinePreview("", null, emptyList())) } }.exceptionOrNull()
        assertTrue(ex is IllegalArgumentException); assertTrue(w.saved.isEmpty())
    }
}
