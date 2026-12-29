package com.daybook.app.ui.workout.beast

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import com.daybook.app.data.workout.MuscleGroup
import com.daybook.app.ui.theme.CardTint
import com.daybook.app.ui.theme.CardTints
import com.daybook.app.ui.theme.DaybookColors
import com.daybook.app.ui.theme.LocalAccent
import com.daybook.app.ui.theme.LocalIsDark
import com.daybook.app.ui.theme.LocalDaybookColors
import com.daybook.app.ui.theme.DaybookColorScheme
import androidx.compose.ui.graphics.luminance
import androidx.compose.runtime.remember

/**
 * User request — "there is no new accent colors, add that also for beast mode": Beast Mode's
 * accent picker used to just reuse the app-wide [com.daybook.app.ui.theme.AccentColor] enum
 * (same 5 colours as Settings > Appearance). This is a separate, Beast-only palette — the
 * original 5 are kept unchanged (byte-identical [storageKey]s and values) so an install that
 * already picked one of them keeps looking the same and the Room column's own SQL
 * `defaultValue = "CORAL"` still resolves; 4 new, more saturated "gym" colours are added on top.
 * Persisted in the SAME `app_settings.workout_accent_color` column as before (a plain String —
 * no schema change) via [storageKey]; [fromKey] falls back to the historical default so an
 * unrecognised/blank value never crashes.
 */
enum class BeastAccentColor(val storageKey: String, val dark: Color, val light: Color) {
    // Reference-image orange (Steps screen): the Beast default.
    ORANGE("ORANGE", Color(0xFFFF6A2B), Color(0xFFB8380A)),
    MINT("MINT", Color(0xFF2DD4BF), Color(0xFF0F9488)),
    LAVENDER("LAVENDER", Color(0xFFA78BFA), Color(0xFF7C5CE0)),
    CORAL("CORAL", Color(0xFFFB7185), Color(0xFFE23D5B)),
    SKY("SKY", Color(0xFF60A5FA), Color(0xFF2563EB)),
    AMBER("AMBER", Color(0xFFFBBF24), Color(0xFFB7791F)),
    // New — Beast-only, not offered anywhere in the main app's Settings.
    CRIMSON("CRIMSON", Color(0xFFF43F5E), Color(0xFFBE123C)),
    ELECTRIC("ELECTRIC", Color(0xFF22D3EE), Color(0xFF0E7490)),
    VOLT("VOLT", Color(0xFFA3E635), Color(0xFF4D7C0F)),
    VIOLET("VIOLET", Color(0xFF8B5CF6), Color(0xFF6D28D9));

    fun colorFor(dark: Boolean): Color = if (dark) this.dark else this.light

    companion object {
        // User request — Beast Mode's default accent is AMBER (was CORAL; still selectable).
        val DEFAULT = ORANGE
        fun fromKey(k: String?): BeastAccentColor = entries.firstOrNull { it.storageKey == k } ?: DEFAULT
    }
}

/**
 * Beast accent: ALWAYS the active palette's accent (Beast has no accent picker of its own any
 * more — the same theme picker as the app drives it). Stored `workout_accent_color` values are
 * harmless and ignored. [themeBeastAccent] null (should not happen) falls back to the old orange.
 */
object BeastAccentResolver {
    fun resolve(
        @Suppress("UNUSED_PARAMETER") themeId: String,
        @Suppress("UNUSED_PARAMETER") storedKey: String?,
        isDark: Boolean,
        themeBeastAccent: Color?
    ): Color = themeBeastAccent ?: BeastAccentColor.DEFAULT.colorFor(isDark)

    /** Every dark palette gets the Beast ground. */
    fun useDeepGround(themeId: String, isDark: Boolean): Boolean = isDark
}

/**
 * Beast-only design tokens (BEAST_MODE_REDESIGN_PLAN.md §3). Scoped to `ui/workout` — nothing
 * outside Beast Mode reads from this file. Theme redesign (plan §6.1): the deep ground only
 * applies to dark Ember / LEGACY ([BeastAccentResolver.useDeepGround]); otherwise the theme's bg.
 */
object BeastPalette {
    @Composable
    fun ground(): Color = LocalBeastSurface.current.ground

    /** A soft top-down accent glow over [ground] in dark (as in the reference); flat in light. */
    @Composable
    fun groundBrush(): Brush {
        val g = ground()
        return if (LocalBeastSurface.current.dark) {
            Brush.verticalGradient(listOf(LocalAccent.current.copy(alpha = 0.10f), g, g))
        } else Brush.verticalGradient(listOf(g, g))
    }

    @Composable
    fun hotAccent(): Color = LocalAccent.current
}

/** The bold, tabular-figure numeral treatment (§3.4) for any number that matters — elapsed time,
 *  total volume, a set's weight×reps, a PR value. Everywhere else in Beast Mode keeps today's
 *  [com.daybook.app.ui.theme.DaybookText] roles unchanged. */
object BeastText {
    val BigNumber: TextStyle
        @Composable get() = MaterialTheme.typography.displaySmall.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum"
        )

    /** A smaller big-number for tiles/grids where the full [BigNumber] size would crowd. */
    val TileNumber: TextStyle
        @Composable get() = MaterialTheme.typography.titleLarge.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
            fontSize = 20.sp
        )

    /** Hero numeral (hydration ring centre, session totals). */
    val HeroNumber: TextStyle
        @Composable get() = MaterialTheme.typography.displayMedium.copy(
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum"
        )

    val MicroLabel: TextStyle
        @Composable get() = MaterialTheme.typography.labelSmall.copy(
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.1.sp
        )
}

/**
 * User request — "proper bold fonts ... that will only apply on beast mode." Takes the app's
 * currently-active [Typography] (so it still respects the user's [com.daybook.app.ui.theme.FontChoice]
 * and every size/line-height) and bumps only the label/title roles to the heaviest weight the
 * bundled variable fonts actually declare (Bold/700 — every [com.daybook.app.ui.theme.FontChoice]
 * family stops at 700, so requesting [FontWeight.Black] here would silently just resolve back to
 * Bold; asking for Bold directly is the real, visible weight bump). `display`/`headline` roles are
 * already Bold in the base scale, so they're left alone; `body` roles are deliberately untouched —
 * bolding a routine's notes/set values would hurt readability rather than read as "beast."
 * Applied by wrapping the Beast Mode nav-graph subtree in a nested `MaterialTheme(typography =
 * beastTypography(...))` (same colorScheme/shapes as the outer theme) — every existing
 * `DaybookText.*`/`MaterialTheme.typography.*` read inside that subtree picks this up for free,
 * with zero changes to the shared `ui/theme` scale or to individual Beast screens.
 */
fun beastTypography(base: Typography): Typography = base.copy(
    titleLarge = base.titleLarge.copy(fontWeight = FontWeight.Bold),
    titleMedium = base.titleMedium.copy(fontWeight = FontWeight.Bold),
    titleSmall = base.titleSmall.copy(fontWeight = FontWeight.Bold),
    labelLarge = base.labelLarge.copy(fontWeight = FontWeight.Bold),
    labelMedium = base.labelMedium.copy(fontWeight = FontWeight.Bold),
    labelSmall = base.labelSmall.copy(fontWeight = FontWeight.Bold)
)

/**
 * §3.7 — exercise/routine/history rows pick a [CardTint] keyed off [MuscleGroup] instead of always
 * [CardTints.Neutral]. Groups with no natural mapping fall back to Neutral. Independent of
 * `AddExerciseScreen`'s illustration mapping (a different concern — that one picks a `.webp`
 * asset, this one picks a colour).
 */
@Composable
fun muscleTint(group: MuscleGroup): CardTint = when (group) {
    MuscleGroup.CHEST, MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS -> BeastTints.Rose
    MuscleGroup.BICEPS, MuscleGroup.FOREARMS, MuscleGroup.LATS,
    MuscleGroup.UPPER_BACK, MuscleGroup.TRAPS -> BeastTints.SlateBlue
    MuscleGroup.ABDOMINALS, MuscleGroup.LOWER_BACK -> BeastTints.Butter
    MuscleGroup.QUADRICEPS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES,
    MuscleGroup.CALVES, MuscleGroup.ABDUCTORS, MuscleGroup.ADDUCTORS -> BeastTints.Mint
    MuscleGroup.CARDIO -> BeastTints.Peach
    MuscleGroup.FULL_BODY -> BeastTints.Lavender
    MuscleGroup.NECK, MuscleGroup.OTHER -> BeastTints.Neutral
}


/**
 * Beast surfaces + text tiers DERIVED from the active palette (so Beast changes with the theme
 * picker). Pure data: [BeastColors.derive] is JVM-testable. Every text tier is pushed (never the
 * surface) until it reads >= 4.5:1 on the ground and all three card surfaces.
 */
@androidx.compose.runtime.Immutable
data class BeastSurface(
    val dark: Boolean,
    val ground: Color,
    val cardTop: Color,
    val cardBottom: Color,
    val cardRaised: Color,
    val text: Color,
    val muted: Color,
    val faint: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val hues: Map<String, Color>,
    val accent: Color
) {
    val surfaces: List<Color> get() = listOf(ground, cardTop, cardBottom, cardRaised)
    fun hue(name: String): Color = hues[name] ?: hues.getValue("orange")
}

object BeastColors {
    private val labelDark = Color(0xFF1A0A00)

    private fun ensure(fg: Color, on: List<Color>, min: Float, toward: Color): Color {
        var c = fg
        var i = 0
        while (i < 30 && on.any { contrast(c, it) < min }) { c = androidx.compose.ui.graphics.lerp(c, toward, 0.08f); i++ }
        return if (on.any { contrast(c, it) < min }) toward else c
    }

    /** Beast look for a palette: ground = page, warm accent-tinted gradient card over surface1/2. */
    fun derive(p: com.daybook.app.ui.theme.Palette, accent: Color): BeastSurface {
        val dark = !p.light
        val lerp = androidx.compose.ui.graphics.lerp(p.surface1, accent, if (dark) 0.10f else 0.07f)
        val ground = p.bg
        val top = lerp
        val bottom = p.surface1
        val raised = p.surface2
        val surfaces = listOf(ground, top, bottom, raised)
        val ink = if (dark) Color.White else Color.Black
        val text = ensure(p.textPrimary, surfaces, 7f, ink)
        val muted = ensure(p.textSecondary, surfaces, 4.5f, text)
        val faint = ensure(androidx.compose.ui.graphics.lerp(muted, ground, 0.12f), surfaces, 4.5f, text)
        fun sig(d: Color, l: Color) = ensure(if (dark) d else l, surfaces, 4.5f, ink)
        val hues = mapOf(
            "lavender" to sig(Color(0xFFB7A0FF), Color(0xFF6B46D6)),
            "peach" to sig(Color(0xFFFF9A6B), Color(0xFFA83A08)),
            "mint" to sig(Color(0xFF6FE3BF), Color(0xFF0A6B61)),
            "butter" to sig(Color(0xFFF2D06B), Color(0xFF8A5A00)),
            "slate" to sig(Color(0xFF8FBDF5), Color(0xFF1D4FBF)),
            "rose" to sig(Color(0xFFFF8FB0), Color(0xFFB4234C)),
            "orange" to ensure(accent, surfaces, 4.5f, ink)
        )
        return BeastSurface(
            dark = dark, ground = ground, cardTop = top, cardBottom = bottom, cardRaised = raised,
            text = text, muted = muted, faint = faint,
            success = sig(Color(0xFF5EDB8A), Color(0xFF13703A)),
            warning = sig(Color(0xFFFBBF24), Color(0xFF8A5A00)),
            danger = sig(Color(0xFFFF7B7B), Color(0xFFB91C1C)),
            hues = hues, accent = accent
        )
    }

    /** Label colour on an accent-filled button: whichever of near-black / white reads better. */
    fun onAccent(accent: Color): Color =
        if (contrast(labelDark, accent) >= contrast(Color.White, accent)) labelDark else Color.White

    /**
     * Raised-button face: gradient stops + label, guaranteed >= 4.5:1 label contrast on every
     * stop. The base accent is nudged (never the label) when no label reaches 4.5 on it, and the
     * gradient spread shrinks until all three stops pass.
     */
    class ButtonFace(val hi: Color, val mid: Color, val lo: Color, val label: Color)

    fun buttonFace(accent: Color): ButtonFace {
        var base = accent
        var label = onAccent(base)
        var guard = 0
        while (contrast(label, base) < 4.7f && guard++ < 40) {
            base = androidx.compose.ui.graphics.lerp(base, if (label == labelDark) Color.White else Color.Black, 0.06f)
            label = onAccent(base)
        }
        var t = 1f
        var hi = androidx.compose.ui.graphics.lerp(base, Color.White, 0.18f)
        var lo = androidx.compose.ui.graphics.lerp(base, Color.Black, 0.22f)
        while (t > 0.05f && (contrast(label, hi) < 4.5f || contrast(label, lo) < 4.5f)) {
            t *= 0.7f
            hi = androidx.compose.ui.graphics.lerp(base, Color.White, 0.18f * t)
            lo = androidx.compose.ui.graphics.lerp(base, Color.Black, 0.22f * t)
        }
        if (contrast(label, hi) < 4.5f || contrast(label, lo) < 4.5f) { hi = base; lo = base }
        return ButtonFace(hi, base, lo, label)
    }

    /** Lighter / deeper stops of an accent for the ring gradient (graphic only, no text on it). */
    fun accentHi(accent: Color): Color = androidx.compose.ui.graphics.lerp(accent, Color.White, 0.18f)
    fun accentLo(accent: Color): Color = androidx.compose.ui.graphics.lerp(accent, Color.Black, 0.22f)

    fun contrast(a: Color, b: Color): Float {
        val x = a.luminance(); val y = b.luminance()
        return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
    }

    fun scheme(s: BeastSurface, accent: Color, base: DaybookColorScheme): DaybookColorScheme = base.copy(
        bg = s.ground,
        surface = s.cardBottom,
        surfaceElevated = s.cardRaised,
        outline = accent.copy(alpha = if (s.dark) 0.22f else 0.28f),
        hairline = accent.copy(alpha = if (s.dark) 0.28f else 0.32f),
        border = accent.copy(alpha = if (s.dark) 0.30f else 0.34f),
        textPrimary = s.text,
        textMuted = s.muted,
        textFaint = s.faint,
        success = s.success,
        warning = s.warning,
        danger = s.danger,
        onSolid = buttonFace(accent).label
    )
}

/** The Beast surfaces in effect (provided by [BeastMaterialTheme]; defaults to the default palette). */
val LocalBeastSurface = androidx.compose.runtime.staticCompositionLocalOf {
    BeastColors.derive(com.daybook.app.ui.theme.THEMES[0], com.daybook.app.ui.theme.THEMES[0].accent)
}

/** Beast-look drop-in for `CardTints`: same member names, card colours derived from the palette. */
object BeastTints {
    private fun t(hue: String, s: BeastSurface) = CardTint(
        fill = s.cardBottom,
        fillRaised = s.cardRaised,
        onFill = s.text,
        onFillMuted = s.muted,
        onFillFaint = s.faint,
        accent = s.hue(hue)
    )
    private val names = listOf("lavender", "peach", "mint", "butter", "slate", "rose")

    val Lavender: CardTint @Composable get() = t("lavender", LocalBeastSurface.current)
    val Peach: CardTint @Composable get() = t("peach", LocalBeastSurface.current)
    val Mint: CardTint @Composable get() = t("mint", LocalBeastSurface.current)
    val Butter: CardTint @Composable get() = t("butter", LocalBeastSurface.current)
    val SlateBlue: CardTint @Composable get() = t("slate", LocalBeastSurface.current)
    val Rose: CardTint @Composable get() = t("rose", LocalBeastSurface.current)
    val Neutral: CardTint @Composable get() = t("orange", LocalBeastSurface.current)
    val ALL: List<CardTint> @Composable get() = names.map { t(it, LocalBeastSurface.current) }

    @Composable fun byIndex(i: Int): CardTint = t(names[((i % 6) + 6) % 6], LocalBeastSurface.current)
    @Composable fun byId(id: String): CardTint = t(names[kotlin.math.abs(id.hashCode()) % 6], LocalBeastSurface.current)
    @Composable fun resolve(overrideName: String?, positionalIndex: Int): CardTint = byIndex(positionalIndex)
}

/**
 * Nested theme for the whole Beast subtree: shared components (fields, buttons, sheets, nav pill)
 * read [DaybookColors], so overriding [LocalDaybookColors] here restyles them all at once.
 */
@Composable
fun BeastMaterialTheme(
    inBeast: Boolean,
    accent: Color,
    typography: Typography,
    beastFont: Boolean,
    content: @Composable () -> Unit
) {
    val outer = LocalDaybookColors.current
    val outerScheme = MaterialTheme.colorScheme
    if (!inBeast) {
        MaterialTheme(colorScheme = outerScheme, typography = typography, shapes = MaterialTheme.shapes, content = content)
        return
    }
    val palette = com.daybook.app.ui.theme.LocalPalette.current
    val surface = remember(palette, accent) { BeastColors.derive(palette, accent) }
    val colors = remember(surface, accent, outer) { BeastColors.scheme(surface, accent, outer) }
    val cs = remember(colors, outerScheme, accent) {
        outerScheme.copy(
            background = colors.bg, surface = colors.surface, surfaceVariant = colors.surfaceElevated,
            surfaceContainer = colors.surface, surfaceContainerHigh = colors.surfaceElevated,
            surfaceContainerHighest = colors.surfaceElevated, surfaceContainerLow = colors.bg,
            onBackground = colors.textPrimary, onSurface = colors.textPrimary,
            onSurfaceVariant = colors.textMuted, outline = colors.border, outlineVariant = colors.hairline,
            primary = accent, onPrimary = BeastColors.buttonFace(accent).label,
            error = colors.danger
        )
    }
    val typo = if (beastFont) remember(typography) { beastFontTypography(typography) } else typography
    androidx.compose.runtime.CompositionLocalProvider(
        LocalDaybookColors provides colors,
        LocalBeastSurface provides surface
    ) {
        MaterialTheme(colorScheme = cs, typography = typo, shapes = MaterialTheme.shapes, content = content)
    }
}

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val Figtree = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.daybook.app.R.font.figtree, FontWeight.Normal, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(400))),
    androidx.compose.ui.text.font.Font(com.daybook.app.R.font.figtree, FontWeight.Medium, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(500))),
    androidx.compose.ui.text.font.Font(com.daybook.app.R.font.figtree, FontWeight.SemiBold, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(700))),
    androidx.compose.ui.text.font.Font(com.daybook.app.R.font.figtree, FontWeight.Bold, variationSettings = androidx.compose.ui.text.font.FontVariation.Settings(androidx.compose.ui.text.font.FontVariation.weight(800)))
)

/** Bold rounded-geometric sans (Figtree) for every Beast text role, as in the reference. */
fun beastFontTypography(b: Typography): Typography = b.copy(
    displayLarge = b.displayLarge.copy(fontFamily = Figtree, fontWeight = FontWeight.Bold),
    displayMedium = b.displayMedium.copy(fontFamily = Figtree, fontWeight = FontWeight.Bold),
    displaySmall = b.displaySmall.copy(fontFamily = Figtree, fontWeight = FontWeight.Bold),
    headlineLarge = b.headlineLarge.copy(fontFamily = Figtree, fontWeight = FontWeight.Bold),
    headlineMedium = b.headlineMedium.copy(fontFamily = Figtree, fontWeight = FontWeight.Bold),
    headlineSmall = b.headlineSmall.copy(fontFamily = Figtree, fontWeight = FontWeight.Bold),
    titleLarge = b.titleLarge.copy(fontFamily = Figtree),
    titleMedium = b.titleMedium.copy(fontFamily = Figtree),
    titleSmall = b.titleSmall.copy(fontFamily = Figtree),
    bodyLarge = b.bodyLarge.copy(fontFamily = Figtree),
    bodyMedium = b.bodyMedium.copy(fontFamily = Figtree),
    bodySmall = b.bodySmall.copy(fontFamily = Figtree),
    labelLarge = b.labelLarge.copy(fontFamily = Figtree),
    labelMedium = b.labelMedium.copy(fontFamily = Figtree),
    labelSmall = b.labelSmall.copy(fontFamily = Figtree)
)
