package com.daybook.app.ui.onboarding

import com.daybook.app.util.safeLaunch

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.FoodMedRepository
import com.daybook.app.data.HabitRepository
import com.daybook.app.data.HapticsPrefs
import com.daybook.app.data.OccurrenceScheduler
import com.daybook.app.data.model.FoodMedTask
import com.daybook.app.data.model.Habit
import com.daybook.app.data.model.HabitType
import com.daybook.app.data.model.TaskType
import com.daybook.app.ui.icons.Icons
import com.daybook.app.ui.theme.AppMode
import com.daybook.app.util.DateTimeUtils
import java.time.LocalTime
import java.util.UUID
import com.daybook.app.ui.theme.AccentColor
import com.daybook.app.ui.theme.DarkStyle
import com.daybook.app.ui.theme.DEFAULT_CORNER_SCALE
import com.daybook.app.ui.theme.FontChoice
import com.daybook.app.ui.theme.LightStyle
import com.daybook.app.ui.theme.canonicalThemeId
import com.daybook.app.ui.theme.DAYBOOK_DEFAULT_THEME_ID
import com.daybook.app.ui.theme.THEMES
import com.daybook.app.ui.theme.ThemeMode
import com.daybook.app.ui.theme.clampCornerScale
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import com.daybook.app.util.stateInSafe
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Interactive first-run flow. Core steps come first so a user can finish fast: Welcome (name,
 * only when none is known), Look, first habit, first intake, a notification-buttons explainer
 * with a tiny demo. Then four skippable "Discover" feature pages (Beast, Health Connect,
 * Reports, AI help; "Skip the rest of the tour" jumps to [WizardStep.Permissions]) and finally
 * the permissions step with the reason for each one.
 */
sealed class WizardStep {
    data object NameAsk : WizardStep()
    /** Theme + Daybook/Beast flavour with a live preview. */
    data object Look : WizardStep()
    data object FirstHabit : WizardStep()
    data object FirstIntake : WizardStep()
    /** Explains each notification button; tap one on a demo item to see the effect. */
    data object NotificationButtons : WizardStep()
    /** Discover page: Beast Mode. */
    data object DiscoverBeast : WizardStep()
    /** Discover page: Health Connect. */
    data object DiscoverHealth : WizardStep()
    /** Discover page: Reports and insights. */
    data object DiscoverReports : WizardStep()
    /** Discover page: AI help and bring-your-own key. */
    data object DiscoverAi : WizardStep()
    /** Why-first permission rows plus the optional Health Connect row. */
    data object Permissions : WizardStep()
}

/** Everything after the optional [WizardStep.NameAsk]; also the "Replay the tour" list. */
val OnboardingTourSteps: List<WizardStep> = listOf(
    WizardStep.Look,
    WizardStep.FirstHabit,
    WizardStep.FirstIntake,
    WizardStep.NotificationButtons,
    WizardStep.DiscoverBeast,
    WizardStep.DiscoverHealth,
    WizardStep.DiscoverReports,
    WizardStep.DiscoverAi,
    WizardStep.Permissions
)

/** The skippable feature pages ("Discover"). */
fun isDiscoverStep(step: WizardStep): Boolean = when (step) {
    WizardStep.DiscoverBeast, WizardStep.DiscoverHealth,
    WizardStep.DiscoverReports, WizardStep.DiscoverAi -> true
    else -> false
}

/** Pure: index "Skip the rest of the tour" jumps to (the Permissions step), or the last index. Tested. */
fun skipTourTarget(steps: List<WizardStep>): Int =
    steps.indexOf(WizardStep.Permissions).takeIf { it >= 0 } ?: (steps.size - 1).coerceAtLeast(0)

/** Short human name of a step, for the progress label and the Settings step-state viewer. */
fun wizardStepName(step: WizardStep): String = when (step) {
    WizardStep.NameAsk -> "Welcome"
    WizardStep.Look -> "Look"
    WizardStep.FirstHabit -> "First habit"
    WizardStep.FirstIntake -> "First intake"
    WizardStep.NotificationButtons -> "Notification buttons"
    WizardStep.DiscoverBeast -> "Beast Mode"
    WizardStep.DiscoverHealth -> "Health Connect"
    WizardStep.DiscoverReports -> "Reports"
    WizardStep.DiscoverAi -> "AI help"
    WizardStep.Permissions -> "Permissions"
}

enum class OnbKind { HABIT, INTAKE }
enum class OnbStatus { PENDING, DONE, SKIPPED, SNOOZED }

/**
 * One item created during onboarding. [time] is null for an untimed ("Anytime") habit. Real mode
 * also persists it; preview/replay keeps only this.
 */
data class OnbItem(
    val id: String,
    val title: String,
    val time: LocalTime?,
    val kind: OnbKind,
    val iconKey: String,
    val status: OnbStatus = OnbStatus.PENDING
)

data class OnbSuggestion(val label: String, val iconKey: String, val time: LocalTime, val intakeType: TaskType = TaskType.FOOD)

/** The Food / Medicine / Supplement selector of the intake step. Supplements are stored as MED. */
enum class IntakeKind(val label: String, val taskType: TaskType, val hint: String, val defaultIcon: String) {
    FOOD("Food", TaskType.FOOD, "e.g. Breakfast", Icons.MEAL),
    MEDICINE("Medicine", TaskType.MED, "e.g. Morning meds", Icons.MEDICATION),
    SUPPLEMENT("Supplement", TaskType.MED, "e.g. Vitamin D", Icons.VITAMINS)
}

val HabitSuggestions: List<OnbSuggestion> = listOf(
    OnbSuggestion("Drink water", Icons.WATER, LocalTime.of(10, 0)),
    OnbSuggestion("Stretch", Icons.RUN, LocalTime.of(7, 30)),
    OnbSuggestion("Read", Icons.BOOK, LocalTime.of(21, 0)),
    OnbSuggestion("Meditate", Icons.MEDITATE, LocalTime.of(7, 0))
)

/** Suggestion chips for each [IntakeKind]. */
fun intakeSuggestions(kind: IntakeKind): List<OnbSuggestion> = when (kind) {
    IntakeKind.FOOD -> listOf(
        OnbSuggestion("Breakfast", Icons.BREAKFAST, LocalTime.of(8, 0), TaskType.FOOD),
        OnbSuggestion("Lunch", Icons.LUNCH, LocalTime.of(13, 0), TaskType.FOOD),
        OnbSuggestion("Dinner", Icons.DINNER, LocalTime.of(19, 30), TaskType.FOOD),
        OnbSuggestion("Snack", Icons.SNACK, LocalTime.of(16, 30), TaskType.FOOD)
    )
    IntakeKind.MEDICINE -> listOf(
        OnbSuggestion("Morning meds", Icons.MEDICATION, LocalTime.of(8, 0), TaskType.MED),
        OnbSuggestion("After-food meds", Icons.PILL, LocalTime.of(14, 0), TaskType.MED)
    )
    IntakeKind.SUPPLEMENT -> listOf(
        OnbSuggestion("Vitamin D", Icons.VITAMINS, LocalTime.of(9, 0), TaskType.MED),
        OnbSuggestion("Omega-3", Icons.VITAMINS, LocalTime.of(9, 30), TaskType.MED),
        OnbSuggestion("Protein", Icons.VITAMINS, LocalTime.of(17, 0), TaskType.MED)
    )
}

val IntakeSuggestions: List<OnbSuggestion> = IntakeKind.entries.flatMap { intakeSuggestions(it) }

/** Pure: append [item] (ignored when the title is blank), keeping the list ordered by time. Tested. */
fun addOnbItem(items: List<OnbItem>, item: OnbItem): List<OnbItem> =
    if (item.title.isBlank()) items else (items + item).sortedWith(compareBy<OnbItem, LocalTime?>(nullsLast()) { it.time })

/** Pure: set one item's status. Tested. */
fun replyOnbItem(items: List<OnbItem>, id: String, status: OnbStatus): List<OnbItem> =
    items.map { if (it.id == id) it.copy(status = status) else it }

/** Snapshot of the running wizard, observed by Settings > About > Onboarding test tools. */
data class WizardSnapshot(val mode: String, val index: Int, val names: List<String>)

/** Process-wide latest wizard state (null when no wizard is composed). Debug/test aid only. */
object OnboardingStateTracker {
    private val _state = MutableStateFlow<WizardSnapshot?>(null)
    val state: StateFlow<WizardSnapshot?> = _state.asStateFlow()
    internal fun publish(s: WizardSnapshot?) { _state.value = s }
}

/**
 * The step list for this wizard session: [WizardStep.NameAsk] is included only when no name
 * could be silently derived from the Google profile. Pure — see `WizardStepTest`.
 */
fun buildWizardSteps(hasAutoDerivedName: Boolean): List<WizardStep> =
    (if (hasAutoDerivedName) emptyList() else listOf(WizardStep.NameAsk)) + OnboardingTourSteps
/**
 * Phase 3 — whether calling `next()` from [currentStep] (0-based, out of [stepCount] total steps)
 * should end the wizard (true, already on the last step) or merely advance it (false). Pure —
 * see `WizardStepTest`.
 */
fun isLastWizardStep(currentStep: Int, stepCount: Int): Boolean = currentStep >= stepCount - 1

/**
 * v0.5.5 Phase 7 — the name to persist silently on first sign-in, or null when none is known (in
 * which case the gate shows the name-entry screen). `restoredUserName` is always "" today
 * (sub-decision c: no backup carries `userName`); it is kept as a first-class parameter so adding
 * it to the wire model later is a one-line change. Pure — see `DeriveOnboardingNameTest`.
 */
fun deriveOnboardingName(displayName: String?, restoredUserName: String?): String? =
    restoredUserName?.trim()?.takeIf { it.isNotBlank() }
        ?: displayName?.trim()?.takeIf { it.isNotBlank() }

/**
 * v0.5.5 Phase 7 — the fire-once guard for [OnboardingViewModel.completeOnboarding]: skip a
 * (re)entry while a persist is already in flight or onboarding is already marked complete. Pure —
 * see `DeriveOnboardingNameTest`.
 */
fun shouldSkipCompleteOnboarding(isLoading: Boolean, completed: Boolean?): Boolean =
    isLoading || completed == true

/**
 * D4 / LD9 — true when the account already has habit or intake data, in which case the closing
 * onboarding step must not offer "Create your first habit". Pure — see `HasExistingDataTest`.
 */
fun hasExistingData(habitCount: Int, intakeCount: Int): Boolean = habitCount + intakeCount > 0

@HiltViewModel
class OnboardingViewModel @Inject constructor(
    private val settingsRepository: AppSettingsRepository,
    private val habitRepository: HabitRepository,
    private val foodMedRepository: FoodMedRepository,
    private val hapticsPrefs: HapticsPrefs,
    private val occurrenceScheduler: OccurrenceScheduler
) : ViewModel() {
    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    /**
     * `null` until the persisted settings row has been read once (L1). The UI must render a
     * neutral splash while this is null instead of assuming "not onboarded" — assuming false
     * made the name-entry screen flash on every launch.
     */
    private val _onboardingCompleted = MutableStateFlow<Boolean?>(null)
    val onboardingCompleted: StateFlow<Boolean?> = _onboardingCompleted.asStateFlow()

    // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 3 (D2) — the old `_autoCompleteFailed` flag (and the
    // silent, pre-tour `completeOnboarding` call it guarded against) is gone: `completeOnboarding`
    // is now only ever invoked from the wizard's Next/Skip actions (see `next`/`skip` below), so
    // there is no more "blank splash forever if the silent persist fails" case to fall back from.
    // A failure there still surfaces via [errorMessage] exactly as it always has.

    // ---- Phase 3 wizard state ----

    private var configured = false

    /** UX overhaul item 1 — true when the wizard is the "Replay the tour" re-run from About &
     *  help: the step list is tour-only (no NameAsk), the closing button reads "Done" and just
     *  pops back, and `onboardingCompleted` is never touched. */
    private val _reviewMode = MutableStateFlow(false)
    val reviewMode: StateFlow<Boolean> = _reviewMode.asStateFlow()

    /** True for the full-flow preview from Settings: every step shows, nothing is persisted. */
    private val _previewMode = MutableStateFlow(false)
    val previewMode: StateFlow<Boolean> = _previewMode.asStateFlow()

    /** Empty until [configure]/[configureReview]/[configurePreview] runs, so the screen can show
     *  a neutral background instead of flashing a NameAsk first frame (replay used to do that). */
    private val _steps = MutableStateFlow<List<WizardStep>>(emptyList())
    val steps: StateFlow<List<WizardStep>> = _steps.asStateFlow()

    private val _currentStep = MutableStateFlow(0)
    val currentStep: StateFlow<Int> = _currentStep.asStateFlow()

    private var originalThemeIds: Map<AppMode, String>? = null
    private val touchedModes = mutableSetOf<AppMode>()

    /** Items created in this session. Real first-run also persists them; preview/replay never does. */
    private val _items = MutableStateFlow<List<OnbItem>>(emptyList())
    val items: StateFlow<List<OnbItem>> = _items.asStateFlow()

    private fun rememberOriginalThemes() {
        safeLaunch {
            originalThemeIds = runCatching {
                AppMode.entries.associateWith { settingsRepository.observeThemeId(it).first() }
            }.getOrNull()
        }
    }

    fun addHabit(title: String, time: LocalTime?, iconKey: String) {
        val t = title.trim()
        if (t.isBlank()) return
        val item = OnbItem(UUID.randomUUID().toString(), t, time, OnbKind.HABIT, iconKey)
        _items.value = addOnbItem(_items.value, item)
        if (!persists) return
        safeLaunch {
            try {
                val habit = Habit(
                    id = item.id, title = t, iconKey = iconKey,
                    // Same as the Add Habit form for an untimed habit: empty times list.
                    timesJson = DateTimeUtils.timesToJson(listOfNotNull(time)),
                    activeDaysJson = "", type = HabitType.INDIVIDUAL
                )
                habitRepository.save(habit)
                occurrenceScheduler.syncHabit(habit.id)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Exception) {
                _errorMessage.value = "Could not save habit: ${e.message}"
            }
        }
    }

    fun addIntake(title: String, time: LocalTime, iconKey: String, type: TaskType) {
        val t = title.trim()
        if (t.isBlank()) return
        val item = OnbItem(UUID.randomUUID().toString(), t, time, OnbKind.INTAKE, iconKey)
        _items.value = addOnbItem(_items.value, item)
        if (!persists) return
        safeLaunch {
            try {
                val task = FoodMedTask(
                    id = item.id, label = t, type = type, iconKey = iconKey,
                    timesJson = DateTimeUtils.timesToJson(listOf(time)),
                    activeDaysJson = ""
                )
                foodMedRepository.save(task)
                occurrenceScheduler.syncTask(task.id)
            } catch (c: kotlinx.coroutines.CancellationException) {
                throw c
            } catch (e: Exception) {
                _errorMessage.value = "Could not save reminder: ${e.message}"
            }
        }
    }

    /** Mock-notification action: only changes the in-memory item (teaches the buttons). */
    fun reply(id: String, status: OnbStatus) { _items.value = replyOnbItem(_items.value, id, status) }

    private fun publish() {
        val list = _steps.value
        if (list.isEmpty()) { OnboardingStateTracker.publish(null); return }
        val mode = when { _previewMode.value -> "preview"; _reviewMode.value -> "tour"; else -> "first run" }
        OnboardingStateTracker.publish(WizardSnapshot(mode, _currentStep.value, list.map(::wizardStepName)))
    }

    override fun onCleared() {
        OnboardingStateTracker.publish(null)
        super.onCleared()
    }

    private val _nameInput = MutableStateFlow("")
    val nameInput: StateFlow<String> = _nameInput.asStateFlow()

    fun onNameInputChange(value: String) { _nameInput.value = value }

    /**
     * Configures the wizard for this session: [derivedName] non-null means a name was already
     * silently derived from the Google profile (D2) — the step list skips [WizardStep.NameAsk]
     * and [nameInput] is pre-seeded with it; null means the wizard opens on the name field.
     * Idempotent — a second call (e.g. from a `LaunchedEffect` re-running on recomposition) is a
     * no-op so a wizard already in progress never has its step list or position reset out from
     * under the user.
     */
    fun configure(derivedName: String?) {
        if (configured) return
        configured = true
        _steps.value = buildWizardSteps(hasAutoDerivedName = derivedName != null)
        if (derivedName != null) _nameInput.value = derivedName
        publish()
    }

    /**
     * UX overhaul item 1 — configure the wizard as the read-only "Replay the tour" re-run:
     * the tour-only step list (no [WizardStep.NameAsk]), position reset to the start. Idempotent.
     * `onboardingCompleted` is never read or written in this mode.
     */
    fun configureReview() {
        if (configured) return
        configured = true
        _reviewMode.value = true
        _steps.value = OnboardingTourSteps
        _currentStep.value = 0
        rememberOriginalThemes()
        publish()
    }

    /**
     * Full flow (name, theme, tour, permissions, ready) exactly as a fresh install sees it, but
     * non-persisting: name, completed flag and theme-seen flag are never written. The theme the
     * user had on entry is restored by [restorePreviewTheme] since the picker applies live.
     */
    fun configurePreview() {
        if (configured) return
        configured = true
        _previewMode.value = true
        _steps.value = buildWizardSteps(hasAutoDerivedName = false)
        _currentStep.value = 0
        rememberOriginalThemes()
        publish()
    }

    /** Puts back the themes that were active before a replay/preview started (picker applies live). */
    fun restorePreviewTheme() {
        if (!persists) {
            val orig = originalThemeIds ?: return
            originalThemeIds = null
            val modes = touchedModes.toList()
            touchedModes.clear()
            viewModelScope.launch { modes.forEach { m -> orig[m]?.let { settingsRepository.setThemeId(m, it) } } }
        }
    }

    /** Steps back one card. No-op on the first step. */
    fun back() {
        if (_currentStep.value > 0) { _currentStep.value -= 1; publish() }
    }

    private val persists: Boolean get() = !_reviewMode.value && !_previewMode.value

    /**
     * Advances the wizard, or — from the last step — ends it via [completeOnboarding]. In review
     * mode the last step is a no-op here: the screen pops back via its own exit callback, and
     * `onboardingCompleted` / the stored name are never touched.
     */
    fun next() {
        if (isLastWizardStep(_currentStep.value, _steps.value.size)) {
            if (persists) completeOnboarding(_nameInput.value)
        } else {
            _currentStep.value += 1
            publish()
        }
    }

    /** "Skip the rest of the tour": jumps to the Permissions step. */
    fun skipTour() {
        val target = skipTourTarget(_steps.value)
        if (target > _currentStep.value) { _currentStep.value = target; publish() }
    }

    /** Ends the wizard immediately, from any step, with whatever name is currently known. */
    fun skip() {
        if (persists) completeOnboarding(_nameInput.value)
    }

    /** Theme redesign — the active theme id (palette id or "system"); old values resolve to the default. */
    val themeId: StateFlow<String> = settingsRepository.observeSettings()
        .map { canonicalThemeId(it.themeId) }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), DAYBOOK_DEFAULT_THEME_ID)

    /** True once the one-time theme popup has been shown. Starts true so it never flashes before the DB loads. */
    val themeOnboardingSeen: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.themeOnboardingSeen }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    fun setThemeMode(mode: ThemeMode) { viewModelScope.launch { settingsRepository.setThemeMode(mode.storageKey) } }
    fun setThemeId(id: String) { viewModelScope.launch { settingsRepository.setThemeId(id) } }

    /** The palette id for each mode, so the Look step can edit Daybook and Beast independently. */
    val beastThemeId: StateFlow<String> = settingsRepository.observeThemeId(AppMode.Beast)
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), com.daybook.app.ui.theme.BEAST_DEFAULT_THEME_ID)

    fun setThemeId(mode: AppMode, id: String) {
        touchedModes.add(mode)
        viewModelScope.launch { settingsRepository.setThemeId(mode, id) }
    }
    fun setThemeOnboardingSeen(seen: Boolean = true) { viewModelScope.launch { settingsRepository.setThemeOnboardingSeen(seen) } }

    /** Drives the app-wide accent; re-emits whenever the setting changes. */
    val accentColor: StateFlow<AccentColor> = settingsRepository.observeSettings()
        .map { it.accentColor }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccentColor.DEFAULT)

    /** Drives the app-wide typeface; live even before onboarding completes (same shape as [accentColor]). */
    val fontChoice: StateFlow<FontChoice> = settingsRepository.observeSettings()
        .map { FontChoice.fromKeyOrDefault(it.fontChoice) }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), FontChoice.DEFAULT)

    /** rec 4 — the app-wide reduce-motion preference, fed to [com.daybook.app.ui.theme.DaybookTheme]. */
    val reduceMotion: StateFlow<Boolean> = settingsRepository.observeSettings()
        .map { it.reduceMotion }
        .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** Settings > Appearance > Feel — the app-wide "Vibration / Haptics" preference, fed to
     *  [com.daybook.app.ui.theme.DaybookTheme]. SharedPreferences-backed (see [HapticsPrefs]),
     *  not Room — already the correct current value on first read, so it's exposed directly. */
    val hapticsEnabled: StateFlow<Boolean> = hapticsPrefs.hapticsEnabled

    /**
     * UX overhaul item 4 — the app-wide theme mode, fed to [com.daybook.app.ui.theme.DaybookTheme].
     * The initial value comes from the SharedPreferences mirror (read synchronously), so the very
     * first composition in `MainActivity.setContent` is already the correct theme — zero flash.
     */
    val themeMode: StateFlow<ThemeMode> = settingsRepository.observeSettings()
        .onEach { settingsRepository.syncThemeMirrors(it) }
        .map { ThemeMode.fromKeyOrDefault(it.themeMode) }
        .stateInSafe(
            viewModelScope,
            SharingStarted.Eagerly,
            ThemeMode.fromKeyOrDefault(settingsRepository.readThemeModeMirror())
        )

    /**
     * UX refinement round — the dark/light background style + corner-radius scale, fed to
     * [com.daybook.app.ui.theme.DaybookTheme]. Same zero-flash shape as [themeMode]: seeded
     * `Eagerly` from the SharedPreferences mirror.
     */
    val darkStyle: StateFlow<DarkStyle> = settingsRepository.observeSettings()
        .map { DarkStyle.fromKeyOrDefault(it.darkStyle) }
        .stateInSafe(
            viewModelScope,
            SharingStarted.Eagerly,
            DarkStyle.fromKeyOrDefault(settingsRepository.readDarkStyleMirror())
        )

    val lightStyle: StateFlow<LightStyle> = settingsRepository.observeSettings()
        .map { LightStyle.fromKeyOrDefault(it.lightStyle) }
        .stateInSafe(
            viewModelScope,
            SharingStarted.Eagerly,
            LightStyle.fromKeyOrDefault(settingsRepository.readLightStyleMirror())
        )

    val cornerScale: StateFlow<Float> = settingsRepository.observeSettings()
        .map { clampCornerScale(it.cornerScale) }
        .stateInSafe(
            viewModelScope,
            SharingStarted.Eagerly,
            clampCornerScale(settingsRepository.readCornerScaleMirror())
        )

    /** rec 7 — the ordered CSV of visible bottom-nav route ids. */
    val navTabs: StateFlow<String> = settingsRepository.observeSettings()
        .map { it.navTabs }
        .stateInSafe(viewModelScope, SharingStarted.Eagerly, "home,routines,foodmed")

    /** rec 7 — the route id the app opens on at cold start. */
    val defaultLandingTab: StateFlow<String> = settingsRepository.observeSettings()
        .map { it.defaultLandingTab }
        .stateInSafe(viewModelScope, SharingStarted.Eagerly, "home")

    /**
     * D4 / LD9 — whether the account already has habit or intake data, so the closing
     * onboarding step can hide "Create your first habit" for a returning user whose cloud
     * bootstrap has restored their rows. `null` = the two row-count Flows have not emitted yet
     * — never seeded `false`, so the link can never flash for a returning user while the
     * bootstrap is still in flight (LD9).
     */
    val hasExistingData: StateFlow<Boolean?> =
        combine(
            habitRepository.observeAllHabits(),
            foodMedRepository.observeAllTasks()
        ) { h, i -> hasExistingData(h.size, i.size) }
            .stateInSafe(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    init {
        checkOnboardingStatus()
    }

    private fun checkOnboardingStatus() {
        safeLaunch {
            _onboardingCompleted.value = runCatching {
                settingsRepository.getSettings().onboardingCompleted
            }.getOrDefault(false)
        }
    }

    fun completeOnboarding(name: String) {
        // v0.5.5 Phase 7 / LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 3 — fire-once guard: called from
        // both `next()` (last step) and `skip()` (any step), and either can be double-tapped
        // during a slow persist.
        if (shouldSkipCompleteOnboarding(_isLoading.value, _onboardingCompleted.value)) return
        safeLaunch {
            _isLoading.value = true
            _errorMessage.value = null
            try {
                settingsRepository.setUserName(name.trim())
                settingsRepository.setOnboardingCompleted(true)
                // The wizard's own theme step replaces the one-time "Pick a look" sheet; without
                // this a fresh install saw both (sheet re-popped on the Today screen).
                settingsRepository.setThemeOnboardingSeen(true)
                _onboardingCompleted.value = true
            } catch (e: Exception) {
                _errorMessage.value = "Failed to complete onboarding: ${e.message}"
            } finally {
                _isLoading.value = false
            }
        }
    }
}