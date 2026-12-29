package com.daybook.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private val entries = settingsEntries("Parchment · Inter", "All set", "Signed in", "Off")

    @Test fun `every row id appears exactly once`() {
        val ids = entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(12, ids.size)
    }

    @Test fun `blank query returns everything`() {
        assertEquals(entries, filterSettingsEntries(entries, "   "))
    }

    @Test fun `matches title case-insensitively`() {
        assertEquals(listOf(SettingsIds.APPEARANCE), filterSettingsEntries(entries, "APPEAR").map { it.id })
    }

    @Test fun `matches keywords that live on sub screens`() {
        assertTrue(filterSettingsEntries(entries, "quiet hours").any { it.id == SettingsIds.NOTIFICATIONS })
        assertTrue(filterSettingsEntries(entries, "font").any { it.id == SettingsIds.APPEARANCE })
    }

    @Test fun `matches live subtitle`() {
        assertEquals(listOf(SettingsIds.ACCOUNT), filterSettingsEntries(entries, "signed in").map { it.id })
    }

    @Test fun `all tokens must match`() {
        assertTrue(filterSettingsEntries(entries, "font zzzz").isEmpty())
    }

    @Test fun `grouping keeps section order and drops empty sections`() {
        val g = groupBySection(entries)
        assertEquals(SettingsSection.entries, g.map { it.first })
        val only = groupBySection(filterSettingsEntries(entries, "backup"))
        assertEquals(listOf(SettingsSection.DATA), only.map { it.first })
    }

    @Test fun `appearance subtitle shows theme name`() {
        assertEquals("Ocean · Soft", appearanceSummary("ocean", "Amber", "Inter"))
        assertEquals("System", appearanceSummary("system", "Amber", "Inter"))
            }
}
