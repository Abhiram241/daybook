package com.daybook.app.data.ai.routine

import com.daybook.app.data.ai.AiChatMessage
import com.daybook.app.data.ai.AiChatRole
import com.daybook.app.data.ai.AiProvider
import com.daybook.app.data.ai.AiResult
import com.daybook.app.data.model.Stretch
import com.daybook.app.stretch.StretchLimits
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

/** Pure logic for the stretch AI create/edit/improve flows: prompts, JSON out, diff, single stretch. */

/** Form values of the "Describe your goal" builder. */
data class StretchGoalRequest(
    val goal: String,
    val minutes: Int,
    val focus: List<String> = emptyList(),
    val intensity: String = "Medium",
    val hold: String = "",
    val notes: String = "",
    /** Optional: the user's own exercises, free text ("bird dog, plank, ..."). */
    val exercises: String = "",
    /** 0 = let the AI decide from the text; 1..7 = exactly that many routines. */
    val routineCount: Int = 0
) {
    val valid: Boolean get() = goal.isNotBlank() || focus.isNotEmpty() || notes.isNotBlank() || exercises.isNotBlank()

    /** The user turn sent to the model. */
    fun compose(): String = buildString {
        if (goal.isNotBlank()) appendLine("Goal: ${goal.trim().take(1000)}")
        if (exercises.isNotBlank()) appendLine("My exercises: ${exercises.trim().take(800)}")
        if (routineCount > 0) appendLine("Number of routines wanted: $routineCount")
        appendLine("Time per routine: about $minutes minutes (if the goal text states its own time, count or weekly schedule, follow the goal text)")
        if (focus.isNotEmpty()) appendLine("Focus areas: ${focus.joinToString(", ")}")
        if (hold.isNotBlank()) appendLine("Preferred hold time: $hold")
        if (notes.isNotBlank()) appendLine("Notes: ${notes.trim().take(600)}")
        append("Intensity: $intensity")
    }

    companion object {
        val GOALS = listOf("Desk neck and back relief", "Post-run legs", "Full-body wind-down", "Yoga flow", "Pre-workout warm-up")
        val FOCUS = listOf("Neck", "Shoulders", "Back", "Hips", "Hamstrings", "Calves")
        val INTENSITY = listOf("Gentle", "Medium", "Deep")
        val HOLDS = listOf("Short (about 20 s)", "Standard (about 30 s)", "Long (about 45 s)", "Extra long (about 60 s)")
        const val MINUTES_MIN = 2
        const val MINUTES_MAX = 60
        const val MINUTES_STEP = 1
    }
}

object StretchAiPrompts {
    private const val NAMES_MAX = 200

    private fun names(existing: List<String>): String = buildString {
        appendLine("Stretches already in the app (reuse these exact names when they fit):")
        existing.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(NAMES_MAX).forEach { appendLine(it) }
    }

    private const val MULTI_SHAPE = """{"type":"routines","routines":[{"name":"Day A: Core","prepSeconds":5,"items":[{"name":"Plank","durationSeconds":45}]},{"name":"Day B: Mobility","prepSeconds":5,"items":[{"name":"Cat-Cow","durationSeconds":40}]}]}"""

    private const val SHAPE = """{"type":"routine","name":"...","prepSeconds":5,"items":[{"name":"Hamstring stretch","durationSeconds":30,"repeats":"2 times","notes":"short form cue","prepSeconds":5}]}"""

    fun system(mode: StretchAiMode, existing: List<String>, allowQuestions: Boolean): String = when (mode) {
        StretchAiMode.PASTE -> StretchPromptBuilder.systemPrompt(existing, allowQuestions)
        StretchAiMode.GENERATE -> generate(existing, allowQuestions)
        StretchAiMode.EDIT -> edit(existing)
    }

    private fun generate(existing: List<String>, allowQuestions: Boolean) = buildString {
        appendLine("You design a stretching routine for a stretch-timer app from a goal.")
        appendLine("Reply with exactly ONE JSON object and nothing else: no prose, no markdown, no code fence.")
        appendLine("Shape: $SHAPE")
        appendLine()
        appendLine("Rules:")
        appendLine("- Each item is ONE timed hold. durationSeconds is the hold time, 1 to ${StretchLimits.MAX_DURATION_SECONDS}.")
        appendLine("- Fit the requested total time: sum of (hold + prep) over items should be close to it. Gentle = longer calm holds, Deep = longer holds, Moderate = 30 to 45 s.")
        appendLine("- One-sided stretches become two items (left, then right), named e.g. \"Hamstring stretch (left)\".")
        appendLine("- Order from easy to deep, finish with a calming stretch. Cover the focus areas first.")
        appendLine("- notes is ONE short cue sentence (max 120 characters) for form or breathing.")
        appendLine("- repeats is a short label only (e.g. \"2 times\"); omit when unsure.")
        appendLine("- prepSeconds on the routine is the wait before each stretch (default 5).")
        appendLine("- Use a clear standard stretch name; prefer the exact names listed below when they fit.")
        appendLine("- If the user lists their own exercises, build from THOSE exercises (keep their names). Add others only when needed to reach the time, and never drop a listed one.")
        appendLine("- The user may describe a weekly plan (days available, sessions per week, minutes per session, number of routines wanted). Work out how many DIFFERENT routines are needed so that repeating them fills the sessions, then reply with MANY routines: $MULTI_SHAPE")
        appendLine("- For many routines: each routine fits the time per session, has a distinct name that says its focus, and together they cover every listed exercise and goal. Do not exceed ${StretchAiLimits.MAX_ROUTINES} routines. When only one routine is wanted, use the single-routine shape above.")
        appendLine("- Put the weekly schedule hint (e.g. which day to do which routine) in the routine name only if short; never add extra keys.")
        if (allowQuestions) appendLine("- Ask questions only when impossible to build a safe routine without the answer: {\"type\":\"question\",\"questions\":[\"...\"]}. Prefer defaults.")
        else appendLine("- Do NOT ask questions. Use your best assumptions.")
        appendLine()
        append(names(existing))
    }

    private fun edit(existing: List<String>) = buildString {
        appendLine("You modify an existing stretching routine for a stretch-timer app.")
        appendLine("The user message holds the CURRENT routine as JSON and an instruction. Apply the instruction and return the COMPLETE new routine.")
        appendLine("Reply with exactly ONE JSON object and nothing else: no prose, no markdown, no code fence.")
        appendLine("Shape: $SHAPE")
        appendLine()
        appendLine("Rules:")
        appendLine("- Return every stretch that remains, in order, not just the changes.")
        appendLine("- Keep the exact name of stretches you do not change, so they stay linked to the app's library.")
        appendLine("- Change only what the instruction asks for. Do not rename the routine unless asked.")
        appendLine("- durationSeconds is the hold in seconds, 1 to ${StretchLimits.MAX_DURATION_SECONDS}. Time targets are the sum of holds plus prep.")
        appendLine("- notes is one short cue (max 120 characters). Keep existing cues unless asked to improve them.")
        appendLine("- A follow-up message refines your last result; answer again with the complete routine.")
        appendLine("- Do NOT ask questions.")
        appendLine()
        append(names(existing))
    }

    fun singleSystem(existing: List<String>, improving: Boolean) = buildString {
        appendLine(
            if (improving) "You improve one stretch for a stretch-timer app: a better short form cue and a sensible hold time."
            else "You describe one stretch for a stretch-timer app: a clear name, hold time and a short form cue."
        )
        appendLine("Reply with exactly ONE JSON object and nothing else: no prose, no markdown, no code fence.")
        appendLine("""Shape: {"type":"stretch","name":"Hamstring stretch","durationSeconds":30,"repeats":"2 times","notes":"short form cue"}""")
        appendLine("- durationSeconds is one hold in seconds, 1 to ${StretchLimits.MAX_DURATION_SECONDS}. repeats is an optional short label.")
        appendLine("- notes is ONE short cue sentence, max 120 characters, about form or breathing.")
        if (improving) appendLine("- Keep the stretch's name unless it is clearly wrong.")
        appendLine("- Existing library names, to avoid duplicates:")
        existing.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(NAMES_MAX).forEach { appendLine(it) }
    }

    fun singleUser(name: String, current: Stretch?, instruction: String?) = buildString {
        if (current != null) {
            appendLine("Current stretch:")
            appendLine(StretchAiJson.stretch(current.name, current.durationSeconds, current.repeats, current.notes).toString())
            if (!instruction.isNullOrBlank()) appendLine("Instruction: ${instruction.trim().take(300)}")
        } else {
            append("Stretch to create: ${name.trim().take(StretchLimits.NAME_MAX)}")
        }
    }
}

object StretchAiJson {
    fun stretch(name: String, seconds: Int, repeats: String?, notes: String?): JsonObject = buildJsonObject {
        put("name", name); put("durationSeconds", seconds)
        repeats?.let { put("repeats", it) }; notes?.let { put("notes", it) }
    }

    /** The current routine in the same shape the model must return. Sent only in "Edit with AI". */
    fun routine(name: String, prepSeconds: Int, items: List<ValidStretch>): String = buildJsonObject {
        put("type", "routine"); put("name", name); put("prepSeconds", prepSeconds)
        put("items", buildJsonArray {
            items.forEach { v ->
                add(buildJsonObject {
                    put("name", v.name); put("durationSeconds", v.durationSeconds)
                    v.repeats?.let { put("repeats", it) }; v.notes?.let { put("notes", it) }
                    v.prepOverrideSeconds?.let { put("prepSeconds", it) }
                })
            }
        })
    }.toString()

    fun editRequest(routineJson: String, instruction: String) =
        "CURRENT ROUTINE:\n$routineJson\n\nINSTRUCTION: ${instruction.trim().take(500)}"
}

/** One side of a routine for diffing. */
data class StretchSnapshot(val name: String, val prepSeconds: Int, val items: List<ValidStretch>)

sealed interface StretchChange {
    data class Added(val item: ValidStretch) : StretchChange
    data class Removed(val item: ValidStretch) : StretchChange
    data class Changed(val name: String, val details: List<String>) : StretchChange
    data class Reordered(val note: String = "Order changed") : StretchChange
    data class RoutineField(val label: String, val from: String, val to: String) : StretchChange
}

object StretchDiff {
    fun compute(before: StretchSnapshot, after: StretchSnapshot): List<StretchChange> {
        val out = ArrayList<StretchChange>()
        if (before.name.trim() != after.name.trim()) out += StretchChange.RoutineField("Name", before.name, after.name)
        if (before.prepSeconds != after.prepSeconds) out += StretchChange.RoutineField("Prep", "${before.prepSeconds} s", "${after.prepSeconds} s")
        val pool = HashMap<String, ArrayDeque<Pair<Int, ValidStretch>>>()
        before.items.forEachIndexed { i, v -> pool.getOrPut(StretchAiResolver.matchKey(v.name)) { ArrayDeque() }.addLast(i to v) }
        val matchedOrder = ArrayList<Int>()
        val changes = ArrayList<StretchChange>()
        after.items.forEach { a ->
            val hit = pool[StretchAiResolver.matchKey(a.name)]?.removeFirstOrNull()
            if (hit == null) { changes += StretchChange.Added(a); return@forEach }
            matchedOrder += hit.first
            val b = hit.second
            val d = ArrayList<String>()
            if (b.durationSeconds != a.durationSeconds) d += "hold ${b.durationSeconds} s to ${a.durationSeconds} s"
            if ((b.notes ?: "") != (a.notes ?: "")) d += if (b.notes == null) "cue added" else if (a.notes == null) "cue removed" else "cue reworded"
            if ((b.repeats ?: "") != (a.repeats ?: "")) d += "repeats label changed"
            if (b.prepOverrideSeconds != a.prepOverrideSeconds) d += "prep ${b.prepOverrideSeconds ?: before.prepSeconds} s to ${a.prepOverrideSeconds ?: after.prepSeconds} s"
            if (d.isNotEmpty()) changes += StretchChange.Changed(a.name, d)
        }
        pool.values.flatten().sortedBy { it.first }.forEach { out += StretchChange.Removed(it.second) }
        out += changes
        if (matchedOrder.zipWithNext().any { (x, y) -> y < x }) out += StretchChange.Reordered()
        return out
    }

    fun summary(changes: List<StretchChange>): String {
        if (changes.isEmpty()) return "No changes"
        val a = changes.count { it is StretchChange.Added }
        val r = changes.count { it is StretchChange.Removed }
        val c = changes.count { it is StretchChange.Changed || it is StretchChange.RoutineField || it is StretchChange.Reordered }
        return listOfNotNull(
            a.takeIf { it > 0 }?.let { "$it added" }, r.takeIf { it > 0 }?.let { "$it removed" }, c.takeIf { it > 0 }?.let { "$it changed" }
        ).joinToString(", ")
    }

    /** Preview items back to plain values (library hold already merged in by the preview). */
    fun snapshot(p: StretchPreview) = StretchSnapshot(p.name, p.prepSeconds, p.items.map { it.stretch })
}

/** Single-stretch reply: {"type":"stretch",...} (a bare object with a name also accepted). */
object StretchSingleParser {
    sealed interface Result { data class Ok(val stretch: ValidStretch) : Result; data class Bad(val errors: List<String>) : Result }

    fun parse(raw: String): Result {
        val o = AiJsonExtractor.extractObject(raw) ?: return Result.Bad(listOf("Reply was not a JSON object."))
        val name = o.str("name")?.trim()?.take(StretchLimits.NAME_MAX).orEmpty()
        if (name.isEmpty()) return Result.Bad(listOf("\"name\" is required."))
        val secs = o.num("durationSeconds") ?: o.num("seconds") ?: o.num("duration")
            ?: return Result.Bad(listOf("\"durationSeconds\" is required (a number of seconds)."))
        return Result.Ok(
            ValidStretch(
                name = name,
                durationSeconds = StretchLimits.clampDuration(secs.toInt()),
                repeats = o.str("repeats")?.trim()?.take(StretchLimits.REPEATS_MAX)?.takeIf { it.isNotEmpty() },
                notes = (o.str("notes") ?: o.str("cue"))?.trim()?.take(StretchLimits.NOTES_MAX)?.takeIf { it.isNotEmpty() }
            )
        )
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(key: String): Double? =
        (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() }
}

/** One-shot call with up to [maxRetries] repair retries that echo the validation errors back. */
object StretchAiOneShot {
    sealed interface Outcome { data class Ok(val stretch: ValidStretch) : Outcome; data class Failed(val message: String) : Outcome }

    suspend fun run(
        provider: AiProvider, apiKey: String, model: String, system: String, user: String,
        maxRetries: Int = 1
    ): Outcome {
        val messages = arrayListOf(AiChatMessage(AiChatRole.SYSTEM, system), AiChatMessage(AiChatRole.USER, user))
        for (attempt in 0..maxRetries) {
            val raw = when (val r = provider.chat(apiKey, model, messages)) {
                is AiResult.Failure -> return Outcome.Failed(r.message)
                is AiResult.Success -> r.text
            }
            when (val p = StretchSingleParser.parse(raw)) {
                is StretchSingleParser.Result.Ok -> return Outcome.Ok(p.stretch)
                is StretchSingleParser.Result.Bad -> {
                    messages += AiChatMessage(AiChatRole.ASSISTANT, raw.ifBlank { "(empty)" })
                    messages += AiChatMessage(AiChatRole.USER, StretchPromptBuilder.retryMessage(p.errors))
                }
            }
        }
        return Outcome.Failed("The AI reply could not be understood. Try again.")
    }
}
