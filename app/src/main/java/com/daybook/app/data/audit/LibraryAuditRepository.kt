package com.daybook.app.data.audit

import android.content.Context
import androidx.room.withTransaction
import com.daybook.app.data.StretchRepository
import com.daybook.app.data.WorkoutRepository
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.Exercise
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchTombstone
import com.daybook.app.data.workout.BUILTIN_ID_PREFIX
import com.daybook.app.stretch.StretchLimits
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** What the user confirmed: merges (keeper + removals) and the property fixes to write. */
data class AuditPlan(
    val merges: List<MergeOp>,
    val fixes: List<PropertyFix>
) {
    data class MergeOp(val kind: AuditKind, val keeperId: String, val removeIds: List<String>)
}

data class AuditApplyResult(
    val merged: Int,
    val fixed: Int,
    val repointed: Int,
    val skippedBuiltin: Int,
    val backupName: String
)

/** Backup of every row an audit touched, enough to restore the exact previous state. */
@Serializable
data class AuditBackup(
    val createdAt: Long,
    val exercises: List<Exercise> = emptyList(),
    /** Exercise ids that had no Room row before (built-in override rows created by the audit). */
    val createdExerciseIds: List<String> = emptyList(),
    val blockRefs: List<RefRow> = emptyList(),
    val setRefs: List<RefRow> = emptyList(),
    val routineRefs: List<RefRow> = emptyList(),
    val stretches: List<Stretch> = emptyList(),
    val stretchItemRefs: List<RefRow> = emptyList(),
    val deletedStretchIds: List<String> = emptyList()
) {
    /** [id] is the referencing row's id, [target] the exercise/stretch id it pointed at. */
    @Serializable
    data class RefRow(val id: String, val target: String)
}

/**
 * Library audit data layer: loads gym + stretch rows, writes a backup, applies merges and fixes in
 * ONE Room transaction, and restores the backup. Built-in rows are never deleted.
 */
@Singleton
class LibraryAuditRepository @Inject constructor(
    private val database: AppDatabase,
    private val workoutRepository: WorkoutRepository,
    private val stretchRepository: StretchRepository,
    @ApplicationContext private val context: Context
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val dir get() = File(context.filesDir, "audit_backups")

    suspend fun load(scope: AuditScope): List<AuditEntry> = withContext(Dispatchers.IO) {
        val out = ArrayList<AuditEntry>()
        if (scope != AuditScope.STRETCH) {
            val created = database.exerciseDao().getAll().associate { it.id to it.createdAt }
            workoutRepository.observeExerciseCatalog().first().forEach { c ->
                out += AuditEntry(
                    id = c.id, kind = AuditKind.GYM, name = c.name,
                    muscle = c.primaryMuscle.name, equipment = c.equipment.name, tracking = c.trackingMode,
                    builtin = c.id.startsWith(BUILTIN_ID_PREFIX), createdAt = created[c.id] ?: 0L
                )
            }
            // Raw rows can hold values the catalog projection already degraded to OTHER; show the real text.
            val raw = database.exerciseDao().getAll().associateBy { it.id }
            for (i in out.indices) {
                val r = raw[out[i].id] ?: continue
                if (r.isArchived) continue
                out[i] = out[i].copy(muscle = r.primaryMuscle, equipment = r.equipment, tracking = r.trackingMode)
            }
        }
        if (scope != AuditScope.GYM) {
            stretchRepository.getStretches().forEach { s ->
                out += AuditEntry(
                    id = s.id, kind = AuditKind.STRETCH, name = s.name, durationSeconds = s.durationSeconds,
                    repeats = s.repeats, builtin = s.isStarter, createdAt = s.createdAt
                )
            }
        }
        out
    }

    fun lastBackup(): File? = dir.listFiles { f -> f.name.startsWith("audit_") && f.name.endsWith(".json") }
        ?.maxByOrNull { it.name }

    /** Backs up, then applies [plan] atomically. Throws on failure (the transaction rolls back). */
    suspend fun apply(plan: AuditPlan): AuditApplyResult = withContext(Dispatchers.IO) {
        val current = load(AuditScope.BOTH).associateBy { it.id }
        val exDao = database.exerciseDao()
        val wDao = database.workoutDao()
        val rDao = database.routineDao()
        val sDao = database.stretchDao()

        // Built-ins are never removed, whatever the plan says.
        var skippedBuiltin = 0
        val merges = plan.merges.map { m ->
            val removable = m.removeIds.filter { id ->
                val e = current[id]
                val protectedRow = e == null || e.builtin
                if (e != null && e.builtin) skippedBuiltin++
                !protectedRow && id != m.keeperId && current.containsKey(m.keeperId)
            }
            m.copy(removeIds = removable)
        }.filter { it.removeIds.isNotEmpty() }
        val removedGym = merges.filter { it.kind == AuditKind.GYM }.flatMap { it.removeIds }.toSet()
        val removedStretch = merges.filter { it.kind == AuditKind.STRETCH }.flatMap { it.removeIds }.toSet()
        val fixes = plan.fixes.filter { it.targetId !in removedGym && it.targetId !in removedStretch && it.targetId in current }

        // ---- backup (before-state), written and flushed BEFORE any change
        val exerciseIds = (merges.filter { it.kind == AuditKind.GYM }.flatMap { it.removeIds } +
            fixes.filter { it.kind == AuditKind.GYM }.map { it.targetId }).distinct()
        val existingRows = exDao.getByIds(exerciseIds)
        val existingIds = existingRows.map { it.id }.toSet()
        val blockRefs = ArrayList<AuditBackup.RefRow>()
        val setRefs = ArrayList<AuditBackup.RefRow>()
        val routineRefs = ArrayList<AuditBackup.RefRow>()
        val itemRefs = ArrayList<AuditBackup.RefRow>()
        for (id in removedGym) {
            wDao.blockIdsForExercise(id).forEach { blockRefs += AuditBackup.RefRow(it, id) }
            wDao.setIdsForExercise(id).forEach { setRefs += AuditBackup.RefRow(it, id) }
            rDao.routineExerciseIdsFor(id).forEach { routineRefs += AuditBackup.RefRow(it, id) }
        }
        for (id in removedStretch) sDao.itemIdsForStretch(id).forEach { itemRefs += AuditBackup.RefRow(it, id) }
        val stretchIds = (removedStretch + fixes.filter { it.kind == AuditKind.STRETCH }.map { it.targetId }).toList()
        val stretchRows = if (stretchIds.isEmpty()) emptyList() else sDao.getStretchesByIds(stretchIds)
        val now = System.currentTimeMillis()
        val backup = AuditBackup(
            createdAt = now,
            exercises = existingRows,
            createdExerciseIds = exerciseIds.filter { it !in existingIds && it !in removedGym },
            blockRefs = blockRefs, setRefs = setRefs, routineRefs = routineRefs,
            stretches = stretchRows, stretchItemRefs = itemRefs,
            deletedStretchIds = removedStretch.toList()
        )
        dir.mkdirs()
        val file = File(dir, "audit_$now.json")
        file.writeText(json.encodeToString(AuditBackup.serializer(), backup))
        if (!file.exists() || file.length() == 0L) error("Could not write the audit backup; nothing was changed.")
        dir.listFiles { f -> f.name.startsWith("audit_") }?.sortedBy { it.name }?.dropLast(5)?.forEach { it.delete() }

        var repointed = 0
        var merged = 0
        var fixed = 0
        database.withTransaction {
            for (m in merges) {
                if (m.kind == AuditKind.GYM) {
                    for (dup in m.removeIds) {
                        val b = wDao.blockIdsForExercise(dup)
                        val s = wDao.setIdsForExercise(dup)
                        val r = rDao.routineExerciseIdsFor(dup)
                        b.chunked(CHUNK).forEach { wDao.setBlocksExerciseId(it, m.keeperId) }
                        s.chunked(CHUNK).forEach { wDao.setSetsExerciseId(it, m.keeperId) }
                        r.chunked(CHUNK).forEach { rDao.setRoutineExercisesExerciseId(it, m.keeperId) }
                        repointed += b.size + s.size + r.size
                        // Re-pointed: nothing may still reference the row before it is deleted.
                        check(wDao.blockIdsForExercise(dup).isEmpty() && wDao.setIdsForExercise(dup).isEmpty() &&
                            rDao.routineExerciseIdsFor(dup).isEmpty()) { "References remained for $dup" }
                        exDao.deleteByIds(listOf(dup))
                        merged++
                    }
                } else {
                    val parents = HashSet<String>()
                    for (dup in m.removeIds) {
                        val items = sDao.itemIdsForStretch(dup)
                        items.chunked(CHUNK).forEach { sDao.setItemsStretchId(it, m.keeperId) }
                        repointed += items.size
                        sDao.deleteStretch(dup)
                        sDao.upsertTombstone(StretchTombstone(dup, StretchTombstone.KIND_STRETCH, now))
                        merged++
                    }
                    // Touch every routine that used the keeper (covers re-pointed items) for sync.
                    val ids = sDao.routineIdsUsingStretch(m.keeperId)
                    parents += ids
                    if (parents.isNotEmpty()) sDao.touchRoutines(parents.toList(), now)
                }
            }
            val byTarget = fixes.groupBy { it.targetId }
            for ((id, list) in byTarget) {
                val e = current[id] ?: continue
                if (e.kind == AuditKind.GYM) {
                    var row = exDao.getById(id) ?: Exercise(
                        id = id, name = e.name, primaryMuscle = e.muscle, equipment = e.equipment,
                        trackingMode = e.tracking, source = "USER", createdAt = now, notes = null
                    )
                    for (f in list) row = when (f.field) {
                        AuditField.NAME -> row.copy(name = f.after)
                        AuditField.MUSCLE -> row.copy(primaryMuscle = f.after)
                        AuditField.EQUIPMENT -> row.copy(equipment = f.after)
                        AuditField.TRACKING -> row.copy(trackingMode = f.after)
                        else -> row
                    }
                    exDao.insert(row)
                } else {
                    var s = sDao.getStretch(id) ?: continue
                    for (f in list) s = when (f.field) {
                        AuditField.NAME -> s.copy(name = f.after)
                        AuditField.DURATION -> s.copy(durationSeconds = f.after.toIntOrNull() ?: s.durationSeconds)
                        AuditField.REPEATS -> s.copy(repeats = f.after)
                        else -> s
                    }
                    sDao.upsertStretch(StretchLimits.sanitize(s.copy(updatedAt = now)))
                    val parents = sDao.routineIdsUsingStretch(id)
                    if (parents.isNotEmpty()) sDao.touchRoutines(parents, now)
                }
                fixed += list.size
            }
        }
        AuditApplyResult(merged, fixed, repointed, skippedBuiltin, file.name)
    }

    /** Restores [file] (default: the latest backup). Returns the number of rows restored. */
    suspend fun restore(file: File? = lastBackup()): Int = withContext(Dispatchers.IO) {
        val f = file ?: return@withContext -1
        val b = json.decodeFromString(AuditBackup.serializer(), f.readText())
        val exDao = database.exerciseDao()
        val wDao = database.workoutDao()
        val rDao = database.routineDao()
        val sDao = database.stretchDao()
        var n = 0
        database.withTransaction {
            if (b.exercises.isNotEmpty()) { exDao.insertAll(b.exercises); n += b.exercises.size }
            if (b.createdExerciseIds.isNotEmpty()) { exDao.deleteByIds(b.createdExerciseIds); n += b.createdExerciseIds.size }
            b.blockRefs.groupBy({ it.target }, { it.id }).forEach { (t, ids) ->
                ids.chunked(CHUNK).forEach { wDao.setBlocksExerciseId(it, t) }; n += ids.size
            }
            b.setRefs.groupBy({ it.target }, { it.id }).forEach { (t, ids) ->
                ids.chunked(CHUNK).forEach { wDao.setSetsExerciseId(it, t) }; n += ids.size
            }
            b.routineRefs.groupBy({ it.target }, { it.id }).forEach { (t, ids) ->
                ids.chunked(CHUNK).forEach { rDao.setRoutineExercisesExerciseId(it, t) }; n += ids.size
            }
            if (b.stretches.isNotEmpty()) { sDao.upsertStretches(b.stretches); n += b.stretches.size }
            b.deletedStretchIds.forEach { sDao.deleteTombstone(it, StretchTombstone.KIND_STRETCH) }
            b.stretchItemRefs.groupBy({ it.target }, { it.id }).forEach { (t, ids) ->
                ids.chunked(CHUNK).forEach { sDao.setItemsStretchId(it, t) }; n += ids.size
            }
        }
        n
    }

    private companion object { const val CHUNK = 400 }
}
