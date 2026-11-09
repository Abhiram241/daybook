package com.daybook.app.data.backup

import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.data.model.StretchRun
import com.daybook.app.data.model.StretchTombstone
import com.daybook.app.stretch.StretchLimits

/** Pure Room-entity <-> backup-DTO mapping for Stretches (JVM-testable, no Android). */
object StretchBackupMapper {

    /** Everything a [Definitions] needs for Stretches. */
    data class DefsPart(
        val stretches: List<StretchDef>,
        val routines: List<StretchRoutineDef>,
        val deletedStretchIds: List<Tombstone>,
        val deletedRoutineIds: List<Tombstone>,
    )

    fun toDefs(
        stretches: List<Stretch>,
        routines: List<StretchRoutine>,
        items: List<StretchRoutineItem>,
        tombstones: List<StretchTombstone>,
    ): DefsPart {
        val byRoutine = items.groupBy { it.routineId }
        return DefsPart(
            stretches = stretches.sortedBy { it.id }.map {
                StretchDef(it.id, it.name, it.durationSeconds, it.repeats, it.notes, it.isStarter, it.createdAt, it.updatedAt)
            },
            routines = routines.sortedBy { it.id }.map { r ->
                StretchRoutineDef(
                    r.id, r.name, r.prepSeconds, r.createdAt, r.updatedAt,
                    byRoutine[r.id].orEmpty().sortedBy { it.orderIndex }
                        .map { StretchRoutineItemDef(it.id, it.stretchId, it.orderIndex, it.prepOverrideSeconds) },
                )
            },
            deletedStretchIds = tombstones.filter { it.kind == StretchTombstone.KIND_STRETCH }
                .sortedBy { it.id }.map { Tombstone(it.id, it.deletedAt) },
            deletedRoutineIds = tombstones.filter { it.kind == StretchTombstone.KIND_ROUTINE }
                .sortedBy { it.id }.map { Tombstone(it.id, it.deletedAt) },
        )
    }

    fun Definitions.withStretches(p: DefsPart): Definitions = copy(
        stretches = p.stretches, stretchRoutines = p.routines,
        deletedStretchIds = p.deletedStretchIds, deletedStretchRoutineIds = p.deletedRoutineIds,
    )

    /** Entities restored from [Definitions], with the D12 caps applied (truncate, never crash). */
    class Restored(
        val stretches: List<Stretch>,
        val routines: List<StretchRoutine>,
        val items: List<StretchRoutineItem>,
        val tombstones: List<StretchTombstone>,
    )

    fun fromDefs(defs: Definitions): Restored {
        val stretches = defs.stretches.take(StretchLimits.MAX_STRETCHES).map {
            StretchLimits.sanitize(
                Stretch(it.id, it.name, it.durationSeconds, it.repeats, it.notes, it.isStarter, it.createdAt, it.updatedAt)
            )
        }
        val routineDefs = defs.stretchRoutines.take(StretchLimits.MAX_ROUTINES)
        val routines = routineDefs.map {
            StretchLimits.sanitize(StretchRoutine(it.id, it.name, it.prepSeconds, it.createdAt, it.updatedAt))
        }
        val items = routineDefs.flatMap { r ->
            r.items.sortedBy { it.orderIndex }.take(StretchLimits.MAX_ITEMS_PER_ROUTINE)
                .map { StretchLimits.sanitize(StretchRoutineItem(it.id, r.id, it.stretchId, it.orderIndex, it.prepOverrideSeconds)) }
        }
        val tombstones = (
            defs.deletedStretchIds.map { StretchTombstone(it.id, StretchTombstone.KIND_STRETCH, it.deletedAt) } +
                defs.deletedStretchRoutineIds.map { StretchTombstone(it.id, StretchTombstone.KIND_ROUTINE, it.deletedAt) }
            ).sortedByDescending { it.deletedAt }.take(StretchLimits.MAX_TOMBSTONES)
        return Restored(stretches, routines, items, tombstones)
    }

    fun runsByDate(runs: List<StretchRun>): Map<String, List<StretchRunLog>> =
        runs.groupBy { it.localDate }.mapValues { (_, v) ->
            v.sortedBy { it.startedAt }.map {
                StretchRunLog(
                    it.id, it.startedAt, it.endedAt, it.routineId, it.routineName, it.status,
                    it.totalStretches, it.completedStretches, it.plannedSeconds, it.activeSeconds, it.createdAt,
                )
            }
        }

    fun runsFromDays(days: List<DayEntry>): List<StretchRun> = days.flatMap { d ->
        d.stretchRuns.map {
            StretchRun(
                it.id, d.date, it.startedAt, it.endedAt, it.routineId, it.routineName.take(StretchLimits.NAME_MAX),
                if (it.status == StretchRun.STATUS_COMPLETED) StretchRun.STATUS_COMPLETED else StretchRun.STATUS_PARTIAL,
                it.totalStretches, it.completedStretches, it.plannedSeconds, it.activeSeconds, it.createdAt,
            )
        }
    }
}
