package com.daybook.app.ui.routines

import com.daybook.app.data.model.DayOfWeek
import com.daybook.app.data.model.HabitType
import com.daybook.app.data.model.RedFlag
import com.daybook.app.data.model.TaskType
import com.daybook.app.ui.foodmed.FoodMedFormState
import com.daybook.app.ui.icons.Icons
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormStateSaversTest {
    @Test fun habitRoundTrip() {
        val s = HabitFormState().apply {
            title = "Read"; description = "d"; iconKey = "book"; tintName = "BLUE"; type = HabitType.JOURNAL
            times.addAll(listOf(LocalTime.of(8, 0), LocalTime.of(21, 30)))
            activeDays.add(DayOfWeek.values().first())
            snooze = 25; promptMessage = "p"; motivation = "m"
            streakStartedAt = 1234567890123L; streakLongest = 7
            journalQuestions.addAll(listOf("a", "b"))
        }
        val r = restoreHabitFormState(s.snapshot())
        assertEquals(s.snapshot(), r.snapshot())
        assertEquals(LocalTime.of(21, 30), r.times[1])
        assertEquals(1234567890123L, r.streakStartedAt)
    }

    @Test fun habitEmptyAndNullStreak() {
        val r = restoreHabitFormState(HabitFormState().snapshot().filterValues { it != null })
        assertNull(r.streakStartedAt)
        assertTrue(r.times.isEmpty())
        assertEquals(HabitType.INDIVIDUAL, r.type)
    }

    @Test fun habitUnknownEnumAndGarbageFallBack() {
        val r = restoreHabitFormState(
            mapOf("type" to "NOPE", "times" to arrayListOf("zz", "07:15"), "activeDays" to arrayListOf("BAD"), "snooze" to "x")
        )
        assertEquals(HabitType.INDIVIDUAL, r.type)
        assertEquals(listOf(LocalTime.of(7, 15)), r.times.toList())
        assertTrue(r.activeDays.isEmpty())
        assertEquals(10, r.snooze)
    }

    @Test fun foodMedRoundTrip() {
        val s = FoodMedFormState().apply {
            label = "Pill"; type = TaskType.MED; iconKey = "medication"; iconTouched = true; tintName = "RED"
            times.add(LocalTime.of(9, 5)); snooze = 15; customCategory = "c"; newCategoryDraft = "nc"
            promptMessage = "pm"; newPromptDraft = "np"; motivation = "mo"
            defaultRedFlag = RedFlag.values().last(); defaultSuspectedFood = "x"; defaultOutsideFood = true
        }
        val r = restoreFoodMedFormState(s.snapshot())
        assertEquals(s.snapshot(), r.snapshot())
    }

    @Test fun foodMedNullsAndBadEnum() {
        val r = restoreFoodMedFormState(mapOf("type" to "??", "defaultRedFlag" to "??"))
        assertNull(r.customCategory)
        assertNull(r.promptMessage)
        assertEquals(TaskType.FOOD, r.type)
        assertEquals(RedFlag.NONE, r.defaultRedFlag)
    }

    @Test fun snoozeSeedTable() {
        assertTrue(shouldSeedSnooze(seeded = false, current = 10, default = 20))
        assertFalse(shouldSeedSnooze(seeded = true, current = 10, default = 20))
        assertFalse(shouldSeedSnooze(seeded = false, current = 10, default = 10)) // initial emission must not burn the seed
        assertFalse(shouldSeedSnooze(seeded = false, current = 15, default = 20)) // user edit wins
    }

    @Test fun updateTimeMergesDuplicates() {
        val t = mutableListOf(LocalTime.of(8, 0), LocalTime.of(9, 0), LocalTime.of(10, 0))
        t.updateTimeMerging(2, LocalTime.of(8, 0))
        assertEquals(listOf(LocalTime.of(8, 0), LocalTime.of(9, 0)), t)
        t.updateTimeMerging(0, LocalTime.of(11, 0))
        assertEquals(listOf(LocalTime.of(9, 0), LocalTime.of(11, 0)), t)
        t.updateTimeMerging(5, LocalTime.of(1, 0)) // out of range: no-op
        assertEquals(2, t.size)
    }

    @Test fun curatedIconsAreUniqueForLazyKeys() {
        val icons = Icons.getCuratedIconSet()
        assertEquals(icons.size, icons.toSet().size)
    }
}
