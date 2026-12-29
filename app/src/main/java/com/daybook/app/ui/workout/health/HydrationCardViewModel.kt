package com.daybook.app.ui.workout.health

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.util.safeLaunch
import com.daybook.app.util.stateInSafe
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

/**
 * Hydration lives on the Health tab now (was the Beast landing). Same logging semantics as before:
 * [com.daybook.app.data.hydration.HydrationRepository.setDay] sets the day's total;
 * `hydration_enabled` only gates the reminder, never this card.
 */
@HiltViewModel
class HydrationCardViewModel @Inject constructor(
    private val appSettingsRepo: AppSettingsRepository,
    private val hydrationRepository: com.daybook.app.data.hydration.HydrationRepository,
    private val occurrenceScheduler: com.daybook.app.data.OccurrenceScheduler,
    private val cloudSync: com.daybook.app.data.sync.CloudSyncRepository
) : ViewModel() {

    private val settingsFlow = appSettingsRepo.observeSettings()

    val hydrationGoalMl = settingsFlow.map { it.hydrationGoalMl }
        .distinctUntilChanged()
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), 2000)

    val hydrationUnit = settingsFlow.map { it.hydrationUnit }
        .distinctUntilChanged()
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), "L")

    /** Today's logged ml, re-keyed on the local date so it rolls over at midnight while visible. */
    val hydrationTodayMl = flow {
        while (true) {
            val today = LocalDate.now()
            emit(today)
            val nextMidnight = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
            kotlinx.coroutines.delay((nextMidnight - System.currentTimeMillis()).coerceIn(1_000L, 3_600_000L))
        }
    }.distinctUntilChanged()
        .flatMapLatest { hydrationRepository.observeDay(it) }
        .map { it?.amountMl ?: 0 }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Any day's logged ml — the past-day backfill dialog. */
    fun observeHydrationMl(date: LocalDate) = hydrationRepository.observeDay(date).map { it?.amountMl ?: 0 }

    fun setHydrationUnit(unit: String) = safeLaunch { appSettingsRepo.setHydrationUnit(unit) }

    /**
     * Saves [date]'s total. When the dialog was opened from a reminder notification, [occurrenceId]
     * also resolves that occurrence (mirrors RespondViewModel.logHydration). Same cloud-month
     * residency guard as HomeViewModel.logHydration so an evicted month is never written into.
     */
    fun logHydration(date: LocalDate, amountMl: Int, unit: String, occurrenceId: String? = null) = safeLaunch {
        val month = java.time.YearMonth.from(date).toString()
        if (!cloudSync.isMonthResident(month)) cloudSync.ensureMonthHydrated(month)
        if (!cloudSync.isMonthResident(month)) {
            post("That month isn't loaded yet — connect and retry.")
            return@safeLaunch
        }
        val result = hydrationRepository.setDay(date, amountMl)
        if (occurrenceId != null) {
            runCatching {
                occurrenceScheduler.logFoodMed(
                    occurrenceId, com.daybook.app.data.hydration.HydrationUnits.format(amountMl, unit)
                )
            }
        }
        post(
            when (result) {
                com.daybook.app.data.health.HealthConnectHydrationWriter.Result.WRITTEN -> "Saved · copied to Health Connect"
                com.daybook.app.data.health.HealthConnectHydrationWriter.Result.NO_PERMISSION ->
                    "Saved · allow Health Connect in Beast Mode settings to copy it there"
                com.daybook.app.data.health.HealthConnectHydrationWriter.Result.UNAVAILABLE -> "Saved"
                com.daybook.app.data.health.HealthConnectHydrationWriter.Result.FAILED ->
                    "Saved · couldn't write to Health Connect"
            }
        )
    }

    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()
    private val _token = MutableStateFlow(0)
    val token = _token.asStateFlow()

    private fun post(text: String) {
        _message.value = text
        _token.value++
    }
}
