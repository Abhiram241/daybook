package com.daybook.app.data.ai.routine

import com.daybook.app.data.workout.normaliseForSearch

enum class DiffStatus { ADDED, CHANGED, MOVED, UNCHANGED }

data class FieldChange(val label: String, val before: String, val after: String)

/** One exercise of the proposed routine. [beforeKey] is the original row's key when it already existed. */
data class DiffRow(
    val item: PreviewItem,
    val status: DiffStatus,
    val beforeKey: String?,
    val changes: List<FieldChange> = emptyList()
)

data class RoutineDiff(
    val rows: List<DiffRow>,
    val removed: List<PreviewItem>,
    val nameChange: Pair<String, String>?,
    val notesChanged: Boolean
) {
    val addedCount get() = rows.count { it.status == DiffStatus.ADDED }
    val changedCount get() = rows.count { it.status == DiffStatus.CHANGED }
    val isEmpty get() = addedCount == 0 && changedCount == 0 && removed.isEmpty() && nameChange == null &&
        !notesChanged && rows.none { it.status == DiffStatus.MOVED }

    companion object {
        /**
         * Pairs each proposed exercise with an unused original one (same library id, else same
         * normalised name; duplicates are paired in order), then lists field-level changes.
         * [weight] formats a kg value for display.
         */
        fun compute(before: RoutinePreview, after: RoutinePreview, weight: (Float) -> String = { fmt(it) + " kg" }): RoutineDiff {
            val used = HashSet<String>()
            val pairs = after.items.map { a ->
                val m = before.items.firstOrNull { it.key !in used && it.existingId != null && it.existingId == a.existingId }
                    ?: before.items.firstOrNull { it.key !in used && sameName(it, a) }
                m?.let { used += it.key }
                a to m
            }
            val matchedOrder = pairs.mapNotNull { it.second?.key }
            val originalOrder = before.items.map { it.key }.filter { it in matchedOrder }
            val rows = pairs.map { (a, m) ->
                if (m == null) return@map DiffRow(a, DiffStatus.ADDED, null)
                val ch = fieldChanges(m, a, weight)
                val moved = originalOrder.indexOf(m.key) != matchedOrder.indexOf(m.key)
                val status = when {
                    ch.isNotEmpty() -> DiffStatus.CHANGED
                    moved -> DiffStatus.MOVED
                    else -> DiffStatus.UNCHANGED
                }
                DiffRow(a, status, m.key, ch)
            }
            val removed = before.items.filter { it.key !in used }
            val nameChange = if (before.name.trim() != after.name.trim()) before.name to after.name else null
            return RoutineDiff(rows, removed, nameChange, (before.notes.orEmpty().trim()) != (after.notes.orEmpty().trim()))
        }

        private fun sameName(a: PreviewItem, b: PreviewItem) = normaliseForSearch(a.name) == normaliseForSearch(b.name)

        private fun fieldChanges(b: PreviewItem, a: PreviewItem, weight: (Float) -> String): List<FieldChange> {
            val out = ArrayList<FieldChange>()
            fun <T> add(label: String, x: T?, y: T?, f: (T) -> String) {
                if (x != y) out += FieldChange(label, x?.let(f) ?: "-", y?.let(f) ?: "-")
            }
            add("Sets", b.sets, a.sets) { it.toString() }
            if (a.trackingMode == b.trackingMode) {
                add("Reps", b.reps, a.reps) { it.toString() }
                add("Weight", b.weightKg?.let { round1(it) }, a.weightKg?.let { round1(it) }, weight)
                add("Time", b.durationSeconds, a.durationSeconds) { "${it}s" }
                add("Distance", b.distanceMeters?.takeIf { it > 0f }, a.distanceMeters?.takeIf { it > 0f }) { fmt(it) + " m" }
            }
            add("Rest", b.restSeconds, a.restSeconds) { "${it}s" }
            return out
        }

        private fun round1(f: Float) = Math.round(f * 10f) / 10f
        fun fmt(f: Float): String = if (f % 1f == 0f) f.toInt().toString() else "%.1f".format(java.util.Locale.US, f)
    }
}
