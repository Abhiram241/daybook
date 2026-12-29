package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.data.workout.WeightUnit
import com.daybook.app.data.workout.lbToKg
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Schema validation + normalisation of the model's JSON (plan §5). Pure. */
object RoutineValidator {

    private val numberRegex = Regex("-?\\d+(?:[.,]\\d+)?")
    private val clockRegex = Regex("^(\\d{1,3}):(\\d{2})$")

    fun parse(text: String, defaultUnit: WeightUnit): ParsedReply {
        if (text.isBlank()) return ParsedReply.Invalid(listOf("The reply was empty."))
        val obj = AiJsonExtractor.extractObject(text)
            ?: return ParsedReply.Invalid(listOf("No JSON object was found in the reply."))
        return validate(obj, defaultUnit)
    }

    fun validate(obj: JsonObject, defaultUnit: WeightUnit): ParsedReply {
        val type = (obj["type"] as? JsonPrimitive)?.content?.trim()?.lowercase()
        val kind = when {
            type == "question" || type == "questions" || type == "ask" -> "question"
            type == "routine" || type == "plan" -> "routine"
            type == null && obj["exercises"] is JsonArray -> "routine"
            type == null && obj["questions"] is JsonArray -> "question"
            else -> return ParsedReply.Invalid(listOf("\"type\" must be \"question\" or \"routine\"."))
        }
        return if (kind == "question") validateQuestions(obj) else validateRoutine(obj, defaultUnit)
    }

    private fun validateQuestions(obj: JsonObject): ParsedReply {
        val qs = (obj["questions"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content?.trim()?.takeIf(String::isNotEmpty) }
            .orEmpty().take(4)
        return if (qs.isEmpty()) ParsedReply.Invalid(listOf("\"questions\" must be a non-empty array of strings."))
        else ParsedReply.Question(qs)
    }

    private fun validateRoutine(obj: JsonObject, defaultUnit: WeightUnit): ParsedReply {
        val arr = obj["exercises"] as? JsonArray
            ?: return ParsedReply.Invalid(listOf("\"exercises\" must be an array."))
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val out = mutableListOf<ValidExercise>()
        if (arr.size > RoutineLimits.MAX_EXERCISES) warnings += "Only the first ${RoutineLimits.MAX_EXERCISES} exercises were kept."
        arr.take(RoutineLimits.MAX_EXERCISES).forEachIndexed { i, el ->
            val e = el as? JsonObject
            if (e == null) { errors += "exercises[$i] is not an object."; return@forEachIndexed }
            val name = clean((e["name"] as? JsonPrimitive)?.content, RoutineLimits.NAME_MAX)
            if (name == null) { errors += "exercises[$i] has no \"name\"."; return@forEachIndexed }
            val tag = "exercises[$i] (\"$name\")"
            val muscle = enumField<MuscleGroup>(e["muscle"], "$tag.muscle", errors) { muscleAlias(it) }
            val equipment = enumField<Equipment>(e["equipment"], "$tag.equipment", errors) { equipmentAlias(it) }
            val modeRaw = (e["trackingMode"] as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
            val mode = modeRaw?.uppercase()?.replace(Regex("[\\s-]+"), "_")
            if (mode != null && mode !in TRACKING_MODES) {
                errors += "$tag.trackingMode \"$modeRaw\" must be one of ${TRACKING_MODES.joinToString()}."
            }
            val sets = clampInt(num(e["sets"]), RoutineLimits.SETS_MIN, RoutineLimits.SETS_MAX, "$tag.sets", warnings) ?: RoutineLimits.SETS_DEFAULT
            val reps = clampInt(num(e["reps"]), RoutineLimits.REPS_MIN, RoutineLimits.REPS_MAX, "$tag.reps", warnings)
            val rest = clampInt(num(e["restSeconds"]), RoutineLimits.REST_MIN, RoutineLimits.REST_MAX, "$tag.restSeconds", warnings)
            val dur = clampInt(durationSeconds(e["durationSeconds"] ?: e["duration"]), RoutineLimits.DURATION_MIN, RoutineLimits.DURATION_MAX, "$tag.durationSeconds", warnings)
            val dist = num(e["distanceMeters"])?.toFloat()?.let {
                it.coerceIn(0f, RoutineLimits.DISTANCE_MAX).also { c -> if (c != it) warnings += "$tag.distanceMeters clamped." }
            }
            val unit = unitOf((e["weightUnit"] as? JsonPrimitive)?.content, defaultUnit)
            val weightKg: Float? = when {
                e["weightKg"] != null && num(e["weightKg"]) != null -> toKg(num(e["weightKg"])!!, WeightUnit.KG, "$tag.weight", warnings)
                else -> num(e["weight"])?.let { toKg(it, unit, "$tag.weight", warnings) }
            }
            if (errors.none { it.startsWith(tag) }) {
                out += ValidExercise(
                    name = name, muscle = muscle, equipment = equipment, trackingMode = mode,
                    sets = sets, reps = reps, weightKg = weightKg, durationSeconds = dur,
                    distanceMeters = dist, restSeconds = rest,
                    notes = clean((e["notes"] as? JsonPrimitive)?.content, RoutineLimits.NOTES_MAX),
                    howTo = clean((e["howTo"] as? JsonPrimitive)?.content, RoutineLimits.HOWTO_MAX)
                )
            }
        }
        if (errors.isEmpty() && out.isEmpty()) errors += "The routine has no exercises."
        if (errors.isNotEmpty()) return ParsedReply.Invalid(errors)
        val name = clean((obj["name"] as? JsonPrimitive)?.content, RoutineLimits.ROUTINE_NAME_MAX) ?: RoutineLimits.DEFAULT_ROUTINE_NAME
        val notes = clean((obj["notes"] as? JsonPrimitive)?.content, RoutineLimits.NOTES_MAX)
        return ParsedReply.Routine(ValidRoutine(name, notes, out), warnings)
    }

    private fun clean(raw: String?, max: Int): String? =
        raw?.replace(Regex("\\s+"), " ")?.trim()?.take(max)?.takeIf { it.isNotEmpty() }

    private inline fun <reified E : Enum<E>> enumField(
        el: JsonElement?, label: String, errors: MutableList<String>, alias: (String) -> String
    ): E? {
        val raw = (el as? JsonPrimitive)?.takeIf { el !is JsonNull }?.content?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val key = alias(raw.uppercase().replace(Regex("[\\s-]+"), "_"))
        val v = enumValues<E>().firstOrNull { it.name == key }
        if (v == null) errors += "$label \"$raw\" must be one of ${enumValues<E>().joinToString { it.name }}."
        return v
    }

    private fun muscleAlias(k: String): String = when (k) {
        "ABS", "CORE" -> "ABDOMINALS"
        "QUADS" -> "QUADRICEPS"
        "HAMS" -> "HAMSTRINGS"
        "BACK" -> "UPPER_BACK"
        "DELTS", "SHOULDER" -> "SHOULDERS"
        "GLUTE" -> "GLUTES"
        "CALF" -> "CALVES"
        "TRICEP" -> "TRICEPS"
        "BICEP" -> "BICEPS"
        "WHOLE_BODY", "FULLBODY" -> "FULL_BODY"
        else -> k
    }

    private fun equipmentAlias(k: String): String = when (k) {
        "BODYWEIGHT", "NO_EQUIPMENT" -> "NONE"
        "BAND", "BANDS", "RESISTANCE_BANDS" -> "RESISTANCE_BAND"
        "DUMBBELLS" -> "DUMBBELL"
        "KETTLEBELLS" -> "KETTLEBELL"
        "MACHINES" -> "MACHINE"
        "CABLES" -> "CABLE"
        else -> k
    }

    private fun unitOf(raw: String?, default: WeightUnit): WeightUnit {
        val s = raw?.trim()?.lowercase() ?: return default
        return when {
            s.startsWith("lb") || s.startsWith("pound") -> WeightUnit.LB
            s.startsWith("kg") || s.startsWith("kilo") -> WeightUnit.KG
            else -> default
        }
    }

    private fun toKg(value: Double, unit: WeightUnit, label: String, warnings: MutableList<String>): Float {
        val kg = if (unit == WeightUnit.LB) lbToKg(value.toFloat()) else value.toFloat()
        val clamped = kg.coerceIn(0f, RoutineLimits.WEIGHT_MAX_KG)
        if (clamped != kg) warnings += "$label clamped."
        return Math.round(clamped * 10f) / 10f
    }

    private fun clampInt(v: Double?, lo: Int, hi: Int, label: String, warnings: MutableList<String>): Int? {
        if (v == null) return null
        val r = Math.round(v).toInt()
        val c = r.coerceIn(lo, hi)
        if (c != r) warnings += "$label clamped to $c."
        return c
    }

    /** Tolerant number: 10, "10", "8-12" (lower bound), "12 reps". */
    internal fun num(el: JsonElement?): Double? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        p.content.toDoubleOrNull()?.let { return it }
        return numberRegex.find(p.content)?.value?.replace(',', '.')?.toDoubleOrNull()
    }

    /** Seconds from 30, "30s", "2 min", "1:30". */
    internal fun durationSeconds(el: JsonElement?): Double? {
        val p = el as? JsonPrimitive ?: return null
        if (p is JsonNull) return null
        val s = p.content.trim().lowercase()
        clockRegex.find(s)?.let { return it.groupValues[1].toDouble() * 60 + it.groupValues[2].toDouble() }
        val n = num(p) ?: return null
        return if (s.contains("min")) n * 60 else n
    }
}
