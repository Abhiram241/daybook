package com.daybook.app.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

// DB v41 (Beast Mode "Stretches"). Five additive tables, no foreign keys (DB convention). Kept in
// its own file, like WorkoutModel.kt. See plan-stretches.md section 2.

/** A reusable stretch in the user's stretch library (separate from the exercise Library). */
@Serializable
@Entity(tableName = "stretches")
data class Stretch(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "duration_seconds") val durationSeconds: Int,
    /** Display-only label such as "3 times". Never affects timing. */
    @ColumnInfo(name = "repeats") val repeats: String? = null,
    /** Display-only free text. Never sent to AI. */
    @ColumnInfo(name = "notes") val notes: String? = null,
    @ColumnInfo(name = "is_starter", defaultValue = "0") val isStarter: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
)

@Serializable
@Entity(tableName = "stretch_routines")
data class StretchRoutine(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "name") val name: String,
    /** Default wait between speaking the name and the start beep. */
    @ColumnInfo(name = "prep_seconds", defaultValue = "5") val prepSeconds: Int = DEFAULT_PREP_SECONDS,
    @ColumnInfo(name = "created_at") val createdAt: Long,
    @ColumnInfo(name = "updated_at") val updatedAt: Long
) {
    companion object {
        const val DEFAULT_PREP_SECONDS = 5
    }
}

/** One slot of a routine. Replaced wholesale with its parent routine on save. */
@Serializable
@Entity(
    tableName = "stretch_routine_items",
    indices = [Index(value = ["routine_id", "order_index"]), Index("stretch_id")]
)
data class StretchRoutineItem(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "routine_id") val routineId: String,
    @ColumnInfo(name = "stretch_id") val stretchId: String,
    @ColumnInfo(name = "order_index") val orderIndex: Int,
    /** Null = use the routine's default prep. */
    @ColumnInfo(name = "prep_override_seconds") val prepOverrideSeconds: Int? = null
)

/** One finished or partly finished routine run (History + daily report source). */
@Serializable
@Entity(tableName = "stretch_runs", indices = [Index("local_date")])
data class StretchRun(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "local_date") val localDate: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long,
    /** No FK: the routine may be deleted later; [routineName] is the snapshot. */
    @ColumnInfo(name = "routine_id") val routineId: String? = null,
    @ColumnInfo(name = "routine_name") val routineName: String,
    /** [STATUS_COMPLETED] or [STATUS_PARTIAL]. */
    @ColumnInfo(name = "status") val status: String,
    @ColumnInfo(name = "total_stretches") val totalStretches: Int,
    @ColumnInfo(name = "completed_stretches") val completedStretches: Int,
    @ColumnInfo(name = "planned_seconds") val plannedSeconds: Int,
    @ColumnInfo(name = "active_seconds") val activeSeconds: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long
) {
    companion object {
        const val STATUS_COMPLETED = "COMPLETED"
        const val STATUS_PARTIAL = "PARTIAL"
    }
}

/**
 * Deletion marker so a delete survives sync/merge (S5 wires the merge). Written in the SAME
 * transaction as the row delete. [kind] is [KIND_STRETCH] or [KIND_ROUTINE].
 */
@Serializable
@Entity(tableName = "stretch_tombstones")
data class StretchTombstone(
    @PrimaryKey @ColumnInfo(name = "id") val id: String,
    @ColumnInfo(name = "kind") val kind: String,
    @ColumnInfo(name = "deleted_at") val deletedAt: Long
) {
    companion object {
        const val KIND_STRETCH = "STRETCH"
        const val KIND_ROUTINE = "ROUTINE"
    }
}
