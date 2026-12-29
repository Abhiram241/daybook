package com.daybook.app.data.ai.routine

import androidx.room.withTransaction
import com.daybook.app.data.StretchRepository
import com.daybook.app.data.StretchSlotInput
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.Stretch
import javax.inject.Inject
import javax.inject.Singleton

/** Saves new library stretches + the routine in ONE transaction (nested withTransaction joins it). */
@Singleton
class StretchAiRepository @Inject constructor(
    private val database: AppDatabase,
    private val stretchRepository: StretchRepository
) : StretchWriter {

    suspend fun loadStretches(): List<Stretch> = stretchRepository.getStretches()

    override suspend fun save(plan: StretchSavePlan): String = write(null, plan).routineId

    override suspend fun saveAll(plans: List<StretchSavePlan>): List<String> = database.withTransaction {
        val idByKey = HashMap<String, String>() // matchKey -> library id, shared so a new stretch is made once
        val updated = HashSet<String>()
        plans.map { plan ->
            plan.updates.forEach { u ->
                if (!updated.add(u.id)) return@forEach
                val old = stretchRepository.getStretch(u.id) ?: return@forEach
                stretchRepository.updateStretch(u.id, old.name, u.durationSeconds, u.repeats, u.notes)
            }
            val local = HashMap<String, String>()
            plan.newStretches.forEach { n ->
                val id = idByKey.getOrPut(n.tempKey) {
                    stretchRepository.createStretch(n.stretch.name, n.stretch.durationSeconds, n.stretch.repeats, n.stretch.notes).id
                }
                local[n.tempKey] = id
            }
            val slots = plan.slots.map { s ->
                StretchSlotInput(s.existingId ?: local.getValue(checkNotNull(s.newTempKey)), s.prepOverrideSeconds)
            }
            stretchRepository.saveRoutine(null, plan.routineName, plan.prepSeconds, slots)
        }
    }

    /** Everything needed to put a routine (and the library rows touched) back as it was. */
    data class Undo(
        val routineId: String, val name: String, val prepSeconds: Int, val slots: List<StretchSlotInput>,
        val previousStretches: List<Stretch>, val createdStretchIds: List<String>
    )

    data class Written(val routineId: String, val undo: Undo?)

    private suspend fun write(routineId: String?, plan: StretchSavePlan): Written = database.withTransaction {
        val before = routineId?.let { stretchRepository.getRoutineDetail(it) }
        val undoSlots = before?.slots?.map { StretchSlotInput(it.item.stretchId, it.item.prepOverrideSeconds) }.orEmpty()
        val previous = plan.updates.mapNotNull { stretchRepository.getStretch(it.id) }
        plan.updates.forEach { u ->
            val old = previous.firstOrNull { it.id == u.id } ?: return@forEach
            stretchRepository.updateStretch(u.id, old.name, u.durationSeconds, u.repeats, u.notes)
        }
        val idByKey = HashMap<String, String>()
        plan.newStretches.forEach { n ->
            val s = stretchRepository.createStretch(n.stretch.name, n.stretch.durationSeconds, n.stretch.repeats, n.stretch.notes)
            idByKey[n.tempKey] = s.id
        }
        val slots = plan.slots.map { s ->
            StretchSlotInput(s.existingId ?: idByKey.getValue(checkNotNull(s.newTempKey)), s.prepOverrideSeconds)
        }
        val id = stretchRepository.saveRoutine(routineId, plan.routineName, plan.prepSeconds, slots)
        Written(
            id,
            before?.let { Undo(id, it.routine.name, it.routine.prepSeconds, undoSlots, previous, idByKey.values.toList()) }
        )
    }

    /** Edit with AI: updates the EXISTING routine (same id). Returns the undo snapshot. */
    suspend fun applyEdit(routineId: String, plan: StretchSavePlan): Undo =
        checkNotNull(write(routineId, plan).undo) { "Routine no longer exists" }

    /** Restores the routine, the library rows that were changed, and removes stretches the edit created. */
    suspend fun undo(u: Undo) = database.withTransaction {
        stretchRepository.saveRoutine(u.routineId, u.name, u.prepSeconds, u.slots)
        u.previousStretches.forEach { s ->
            if (stretchRepository.getStretch(s.id) != null) stretchRepository.updateStretch(s.id, s.name, s.durationSeconds, s.repeats, s.notes)
        }
        u.createdStretchIds.forEach { stretchRepository.deleteStretch(it) }
    }

    suspend fun loadRoutine(id: String) = stretchRepository.getRoutineDetail(id)

    suspend fun getStretch(id: String) = stretchRepository.getStretch(id)

    /** Library stretch: update in place (improve) or create (generate). Returns the stretch id. */
    suspend fun saveSingle(existingId: String?, v: ValidStretch): String =
        if (existingId != null) {
            val old = stretchRepository.getStretch(existingId)
            stretchRepository.updateStretch(existingId, v.name, v.durationSeconds, v.repeats, v.notes)
            old?.id ?: existingId
        } else stretchRepository.createStretch(v.name, v.durationSeconds, v.repeats, v.notes).id
}
