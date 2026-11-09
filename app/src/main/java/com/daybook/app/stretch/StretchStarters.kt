package com.daybook.app.stretch

import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem

/** Size guards (plan D12). Enforced in the repository and the importers; never crash, truncate or skip. */
object StretchLimits {
    const val NAME_MAX = 60
    const val NOTES_MAX = 500
    const val REPEATS_MAX = 20
    const val MAX_STRETCHES = 200
    const val MAX_ROUTINES = 50
    const val MAX_ITEMS_PER_ROUTINE = 60
    const val MAX_TOMBSTONES = 500
    const val MIN_DURATION_SECONDS = 1
    const val MAX_DURATION_SECONDS = 3600
    const val MAX_PREP_SECONDS = 600

    fun clampDuration(seconds: Int): Int = seconds.coerceIn(MIN_DURATION_SECONDS, MAX_DURATION_SECONDS)
    fun clampPrep(seconds: Int): Int = seconds.coerceIn(0, MAX_PREP_SECONDS)

    fun sanitize(s: Stretch): Stretch = s.copy(
        name = s.name.trim().take(NAME_MAX).ifBlank { "Stretch" },
        durationSeconds = clampDuration(s.durationSeconds),
        repeats = s.repeats?.trim()?.take(REPEATS_MAX)?.takeIf { it.isNotEmpty() },
        notes = s.notes?.trim()?.take(NOTES_MAX)?.takeIf { it.isNotEmpty() },
    )

    fun sanitize(r: StretchRoutine): StretchRoutine = r.copy(
        name = r.name.trim().take(NAME_MAX).ifBlank { "Routine" },
        prepSeconds = clampPrep(r.prepSeconds),
    )

    fun sanitize(i: StretchRoutineItem): StretchRoutineItem =
        i.copy(prepOverrideSeconds = i.prepOverrideSeconds?.let(::clampPrep))
}

/**
 * Starter content (plan D14). Ids are deterministic and rows are identical on every device (fixed
 * timestamps), so two devices that both seed hash the same and never duplicate.
 */
object StretchStarters {
    /** Fixed epoch so starter rows hash identically everywhere; any user edit sets a later updatedAt. */
    const val STARTER_EPOCH = 0L
    const val ROUTINE_ID = "starter-routine-quick"

    val stretches: List<Stretch> = listOf(
        "starter-neck" to "Neck stretch",
        "starter-shoulders" to "Shoulder stretch",
        "starter-hamstrings" to "Hamstring stretch",
        "starter-quads" to "Quad stretch",
        "starter-hip-flexors" to "Hip flexor stretch",
        "starter-calves" to "Calf stretch",
    ).map { (id, name) ->
        Stretch(
            id = id, name = name, durationSeconds = 30, repeats = null, notes = null,
            isStarter = true, createdAt = STARTER_EPOCH, updatedAt = STARTER_EPOCH,
        )
    }

    val routine = StretchRoutine(
        id = ROUTINE_ID, name = "Quick full-body", prepSeconds = StretchRoutine.DEFAULT_PREP_SECONDS,
        createdAt = STARTER_EPOCH, updatedAt = STARTER_EPOCH,
    )

    val items: List<StretchRoutineItem> = stretches.mapIndexed { i, s ->
        StretchRoutineItem(id = "$ROUTINE_ID:$i", routineId = ROUTINE_ID, stretchId = s.id, orderIndex = i)
    }

    val allIds: Set<String> = stretches.map { it.id }.toSet() + ROUTINE_ID

    class Plan(
        val stretches: List<Stretch>,
        val routines: List<StretchRoutine>,
        val items: List<StretchRoutineItem>,
    ) {
        val isEmpty get() = stretches.isEmpty() && routines.isEmpty() && items.isEmpty()
    }

    /**
     * What to insert (INSERT OR IGNORE) on a device whose seed flag is not set.
     *  - [hasAnyStretchData]: any stretch/routine row already exists (pulled from sync, imported, or
     *    created by the user): seed nothing, the device already has its own content.
     *  - [tombstonedIds]: a starter id with a tombstone is never re-created.
     *  - The starter routine is created only if it is not tombstoned, and only with the items whose
     *    starter stretch is still seeded or already present.
     */
    fun plan(hasAnyStretchData: Boolean, tombstonedIds: Set<String>): Plan {
        if (hasAnyStretchData) return Plan(emptyList(), emptyList(), emptyList())
        val s = stretches.filter { it.id !in tombstonedIds }
        val seededIds = s.map { it.id }.toSet()
        if (ROUTINE_ID in tombstonedIds) return Plan(s, emptyList(), emptyList())
        val keptItems = items.filter { it.stretchId in seededIds }
            .mapIndexed { i, it -> it.copy(orderIndex = i) }
        return Plan(s, if (keptItems.isEmpty()) emptyList() else listOf(routine), keptItems)
    }
}
