package com.daybook.app.ui.workout

import androidx.compose.ui.graphics.Color
import com.daybook.app.ui.theme.THEMES
import com.daybook.app.ui.workout.beast.BeastColors
import com.daybook.app.ui.workout.beast.BeastColors.contrast
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG checks for every Beast text/surface pair, derived from EVERY palette (Beast follows the theme). */
class BeastContrastTest {
    private fun check(name: String, fg: Color, bg: Color, min: Float) {
        val c = contrast(fg, bg)
        assertTrue("$name ${"%.2f".format(c)} < $min", c >= min)
    }

    @Test fun textTiersAndSignalsReadOnEverySurfaceOfEveryPalette() {
        for (p in THEMES) {
            val s = BeastColors.derive(p, p.accent)
            for ((i, bg) in s.surfaces.withIndex()) {
                check("${p.id} text/$i", s.text, bg, 4.5f)
                check("${p.id} muted/$i", s.muted, bg, 4.5f)
                check("${p.id} faint/$i", s.faint, bg, 4.5f)
                check("${p.id} success/$i", s.success, bg, 4.5f)
                check("${p.id} warning/$i", s.warning, bg, 4.5f)
                check("${p.id} danger/$i", s.danger, bg, 4.5f)
                for ((h, c) in s.hues) check("${p.id} hue $h/$i", c, bg, 4.5f)
            }
        }
    }

    @Test fun buttonLabelAndAccentGraphicsOnEveryPalette() {
        for (p in THEMES) {
            val s = BeastColors.derive(p, p.accent)
            val f = BeastColors.buttonFace(p.accent)
            for (face in listOf(f.hi, f.mid, f.lo)) check("${p.id} button label", f.label, face, 4.5f)
            check("${p.id} accent graphic", p.accent, s.ground, 3.0f)
        }
    }

    @Test fun cardTextIsNeverTheMaterialDefault() {
        // The card provides s.text as content colour: it must read on its own gradient ends.
        for (p in THEMES) {
            val s = BeastColors.derive(p, p.accent)
            check("${p.id} content/top", s.text, s.cardTop, 4.5f)
            check("${p.id} content/bottom", s.text, s.cardBottom, 4.5f)
        }
    }

    @Test fun borderIsVisibleOnCards() {
        for (p in THEMES) {
            val s = BeastColors.derive(p, p.accent)
            val edge = androidx.compose.ui.graphics.Color(
                p.accent.red * 0.30f + s.cardBottom.red * 0.70f,
                p.accent.green * 0.30f + s.cardBottom.green * 0.70f,
                p.accent.blue * 0.30f + s.cardBottom.blue * 0.70f
            )
            check("${p.id} border", edge, s.cardBottom, 1.1f)
        }
    }
}
