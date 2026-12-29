package com.daybook.app.ui.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.ExportImportRepository
import com.daybook.app.data.HealthRepository
import com.daybook.app.data.WorkoutRepository
import com.daybook.app.data.health.HealthPermissions
import com.daybook.app.data.model.AppSettings
import com.daybook.app.data.sync.CloudSyncRepository
import com.daybook.app.data.workout.WorkoutFontPrefs
import com.daybook.app.data.workout.WorkoutThemePrefs
import com.daybook.app.ui.theme.DarkStyle
import com.daybook.app.ui.theme.LightStyle
import com.daybook.app.ui.theme.ThemeMode
import com.daybook.app.ui.theme.FontChoice
import com.daybook.app.util.BACKUP_IMPORT_MAX_BYTES
import com.daybook.app.util.StorageUtils
import com.daybook.app.util.isOverImportCap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.daybook.app.util.safeLaunch
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** A7 (§3.8.2) — Beast Mode's own settings screen. Four preferences, its own font choice, and a
 *  door. Round B (§7.4) adds one more `SettingsGroup`: Health Connect connect/disconnect, status,
 *  refresh, import-past-data, which-data-shared — plus a `Backup & data` sub-group for the Beast
 *  Mode JSON import (§7.5.1). */
@HiltViewModel
class WorkoutSettingsViewModel @Inject constructor(
    private val repo: AppSettingsRepository,
    private val fontPrefs: WorkoutFontPrefs,
    private val themePrefs: WorkoutThemePrefs,
    private val sleepCountPrefs: com.daybook.app.data.workout.SleepCountPrefs,
    private val healthRepository: HealthRepository,
    private val exportImportRepository: ExportImportRepository,
    private val storageUtils: StorageUtils,
    private val cloudSyncRepository: CloudSyncRepository,
    private val workoutRepository: WorkoutRepository
) : ViewModel() {

    val settings = repo.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AppSettings())

    /** Item 2 (BEAST_MODE_ROUND_2026-09-16_PLAN.md) — backs the "Fix exercise details" row and
     *  the conditional "Remind me about missing details" switch below it. */
    val exercisesNeedingDetailsCount = workoutRepository.observeExercisesNeedingDetailsCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun setExerciseDetailsPromptDismissed(v: Boolean) = safeLaunch { repo.setExerciseDetailsPromptDismissed(v) }

    /** `null` = "match the app's own font choice" (still bold — see [WorkoutFontPrefs]'s KDoc). */
    val fontChoice = fontPrefs.fontChoice

    fun setWeightUnit(v: String) = safeLaunch { repo.setWeightUnit(v) }
    fun setWorkoutAccentColor(v: String) = safeLaunch { repo.setWorkoutAccentColor(v) }
    /** Same theme (style + palette) as Settings > Appearance. */
    fun setThemeId(id: String) = safeLaunch { repo.setThemeId(id) }
    fun setRestTimerDefaultSeconds(v: Int) = safeLaunch { repo.setRestTimerDefaultSeconds(v) }
    /** Build 50 item 2 — the rest timer's alert tone, picked via the system ringtone picker. */
    fun setRestTimerSoundUri(v: String?) = safeLaunch { repo.setRestTimerSoundUri(v) }
    fun setShowOnToday(v: Boolean) = safeLaunch { repo.setWorkoutTodayCardEnabled(v) }
    /** Feature addition (post-A6) — the Add-Exercise picker's default active filter chip. */
    fun setDefaultExerciseGroup(v: String?) = safeLaunch { repo.setDefaultExerciseGroup(v) }
    fun setFontChoice(choice: FontChoice?) = fontPrefs.setFontChoice(choice)

    /** Beast Mode's own theme; every field `null` = same as the app. */
    val beastTheme = themePrefs.theme
    fun setBeastThemeMode(mode: ThemeMode?) = themePrefs.setThemeMode(mode)
    fun setBeastDarkStyle(style: DarkStyle) = themePrefs.setDarkStyle(style)
    fun setBeastLightStyle(style: LightStyle) = themePrefs.setLightStyle(style)

    /** "Count sleep hours on" — which date a night's hours count toward in Health totals. */
    val sleepCountDay = sleepCountPrefs.mode
    fun setSleepCountDay(mode: com.daybook.app.data.health.SleepCountDay) = sleepCountPrefs.setMode(mode)

    // ------------------------------------------------------------------- Round B (Health Connect)

    private val _healthGrantedCount = MutableStateFlow(0)
    private val _healthMissingLabels = MutableStateFlow<List<String>>(emptyList())
    private val _healthActionResult = MutableStateFlow<String?>(null)
    val healthActionResult = _healthActionResult.asStateFlow()
    // M5 fix — this used to be read straight off the repository's global last-PULL outcome
    // (`healthStatusIsFailure()`) to colour whatever the LAST ACTION's caption said, so e.g.
    // `importPastData()`'s `PermissionsMissing` message rendered green whenever the last
    // background pull happened to succeed, and a genuine success rendered red whenever it hadn't.
    // Now tracked per-action, right alongside `_healthActionResult`.
    private val _healthActionIsFailure = MutableStateFlow(false)
    val healthActionIsFailure = _healthActionIsFailure.asStateFlow()
    private val _healthIsBusy = MutableStateFlow(false)
    val healthIsBusy = _healthIsBusy.asStateFlow()

    // M5 fix — `healthStatusLine()`/`healthStatusIsFailure()` used to be plain functions called
    // straight out of composition (`WorkoutSettingsScreen.kt`), reading `SharedPreferences`
    // on the composition thread and never triggering recomposition on their own — the Status row
    // only ever refreshed as a side effect of some OTHER collected flow emitting, so a background
    // pull failure while the screen was open left it showing the previous success indefinitely.
    // Now genuine observable `StateFlow`s, refreshed on the same ticks
    // `refreshHealthPermissionState()` already runs on (init, post-refresh, post-permission-flow).
    private val _healthStatusLine = MutableStateFlow<String?>(null)
    val healthStatusLine = _healthStatusLine.asStateFlow()
    private val _healthStatusIsFailure = MutableStateFlow(false)
    val healthStatusIsFailure = _healthStatusIsFailure.asStateFlow()

    val healthGrantedCount = _healthGrantedCount.asStateFlow()
    val healthMissingLabels = _healthMissingLabels.asStateFlow()

    // Owner feedback round 2 (2026-09-20) — "Data source priority" settings section: one picker per
    // data point now (not one combined "Activity & vitals" picker), each populated on demand (only
    // when its sheet is actually opened — see `loadSourceCandidates`) via an unfiltered Health
    // Connect discovery read, not the old narrowed `activitySourceApps` CSV (that's what hid Mi
    // Fitness — see `HealthRepository.discoverSourcePackages`'s KDoc for the root cause).
    private val _sourceCandidates =
        MutableStateFlow<Map<com.daybook.app.data.health.HealthConnectReader.SourceField, List<String>>>(emptyMap())
    val sourceCandidates = _sourceCandidates.asStateFlow()

    init {
        refreshHealthPermissionState()
    }

    /** Called when a "Data source priority" picker sheet opens. Cheap (one on-demand Health
     *  Connect read, see [HealthRepository.discoverSourcePackages]'s KDoc) — never runs on a
     *  background sync. */
    fun loadSourceCandidates(field: com.daybook.app.data.health.HealthConnectReader.SourceField) = safeLaunch {
        val pkgs = healthRepository.discoverSourcePackages(field)
        _sourceCandidates.value = _sourceCandidates.value + (field to pkgs)
    }

    /** Owner feedback round 2 (2026-09-20) — one Health Connect source preference per data point,
     *  used by `HealthSourcePriority`/`HealthConnectReader` instead of naively summing every
     *  contributing app's records. `null` = "Auto". Changing one triggers the existing "Refresh
     *  now" pull path (not a second one) so the choice takes effect without waiting for the next
     *  automatic sync. */
    // Owner feedback round 3 (2026-09-20) — single-pick setters above replaced by ranked-list
    // setters. Saving triggers a full-history re-resolution (not just a delta refresh) so the new
    // priority applies to already-synced past days too, not just future syncs.
    fun setHealthSourceStepsRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceStepsRanked(ranked) }
    fun setHealthSourceDistanceRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceDistanceRanked(ranked) }
    fun setHealthSourceCaloriesRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceCaloriesRanked(ranked) }
    fun setHealthSourceHeartRateRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceHeartRateRanked(ranked) }
    fun setHealthSourceSpo2Ranked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceSpo2Ranked(ranked) }
    fun setHealthSourceHydrationRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceHydrationRanked(ranked) }
    fun setHealthSourceWeightRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceWeightRanked(ranked) }
    fun setHealthSourceNutritionRanked(ranked: List<String>) = saveRankedAndReresolve { repo.setHealthSourceNutritionRanked(ranked) }

    private var reresolveJob: kotlinx.coroutines.Job? = null

    /** BATT-001 fix — persist the choice immediately, but coalesce the full-history re-resolve: the
     *  ranked-source sheet calls the setters on every reorder/add/remove tap, and each tap used to
     *  start its own uncancellable pass over the entire stored history. Now a newer tap cancels the
     *  pending/in-flight pass and only the last one (after a short quiet period) actually runs. */
    private fun saveRankedAndReresolve(save: suspend () -> Unit) {
        safeLaunch {
            save()
            reresolveJob?.cancel()
            reresolveJob = safeLaunch {
                kotlinx.coroutines.delay(RERESOLVE_DEBOUNCE_MILLIS)
                reresolveSourceNow()
            }
        }
    }

    /** Same busy/result plumbing as [refreshHealthNow], but calls the full-history re-resolution
     *  instead of a delta pull — see `HealthRepository.reresolveSourcePreferences`'s KDoc. */
    private suspend fun reresolveSourceNow() {
        _healthIsBusy.value = true
        _healthActionResult.value = null
        _healthActionIsFailure.value = false
        try {
            when (val r = healthRepository.reresolveSourcePreferences()) {
                is HealthRepository.PullOutcome.Success -> {
                    _healthActionResult.value = "Source priority applied to your whole history."
                    _healthActionIsFailure.value = false
                }
                is HealthRepository.PullOutcome.Failure -> {
                    _healthActionResult.value = r.message
                    _healthActionIsFailure.value = true
                }
                HealthRepository.PullOutcome.PermissionsMissing -> {
                    _healthActionResult.value = "Daybook no longer has access to your health data. Tap Connect to share it again."
                    _healthActionIsFailure.value = true
                }
            }
        } finally {
            _healthIsBusy.value = false
            refreshHealthPermissionState()
        }
    }

    fun refreshHealthPermissionState() {
        safeLaunch {
            val granted = healthRepository.grantedPermissions()
            _healthGrantedCount.value = granted.size
            _healthMissingLabels.value = healthRepository.missingPermissions(granted)
                .mapNotNull { HealthPermissions.LABELS[it] }.sorted()
            _healthStatusLine.value = healthRepository.statusLine()
            _healthStatusIsFailure.value = healthRepository.statusIsFailure()
        }
    }

    fun initialHealthPermissionSet() = HealthPermissions.initialRequestSet()
    fun requestHealthPermissionsContract() = HealthPermissions.requestPermissionsContract()
    fun optionalHealthExtras() = HealthPermissions.optionalExtras()

    /** H6 fix — `optionalExtras()` was defined and exposed but had no call site anywhere, so
     *  `READ_HEALTH_DATA_HISTORY`/`READ_HEALTH_DATA_IN_BACKGROUND` were never actually requested
     *  from the OS. "Import my past data" now launches this consent sheet first (at most once,
     *  per `historyExtrasAlreadyRequested`) before running the import. */
    fun historyExtrasAlreadyRequested(): Boolean = healthRepository.historyExtrasAlreadyRequested()

    fun onExtrasPermissionFlowFinished() {
        healthRepository.markHistoryExtrasRequested()
        importHealthPastData()
    }

    fun refreshHealthNow() {
        safeLaunch {
            _healthIsBusy.value = true
            _healthActionResult.value = null
            _healthActionIsFailure.value = false
            try {
                when (val r = healthRepository.refreshNow()) {
                    is HealthRepository.PullOutcome.Success -> {
                        _healthActionResult.value = if (r.hasNewData) "Last updated just now." else "Up to date — nothing new from your band."
                        _healthActionIsFailure.value = false
                    }
                    is HealthRepository.PullOutcome.Failure -> {
                        _healthActionResult.value = r.message
                        _healthActionIsFailure.value = true
                    }
                    // H5 fix — used to blank the message; `pull()` also never called `setStatus`
                    // for this outcome, so the persisted Status row kept implying success days
                    // after access was revoked. `pull()` now sets it too; this mirrors the same
                    // copy so "Refresh now"'s own result caption isn't left blank.
                    HealthRepository.PullOutcome.PermissionsMissing -> {
                        _healthActionResult.value = "Daybook no longer has access to your health data. Tap Connect to share it again."
                        _healthActionIsFailure.value = true
                    }
                }
            } finally {
                _healthIsBusy.value = false
                refreshHealthPermissionState()
            }
        }
    }

    fun importHealthPastData() {
        safeLaunch {
            _healthIsBusy.value = true
            _healthActionResult.value = null
            _healthActionIsFailure.value = false
            try {
                when (val r = healthRepository.importPastData()) {
                    is HealthRepository.PullOutcome.Success -> {
                        _healthActionResult.value = "Import complete."
                        _healthActionIsFailure.value = false
                    }
                    is HealthRepository.PullOutcome.Failure -> {
                        _healthActionResult.value = r.message
                        _healthActionIsFailure.value = true
                    }
                    HealthRepository.PullOutcome.PermissionsMissing -> {
                        _healthActionResult.value = "Daybook can only see the last 30 days without access to your history."
                        _healthActionIsFailure.value = true
                    }
                }
            } finally {
                _healthIsBusy.value = false
                refreshHealthPermissionState()
            }
        }
    }

    fun onHealthPermissionFlowFinished(grantedOrEmpty: Set<String>) {
        if (grantedOrEmpty.isEmpty()) {
            _healthActionResult.value =
                "No health data was shared. You can tap Connect again any time, or choose which " +
                    "data to share in the Health Connect app."
        }
        refreshHealthPermissionState()
        refreshHealthNow()
    }

    // -------------------------------------------------------------- B5a: Beast Mode JSON import

    private val _beastImportResult = MutableStateFlow<String?>(null)
    val beastImportResult = _beastImportResult.asStateFlow()
    private val _isImportingBeast = MutableStateFlow(false)
    val isImportingBeast = _isImportingBeast.asStateFlow()

    fun importBeastModeFromUri(uri: android.net.Uri) {
        safeLaunch {
            _isImportingBeast.value = true
            _beastImportResult.value = null
            try {
                // F-036: shared 48 MiB cap (backups can carry photos) + bounded read so a provider
                // that reports no size cannot bypass it; disk read runs off Main.
                val size = withContext(Dispatchers.IO) { storageUtils.fileSizeBytes(uri) }
                if (isOverImportCap(size)) {
                    _beastImportResult.value = "That file is larger than 48 MB, too large to be a Daybook backup"
                    return@safeLaunch
                }
                val json = withContext(Dispatchers.IO) {
                    storageUtils.readTextCapped(uri, BACKUP_IMPORT_MAX_BYTES.toInt())
                }
                if (json.isNullOrBlank()) {
                    _beastImportResult.value = "Could not read the selected file, or it is larger than 48 MB"
                    return@safeLaunch
                }
                val result = exportImportRepository.importBeastModeBackup(json)
                _beastImportResult.value = if (result.success) {
                    cloudSyncRepository.finishImport(result.coveredMonths, fullReplace = false)
                    "Import successful: ${result.message ?: "Beast Mode data imported"}"
                } else {
                    "Import failed: ${result.message}"
                }
            } catch (t: Throwable) {
                _beastImportResult.value = "Import failed: ${t.message}"
            } finally {
                _isImportingBeast.value = false
            }
        }
    }
}

/** BATT-001 fix — quiet period before the full-history source re-resolve starts. */
private const val RERESOLVE_DEBOUNCE_MILLIS = 800L
