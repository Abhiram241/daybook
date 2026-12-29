package com.daybook.app.data.ai.routine

import com.daybook.app.data.model.Stretch
import com.daybook.app.data.workout.normaliseForSearch
import com.daybook.app.stretch.StretchLimits
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull

/** Stretch flavour of the AI routine builder. Pure logic: parse, validate, match. No Android, no DB. */
object StretchAiLimits {
    const val DURATION_DEFAULT = 30
    const val ROUTINE_NAME_DEFAULT = "AI stretch routine"
    const val MAX_ITEMS = StretchLimits.MAX_ITEMS_PER_ROUTINE
    /** Most routines one AI reply may create (a week). */
    const val MAX_ROUTINES = 7
}

/** One stretch from the model after parsing and clamping. */
data class ValidStretch(
    val name: String,
    val durationSeconds: Int = StretchAiLimits.DURATION_DEFAULT,
    val repeats: String? = null,
    val notes: String? = null,
    val prepOverrideSeconds: Int? = null
)

data class ValidStretchRoutine(val name: String, val prepSeconds: Int, val items: List<ValidStretch>)

sealed interface StretchParsedReply {
    data class Question(val questions: List<String>) : StretchParsedReply
    data class Routine(val routine: ValidStretchRoutine, val warnings: List<String>) : StretchParsedReply
    /** Several routines in one reply (weekly plan). Each keeps its own warnings. */
    data class Routines(val routines: List<Routine>) : StretchParsedReply
    data class Invalid(val errors: List<String>) : StretchParsedReply
}

object StretchAiValidator {

    fun parse(raw: String): StretchParsedReply {
        val obj = AiJsonExtractor.extractObject(raw)
            ?: return StretchParsedReply.Invalid(listOf("Reply was not a JSON object."))
        val type = obj.str("type")?.lowercase()
        val items = obj["items"] as? JsonArray ?: obj["stretches"] as? JsonArray
        val many = obj["routines"] as? JsonArray
        if (many != null && (type == "routines" || type == null || type == "routine")) {
            val list = many.mapNotNull { el ->
                (el as? JsonObject)?.let { o -> parseRoutine(o, o["items"] as? JsonArray ?: o["stretches"] as? JsonArray) as? StretchParsedReply.Routine }
            }.take(StretchAiLimits.MAX_ROUTINES)
            return if (list.isEmpty()) StretchParsedReply.Invalid(listOf("\"routines\" held no usable routine (each needs an \"items\" array)."))
            else if (list.size == 1) list.first() else StretchParsedReply.Routines(list)
        }
        return when {
            type == "question" || (type == null && items == null && obj["questions"] is JsonArray) -> parseQuestions(obj)
            type == "routine" || items != null -> parseRoutine(obj, items)
            else -> StretchParsedReply.Invalid(listOf("\"type\" must be \"question\" or \"routine\"."))
        }
    }

    private fun parseQuestions(obj: JsonObject): StretchParsedReply {
        val qs = (obj["questions"] as? JsonArray).orEmpty()
            .mapNotNull { (it as? JsonPrimitive)?.contentOrNull?.trim() }
            .filter { it.isNotEmpty() }
            .map { it.take(300) }
            .take(4)
        return if (qs.isEmpty()) StretchParsedReply.Invalid(listOf("\"questions\" must hold at least one question."))
        else StretchParsedReply.Question(qs)
    }

    private fun parseRoutine(obj: JsonObject, items: JsonArray?): StretchParsedReply {
        if (items == null) return StretchParsedReply.Invalid(listOf("\"items\" must be an array of stretches."))
        val warnings = ArrayList<String>()
        val out = ArrayList<ValidStretch>()
        items.forEachIndexed { i, el ->
            val o = el as? JsonObject
            if (o == null) { warnings += "Item ${i + 1} was not an object and was skipped."; return@forEachIndexed }
            val name = o.str("name")?.trim()?.take(StretchLimits.NAME_MAX).orEmpty()
            if (name.isEmpty()) { warnings += "Item ${i + 1} had no name and was skipped."; return@forEachIndexed }
            val secs = o.num("durationSeconds") ?: o.num("seconds") ?: o.num("duration")
            if (secs == null) warnings += "\"$name\" had no duration; using ${StretchAiLimits.DURATION_DEFAULT} s."
            val prep = (o.num("prepSeconds") ?: o.num("prepOverrideSeconds"))?.let { StretchLimits.clampPrep(it.toInt()) }
            out += ValidStretch(
                name = name,
                durationSeconds = StretchLimits.clampDuration(secs?.toInt() ?: StretchAiLimits.DURATION_DEFAULT),
                repeats = o.str("repeats")?.trim()?.take(StretchLimits.REPEATS_MAX)?.takeIf { it.isNotEmpty() },
                notes = o.str("notes")?.trim()?.take(StretchLimits.NOTES_MAX)?.takeIf { it.isNotEmpty() },
                prepOverrideSeconds = prep
            )
        }
        if (out.isEmpty()) return StretchParsedReply.Invalid(listOf("\"items\" held no usable stretch (each needs a name)."))
        val capped = if (out.size > StretchAiLimits.MAX_ITEMS) {
            warnings += "Only the first ${StretchAiLimits.MAX_ITEMS} stretches were kept."
            out.take(StretchAiLimits.MAX_ITEMS)
        } else out
        val routine = ValidStretchRoutine(
            name = obj.str("name")?.trim()?.take(StretchLimits.NAME_MAX)?.takeIf { it.isNotEmpty() }
                ?: StretchAiLimits.ROUTINE_NAME_DEFAULT,
            prepSeconds = StretchLimits.clampPrep(obj.num("prepSeconds")?.toInt() ?: com.daybook.app.data.model.StretchRoutine.DEFAULT_PREP_SECONDS),
            items = capped
        )
        return StretchParsedReply.Routine(routine, warnings)
    }

    private fun JsonObject.str(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
    private fun JsonObject.num(key: String): Double? =
        (this[key] as? JsonPrimitive)?.let { it.doubleOrNull ?: it.contentOrNull?.trim()?.toDoubleOrNull() }
}

object StretchPromptBuilder {
    private const val NAMES_MAX = 200

    fun systemPrompt(existingNames: List<String>, allowQuestions: Boolean): String = buildString {
        appendLine("You convert a pasted stretching routine into JSON for a stretch-timer app.")
        appendLine("Reply with exactly ONE JSON object and nothing else: no prose, no markdown, no code fence.")
        appendLine()
        appendLine("Reply shape A, only if you truly need information to build a valid routine:")
        appendLine("""{"type":"question","questions":["..."]}   (1 to 4 short questions)""")
        appendLine()
        appendLine("Reply shape B, the routine:")
        appendLine("""{"type":"routine","name":"...","prepSeconds":5,"items":[{"name":"Hamstring stretch","durationSeconds":30,"repeats":"2 times","notes":"optional cue","prepSeconds":5}]}""")
        appendLine()
        appendLine("Rules:")
        appendLine("- Each item is ONE timed hold. durationSeconds is the hold time, 1 to ${StretchLimits.MAX_DURATION_SECONDS}. Default 30 when the text gives none.")
        appendLine("- If the text says both sides (left and right), make two items, in the order given.")
        appendLine("- repeats is only a short display label such as \"3 times\". It never changes timing. Omit it when unknown.")
        appendLine("- prepSeconds on the routine is the wait before each stretch (0 to ${StretchLimits.MAX_PREP_SECONDS}, default 5). Put prepSeconds on an item only when it differs.")
        appendLine("- notes is one short form cue; optional.")
        appendLine("- Prefer the exact names from the list below when a stretch matches. Otherwise use a clear standard stretch name.")
        appendLine("- Keep the order of the pasted routine. Do not invent stretches that are not in the text.")
        if (allowQuestions) appendLine("- Ask questions only when a valid routine is impossible without the answer. Prefer sensible defaults.")
        else appendLine("- Do NOT ask questions. Use your best assumptions and reply with shape B.")
        appendLine()
        appendLine("Stretches already in the app (one per line):")
        existingNames.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(NAMES_MAX).forEach { appendLine(it) }
    }

    fun retryMessage(errors: List<String>): String =
        "Your reply was invalid:\n" + errors.take(8).joinToString("\n") { "- $it" } +
            "\nReply again with only the JSON object."
}

/** One row of the preview. [matchedId] non-null = reuse that library stretch; null = create a new one. */
data class StretchPreviewItem(
    val key: String,
    val stretch: ValidStretch,
    val matchedId: String? = null,
    val matchedName: String? = null
) {
    val isNew: Boolean get() = matchedId == null
}

/**
 * How AI values for stretches already in the library are treated on save.
 * LEGACY: library hold/cue win (paste import). GENERATE: AI hold is adopted, cue only fills a blank.
 * EDIT: the user asked for the change, so hold, cue and repeats are all adopted.
 */
enum class StretchMergeMode { LEGACY, GENERATE, EDIT }

data class StretchPreview(
    val name: String,
    val prepSeconds: Int,
    val items: List<StretchPreviewItem>,
    val warnings: List<String> = emptyList(),
    val mode: StretchMergeMode = StretchMergeMode.LEGACY
) {
    val canSave: Boolean get() = name.isNotBlank() && items.isNotEmpty()
    fun withName(n: String) = copy(name = n)
    fun removed(key: String) = copy(items = items.filterNot { it.key == key })
    fun moved(key: String, delta: Int): StretchPreview {
        val i = items.indexOfFirst { it.key == key }
        val j = i + delta
        if (i < 0 || j !in items.indices) return this
        val m = items.toMutableList()
        m[i] = m[j].also { m[j] = m[i] }
        return copy(items = m)
    }
    /** Drag reorder: move the item at [from] to position [to]. */
    fun movedTo(from: Int, to: Int): StretchPreview {
        if (from !in items.indices || to !in items.indices || from == to) return this
        val m = items.toMutableList()
        m.add(to, m.removeAt(from))
        return copy(items = m)
    }
    fun updated(key: String, f: (StretchPreviewItem) -> StretchPreviewItem) =
        copy(items = items.map { if (it.key == key) f(it) else it })
    /** Hold time +/- on one row. */
    fun withHold(key: String, seconds: Int) =
        updated(key) { it.copy(stretch = it.stretch.copy(durationSeconds = StretchLimits.clampDuration(seconds))) }
}

/** What the repository writes: stretches to create (one per distinct new name) and the ordered slots. */
data class StretchSavePlan(
    val routineName: String,
    val prepSeconds: Int,
    val newStretches: List<NewStretch>,
    val slots: List<Slot>,
    /** Library stretches whose hold/cue/repeats change with this save. */
    val updates: List<LibraryUpdate> = emptyList()
) {
    data class LibraryUpdate(val id: String, val durationSeconds: Int, val repeats: String?, val notes: String?)
    data class NewStretch(val tempKey: String, val stretch: ValidStretch)
    data class Slot(val existingId: String?, val newTempKey: String?, val prepOverrideSeconds: Int?)
}

object StretchAiResolver {

    /** Normalised form used for matching: lowercase, no punctuation, drops filler word "stretch". */
    fun matchKey(name: String): String =
        normaliseForSearch(name).split(' ').filter { it.isNotEmpty() && it != "stretch" && it != "the" }.joinToString(" ")

    fun resolve(
        routine: ValidStretchRoutine, existing: List<Stretch>, warnings: List<String> = emptyList(),
        mode: StretchMergeMode = StretchMergeMode.LEGACY
    ): StretchPreview {
        val items = routine.items.mapIndexed { i, v -> match("s$i", v, existing, mode) }
        return StretchPreview(routine.name, routine.prepSeconds, items, warnings, mode)
    }

    /** Library changes implied by [p]: only exact-name matches are ever modified, never fuzzy ones. */
    fun libraryUpdates(p: StretchPreview, existing: List<Stretch>): List<StretchSavePlan.LibraryUpdate> {
        if (p.mode == StretchMergeMode.LEGACY) return emptyList()
        val byId = existing.associateBy { it.id }
        val out = LinkedHashMap<String, StretchSavePlan.LibraryUpdate>()
        for (it in p.items) {
            val lib = it.matchedId?.let(byId::get) ?: continue
            if (matchKey(lib.name) != matchKey(it.stretch.name)) continue
            val v = it.stretch
            val notes = when (p.mode) {
                StretchMergeMode.EDIT -> v.notes ?: lib.notes
                else -> if (lib.notes.isNullOrBlank()) v.notes else lib.notes
            }
            val repeats = if (p.mode == StretchMergeMode.EDIT) (v.repeats ?: lib.repeats) else lib.repeats
            val u = StretchSavePlan.LibraryUpdate(lib.id, v.durationSeconds, repeats, notes)
            if (u.durationSeconds != lib.durationSeconds || u.repeats != lib.repeats || u.notes != lib.notes) out[lib.id] = u
        }
        return out.values.toList()
    }

    fun rematch(
        item: StretchPreviewItem, newName: String, existing: List<Stretch>,
        mode: StretchMergeMode = StretchMergeMode.LEGACY
    ): StretchPreviewItem =
        match(item.key, item.stretch.copy(name = newName.trim().take(StretchLimits.NAME_MAX)), existing, mode)

    private fun match(key: String, v: ValidStretch, existing: List<Stretch>, mode: StretchMergeMode = StretchMergeMode.LEGACY): StretchPreviewItem {
        val k = matchKey(v.name)
        val hit = if (k.isEmpty()) null else
            existing.firstOrNull { matchKey(it.name) == k }
                ?: existing.firstOrNull { e ->
                    val ek = matchKey(e.name)
                    ek.isNotEmpty() && (ek.contains(k) || k.contains(ek)) &&
                        minOf(ek.length, k.length) * 10 >= maxOf(ek.length, k.length) * 7 // >=70% overlap by length
                }
        // A loose (non-exact) library match is reused untouched, so show the library values it will really use.
        val shown = if (mode != StretchMergeMode.LEGACY && hit != null && matchKey(hit.name) != k)
            v.copy(name = hit.name, durationSeconds = hit.durationSeconds, repeats = hit.repeats, notes = hit.notes)
        else v
        return StretchPreviewItem(key, shown, hit?.id, hit?.name)
    }

    fun toSavePlan(p: StretchPreview, existing: List<Stretch> = emptyList()): StretchSavePlan {
        val newByKey = LinkedHashMap<String, StretchSavePlan.NewStretch>()
        val slots = p.items.map { it ->
            if (it.matchedId != null) {
                StretchSavePlan.Slot(it.matchedId, null, it.stretch.prepOverrideSeconds)
            } else {
                val k = matchKey(it.stretch.name).ifEmpty { it.key } // same new name twice -> one library stretch
                newByKey.getOrPut(k) { StretchSavePlan.NewStretch(k, it.stretch) }
                StretchSavePlan.Slot(null, k, it.stretch.prepOverrideSeconds)
            }
        }
        return StretchSavePlan(
            routineName = p.name.trim().take(StretchLimits.NAME_MAX).ifBlank { StretchAiLimits.ROUTINE_NAME_DEFAULT },
            prepSeconds = StretchLimits.clampPrep(p.prepSeconds),
            newStretches = newByKey.values.toList(),
            slots = slots,
            updates = libraryUpdates(p, existing)
        )
    }
}
