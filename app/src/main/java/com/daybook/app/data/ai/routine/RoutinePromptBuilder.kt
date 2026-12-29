package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.normaliseForSearch

/** Plan §3 — system prompt, bounded catalog list, retry text. Pure. */
object RoutinePromptBuilder {

    /** Ranks catalog names by token overlap with the pasted text, then fills alphabetically, bounded. */
    fun selectCatalogNames(allNames: List<String>, pastedText: String): List<String> {
        val distinct = allNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val textTokens = normaliseForSearch(pastedText).split(' ').filter { it.length > 2 }.toSet()
        val scored = distinct.map { n ->
            val overlap = normaliseForSearch(n).split(' ').count { it in textTokens }
            n to overlap
        }
        val ordered = scored.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
        val out = ArrayList<String>()
        var chars = 0
        for ((n, _) in ordered) {
            if (out.size >= RoutineLimits.CATALOG_NAMES_MAX) break
            if (chars + n.length + 1 > RoutineLimits.CATALOG_CHARS_MAX) break
            out += n
            chars += n.length + 1
        }
        return out
    }

    fun systemPrompt(catalogNames: List<String>, unit: WeightUnit, allowQuestions: Boolean): String = buildString {
        appendLine("You convert a pasted workout or stretching routine into JSON for a workout-tracking app.")
        appendLine("Reply with exactly ONE JSON object and nothing else: no prose, no markdown, no code fence.")
        appendLine()
        appendLine("Reply shape A, only if you truly need information to build a valid routine:")
        appendLine("""{"type":"question","questions":["..."]}   (1 to 4 short questions)""")
        appendLine()
        appendLine("Reply shape B, the routine:")
        appendLine(
            """{"type":"routine","name":"...","notes":"optional","exercises":[{"name":"...","muscle":"...","equipment":"...","trackingMode":"...","sets":3,"reps":10,"weight":20,"weightUnit":"kg","durationSeconds":30,"distanceMeters":0,"restSeconds":60,"notes":"optional","howTo":"..."}]}"""
        )
        appendLine()
        appendLine("Rules:")
        appendLine("- muscle must be one of: ${MuscleGroup.entries.joinToString { it.name }}.")
        appendLine("- equipment must be one of: ${Equipment.entries.joinToString { it.name }} (NONE means bodyweight).")
        appendLine("- trackingMode must be one of: ${TRACKING_MODES.joinToString()}. Use WEIGHT_REPS for loaded lifts, REPS_ONLY for bodyweight reps, DURATION for stretches, holds and planks (give sets and durationSeconds, no reps), DISTANCE_DURATION for runs, rows or carries.")
        appendLine("- Stretches are exercises too: muscle is the stretched muscle, trackingMode DURATION, durationSeconds is the hold per set (5 to 3600).")
        appendLine("- sets 1 to 20, reps 1 to 100, restSeconds 0 to 600. Omit a field you do not know instead of guessing wildly.")
        appendLine("- weight is a number in the unit given by weightUnit (\"kg\" or \"lb\"). If the text does not say, the unit is ${if (unit == WeightUnit.LB) "lb" else "kg"}.")
        appendLine("- howTo is one or two short form cues; include it for every exercise that is not in the list below.")
        appendLine("- Prefer the exact names from the list below when a movement matches. Otherwise use a clear standard exercise name.")
        appendLine("- Keep the order of the pasted routine. Do not invent exercises that are not in the text.")
        if (allowQuestions) {
            appendLine("- Ask questions only when a valid routine is impossible without the answer. Prefer sensible defaults.")
        } else {
            appendLine("- Do NOT ask questions. Use your best assumptions and reply with shape B.")
        }
        appendLine()
        appendLine("Exercises already in the app (one per line):")
        catalogNames.forEach { appendLine(it) }
    }

    fun retryMessage(errors: List<String>): String =
        "Your reply was invalid:\n" + errors.take(8).joinToString("\n") { "- $it" } +
            "\nReply again with only the JSON object."

    fun truncatePaste(text: String): String = text.trim().take(RoutineLimits.PASTE_MAX)
    fun truncateAnswer(text: String): String = text.trim().take(RoutineLimits.ANSWER_MAX)
}
