package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.Equipment
import com.daybook.app.data.workout.HevyExerciseMatcher
import com.daybook.app.data.workout.HevyMatchResult
import com.daybook.app.data.workout.MatchCandidate
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.data.workout.normaliseForSearch

/** A library exercise the resolver can map onto. [equipment] is an `Equipment.name`. */
data class CatalogEntry(val id: String, val name: String, val equipment: String, val trackingMode: String, val muscle: String = "")

/** What gets created if the user saves a row that is not in the library. */
data class NewExerciseSpec(
    val name: String,
    val muscle: MuscleGroup,
    val equipment: Equipment,
    val trackingMode: String,
    val notes: String?
)

/** One editable preview row. Exactly one of [existingId] / [newSpec] is set. */
data class PreviewItem(
    val key: String,
    val name: String,
    val existingId: String?,
    val newSpec: NewExerciseSpec?,
    val trackingMode: String,
    val sets: Int,
    val reps: Int?,
    val weightKg: Float?,
    val durationSeconds: Int?,
    val distanceMeters: Float?,
    val restSeconds: Int?,
    val notes: String?
) {
    val isNew: Boolean get() = existingId == null
}

data class RoutinePreview(val name: String, val notes: String?, val items: List<PreviewItem>) {
    fun withName(n: String) = copy(name = n)
    fun removed(key: String) = copy(items = items.filterNot { it.key == key })
    fun updated(key: String, f: (PreviewItem) -> PreviewItem) = copy(items = items.map { if (it.key == key) f(it) else it })
    fun moved(key: String, delta: Int): RoutinePreview {
        val i = items.indexOfFirst { it.key == key }
        val j = i + delta
        if (i < 0 || j !in items.indices) return this
        val m = items.toMutableList()
        m[i] = items[j]; m[j] = items[i]
        return copy(items = m)
    }
    val canSave: Boolean get() = name.isNotBlank() && items.isNotEmpty()

    /** Pure description of what Save would write. Nothing is written by calling this. */
    fun toSavePlan(): SavePlan {
        val newByName = LinkedHashMap<String, PlannedExercise>()
        val slots = items.map { it ->
            val tempId = it.newSpec?.let { spec ->
                newByName.getOrPut(normaliseForSearch(spec.name)) { PlannedExercise("new-${newByName.size}", spec) }.tempId
            }
            PlannedSlot(it.existingId, tempId, it)
        }
        return SavePlan(name.trim(), notes, newByName.values.toList(), slots)
    }
}

data class PlannedExercise(val tempId: String, val spec: NewExerciseSpec)
data class PlannedSlot(val existingId: String?, val newTempId: String?, val item: PreviewItem)
data class SavePlan(val routineName: String, val notes: String?, val newExercises: List<PlannedExercise>, val slots: List<PlannedSlot>)

/** Plan §6 — matching to the library + shaping targets to the tracking mode. Pure. */
object RoutineResolver {

    private val filler = setOf("the", "a", "an", "with", "and", "of", "on", "to")
    private val equipmentWords = setOf(
        "barbell", "dumbbell", "kettlebell", "machine", "cable", "plate", "band", "bodyweight", "bw", "db", "bb"
    )

    fun resolve(routine: ValidRoutine, catalog: List<CatalogEntry>): RoutinePreview {
        var n = 0
        val items = routine.exercises.map { ex -> buildItem("ai-${n++}", ex, catalog) }
        return RoutinePreview(routine.name, routine.notes, items)
    }

    /** Existing catalog entry for [name], or null (-> create a custom exercise). */
    fun matchName(name: String, catalog: List<CatalogEntry>): CatalogEntry? {
        val byId = catalog.associateBy { it.id }
        val result = HevyExerciseMatcher.resolve(name, catalog.map { MatchCandidate(it.id, it.name, it.equipment) })
        if (result is HevyMatchResult.Existing) byId[result.exerciseId]?.let { return it }
        val want = tokens(name)
        if (want.isEmpty()) return null
        val hits = catalog.filter { tokens(it.name) == want }
        if (hits.isEmpty()) return null
        val hint = HevyExerciseMatcher.normalise(name).second
        return hits.firstOrNull { it.equipment == hint } ?: hits.minBy { it.name.lowercase() }
    }

    private fun tokens(name: String): Set<String> {
        val base = HevyExerciseMatcher.normalise(name).first
        return base.split(' ').filter { it.isNotEmpty() }
            .map { stem(it) }
            .filter { it !in filler && it !in equipmentWords }
            .toSet()
    }

    private fun stem(t: String): String = when {
        t.length > 4 && t.endsWith("ies") -> t.dropLast(3) + "y"
        t.length > 2 && t.endsWith("s") && !t.endsWith("ss") -> t.dropLast(1)
        else -> t
    }

    /** Re-run after the user renames a row: re-match, keeping the user's edited numbers. */
    fun rename(item: PreviewItem, newName: String, catalog: List<CatalogEntry>): PreviewItem {
        val clean = newName.trim()
        val match = matchName(clean, catalog)
        return if (match != null) {
            shape(item.copy(name = match.name, existingId = match.id, newSpec = null, trackingMode = match.trackingMode))
        } else {
            val spec = (item.newSpec ?: NewExerciseSpec(clean, MuscleGroup.OTHER, Equipment.OTHER, item.trackingMode, null))
                .copy(name = clean)
            shape(item.copy(name = clean, existingId = null, newSpec = spec, trackingMode = spec.trackingMode))
        }
    }

    private fun buildItem(key: String, ex: ValidExercise, catalog: List<CatalogEntry>): PreviewItem {
        val match = matchName(ex.name, catalog)
        val base = PreviewItem(
            key = key, name = match?.name ?: ex.name, existingId = match?.id, newSpec = null,
            trackingMode = "", sets = ex.sets, reps = ex.reps, weightKg = ex.weightKg,
            durationSeconds = ex.durationSeconds, distanceMeters = ex.distanceMeters,
            restSeconds = ex.restSeconds, notes = ex.notes
        )
        return if (match != null) {
            shape(base.copy(trackingMode = match.trackingMode))
        } else {
            val mode = inferMode(ex)
            val spec = NewExerciseSpec(ex.name, ex.muscle ?: MuscleGroup.OTHER, ex.equipment ?: Equipment.OTHER, mode, ex.howTo)
            shape(base.copy(newSpec = spec, trackingMode = mode))
        }
    }

    /** Tracking mode for a NEW exercise: declared mode, corrected when the numbers clearly disagree. */
    fun inferMode(ex: ValidExercise): String {
        val declared = ex.trackingMode
        val hasDuration = ex.durationSeconds != null
        val hasDistance = ex.distanceMeters != null && ex.distanceMeters > 0f
        val repBased = declared == null || declared == "WEIGHT_REPS" || declared == "REPS_ONLY"
        return when {
            declared == "DISTANCE_DURATION" -> declared
            declared == "DURATION" -> declared
            hasDistance -> "DISTANCE_DURATION"
            repBased && ex.reps == null && ex.weightKg == null && hasDuration -> "DURATION"
            declared != null -> declared
            ex.weightKg != null -> "WEIGHT_REPS"
            else -> "REPS_ONLY"
        }
    }

    /** Keep only the targets the tracking mode records; fill sensible defaults. */
    fun shape(i: PreviewItem): PreviewItem {
        val sets = i.sets.coerceIn(RoutineLimits.SETS_MIN, RoutineLimits.SETS_MAX)
        return when (i.trackingMode) {
            "DURATION" -> i.copy(
                sets = sets, reps = null, weightKg = null, distanceMeters = null,
                durationSeconds = (i.durationSeconds ?: RoutineLimits.DURATION_DEFAULT)
                    .coerceIn(RoutineLimits.DURATION_MIN, RoutineLimits.DURATION_MAX)
            )
            "DISTANCE_DURATION" -> i.copy(sets = sets, reps = null, weightKg = null)
            "REPS_ONLY" -> i.copy(
                sets = sets, weightKg = null, durationSeconds = null, distanceMeters = null,
                reps = (i.reps ?: RoutineLimits.REPS_DEFAULT).coerceIn(RoutineLimits.REPS_MIN, RoutineLimits.REPS_MAX)
            )
            else -> i.copy(
                sets = sets, durationSeconds = null, distanceMeters = null,
                reps = (i.reps ?: RoutineLimits.REPS_DEFAULT).coerceIn(RoutineLimits.REPS_MIN, RoutineLimits.REPS_MAX)
            )
        }
    }
}
