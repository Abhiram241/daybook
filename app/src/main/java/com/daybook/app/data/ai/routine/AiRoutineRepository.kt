package com.daybook.app.data.ai.routine

import androidx.room.withTransaction
import com.daybook.app.data.RoutineExerciseDraft
import com.daybook.app.data.WorkoutRepository
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.Exercise
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** Plan §7 — loads the catalog for matching and saves exercises + routine in ONE transaction. */
@Singleton
class AiRoutineRepository @Inject constructor(
    private val database: AppDatabase,
    private val workoutRepository: WorkoutRepository
) : RoutineWriter {

    suspend fun loadCatalog(): List<CatalogEntry> =
        workoutRepository.observeExerciseCatalog().first().map {
            CatalogEntry(it.id, it.name, it.equipment.name, it.trackingMode, it.primaryMuscle.name)
        }

    override suspend fun save(plan: SavePlan): String = database.withTransaction {
        val drafts = buildDrafts(plan) { null }
        workoutRepository.createRoutine(plan.routineName, plan.notes, drafts)
    }

    /**
     * Applies an AI edit to an EXISTING routine (same id). [keepRow] may return a ready-made draft
     * for a slot (an unchanged row keeps its original id and targets); null builds a fresh one.
     */
    suspend fun applyToRoutine(
        routineId: String,
        plan: SavePlan,
        keepRow: (PlannedSlot) -> RoutineExerciseDraft?
    ) {
        database.withTransaction {
            val drafts = buildDrafts(plan, keepRow)
            workoutRepository.updateRoutine(routineId, plan.routineName, plan.notes, drafts)
        }
    }

    /** Creates a custom exercise (for an AI suggestion that is not in the library yet); returns its id. */
    suspend fun createCustomExercise(name: String, muscle: String, equipment: String, trackingMode: String): String {
        val id = UUID.randomUUID().toString()
        database.exerciseDao().insert(
            Exercise(
                id = id, name = name.trim().take(RoutineLimits.NAME_MAX), primaryMuscle = muscle,
                equipment = equipment, trackingMode = trackingMode, source = "USER",
                createdAt = System.currentTimeMillis(), notes = null
            )
        )
        return id
    }

    /** Restores a routine's rows verbatim (undo of [applyToRoutine]). */
    suspend fun restore(routineId: String, name: String, notes: String?, drafts: List<RoutineExerciseDraft>) =
        workoutRepository.updateRoutine(routineId, name, notes, drafts)

    private suspend fun buildDrafts(plan: SavePlan, keepRow: (PlannedSlot) -> RoutineExerciseDraft?): List<RoutineExerciseDraft> {
        val now = System.currentTimeMillis()
        val idByTemp = HashMap<String, String>()
        plan.newExercises.forEach { p ->
            val id = UUID.randomUUID().toString()
            idByTemp[p.tempId] = id
            database.exerciseDao().insert(
                Exercise(
                    id = id, name = p.spec.name, primaryMuscle = p.spec.muscle.name,
                    equipment = p.spec.equipment.name, trackingMode = p.spec.trackingMode,
                    source = "USER", createdAt = now, notes = p.spec.notes
                )
            )
        }
        return plan.slots.map { s ->
            keepRow(s) ?: run {
                val exerciseId = s.existingId ?: idByTemp.getValue(checkNotNull(s.newTempId))
                RoutineExerciseDraft(
                    id = UUID.randomUUID().toString(), exerciseId = exerciseId,
                    targetSets = s.item.sets, targetReps = s.item.reps, targetWeightKg = s.item.weightKg,
                    targetDurationSeconds = s.item.durationSeconds, targetDistanceMeters = s.item.distanceMeters,
                    restSeconds = s.item.restSeconds, notes = s.item.notes
                )
            }
        }
    }
}
