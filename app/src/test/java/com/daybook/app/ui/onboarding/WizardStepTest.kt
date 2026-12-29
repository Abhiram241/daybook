package com.daybook.app.ui.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/**
 * Interactive onboarding — [buildWizardSteps] (NameAsk omitted for an auto-derived name / replay),
 * the short step shape, [isLastWizardStep], and the pure demo-list helpers.
 */
class WizardStepTest {

    @Test fun `tour is core steps, then discover pages, then permissions`() {
        assertEquals(
            listOf(
                WizardStep.Look, WizardStep.FirstHabit, WizardStep.FirstIntake, WizardStep.NotificationButtons,
                WizardStep.DiscoverBeast, WizardStep.DiscoverHealth, WizardStep.DiscoverReports, WizardStep.DiscoverAi,
                WizardStep.Permissions
            ),
            OnboardingTourSteps
        )
    }

    @Test fun `skipTourTarget jumps to Permissions`() {
        val steps = buildWizardSteps(false)
        assertSame(WizardStep.Permissions, steps[skipTourTarget(steps)])
        assertEquals(0, skipTourTarget(emptyList()))
    }

    @Test fun `isDiscoverStep marks only the four feature pages`() {
        assertEquals(4, buildWizardSteps(false).count { isDiscoverStep(it) })
    }

    @Test fun `intake kinds map to real task types and have suggestions`() {
        assertEquals(com.daybook.app.data.model.TaskType.FOOD, IntakeKind.FOOD.taskType)
        assertEquals(com.daybook.app.data.model.TaskType.MED, IntakeKind.MEDICINE.taskType)
        assertEquals(com.daybook.app.data.model.TaskType.MED, IntakeKind.SUPPLEMENT.taskType)
        assertEquals(listOf("Breakfast", "Lunch", "Dinner", "Snack"), intakeSuggestions(IntakeKind.FOOD).map { it.label })
        assertEquals(listOf("Morning meds", "After-food meds"), intakeSuggestions(IntakeKind.MEDICINE).map { it.label })
        assertEquals(listOf("Vitamin D", "Omega-3", "Protein"), intakeSuggestions(IntakeKind.SUPPLEMENT).map { it.label })
    }

    @Test fun `untimed items sort after timed ones`() {
        val a = OnbItem("a", "Anytime", null, OnbKind.HABIT, "task")
        val b = OnbItem("b", "Early", LocalTime.of(7, 0), OnbKind.HABIT, "task")
        assertEquals(listOf("b", "a"), addOnbItem(addOnbItem(emptyList(), a), b).map { it.id })
    }

    @Test fun `buildWizardSteps includes NameAsk when no name was auto-derived`() {
        val steps = buildWizardSteps(hasAutoDerivedName = false)
        assertSame(WizardStep.NameAsk, steps.first())
        assertEquals(1 + OnboardingTourSteps.size, steps.size)
        assertTrue(steps.size in 8..12)
    }

    @Test fun `buildWizardSteps excludes NameAsk when a name was auto-derived`() {
        val steps = buildWizardSteps(hasAutoDerivedName = true)
        assertTrue(steps.none { it is WizardStep.NameAsk })
        assertEquals(OnboardingTourSteps, steps)
    }

    @Test fun `wizardStepName is non-blank and unique for every step`() {
        val names = buildWizardSteps(false).map { wizardStepName(it) }
        assertTrue(names.all { it.isNotBlank() })
        assertEquals(names.size, names.toSet().size)
    }

    @Test fun `suggestions are non-empty and never mention YouTube`() {
        (HabitSuggestions + IntakeSuggestions).forEach {
            assertTrue(it.label.isNotBlank())
            assertFalse(it.label.contains("YouTube", ignoreCase = true))
        }
        assertTrue(HabitSuggestions.size >= 4 && IntakeSuggestions.size >= 4)
    }

    @Test fun `addOnbItem ignores blank titles and keeps time order`() {
        val a = OnbItem("a", "Late", LocalTime.of(21, 0), OnbKind.HABIT, "task")
        val b = OnbItem("b", "Early", LocalTime.of(7, 0), OnbKind.INTAKE, "pill")
        val blank = OnbItem("c", "  ", LocalTime.of(8, 0), OnbKind.HABIT, "task")
        val list = addOnbItem(addOnbItem(addOnbItem(emptyList(), a), b), blank)
        assertEquals(listOf("b", "a"), list.map { it.id })
    }

    @Test fun `replyOnbItem changes only the target item`() {
        val a = OnbItem("a", "A", LocalTime.of(7, 0), OnbKind.HABIT, "task")
        val b = OnbItem("b", "B", LocalTime.of(8, 0), OnbKind.INTAKE, "pill")
        val out = replyOnbItem(listOf(a, b), "b", OnbStatus.SNOOZED)
        assertEquals(OnbStatus.PENDING, out[0].status)
        assertEquals(OnbStatus.SNOOZED, out[1].status)
    }

    @Test fun `isLastWizardStep is false before the final index`() {
        assertFalse(isLastWizardStep(currentStep = 0, stepCount = 10))
        assertFalse(isLastWizardStep(currentStep = 8, stepCount = 10))
    }

    @Test fun `isLastWizardStep is true on the final index`() {
        assertTrue(isLastWizardStep(currentStep = 9, stepCount = 10))
    }

    @Test fun `isLastWizardStep is true for a single-step wizard`() {
        assertTrue(isLastWizardStep(currentStep = 0, stepCount = 1))
    }
}
