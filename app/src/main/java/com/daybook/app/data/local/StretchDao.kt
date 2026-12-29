package com.daybook.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.daybook.app.data.model.Stretch
import com.daybook.app.data.model.StretchRoutine
import com.daybook.app.data.model.StretchRoutineItem
import com.daybook.app.data.model.StretchRun
import com.daybook.app.data.model.StretchTombstone
import kotlinx.coroutines.flow.Flow

/** DB v41. No foreign keys; callers wrap multi-table writes in `withTransaction`. */
@Dao
interface StretchDao {

    // ---- stretches
    @Query("SELECT * FROM stretches ORDER BY name COLLATE NOCASE ASC")
    fun observeStretches(): Flow<List<Stretch>>

    @Query("SELECT * FROM stretches ORDER BY name COLLATE NOCASE ASC")
    suspend fun getStretches(): List<Stretch>

    @Query("SELECT * FROM stretches WHERE id = :id")
    suspend fun getStretch(id: String): Stretch?

    @Query("SELECT * FROM stretches WHERE id IN (:ids)")
    suspend fun getStretchesByIds(ids: List<String>): List<Stretch>

    @Query("SELECT COUNT(*) FROM stretches")
    suspend fun stretchCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStretch(stretch: Stretch)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStretches(rows: List<Stretch>)

    /** Starter seeding: never overwrites an existing (possibly edited) row. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertStretchesIgnore(rows: List<Stretch>)

    @Query("DELETE FROM stretches WHERE id = :id")
    suspend fun deleteStretch(id: String)

    @Query("DELETE FROM stretches")
    suspend fun deleteAllStretches()

    // ---- routines
    @Query("SELECT * FROM stretch_routines ORDER BY name COLLATE NOCASE ASC")
    fun observeRoutines(): Flow<List<StretchRoutine>>

    @Query("SELECT * FROM stretch_routines ORDER BY name COLLATE NOCASE ASC")
    suspend fun getRoutines(): List<StretchRoutine>

    @Query("SELECT * FROM stretch_routines WHERE id = :id")
    suspend fun getRoutine(id: String): StretchRoutine?

    @Query("SELECT COUNT(*) FROM stretch_routines")
    suspend fun routineCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutine(routine: StretchRoutine)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRoutines(rows: List<StretchRoutine>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertRoutinesIgnore(rows: List<StretchRoutine>)

    @Query("DELETE FROM stretch_routines WHERE id = :id")
    suspend fun deleteRoutine(id: String)

    @Query("UPDATE stretch_routines SET updated_at = :now WHERE id IN (:ids)")
    suspend fun touchRoutines(ids: List<String>, now: Long)

    @Query("DELETE FROM stretch_routines")
    suspend fun deleteAllRoutines()

    // ---- routine items
    @Query("SELECT * FROM stretch_routine_items WHERE routine_id = :routineId ORDER BY order_index ASC")
    suspend fun getItems(routineId: String): List<StretchRoutineItem>

    @Query("SELECT * FROM stretch_routine_items WHERE routine_id = :routineId ORDER BY order_index ASC")
    fun observeItems(routineId: String): Flow<List<StretchRoutineItem>>

    @Query("SELECT * FROM stretch_routine_items ORDER BY routine_id, order_index ASC")
    suspend fun getAllItems(): List<StretchRoutineItem>

    @Query("SELECT * FROM stretch_routine_items ORDER BY routine_id, order_index ASC")
    fun observeAllItems(): Flow<List<StretchRoutineItem>>

    @Query("SELECT DISTINCT routine_id FROM stretch_routine_items WHERE stretch_id = :stretchId")
    suspend fun routineIdsUsingStretch(stretchId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertItems(rows: List<StretchRoutineItem>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertItemsIgnore(rows: List<StretchRoutineItem>)

    @Query("DELETE FROM stretch_routine_items WHERE routine_id = :routineId")
    suspend fun deleteItemsOfRoutine(routineId: String)

    @Query("DELETE FROM stretch_routine_items WHERE stretch_id = :stretchId")
    suspend fun deleteItemsOfStretch(stretchId: String)

    @Query("DELETE FROM stretch_routine_items")
    suspend fun deleteAllItems()

    // ---- runs
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRun(run: StretchRun)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertRuns(rows: List<StretchRun>)

    @Query("SELECT * FROM stretch_runs ORDER BY started_at DESC, id DESC")
    fun observeRuns(): Flow<List<StretchRun>>

    @Query("SELECT * FROM stretch_runs ORDER BY started_at ASC")
    suspend fun getAllRuns(): List<StretchRun>

    @Query("SELECT * FROM stretch_runs WHERE local_date = :date ORDER BY started_at ASC")
    suspend fun getRunsForDate(date: String): List<StretchRun>

    @Query("DELETE FROM stretch_runs WHERE id = :id")
    suspend fun deleteRun(id: String)

    @Query("DELETE FROM stretch_runs")
    suspend fun deleteAllRuns()

    /** S5 evictMonth: drop one local month of runs (they re-hydrate from the month doc). */
    @Query("DELETE FROM stretch_runs WHERE local_date >= :startYmd AND local_date <= :endYmd")
    suspend fun deleteRunsInLocalDateRange(startYmd: String, endYmd: String)

    // ---- tombstones
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTombstone(t: StretchTombstone)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTombstones(rows: List<StretchTombstone>)

    @Query("SELECT * FROM stretch_tombstones")
    suspend fun getTombstones(): List<StretchTombstone>

    @Query("SELECT id FROM stretch_tombstones")
    suspend fun tombstoneIds(): List<String>

    @Query("DELETE FROM stretch_tombstones WHERE id = :id AND kind = :kind")
    suspend fun deleteTombstone(id: String, kind: String)

    @Query("DELETE FROM stretch_tombstones")
    suspend fun deleteAllTombstones()

    // ---- library audit (merge/undo)
    @Query("SELECT id FROM stretch_routine_items WHERE stretch_id = :stretchId")
    suspend fun itemIdsForStretch(stretchId: String): List<String>

    @Query("UPDATE stretch_routine_items SET stretch_id = :toId WHERE id IN (:ids)")
    suspend fun setItemsStretchId(ids: List<String>, toId: String)
}
