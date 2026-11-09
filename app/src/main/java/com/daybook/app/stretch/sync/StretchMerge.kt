package com.daybook.app.stretch.sync

import com.daybook.app.data.backup.StretchBackupMapper
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.data.model.StretchTombstone
import com.daybook.app.stretch.StretchLimits

/** Same shape as [StretchBackupMapper.Restored]; reused so mapper and merge agree on types. */
typealias StretchSnapshot = StretchBackupMapper.Restored

/**
 * Pure merge of the Stretches slice of the Definitions blob (S5, plan section 6). No Android, no I/O.
 *
 * Rules:
 *  - tombstones: union by (kind, id), keep max deletedAt; expired after [TOMBSTONE_TTL_MS] (starter ids never expire);
 *  - stretches / routines: union by id, higher updatedAt wins (tie: local); NEVER removed because absent remotely;
 *  - an item is removed iff a tombstone exists with deletedAt >= item.updatedAt;
 *  - a routine's items travel with the winning routine (replaced wholesale);
 *  - D12 caps applied to the result (never crash, truncate).
 */
object StretchMerge {
    const val TOMBSTONE_TTL_DAYS = 90L
    const val TOMBSTONE_TTL_MS = TOMBSTONE_TTL_DAYS * 24L * 60L * 60L * 1000L
    private const val STARTER_PREFIX = "starter-"

    /**
     * M3: run deletions travel as tombstones with kind STRETCH and id "run:<runId>". This needs no
     * Definitions format change (the existing deletedStretchIds list carries them; older clients
     * ignore ids that match no stretch) and an empty list stays byte-identical.
     */
    const val RUN_TOMBSTONE_PREFIX = "run:"

    fun runTombstoneId(runId: String): String = RUN_TOMBSTONE_PREFIX + runId

    /** Run ids that have been deleted (runs are immutable, so any tombstone wins). */
    fun deadRunIds(tombstones: List<StretchTombstone>): Set<String> =
        tombstones.asSequence()
            .filter { it.kind == StretchTombstone.KIND_STRETCH && it.id.startsWith(RUN_TOMBSTONE_PREFIX) }
            .map { it.id.removePrefix(RUN_TOMBSTONE_PREFIX) }
            .toHashSet()

    /**
     * L4: a full/Beast import replaces every table, but a file with NO stretch data at all (an
     * older export) must not wipe the user's stretches, routines, runs or tombstones, and the
     * starter seed flag stays set so nothing is re-seeded. Returns true to keep the local data.
     */
    fun preserveStretchesOnImport(restored: StretchSnapshot, runCount: Int): Boolean =
        restored.stretches.isEmpty() && restored.routines.isEmpty() &&
            restored.items.isEmpty() && restored.tombstones.isEmpty() && runCount == 0

    /** Drop incoming runs that a tombstone says were deleted. */
    fun <T> filterLiveRuns(runs: List<T>, idOf: (T) -> String, tombstones: List<StretchTombstone>): List<T> {
        val dead = deadRunIds(tombstones)
        return if (dead.isEmpty()) runs else runs.filterNot { idOf(it) in dead }
    }

    fun isExpired(t: StretchTombstone, nowMs: Long): Boolean =
        !t.id.startsWith(STARTER_PREFIX) && nowMs - t.deletedAt > TOMBSTONE_TTL_MS

    /** Drop expired tombstones (push-side and apply-side prune). Order preserved. */
    fun pruneTombstones(tombstones: List<StretchTombstone>, nowMs: Long): List<StretchTombstone> =
        tombstones.filterNot { isExpired(it, nowMs) }

    fun merge(local: StretchSnapshot, remote: StretchSnapshot, nowMs: Long): StretchSnapshot {
        // ---- tombstones
        val tombs = HashMap<Pair<String, String>, StretchTombstone>()
        for (t in local.tombstones + remote.tombstones) {
            val k = t.kind to t.id
            val cur = tombs[k]
            if (cur == null || t.deletedAt > cur.deletedAt) tombs[k] = t
        }
        val liveTombs = pruneTombstones(tombs.values.toList(), nowMs)
            .sortedWith(compareByDescending<StretchTombstone> { it.deletedAt }.thenBy { it.kind }.thenBy { it.id })
            .take(StretchLimits.MAX_TOMBSTONES)
        // Use the full (unpruned-by-cap is fine) map for removal so a cap never resurrects a row.
        fun dead(kind: String, id: String, updatedAt: Long): Boolean {
            val t = tombs[kind to id] ?: return false
            if (isExpired(t, nowMs)) return false
            return t.deletedAt >= updatedAt
        }

        // ---- stretches
        val stretchById = LinkedHashMap<String, Stretch>()
        for (s in local.stretches) stretchById[s.id] = s
        for (r in remote.stretches) {
            val cur = stretchById[r.id]
            if (cur == null || r.updatedAt > cur.updatedAt) stretchById[r.id] = r
        }
        val stretches = stretchById.values
            .filterNot { dead(StretchTombstone.KIND_STRETCH, it.id, it.updatedAt) }
            .sortedWith(compareByDescending<Stretch> { it.updatedAt }.thenBy { it.id })
            .take(StretchLimits.MAX_STRETCHES)
            .map { StretchLimits.sanitize(it) }
            .sortedBy { it.id }

        // ---- routines (+ items travel with the winner)
        val localItems = local.items.groupBy { it.routineId }
        val remoteItems = remote.items.groupBy { it.routineId }
        data class Won(val routine: StretchRoutine, val items: List<StretchRoutineItem>)
        val won = LinkedHashMap<String, Won>()
        for (r in local.routines) won[r.id] = Won(r, localItems[r.id].orEmpty())
        for (r in remote.routines) {
            val cur = won[r.id]
            if (cur == null || r.updatedAt > cur.routine.updatedAt) won[r.id] = Won(r, remoteItems[r.id].orEmpty())
        }
        val kept = won.values
            .filterNot { dead(StretchTombstone.KIND_ROUTINE, it.routine.id, it.routine.updatedAt) }
            .sortedWith(compareByDescending<Won> { it.routine.updatedAt }.thenBy { it.routine.id })
            .take(StretchLimits.MAX_ROUTINES)
            .sortedBy { it.routine.id }
        val routines = kept.map { StretchLimits.sanitize(it.routine) }
        val items = kept.flatMap { w ->
            w.items.sortedBy { it.orderIndex }.take(StretchLimits.MAX_ITEMS_PER_ROUTINE).map { StretchLimits.sanitize(it) }
        }
        return StretchSnapshot(stretches, routines, items, liveTombs)
    }

    /** True when [a] and [b] describe the same stored state (order-insensitive). */
    fun sameState(a: StretchSnapshot, b: StretchSnapshot): Boolean =
        a.stretches.sortedBy { it.id } == b.stretches.sortedBy { it.id } &&
            a.routines.sortedBy { it.id } == b.routines.sortedBy { it.id } &&
            a.items.sortedBy { it.id } == b.items.sortedBy { it.id } &&
            a.tombstones.sortedWith(compareBy({ it.kind }, { it.id })) == b.tombstones.sortedWith(compareBy({ it.kind }, { it.id }))
}
