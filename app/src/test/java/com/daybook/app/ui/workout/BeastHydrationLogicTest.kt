package com.daybook.app.ui.workout

import androidx.compose.ui.graphics.Color
import com.daybook.app.data.hydration.excludingHydration
import com.daybook.app.data.hydration.shouldShowHydrationMovedHint
import com.daybook.app.data.model.AppSettings
import com.daybook.app.data.model.FoodMedTask
import com.daybook.app.data.model.TaskType
import com.daybook.app.ui.components.ringFraction
import com.daybook.app.ui.workout.beast.BeastAccentColor
import com.daybook.app.ui.workout.beast.BeastAccentResolver
import com.daybook.app.ui.workout.beast.DominantHue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BeastHydrationLogicTest {
    @Test fun ringFractionClampsAndHandlesZeroGoal() {
        assertEquals(0f, ringFraction(500, 0), 0f)
        assertEquals(0f, ringFraction(0, 2000), 0f)
        assertEquals(0.5f, ringFraction(1000, 2000), 1e-6f)
        assertEquals(1f, ringFraction(5000, 2000), 0f)
    }

    private val themeAccent = Color(0xFFFF6A2B)

    @Test fun accentAlwaysFollowsThePalette() {
        assertEquals(Color.Green, BeastAccentResolver.resolve("any", "SKY", true, Color.Green))
        assertEquals(Color.Green, BeastAccentResolver.resolve("any", "THEME", false, Color.Green))
        assertEquals(BeastAccentColor.ORANGE.dark, BeastAccentResolver.resolve("any", null, true, null))
    }

    @Test fun deepGroundForEveryDarkPalette() {
        assertTrue(BeastAccentResolver.useDeepGround("black", true))
        assertFalse(BeastAccentResolver.useDeepGround("black", false))
    }

    @Test fun hydrationTasksHidden() {
        val tasks = listOf(
            FoodMedTask(label = "Lunch", type = TaskType.FOOD),
            FoodMedTask(label = "Water", type = TaskType.HYDRATION),
            FoodMedTask(label = "Pill", type = TaskType.MED)
        )
        assertEquals(listOf("Lunch", "Pill"), tasks.excludingHydration().map { it.label })
    }

    @Test fun movedHintOnlyForEnabledAndUnseen() {
        assertTrue(shouldShowHydrationMovedHint(AppSettings(hydrationEnabled = true, hydrationMovedHintSeen = false)))
        assertFalse(shouldShowHydrationMovedHint(AppSettings(hydrationEnabled = true, hydrationMovedHintSeen = true)))
        assertFalse(shouldShowHydrationMovedHint(AppSettings(hydrationEnabled = false, hydrationMovedHintSeen = false)))
    }

    @Test fun dominantHuePicksColourfulPixelsAndIgnoresGrey() {
        val grey = IntArray(100) { 0xFF808080.toInt() }
        assertNull(DominantHue.fromPixels(grey))
        val blueish = IntArray(100) { if (it < 80) 0xFF2060E0.toInt() else 0xFF808080.toInt() }
        assertNotNull(DominantHue.fromPixels(blueish))
    }
}
