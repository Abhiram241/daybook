package com.daybook.app.ui.workout

/**
 * A5 (§3.6.6) — one source of truth for Beast Mode's route ids. `MainActivity`'s `showNav` gate
 * (§3.6.7), the accent gate (§3.8.3) and the nav item list all read from here rather than
 * repeating string literals, because a typo'd literal in any of those three places fails
 * SILENTLY: the nav just doesn't appear, or the accent just doesn't change.
 */
object WorkoutRoutes {
    const val HOME = "workout"                 // the landing — "My routines" (§3.7.4)
    const val HISTORY = "workout_history"       // past sessions (§3.7.6)
    const val LIBRARY = "workout_library"       // browse/manage exercises (§3.7.3 BROWSE mode)
    const val SETTINGS = "workout_settings"     // Beast Mode's own settings (§3.8.2)
    const val STRETCHES = "workout_stretches"   // fourth pager page: guided stretching (appended, see NAV)
    const val STRETCH_ROUTINE_EDIT = "stretch_routine_edit?routineId={routineId}"
    const val STRETCH_EDIT = "stretch_edit?stretchId={stretchId}"
    const val STRETCH_RUN = "stretch_run"        // runner + completion screen (full screen, no nav)
    const val SESSION = "workout_session/{sessionId}"
    const val DETAIL = "workout_detail/{sessionId}"
    const val ROUTINE_EDIT = "routine_edit?routineId={routineId}"
    const val STRETCH_AI = "stretch_ai_builder"
    const val STRETCH_AI_EDIT = "stretch_ai_edit/{routineId}"          // Edit a stretch routine with AI (diff preview)
    const val STRETCH_AI_ONE = "stretch_ai_one?stretchId={stretchId}"  // Improve a library stretch, or generate one
    const val AI_ROUTINE_EDIT = "ai_routine_edit?routineId={routineId}"  // instruction -> AI -> diff preview -> apply
    const val LIBRARY_AUDIT = "library_audit"      // Beast Settings > Library audit (AI duplicates + property fixes)
    const val AI_ROUTINE = "ai_routine_builder"  // paste a routine, AI builds a preview (AI_ROUTINE_BUILDER_PLAN.md)
    const val PICK_EXERCISE = "add_exercise"
    const val NEW_EXERCISE = "new_exercise"
    const val EDIT_EXERCISE = "edit_exercise/{exerciseId}"
    // Items 1/2 — `ids` optional: absent means "review everything that needs details"
    // (item 2's "Fix them"); present (comma-joined) scopes the first pass to a Hevy import's own
    // new exercises (item 1).
    const val EXERCISE_REVIEW = "exercise_review?ids={ids}"

    /** The four that show Beast Mode's pill nav. ORDER IS LOAD-BEARING: [0] is the leftmost
     *  item and the one the exit hold is attached to (§3.6.8). New tabs are APPENDED only. */
    val NAV: List<String> = listOf(HOME, HISTORY, LIBRARY, STRETCHES)

    /** Every route inside the mode — the gate for the Beast Mode accent (§3.8.3). */
    val ALL: Set<String> = setOf(
        HOME, HISTORY, LIBRARY, SETTINGS, SESSION, DETAIL, ROUTINE_EDIT, AI_ROUTINE, AI_ROUTINE_EDIT, STRETCH_AI,
        PICK_EXERCISE, NEW_EXERCISE, EDIT_EXERCISE, EXERCISE_REVIEW,
        STRETCHES, STRETCH_ROUTINE_EDIT, STRETCH_EDIT, STRETCH_RUN, LIBRARY_AUDIT
    )

    fun session(sessionId: String) = "workout_session/$sessionId"
    fun detail(sessionId: String) = "workout_detail/$sessionId"
    fun routineEdit(routineId: String?) =
        if (routineId != null) "routine_edit?routineId=$routineId" else "routine_edit"
    fun aiRoutineEdit(routineId: String) = "ai_routine_edit?routineId=$routineId"
    fun editExercise(exerciseId: String) = "edit_exercise/$exerciseId"
    fun stretchRoutineEdit(routineId: String?) =
        if (routineId != null) "stretch_routine_edit?routineId=$routineId" else "stretch_routine_edit"
    fun stretchAiEdit(routineId: String) = "stretch_ai_edit/$routineId"
    fun stretchAiOne(stretchId: String?) =
        if (stretchId != null) "stretch_ai_one?stretchId=$stretchId" else "stretch_ai_one"
    fun stretchEdit(stretchId: String?) =
        if (stretchId != null) "stretch_edit?stretchId=$stretchId" else "stretch_edit"
    /** [ids] null/empty -> the whole queue; otherwise a specific scoped first pass (item 1). */
    fun exerciseReview(ids: List<String>? = null): String =
        if (ids.isNullOrEmpty()) "exercise_review" else "exercise_review?ids=${ids.joinToString(",")}"
}
