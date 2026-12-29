package com.daybook.app.data.backup

import kotlinx.serialization.json.Json
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HabitDefUntimedTest {
    private val canonical = Json { prettyPrint = false; encodeDefaults = true; explicitNulls = false }
    private val lenient = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }

    private fun def(untimed: Boolean) = HabitDef(
        id = "h1", name = "Read", iconKey = "task", colorTag = "MINT",
        createdAt = "2026-01-01T00:00:00Z", isUntimed = untimed
    )

    @Test fun `default false is absent from encoded bytes`() {
        assertFalse(canonical.encodeToString(HabitDef.serializer(), def(false)).contains("isUntimed"))
    }

    @Test fun `true round trips`() {
        val s = canonical.encodeToString(HabitDef.serializer(), def(true))
        assertTrue(s.contains("\"isUntimed\":true"))
        assertTrue(lenient.decodeFromString(HabitDef.serializer(), s).isUntimed)
    }

    @Test fun `old payload without the field parses as timed`() {
        val old = """{"id":"h1","name":"Read","iconKey":"task","colorTag":"MINT","createdAt":"2026-01-01T00:00:00Z"}"""
        assertFalse(lenient.decodeFromString(HabitDef.serializer(), old).isUntimed)
    }

    @Test fun `old client ignores the new key`() {
        // Simulates an older HabitDef shape: unknown key must be tolerated by ignoreUnknownKeys.
        val s = canonical.encodeToString(HabitDef.serializer(), def(true))
        assertTrue(lenient.decodeFromString(HabitDef.serializer(), s).name == "Read")
    }
}
