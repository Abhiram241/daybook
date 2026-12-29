package com.daybook.app.ui.theme

import com.daybook.app.R

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// ------------------------------------------------------------------ categories: how a theme draws (shapes, fonts, panels, quirks)

/**
 * A theme's category: everything but its colours. Each one has its own panels, corners, fonts, bottom bar,
 * chips, progress bars and a few quirks (see ThemeUi.kt). The player and Shorts look the same in all of them.
 */
enum class Style(val label: String, val blurb: String) {
    Classic("Classic", "Clean and familiar: crisp type, soft corners, quiet surfaces"),
    Glass("Glass", "Frosted panes over soft light, with crisp lit edges"),
    Aurora("Aurora", "Midnight glass under a slow curtain of northern light"),
    Terminal("Terminal", "A modern shell: mono type, prompts and a soft cursor"),
    Minimal("Minimal", "Quiet type, fine hairlines and room to breathe"),
    Reading("Reading", "Serif headlines, fine rules and warm paper, like a modern magazine"),
    Neon("Neon", "Fine lit tubes and soft halos on deep ink, like a bar sign at night"),
    Soft("Soft", "Rounded and calm: dusty pastels on soft, diffuse light");

    /** Corner radius of cards, sheets and menus. */
    val radius: Dp get() = when (this) {
        Classic -> 12.dp; Glass, Aurora -> 20.dp; Terminal -> 8.dp; Minimal -> 12.dp; Reading -> 12.dp; Neon -> 12.dp; Soft -> 20.dp
    }
    /** Smaller corner for thumbnails in rows, badges and chips' inner bits. */
    val small: Dp get() = if (this == Terminal) 6.dp else minOf(radius, 10.dp)
    /** Frosted, see-through panels. */
    val glassy get() = this == Glass || this == Aurora
    /** Flat rows split by hairlines instead of cards. */
    val lined get() = this == Terminal || this == Minimal
    /** Feed videos sit in their own card (panel). */
    val carded get() = this != Classic && !lined
    /** The bottom bar floats as a rounded pill above the page. */
    val floatingBar get() = this == Glass || this == Aurora || this == Soft
}

/**
 * A theme: its [style] plus colours: surfaces and text, the accent (watched bars, highlights) and [accent2]
 * (gradients, second glow), and the colours of buffered (saved ahead) and downloaded parts.
 */
data class Palette(
    val id: String, val label: String, val style: Style, val light: Boolean,
    val bg: Color, val surface1: Color, val surface2: Color, val surface3: Color, val divider: Color,
    val textPrimary: Color, val textSecondary: Color,
    val accent: Color, val accent2: Color, val glow3: Color,
    val saved: Color, val download: Color, val link: Color,
    /** Accent from the wallpaper (Material You, Android 12+). */
    val dynamic: Boolean = false,
    /** [accent] nudged toward the text colour until it reads as TEXT (>= 4.5:1) on bg and surfaces 1-2. Filled by [safe]. */
    val accentText: Color = Color.Unspecified,
) {
    val onAccent get() = onColor(accent)
    /** The accent as text colour: always >= 4.5:1 on the page and cards. */
    val accentAsText: Color get() = if (accentText == Color.Unspecified) accent else accentText
}

/**
 * Nudges [fg] toward [toward] in small steps until it has at least [min]:1 contrast on every colour in [on].
 * Ends at [toward], which callers pick as the palette's text colour (always readable on its own surfaces).
 */
fun ensureContrast(fg: Color, on: List<Color>, min: Float, toward: Color): Color {
    var c = fg
    var i = 0
    while (i < 24 && on.any { wcag(c, it) < min }) { c = lerp(c, toward, 0.08f); i++ }
    return if (on.any { wcag(c, it) < min }) toward else c
}

/**
 * Readability guarantees (a hard requirement, tested for every theme): text >= 4.5:1 on the page and every surface;
 * secondary text >= 4.5:1 on the page and cards; accents, link and the progress colours >= 3:1 on the page
 * (4.5:1 as text via [Palette.accentAsText]); the divider visible (>= 1.3:1). Colours that already pass are untouched.
 */
fun Palette.safe(): Palette {
    val ink = if (light) Color.Black else Color.White
    val grounds = listOf(bg, surface1, surface2)
    val tp = ensureContrast(textPrimary, grounds + surface3, 4.5f, ink)
    val ts = ensureContrast(textSecondary, grounds + surface3, 4.5f, tp)
    val acc = ensureContrast(accent, listOf(bg), 3f, tp)
    return copy(
        textPrimary = tp, textSecondary = ts, accent = acc,
        accent2 = ensureContrast(accent2, listOf(bg), 3f, tp),
        divider = ensureContrast(divider, listOf(bg), 1.3f, tp),
        saved = ensureContrast(saved, listOf(bg), 3f, tp),
        download = ensureContrast(download, listOf(bg), 3f, tp),
        link = ensureContrast(link, listOf(bg, surface1, surface2), 4.5f, tp),
        accentText = ensureContrast(acc, grounds, 4.5f, tp),
    )
}

private fun c(argb: Long) = Color(argb)

fun wcag(a: Color, b: Color): Float {
    val x = a.luminance(); val y = b.luminance()
    return (maxOf(x, y) + 0.05f) / (minOf(x, y) + 0.05f)
}
private val ON_DARK = Color(0xFF111111)
/** Text/icon colour on a filled [bg]: near-black or white, whichever reads better (WCAG contrast, not a brightness cut-off). */
fun onColor(bg: Color): Color {
    val dark = if (wcag(ON_DARK, bg) >= 4.5f) ON_DARK else Color.Black
    val best = if (wcag(dark, bg) >= wcag(Color.White, bg)) dark else Color.White
    return best
}

/** A theme from its background, text and colours; raised surfaces are the background moved toward the text. */
private fun theme(
    id: String, label: String, style: Style, bg: Long, text: Long,
    accent: Long, saved: Long, download: Long,
    accent2: Long = accent, glow3: Long = saved, link: Long? = null, dynamic: Boolean = false,
): Palette {
    val b = c(bg); val t = c(text)
    val light = b.luminance() > 0.5f
    val k = if (light) 0.83f else 1f // light surfaces need smaller steps
    val acc = c(accent)
    // Dark Neon / Soft / Aurora / Reading grounds: tint each raised step a touch toward the accent so steps read as the
    // theme's own hue instead of a muddy neutral grey (kept tiny: text contrast is re-checked by safe()).
    val tint = if (!light && (style == Style.Neon || style == Style.Soft || style == Style.Aurora || style == Style.Reading)) 0.05f else 0f
    fun step(a: Float) = lerp(lerp(b, t, a * k), acc, tint * (a / 0.18f).coerceAtMost(1f))
    // Glass / Aurora panes carry their own lit rims, so the divider is quieter there (harsh borders look cheap on frost)
    val div = when (style) { Style.Minimal -> 0.14f; Style.Terminal -> 0.15f; Style.Reading, Style.Neon, Style.Soft -> 0.16f; Style.Glass, Style.Aurora -> 0.17f; else -> 0.22f }
    val m = style == Style.Minimal
    return Palette(
        // Minimal: quieter steps and a finer divider (its hairlines are the whole design, so they whisper)
        id, label, style, light, b, step(if (m) 0.045f else 0.06f), step(if (m) 0.09f else 0.12f),
        step(if (m) 0.15f else 0.18f), lerp(b, t, div * k),
        t, lerp(t, b, if (light) 0.28f else 0.33f), // secondary text ≥4.5:1 on cards too
        acc, c(accent2), c(glow3), c(saved), c(download), c(link ?: if (light) accent else saved),
        dynamic,
    )
}

private const val WHITE = 0xFFF1F1F1
private const val INK = 0xFF0F0F0F

/** Every built-in theme, grouped by [Style] in the order Settings shows them. Helm's looks keep their names. */
internal val RAW_THEMES: List<Palette> = listOf(
    // ---- Classic: clean and familiar: true neutral greys in even steps (no muddy mid-greys), soft-white text
    // (pure white glares on black), a signal red that warms into magenta along progress bars, and one colour per theme
    Palette("black", "Black", Style.Classic, false, c(0xFF000000), c(0xFF111111), c(0xFF1E1E1E), c(0xFF2B2B2B), c(0xFF2E2E2E), c(0xFFF1F1F1), c(0xFFA6A6A6),
        c(0xFFFF0033), c(0xFFFF2791), c(0xFF29B6F6), c(0xFF29B6F6), c(0xFF66BB6A), c(0xFF3EA6FF)),
    Palette("dark", "Dark", Style.Classic, false, c(0xFF0F0F0F), c(0xFF1A1A1A), c(0xFF242424), c(0xFF323232), c(0xFF303030), c(0xFFF1F1F1), c(0xFFAAAAAA),
        c(0xFFFF0033), c(0xFFFF2791), c(0xFF29B6F6), c(0xFF29B6F6), c(0xFF66BB6A), c(0xFF3EA6FF)),
    Palette("light", "Light", Style.Classic, true, c(0xFFFFFFFF), c(0xFFF4F4F4), c(0xFFEBEBEB), c(0xFFDEDEDE), c(0xFFE5E5E5), c(INK), c(0xFF5F5F5F),
        c(0xFFFF0033), c(0xFFE8127E), c(0xFF0288D1), c(0xFF0288D1), c(0xFF2E7D32), c(0xFF065FD4)),
    theme("wallpaper", "Wallpaper", Style.Classic, 0xFF000000, WHITE, 0xFFFF0033, 0xFF29B6F6, 0xFF66BB6A, link = 0xFF3EA6FF, dynamic = true),
    theme("midnight", "Midnight", Style.Classic, 0xFF0B0D12, 0xFFEDF0F5, 0xFF7AA7FF, 0xFF29B6F6, 0xFF66BB6A, accent2 = 0xFFB69CFF, link = 0xFF8AB4F8),
    theme("studio", "Studio", Style.Classic, 0xFF0F0F12, WHITE, 0xFFB79CFF, 0xFF29B6F6, 0xFF66BB6A, accent2 = 0xFFE58CFF),
    theme("daylight", "Daylight", Style.Classic, 0xFFFFFFFF, INK, 0xFF15803D, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFF0D9488, link = 0xFF065FD4),

    // ---- Glass: deep tinted grounds, accents kept to one family so the light behind the panes reads as one room
    theme("glass", "Frost", Style.Glass, 0xFF0A0C14, 0xFFF2F4F8, 0xFFB4C0FF, 0xFF7DD3FC, 0xFF86EFAC, accent2 = 0xFFC4B5FD, glow3 = 0xFF67E8F9),
    theme("obsidian", "Obsidian", Style.Glass, 0xFF0B0B0D, 0xFFF3EFE7, 0xFFE5C38A, 0xFF93C5FD, 0xFF86EFAC, accent2 = 0xFFC9A26B, glow3 = 0xFF9A8466),
    theme("lagoon", "Lagoon", Style.Glass, 0xFF04141A, 0xFFE6F4F5, 0xFF5EEAD4, 0xFFFDE68A, 0xFFBEF264, accent2 = 0xFF7DD3FC, glow3 = 0xFF2DD4BF),
    theme("amethyst", "Amethyst", Style.Glass, 0xFF0F0A1A, 0xFFF3ECFA, 0xFFC9A7FF, 0xFF93C5FD, 0xFF6EE7B7, accent2 = 0xFFF0ABCB, glow3 = 0xFF8B7CF6),
    theme("peach", "Peach", Style.Glass, 0xFF140D0F, 0xFFFAEDEB, 0xFFFFB4A8, 0xFF93C5FD, 0xFF86EFAC, accent2 = 0xFFFFD3A8, glow3 = 0xFFE879A8),
    theme("smoke", "Smoke", Style.Glass, 0xFF0D0E11, 0xFFEDEEF0, 0xFFE4E4E7, 0xFF93C5FD, 0xFF86EFAC, accent2 = 0xFF9CA3AF, glow3 = 0xFF64748B),
    theme("glass-light", "Frost Light", Style.Glass, 0xFFEEF1F8, 0xFF12152A, 0xFF4F46E5, 0xFF0284C7, 0xFF15803D, accent2 = 0xFF0EA5E9, glow3 = 0xFFA78BFA),
    theme("pearl", "Pearl", Style.Glass, 0xFFF8F4F3, 0xFF231519, 0xFFBE185D, 0xFF0891B2, 0xFF16A34A, accent2 = 0xFFD4A373, glow3 = 0xFFF9A8D4),

    // ---- Aurora: night grounds, each sky one harmony of three softened lights (curtain, fringe, glow) instead of a rainbow
    theme("aurora", "Aurora", Style.Aurora, 0xFF060A14, 0xFFE8EDF5, 0xFF6EE7B7, 0xFF93C5FD, 0xFFFCD34D, accent2 = 0xFF7DD3FC, glow3 = 0xFFA5B4FC),
    theme("borealis", "Borealis", Style.Aurora, 0xFF03100F, 0xFFE4F2EF, 0xFF5EEAD4, 0xFF93C5FD, 0xFFFDE68A, accent2 = 0xFFA7F3D0, glow3 = 0xFFD8B4FE),
    theme("polar", "Polar", Style.Aurora, 0xFF070A10, 0xFFEEF2F7, 0xFFBAE6FD, 0xFFA5B4FC, 0xFF86EFAC, accent2 = 0xFFC7D2FE, glow3 = 0xFF99F6E4),
    theme("dusk", "Dusk", Style.Aurora, 0xFF100A14, 0xFFF4EAF0, 0xFFF9A8D4, 0xFF93C5FD, 0xFF86EFAC, accent2 = 0xFFC4B5FD, glow3 = 0xFFFDBA74),
    theme("solstice", "Solstice", Style.Aurora, 0xFF0D0A07, 0xFFF6EDE3, 0xFFF5C77E, 0xFF93C5FD, 0xFF86EFAC, accent2 = 0xFFF4B4A4, glow3 = 0xFFE9D5B7),
    theme("aurora-light", "Aurora Light", Style.Aurora, 0xFFF4F6FA, 0xFF0F172A, 0xFF047857, 0xFF2563EB, 0xFFB45309, accent2 = 0xFF0369A1, glow3 = 0xFF6D28D9),

    // ---- Terminal: modern shell schemes: soft ink grounds (no pure black), text a touch off-white, one prompt colour
    // with a quiet second (links, syntax-like highlights) from the same mood instead of CRT primaries
    theme("terminal", "Teal", Style.Terminal, 0xFF0D1012, 0xFFDCE3E1, 0xFF5EEAD4, 0xFFE8C77A, 0xFFA3D977, accent2 = 0xFF7DB8F0, link = 0xFF8CC8FF),
    theme("carbon", "Carbon", Style.Terminal, 0xFF101113, 0xFFE6E4EF, 0xFFC4A7FF, 0xFFF2C38B, 0xFF9BD3A4, accent2 = 0xFF8FB8FF, link = 0xFFB4C8FF),
    theme("phosphor", "Phosphor", Style.Terminal, 0xFF0A0F0B, 0xFFCFE8D3, 0xFF7EE29B, 0xFFE6C86E, 0xFF6FD0E0, accent2 = 0xFFA7E8B5, link = 0xFF8FDCE8),
    theme("amber-crt", "Amber", Style.Terminal, 0xFF120E09, 0xFFF2E3CB, 0xFFF5B85C, 0xFF8EC5E8, 0xFFB5D57A, accent2 = 0xFFE89A5B, link = 0xFFF7CB8A),
    theme("ice", "Ice", Style.Terminal, 0xFF0B0F16, 0xFFD8E2EE, 0xFF8AB4F8, 0xFFE9C46A, 0xFF9DD39A, accent2 = 0xFFB4A7F5, link = 0xFFA8C7FA),
    theme("terminal-light", "Terminal Light", Style.Terminal, 0xFFF7F7F4, 0xFF1A1F1E, 0xFF0F766E, 0xFFB45309, 0xFF4D7C0F, accent2 = 0xFF2563EB),
    theme("sunlit", "Sunlit", Style.Terminal, 0xFFF8F2E4, 0xFF22201C, 0xFFA64B1E, 0xFF0369A1, 0xFF4D7C0F, accent2 = 0xFF7C5E10),

    // ---- Minimal: neutrals with a whisper of temperature, ink for the accent (or one quiet colour), softer hairlines
    theme("minimal", "Minimal", Style.Minimal, 0xFF09090A, 0xFFF2F2F3, 0xFFF2F2F3, 0xFF8FA3BF, 0xFF8FCBA4, link = 0xFFA9C1E8),
    theme("onyx", "Onyx", Style.Minimal, 0xFF0C0B0A, 0xFFF1ECE4, 0xFFD8BF97, 0xFF9FB0C8, 0xFF9CC9A7, link = 0xFFE2CDA8),
    theme("fog", "Fog", Style.Minimal, 0xFF0F1217, 0xFFE6EAF0, 0xFFC5D0DE, 0xFF8EA5C4, 0xFF8FCBA4, link = 0xFFA9C1E8),
    theme("graphite", "Graphite", Style.Minimal, 0xFF161618, 0xFFE9E9EB, 0xFF8EABF2, 0xFF9A9AA3, 0xFF8FCBA4, link = 0xFF9DB7F5),
    theme("minimal-light", "Minimal Light", Style.Minimal, 0xFFFFFFFF, 0xFF0A0A0B, 0xFF0A0A0B, 0xFF64748B, 0xFF15803D, link = 0xFF1D4ED8),
    theme("ink", "Ink", Style.Minimal, 0xFFFAF9F6, 0xFF1A1815, 0xFFB42318, 0xFF64748B, 0xFF15803D, link = 0xFF1D4ED8),
    theme("sand", "Sand", Style.Minimal, 0xFFF3EEE5, 0xFF1F1B16, 0xFF1F1B16, 0xFF8A7F70, 0xFF3F6B45, link = 0xFF7C4A1E),

    // ---- Reading: warm paper and ink — grounds with a little warmth (never blue-black), ivory text, one refined
    // printer's colour each for the accent and a quiet second from the same press
    theme("warm", "Warm", Style.Reading, 0xFF1A1816, 0xFFEEE8DF, 0xFFE08A6A, 0xFFD9B77E, 0xFF9DBF98, accent2 = 0xFFD9B77E),
    theme("classic", "Classic", Style.Reading, 0xFF15171B, 0xFFE7E4DE, 0xFFE3B38A, 0xFF8FBCD8, 0xFF94BBA9, accent2 = 0xFF8FBCD8),
    theme("claret", "Claret", Style.Reading, 0xFF141012, 0xFFF0E8E6, 0xFFE0939F, 0xFFC9A46A, 0xFF9CC2A0, accent2 = 0xFFC9A46A),
    theme("nocturne", "Nocturne", Style.Reading, 0xFF0F0E18, 0xFFECE8F4, 0xFFE2C27A, 0xFFB3A6E8, 0xFF85CBA8, accent2 = 0xFFB3A6E8),
    theme("mocha", "Mocha", Style.Reading, 0xFF1A1512, 0xFFEEE5DA, 0xFFD2AC82, 0xFF93B6D3, 0xFFA6C38C, accent2 = 0xFFB98A6A),
    theme("warm-light", "Warm Light", Style.Reading, 0xFFFAF7F1, 0xFF1E1B17, 0xFFA94E2E, 0xFFA8741C, 0xFF3D7A66, accent2 = 0xFFA8741C),
    theme("classic-light", "Classic Light", Style.Reading, 0xFFF8F7F4, 0xFF1A1C20, 0xFF9C4A22, 0xFF0B5F8A, 0xFF3D7A66, accent2 = 0xFF0B5F8A),
    theme("nocturne-light", "Nocturne Light", Style.Reading, 0xFFFAF8F3, 0xFF1C1830, 0xFF8A5E00, 0xFF5B4BB7, 0xFF2F7D5B, accent2 = 0xFF5B4BB7),
    theme("paper", "Paper", Style.Reading, 0xFFF3ECDD, 0xFF2A241C, 0xFF8A4B2A, 0xFF2B6F8E, 0xFF3F7D3A, accent2 = 0xFF6E5A2E),

    // ---- Neon: a cocktail-bar sign rather than an arcade: deep inky grounds with a breath of the light's hue (never
    // flat black), soft-white text, one luminous tube colour each with a second from the same family for the gradient
    theme("cyber", "Cyber", Style.Neon, 0xFF080A0F, 0xFFE8EDF3, 0xFF5EDCF0, 0xFFF2D58C, 0xFF9EE6A4, accent2 = 0xFF8FA2FF),
    theme("noir", "Noir", Style.Neon, 0xFF0C0A09, 0xFFF3EDE4, 0xFFF0C77E, 0xFF8FC4EA, 0xFF9CD9A6, accent2 = 0xFFF2A0A8),
    theme("synthwave", "Synthwave", Style.Neon, 0xFF110916, 0xFFF4EAF1, 0xFFFF6FC8, 0xFF7FDCE6, 0xFFA8E6A1, accent2 = 0xFFFFA77E),
    theme("acid", "Acid", Style.Neon, 0xFF080B09, 0xFFE9F2E6, 0xFFB6EE62, 0xFFF2A3C8, 0xFFF0DD80, accent2 = 0xFF5FE3B4),
    theme("vapor", "Vapor", Style.Neon, 0xFF0D0819, 0xFFF2EAFA, 0xFFFF8FD6, 0xFFC4EE9E, 0xFFFFEFA6, accent2 = 0xFF86D6FF),
    theme("ultraviolet", "Ultraviolet", Style.Neon, 0xFF0B0816, 0xFFEEEAFA, 0xFFB7A0FF, 0xFF7FDCEB, 0xFFA8E0A0, accent2 = 0xFFE6A8FF),
    theme("redline", "Redline", Style.Neon, 0xFF0E0809, 0xFFF4ECEA, 0xFFFF5468, 0xFF7CC4F0, 0xFF86DCA0, accent2 = 0xFFFF9A6E),

    // ---- Soft: modern and calm: deep grounds with a breath of the theme's hue (never navy-default or flat black),
    // soft-white text, dusty pastel accents (no shouting 500s) with a second from the same family, so gradients read tonal
    theme("slate", "Slate", Style.Soft, 0xFF0F1218, 0xFFE6E9EF, 0xFF9DB4E0, 0xFFC3B6E8, 0xFF9CCFB0, accent2 = 0xFFB8A9E3),
    theme("ocean", "Ocean", Style.Soft, 0xFF0A1419, 0xFFE2ECEF, 0xFF7FC4D6, 0xFF8FD3C1, 0xFFE8C98A, accent2 = 0xFF8FB3E0),
    theme("forest", "Forest", Style.Soft, 0xFF0D1310, 0xFFE3ECE6, 0xFF8DC4A0, 0xFFD9C38A, 0xFF8EC2DA, accent2 = 0xFFB5CF8E),
    theme("rose", "Rose", Style.Soft, 0xFF150F12, 0xFFF3E8EC, 0xFFE7A3B8, 0xFFB9A7E0, 0xFF9ED4BC, accent2 = 0xFFE9B7A2),
    theme("grape", "Grape", Style.Soft, 0xFF120F1A, 0xFFECE7F5, 0xFFB9A0E8, 0xFF8ECCDA, 0xFFE3CB86, accent2 = 0xFFD9A3D6),
    theme("ember", "Ember", Style.Soft, 0xFF140E0C, 0xFFF2E8E2, 0xFFEBA07E, 0xFFE8C98A, 0xFF94D1B5, accent2 = 0xFFE58F8F),
    theme("olive", "Olive", Style.Soft, 0xFF12130E, 0xFFEBECE0, 0xFFC2C98A, 0xFFDDB27E, 0xFF92C0C4, accent2 = 0xFFD9C27E),
    theme("crimson", "Crimson", Style.Soft, 0xFF110B0C, 0xFFF2EAEA, 0xFFE07A7F, 0xFFE6BE7E, 0xFF8FD0AE, accent2 = 0xFFE9A07E),
    theme("slate-light", "Slate Light", Style.Soft, 0xFFF6F7F9, 0xFF151A24, 0xFF3F5F9A, 0xFF6D55B8, 0xFF2F7A52, accent2 = 0xFF6A5FB0),
    theme("cashmere", "Cashmere", Style.Soft, 0xFFF5F0EA, 0xFF2A221E, 0xFF8C4F62, 0xFF4F6FA0, 0xFF3F7A55, accent2 = 0xFFB07D5A),
    theme("mint", "Mint", Style.Soft, 0xFFF2F7F4, 0xFF14201A, 0xFF2A7259, 0xFF3C67B0, 0xFFA8671C, accent2 = 0xFF3E8C8A),
    theme("sakura", "Sakura", Style.Soft, 0xFFFBF4F5, 0xFF2A1A20, 0xFFB4466B, 0xFF6F55B5, 0xFF2F7D5B, accent2 = 0xFFC8705A),
    theme("sky", "Sky", Style.Soft, 0xFFF3F6FB, 0xFF121A2B, 0xFF3563B8, 0xFF2A7D96, 0xFF2F7D4A, accent2 = 0xFF4F8FB8),
    theme("lavender", "Lavender", Style.Soft, 0xFFF6F3FA, 0xFF1D1730, 0xFF6E52B8, 0xFFB04A7A, 0xFF2F7D74, accent2 = 0xFFA35AB0),

    // ---- More Daybook palettes (dark and light across styles): each keeps its style's mood; safe() guarantees contrast
    theme("sunset", "Sunset", Style.Classic, 0xFF140C0E, 0xFFF6EDE8, 0xFFFF7A59, 0xFFFFC46B, 0xFF7BD6A0, accent2 = 0xFFFF4F8B),
    theme("tide", "Tide", Style.Classic, 0xFFF3FAFC, 0xFF0B1E26, 0xFF0B7A94, 0xFF0369A1, 0xFF2E7D32, accent2 = 0xFF0EA5A5),
    theme("meadow", "Meadow", Style.Classic, 0xFFF6FBF3, 0xFF13200F, 0xFF2E7D32, 0xFF0288D1, 0xFF4D7C0F, accent2 = 0xFF65A30D),
    theme("deepsea", "Deep Sea", Style.Glass, 0xFF050F1C, 0xFFE6F0FA, 0xFF7CC4FF, 0xFF5EEAD4, 0xFF86EFAC, accent2 = 0xFF38BDF8, glow3 = 0xFF3B82F6),
    theme("rosewater", "Rosewater", Style.Glass, 0xFFFBF1F3, 0xFF2A1218, 0xFFBE3A6B, 0xFF0E7490, 0xFF15803D, accent2 = 0xFFE08A6A, glow3 = 0xFFF3A6C0),
    theme("verdant", "Verdant", Style.Aurora, 0xFF040E08, 0xFFE6F2E8, 0xFF86EFAC, 0xFF7DD3FC, 0xFFFDE68A, accent2 = 0xFFBEF264, glow3 = 0xFF5EEAD4),
    theme("embersky", "Ember Sky", Style.Aurora, 0xFF0E0806, 0xFFF6EAE2, 0xFFFFA26B, 0xFF93C5FD, 0xFF86EFAC, accent2 = 0xFFF472B6, glow3 = 0xFFFCD34D),
    theme("moss", "Moss", Style.Terminal, 0xFF0F120D, 0xFFDDE5D6, 0xFFA3C98A, 0xFFE6C86E, 0xFF7DCFD0, accent2 = 0xFFC9B26B, link = 0xFF9ED0DC),
    theme("papershell", "Paper Shell", Style.Terminal, 0xFFF2F1EC, 0xFF1B1D1F, 0xFF3B5BDB, 0xFFB45309, 0xFF15803D, accent2 = 0xFF7C3AED),
    theme("mist", "Mist", Style.Minimal, 0xFFF2F5F8, 0xFF0F1720, 0xFF2B4C7E, 0xFF64748B, 0xFF15803D, link = 0xFF1D4ED8),
    theme("charcoal", "Charcoal", Style.Minimal, 0xFF121212, 0xFFEDEDED, 0xFFE8B86A, 0xFF9AA5B8, 0xFF8FCBA4, link = 0xFFE8C98A),
    theme("sepia", "Sepia", Style.Reading, 0xFFF2E8D5, 0xFF3B2F20, 0xFF8B3A1D, 0xFF2B6F8E, 0xFF4A7A3A, accent2 = 0xFF8A6A2E),
    theme("evergreen", "Evergreen", Style.Reading, 0xFF0E1511, 0xFFE8EBDD, 0xFFC9B26B, 0xFF8FBCD8, 0xFF9DBF98, accent2 = 0xFF8DC4A0),
    theme("peony", "Peony", Style.Soft, 0xFFFCF3F6, 0xFF2B1620, 0xFFC0306E, 0xFF5A6FB5, 0xFF2F7D5B, accent2 = 0xFFE07A9B),
    theme("dune", "Dune", Style.Soft, 0xFFF7F0E4, 0xFF2C2218, 0xFF8A4818, 0xFF3D6F8A, 0xFF4D7C3A, accent2 = 0xFFC8963E),
    theme("orchid", "Orchid", Style.Soft, 0xFF140E17, 0xFFF1E8F4, 0xFFD9A0E8, 0xFF8ECCDA, 0xFFA8DDB0, accent2 = 0xFFF0A6C4),

    // ---- Vibrant (Beast Mode's picks): high-energy single-hue accents. Dark ones are lit tubes on inky grounds (Neon),
    // the Day ones are the same hues deepened for white grounds (Classic); safe() keeps every pair readable.
    theme("electric", "Electric", Style.Neon, 0xFF050A16, 0xFFEAF2FF, 0xFF3D8BFF, 0xFF5EE1FF, 0xFF7CFFB2, accent2 = 0xFF00E5FF),
    theme("volt", "Volt", Style.Neon, 0xFF090C04, 0xFFF4F8E6, 0xFFD4FF00, 0xFF7CF5FF, 0xFFA6FF5C, accent2 = 0xFF7DFF3B),
    theme("magma", "Magma", Style.Neon, 0xFF120705, 0xFFFFEFE8, 0xFFFF5A1F, 0xFFFFC857, 0xFF7BE0A0, accent2 = 0xFFFF2E63),
    theme("plasma", "Plasma", Style.Neon, 0xFF0D0616, 0xFFF6ECFF, 0xFFC13BFF, 0xFF5EE1FF, 0xFFB6FF6B, accent2 = 0xFFFF3DA8),
    theme("toxic", "Toxic", Style.Neon, 0xFF030D08, 0xFFE8FFF0, 0xFF00FF85, 0xFFFFE14D, 0xFF5EE1FF, accent2 = 0xFF00D9C0),
    theme("solar", "Solar", Style.Neon, 0xFF100C02, 0xFFFFF5DC, 0xFFFFB800, 0xFF5EE1FF, 0xFF9BF06A, accent2 = 0xFFFF6A00),
    theme("electric-day", "Electric Day", Style.Classic, 0xFFFFFFFF, 0xFF0A1020, 0xFF1F4FFF, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFF00A3C4),
    theme("magma-day", "Magma Day", Style.Classic, 0xFFFFFAF7, 0xFF1A0C08, 0xFFE5400A, 0xFFB45309, 0xFF2E7D32, accent2 = 0xFFD6104F),
    theme("volt-day", "Volt Day", Style.Classic, 0xFFFAFFF0, 0xFF10140A, 0xFF4C8C00, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFF8AA800),
    theme("plasma-day", "Plasma Day", Style.Classic, 0xFFFCF8FF, 0xFF1A0B2A, 0xFF9B1FE0, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFFD6107A),
    theme("toxic-day", "Toxic Day", Style.Classic, 0xFFF4FFF8, 0xFF08140D, 0xFF00864F, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFF00968A),
    theme("solar-day", "Solar Day", Style.Classic, 0xFFFFFBF0, 0xFF1F1500, 0xFFA85F00, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFFD94F00),
    // More Beast picks: dark tubes on inky grounds + deepened Day twins.
    theme("cyberpop", "Cyber Pop", Style.Neon, 0xFF04080F, 0xFFE9FBFF, 0xFF00F0FF, 0xFFFFE14D, 0xFFB6FF6B, accent2 = 0xFFFF2BD6),
    theme("inferno", "Inferno", Style.Neon, 0xFF140503, 0xFFFFEEE6, 0xFFFF3B1F, 0xFFFFC857, 0xFF7BE0A0, accent2 = 0xFFFFB000),
    theme("limepunch", "Lime Punch", Style.Neon, 0xFF0A0F03, 0xFFF6FFE0, 0xFFB6FF1A, 0xFF7CF5FF, 0xFFA6FF5C, accent2 = 0xFFFF3DA8),
    theme("violetstorm", "Violet Storm", Style.Neon, 0xFF0A0617, 0xFFF0EAFF, 0xFF8B5CFF, 0xFF5EE1FF, 0xFFB6FF6B, accent2 = 0xFF00D4FF),
    theme("hotpink", "Hot Pink", Style.Neon, 0xFF14050E, 0xFFFFEAF4, 0xFFFF2E93, 0xFFFFC857, 0xFF7BE0A0, accent2 = 0xFFFF7A00),
    theme("goldrush", "Gold Rush", Style.Neon, 0xFF0F0B02, 0xFFFFF6D6, 0xFFFFD21F, 0xFF5EE1FF, 0xFF9BF06A, accent2 = 0xFFFF8A00),
    theme("aquasurge", "Aqua Surge", Style.Neon, 0xFF02100F, 0xFFE5FFFB, 0xFF1FFFD0, 0xFFFFE14D, 0xFF7CFFB2, accent2 = 0xFF1E90FF),
    theme("cyberpop-day", "Cyber Pop Day", Style.Classic, 0xFFF5FEFF, 0xFF05161C, 0xFF007C8C, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFFC0179F),
    theme("inferno-day", "Inferno Day", Style.Classic, 0xFFFFF8F5, 0xFF1F0804, 0xFFD22A0A, 0xFFB45309, 0xFF2E7D32, accent2 = 0xFFC77700),
    theme("limepunch-day", "Lime Punch Day", Style.Classic, 0xFFFBFFEC, 0xFF121A06, 0xFF5A8F00, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFFD6107A),
    theme("violetstorm-day", "Violet Storm Day", Style.Classic, 0xFFF8F6FF, 0xFF160B2E, 0xFF5B2FD6, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFF0086B3),
    theme("hotpink-day", "Hot Pink Day", Style.Classic, 0xFFFFF6FA, 0xFF2A0816, 0xFFD4116F, 0xFFB45309, 0xFF2E7D32, accent2 = 0xFFD95F00),
    theme("goldrush-day", "Gold Rush Day", Style.Classic, 0xFFFFFBEB, 0xFF1F1700, 0xFF9A6B00, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFFC25E00),
    theme("aquasurge-day", "Aqua Surge Day", Style.Classic, 0xFFF2FFFC, 0xFF04181A, 0xFF008F7A, 0xFF0288D1, 0xFF2E7D32, accent2 = 0xFF0B66C9),
)

// ------------------------------------------------------------------ fonts (bundled: Inter, Source Serif 4, JetBrains Mono; OFL)

/** Every built-in theme, with the readability guarantees of [safe] applied. */
val THEMES: List<Palette> by lazy { RAW_THEMES.map { it.safe() } }
val ALL_THEMES: List<Palette> get() = THEMES

/** Persisted id meaning "follow the phone's dark mode" (Black or Light, like tube). */
const val SYSTEM_THEME_ID = "system"

/** Beast Mode's default palette: a vibrant dark one (fresh installs; upgraders start from their Daybook theme). */
const val BEAST_DEFAULT_THEME_ID = "solar"

/** Daybook mode's default palette id. */
const val DAYBOOK_DEFAULT_THEME_ID = "cyber"

/** The vibrant palettes Beast Mode's picker features first (dark + light pairs). */
val BEAST_FEATURED_IDS: List<String> = listOf(
    "volt", "electric", "magma", "plasma", "toxic", "solar",
    "cyberpop", "inferno", "limepunch", "violetstorm", "hotpink", "goldrush", "aquasurge",
    "volt-day", "electric-day", "magma-day", "plasma-day", "toxic-day", "solar-day",
    "cyberpop-day", "inferno-day", "limepunch-day", "violetstorm-day", "hotpink-day", "goldrush-day", "aquasurge-day"
)

/**
 * Beast's "match the phone's dark mode" id: `system:<family>` where family is a vibrant dark palette id ("volt", ...).
 * Dark phone -> the family's dark palette, light phone -> its "-day" twin. Daybook keeps the plain [SYSTEM_THEME_ID].
 */
const val SYSTEM_PREFIX = "system:"

fun isSystemThemeId(id: String?): Boolean = id == SYSTEM_THEME_ID || id?.startsWith(SYSTEM_PREFIX) == true

/** The vibrant family (dark id) a palette belongs to, or the Beast default's when it has none. */
fun beastFamilyOf(id: String?): String {
    val base = id?.removePrefix(SYSTEM_PREFIX)?.removeSuffix("-day")
    return if (base != null && base in BEAST_FEATURED_IDS && !base.endsWith("-day")) base else BEAST_DEFAULT_THEME_ID
}

/** Concrete palette id for a stored [id] (system resolved by the phone's dark mode; [beast] pairs vibrant palettes). */
fun resolveThemeId(id: String?, systemDark: Boolean, beast: Boolean = false): String = when {
    id == null -> THEMES[0].id
    id.startsWith(SYSTEM_PREFIX) -> beastFamilyOf(id).let { f -> if (systemDark) f else "$f-day" }
    id == SYSTEM_THEME_ID -> if (beast) beastFamilyOf(BEAST_DEFAULT_THEME_ID).let { f -> if (systemDark) f else "$f-day" }
        else if (systemDark) "black" else "light"
    else -> themeOf(id).id
}

fun themeOf(id: String?): Palette = THEMES.firstOrNull { it.id == id } ?: THEMES[0]

/** Id the settings store: unknown / old values (PARCHMENT, LEGACY, ...) fall back to tube's default. */
fun canonicalThemeId(id: String?): String = when {
    id == SYSTEM_THEME_ID -> SYSTEM_THEME_ID
    id != null && id.startsWith(SYSTEM_PREFIX) -> SYSTEM_PREFIX + beastFamilyOf(id)
    else -> themeOf(id).id
}

object Fonts {
    val inter = FontFamily(
        Font(R.font.inter_regular, FontWeight.Normal), Font(R.font.inter_medium, FontWeight.Medium),
        Font(R.font.inter_semibold, FontWeight.SemiBold), Font(R.font.inter_semibold, FontWeight.Bold),
    )
    val serif = FontFamily(
        Font(R.font.serif_regular, FontWeight.Normal), Font(R.font.serif_italic, FontWeight.Normal, FontStyle.Italic),
        Font(R.font.serif_semibold, FontWeight.Medium), Font(R.font.serif_semibold, FontWeight.SemiBold), Font(R.font.serif_semibold, FontWeight.Bold),
    )
    val mono = FontFamily(
        Font(R.font.mono_regular, FontWeight.Normal), Font(R.font.mono_medium, FontWeight.Medium),
        Font(R.font.mono_medium, FontWeight.SemiBold), Font(R.font.mono_medium, FontWeight.Bold),
    )

    /** The body/UI font for this style (matches [daybookTypographyFor]). */
    fun ui(s: Style): FontFamily = when (s) { Style.Terminal -> mono; Style.Soft -> Nunito; Style.Neon -> Grotesk; Style.Reading -> Literata; else -> inter }
    /** Beast Mode's headline face (Space Grotesk). */
    val beastTitles: FontFamily get() = Grotesk
    /** Human name of the style's fonts, e.g. "Space Grotesk" or "Literata + Inter" (shown in the picker). */
    fun name(s: Style): String = when (s) {
        Style.Terminal -> "JetBrains Mono"; Style.Soft -> "Nunito"; Style.Neon -> "Space Grotesk"
        Style.Reading -> "Literata"; Style.Glass -> "Figtree + Inter"; Style.Aurora -> "Space Grotesk + Inter"
        else -> "Inter"
    }
    /** Headline font for this style. */
    fun titles(s: Style): FontFamily = when (s) {
        Style.Reading -> Literata; Style.Glass -> Figtree; Style.Aurora, Style.Neon -> Grotesk
        Style.Terminal -> mono; Style.Soft -> Nunito; else -> inter
    }
}
