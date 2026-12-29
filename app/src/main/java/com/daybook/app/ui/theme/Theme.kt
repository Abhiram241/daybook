/**
 * # Theme API summary (independent per-mode theming)
 *
 * The app has two modes, [AppMode.Daybook] and [AppMode.Beast]; each keeps its OWN theme. A theme is a
 * [Palette] ([THEMES]): one palette = one [Style] (shapes, panels, fonts, bar) + its colours + whether it is
 * dark or light. The accent is the palette's accent, the typeface follows the style ([Fonts]).
 *
 * - Persistence: `app_settings.theme_id` = Daybook palette; `app_settings.beast_theme_id` = Beast palette
 *   (DB v43; MIGRATION_42_43 copies theme_id into it so upgraders see no change; "FOLLOW" = not chosen yet,
 *   resolves to the Daybook palette). The id may also be [SYSTEM_THEME_ID]. Stored ids never change; the
 *   Style formerly stored nowhere by name, so renaming it to [Style.Classic] needs no data migration.
 * - Read/write per mode: `AppSettingsRepository.observeThemeId(mode)` / `setThemeId(mode, id)`.
 * - Composition: [DaybookTheme] (called once in MainActivity) takes `themeId` (Daybook palette),
 *   `beastThemeId` and `mode` (defaults to [AppModeState.current]) and picks `if (mode == Beast) beastThemeId
 *   else themeId`. MainApp keeps [AppModeState.current] in step with the nav route (Beast routes = Beast).
 *   Read the active mode in UI with [LocalAppMode].
 * - Resolve ids: [themeOf], [canonicalThemeId], [defaultThemeIdFor], [BEAST_DEFAULT_THEME_ID],
 *   [BEAST_FEATURED_IDS] (the vibrant picks: volt, electric, magma, plasma, toxic, solar + "-day" variants).
 * - UI: `ThemePicker(selected, onSelectTheme, mode = AppMode.X)` (Beast mode leads with a "Vibrant" tab),
 *   and the sectioned screen `ui/settings/ThemeSettingsScreen` (nav route "settings_theme"), which has a
 *   Daybook | Beast switch and edits that mode's palette.
 * - Tokens: `T.*` / `DaybookColors` / `DaybookText` / `AppShapes` / [LocalAccent] resolve against the mode
 *   currently on screen; nothing else needs to know about modes.
 */
package com.daybook.app.ui.theme

import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color

/** The two independently themed modes of the app. [storageKey] is stable. */
enum class AppMode(val storageKey: String, val label: String) {
    Daybook("DAYBOOK", "Daybook"),
    Beast("BEAST", "Beast");

    companion object {
        fun fromKeyOrDefault(k: String?): AppMode = entries.firstOrNull { it.storageKey == k } ?: Daybook
    }
}

/** The mode whose theme is currently on screen. Written by MainApp from the nav route; read by [DaybookTheme]. */
object AppModeState {
    var current: AppMode by androidx.compose.runtime.mutableStateOf(AppMode.Daybook)

    /**
     * Set only by the theme editor while it is open: the whole app theme (colours, fonts, shapes) then resolves for this
     * mode instead of [current], so the screen looks like the mode being edited. Cleared on exit (the real mode returns).
     */
    var override: AppMode? by androidx.compose.runtime.mutableStateOf(null)
}

/** The mode of the subtree, provided by [DaybookTheme]. */
val LocalAppMode = androidx.compose.runtime.staticCompositionLocalOf { AppMode.Daybook }

/** The palette id a mode starts with when nothing was chosen (fresh install). */
fun defaultThemeIdFor(mode: AppMode): String = if (mode == AppMode.Beast) BEAST_DEFAULT_THEME_ID else DAYBOOK_DEFAULT_THEME_ID

/**
 * UX overhaul item 4 — where the app's theme comes from. `DARK` is the default for every
 * existing and fresh install; nothing changes until the user opts in from Appearance → Theme.
 */
enum class ThemeMode(val storageKey: String) {
    DARK("DARK"),
    LIGHT("LIGHT"),
    SYSTEM("SYSTEM");

    companion object {
        // User request (build 43) — fresh installs start Dark (Cyber / Solar palettes, Space Grotesk).
        val DEFAULT = DARK
        fun fromKeyOrDefault(k: String?): ThemeMode =
            entries.firstOrNull { it.storageKey == k } ?: DEFAULT
    }
}

// Maps the dark [DaybookColorScheme] roles onto M3. Reads the raw [DaybookColorsDark] fields
// directly (file scope — not the `@Composable`-getter shim). Byte-identical to the pre-overhaul
// scheme apart from the explicit transparent `surfaceTint` (UX overhaul item 2).
private val DarkScheme = darkColorScheme(
    primary = DaybookColorsDark.textPrimary,
    onPrimary = DaybookColorsDark.onSolid,
    primaryContainer = DaybookColorsDark.surfaceElevated,
    onPrimaryContainer = DaybookColorsDark.textPrimary,
    secondary = DaybookColorsDark.textPrimary,
    onSecondary = DaybookColorsDark.onSolid,
    secondaryContainer = DaybookColorsDark.surfaceElevated,
    onSecondaryContainer = DaybookColorsDark.textPrimary,
    tertiary = DaybookColorsDark.textPrimary,
    onTertiary = DaybookColorsDark.onSolid,
    background = DaybookColorsDark.bg,
    onBackground = DaybookColorsDark.textPrimary,
    surface = DaybookColorsDark.surface,
    onSurface = DaybookColorsDark.textPrimary,
    surfaceVariant = DaybookColorsDark.surfaceElevated,
    onSurfaceVariant = DaybookColorsDark.textMuted,
    error = DaybookColorsDark.danger,
    onError = DaybookColorsDark.onSolid,
    outline = DaybookColorsDark.outline,
    outlineVariant = DaybookColorsDark.outline,
    scrim = DaybookColorsDark.bg,
    surfaceTint = Color.Transparent
)

// The light counterpart — same role mapping onto [DaybookColorsLight].
private val LightScheme = lightColorScheme(
    primary = DaybookColorsLight.textPrimary,
    onPrimary = DaybookColorsLight.onSolid,
    primaryContainer = DaybookColorsLight.surfaceElevated,
    onPrimaryContainer = DaybookColorsLight.textPrimary,
    secondary = DaybookColorsLight.textPrimary,
    onSecondary = DaybookColorsLight.onSolid,
    secondaryContainer = DaybookColorsLight.surfaceElevated,
    onSecondaryContainer = DaybookColorsLight.textPrimary,
    tertiary = DaybookColorsLight.textPrimary,
    onTertiary = DaybookColorsLight.onSolid,
    background = DaybookColorsLight.bg,
    onBackground = DaybookColorsLight.textPrimary,
    surface = DaybookColorsLight.surface,
    onSurface = DaybookColorsLight.textPrimary,
    surfaceVariant = DaybookColorsLight.surfaceElevated,
    onSurfaceVariant = DaybookColorsLight.textMuted,
    error = DaybookColorsLight.danger,
    onError = DaybookColorsLight.onSolid,
    outline = DaybookColorsLight.outline,
    outlineVariant = DaybookColorsLight.outline,
    scrim = DaybookColorsLight.bg,
    surfaceTint = Color.Transparent
)

/**
 * The app theme. [themeId] is Daybook mode's palette id ([THEMES]) or "system" (Black/Light by the phone's dark mode),
 * [beastThemeId] is Beast Mode's own; [mode] picks which one is on screen. The
 * palette decides style (shapes, panels, fonts) AND dark/light. [accent] / [fontChoice] / [themeMode] / [darkStyle] /
 * [lightStyle] are legacy parameters kept so existing call sites compile; they no longer change anything.
 */
@Composable
fun DaybookTheme(
    themeId: String = THEMES[0].id,
    beastThemeId: String = BEAST_DEFAULT_THEME_ID,
    modeIn: AppMode = AppModeState.current,
    accent: AccentColor = AccentColor.DEFAULT,
    fontChoice: FontChoice = FontChoice.DEFAULT,
    themeMode: ThemeMode = ThemeMode.DEFAULT,
    darkStyle: DarkStyle = DarkStyle.DEFAULT,
    lightStyle: LightStyle = LightStyle.DEFAULT,
    cornerScale: Float = DEFAULT_CORNER_SCALE,
    // rec 4 — the user preference; OR-ed here with the OS ANIMATOR_DURATION_SCALE == 0 setting.
    reduceMotion: Boolean = false,
    // Settings > Appearance > Feel — app-wide "Vibration / Haptics" toggle, gating every
    // `rememberDaybookHaptics()` call site via `LocalHapticsEnabled` (see Haptics.kt).
    hapticsEnabled: Boolean = true,
    content: @Composable () -> Unit
) {
    val mode = AppModeState.override ?: modeIn
    val context = androidx.compose.ui.platform.LocalContext.current
    val osNoAnim = remember(context) {
        runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f
            )
        }.getOrDefault(1f) == 0f
    }
    val reduce = effectiveReduceMotion(reduceMotion, if (osNoAnim) 0f else 1f)

    val systemDark = isSystemInDarkTheme()
    val activeId = (if (mode == AppMode.Beast) beastThemeId.takeUnless { it.isBlank() || it == "FOLLOW" } ?: themeId else themeId)
    val target = themeOf(resolveThemeId(activeId, systemDark, beast = mode == AppMode.Beast))

    // Wallpaper theme (Android 12+): its accent comes from the wallpaper.
    T.wallAccent = if (android.os.Build.VERSION.SDK_INT >= 31) {
        remember(context) { androidx.compose.material3.dynamicDarkColorScheme(context).primary }
    } else null
    // A new theme blends in over ~0.45 s; the very first one goes straight in.
    if (!themeShown) { T.use(target); T.mix = 1f; themeShown = true }
    androidx.compose.runtime.LaunchedEffect(target.id) {
        T.use(target)
        androidx.compose.animation.core.animate(
            T.mix, 1f, animationSpec = androidx.compose.animation.core.tween(if (reduce) 0 else 450, easing = T.easing)
        ) { v, _ -> T.mix = v }
    }

    val dark = !target.light
    val typography = remember(target.style) { daybookTypographyFor(target.style) }
    val tc = remember(target) { target.toThemeColors() }
    // Glass / Aurora paint their light behind every page (ThemeBackdrop, placed by MainActivity), so the page colour
    // itself is see-through there; everything else keeps the solid palette background.
    val colors = remember(tc, target.style) { tc.toScheme().let { if (target.style.glassy) it.copy(bg = Color.Transparent) else it } }
    // LocalAccent is used for fills AND accent-coloured text across the app, so it carries the text-safe accent
    // (== the palette accent wherever that already reads at 4.5:1; nudged toward the text colour where it doesn't).
    val accentColor = target.accentAsText
    val onAccent = remember(accentColor) { onColor(accentColor) }
    val scheme = remember(target) { themedMaterialScheme(tc, tc.toScheme(), target) }
    val cardTints = remember(tc) { cardTintsFor(tc) }
    val appShapes = remember(target.style) { styleAppShapes(target.style) }
    val m3Shapes = remember(target.style) { styleM3Shapes(target.style) }

    // Status / navigation bar icons follow the palette.
    val view = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.SideEffect {
        val w = (view.context as? android.app.Activity)?.window ?: return@SideEffect
        androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    CompositionLocalProvider(
        LocalDaybookColors provides colors,
        LocalIsDark provides dark,
        LocalAccent provides accentColor,
        LocalOnAccent provides onAccent,
        LocalDaybookShapes provides appShapes,
        LocalReduceMotion provides reduce,
        LocalHapticsEnabled provides hapticsEnabled,
        LocalAppMode provides mode,
        LocalThemeId provides target.id,
        LocalPalette provides target,
        LocalCardTintSet provides cardTints,
        LocalThemeBeastAccent provides accentColor,
        // Ink for any Text/Icon that sets no colour (M3 default is black off a Material Surface) + visible caret/selection.
        androidx.compose.material3.LocalContentColor provides colors.textPrimary,
        androidx.compose.foundation.text.selection.LocalTextSelectionColors provides
            androidx.compose.foundation.text.selection.TextSelectionColors(accentColor, accentColor.copy(alpha = 0.35f))
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = typography,
            shapes = m3Shapes
        ) {
            // Glass / Aurora: the page colour is transparent, so paint the light/sky once behind the whole app.
            // ONE call site for `content` whatever the style: switching between a glassy and a solid palette
            // (e.g. entering Beast Mode with a different style) must not move the subtree to another composition
            // group, or MainApp's state (NavController!) resets and Beast Mode "bounces back" to Home.
            androidx.compose.foundation.layout.Box(
                if (target.style.glassy) Modifier.fillMaxSize().themedScreenBg() else Modifier.fillMaxSize()
            ) { content() }
        }
    }
}

/** The first theme was applied (later changes animate). */
private var themeShown = false

private fun materialSchemeFor(dark: Boolean, colors: DaybookColorScheme, accentColor: Color, onAccent: Color) =
    (if (dark) DarkScheme else LightScheme).copy(
        primary = accentColor,
        onPrimary = onAccent,
        secondary = accentColor,
        tertiary = accentColor,
        background = colors.bg,
        onBackground = colors.textPrimary,
        surface = colors.surface,
        onSurface = colors.textPrimary,
        surfaceVariant = colors.surfaceElevated,
        onSurfaceVariant = colors.textMuted,
        outline = colors.outline,
        outlineVariant = colors.outline,
        scrim = colors.bg
    )

/** Fully-populated M3 scheme for a non-LEGACY theme so default M3 controls match the theme. */
private fun themedMaterialScheme(t: ThemeColors, c: DaybookColorScheme, p: Palette): androidx.compose.material3.ColorScheme {
    val base = if (t.isDark) darkColorScheme() else lightColorScheme()
    val tertiary = androidx.compose.ui.graphics.lerp(t.accent, t.text, 0.35f)
    return base.copy(
        primary = t.accent,
        onPrimary = t.onAccent,
        primaryContainer = t.accentContainer,
        onPrimaryContainer = ensureContrast(t.text, listOf(t.accentContainer), 4.5f, if (t.isDark) Color.White else Color.Black),
        inversePrimary = t.accent,
        secondary = t.accent,
        onSecondary = t.onAccent,
        secondaryContainer = t.high,
        onSecondaryContainer = t.text,
        tertiary = tertiary,
        onTertiary = onColor(tertiary),
        tertiaryContainer = t.accentContainer,
        onTertiaryContainer = ensureContrast(t.text, listOf(t.accentContainer), 4.5f, if (t.isDark) Color.White else Color.Black),
        background = c.bg,
        onBackground = c.textPrimary,
        surface = c.surface,
        onSurface = c.textPrimary,
        surfaceVariant = c.surfaceElevated,
        onSurfaceVariant = c.textMuted,
        surfaceTint = Color.Transparent,
        inverseSurface = t.text,
        inverseOnSurface = t.bg,
        error = c.danger,
        onError = c.onSolid,
        errorContainer = androidx.compose.ui.graphics.lerp(t.surface, c.danger, 0.25f),
        onErrorContainer = ensureContrast(t.text, listOf(androidx.compose.ui.graphics.lerp(t.surface, c.danger, 0.25f)), 4.5f, if (t.isDark) Color.White else Color.Black),
        outline = c.outline,
        outlineVariant = c.outline,
        scrim = c.bg,
        surfaceBright = t.high,
        surfaceDim = t.bg,
        surfaceContainerLowest = t.bg,
        surfaceContainerLow = t.surface,
        surfaceContainer = t.surface,
        surfaceContainerHigh = t.high,
        surfaceContainerHighest = androidx.compose.ui.graphics.lerp(t.high, t.text, 0.06f)
    )
}

/**
 * Beast Mode's own theme — re-resolves dark/light + background style for a subtree that sits
 * inside the app-wide [DaybookTheme], keeping its typography, shapes, motion and haptics. When
 * [enabled] is false it re-provides the current values unchanged; the composable is always called
 * (never conditionally wrapped) so entering/leaving Beast Mode doesn't restructure — and reset —
 * the NavHost subtree beneath it. [accentFor] resolves the subtree's accent for the chosen mode.
 */
@Composable
fun DaybookModeOverride(
    enabled: Boolean,
    themeMode: ThemeMode,
    darkStyle: DarkStyle,
    lightStyle: LightStyle,
    accentFor: (dark: Boolean) -> Color,
    content: @Composable () -> Unit
) {
    // One call site for `content` in both states — an if/else around it would give the subtree a
    // different composition group and discard its state on every Beast Mode enter/leave.
    val systemDark = isSystemInDarkTheme()
    val outerColors = LocalDaybookColors.current
    val outerDark = LocalIsDark.current
    val outerAccent = LocalAccent.current
    val outerOnAccent = LocalOnAccent.current
    val outerScheme = MaterialTheme.colorScheme
    val dark = if (!enabled) outerDark else when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> systemDark
    }
    val colors = remember(enabled, dark, darkStyle, lightStyle, outerColors) {
        if (!enabled) outerColors else if (dark) darkSchemeFor(darkStyle) else lightSchemeFor(lightStyle)
    }
    val accentColor = if (enabled) accentFor(dark) else outerAccent
    val onAccent = remember(enabled, accentColor, outerOnAccent) {
        if (enabled) onAccentInk(accentColor) else outerOnAccent
    }
    val scheme = remember(enabled, dark, colors, accentColor, outerScheme) {
        if (enabled) materialSchemeFor(dark, colors, accentColor, onAccent) else outerScheme
    }
    CompositionLocalProvider(
        LocalDaybookColors provides colors,
        LocalIsDark provides dark,
        LocalAccent provides accentColor,
        LocalOnAccent provides onAccent,
        androidx.compose.material3.LocalContentColor provides colors.textPrimary,
        androidx.compose.foundation.text.selection.LocalTextSelectionColors provides
            androidx.compose.foundation.text.selection.TextSelectionColors(accentColor, accentColor.copy(alpha = 0.35f))
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
            content = content
        )
    }
}
