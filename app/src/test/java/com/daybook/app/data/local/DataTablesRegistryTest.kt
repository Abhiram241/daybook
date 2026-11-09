package com.daybook.app.data.local

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** ROOM-06 guard: [DataTables.ALL] must list exactly the tables of the newest schema JSON. */
class DataTablesRegistryTest {

    private val names = DataTables.ALL.map { it.table }

    @Test
    fun noDuplicateTables() {
        assertEquals(names.toSet().size, names.size)
    }

    @Test
    fun everySchemaTableIsRegistered() {
        val missing = SchemaFilesTest.latestTables() - names.toSet()
        assertTrue("add to DataTables.ALL with explicit flags: $missing", missing.isEmpty())
    }

    @Test
    fun everyRegisteredTableExistsInSchema() {
        val stale = names.toSet() - SchemaFilesTest.latestTables()
        assertTrue("stale DataTables entries: $stale", stale.isEmpty())
    }

    @Test
    fun appSettingsIsTheOnlyTableOutsideTheWipe() {
        val outside = DataTables.ALL.filter { DataTables.Scope.SIGN_OUT_WIPE !in it.scopes }.map { it.table }
        assertEquals(listOf("app_settings"), outside)
        assertTrue(DataTables.DEVICE_LOCAL_NOTE.keys == setOf("app_settings"))
    }

    @Test
    fun aiExclusionsAreReplacedByFullImport() {
        val spec = DataTables.ALL.first { it.table == "ai_exclusions" }
        assertTrue(DataTables.Scope.FULL_IMPORT_REPLACE in spec.scopes)
    }

    @Test
    fun beastScopeIsWorkoutAndHealthOnly() {
        val beast = DataTables.ALL.filter { DataTables.Scope.BEAST_IMPORT_REPLACE in it.scopes }.map { it.table }.toSet()
        assertEquals(
            setOf(
                "exercises", "workout_sessions", "workout_exercises", "workout_sets",
                "workout_session_photos", "workout_routines", "workout_routine_exercises",
                "health_days", "health_sessions", "health_weight_readings",
            ),
            beast,
        )
    }

    @Test
    fun observedNamesMatchTodaysSyncList() {
        val expected = setOf(
            "habits", "habit_occurrences", "habit_events", "food_med_tasks", "food_med_occurrences",
            "food_med_events", "custom_categories", "custom_prompts", "exercises", "workout_sessions",
            "workout_exercises", "workout_sets", "workout_routines", "workout_routine_exercises",
            "health_days", "health_sessions", "health_weight_readings", "daily_report_ai_summaries",
            "app_settings", "ai_exclusions", "hydration_days",
        )
        assertEquals(expected, DataTables.observedNames.toSet())
        assertTrue("workout_session_photos stays unobserved", "workout_session_photos" !in DataTables.observedNames)
    }
}
