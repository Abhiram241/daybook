package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.kgToLb

/** Structured "describe what you want" input for creating a routine with AI. */
data class RoutineBrief(
    val goal: String = "",
    val level: String = "",
    val equipment: Set<String> = emptySet(),
    val minutes: Int? = null,
    val daysPerWeek: Int? = null,
    val focus: String = "",
    val focusMuscles: Set<String> = emptySet(),
    val freeText: String = ""
) {
    val isMeaningful: Boolean get() = goal.isNotBlank() || focus.isNotBlank() || focusMuscles.isNotEmpty() || freeText.isNotBlank()

    /** The first user message. Plain text; the system prompt explains how to read it. */
    fun toUserMessage(): String = buildString {
        appendLine("Create a workout routine for me.")
        if (goal.isNotBlank()) appendLine("Goal: $goal")
        if (focus.isNotBlank()) appendLine("Focus: $focus")
        if (focusMuscles.isNotEmpty()) appendLine("Focus muscles: ${focusMuscles.sorted().joinToString()}")
        if (level.isNotBlank()) appendLine("Experience level: $level")
        appendLine("Equipment available: " + if (equipment.isEmpty()) "any / not specified" else equipment.sorted().joinToString())
        minutes?.let { appendLine("Session length: about $it minutes") }
        daysPerWeek?.let { appendLine("Training days per week: $it (this is ONE session of that plan)") }
        if (freeText.isNotBlank()) appendLine("Extra notes: ${freeText.trim()}")
    }.trim().take(RoutineLimits.PASTE_MAX)

    companion object {
        val GOALS = listOf("Strength", "Hypertrophy", "Fat loss", "Endurance", "Mobility")
        val MUSCLES = listOf("Chest", "Back", "Shoulders", "Arms", "Core", "Glutes", "Quads", "Hamstrings", "Calves")
        val LEVELS = listOf("Beginner", "Intermediate", "Advanced")
        val EQUIPMENT = listOf("Bodyweight", "Dumbbells", "Barbell", "Kettlebell", "Machines", "Cables", "Bands", "Pull-up bar")
        val MINUTES_RANGE = 15..120
        const val MINUTES_STEP = 5
        val DAYS_RANGE = 1..7
    }
}

/** Quick instructions offered for "Edit with AI". */
object RoutineQuickEdits {
    val ALL = listOf(
        "Make it 30 minutes",
        "Add more core",
        "Swap barbell for dumbbell",
        "Progressive overload +5%",
        "Make it easier",
        "Make it harder",
        "Remove isolation exercises",
        "Add a warm-up"
    )
}

/** Prompts for the create / edit / swap flows. Pure. */
object RoutineAiPrompts {

    private fun shapeB(): String =
        """{"type":"routine","name":"...","notes":"optional","exercises":[{"name":"...","muscle":"...","equipment":"...","trackingMode":"...","sets":3,"reps":10,"weight":20,"weightUnit":"kg","durationSeconds":30,"distanceMeters":0,"restSeconds":60,"notes":"optional","howTo":"..."}]}"""

    private fun enumRules(unit: WeightUnit) = buildString {
        appendLine("- muscle must be one of: ${MuscleGroup.entries.joinToString { it.name }}.")
        appendLine("- equipment must be one of: ${Equipment.entries.joinToString { it.name }} (NONE means bodyweight).")
        appendLine("- trackingMode must be one of: ${TRACKING_MODES.joinToString()}. WEIGHT_REPS for loaded lifts, REPS_ONLY for bodyweight reps, DURATION for holds/planks/stretches (sets + durationSeconds, no reps), DISTANCE_DURATION for runs or carries.")
        appendLine("- sets 1 to 20, reps 1 to 100, restSeconds 0 to 600. weight is a number in weightUnit (\"kg\" or \"lb\"); default unit is ${if (unit == WeightUnit.LB) "lb" else "kg"}.")
        appendLine("- howTo is one or two short form cues; include it for every exercise that is not in the list below.")
    }

    private fun catalogBlock(names: List<String>) = buildString {
        appendLine()
        appendLine("Exercises already in the app (one per line):")
        names.forEach { appendLine(it) }
    }

    fun generateSystem(catalogNames: List<String>, unit: WeightUnit): String = buildString {
        appendLine("You are a strength and fitness coach building ONE workout routine for a workout-tracking app.")
        appendLine("Reply with exactly ONE JSON object and nothing else: no prose, no markdown, no code fence.")
        appendLine("Shape: ${shapeB()}")
        appendLine()
        appendLine("Rules:")
        append(enumRules(unit))
        appendLine("- Only use equipment the user listed. If none is listed, assume a typical gym.")
        appendLine("- Fit the session length: roughly (sets x (40 seconds + restSeconds)) summed over all exercises should match it. Typical: 4 to 8 exercises for 45 minutes.")
        appendLine("- Order: big compound lifts first, isolation after, core or finisher last. Match the goal and level (beginner: simpler lifts, 2 to 3 sets; advanced: more volume).")
        appendLine("- Prefer the exact names from the list below. Otherwise use a clear standard exercise name.")
        appendLine("- Give a realistic starting weight only if the user mentioned loads; otherwise omit weight.")
        appendLine("- Do NOT ask questions. Make sensible assumptions. Give the routine a short, specific name.")
        append(catalogBlock(catalogNames))
    }

    fun editSystem(catalogNames: List<String>, unit: WeightUnit): String = buildString {
        appendLine("You modify an existing workout routine for a workout-tracking app according to the user's instruction.")
        appendLine("The current routine is given as JSON. Reply with exactly ONE JSON object and nothing else: the FULL updated routine.")
        appendLine("Shape: ${shapeB()}")
        appendLine()
        appendLine("Rules:")
        append(enumRules(unit))
        appendLine("- Keep every exercise, name, order and number that the instruction does not require changing. Copy their names EXACTLY.")
        appendLine("- Make the smallest change that satisfies the instruction. Never return an empty exercise list.")
        appendLine("- 'make it N minutes': estimate time as the sum of sets x (40 seconds + restSeconds); cut or trim sets and exercises (least important first) or add to reach N.")
        appendLine("- A percentage change to load applies to weight only, rounded to a sensible plate step; keep the unit of the input.")
        appendLine("- Swapping equipment (e.g. barbell to dumbbell): replace only the affected exercises with the equivalent movement using the new equipment.")
        appendLine("- Prefer exact names from the list below for new exercises. Otherwise use a clear standard name.")
        appendLine("- Do NOT ask questions. Use your best assumption.")
        append(catalogBlock(catalogNames))
    }

    fun editUser(current: RoutinePreview, instruction: String, unit: WeightUnit): String =
        "Current routine:\n" + routineToJson(current, unit) + "\n\nInstruction: " + instruction.trim().take(RoutineLimits.ANSWER_MAX)

    fun swapSystem(catalogNames: List<String>): String = buildString {
        appendLine("You suggest alternative exercises for a workout-tracking app.")
        appendLine("Reply with exactly ONE JSON object and nothing else: {\"type\":\"alternatives\",\"alternatives\":[{\"name\":\"...\",\"reason\":\"short reason\"}]}")
        appendLine("Rules:")
        appendLine("- Give 4 to 6 alternatives that train the SAME primary muscle with a similar movement pattern.")
        appendLine("- Do not repeat the exercise being replaced, nor any exercise already in the routine.")
        appendLine("- Prefer exact names from the list below; mix in different equipment options.")
        append(catalogBlock(catalogNames))
    }

    fun swapUser(exerciseName: String, muscle: String, equipment: String, inRoutine: List<String>, note: String): String = buildString {
        appendLine("Replace this exercise: $exerciseName")
        if (muscle.isNotBlank()) appendLine("Primary muscle: $muscle")
        if (equipment.isNotBlank()) appendLine("Current equipment: $equipment")
        appendLine("Already in the routine: " + inRoutine.joinToString())
        if (note.isNotBlank()) appendLine("Preference: ${note.trim().take(200)}")
    }

    fun retryMessage(errors: List<String>): String = RoutinePromptBuilder.retryMessage(errors)

    /** The routine as the model sees it. Weights are in the user's unit. */
    fun routineToJson(p: RoutinePreview, unit: WeightUnit): String {
        val u = if (unit == WeightUnit.LB) "lb" else "kg"
        val sb = StringBuilder()
        sb.append("{\"type\":\"routine\",\"name\":").append(q(p.name))
        p.notes?.let { sb.append(",\"notes\":").append(q(it)) }
        sb.append(",\"exercises\":[")
        p.items.forEachIndexed { i, it ->
            if (i > 0) sb.append(',')
            sb.append("{\"name\":").append(q(it.name)).append(",\"trackingMode\":").append(q(it.trackingMode))
            sb.append(",\"sets\":").append(it.sets)
            it.reps?.let { r -> sb.append(",\"reps\":").append(r) }
            it.weightKg?.let { w ->
                val v = if (unit == WeightUnit.LB) kgToLb(w) else w
                sb.append(",\"weight\":").append(num(v)).append(",\"weightUnit\":\"").append(u).append('"')
            }
            it.durationSeconds?.let { d -> sb.append(",\"durationSeconds\":").append(d) }
            it.distanceMeters?.takeIf { d -> d > 0f }?.let { d -> sb.append(",\"distanceMeters\":").append(num(d)) }
            it.restSeconds?.let { r -> sb.append(",\"restSeconds\":").append(r) }
            it.notes?.let { n -> sb.append(",\"notes\":").append(q(n)) }
            sb.append('}')
        }
        sb.append("]}")
        return sb.toString()
    }

    private fun num(f: Float): String = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(java.util.Locale.US, f)

    private fun q(s: String): String {
        val b = StringBuilder("\"")
        for (c in s) when (c) {
            '"' -> b.append("\\\""); '\\' -> b.append("\\\\"); '\n' -> b.append("\\n"); '\r' -> {}
            '\t' -> b.append(' ')
            else -> b.append(c)
        }
        return b.append('"').toString()
    }
}
