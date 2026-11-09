package com.daybook.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.daybook.app.data.model.ItemSnooze
import kotlinx.coroutines.flow.Flow

/** Device-local per-item multi-day snoozes (DB v40). Never synced or exported. */
@Dao
interface ItemSnoozeDao {
    @Query("SELECT * FROM item_snoozes")
    fun observeAll(): Flow<List<ItemSnooze>>

    @Query("SELECT * FROM item_snoozes")
    suspend fun getAll(): List<ItemSnooze>

    @Query("SELECT * FROM item_snoozes WHERE item_id = :itemId")
    suspend fun get(itemId: String): ItemSnooze?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snooze: ItemSnooze)

    @Query("DELETE FROM item_snoozes WHERE item_id = :itemId")
    suspend fun delete(itemId: String)

    @Query("DELETE FROM item_snoozes")
    suspend fun deleteAll()
}
