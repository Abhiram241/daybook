package com.daybook.app.ui

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.core.tween
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.core.FastOutSlowInEasing
import com.daybook.app.ui.theme.Motion
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.vectorResource
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.daybook.app.R
import com.daybook.app.data.AppSettingsRepository
import com.daybook.app.data.OccurrenceScheduler
import com.daybook.app.data.auth.AuthRepository
import com.daybook.app.data.auth.AuthState
import com.daybook.app.data.lock.AppLockRepository
import com.daybook.app.ui.components.DaybookAlertDialog
import com.daybook.app.ui.components.DaybookScaffold
import com.daybook.app.ui.components.NavItemSpec
import com.daybook.app.ui.detail.DetailScreen
import com.daybook.app.ui.foodmed.AddFoodMedScreen
import com.daybook.app.ui.foodmed.EditFoodMedScreen
import com.daybook.app.ui.foodmed.FoodMedScreen
import com.daybook.app.ui.account.SignInGateScreen
import com.daybook.app.ui.home.HomeScreen
import com.daybook.app.ui.lock.AppLockSettingsScreen
import com.daybook.app.ui.lock.LockScreen
import com.daybook.app.ui.onboarding.OnboardingScreen
import com.daybook.app.ui.onboarding.OnboardingViewModel
import com.daybook.app.ui.routines.AddHabitScreen
import com.daybook.app.ui.routines.EditHabitScreen
import com.daybook.app.ui.routines.RoutinesScreen
import com.daybook.app.ui.settings.AppearanceSettingsScreen
import com.daybook.app.ui.settings.DataSettingsScreen
import com.daybook.app.ui.settings.NotificationSettingsScreen
import com.daybook.app.ui.settings.SettingsScreen
import com.daybook.app.ui.settings.TodayCalendarSettingsScreen
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.DaybookText
import com.daybook.app.ui.theme.DaybookTheme
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.LocalOnAccent
import com.daybook.app.ui.theme.onAccentInk
import com.daybook.app.ui.workout.WorkoutRoutes
import com.daybook.app.ui.workout.AddExerciseScreen
import com.daybook.app.ui.workout.ExerciseFormScreen
import com.daybook.app.ui.workout.ExerciseReviewScreen
import com.daybook.app.ui.workout.RoutineEditScreen
import com.daybook.app.ui.workout.WorkoutDetailScreen
import com.daybook.app.ui.workout.WorkoutHistoryScreen
import com.daybook.app.ui.workout.WorkoutHomeScreen
import com.daybook.app.ui.workout.WorkoutSessionScreen
import com.daybook.app.ui.workout.WorkoutSettingsScreen
import com.daybook.app.ui.components.NavCoachMark
import com.daybook.app.util.notification.NotificationUtils
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * v0.5.1 §K: extends `FragmentActivity`, not `ComponentActivity`. `BiometricPrompt`'s constructor
 * takes a `FragmentActivity`, and `ComponentActivity` is its superclass, so nothing else moves:
 * `@AndroidEntryPoint` and `by viewModels()` still work (Hilt supports both), `setContent` still
 * works (it is an extension on `ComponentActivity`), `onNewIntent` / the notification deep link are
 * unchanged, and `WindowCompat.setDecorFitsSystemWindows` / insets behave identically. The only new
 * plumbing is a `FragmentManager`, which the biometric prompt needs and nothing else touches.
 */
@AndroidEntryPoint
class MainActivity : FragmentActivity() {

    private val onboardingViewModel: OnboardingViewModel by viewModels()

    /** Set in setContent once the notification launcher exists; shared by the first-run gate and
     *  the replay/preview routes so the primer's Allow buttons work in every mode. */
    private var onboardingAllowNotifications: () -> Unit = {}

    private fun onboardingAllowExactAlarms() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName"))
                )
            }
        }
    }

    private fun onboardingAllowBattery() {
        runCatching {
            startActivity(
                Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))
            )
        }
    }

    @Inject lateinit var occurrenceScheduler: OccurrenceScheduler
    @Inject lateinit var appSettingsRepository: AppSettingsRepository
    @Inject lateinit var cloudSyncRepository: com.daybook.app.data.sync.CloudSyncRepository
    @Inject lateinit var authRepository: AuthRepository
    @Inject lateinit var appLockRepository: AppLockRepository
    @Inject lateinit var workoutFontPrefs: com.daybook.app.data.workout.WorkoutFontPrefs
    @Inject lateinit var workoutThemePrefs: com.daybook.app.data.workout.WorkoutThemePrefs
    @Inject lateinit var glassPrefs: com.daybook.app.data.GlassPrefs
    @Inject lateinit var healthRepository: com.daybook.app.data.HealthRepository
    @Inject lateinit var workoutRepository: com.daybook.app.data.WorkoutRepository
    // Stretches (S4): process-wide run state, and a counter bumped when the ongoing-notification
    // tap (EXTRA_OPEN_RUNNER) asks to bring the runner screen back.
    @Inject lateinit var stretchSession: com.daybook.app.stretch.android.StretchSession
    private val openStretchRunner = MutableStateFlow(0)

    private companion object {
        /** Battery fix (finding #4) — see the warm-up call in [onCreate] for why this moved out of
         *  DaybookApplication.onCreate(). Guards against redoing it for a second MainActivity
         *  instance in the same process (a config change, or task recreation). */
        val exerciseCatalogWarmed = java.util.concurrent.atomic.AtomicBoolean(false)
    }

    /** (occurrenceId, isHabit) from a tapped notification, consumed once by [MainApp]. */
    private val deepLinkOccurrence = MutableStateFlow<Pair<String, Boolean>?>(null)
    // Plan §7.2.4 — a tapped hydration reminder: the occurrence id, consumed by Beast's landing page.
    private val deepLinkHydration = MutableStateFlow<String?>(null)

    /** UX overhaul item 1 — set by onboarding's "Create your first habit" link; [MainApp]
     *  navigates to Add Habit once it mounts, then clears it. */
    private val pendingOpenAddHabit = MutableStateFlow(false)

    /**
     * Bug fix (post-A6) — the Add-Exercise picker's result, for whichever screen navigated to it
     * (the live session or the routine editor). §3.6.6's original design routed this through the
     * PREVIOUS `NavBackStackEntry`'s own `SavedStateHandle`, observed from inside each consumer's
     * `ViewModel` — on-device testing found that path unreliable (tapping a row popped back to
     * the session with nothing added: the write to `previousBackStackEntry?.savedStateHandle`
     * was not reaching the still-alive `WorkoutSessionViewModel`'s collector in practice, most
     * likely a `NavBackStackEntry` timing/identity subtlety around an immediate
     * set-then-`popBackStack()`). Replaced with the exact same proven mechanism this file already
     * uses for the notification deep link (`deepLinkOccurrence` above): a plain
     * `MutableStateFlow` on the Activity, set by the picker and consumed by a `LaunchedEffect` in
     * whichever destination is current after the pop — no `NavBackStackEntry` indirection at all.
     */
    private val pickedExerciseId = MutableStateFlow<List<String>?>(null)

    @android.annotation.SuppressLint("NewApi") // display read is inside runCatching (API 30+ getter)
    override fun onCreate(savedInstanceState: Bundle?) {
        // Must precede super.onCreate: swaps the Splash launch theme for postSplashScreenTheme.
        // The system splash is held until the gate has settled (auth + onboarding flag; theme is
        // seeded synchronously from prefs mirrors), with a hard cap so it can never hang.
        val splash = installSplashScreen()
        splash.setKeepOnScreenCondition { !launchGateReady }
        splash.setOnExitAnimationListener { provider ->
            val v = provider.view
            v.animate().alpha(0f).setDuration(220L).withEndAction { provider.remove() }.start()
        }
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ launchGateReady = true }, 1500L)
        super.onCreate(savedInstanceState)
        // UX overhaul item 4 — pick the Activity window background synchronously (before
        // setContent) from the theme_mode SharedPreferences mirror, so the pre-inflate splash
        // matches the chosen theme and there is no dark/light flash on cold start.
        applyWindowTheme()
        WindowCompat.setDecorFitsSystemWindows(window, false)
        readDeepLink(intent)

        // Battery fix (finding #4) — warms the exercise catalog (the ~1 MB RepDB JSON parse + the
        // one-time rename/addition/dedupe pass) here instead of DaybookApplication.onCreate(), so a
        // process woken only to service a reminder alarm (no Activity ever created) never pays this
        // cost. `observeExerciseCatalog()` / `AddExerciseViewModel` still fall back to the same
        // idempotent path if the picker somehow opens before this completes.
        if (exerciseCatalogWarmed.compareAndSet(false, true)) {
            lifecycleScope.launch { runCatching { workoutRepository.warmExerciseCatalog() } }
        }

        // Ask for the display's highest refresh rate as a SOFT hint, but only when it's worth it.
        // `preferredRefreshRate` (unlike the old `preferredDisplayModeId`) does not pin the panel
        // to one mode for the whole session — the system stays free to drop the panel to a lower
        // rate for static / idle frames (LTPO down-clocking), which is what keeps the device from
        // running warm while the app is merely foregrounded and not animating. Compose still
        // requests the panel's high rate on its own during scroll / fling / animation.
        runCatching {
            val best = display?.supportedModes?.maxByOrNull { it.refreshRate }
            if (best != null && best.refreshRate > 90f) {
                window.attributes = window.attributes.apply { preferredRefreshRate = best.refreshRate }
            }
        }

        // Regenerate the rolling occurrence window and re-arm alarms once the window is at
        // least RESUMED, so it doesn't contend with cold-start work. Runs once per launch.
        lifecycleScope.launch {
            var done = false
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                if (!done) {
                    done = true
                    kotlinx.coroutines.withContext(Dispatchers.IO) {
                        runCatching { occurrenceScheduler.syncAll() }
                    }
                }
            }
        }

        setContent {
            var showRationale by remember { mutableStateOf(false) }
            // True once the runtime prompt can no longer be shown (permanently denied): the
            // system launcher would return "denied" instantly with no dialog, so we point the
            // user at app notification settings instead of a silent no-op (REV-18).
            var permanentlyDenied by remember { mutableStateOf(false) }
            // The exact-alarm ask is sequenced *after* the notification decision settles so the
            // two system dialogs never stack (Section 2).
            var notifFlowResolved by remember { mutableStateOf(false) }
            var showExactAlarmDialog by remember { mutableStateOf(false) }
            val notifPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                notifFlowResolved = true
                if (granted) {
                    lifecycleScope.launch(Dispatchers.IO) {
                        runCatching { occurrenceScheduler.syncAll() }
                    }
                }
            }
            onboardingAllowNotifications = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
            LaunchedEffect(Unit) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(
                        this@MainActivity, Manifest.permission.POST_NOTIFICATIONS
                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                ) {
                    val alreadyAsked = runCatching {
                        appSettingsRepository.getSettings().notifPermissionAsked
                    }.getOrDefault(false)
                    val canPrompt =
                        shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                    when {
                        !alreadyAsked -> {
                            runCatching { appSettingsRepository.setNotifPermissionAsked(true) }
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        canPrompt -> {
                            permanentlyDenied = false
                            showRationale = true
                        }
                        else -> {
                            permanentlyDenied = true
                            showRationale = true
                        }
                    }
                } else {
                    // Nothing to ask (granted already, or pre-API-33) — go straight to the alarm check.
                    notifFlowResolved = true
                }
            }
            if (showRationale) {
                // v0.5.3 Phase 4 (§4.5) — routed through the shared DaybookAlertDialog shell.
                DaybookAlertDialog(
                    onDismissRequest = { showRationale = false; notifFlowResolved = true },
                    title = "Turn on notifications",
                    text = {
                        Text(
                            if (permanentlyDenied)
                                "Notifications are turned off for Daybook, so reminders can't alert you at all. " +
                                    "Open settings and allow notifications, then your set times will start coming through."
                            else
                                "Daybook reminds you at the times you set, and it needs notification access to do that. " +
                                    "Without it, reminders are silent. You can change this later in Settings.",
                            style = DaybookText.CardSubtitle,
                            color = DaybookColors.TextPrimary
                        )
                    },
                    confirmLabel = if (permanentlyDenied) "Open settings" else "Allow",
                    onConfirm = {
                        showRationale = false
                        if (permanentlyDenied) {
                            notifFlowResolved = true
                            startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            )
                        } else {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    dismissLabel = "Not now",
                    onDismiss = { showRationale = false; notifFlowResolved = true }
                )
            }

            // Exact-alarm ask — once the notification flow is resolved, check the Alarms &
            // reminders permission (API 31+). Asked once ever, tracked in SharedPreferences so the
            // v7 migration stays limited to font_choice; the Settings row covers re-granting.
            LaunchedEffect(notifFlowResolved) {
                if (!notifFlowResolved) return@LaunchedEffect
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@LaunchedEffect
                val am = getSystemService(Context.ALARM_SERVICE) as AlarmManager
                if (am.canScheduleExactAlarms()) return@LaunchedEffect
                val prefs = getSharedPreferences("daybook_prefs", Context.MODE_PRIVATE)
                if (prefs.getBoolean(KEY_ALARM_PERMISSION_ASKED, false)) return@LaunchedEffect
                prefs.edit().putBoolean(KEY_ALARM_PERMISSION_ASKED, true).apply()
                showExactAlarmDialog = true
            }
            if (showExactAlarmDialog) {
                // v0.5.3 Phase 4 (§4.5) — routed through the shared DaybookAlertDialog shell.
                DaybookAlertDialog(
                    onDismissRequest = { showExactAlarmDialog = false },
                    title = "Allow exact alarms",
                    text = {
                        Text(
                            "Without this, reminders can still arrive but the system may batch them and fire them late. " +
                                "Tap Allow, then turn on ‘Alarms & reminders’ for Daybook.",
                            style = DaybookText.CardSubtitle,
                            color = DaybookColors.TextPrimary
                        )
                    },
                    confirmLabel = "Allow",
                    onConfirm = {
                        showExactAlarmDialog = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            runCatching {
                                startActivity(
                                    Intent(
                                        Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                        Uri.parse("package:$packageName")
                                    )
                                )
                            }
                        }
                    },
                    dismissLabel = "Not now",
                    onDismiss = { showExactAlarmDialog = false }
                )
            }

            val themeId by onboardingViewModel.themeId.collectAsStateWithLifecycle()
            val accent by onboardingViewModel.accentColor.collectAsStateWithLifecycle()
            val fontChoice by onboardingViewModel.fontChoice.collectAsStateWithLifecycle()
            val reduceMotion by onboardingViewModel.reduceMotion.collectAsStateWithLifecycle()
            val themeMode by onboardingViewModel.themeMode.collectAsStateWithLifecycle()
            val darkStyle by onboardingViewModel.darkStyle.collectAsStateWithLifecycle()
            val lightStyle by onboardingViewModel.lightStyle.collectAsStateWithLifecycle()
            val cornerScale by onboardingViewModel.cornerScale.collectAsStateWithLifecycle()
            // Independent per-mode theming: Beast Mode's own palette (Daybook's is `themeId` above).
            val beastThemeId by remember {
                appSettingsRepository.observeThemeId(com.daybook.app.ui.theme.AppMode.Beast)
            }.collectAsStateWithLifecycle(initialValue = com.daybook.app.ui.theme.BEAST_DEFAULT_THEME_ID)
            val hapticsEnabled by onboardingViewModel.hapticsEnabled.collectAsStateWithLifecycle()
            DaybookTheme(
                themeId = themeId,
                beastThemeId = beastThemeId,
                accent = accent,
                fontChoice = fontChoice,
                themeMode = themeMode,
                darkStyle = darkStyle,
                lightStyle = lightStyle,
                cornerScale = cornerScale,
                reduceMotion = reduceMotion,
                hapticsEnabled = hapticsEnabled
            ) {
                val onboardingCompleted by onboardingViewModel.onboardingCompleted.collectAsStateWithLifecycle()
                val locked by appLockRepository.isLocked.collectAsStateWithLifecycle()
                val authState by authRepository.state.collectAsStateWithLifecycle()

                // v0.5.1 §D + §K — the four-stage launch gate, outermost first:
                //
                //   1. LOCK       isLocked          -> LockScreen, over everything including the
                //                                     sign-in form (a locked device must not expose
                //                                     the account email), and still first for a user
                //                                     who enabled the lock and then signed out.
                //   2. AUTH       Loading           -> neutral splash
                //                 !is SignedIn      -> blocking sign-in, no back, no skip
                //   3. ONBOARDING null              -> neutral splash
                //                 false             -> OnboardingScreen (name step + tour wizard,
                //                                     LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 3/D2)
                //   4. APP                          -> MainApp()
                //
                // Auth before onboarding because onboarding pre-fills the name from displayName,
                // which only exists once signed in.
                //
                // v0.5.2: Google is the only sign-in method. The gate passes on plain `SignedIn`,
                // full stop, and sync is enabled for every signed-in user (a fresh Google sign-in
                // keeps the same uid, so no cloud data is stranded by the email/password removal).
                //
                // L1's rule ("never route from an unsettled snapshot") now covers three flows, not
                // one: every null/Loading state renders the SAME neutral splash. Getting this wrong
                // reintroduces the onboarding-screen flash on every launch.
                val gateSettled = locked || (authState !is AuthState.Loading &&
                    (authState !is AuthState.SignedIn || onboardingCompleted != null))
                SideEffect { if (gateSettled) launchGateReady = true }
                // Crossfade between branches (keyed by branch, not by MainApp internals) so
                // loading -> destination never pops.
                val gateKey = when {
                    locked -> 0
                    authState is AuthState.Loading -> 1
                    authState !is AuthState.SignedIn -> 2
                    onboardingCompleted == null -> 3
                    onboardingCompleted == false -> 4
                    else -> 5
                }
                androidx.compose.animation.Crossfade(
                    targetState = gateKey, animationSpec = tween(220), label = "launchGate"
                ) { key -> when (key) {
                    0 -> LockScreen(activity = this@MainActivity)
                    1 -> com.daybook.app.ui.components.AppLoadingScreen(status = "Signing you in…")
                    2 -> SignInGateScreen()
                    3 -> com.daybook.app.ui.components.AppLoadingScreen(status = "Getting things ready…")
                    4 -> {
                        // LOGIN_REDESIGN_RISK_FIX_PLAN.md Phase 3 (D2) — show the tour wizard to
                        // EVERY first login, not just the ones with no derivable name. A name
                        // silently derivable from the Google profile (`derived != null`) skips
                        // straight to the tour-only step list (no NameAsk); otherwise the wizard
                        // opens on the name field. Either way `completeOnboarding` fires exactly
                        // once, now at the end of the wizard (Skip, or Next on the last step)
                        // instead of immediately behind a blank splash.
                        val derived = com.daybook.app.ui.onboarding.deriveOnboardingName(
                            (authState as? AuthState.SignedIn)?.displayName,
                            restoredUserName = null   // sub-decision (c)
                        )
                        LaunchedEffect(derived) { onboardingViewModel.configure(derived) }
                        OnboardingScreen(
                            viewModel = onboardingViewModel,
                            onOpenAddHabit = { pendingOpenAddHabit.value = true },
                            onAllowNotifications = onboardingAllowNotifications,
                            onAllowExactAlarms = ::onboardingAllowExactAlarms,
                            onAllowBattery = ::onboardingAllowBattery
                        )
                    }
                    else -> MainApp()
                } }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readDeepLink(intent)
    }

    override fun onStop() {
        super.onStop()
        // v0.5.1 §K: stamp the background time before anything else can fail. Persisted, so a
        // process death between here and onResume still locks correctly.
        runCatching { appLockRepository.onAppBackgrounded() }
        // The moment the user is most likely to leave — flush any pending cloud push immediately
        // instead of waiting out the 3 s debounce (FIREBASE_0.5_PLAN.md §4). Failure-inert.
        runCatching { cloudSyncRepository.onAppStop() }
        // Battery fix (finding #4) — close the two live Firestore listeners while backgrounded;
        // see detachListenersForBackground's KDoc. Ordered AFTER onAppStop() so the flush above
        // still observes whatever listener-applied state existed up to this point.
        runCatching { cloudSyncRepository.detachListenersForBackground() }
    }

    override fun onResume() {
        super.onResume()
        // Battery fix (finding #4) — re-open the listeners closed in onStop(). Firestore's initial
        // snapshot on (re)attach always reflects current server state, so nothing that changed
        // while backgrounded is missed.
        runCatching { cloudSyncRepository.reattachListenersForForeground() }
        // v0.5.1 §K: re-arm the lock if the app sat in the background longer than the timeout.
        // onResume runs before setContent's recomposition on a warm resume, so the flag is already
        // correct by the time the gate composable reads it.
        runCatching { appLockRepository.onAppForegrounded() }
        // Accent-updates round (Phase 6, SD-8) — release builds only. `debug` builds are already
        // shipped unminified/debuggable for a different reason (crash debugging), and gating this
        // there too would just be noise; a release build is what actually gets sideloaded via
        // App Distribution to testers.
        // "Check for updates" toggle round — only actually call the SDK when the user hasn't
        // opted out (either manually in Settings, or automatically after declining the SDK's own
        // "Enable testing features" sign-in prompt once — see InAppUpdateChecker).
        if (!com.daybook.app.BuildConfig.DEBUG) {
            lifecycleScope.launch {
                val enabled = runCatching { appSettingsRepository.getSettings().checkForUpdatesEnabled }.getOrDefault(true)
                if (enabled) {
                    runCatching {
                        com.daybook.app.util.update.InAppUpdateChecker.checkForUpdate(this@MainActivity) {
                            lifecycleScope.launch {
                                runCatching { appSettingsRepository.setCheckForUpdatesEnabled(false) }
                            }
                        }
                    }
                }
            }
        }
        // Round B (§6.3 cadence 1) — on-resume pull, throttled to at most once every 15 minutes
        // inside HealthRepository itself. Failure-inert (C6): a Health Connect hiccup here must
        // never affect app resume, so this is fire-and-forget on the activity's own lifecycleScope,
        // fully `runCatching`-wrapped inside HealthRepository already.
        lifecycleScope.launch {
            runCatching { healthRepository.pullOnResume() }
        }
    }

    /**
     * UX overhaul item 4 — sync theme pick from the SharedPreferences mirror. UX refinement
     * round — the pre-inflate splash background must match the chosen *style*, not just
     * dark/light: resolve the style ground colour from the same mirror and paint the window
     * background with it (no per-style `windowBackground` resources — that would be
     * combinatorial). `setTheme` still picks the Dark/Light base theme so the status-bar icon
     * polarity stays correct.
     */
    /** True once auth + onboarding flag are resolved (or the 1.5s cap fires); releases the splash. */
    @Volatile private var launchGateReady = false

    private fun applyWindowTheme() {
        val dark = when (com.daybook.app.data.ThemePrefs.read(this)) {
            "DARK" -> true
            "SYSTEM" -> (resources.configuration.uiMode and
                android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                android.content.res.Configuration.UI_MODE_NIGHT_YES
            else -> false
        }
        val groundBg =
            if (dark) {
                com.daybook.app.ui.theme.DarkStyle.fromKeyOrDefault(
                    com.daybook.app.data.ThemePrefs.readDarkStyle(this)
                ).ground.bg
            } else {
                com.daybook.app.ui.theme.LightStyle.fromKeyOrDefault(
                    com.daybook.app.data.ThemePrefs.readLightStyle(this)
                ).ground.bg
            }
        window.setBackgroundDrawable(
            android.graphics.drawable.ColorDrawable(groundBg.toArgb())
        )
        setTheme(if (dark) R.style.Theme_Daybook_Dark else R.style.Theme_Daybook_Light)
    }

    private fun readDeepLink(intent: Intent?) {
        if (intent?.getBooleanExtra(com.daybook.app.stretch.android.StretchNotifier.EXTRA_OPEN_RUNNER, false) == true) {
            openStretchRunner.value = openStretchRunner.value + 1
            intent.removeExtra(com.daybook.app.stretch.android.StretchNotifier.EXTRA_OPEN_RUNNER)
        }
        val occId = intent?.getStringExtra(NotificationUtils.EXTRA_OPEN_OCCURRENCE_ID)
            ?.takeIf(::isValidOccurrenceId) ?: return
        val isHabit = intent.getBooleanExtra(NotificationUtils.EXTRA_OPEN_IS_HABIT, false)
        if (intent.getBooleanExtra(NotificationUtils.EXTRA_OPEN_HYDRATION, false)) {
            deepLinkHydration.value = occId
            return
        }
        deepLinkOccurrence.value = occId to isHabit
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun MainApp() {
        val navController = rememberNavController()
        val scope = rememberCoroutineScope()
        val reduceMotion = com.daybook.app.ui.theme.LocalReduceMotion.current
        // rec 7 (SD-2) — the bottom-nav tabs are configurable now: default landing tab + hide tabs
        // (NOT reorder). Today ("home") is always present and always first, preserving the
        // "index 0 == Today" invariant BackHandler + deep-link fallbacks rely on.
        val navTabsCsv by onboardingViewModel.navTabs.collectAsStateWithLifecycle()
        val defaultLandingTab by onboardingViewModel.defaultLandingTab.collectAsStateWithLifecycle()
        val visibleRoutes = remember(navTabsCsv) { com.daybook.app.ui.NavConfig.visibleRoutesFrom(navTabsCsv) }
        // The top-level tabs live in one HorizontalPager (swipe between them + tab-order-aware
        // directional slide come for free). Detail/Add/Edit/Settings stay stacked over "main".
        val pagerState = rememberPagerState(
            initialPage = com.daybook.app.ui.NavConfig.landingIndex(defaultLandingTab, visibleRoutes),
            pageCount = { visibleRoutes.size }
        )

        // Theme redesign (plan §5) — one-time "Pick a look" sheet for upgraded users. MainApp only
        // composes after the lock/auth/onboarding gate, and the route check keeps it on Today.
        // `seen` is persisted BEFORE the sheet shows (the latch below keeps it up for this
        // composition), so every dismiss path - Skip, swipe, back, process death - leaves it set.
        val sheetThemeId by onboardingViewModel.themeId.collectAsStateWithLifecycle()
        val sheetThemeSeen by onboardingViewModel.themeOnboardingSeen.collectAsStateWithLifecycle()
        val sheetBackEntry by navController.currentBackStackEntryAsState()
        var themeSheetOpen by remember { mutableStateOf(false) }
        val themeSheetEligible = !sheetThemeSeen && sheetBackEntry?.destination?.route == "main"
        LaunchedEffect(themeSheetEligible) {
            if (themeSheetEligible && !themeSheetOpen) {
                onboardingViewModel.setThemeOnboardingSeen(true)
                themeSheetOpen = true
            }
        }
        if (themeSheetOpen) {
            com.daybook.app.ui.theme.ThemeOnboardingSheet(
                onApply = { id ->
                    onboardingViewModel.setThemeId(id)
                    themeSheetOpen = false
                },
                onDismiss = { themeSheetOpen = false }
            )
        }

        // UX overhaul item 1 — onboarding's "Create your first habit" link opens Add Habit once
        // the app is actually mounted (the nav graph doesn't exist during the onboarding gate).
        val pendingAddHabit by pendingOpenAddHabit.collectAsStateWithLifecycle()
        LaunchedEffect(pendingAddHabit) {
            if (pendingAddHabit) {
                pendingOpenAddHabit.value = false
                navController.navigate("add_habit")
            }
        }

        // Route a tapped reminder notification to its detail screen (REV-07).
        val pendingDeepLink by deepLinkOccurrence.collectAsStateWithLifecycle()
        LaunchedEffect(pendingDeepLink) {
            val (occId, isHabit) = pendingDeepLink ?: return@LaunchedEffect
            val isJournal = !isHabit && kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { occurrenceScheduler.isJournalOccurrence(occId) }.getOrDefault(false)
            }
            if (isJournal) {
                deepLinkOccurrence.value = null
                runCatching { navController.navigate("journal/$occId/0") { launchSingleTop = true } }
                return@LaunchedEffect
            }
            // Journal-as-habit round: the habit-side counterpart. A tapped notification always
            // targets a still-PENDING occurrence (a resolved one has no armed alarm/notification to
            // tap), so this always opens the chat, never the edit-form — B8's PENDING-vs-not routing
            // rule only matters for the Home/Detail tap-in-app paths below.
            val isHabitJournal = isHabit && kotlinx.coroutines.withContext(Dispatchers.IO) {
                runCatching { occurrenceScheduler.isHabitJournalOccurrence(occId) }.getOrDefault(false)
            }
            if (isHabitJournal) {
                deepLinkOccurrence.value = null
                runCatching { navController.navigate("habit_journal_chat/$occId/0") { launchSingleTop = true } }
                return@LaunchedEffect
            }
            deepLinkOccurrence.value = null
            runCatching { navController.navigate("respond/$occId?isHabit=$isHabit") { launchSingleTop = true } }
        }

        val navBackStackEntry by navController.currentBackStackEntryAsState()
        val backStackRoute = navBackStackEntry?.destination?.route
        val onMain = backStackRoute == null || backStackRoute == "main"
        // L2: read the *settled* page index only. currentPage already ignores the drag offset;
        // wrapping it in derivedStateOf keeps this scope from invalidating on anything else the
        // pager mutates mid-drag, so the scaffold/nav recompose once per swipe, not per frame.
        val settledPage by remember { derivedStateOf { pagerState.currentPage } }
        // The bottom nav still keys off a route string; on "main" it tracks the pager page.
        // Guard the index during a recomposition where `visibleRoutes` just shrank.
        val currentRoute = if (onMain) visibleRoutes.getOrElse(settledPage) { visibleRoutes.first() }
            else backStackRoute

        // vectorResource() is @Composable — it can't run inside the remember{} lambda (plain
        // function body, not a composable scope). Hoist the three reads, then key remember on
        // them so the list keeps stable identity (DaybookScaffold recompose guard, L2 comments).
        val homeIcon: ImageVector = ImageVector.vectorResource(R.drawable.ic_nav_home)
        val habitsIcon: ImageVector = ImageVector.vectorResource(R.drawable.ic_nav_habits)
        val intakeIcon: ImageVector = ImageVector.vectorResource(R.drawable.ic_nav_intake)
        // DAILY_REPORT_PLAN.md §2 — the fourth tab reuses an existing DaybookIcons glyph rather
        // than inflating a new vector drawable.
        val reportIcon: ImageVector = com.daybook.app.ui.icons.DaybookIcons.BarChart
        val navItems = remember(visibleRoutes, homeIcon, habitsIcon, intakeIcon, reportIcon) {
            val specByRoute = mapOf(
                "home" to NavItemSpec("home", homeIcon, "Today"),
                "routines" to NavItemSpec("routines", habitsIcon, "Habits"),
                "foodmed" to NavItemSpec("foodmed", intakeIcon, "Intake"),
                "report" to NavItemSpec("report", reportIcon, "Report")
            )
            visibleRoutes.mapNotNull { specByRoute[it] }
        }

        // L3: programmatic page changes (a nav-bar tap, system back) snap when they would skip
        // a page. PagerState.animateScrollToPage only teleports past the pages in between when
        // the distance is >= 3 (foundation 1.6.4 compares abs(target - firstVisible) to 3 before
        // calling snapToItem), so a 0 -> 2 jump animates *through* page 1 — and with
        // beyondBoundsPageCount = 0 that forces RoutinesScreen to compose cold mid-fling and
        // FoodMedScreen to compose cold on arrival: two full-screen cold compositions inside one
        // animation, which is the stutter. Snapping composes the destination only. Adjacent moves
        // keep the slide (they compose one page either way), and dragging is untouched.
        // v0.5.1 §O (Option C): every nav-bar tap snaps. The non-adjacent snap above is extended
        // to adjacent taps too — a tab tap is a destination change, not a gesture, so it should
        // not travel. Dragging is untouched: HorizontalPager's own drag/fling still slides, and
        // the nav pill's own highlight animation is inside the nav bar, unaffected by this.
        val goToPage: (Int) -> Unit = remember(pagerState, scope) {
            { idx -> scope.launch { pagerState.scrollToPage(idx) }; Unit }
        }
        // L2: stable callbacks. Allocated fresh on every recomposition these invalidated each
        // pager page (and DaybookScaffold) whenever anything above them recomposed.
        val onSelectRoute: (String) -> Unit = remember(visibleRoutes, goToPage) {
            { route -> goToPage(visibleRoutes.indexOf(route).coerceAtLeast(0)) }
        }
        val goDetail: (String, String) -> Unit = remember(navController) {
            { itemType, itemId -> navController.navigate("detail/$itemType/$itemId") }
        }
        val goJournal: (String) -> Unit = remember(navController) {
            { occId -> navController.navigate("journal/$occId/0") }
        }
        val goJournalBackfill: (String, Long) -> Unit = remember(navController) {
            { taskId, slot -> navController.navigate("journal/$taskId/$slot") }
        }
        // Journal-as-habit round: the habit-side counterparts of the three FoodMed journal
        // callbacks above, plus the dedicated (non-chat) edit-form route (B8).
        val goHabitJournalChat: (String) -> Unit = remember(navController) {
            { occId -> navController.navigate("habit_journal_chat/$occId/0") }
        }
        val goHabitJournalBackfill: (String, Long) -> Unit = remember(navController) {
            { habitId, slot -> navController.navigate("habit_journal_chat/$habitId/$slot") }
        }
        val goHabitJournalEdit: (String) -> Unit = remember(navController) {
            { occId -> navController.navigate("habit_journal_edit/$occId") }
        }
        // Journal Mode: edit a resolved (Logged) intake entry straight from the Today card — the
        // same editable RespondScreen the Detail→Activity list opens. Journal entries route through
        // goJournal instead (HomeScreen picks the branch on item.isJournal).
        val goEntryEdit: (String) -> Unit = remember(navController) {
            { occId -> navController.navigate("respond/$occId?isHabit=false") }
        }
        // v0.5.3 item 6: the only entry point to "respond/…" is the notification deep link, which
        // navigates inline in the LaunchedEffect above — no screen-level callback is needed here.
        val goSettings: () -> Unit = remember(navController) {
            { navController.navigate("settings") { launchSingleTop = true } }
        }
        val goAddHabit: () -> Unit = remember(navController) { { navController.navigate("add_habit") } }
        val goEditHabit: (String) -> Unit = remember(navController) {
            { habitId -> navController.navigate("edit_habit/$habitId") }
        }
        val goAddFoodMed: () -> Unit = remember(navController) { { navController.navigate("add_foodmed") } }
        val goEditFoodMed: (String) -> Unit = remember(navController) {
            { taskId -> navController.navigate("edit_foodmed/$taskId") }
        }

        // ------------------------------------------------------------------ A5: Beast Mode shell
        // (§3.6) — long-press "Today" to enter, long-press Beast Mode's own leftmost nav item to
        // leave. Eight stacked `composable(...)` destinations, siblings of "main" — not a nested
        // `navigation(...)` graph and not a fourth page of "main"'s own pager (§3.6.0/§3.6.6). Item
        // 3 (Workout UI fixes plan, LOCKED — PRIORITY): Routines/History/Exercises are no longer
        // three of those destinations — they're pages of their OWN `HorizontalPager`, hosted
        // inside the single HOME destination (see `beastPagerState` below and the `composable
        // (WorkoutRoutes.HOME)` block further down).
        val appSettings by appSettingsRepository.observeSettings()
            .collectAsStateWithLifecycle(initialValue = com.daybook.app.data.model.AppSettings())
        val workoutAccent = remember(appSettings.workoutAccentColor) {
            com.daybook.app.ui.workout.beast.BeastAccentColor.fromKey(appSettings.workoutAccentColor)
        }
        // A5 (§3.6.3) — the coach-mark's lifecycle: dismissed (and workout_hint_state advanced)
        // by tapping "Got it" (-> 1, handled in the coachMark slot below), performing the
        // long-press (-> 2, handled in onLongSelect below), or navigating away from `main` (-> 1).
        LaunchedEffect(onMain, appSettings.workoutHintState) {
            if (!onMain && appSettings.workoutHintState == 0) {
                runCatching { appSettingsRepository.setWorkoutHintState(1) }
            }
        }

        // Item 3 (Workout UI fixes plan, LOCKED — PRIORITY) — Beast Mode's 3 tabs (Routines/
        // History/Exercises, `WorkoutRoutes.NAV`) rebuilt as pages of one `HorizontalPager`,
        // exactly the same mechanism as `"main"`'s own pager above: physically swipeable, one
        // shared back-stack entry (`WorkoutRoutes.HOME`, the only one of the three still a real
        // NavHost destination — HISTORY/LIBRARY are now just pager pages, not destinations) so
        // the 3 screens' ViewModels co-instantiate for instant switching, and `goToBeastPage`
        // mirrors `goToPage` (a plain `scrollToPage` — every nav-bar tap snaps, per §O below;
        // dragging is the pager's own gesture and still slides).
        val beastPagerState = rememberPagerState(initialPage = 0, pageCount = { WorkoutRoutes.NAV.size })
        val beastSettledPage by remember { derivedStateOf { beastPagerState.currentPage } }
        val goToBeastPage: (Int) -> Unit = remember(beastPagerState, scope) {
            { idx -> scope.launch { beastPagerState.scrollToPage(idx) }; Unit }
        }
        val goWorkout: () -> Unit = remember(navController, goToBeastPage) {
            {
                // Always land on Routines for a fresh entry into Beast Mode (long-press "Today",
                // or Settings -> "Beast Mode") — mirrors `exitBeastMode`'s own goToPage(0) below,
                // and matches today's behaviour where `goWorkout` always opened the HOME
                // destination specifically. `beastPagerState` otherwise persists its page across
                // stacked child destinations (Settings, a routine, a session) the same way
                // `pagerState` persists across "main"'s own child destinations.
                goToBeastPage(0)
                navController.navigate(WorkoutRoutes.HOME) { launchSingleTop = true }
            }
        }
        // A5 (§3.6.8) — popBackStack(to "main") clears the whole workout stack in one pop,
        // however deep the user was; goToPage(0) lands on TODAY specifically, since the gesture
        // began on Today.
        val exitBeastMode: () -> Unit = remember(navController, goToPage) {
            {
                navController.popBackStack(route = "main", inclusive = false)
                goToPage(0)
            }
        }
        // Plan §7.2.4 — hydration notification tap: enter Beast Mode's landing; the landing page
        // consumes [deepLinkHydration] and opens the dialog (works for cold start / unlock because
        // the state outlives the lock gate and MainApp only composes after it).
        val pendingHydrationLink by deepLinkHydration.collectAsStateWithLifecycle()
        LaunchedEffect(pendingHydrationLink) {
            if (pendingHydrationLink != null) {
                goWorkout()
                goToBeastPage(WorkoutRoutes.NAV.indexOf(WorkoutRoutes.LIBRARY).coerceAtLeast(0))
            }
        }
        // User request — a single tap on "Today" must work (and haptic) from inside Beast Mode
        // exactly like every other tab, not just the long-press-to-exit gesture. "beast_today" is
        // a synthetic route id (never a WorkoutRoutes.NAV member, and never equal to
        // beastCurrentRoute below) so the shared BottomNav's `item.route != currentRoute` haptic
        // check always fires for it, and this callback special-cases it to exitBeastMode() instead
        // of resolving it against WorkoutRoutes.NAV (where indexOf would coerce to page 0).
        val onSelectBeastRoute: (String) -> Unit = remember(goToBeastPage) {
            { route -> goToBeastPage(WorkoutRoutes.NAV.indexOf(route).coerceAtLeast(0)) }
        }
        val goWorkoutSettings: () -> Unit = remember(navController) {
            { navController.navigate(WorkoutRoutes.SETTINGS) }
        }
        val goWorkoutSession: (String) -> Unit = remember(navController) {
            { id -> navController.navigate(WorkoutRoutes.session(id)) { launchSingleTop = true } }
        }
        val goWorkoutDetail: (String) -> Unit = remember(navController) {
            { id -> navController.navigate(WorkoutRoutes.detail(id)) }
        }
        val goRoutineEdit: (String?) -> Unit = remember(navController) {
            { id -> navController.navigate(WorkoutRoutes.routineEdit(id)) }
        }
        val goPickExercise: () -> Unit = remember(navController) {
            { navController.navigate(WorkoutRoutes.PICK_EXERCISE) }
        }
        val goNewExercise: () -> Unit = remember(navController) {
            { navController.navigate(WorkoutRoutes.NEW_EXERCISE) }
        }
        // §0.1 (Beast Mode round 2026-09-16) — the `goEditExercise` navigator that used to live
        // here had exactly one consumer: `AddExerciseScreen`'s BROWSE-mode overflow menu, which
        // was itself unreachable once Round B (§7.4) repurposed the LIBRARY nav slot to the Health
        // tab. It is deleted with that dead branch. `WorkoutRoutes.EDIT_EXERCISE` below and
        // `WorkoutRoutes.editExercise(id)` deliberately stay: the following round (items 1/2)
        // re-homes "edit this exercise's details" onto a long-press sheet in the picker and needs
        // both back.
        val goSettingsData: () -> Unit = remember(navController) {
            { navController.navigate("settings_data") { launchSingleTop = true } }
        }

        // Stretches (S4) — navigation + a defensive observe of the process-wide run state. The
        // runner opens whenever a run becomes Active (or Finished while away), and the saved
        // `lastStretchKind` stops a rotation/recreation from re-pushing it after the user left.
        val goStretchRoutineEdit: (String?) -> Unit = remember(navController) {
            { id -> navController.navigate(WorkoutRoutes.stretchRoutineEdit(id)) }
        }
        val goStretchEdit: (String?) -> Unit = remember(navController) {
            { id -> navController.navigate(WorkoutRoutes.stretchEdit(id)) }
        }
        val goStretchRunner: () -> Unit = remember(navController) {
            {
                if (navController.currentBackStackEntry?.destination?.route != WorkoutRoutes.STRETCH_RUN) {
                    navController.navigate(WorkoutRoutes.STRETCH_RUN) { launchSingleTop = true }
                }
            }
        }
        val stretchRunState by stretchSession.state.collectAsStateWithLifecycle()
        val stretchKind = when (stretchRunState) {
            is com.daybook.app.stretch.engine.StretchState.Active -> 1
            is com.daybook.app.stretch.engine.StretchState.Finished -> 2
            else -> 0
        }
        var lastStretchKind by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(-1) }
        LaunchedEffect(stretchKind) {
            if (stretchKind != 0 && stretchKind != lastStretchKind) goStretchRunner()
            lastStretchKind = stretchKind
        }
        val openRunnerRequest by openStretchRunner.collectAsStateWithLifecycle()
        LaunchedEffect(openRunnerRequest) {
            if (openRunnerRequest > 0 &&
                stretchSession.state.value !is com.daybook.app.stretch.engine.StretchState.Idle
            ) goStretchRunner()
        }

        // Item 3 — HISTORY/LIBRARY are no longer separate NavHost destinations (they're pager
        // pages inside the single HOME entry), so "in the Beast Mode nav" is now just "is HOME the
        // current back-stack entry", exactly as "onMain" is "is 'main' the current entry" above.
        val inBeastNav = backStackRoute == WorkoutRoutes.HOME
        val inBeast = backStackRoute in WorkoutRoutes.ALL
        val showNav = onMain || inBeastNav
        // Independent per-mode theming: DaybookTheme (outermost) picks the Daybook or Beast palette from this.
        androidx.compose.runtime.SideEffect {
            com.daybook.app.ui.theme.AppModeState.current =
                if (inBeast) com.daybook.app.ui.theme.AppMode.Beast else com.daybook.app.ui.theme.AppMode.Daybook
        }
        // The pill nav still keys off a route string; on the Beast Mode pager it tracks the
        // settled page the same way `currentRoute` tracks `settledPage` for "main" above.
        val beastCurrentRoute = WorkoutRoutes.NAV.getOrElse(beastSettledPage) { WorkoutRoutes.HOME }
        val workoutIcon: ImageVector = ImageVector.vectorResource(R.drawable.ic_workout)
        // User request — "Today" gets its own tappable nav item inside Beast Mode too, leading the
        // row (matching "home"'s always-first position in the main nav's NavConfig.ALL_ROUTES),
        // instead of being reachable only via the hidden long-press-to-exit gesture.
        val beastNavItems = remember(workoutIcon, homeIcon) {
            listOf(
                // Mode switching lives in the visible ModeSwitch pill (headers); this item only
                // navigates to Beast Home and never exits Beast Mode.
                NavItemSpec(WorkoutRoutes.HOME, com.daybook.app.ui.icons.ModeIcons.Fire.outline, "Beast", com.daybook.app.ui.icons.ModeIcons.Fire.bold),
                NavItemSpec(WorkoutRoutes.HISTORY, com.daybook.app.ui.icons.DaybookIcons.Clock, "History"),
                // Round B (§7.4) — this slot's destination is repurposed to the Health tab; the
                // exercise browser (BROWSE mode) survives only via PICK mode from a live session /
                // routine editor's "+ Add Exercise" (unchanged, §7.3).
                NavItemSpec(WorkoutRoutes.LIBRARY, com.daybook.app.ui.icons.DaybookIcons.Heart, "Health"),
                // Stretches (S4) — fifth pill item (Today + 4 pages); short label so it fits
                // a 320dp-wide phone (64dp per item, single-line labels ellipsize).
                NavItemSpec(WorkoutRoutes.STRETCHES, com.daybook.app.ui.icons.ModeIcons.Wave.outline, "Stretch", com.daybook.app.ui.icons.ModeIcons.Wave.bold)
            )
        }

        // A5 (§3.8.3) — the current APP accent, already resolved by the outer DaybookTheme; only
        // the Beast Mode branch needs its own colorFor(dark) resolution.
        // Beast Mode's own theme (Beast Mode settings > Theme). Every field null = same as the app,
        // in which case the override just re-provides the app's values. Always composed, never
        // conditionally wrapped — see DaybookModeOverride's KDoc.
        val beastTheme by workoutThemePrefs.theme.collectAsStateWithLifecycle()
        val appThemeMode = com.daybook.app.ui.theme.ThemeMode.fromKeyOrDefault(appSettings.themeMode)
        // Plan §6.1 — a non-LEGACY theme means Beast simply follows the app (override disabled);
        // only LEGACY keeps Beast's own theme/dark-style override.
        val outerThemeId = com.daybook.app.ui.theme.LocalThemeId.current
        com.daybook.app.ui.theme.DaybookModeOverride(
            enabled = false, // Beast follows the app theme (palette decides style + dark/light)
            themeMode = beastTheme.themeMode ?: appThemeMode,
            darkStyle = beastTheme.darkStyle
                ?: com.daybook.app.ui.theme.DarkStyle.fromKeyOrDefault(appSettings.darkStyle),
            lightStyle = beastTheme.lightStyle
                ?: com.daybook.app.ui.theme.LightStyle.fromKeyOrDefault(appSettings.lightStyle),
            accentFor = { dark -> workoutAccent.colorFor(dark) }
        ) {
        val isDark = com.daybook.app.ui.theme.LocalIsDark.current
        // Status/nav bar icon polarity follows the theme actually on screen (Beast Mode can differ
        // from the app, and the Activity XML theme is only picked once at cold start).
        val barsView = androidx.compose.ui.platform.LocalView.current
        androidx.compose.runtime.SideEffect {
            WindowCompat.getInsetsController(window, barsView).apply {
                isAppearanceLightStatusBars = !isDark
                isAppearanceLightNavigationBars = !isDark
            }
        }
        val appAccentColor = LocalAccent.current
        val themeBeastAccent = com.daybook.app.ui.theme.LocalThemeBeastAccent.current
        // Beast accent always follows the active palette (same theme options as the app).
        val modeAccentColor = appAccentColor
        // Visible Daybook <-> Beast switch (ModeSwitch pill) + circular-reveal wipe.
        val modeTransition = com.daybook.app.ui.components.rememberModeTransitionState()
        var lastDaybookAccent by remember { mutableStateOf(appAccentColor) }
        androidx.compose.runtime.SideEffect { if (!inBeast) lastDaybookAccent = appAccentColor }
        // Destination theme for the wipe: each mode's own stored palette (follow-phone ids resolved
        // with the system dark flag), so the reveal lands exactly on that mode's canvas.
        val modeDaybookId by remember {
            appSettingsRepository.observeThemeId(com.daybook.app.ui.theme.AppMode.Daybook)
        }.collectAsStateWithLifecycle(initialValue = outerThemeId)
        val modeBeastId by remember {
            appSettingsRepository.observeThemeId(com.daybook.app.ui.theme.AppMode.Beast)
        }.collectAsStateWithLifecycle(initialValue = com.daybook.app.ui.theme.BEAST_DEFAULT_THEME_ID)
        val sysDark = androidx.compose.foundation.isSystemInDarkTheme()
        val fromBgNow = com.daybook.app.ui.theme.DaybookColors.Bg
        val fromAccentNow = appAccentColor
        val modeSwitchController = com.daybook.app.ui.components.ModeSwitchController(inBeast) { origin ->
            val toBeast = !inBeast
            val storedId = if (toBeast) modeBeastId.takeUnless { it.isBlank() || it == "FOLLOW" } ?: modeDaybookId
                else modeDaybookId
            val pal = com.daybook.app.ui.theme.themeOf(
                com.daybook.app.ui.theme.resolveThemeId(storedId, sysDark, beast = toBeast)
            )
            val typo = if (toBeast) com.daybook.app.ui.theme.beastBaseTypography(pal.style)
                else com.daybook.app.ui.theme.daybookTypographyFor(pal.style)
            modeTransition.start(
                origin,
                com.daybook.app.ui.components.ModeTransitionSpec(
                    bg = pal.bg, surface = pal.surface1, accent = pal.accent, accent2 = pal.accent2,
                    text = pal.textPrimary, style = pal.style, font = typo.displayLarge.fontFamily,
                    fromBg = fromBgNow, fromAccent = fromAccentNow,
                    emoji = if (toBeast) "\uD83D\uDD25" else "\uD83D\uDCD3",
                    word = if (toBeast) "BEAST MODE" else "DAYBOOK"
                )
            ) {
                if (toBeast) goWorkout() else exitBeastMode()
            }
        }

        // v0.5.3 Phase 4 (§4.8 / §4.11) — the PaddingValues overload; `fabPresent = true` folds
        // the Habits/Intake FAB clearance into the list padding so the FAB stops overlapping the
        // last card. The deprecated `Dp` overload is gone.
        //
        // A5 (§3.8.3) — the Beast Mode accent covers EVERY workout route AND the pill nav,
        // because the nav is drawn by DaybookScaffold, outside the NavHost. Gated on the route
        // (WorkoutRoutes.ALL, not a hand-written literal set), so `main` and every settings/
        // detail/form route keep the app accent exactly as today.
        androidx.compose.runtime.CompositionLocalProvider(
            LocalAccent provides modeAccentColor,
            LocalOnAccent provides onAccentInk(modeAccentColor),
            // Fallback ink for any Text/Icon that sets no colour (the default is black, invisible on dark themes).
            androidx.compose.material3.LocalContentColor provides DaybookColors.TextPrimary,
            com.daybook.app.ui.icons.LocalIconFlavor provides
                (if (inBeast) com.daybook.app.ui.icons.IconFlavor.Bold else com.daybook.app.ui.icons.IconFlavor.Outline)
        ) {
        // User request — bold fonts (AND, separately, an optional different typeface) scoped to
        // Beast Mode only. `beastFontOverride` is Beast Mode's own font pick from its Settings
        // screen (independent of Settings > Appearance > Font; see `WorkoutFontPrefs`'s KDoc) —
        // `null` means "match the app's own font choice". Either way, `beastTypography` then
        // bumps the label/title weights on top (see its KDoc for why Bold, not Black, is the
        // real bump). Same colorScheme/shapes as the outer DaybookTheme; only while `inBeast` —
        // every `DaybookText.*` read inside this subtree (including the nav pill, drawn by
        // `DaybookScaffold` below) picks this up for free.
        val beastFontOverride by workoutFontPrefs.fontChoice.collectAsStateWithLifecycle()
        val appTypography = androidx.compose.material3.MaterialTheme.typography
        val baseTypography = if (inBeast && beastFontOverride != null) {
            remember(beastFontOverride) { com.daybook.app.ui.theme.daybookTypography(beastFontOverride!!) }
        } else if (inBeast) {
            // Beast's own pairing (bold Space Grotesk over Inter), not the Daybook style's.
            val beastStyle = com.daybook.app.ui.theme.LocalPalette.current.style
            remember(beastStyle) { com.daybook.app.ui.theme.beastBaseTypography(beastStyle) }
        } else appTypography
        val scopedTypography = if (inBeast) {
            remember(baseTypography) { com.daybook.app.ui.workout.beast.beastTypography(baseTypography) }
        } else baseTypography
        com.daybook.app.ui.workout.beast.BeastMaterialTheme(
            inBeast = inBeast,
            accent = modeAccentColor,
            typography = scopedTypography,
            // The Beast pairing (beastBaseTypography) is already applied above; Figtree-for-all would override it.
            beastFont = false
        ) {
        val glassSettings by glassPrefs.settings.collectAsStateWithLifecycle()
        androidx.compose.runtime.CompositionLocalProvider(
            com.daybook.app.ui.components.LocalModeSwitch provides modeSwitchController,
            com.daybook.app.ui.theme.LocalGlass provides glassSettings
        ) {
        androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
        DaybookScaffold(
            showNav = showNav,
            currentRoute = if (onMain) currentRoute else if (inBeastNav) beastCurrentRoute else backStackRoute,
            navItems = if (inBeastNav) beastNavItems else navItems,
            onSelectRoute = if (inBeastNav) onSelectBeastRoute else onSelectRoute,
            fabPresent = false,
            // A5 (§3.6.1/§3.6.8) — one mechanism, two configurations: hold Today to enter, hold
            // Beast Mode's own leftmost item (Routines) to leave.
            // Long-press mode switching removed: the visible ModeSwitch pill is the one way.
            onLongSelect = null,
            longPressRoute = null,
            longPressLabel = null,
            hintDotRoutes = emptySet(),
            // A5 (§3.6.3 a) — the one-time coach-mark, `main` only, `workout_hint_state == 0`.
            coachMark = null
        ) { scaffoldPadding ->
            NavHost(
                navController = navController,
                startDestination = "main",
                // Edge-to-edge (decorFitsSystemWindows=false): adjustResize no longer shrinks the
                // window on API 30+, so lift every screen above the keyboard here. Nested
                // imePadding() calls see the inset already consumed, so nothing doubles.
                modifier = Modifier.imePadding(),
                // v0.5.3 Phase 4 (§4.7) — literal tween durations → Motion tokens.
                // rec 4 — reduce-motion drops the slide/scale, keeping a plain cross-fade.
                // BEAST_MODE_REDESIGN_PLAN.md follow-up — crossing the main/Beast Mode boundary
                // (either direction) gets its own "portal" scale+fade instead of the plain
                // slide/scale every other nav transition uses, so entering/leaving the mode reads
                // as a deliberate shift into a different visual language, not just another push.
                enterTransition = {
                    if (modeTransition.flipping) EnterTransition.None
                    else if (crossesIntoBeast(initialState, targetState)) beastEnter(reduceMotion)
                    else if (reduceMotion) fadeIn() else slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 8 } + fadeIn(tween(240, delayMillis = 50))
                },
                exitTransition = {
                    if (modeTransition.flipping) ExitTransition.None
                    else if (crossesIntoBeast(initialState, targetState)) beastExit(reduceMotion)
                    else if (reduceMotion) fadeOut() else slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 10 } + fadeOut(tween(160))
                },
                popEnterTransition = {
                    if (modeTransition.flipping) EnterTransition.None
                    else if (crossesOutOfBeast(initialState, targetState)) beastPopEnter(reduceMotion)
                    else if (reduceMotion) fadeIn() else slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { -it / 10 } + fadeIn(tween(240, delayMillis = 50))
                },
                popExitTransition = {
                    if (modeTransition.flipping) ExitTransition.None
                    else if (crossesOutOfBeast(initialState, targetState)) beastPopExit(reduceMotion)
                    else if (reduceMotion) fadeOut() else slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { it / 8 } + fadeOut(tween(160))
                }
            ) {
                composable("main") {
                    // System back from Habits/Intake returns to Today first (matches the old
                    // popUpTo("home") behaviour) before the activity exits.
                    BackHandler(enabled = settledPage != 0) { goToPage(0) }
                    HorizontalPager(
                        state = pagerState,
                        key = { it },
                        // v0.5.2 perf: 1, not 0. The old fear (all 3 screens live → swipe stutter)
                        // was from animating a fling *through* a cold page — which no longer
                        // happens: §O made every nav-bar tap a snap, and the per-screen N+1 reads
                        // are gone. At 0 a snapped-to tab cold-composes its whole screen +
                        // ViewModel + first Room query on arrival, which is the lag the user
                        // feels. At 1 the neighbours stay laid out and warm; their flows are all
                        // flowOn(Default) + WhileSubscribed(5s), so an idle off-screen page costs
                        // almost nothing.
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        // rec 7 — page index is meaningful only through `visibleRoutes`; the branch
                        // maps the id, not a literal position (reorder still deferred, so the only
                        // reordering is "Today to front").
                        when (visibleRoutes.getOrElse(page) { "home" }) {
                            "home" -> HomeScreen(
                                contentPadding = scaffoldPadding,
                                onNavigateToDetail = goDetail,
                                onNavigateToJournal = goJournal,
                                onNavigateToJournalBackfill = goJournalBackfill,
                                onOpenEntryEdit = goEntryEdit,
                                onNavigateToHabitJournalChat = goHabitJournalChat,
                                onNavigateToHabitJournalBackfill = goHabitJournalBackfill,
                                onOpenHabitJournalEdit = goHabitJournalEdit,
                                onNavigateToSettings = goSettings
                            )
                            "routines" -> RoutinesScreen(
                                contentPadding = scaffoldPadding,
                                onNavigateToAddHabit = goAddHabit,
                                onNavigateToEditHabit = goEditHabit,
                                onNavigateToDetail = { id -> goDetail("habit", id) },
                                onNavigateToSettings = goSettings
                            )
                            "foodmed" -> FoodMedScreen(
                                contentPadding = scaffoldPadding,
                                onNavigateToAddFoodMed = goAddFoodMed,
                                onNavigateToEditFoodMed = goEditFoodMed,
                                onNavigateToDetail = { id -> goDetail("food_med", id) },
                                onNavigateToSettings = goSettings
                            )
                            // DAILY_REPORT_PLAN.md §2 — the fourth tab. `else`, not `"report" ->`,
                            // so an unknown/future route id still lands somewhere sane rather than
                            // crashing the `when`.
                            else -> com.daybook.app.ui.report.DailyReportScreen(
                                contentPadding = scaffoldPadding,
                                onNavigateToSettings = goSettings,
                                onOpenAiExclusions = { scope -> navController.navigate("settings_ai_exclusions/$scope") },
                                onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                            )
                        }
                    }
                }
                composable("settings") {
                    SettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAppearance = { navController.navigate("settings_appearance") },
                        onOpenTodayCalendar = { navController.navigate("settings_today") },
                        onOpenNotifications = { navController.navigate("settings_notifications") },
                        onOpenData = { navController.navigate("settings_data") },
                        onOpenAccount = { navController.navigate("settings_account") },
                        onOpenAppLock = { navController.navigate("settings_app_lock") },
                        onOpenAbout = { navController.navigate("settings_about") },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") },
                        onOpenDailyReportAi = { navController.navigate("settings_daily_report_ai") },
                        onOpenWorkout = goWorkout,
                        onOpenBeastSettings = goWorkoutSettings
                    )
                }
                composable("settings_ai_providers") {
                    com.daybook.app.ui.settings.AiProvidersSettingsScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("settings_daily_report_ai") {
                    com.daybook.app.ui.settings.DailyReportAiSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiExclusions = { scope -> navController.navigate("settings_ai_exclusions/$scope") }
                    )
                }
                composable("settings_ai_exclusions/{scope}") {
                    com.daybook.app.ui.settings.AiExclusionsScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("settings_app_lock") {
                    AppLockSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable("settings_account") {
                    com.daybook.app.ui.account.AccountScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("settings_appearance") {
                    AppearanceSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenTheme = { mode -> navController.navigate("settings_theme?mode=$mode") }
                    )
                }
                // Per-mode theme editor. Optional ?mode=DAYBOOK|BEAST preselects the tab.
                composable(
                    "settings_theme?mode={mode}",
                    arguments = listOf(androidx.navigation.navArgument("mode") {
                        type = androidx.navigation.NavType.StringType; defaultValue = ""
                    })
                ) { entry ->
                    com.daybook.app.ui.settings.ThemeSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        initialMode = com.daybook.app.ui.theme.AppMode.fromKeyOrDefault(entry.arguments?.getString("mode"))
                    )
                }
                composable("settings_today") {
                    TodayCalendarSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable("settings_about") {
                    com.daybook.app.ui.settings.AboutSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onReplayTour = { navController.navigate("onboarding_review") },
                        onPreviewFullFlow = { navController.navigate("onboarding_preview") }
                    )
                }
                composable("onboarding_review") {
                    // Tour only, never persists. configureReview() runs before the first frame
                    // (remember) so the screen never flashes the name step.
                    val reviewVm: OnboardingViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    remember(reviewVm) { reviewVm.configureReview() }
                    OnboardingScreen(
                        viewModel = reviewVm,
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") },
                        onExitReview = { navController.popBackStack() },
                        onAllowNotifications = onboardingAllowNotifications,
                        onAllowExactAlarms = ::onboardingAllowExactAlarms,
                        onAllowBattery = ::onboardingAllowBattery
                    )
                }
                composable("onboarding_preview") {
                    // Full first-run flow (name, theme, tour, permissions), non-persisting.
                    val previewVm: OnboardingViewModel =
                        androidx.hilt.navigation.compose.hiltViewModel()
                    remember(previewVm) { previewVm.configurePreview() }
                    OnboardingScreen(
                        viewModel = previewVm,
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") },
                        onExitReview = { navController.popBackStack() },
                        onAllowNotifications = onboardingAllowNotifications,
                        onAllowExactAlarms = ::onboardingAllowExactAlarms,
                        onAllowBattery = ::onboardingAllowBattery
                    )
                }
                composable("settings_notifications") {
                    NotificationSettingsScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable("settings_data") {
                    DataSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        // Item 1 — the main app's Settings screen navigating straight into a
                        // Beast Mode route works because the whole app shares this one
                        // `navController`/`NavHost`, not a nested Beast-Mode-only graph.
                        onReviewNewExercises = { ids -> navController.navigate(WorkoutRoutes.exerciseReview(ids)) }
                    )
                }
                composable("add_habit") {
                    AddHabitScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable("edit_habit/{habitId}") { backStackEntry ->
                    val habitId = backStackEntry.arguments?.getString("habitId") ?: ""
                    EditHabitScreen(habitId = habitId, onNavigateBack = { navController.popBackStack() })
                }
                composable("add_foodmed") {
                    AddFoodMedScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable("edit_foodmed/{taskId}") { backStackEntry ->
                    val taskId = backStackEntry.arguments?.getString("taskId") ?: ""
                    EditFoodMedScreen(taskId = taskId, onNavigateBack = { navController.popBackStack() })
                }
                composable("detail/{itemType}/{itemId}") { backStackEntry ->
                    val itemType = backStackEntry.arguments?.getString("itemType") ?: ""
                    val itemId = backStackEntry.arguments?.getString("itemId") ?: ""
                    DetailScreen(
                        itemType = itemType,
                        itemId = itemId,
                        onNavigateBack = { navController.popBackStack() },
                        onOpenJournal = goJournal,
                        onOpenRespond = { occId -> navController.navigate("respond/$occId?isHabit=false") },
                        onOpenHabitJournalEdit = goHabitJournalEdit
                    )
                }
                composable("journal/{arg0}/{slotMillis}") {
                    com.daybook.app.ui.journal.JournalScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenHistory = { itemType, itemId -> navController.navigate("detail/$itemType/$itemId") }
                    )
                }
                composable("habit_journal_chat/{arg0}/{slotMillis}") {
                    com.daybook.app.ui.journal.HabitJournalChatScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable("habit_journal_edit/{occurrenceId}") {
                    com.daybook.app.ui.journal.HabitJournalEditScreen(
                        onNavigateBack = { navController.popBackStack() }
                    )
                }
                composable(
                    "respond/{occId}?isHabit={isHabit}",
                    arguments = listOf(
                        navArgument("isHabit") { type = NavType.StringType; defaultValue = "false" }
                    )
                ) { backStackEntry ->
                    com.daybook.app.ui.respond.RespondScreen(
                        // Journal Mode: plain popBackStack so an edit opened from Detail→Activity
                        // returns to that Detail screen (not all the way to Today). From the
                        // notification deep-link stack [main, respond] it still pops to main.
                        onDone = { navController.popBackStack() },
                        onOpenHistory = { itemType, itemId -> navController.navigate("detail/$itemType/$itemId") }
                    )
                }

                // ---------------------------------------------------------- A5/A6: Beast Mode
                // Eight stacked destinations, siblings of "main" (§3.6.6). Item 3 (LOCKED,
                // PRIORITY) — Routines/History/Exercises are no longer three of them: they're
                // pages of one HorizontalPager inside this single HOME entry, the same mechanism
                // "main" uses for Today/Habits/Intake above (physically swipeable; a nav-bar tap
                // snaps via `goToBeastPage`/`scrollToPage`, matching `goToPage`'s own behaviour;
                // the 3 screens' ViewModels co-instantiate under this one back-stack entry for
                // instant switching). System back from History/Exercises returns to Routines via
                // the same `BackHandler` pattern "main" uses; back from Routines falls through to
                // the NavHost's normal pop (this entry has no `popUpTo`), landing on whatever was
                // below (matches today's behaviour). The rest render full-screen with no nav via
                // `showNav`.
                composable(WorkoutRoutes.HOME) {
                    BackHandler(enabled = beastSettledPage != 0) { goToBeastPage(0) }
                    HorizontalPager(
                        state = beastPagerState,
                        key = { it },
                        beyondViewportPageCount = 1,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        when (WorkoutRoutes.NAV.getOrElse(page) { WorkoutRoutes.HOME }) {
                            WorkoutRoutes.HISTORY -> WorkoutHistoryScreen(
                                contentPadding = scaffoldPadding,
                                onOpenSession = goWorkoutSession,
                                onOpenDetail = goWorkoutDetail,
                                onOpenWorkoutSettings = goWorkoutSettings
                            )
                            // Round B (§7.4) — repurposed nav slot: the exercise browser (BROWSE
                            // mode) is no longer a bottom-nav destination; this now renders the
                            // Health tab. The browser itself survives in PICK mode only (unchanged
                            // call sites: the live session's / routine editor's "+ Add Exercise").
                            WorkoutRoutes.LIBRARY -> com.daybook.app.ui.workout.health.HealthTabScreen(
                                contentPadding = scaffoldPadding,
                                onOpenSettings = goWorkoutSettings,
                                // Hydration now lives on the Health tab: a reminder tap lands here.
                                hydrationDeepLink = pendingHydrationLink,
                                onHydrationDeepLinkConsumed = { deepLinkHydration.value = null }
                            )
                            // Stretches (S4) — explicit branch: the `else` below is Routines, so a
                            // missing branch would silently render Routines on the new page.
                            WorkoutRoutes.STRETCHES -> com.daybook.app.ui.stretch.StretchesTabScreen(
                                contentPadding = scaffoldPadding,
                                onNewRoutine = { goStretchRoutineEdit(null) },
                                onEditRoutine = { id -> goStretchRoutineEdit(id) },
                                onNewStretch = { goStretchEdit(null) },
                                onEditStretch = { id -> goStretchEdit(id) },
                                onOpenRunner = goStretchRunner,
                                onBuildWithAi = { navController.navigate(WorkoutRoutes.STRETCH_AI) { launchSingleTop = true } },
                                onEditRoutineWithAi = { id -> navController.navigate(WorkoutRoutes.stretchAiEdit(id)) { launchSingleTop = true } },
                                onAiStretch = { id -> navController.navigate(WorkoutRoutes.stretchAiOne(id)) { launchSingleTop = true } }
                            )
                            else -> WorkoutHomeScreen(
                                contentPadding = scaffoldPadding,
                                onOpenWorkoutSettings = goWorkoutSettings,
                                onStartSession = goWorkoutSession,
                                onNewRoutine = { goRoutineEdit(null) },
                                onEditRoutine = { id -> goRoutineEdit(id) },
                                onBuildWithAi = { navController.navigate(WorkoutRoutes.AI_ROUTINE) { launchSingleTop = true } },
                                onEditRoutineWithAi = { id -> navController.navigate(WorkoutRoutes.aiRoutineEdit(id)) { launchSingleTop = true } },
                                onFixExerciseDetails = { navController.navigate(WorkoutRoutes.exerciseReview()) }
                            )
                        }
                    }
                }
                composable(WorkoutRoutes.SETTINGS) {
                    WorkoutSettingsScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onLeaveBeastMode = exitBeastMode,
                        onImportFromHevy = goSettingsData,
                        onFixExerciseDetails = { navController.navigate(WorkoutRoutes.exerciseReview()) },
                        onOpenTheme = { navController.navigate("settings_theme?mode=BEAST") },
                        onOpenLibraryAudit = { navController.navigate(WorkoutRoutes.LIBRARY_AUDIT) { launchSingleTop = true } }
                    )
                }
                composable(WorkoutRoutes.LIBRARY_AUDIT) {
                    com.daybook.app.ui.workout.audit.LibraryAuditScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                    )
                }
                composable(WorkoutRoutes.PICK_EXERCISE) {
                    AddExerciseScreen(
                        contentPadding = scaffoldPadding,
                        onPick = { exerciseIds ->
                            // Bug fix — see `pickedExerciseId`'s KDoc. Set BEFORE popping so the
                            // consumer's LaunchedEffect (keyed on this flow) sees the new value
                            // the instant its screen recomposes back into view.
                            pickedExerciseId.value = exerciseIds
                            navController.popBackStack()
                        },
                        onBack = { navController.popBackStack() },
                        onNewExercise = goNewExercise
                    )
                }
                composable(WorkoutRoutes.NEW_EXERCISE) {
                    ExerciseFormScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(WorkoutRoutes.EDIT_EXERCISE) {
                    ExerciseFormScreen(onNavigateBack = { navController.popBackStack() })
                }
                // Items 1/2 — `ids` optional/nullable, same shape as ROUTINE_EDIT's `routineId`
                // just below.
                composable(
                    WorkoutRoutes.EXERCISE_REVIEW,
                    arguments = listOf(navArgument("ids") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) {
                    ExerciseReviewScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(
                    WorkoutRoutes.ROUTINE_EDIT,
                    arguments = listOf(navArgument("routineId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) {
                    val routineEditViewModel: com.daybook.app.ui.workout.RoutineEditViewModel = androidx.hilt.navigation.compose.hiltViewModel()
                    val pendingPick by pickedExerciseId.collectAsStateWithLifecycle()
                    LaunchedEffect(pendingPick) {
                        pendingPick?.let { ids ->
                            ids.forEach { routineEditViewModel.addExercise(it) }
                            pickedExerciseId.value = null
                        }
                    }
                    RoutineEditScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onPickExercise = goPickExercise,
                        onEditWithAi = { id -> navController.navigate(WorkoutRoutes.aiRoutineEdit(id)) { launchSingleTop = true } },
                        viewModel = routineEditViewModel
                    )
                }
                composable(
                    WorkoutRoutes.STRETCH_ROUTINE_EDIT,
                    arguments = listOf(navArgument("routineId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) {
                    com.daybook.app.ui.stretch.StretchRoutineEditScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onEditWithAi = { id ->
                            navController.navigate(WorkoutRoutes.stretchAiEdit(id)) {
                                popUpTo(WorkoutRoutes.STRETCH_ROUTINE_EDIT) { inclusive = true }
                            }
                        }
                    )
                }
                composable(
                    WorkoutRoutes.STRETCH_EDIT,
                    arguments = listOf(navArgument("stretchId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) {
                    com.daybook.app.ui.stretch.StretchEditScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onImproveWithAi = { id ->
                            navController.navigate(WorkoutRoutes.stretchAiOne(id)) {
                                popUpTo(WorkoutRoutes.STRETCH_EDIT) { inclusive = true }
                            }
                        }
                    )
                }
                composable(WorkoutRoutes.STRETCH_RUN) {
                    com.daybook.app.ui.stretch.StretchRunnerScreen(onNavigateBack = { navController.popBackStack() })
                }
                composable(WorkoutRoutes.STRETCH_AI) {
                    com.daybook.app.ui.stretch.ai.StretchAiBuilderScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                    )
                }
                composable(
                    WorkoutRoutes.AI_ROUTINE_EDIT,
                    arguments = listOf(navArgument("routineId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) {
                    com.daybook.app.ui.workout.ai.AiRoutineEditScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                    )
                }
                composable(
                    WorkoutRoutes.STRETCH_AI_EDIT,
                    arguments = listOf(navArgument("routineId") { type = NavType.StringType })
                ) {
                    com.daybook.app.ui.stretch.ai.StretchAiEditScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                    )
                }
                composable(
                    WorkoutRoutes.STRETCH_AI_ONE,
                    arguments = listOf(navArgument("stretchId") { type = NavType.StringType; nullable = true; defaultValue = null })
                ) {
                    com.daybook.app.ui.stretch.ai.StretchAiSingleScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                    )
                }
                composable(WorkoutRoutes.AI_ROUTINE) {
                    com.daybook.app.ui.workout.ai.AiRoutineBuilderScreen(
                        onNavigateBack = { navController.popBackStack() },
                        onOpenAiProviders = { navController.navigate("settings_ai_providers") }
                    )
                }
                composable(WorkoutRoutes.SESSION) { backStackEntry ->
                    val sessionId = backStackEntry.arguments?.getString("sessionId") ?: ""
                    val sessionViewModel: com.daybook.app.ui.workout.WorkoutSessionViewModel = androidx.hilt.navigation.compose.hiltViewModel()
                    val pendingPick by pickedExerciseId.collectAsStateWithLifecycle()
                    LaunchedEffect(pendingPick) {
                        pendingPick?.let { ids ->
                            // Bug fix (§2.1) — used to fire one `addExercise` coroutine per id,
                            // which raced itself on `maxExerciseOrderIndex`. One sequential call.
                            sessionViewModel.addExercises(ids)
                            pickedExerciseId.value = null
                        }
                    }
                    WorkoutSessionScreen(
                        sessionId = sessionId,
                        viewModel = sessionViewModel,
                        onNavigateBack = { navController.popBackStack() },
                        onPickExercise = goPickExercise,
                        onFinished = { navController.popBackStack() }
                    )
                }
                composable(WorkoutRoutes.DETAIL) { backStackEntry ->
                    val sessionId = backStackEntry.arguments?.getString("sessionId") ?: ""
                    WorkoutDetailScreen(
                        sessionId = sessionId,
                        onNavigateBack = { navController.popBackStack() },
                        onEdit = { goWorkoutSession(sessionId) },
                        onSessionStarted = goWorkoutSession
                    )
                }
            }
        }
        com.daybook.app.ui.components.ModeTransitionOverlay(modeTransition)
        }
        }
        }
        }
        }
    }
}

private fun slideOutH() = androidx.compose.animation.slideOutHorizontally(Motion.medium()) { it / 6 }

/** True for the forward nav ("main" -> a Beast Mode route) that opens Beast Mode. */
private fun crossesIntoBeast(
    initialState: androidx.navigation.NavBackStackEntry,
    targetState: androidx.navigation.NavBackStackEntry
): Boolean = initialState.destination.route == "main" && targetState.destination.route in com.daybook.app.ui.workout.WorkoutRoutes.ALL

/** True for the pop (a Beast Mode route -> "main") that closes Beast Mode — fires regardless of
 *  which Beast screen was on top (Settings/Session/Detail/…) when the long-press-exit or system
 *  back triggered it. */
private fun crossesOutOfBeast(
    initialState: androidx.navigation.NavBackStackEntry,
    targetState: androidx.navigation.NavBackStackEntry
): Boolean = initialState.destination.route in com.daybook.app.ui.workout.WorkoutRoutes.ALL && targetState.destination.route == "main"

/** BEAST_MODE_REDESIGN_PLAN.md follow-up — the "portal" transition into Beast Mode's darker,
 *  bolder visual language: a slight zoom-in + fade rather than the app's usual horizontal slide. */
private fun beastEnter(reduceMotion: Boolean) =
    if (reduceMotion) fadeIn() else fadeIn(tween(360)) + scaleIn(initialScale = 0.90f, animationSpec = tween(360))

private fun beastExit(reduceMotion: Boolean) =
    if (reduceMotion) fadeOut() else fadeOut(tween(220)) + scaleOut(targetScale = 1.06f, animationSpec = tween(220))

private fun beastPopEnter(reduceMotion: Boolean) =
    if (reduceMotion) fadeIn() else fadeIn(tween(300)) + scaleIn(initialScale = 1.06f, animationSpec = tween(300))

private fun beastPopExit(reduceMotion: Boolean) =
    if (reduceMotion) fadeOut() else fadeOut(tween(240)) + scaleOut(targetScale = 0.90f, animationSpec = tween(240))

/** SharedPreferences key: the exact-alarm dialog has been shown once (ask-once, like notifications). */
private const val KEY_ALARM_PERMISSION_ASKED = "alarm_permission_asked"

/** Synthetic Beast Mode nav route id for the "Today" item — never a real NavHost destination and
 *  never a member of [WorkoutRoutes.NAV]; `onSelectBeastRoute` special-cases it to `exitBeastMode()`. */
