package com.daybook.app.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.ItemSnoozeRepository
import com.daybook.app.data.local.AppDatabase
import com.daybook.app.data.model.HabitType
import com.daybook.app.data.model.ItemSnooze
import com.daybook.app.util.runCatchingCancellable
import com.daybook.app.util.safeLaunch
import com.daybook.app.util.stateInSafe
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/** One line of the "Snooze one reminder" list. [untilEpoch] is 0 when not snoozed. */
data class SnoozeRow(
    val id: String,
    val itemType: String,
    val label: String,
    val untilEpoch: Long
)

/**
 * Settings-only entry point for the per-item multi-day snooze (A2.4: no notification button, no
 * Home shortcut, no edit-form control). Lists every active habit and food/med task (the Hydration
 * reminder included) with its snooze state.
 */
@HiltViewModel
class ItemSnoozeViewModel @Inject constructor(
    private val db: AppDatabase,
    private val settingsRepository: AppSettingsRepository,
    private val repository: ItemSnoozeRepository
) : ViewModel() {

    private val minuteTick: Flow<Long> = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(60_000L)
        }
    }

    val rows: StateFlow<List<SnoozeRow>> = combine(
        db.habitDao().getActiveHabits(),
        db.foodMedTaskDao().getActiveTasks(),
        repository.observeAll(),
        settingsRepository.observeSettings().map { it.hydrationTaskId }.distinctUntilChanged(),
        minuteTick
    ) { habits, tasks, snoozes, hydrationId, now ->
        val active: Map<String, ItemSnooze> = snoozes.filter { it.untilEpoch > now }.associateBy { it.itemId }
        val habitRows = habits
            .filter { it.type != HabitType.STREAK }   // "Ongoing" habits never remind
            .map { SnoozeRow(it.id, ItemSnooze.TYPE_HABIT, it.title, active[it.id]?.untilEpoch ?: 0L) }
        val taskRows = tasks.map {
            val label = if (it.id == hydrationId) "Hydration reminder" else it.label
            SnoozeRow(it.id, ItemSnooze.TYPE_TASK, label, active[it.id]?.untilEpoch ?: 0L)
        }
        (habitRows + taskRows).sortedWith(compareBy({ it.untilEpoch == 0L }, { it.label.lowercase() }))
    }.stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun start(row: SnoozeRow, days: Int) = safeLaunch(Dispatchers.IO) {
        runCatchingCancellable {
            if (row.itemType == ItemSnooze.TYPE_HABIT) repository.startHabit(row.id, days)
            else repository.startTask(row.id, days)
        }
    }

    fun end(row: SnoozeRow) = safeLaunch(Dispatchers.IO) {
        runCatchingCancellable { repository.end(row.id) }
    }
}
