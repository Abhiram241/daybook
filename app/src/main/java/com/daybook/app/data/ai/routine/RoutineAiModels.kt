package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.MuscleGroup

/** AI_ROUTINE_BUILDER_PLAN.md §5 — every numeric bound in one place. */
object RoutineLimits {
    const val MAX_EXERCISES = 40
    const val SETS_MIN = 1
    const val SETS_MAX = 20
    const val SETS_DEFAULT = 3
    const val REPS_MIN = 1
    const val REPS_MAX = 100
    const val REPS_DEFAULT = 10
    const val REST_MIN = 0
    const val REST_MAX = 600
    const val DURATION_MIN = 5
    const val DURATION_MAX = 3600
    const val DURATION_DEFAULT = 30
    const val DISTANCE_MAX = 100_000f
    const val WEIGHT_MAX_KG = 1000f
    const val NAME_MAX = 80
    const val ROUTINE_NAME_MAX = 60
    const val NOTES_MAX = 300
    const val HOWTO_MAX = 400
    const val PASTE_MAX = 8000
    const val ANSWER_MAX = 1000
    const val CATALOG_NAMES_MAX = 450
    const val CATALOG_CHARS_MAX = 9000
    const val MAX_RETRIES = 2
    const val MAX_QUESTION_ROUNDS = 3
    const val DEFAULT_ROUTINE_NAME = "AI routine"
}

val TRACKING_MODES: List<String> = listOf("WEIGHT_REPS", "REPS_ONLY", "DURATION", "DISTANCE_DURATION")

/** One exercise from the model after parsing + clamping. Enum/mode fields stay null when the
 *  model left them out (the resolver infers them only for exercises that end up new). */
data class ValidExercise(
    val name: String,
    val muscle: MuscleGroup? = null,
    val equipment: Equipment? = null,
    val trackingMode: String? = null,
    val sets: Int = RoutineLimits.SETS_DEFAULT,
    val reps: Int? = null,
    val weightKg: Float? = null,
    val durationSeconds: Int? = null,
    val distanceMeters: Float? = null,
    val restSeconds: Int? = null,
    val notes: String? = null,
    val howTo: String? = null
)

data class ValidRoutine(val name: String, val notes: String?, val exercises: List<ValidExercise>)

sealed interface ParsedReply {
    data class Question(val questions: List<String>) : ParsedReply
    data class Routine(val routine: ValidRoutine, val warnings: List<String>) : ParsedReply
    /** Fatal problems; fed back to the model as a retry. */
    data class Invalid(val errors: List<String>) : ParsedReply
}
