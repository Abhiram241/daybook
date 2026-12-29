package com.daybook.app.data.audit

import com.daybook.app.data.ai.AiProviderChoice
import com.daybook.app.data.ai.AiProviderId
import com.daybook.app.data.ai.AiProviderState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryAuditLogicTest {

    private fun gym(id: String, name: String, m: String = "CHEST", e: String = "BARBELL", t: String = "WEIGHT_REPS",
                    builtin: Boolean = false, created: Long = 1) =
        AuditEntry(id, AuditKind.GYM, name, m, e, t, builtin = builtin, createdAt = created)

    private fun stretch(id: String, name: String, secs: Int = 30) =
        AuditEntry(id, AuditKind.STRETCH, name, durationSeconds = secs, createdAt = 1)

    @Test fun `normalised key ignores case order plural and punctuation`() {
        assertEquals(LibraryAuditLogic.normalizedKey("Barbell Bench Press"), LibraryAuditLogic.normalizedKey("bench-press (barbell)"))
        assertEquals(LibraryAuditLogic.normalizedKey("Push-Ups"), LibraryAuditLogic.normalizedKey("pushup"))
        assertEquals(LibraryAuditLogic.normalizedKey("DB Curl"), LibraryAuditLogic.normalizedKey("Dumbbell Curls"))
    }

    @Test fun `exact normalised duplicates cluster with HIGH severity`() {
        val g = LibraryAuditLogic.findDuplicateGroups(listOf(gym("a", "Bench Press"), gym("b", "bench  press"), gym("c", "Squat", "QUADRICEPS")))
        assertEquals(1, g.size)
        assertEquals(setOf("a", "b"), g[0].memberIds.toSet())
        assertEquals(Severity.HIGH, g[0].severity)
    }

    @Test fun `different equipment is not a duplicate`() {
        val g = LibraryAuditLogic.findDuplicateGroups(listOf(gym("a", "Barbell Curl", "BICEPS"), gym("b", "Dumbbell Curl", "BICEPS", "DUMBBELL")))
        assertTrue(g.isEmpty())
    }

    @Test fun `distinguishing words keep variations apart`() {
        val g = LibraryAuditLogic.findDuplicateGroups(
            listOf(gym("a", "Bench Press"), gym("b", "Incline Bench Press"), gym("c", "Seated Row"), gym("d", "Row"))
        )
        assertTrue(g.isEmpty())
    }

    @Test fun `typo is a fuzzy MEDIUM duplicate`() {
        val g = LibraryAuditLogic.findDuplicateGroups(listOf(gym("a", "Romanian Deadlift", "HAMSTRINGS"), gym("b", "Romanian Deadlfit", "HAMSTRINGS")))
        // Same distinct word; typo handled by edit distance.
        assertEquals(1, g.size)
        assertEquals(Severity.MEDIUM, g[0].severity)
    }

    @Test fun `gym and stretch rows never cluster together`() {
        val g = LibraryAuditLogic.findDuplicateGroups(listOf(gym("a", "Hamstring Curl"), stretch("b", "Hamstring Curl")))
        assertTrue(g.isEmpty())
    }

    @Test fun `stretch duplicates cluster by name`() {
        val g = LibraryAuditLogic.findDuplicateGroups(listOf(stretch("a", "Hamstring Stretch"), stretch("b", "hamstring"), stretch("c", "Quad Stretch")))
        assertEquals(1, g.size)
        assertEquals(AuditKind.STRETCH, g[0].kind)
    }

    @Test fun `keeper prefers builtin then completeness then oldest`() {
        val builtin = gym("builtin:x", "Bench Press", builtin = true)
        val complete = gym("b", "Bench Press", created = 5)
        val partial = gym("c", "Bench Press", m = "OTHER", e = "OTHER", created = 1)
        assertEquals("builtin:x", LibraryAuditLogic.pickKeeper(listOf(partial, complete, builtin)).id)
        assertEquals("b", LibraryAuditLogic.pickKeeper(listOf(partial, complete)).id)
        val older = gym("d", "Bench Press", created = 2)
        assertEquals("d", LibraryAuditLogic.pickKeeper(listOf(complete, older)).id)
    }

    @Test fun `overlapping local and AI groups merge into one and keep builtin keeper`() {
        val entries = listOf(gym("builtin:a", "Bench Press", builtin = true), gym("b", "Bench Press"), gym("c", "Bench Presses")).associateBy { it.id }
        val g1 = DuplicateGroup("x", AuditKind.GYM, listOf("builtin:a", "b"), "builtin:a", "r1", Severity.HIGH, false)
        val g2 = DuplicateGroup("y", AuditKind.GYM, listOf("b", "c"), "c", "r2", Severity.MEDIUM, true)
        val merged = LibraryAuditLogic.mergeGroups(listOf(g1, g2), entries)
        assertEquals(1, merged.size)
        assertEquals(setOf("builtin:a", "b", "c"), merged[0].memberIds.toSet())
        assertEquals("builtin:a", merged[0].keeperId)
    }

    // ------------------------------------------------------------------ enum validation

    @Test fun `enum validation accepts only app values`() {
        assertEquals("UPPER_BACK", LibraryAuditLogic.validMuscle("upper back"))
        assertEquals("LOWER_BACK", LibraryAuditLogic.validMuscle(" lower-back "))
        assertNull(LibraryAuditLogic.validMuscle("PECS"))
        assertNull(LibraryAuditLogic.validMuscle(null))
        assertEquals("RESISTANCE_BAND", LibraryAuditLogic.validEquipment("resistance_band"))
        assertNull(LibraryAuditLogic.validEquipment("BODYWEIGHT"))
        assertEquals("DURATION", LibraryAuditLogic.validTracking("duration"))
        assertNull(LibraryAuditLogic.validTracking("TIME"))
    }

    private fun parse(s: String): JsonObject = Json.parseToJsonElement(s) as JsonObject

    @Test fun `AI reply ignores unknown ids and unknown enum values`() {
        val a = gym("real-a", "Cable Fly", m = "OTHER", e = "OTHER")
        val idMap = mapOf("i0" to a)
        val reply = parse(
            """{"fixes":[
              {"i":"i0","m":"CHEST","e":"CABLE","t":"NOPE","reason":"fly"},
              {"i":"zzz","m":"CHEST"},
              {"i":"i0","m":"PECS"}],
             "duplicates":[]}"""
        )
        val r = LibraryAuditLogic.parseAiReply(reply, idMap)
        assertEquals(setOf(AuditField.MUSCLE, AuditField.EQUIPMENT), r.fixes.map { it.field }.toSet())
        assertTrue(r.fixes.all { it.targetId == "real-a" && it.fromAi })
        assertEquals("CHEST", r.fixes.first { it.field == AuditField.MUSCLE }.after)
    }

    @Test fun `AI duplicate groups are validated and hallucinated merges dropped`() {
        val a = gym("a", "Bench Press"); val b = gym("b", "Bench Press Barbell"); val c = gym("c", "Dumbbell Fly", "CHEST", "DUMBBELL")
        val idMap = mapOf("i0" to a, "i1" to b, "i2" to c)
        val reply = parse(
            """{"fixes":[],"duplicates":[
              {"ids":["i0","i1"],"keeper":"i1","reason":"same"},
              {"ids":["i0","i2"],"keeper":"i0","reason":"bogus"},
              {"ids":["i0","nope"],"keeper":"i0"}]}"""
        )
        val r = LibraryAuditLogic.parseAiReply(reply, idMap)
        assertEquals(1, r.groups.size)
        assertEquals(setOf("a", "b"), r.groups[0].memberIds.toSet())
        assertEquals("b", r.groups[0].keeperId)
    }

    @Test fun `AI name change accepted only when cosmetic`() {
        val a = gym("a", "bench press")
        val r = LibraryAuditLogic.parseAiReply(
            parse("""{"fixes":[{"i":"i0","name":"Bench Press"}]}"""), mapOf("i0" to a)
        )
        assertEquals("Bench Press", r.fixes.single().after)
        val r2 = LibraryAuditLogic.parseAiReply(
            parse("""{"fixes":[{"i":"i0","name":"Totally Different"}]}"""), mapOf("i0" to a)
        )
        assertTrue(r2.fixes.isEmpty())
    }

    @Test fun `stretch AI duration must be in range`() {
        val s = stretch("s", "Calf Stretch", 30)
        val ok = LibraryAuditLogic.parseAiReply(parse("""{"fixes":[{"i":"i0","s":45}]}"""), mapOf("i0" to s))
        assertEquals("45", ok.fixes.single().after)
        val bad = LibraryAuditLogic.parseAiReply(parse("""{"fixes":[{"i":"i0","s":99999}]}"""), mapOf("i0" to s))
        assertTrue(bad.fixes.isEmpty())
    }

    // ------------------------------------------------------------------ local property checks

    @Test fun `local checks flag empty and invalid fields`() {
        val bad = gym("a", "Cable Fly", m = "", e = "WEIRD", t = "??")
        val fixes = LibraryAuditLogic.localPropertyFixes(listOf(bad))
        val fields = fixes.map { it.field }.toSet()
        assertTrue(AuditField.MUSCLE in fields && AuditField.EQUIPMENT in fields && AuditField.TRACKING in fields)
        assertTrue(fixes.first { it.field == AuditField.TRACKING }.after in LibraryAuditLogic.TRACKING_MODES)
        // The name hints should beat the generic OTHER fallback.
        assertEquals("CABLE", fixes.first { it.field == AuditField.EQUIPMENT }.after)
        assertEquals("CHEST", fixes.first { it.field == AuditField.MUSCLE }.after)
    }

    @Test fun `local checks flag impossible stretch holds`() {
        val fixes = LibraryAuditLogic.localPropertyFixes(listOf(stretch("a", "Zero", 0), stretch("b", "Huge", 99999), stretch("c", "Fine", 30)))
        assertEquals(setOf("a", "b"), fixes.map { it.targetId }.toSet())
        assertEquals("30", fixes.first { it.targetId == "a" }.after)
        assertEquals("3600", fixes.first { it.targetId == "b" }.after)
    }

    @Test fun `clean rows produce no fixes`() {
        assertTrue(LibraryAuditLogic.localPropertyFixes(listOf(gym("a", "Bench Press"), stretch("b", "Quad Stretch"))).isEmpty())
    }

    @Test fun `batching sorts by name and chunks to 40`() {
        val items = (0 until 95).map { gym("id$it", "Exercise ${it % 7} $it") }
        val b = LibraryAuditLogic.batches(items)
        assertEquals(listOf(40, 40, 15), b.map { it.size })
        val (json, idMap) = LibraryAuditLogic.batchJson(b[0])
        assertEquals(40, idMap.size)
        assertFalse("real ids must not be sent", json.contains("id1"))
    }

    // ------------------------------------------------------------------ provider choice

    @Test fun `provider pick prefers last then default then first keyed`() {
        fun st(vararg keyed: AiProviderId) = AiProviderId.entries.associateWith { AiProviderState(it, if (it in keyed) "k" else null, "m") }
        val s = st(AiProviderId.OPENAI, AiProviderId.ANTHROPIC)
        assertEquals(AiProviderId.ANTHROPIC, AiProviderChoice.pick(AiProviderId.ANTHROPIC, AiProviderId.OPENAI, s))
        assertEquals(AiProviderId.OPENAI, AiProviderChoice.pick(AiProviderId.OPENROUTER, AiProviderId.OPENAI, s))
        assertEquals(AiProviderId.OPENAI, AiProviderChoice.pick(null, null, s))
        assertNull(AiProviderChoice.pick(null, null, st()))
    }
}
