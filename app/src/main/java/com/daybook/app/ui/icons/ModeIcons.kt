package com.daybook.app.ui.icons

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Icon flavour. [Outline] = Daybook mode (light 1.6 stroke, rounded caps/joins).
 * [Bold] = Beast mode (solid fills with cut-outs + heavier 2.3 stroke).
 *
 * PM NOTE: no AppMode API existed when this was written, so the flavour is its own
 * CompositionLocal. Whoever owns the mode switch (MainActivity / theme) should wrap the tree:
 * `ProvideIconFlavor(if (mode == AppMode.Beast) IconFlavor.Bold else IconFlavor.Outline) { ... }`.
 * Screens that are always Beast (ui/workout/beast) may wrap just themselves in Bold.
 */
enum class IconFlavor { Outline, Bold }

val LocalIconFlavor: ProvidableCompositionLocal<IconFlavor> = compositionLocalOf { IconFlavor.Outline }

@Composable
fun ProvideIconFlavor(flavor: IconFlavor, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalIconFlavor provides flavor, content = content)

/** One glyph in both flavours. `Icon(ModeIcons.Flame.current(), ...)` or `.outline` / `.bold` explicitly. */
class ModeIcon internal constructor(val outline: ImageVector, val bold: ImageVector) {
    /** Resolves by [LocalIconFlavor]. */
    @Composable
    fun current(): ImageVector = if (LocalIconFlavor.current == IconFlavor.Bold) bold else outline

    fun forFlavor(flavor: IconFlavor): ImageVector = if (flavor == IconFlavor.Bold) bold else outline
}

/**
 * Cohesive 24dp-grid set. Stroke glyphs: 1.6 stroke, round caps and joins (Outline); Bold uses
 * even-odd fills (holes for details) plus 2.3 strokes. Existing [DaybookIcons] / [Icons.getIcon]
 * names are untouched, so nothing else needs to change.
 */
object ModeIcons {
    private const val OUTLINE_W = 1.6f
    private const val BOLD_W = 2.3f

    private fun build(
        name: String,
        lines: List<String>,
        boldFills: List<String>,
        boldLines: List<String>,
        boldW: Float = BOLD_W,
    ): ModeIcon {
        fun base(suffix: String) = ImageVector.Builder(
            name = "Mode.$name.$suffix", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        )
        val outline = base("Outline").apply {
            lines.forEach {
                addPath(
                    pathData = addPathNodes(it), fill = null, stroke = SolidColor(Color.Black),
                    strokeLineWidth = OUTLINE_W, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
        val bold = base("Bold").apply {
            if (boldFills.isNotEmpty()) {
                addPath(
                    pathData = addPathNodes(boldFills.joinToString("")), fill = SolidColor(Color.Black),
                    pathFillType = PathFillType.EvenOdd, stroke = SolidColor(Color.Black),
                    strokeLineWidth = 1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
            boldLines.forEach {
                addPath(
                    pathData = addPathNodes(it), fill = null, stroke = SolidColor(Color.Black),
                    strokeLineWidth = boldW, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
        }.build()
        return ModeIcon(outline, bold)
    }

    /** Stroke-only glyph: Bold is the same geometry, heavier. */
    private fun line(name: String, vararg p: String) = build(name, p.toList(), emptyList(), p.toList())

    /** Filled-in-Bold glyph with cut-outs inside [fills] (even-odd). */
    private fun solid(name: String, lines: List<String>, fills: List<String>, extraBoldLines: List<String> = emptyList()) =
        build(name, lines, fills, extraBoldLines)

    // ---- Settings / account ----
    val Account by lazy {
        solid(
            "Account",
            listOf("M12 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8Z", "M4.5 20.5c.6-3.4 3.7-5.5 7.5-5.5s6.9 2.1 7.5 5.5"),
            listOf("M12 3a4.5 4.5 0 1 0 0 9 4.5 4.5 0 0 0 0-9Z", "M3.5 21c.5-4 3.8-6.5 8.5-6.5s8 2.5 8.5 6.5Z"),
        )
    }
    val Bell by lazy {
        solid(
            "Bell",
            listOf("M6 17v-6a6 6 0 0 1 12 0v6l1.5 2h-15Z", "M10 21.5a2 2 0 0 0 4 0"),
            listOf("M12 2.5A6.5 6.5 0 0 0 5.5 9v6.5L3.5 19h17l-2-3.5V9A6.5 6.5 0 0 0 12 2.5Z", "M9.5 20.5a2.5 2.5 0 0 0 5 0Z"),
        )
    }
    val Palette by lazy {
        solid(
            "Palette",
            listOf(
                "M12 3a9 9 0 1 0 0 18c1.1 0 1.8-.8 1.8-1.7 0-.5-.2-.9-.5-1.2-.3-.4-.5-.7-.5-1.2 0-.9.8-1.6 1.7-1.6H16a5 5 0 0 0 5-5c0-4.1-4-7.3-9-7.3Z",
                "M7.5 12h.01M10 8h.01M14.5 8h.01",
            ),
            listOf(
                "M12 2.5a9.5 9.5 0 1 0 0 19c1.3 0 2.3-1 2.3-2.2 0-.6-.2-1-.5-1.400-.3-.3-.5-.6-.5-1 0-.7.600-1.300 1.400-1.300H16a5.500 5.500 0 0 0 5.500-5.500c0-4.200-4.200-7.600-9.500-7.600Z",
                "M7.500 11a1 1 0 1 0 0 2 1 1 0 0 0 0-2Z", "M10 7a1 1 0 1 0 0 2 1 1 0 0 0 0-2Z", "M14.500 7a1 1 0 1 0 0 2 1 1 0 0 0 0-2Z",
            ),
        )
    }
    val Shield by lazy {
        solid(
            "Shield",
            listOf("M12 3l7.5 3v5.5c0 4.6-3.1 8.2-7.5 9.5-4.4-1.3-7.5-4.9-7.5-9.5V6Z", "M8.8 12l2.2 2.2 4.2-4.4"),
            listOf("M12 2.500l8 3.200v5.800c0 5-3.400 8.800-8 10-4.600-1.200-8-5-8-10V5.700Z", "M8.200 12.100l1.200-1.200 1.600 1.600 3.600-3.700 1.200 1.200-4.800 4.900Z"),
        )
    }
    val Cloud by lazy {
        solid(
            "Cloud",
            listOf("M7 18a4.5 4.5 0 0 1-.5-9 6 6 0 0 1 11.4 1.5A3.8 3.8 0 0 1 17.5 18Z", "M12 15v-5M9.8 12l2.2-2.200 2.200 2.200"),
            listOf("M7 19a5 5 0 0 1-.7-9.950 6.500 6.500 0 0 1 12.300 1.600A4.200 4.200 0 0 1 17.500 19Z", "M11.200 16v-3.500H9.600L12 10l2.400 2.500h-1.600V16Z"),
        )
    }
    val HeartPulse by lazy {
        solid(
            "HeartPulse",
            listOf(
                "M12 20.5s-8-4.700-8-10.500A4.500 4.500 0 0 1 12 7.300 4.500 4.500 0 0 1 20 10c0 5.800-8 10.500-8 10.500Z",
                "M3.500 12.500h4l1.500-3 2.500 6 1.800-3H16.500",
            ),
            listOf(
                "M12 21s-8.500-4.900-8.500-11A5 5 0 0 1 12 7.200 5 5 0 0 1 20.500 10c0 6.100-8.500 11-8.500 11Z",
                "M5 12.200h3.200l1.300-2.600 2.600 6 1.500-3.400h3.400v-1.300h-4.200l-.6 1.400-2.500-5.800-2.200 4.300H5Z",
            ),
        )
    }
    val Dumbbell by lazy {
        solid(
            "Dumbbell",
            listOf("M6.5 7v10M17.5 7v10M3.500 9.500v5M20.500 9.500v5M6.500 12h11"),
            listOf("M5 6.500h3v11H5Z", "M16 6.500h3v11h-3Z", "M2.500 9h2v6h-2Z", "M19.500 9h2v6h-2Z", "M8 11h8v2H8Z"),
        )
    }
    val Barbell by lazy {
        solid(
            "Barbell",
            listOf("M4 6v12M7 8v8M20 6v12M17 8v8M7 12h10M1.500 12H4M20 12h2.500"),
            listOf("M3 5h2v14H3Z", "M6 7h2v10H6Z", "M19 5h2v14h-2Z", "M16 7h2v10h-2Z", "M8 11h8v2H8Z"),
            listOf("M1.500 12H3M21 12h1.500"),
        )
    }
    val Sparkles by lazy {
        solid(
            "Sparkles",
            listOf("M10 4l1.800 4.700 4.700 1.800-4.700 1.800L10 17l-1.800-4.700L3.500 10.500l4.700-1.800Z", "M18 3.500v4M16 5.500h4", "M18 15v4M16 17h4"),
            listOf("M10 3l2.200 5.800 5.800 2.200-5.800 2.200L10 19l-2.200-5.800L2 11l5.800-2.200Z"),
            listOf("M18.500 3.500v4M16.500 5.500h4", "M18.500 15v4M16.500 17h4"),
        )
    }
    val Help by lazy {
        line("Help", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18Z", "M9.500 9.500a2.500 2.500 0 1 1 3.600 2.200c-.7.400-1.100.900-1.100 1.800", "M12 17h.01")
    }
    val Info by lazy {
        line("Info", "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18Z", "M12 11v5", "M12 8h.01")
    }
    val ChevronRight by lazy { line("ChevronRight", "M9 6l6 6-6 6") }
    val ChevronLeft by lazy { line("ChevronLeft", "M15 6l-6 6 6 6") }
    val ChevronDown by lazy { line("ChevronDown", "M6 9l6 6 6-6") }
    val ChevronUp by lazy { line("ChevronUp", "M6 15l6-6 6 6") }

    // ---- Beast / workout ----
    val Flame by lazy {
        solid(
            "Flame",
            listOf("M12 2.500c.5 3-1.200 4.600-2.800 6.500C7.600 10.800 6.500 12.600 6.500 15a5.500 5.500 0 0 0 11 0c0-2.400-1-4.200-2.300-5.600-.3 1.300-1 2.200-2 2.700.4-3-.4-6-1.200-9.600Z"),
            listOf(
                "M12 2c.7 3.200-1.300 5-2.900 7C7.500 11 6 12.800 6 15.200a6 6 0 0 0 12 0c0-2.600-1.100-4.600-2.600-6.200-.2 1.500-1 2.600-2.100 3.100.4-3.300-.3-6.700-1.300-10.100Z",
                "M12 20.200a2.700 2.700 0 0 1-2.700-2.700c0-1.600 1.100-2.500 2.700-4 1.600 1.500 2.700 2.400 2.700 4a2.700 2.700 0 0 1-2.700 2.700Z",
            ),
        )
    }
    val Bolt by lazy {
        solid("Bolt", listOf("M13 2.500L5 13.500h6l-1 8 8-11h-6Z"), listOf("M13.500 2L4.500 13.500h6L9.500 22l9-11.500h-6Z"))
    }
    val Trophy by lazy {
        solid(
            "Trophy",
            listOf("M8 4h8v6a4 4 0 0 1-8 0Z", "M8 6H4.500v1.500A3.500 3.500 0 0 0 8 11M16 6h3.500v1.500A3.500 3.500 0 0 1 16 11", "M12 14v4M9.500 18h5M8.500 20.500h7"),
            listOf("M7.500 3.500h9V10a4.500 4.500 0 0 1-9 0Z", "M10.500 14.500h3V17.500h-3Z", "M8 18.500h8v2.500H8Z"),
            listOf("M7.500 6H4.500v1.500A3.500 3.500 0 0 0 8 11M16.500 6h3v1.500A3.500 3.500 0 0 1 16 11"),
        )
    }
    val Timer by lazy {
        solid(
            "Timer",
            listOf("M12 21a8 8 0 1 0 0-16 8 8 0 0 0 0 16Z", "M12 9v4l2.500 1.500", "M9.500 2.500h5", "M18.500 6l1.200-1.200"),
            listOf("M12 21.500a8.500 8.500 0 1 0 0-17 8.500 8.500 0 0 0 0 17Z", "M11.200 8.500h1.600v4.200l2.300 1.400-.8 1.300-3.100-1.900Z"),
            listOf("M9.500 2.500h5", "M18.500 6l1.200-1.200"),
        )
    }
    /** Stretch / flow: two stacked sine waves (second at 55% alpha). Bold = heavier 2.3 stroke. */
    val Wave by lazy {
        fun vec(suffix: String, w: Float) = ImageVector.Builder(
            name = "Mode.Wave.$suffix", defaultWidth = 24.dp, defaultHeight = 24.dp,
            viewportWidth = 24f, viewportHeight = 24f,
        ).apply {
            listOf("M3 9c2.2-3 4.2-3 6 0s3.8 3 6 0 3.8-3 6 0" to 1f, "M3 15c2.2-3 4.2-3 6 0s3.8 3 6 0 3.8-3 6 0" to 0.55f)
                .forEach { (d, a) ->
                    addPath(
                        pathData = addPathNodes(d), fill = null, stroke = SolidColor(Color.Black),
                        strokeAlpha = if (suffix == "Bold") 1f else a,
                        strokeLineWidth = w, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                    )
                }
        }.build()
        ModeIcon(vec("Outline", OUTLINE_W), vec("Bold", BOLD_W))
    }

    /** Beast / workout: flame with an inner-flame cut-out (Outline = stroked, Bold = solid with hole). */
    val Fire by lazy {
        val outer = "M12 2.500C12.600 5.600 18.500 8.600 18.500 14.500A6.500 6.500 0 0 1 5.500 14.500C5.500 11.800 7 10.300 8.300 9C8.400 10.600 9.200 11.400 10 11.800C9.600 8 10.400 4.600 12 2.500Z"
        val inner = "M12 13C12.200 14.400 14.300 15.400 14.300 17.200A2.300 2.300 0 0 1 9.700 17.200C9.700 16 10.500 15.300 11.100 14.600C11.400 14.900 11.700 15.100 12 13Z"
        solid("Fire", listOf(outer, inner), listOf(outer, inner))
    }

    /** Old names kept so existing call sites keep compiling. */
    val Stretch: ModeIcon get() = Wave

    // ---- Navigation / common ----
    val Home by lazy {
        solid(
            "Home",
            listOf("M4 11l8-7 8 7v8.500a1.500 1.500 0 0 1-1.500 1.500H15v-6H9v6H5.500A1.500 1.500 0 0 1 4 19.500Z"),
            listOf("M3.500 11.500L12 4l8.500 7.500V20a1 1 0 0 1-1 1H15v-6H9v6H4.500a1 1 0 0 1-1-1Z"),
        )
    }
    val Tune by lazy {
        solid(
            "Tune",
            listOf("M4 7h9M17 7h3M4 17h3M11 17h9", "M15 5a2 2 0 1 0 0 4 2 2 0 0 0 0-4Z", "M9 15a2 2 0 1 0 0 4 2 2 0 0 0 0-4Z"),
            listOf("M15 4.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5Z", "M9 14.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5Z"),
            listOf("M4 7h8M18 7h2M4 17h2M12 17h8"),
        )
    }
    val Search by lazy { line("Search", "M11 18a7 7 0 1 0 0-14 7 7 0 0 0 0 14Z", "M16.500 16.500L21 21") }
    val Plus by lazy { line("Plus", "M12 5v14M5 12h14") }
    val Check by lazy { line("Check", "M5 12.500l4.500 4.500L19 7.500") }
    val Close by lazy { line("Close", "M6 6l12 12M18 6L6 18") }
    val Calendar by lazy {
        solid(
            "Calendar",
            listOf("M5 5h14a1.500 1.500 0 0 1 1.500 1.500v12A1.500 1.500 0 0 1 19 20H5a1.500 1.500 0 0 1-1.500-1.500v-12A1.500 1.500 0 0 1 5 5Z", "M3.500 10h17M8 3v4M16 3v4"),
            listOf("M4.500 5h15A1 1 0 0 1 20.500 6v12.500a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1V6a1 1 0 0 1 1-1Z", "M4 9.500h16V10.500H4Z"),
            listOf("M8 3v4M16 3v4"),
        )
    }
}
