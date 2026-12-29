package com.daybook.app.data

import android.content.Context
import androidx.room.withTransaction
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.data.model.StretchRun
import com.daybook.app.data.model.StretchTombstone
import com.daybook.app.stretch.StretchLibrary
import com.daybook.app.stretch.StretchLimits
import com.daybook.app.stretch.StretchStarters
import com.daybook.app.stretch.sync.StretchMerge
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** One routine slot as the editor / runner sees it: the item plus its resolved stretch (null = dangling). */
data class StretchRoutineSlot(val item: StretchRoutineItem, val stretch: Stretch?) {
    /** Prep for this slot: the per-item override, else the routine default. */
    fun prepSeconds(routine: StretchRoutine): Int = item.prepOverrideSeconds ?: routine.prepSeconds
}

data class StretchRoutineDetail(val routine: StretchRoutine, val slots: List<StretchRoutineSlot>)

/** Editor input for one slot: reference an existing library stretch, optionally override prep. */
data class StretchSlotInput(val stretchId: String, val prepOverrideSeconds: Int? = null)

/**
 * Stretches data layer (DB v41). Mutations that touch several tables run in one `withTransaction`;
 * deletes write a tombstone in the SAME transaction (S5 sync merge reads them).
 */
@Singleton
class StretchRepository @Inject constructor(
    private val database: AppDatabase,
    @ApplicationContext private val context: Context,
    val images: StretchImageStore,
) {
    private val dao get() = database.stretchDao()

    private val prefs by lazy { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }

    // ---------------------------------------------------------------- reusable library

    fun observeStretches(): Flow<List<Stretch>> = dao.observeStretches()

    suspend fun getStretches(): List<Stretch> = dao.getStretches()

    suspend fun getStretch(id: String): Stretch? = dao.getStretch(id)

    /** Create-on-the-go while building a routine: saved to the reusable library, id returned. */
    suspend fun createStretch(
        name: String, durationSeconds: Int, repeats: String? = null, notes: String? = null,
        now: Long = System.currentTimeMillis(),
    ): Stretch {
        val s = StretchLimits.sanitize(
            Stretch(
                id = UUID.randomUUID().toString(), name = name, durationSeconds = durationSeconds,
                repeats = repeats, notes = notes, createdAt = now, updatedAt = now,
            )
        )
        database.withTransaction {
            if (dao.stretchCount() >= StretchLimits.MAX_STRETCHES) throw IllegalStateException("Stretch library is full")
            dao.upsertStretch(s)
        }
        return s
    }

    /** Edit a library stretch; bumps its updatedAt and the updatedAt of every routine using it. */
    suspend fun updateStretch(
        id: String, name: String, durationSeconds: Int, repeats: String?, notes: String?,
        now: Long = System.currentTimeMillis(),
    ) {
        database.withTransaction {
            val old = dao.getStretch(id) ?: return@withTransaction
            dao.upsertStretch(
                StretchLimits.sanitize(
                    old.copy(name = name, durationSeconds = durationSeconds, repeats = repeats, notes = notes, updatedAt = now)
                )
            )
            val routineIds = dao.routineIdsUsingStretch(id)
            if (routineIds.isNotEmpty()) dao.touchRoutines(routineIds, now)
        }
    }

    /** Deletes the stretch and its routine items in ONE transaction, tombstones it, touches parents. */
    suspend fun deleteStretch(id: String, now: Long = System.currentTimeMillis()) {
        database.withTransaction {
            val parents = dao.routineIdsUsingStretch(id)
            dao.deleteItemsOfStretch(id)
            dao.deleteStretch(id)
            dao.upsertTombstone(StretchTombstone(id, StretchTombstone.KIND_STRETCH, now))
            if (parents.isNotEmpty()) dao.touchRoutines(parents, now)
        }
        images.deleteAll(id)
    }

    // ---------------------------------------------------------------- routines

    fun observeRoutines(): Flow<List<StretchRoutine>> = dao.observeRoutines()

    /** Routine + resolved ordered slots, live. Slots whose stretch was deleted carry stretch = null. */
    fun observeRoutineDetail(routineId: String): Flow<StretchRoutineDetail?> =
        combine(dao.observeRoutines(), dao.observeItems(routineId), dao.observeStretches()) { routines, items, stretches ->
            val routine = routines.firstOrNull { it.id == routineId } ?: return@combine null
            val byId = stretches.associateBy { it.id }
            StretchRoutineDetail(routine, items.map { StretchRoutineSlot(it, byId[it.stretchId]) })
        }

    suspend fun getRoutineDetail(routineId: String): StretchRoutineDetail? {
        val routine = dao.getRoutine(routineId) ?: return null
        val items = dao.getItems(routineId)
        val byId = dao.getStretchesByIds(items.map { it.stretchId }.distinct().chunked(900).flatten())
            .associateBy { it.id }
        return StretchRoutineDetail(routine, items.map { StretchRoutineSlot(it, byId[it.stretchId]) })
    }

    /**
     * Create or replace a routine. Items are replaced wholesale (delete + insert), in the order of
     * [slots]; order_index is reassigned 0..n-1 here so callers cannot produce gaps or duplicates.
     * Returns the routine id.
     */
    suspend fun saveRoutine(
        routineId: String?, name: String, prepSeconds: Int, slots: List<StretchSlotInput>,
        now: Long = System.currentTimeMillis(),
    ): String {
        val id = routineId ?: UUID.randomUUID().toString()
        database.withTransaction {
            val existing = dao.getRoutine(id)
            if (existing == null && dao.routineCount() >= StretchLimits.MAX_ROUTINES) {
                throw IllegalStateException("Too many routines")
            }
            val routine = StretchLimits.sanitize(
                StretchRoutine(
                    id = id, name = name, prepSeconds = prepSeconds,
                    createdAt = existing?.createdAt ?: now, updatedAt = now,
                )
            )
            val items = slots.take(StretchLimits.MAX_ITEMS_PER_ROUTINE).mapIndexed { i, slot ->
                StretchLimits.sanitize(
                    StretchRoutineItem(
                        id = UUID.randomUUID().toString(), routineId = id, stretchId = slot.stretchId,
                        orderIndex = i, prepOverrideSeconds = slot.prepOverrideSeconds,
                    )
                )
            }
            dao.upsertRoutine(routine)
            dao.deleteItemsOfRoutine(id)
            if (items.isNotEmpty()) dao.upsertItems(items)
        }
        return id
    }

    /** Deletes the routine and its items in one transaction and tombstones it. Past runs are kept. */
    suspend fun deleteRoutine(id: String, now: Long = System.currentTimeMillis()) {
        database.withTransaction {
            dao.deleteItemsOfRoutine(id)
            dao.deleteRoutine(id)
            dao.upsertTombstone(StretchTombstone(id, StretchTombstone.KIND_ROUTINE, now))
        }
    }

    // ---------------------------------------------------------------- runs

    fun observeRuns(): Flow<List<StretchRun>> = dao.observeRuns()

    suspend fun getRunsForDate(date: String): List<StretchRun> = dao.getRunsForDate(date)

    /** Idempotent by run id (REPLACE): a second Stop with the same id writes nothing new. */
    suspend fun recordRun(run: StretchRun) = dao.upsertRun(run.copy(routineName = run.routineName.take(StretchLimits.NAME_MAX)))

    /** M3: tombstoned in the same transaction so another device's month push cannot resurrect it. */
    suspend fun deleteRun(id: String) {
        database.withTransaction {
            dao.deleteRun(id)
            dao.upsertTombstone(
                StretchTombstone(StretchMerge.runTombstoneId(id), StretchTombstone.KIND_STRETCH, System.currentTimeMillis())
            )
        }
    }

    // ---------------------------------------------------------------- starters

    /**
     * Seeds the starter stretches and routine once per device. Idempotent (INSERT OR IGNORE, flag),
     * never re-seeds a tombstoned starter, and never seeds on a device that already holds stretch
     * data (pulled from sync, imported or user-made). Safe to call from the UI on every open.
     */
    suspend fun ensureStarters() {
        if (prefs.getBoolean(KEY_SEEDED, false)) return
        database.withTransaction {
            val plan = StretchStarters.plan(
                hasAnyStretchData = dao.stretchCount() > 0 || dao.routineCount() > 0,
                tombstonedIds = dao.tombstoneIds().toHashSet(),
            )
            if (!plan.isEmpty) {
                dao.insertStretchesIgnore(plan.stretches)
                dao.insertRoutinesIgnore(plan.routines)
                dao.insertItemsIgnore(plan.items)
            }
        }
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
    }

    /**
     * Adds the built-in exercise catalog ([StretchLibrary]) once per catalog version. A stretch is
     * created only if no library stretch has the same id or normalized name (and its id is not
     * tombstoned); bundled images are appended only when that exact image is not already there.
     * Existing stretches keep every field the user edited. Safe on every open.
     */
    suspend fun ensureLibrary() {
        if (prefs.getInt(KEY_LIB_VERSION, 0) >= StretchLibrary.VERSION) return
        val targets = LinkedHashMap<StretchLibrary.Entry, String>()
        database.withTransaction {
            val existing = dao.getStretches()
            val byId = existing.associateBy { it.id }
            val byName = LinkedHashMap<String, Stretch>()
            existing.forEach { byName.putIfAbsent(StretchLibrary.normalize(it.name), it) }
            val tombstoned = dao.tombstoneIds().toHashSet()
            var count = existing.size
            val toInsert = ArrayList<Stretch>()
            for (e in StretchLibrary.entries) {
                val match = byId[e.id] ?: byName[StretchLibrary.normalize(e.name)]
                if (match != null) { targets[e] = match.id; continue }
                if (e.id in tombstoned || count >= StretchLimits.MAX_STRETCHES) continue
                toInsert += StretchLimits.sanitize(
                    Stretch(
                        id = e.id, name = e.name, durationSeconds = e.durationSeconds, repeats = null, notes = e.notes,
                        isStarter = true, createdAt = StretchStarters.STARTER_EPOCH, updatedAt = StretchStarters.STARTER_EPOCH,
                    )
                )
                targets[e] = e.id
                count++
            }
            if (toInsert.isNotEmpty()) dao.insertStretchesIgnore(toInsert)
        }
        val assets = context.assets
        val base = System.currentTimeMillis()
        for ((entry, stretchId) in targets) {
            entry.images.forEachIndexed { i, name ->
                runCatching {
                    val bytes = assets.open("${StretchLibrary.ASSET_DIR}/$name.webp").use { it.readBytes() }
                    images.addRaw(stretchId, bytes, stamp = base + i)
                }
            }
        }
        prefs.edit().putInt(KEY_LIB_VERSION, StretchLibrary.VERSION).apply()
    }

    /** Sign-out wipe hook (S5 calls it with the table clear) so the next account seeds afresh. */
    fun resetSeedFlag() {
        prefs.edit().remove(KEY_SEEDED).remove(KEY_LIB_VERSION).apply()
        images.clearAll()
    }

    companion object {
        private const val PREFS = "stretch_prefs"
        const val KEY_SEEDED = "stretch_starters_seeded"
        const val KEY_LIB_VERSION = "stretch_library_version"
    }
}
