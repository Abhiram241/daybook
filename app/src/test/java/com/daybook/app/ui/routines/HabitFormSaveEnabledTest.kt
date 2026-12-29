package com.daybook.app.ui.routines

import com.daybook.app.data.model.HabitType
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [habitFormSaveEnabled]: habits optional-time round (plan §8) — every type needs only a
 * non-blank title; INDIVIDUAL / JOURNAL with no time save as untimed ("All day").
 */
class HabitFormSaveEnabledTest {

    @Test fun individual_timeOptional() {
        assertTrue(habitFormSaveEnabled("Drink water", HabitType.INDIVIDUAL, timeCount = 0))
        assertTrue(habitFormSaveEnabled("Drink water", HabitType.INDIVIDUAL, timeCount = 1))
    }

    @Test fun journal_timeOptional() {
        assertTrue(habitFormSaveEnabled("Evening reflection", HabitType.JOURNAL, timeCount = 0))
        assertTrue(habitFormSaveEnabled("Evening reflection", HabitType.JOURNAL, timeCount = 1))
    }

    @Test fun isUntimed_onlyIndividualAndJournalWithNoTimes() {
        assertTrue(habitFormIsUntimed(HabitType.INDIVIDUAL, 0))
        assertTrue(habitFormIsUntimed(HabitType.JOURNAL, 0))
        assertFalse(habitFormIsUntimed(HabitType.INDIVIDUAL, 1))
        assertFalse(habitFormIsUntimed(HabitType.JOURNAL, 2))
        assertFalse(habitFormIsUntimed(HabitType.BATCH, 0))
        assertFalse(habitFormIsUntimed(HabitType.STREAK, 0))
    }

    @Test fun nextReminderPreview_noneWhenNoTimes() {
        org.junit.Assert.assertNull(nextReminderPreviewText(0, "Today at 9:00 AM"))
        org.junit.Assert.assertNull(nextReminderPreviewText(1, ""))
        org.junit.Assert.assertEquals("Today at 9:00 AM", nextReminderPreviewText(1, "Today at 9:00 AM"))
    }

    @Test fun batch_needsOnlyTitle() {
        assertTrue(habitFormSaveEnabled("Evening check", HabitType.BATCH, timeCount = 0))
    }

    @Test fun streak_needsOnlyTitle() {
        assertTrue(habitFormSaveEnabled("No smoking", HabitType.STREAK, timeCount = 0))
    }

    @Test fun blankTitle_alwaysFalse() {
        assertFalse(habitFormSaveEnabled("", HabitType.INDIVIDUAL, timeCount = 3))
        assertFalse(habitFormSaveEnabled("   ", HabitType.BATCH, timeCount = 0))
        assertFalse(habitFormSaveEnabled("", HabitType.STREAK, timeCount = 0))
        assertFalse(habitFormSaveEnabled("", HabitType.JOURNAL, timeCount = 3))
    }
}
