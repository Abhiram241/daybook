package com.daybook.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG AA audit of the theme layer for every palette: badges, muted/faint text, on-accent inks, id fallbacks. */
class ContrastAuditTest {
    private fun chk(p: Palette, what: String, fg: Color, bg: Color, min: Float, errs: MutableList<String>) {
        val r = wcag(fg, bg)
        if (r < min) errs += "${p.id} (${p.style}) $what = ${"%.2f".format(r)} < $min"
    }

    @Test fun `muted, faint and badge text on every Daybook surface`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) {
            val s = p.toThemeColors().toScheme()
            val grounds = listOf("bg" to s.bg, "surface" to s.surface, "elevated" to s.surfaceElevated, "s3" to p.surface3)
            for ((n, g) in grounds) {
                chk(p, "textMuted/$n", s.textMuted, g, 4.5f, errs)
                chk(p, "textFaint/$n", s.textFaint, g, 4.5f, errs)
                chk(p, "textPrimary/$n", s.textPrimary, g, 4.5f, errs)
            }
            // count badge: primary text on the elevated pill; section label: muted on the page
            chk(p, "count badge", s.textPrimary, s.surfaceElevated, 4.5f, errs)
            chk(p, "section label", s.textMuted, s.bg, 4.5f, errs)
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `on-accent ink reads on the accent fill (both derivations) for every palette`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) for ((n, fill) in listOf("accent" to p.accent, "accentText" to p.accentAsText)) {
            chk(p, "onColor/$n", onColor(fill), fill, 4.5f, errs)
            chk(p, "onAccentInk/$n", onAccentInk(fill), fill, 4.5f, errs)
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `Beast featured palettes exist and are vibrant ids`() {
        for (id in BEAST_FEATURED_IDS) assertEquals(id, themeOf(id).id)
        assertEquals(BEAST_DEFAULT_THEME_ID, themeOf(BEAST_DEFAULT_THEME_ID).id)
    }

    @Test fun `stale or sentinel ids never crash and resolve to a real palette`() {
        for (id in listOf(null, "", "FOLLOW", "volt ", "YouTube", "Classic", "zzz", "system"))
            assertTrue(THEMES.any { it.id == themeOf(id).id })
        assertEquals("system", canonicalThemeId("system"))
    }
}
