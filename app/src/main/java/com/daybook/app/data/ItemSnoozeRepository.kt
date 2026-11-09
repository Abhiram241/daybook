package com.daybook.app.data

import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.ItemSnooze
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Per-item multi-day snooze (DB v40). Device-local; started and ended from Settings only.
 * Start/end go through [OccurrenceScheduler], which clamps to 1..30 days, sweeps the elapsed slots
 * to SKIPPED, re-arms just that item and points the expiry worker at the next end.
 */
@Singleton
class ItemSnoozeRepository @Inject constructor(
    private val db: AppDatabase,
    private val scheduler: OccurrenceScheduler
) {
    fun observeAll(): Flow<List<ItemSnooze>> = db.itemSnoozeDao().observeAll()

    suspend fun startHabit(habitId: String, days: Int) =
        scheduler.startItemSnooze(habitId, ItemSnooze.TYPE_HABIT, days)

    suspend fun startTask(taskId: String, days: Int) =
        scheduler.startItemSnooze(taskId, ItemSnooze.TYPE_TASK, days)

    suspend fun end(itemId: String) = scheduler.endItemSnooze(itemId)
}
