package com.daybook.app.data.local

/**
 * ROOM-06: single source of truth for "which Room tables does sync / wipe / import care about".
 *
 * Stretches contract: a new Room entity cannot reach a green build until it is added to [ALL]
 * with explicit flags, because `DataTablesRegistryTest` compares [ALL] with the newest committed
 * schema JSON (which `SchemaFilesTest` forces you to commit). A forgotten entry therefore fails
 * on the JVM instead of silently skipping sync invalidation or a wipe.
 *
 * Flags reproduce the behaviour that was previously hand-listed in CloudSyncRepository
 * (`DATA_TABLES`, `wipeAllLocalData`) and ExportImportRepository (`importAllData`,
 * `importBeastModeBackup`).
 */
object DataTables {

    enum class Scope { SIGN_OUT_WIPE, FULL_IMPORT_REPLACE, BEAST_IMPORT_REPLACE }

    /** [clear] is only ever called, never read, so the JVM tests can inspect the rest without Room. */
    class Spec(
        val table: String,
        val observed: Boolean,
        val scopes: Set<Scope>,
        val clear: suspend (AppDatabase) -> Unit,
    )

    private val WIPE_AND_FULL = setOf(Scope.SIGN_OUT_WIPE, Scope.FULL_IMPORT_REPLACE)
    private val ALL_SCOPES = setOf(Scope.SIGN_OUT_WIPE, Scope.FULL_IMPORT_REPLACE, Scope.BEAST_IMPORT_REPLACE)

    /** Children first, as the old hand-written lists did (readability only; there are no FKs). */
    val ALL: List<Spec> = listOf(
        Spec("habit_events", true, WIPE_AND_FULL) { it.habitEventDao().deleteAll() },
        Spec("food_med_events", true, WIPE_AND_FULL) { it.foodMedEventDao().deleteAll() },
        Spec("habit_occurrences", true, WIPE_AND_FULL) { it.habitOccurrenceDao().deleteAll() },
        Spec("food_med_occurrences", true, WIPE_AND_FULL) { it.foodMedOccurrenceDao().deleteAll() },
        Spec("habits", true, WIPE_AND_FULL) { it.habitDao().deleteAll() },
        Spec("food_med_tasks", true, WIPE_AND_FULL) { it.foodMedTaskDao().deleteAll() },
        Spec("custom_categories", true, WIPE_AND_FULL) { it.customCategoryDao().deleteAll() },
        Spec("custom_prompts", true, WIPE_AND_FULL) { it.customPromptDao().deleteAll() },
        // ROOM-07: exclusions point at one account's items; a full import must replace them too.
        Spec("ai_exclusions", true, WIPE_AND_FULL) { it.aiExclusionDao().deleteAll() },
        Spec("hydration_days", true, WIPE_AND_FULL) { it.hydrationDao().deleteAll() },
        Spec("workout_sets", true, ALL_SCOPES) { it.workoutDao().deleteAllSets() },
        Spec("workout_exercises", true, ALL_SCOPES) { it.workoutDao().deleteAllExercises() },
        Spec("workout_sessions", true, ALL_SCOPES) { it.workoutDao().deleteAllSessions() },
        Spec("workout_session_photos", false, ALL_SCOPES) { it.workoutPhotoDao().deleteAll() },
        Spec("workout_routine_exercises", true, ALL_SCOPES) { it.routineDao().deleteAllRoutineExercises() },
        Spec("workout_routines", true, ALL_SCOPES) { it.routineDao().deleteAllRoutines() },
        Spec("exercises", true, ALL_SCOPES) { it.exerciseDao().deleteAll() },
        Spec("health_sessions", true, ALL_SCOPES) { it.healthDao().deleteAllSessions() },
        Spec("health_days", true, ALL_SCOPES) { it.healthDao().deleteAllDays() },
        Spec("health_weight_readings", true, ALL_SCOPES) { it.healthDao().deleteAllWeightReadings() },
        Spec("daily_report_ai_summaries", true, WIPE_AND_FULL) { it.dailyReportAiSummaryDao().deleteAll() },
        // v41 Stretches: SYNC-scoped (observed) and replaced by full/Beast imports like routines.
        Spec("stretch_routine_items", true, ALL_SCOPES) { it.stretchDao().deleteAllItems() },
        Spec("stretch_routines", true, ALL_SCOPES) { it.stretchDao().deleteAllRoutines() },
        Spec("stretches", true, ALL_SCOPES) { it.stretchDao().deleteAllStretches() },
        Spec("stretch_runs", true, ALL_SCOPES) { it.stretchDao().deleteAllRuns() },
        Spec("stretch_tombstones", true, ALL_SCOPES) { it.stretchDao().deleteAllTombstones() },
        // v40: per-item snoozes are device-local (never synced/exported). Wiped on sign-out because
        // the item ids belong to the account; not observed, so editing one never triggers a sync.
        Spec("item_snoozes", false, setOf(Scope.SIGN_OUT_WIPE)) { it.itemSnoozeDao().deleteAll() },
        // Device-local settings: observed (synced AI columns live here) but never wiped/replaced.
        Spec("app_settings", true, emptySet()) { },
    )

    /** For `InvalidationTracker.Observer(...)`; replaces CloudSyncRepository.DATA_TABLES. */
    val observedNames: Array<String> = ALL.filter { it.observed }.map { it.table }.toTypedArray()

    /** Why a table is excluded from the wipe/replace scopes. */
    val DEVICE_LOCAL_NOTE: Map<String, String> = mapOf(
        "app_settings" to "device-local settings (theme, lock, nav); only some columns sync",
    )

    /** Caller wraps this in `db.withTransaction { }`. */
    suspend fun clear(db: AppDatabase, scope: Scope) {
        ALL.filter { scope in it.scopes }.forEach { it.clear(db) }
    }
}
