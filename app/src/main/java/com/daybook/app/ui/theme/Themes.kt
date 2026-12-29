package com.daybook.app.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * The app's themes are tube's palettes ([THEMES] in TubeThemes.kt) — one palette = one style + colours, persisted
 * by id in `app_settings.theme_id` ([canonicalThemeId]; "system" follows the phone's dark mode). This file maps a
 * [Palette] onto Daybook's own colour roles.
 */

/** One resolved palette as Daybook colour roles (+ derived ones). */
@Immutable
data class ThemeColors(
    val bg: Color,
    val surface: Color,
    /** surfaceHigh / surfaceElevated. */
    val high: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val isDark: Boolean
) {
    val onAccent: Color get() = onColor(accent)

    /** Tonal container for accent-tinted fills (selected chips, M3 primaryContainer). */
    val accentContainer: Color get() = lerp(surface, accent, if (isDark) 0.26f else 0.16f)

    private val faint: Color get() = ensureContrast(lerp(muted, bg, 0.38f), listOf(bg, surface, high, lerp(high, text, 0.1f)), 4.5f, muted)

    /** The app's [DaybookColorScheme]; the success/warning/danger signals are nudged until readable (>= 4.5:1). */
    fun toScheme(): DaybookColorScheme {
        val s = if (isDark) darkSignals() else lightSignals()
        val edge = if (isDark) Color(0x14FFFFFF) else Color(0x14000000)
        val on = listOf(bg, surface, high)
        fun sig(c: Color) = ensureContrast(c, on, 4.5f, text)
        val danger = sig(s.danger)
        val solidInk = listOf(sig(s.success), sig(s.warning), danger)
            .let { fills -> listOf(Color.Black, Color.White).maxBy { ink -> fills.minOf { wcag(ink, it) } } }
        return DaybookColorScheme(
            bg = bg,
            surface = surface,
            surfaceElevated = high,
            outline = ensureContrast(lerp(high, muted, 0.22f), listOf(bg), 1.3f, text),
            hairline = edge,
            border = edge,
            textPrimary = text,
            textMuted = muted,
            textFaint = faint,
            success = sig(s.success),
            warning = sig(s.warning),
            danger = danger,
            onSolid = solidInk
        )
    }
}

/** A palette's colours as [ThemeColors] (dark/light is the palette's own). */
fun Palette.toThemeColors() = ThemeColors(bg, surface1, surface2, textPrimary, textSecondary, accent, isDark = !light)

/** Back-compat for Beast code: there is no "LEGACY look" any more, so LEGACY never matches a real theme id. */
object ThemeIdCompat { const val LEGACY = "\u0000legacy-removed"; const val EMBER = "ember" }

/** The active palette's id ("system" resolved), provided by [DaybookTheme]. */
val LocalThemeId = staticCompositionLocalOf { THEMES[0].id }

/** The active palette, provided by [DaybookTheme]. */
val LocalPalette = staticCompositionLocalOf { THEMES[0] }

/** Beast Mode's accent: the active theme's own accent. */
val LocalThemeBeastAccent = staticCompositionLocalOf<Color?> { null }

// ---------------------------------------------------------------------------------------------
// Per-theme card tints (plan §4.4)
// ---------------------------------------------------------------------------------------------

/** The six tint hues + neutral, resolved for one theme+mode. Mirrors the `CardTints` API. */
@Immutable
class CardTintSet(
    val Lavender: CardTint,
    val Peach: CardTint,
    val Mint: CardTint,
    val Butter: CardTint,
    val SlateBlue: CardTint,
    val Rose: CardTint,
    val Neutral: CardTint
) {
    val ALL: List<CardTint> = listOf(Lavender, Peach, Mint, Butter, SlateBlue, Rose)
    private val overrides = mapOf(
        "LAVENDER" to Lavender, "PEACH" to Peach, "MINT" to Mint,
        "BUTTER" to Butter, "SLATE_BLUE" to SlateBlue, "ROSE" to Rose
    )

    fun byIndex(i: Int): CardTint = ALL[((i % ALL.size) + ALL.size) % ALL.size]
    fun byId(id: String): CardTint = ALL[kotlin.math.abs(id.hashCode()) % ALL.size]
    fun resolve(overrideName: String?, positionalIndex: Int): CardTint =
        overrides[overrideName] ?: byIndex(positionalIndex)

    companion object {
        /** The pre-redesign tints (LEGACY). */
        fun legacy(dark: Boolean): CardTintSet = if (dark) LEGACY_DARK else LEGACY_LIGHT

        private val LEGACY_DARK by lazy {
            CardTintSet(
                CardTintsDark.Lavender, CardTintsDark.Peach, CardTintsDark.Mint, CardTintsDark.Butter,
                CardTintsDark.SlateBlue, CardTintsDark.Rose, CardTintsDark.Neutral
            )
        }
        private val LEGACY_LIGHT by lazy {
            CardTintSet(
                CardTintsLight.Lavender, CardTintsLight.Peach, CardTintsLight.Mint, CardTintsLight.Butter,
                CardTintsLight.SlateBlue, CardTintsLight.Rose, CardTintsLight.Neutral
            )
        }
    }
}

/** Provided by [DaybookTheme] for non-LEGACY themes; null means "use the legacy tints". */
val LocalCardTintSet = staticCompositionLocalOf<CardTintSet?> { null }

/**
 * Plan §4.4: each tint is the theme accent family blended toward the tint hue at a fixed tone.
 * Fill = surface washed with (hue blended 25% to accent); text roles come from the theme so
 * `onFill` over `fill` stays >= 4.5:1 (the wash is deliberately faint).
 */
fun cardTintsFor(colors: ThemeColors): CardTintSet {
    val hues = CardTintSet.legacy(colors.isDark)
    fun tint(hue: CardTint): CardTint {
        val mix = lerp(hue.accent, colors.accent, 0.25f)
        val fill = lerp(colors.surface, mix, if (colors.isDark) 0.06f else 0.05f)
        val raised = lerp(colors.surface, mix, if (colors.isDark) 0.10f else 0.09f)
        val on = listOf(fill, raised, colors.bg)
        val ink = if (colors.isDark) Color.White else Color.Black
        val onFill = ensureContrast(colors.text, on, 4.5f, ink)
        return CardTint(
            fill = fill,
            fillRaised = raised,
            onFill = onFill,
            onFillMuted = ensureContrast(colors.muted, on, 4.5f, onFill),
            onFillFaint = ensureContrast(lerp(colors.muted, fill, 0.3f), on, 4.5f, onFill),
            accent = ensureContrast(mix, on, 3f, onFill)
        )
    }
    val s = colors.toScheme()
    val neutral = CardTint(s.surface, s.surfaceElevated, s.textPrimary, s.textMuted, s.textFaint, s.textMuted)
    return CardTintSet(
        tint(hues.Lavender), tint(hues.Peach), tint(hues.Mint), tint(hues.Butter),
        tint(hues.SlateBlue), tint(hues.Rose), neutral
    )
}
