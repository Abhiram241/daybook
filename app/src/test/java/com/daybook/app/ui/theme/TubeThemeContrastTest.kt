package com.daybook.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Readability guarantees for EVERY palette (each carries its own style): no contrast issues anywhere. */
class TubeThemeContrastTest {
    private fun fail(p: Palette, what: String, ratio: Float, min: Float) =
        "${p.id} (${p.style}) $what = ${"%.2f".format(ratio)} < $min"

    private fun check(p: Palette, what: String, fg: Color, bg: Color, min: Float, errs: MutableList<String>) {
        val r = wcag(fg, bg)
        if (r < min) errs += fail(p, what, r, min)
    }

    @Test fun `ships tube's full catalogue`() {
        assertEquals(Style.entries.size, 8)
        assertTrue("palettes: ${THEMES.size}", THEMES.size >= 55)
        for (s in Style.entries) assertTrue("no palettes for $s", THEMES.any { it.style == s })
        assertTrue(THEMES.map { it.id }.toSet().size == THEMES.size)
        assertEquals("black", THEMES[0].id)
    }

    @Test fun `text and secondary text on every surface`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) {
            for ((n, s) in listOf("bg" to p.bg, "s1" to p.surface1, "s2" to p.surface2, "s3" to p.surface3))
                check(p, "textPrimary/$n", p.textPrimary, s, 4.5f, errs)
            for ((n, s) in listOf("bg" to p.bg, "s1" to p.surface1, "s2" to p.surface2))
                check(p, "textSecondary/$n", p.textSecondary, s, 4.5f, errs)
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `accent fills, accent text, links and dividers`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) {
            check(p, "onColor(accent)/accent", p.onAccent, p.accent, 4.5f, errs)
            check(p, "accent/bg (graphics)", p.accent, p.bg, 3f, errs)
            check(p, "accent2/bg", p.accent2, p.bg, 3f, errs)
            for ((n, s) in listOf("bg" to p.bg, "s1" to p.surface1, "s2" to p.surface2))
                check(p, "accentText/$n", p.accentAsText, s, 4.5f, errs)
            for ((n, s) in listOf("bg" to p.bg, "s1" to p.surface1, "s2" to p.surface2))
                check(p, "link/$n", p.link, s, 4.5f, errs)
            check(p, "saved/bg", p.saved, p.bg, 3f, errs)
            check(p, "download/bg", p.download, p.bg, 3f, errs)
            check(p, "divider/bg", p.divider, p.bg, 1.3f, errs)
            check(p, "selected pill", T.run { p.bg }, p.textPrimary, 4.5f, errs) // selectedFg on selectedBg
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `Daybook colour roles and signals are readable`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) {
            val s = p.toThemeColors().toScheme()
            for ((n, bg) in listOf("bg" to s.bg, "surface" to s.surface, "elevated" to s.surfaceElevated)) {
                check(p, "textPrimary/$n", s.textPrimary, bg, 4.5f, errs)
                check(p, "textMuted/$n", s.textMuted, bg, 4.5f, errs)
                check(p, "textFaint/$n", s.textFaint, bg, 4.5f, errs)
                check(p, "success/$n", s.success, bg, 4.5f, errs)
                check(p, "warning/$n", s.warning, bg, 4.5f, errs)
                check(p, "danger/$n", s.danger, bg, 4.5f, errs)
            }
            for ((n, f) in listOf("success" to s.success, "warning" to s.warning, "danger" to s.danger))
                check(p, "onSolid/$n", s.onSolid, f, 4.5f, errs)
            check(p, "outline/bg", s.outline, s.bg, 1.3f, errs)
            val tc = p.toThemeColors()
            check(p, "text/accentContainer", tc.text, tc.accentContainer, 4.5f, errs)
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `card tints keep their text readable`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) {
            val set = cardTintsFor(p.toThemeColors())
            for ((i, t) in (set.ALL + set.Neutral).withIndex()) for ((n, fill) in listOf("fill" to t.fill, "raised" to t.fillRaised)) {
                check(p, "tint$i onFill/$n", t.onFill, fill, 4.5f, errs)
                check(p, "tint$i onFillMuted/$n", t.onFillMuted, fill, 4.5f, errs)
                check(p, "tint$i onFillFaint/$n", t.onFillFaint, fill, 4.5f, errs)
            }
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `old and unknown theme ids fall back to the default`() {
        for (old in listOf("LEGACY", "PARCHMENT", "FJORD", "MOSS", "ORCHID", "EMBER", "", "nope", null))
            assertEquals("black", canonicalThemeId(old))
        assertEquals("system", canonicalThemeId("system"))
        assertEquals("ocean", canonicalThemeId("ocean"))
        assertEquals(THEMES[0], themeOf("LEGACY"))
    }

    @Test fun `every style has a font`() {
        for (s in Style.entries) { Fonts.ui(s); Fonts.titles(s) }
    }

    // ---- Phase 2: pairs the restyled shared components introduce ----------------------------------

    private fun over(top: Color, alpha: Float, below: Color) = androidx.compose.ui.graphics.lerp(below, top, alpha)

    @Test fun `component pairs - accent roles on every surface they land on`() {
        val errs = mutableListOf<String>()
        for (p in THEMES) {
            val accText = p.accentAsText
            // LocalAccent carries the text-safe accent, so its on-colour must read on it
            check(p, "onColor(accentText)/accentText", onColor(accText), accText, 4.5f, errs)
            // lit chips (Neon, Terminal) sit on surface2; the lit segmented pill on surface1
            check(p, "accentText/s1", accText, p.surface1, 4.5f, errs)
            // selected ink pill: bg on textPrimary
            check(p, "selectedFg/selectedBg", p.bg, p.textPrimary, 4.5f, errs)
            // settings icon badge: accent glyph on a 12% accent wash over the card (graphics >= 3)
            check(p, "accent icon/badge", p.accent, over(p.accent, 0.12f, p.surface1), 3f, errs)
            // nav selected pill: accentText on a 10% accent wash over the bar
            // (only Glass / Aurora / Soft draw that wash)
            if (p.style == Style.Glass || p.style == Style.Aurora || p.style == Style.Soft) for ((n, bar) in listOf("s1" to p.surface1, "bg" to p.bg)) {
                val wash = over(p.accent, 0.10f, bar)
                check(p, "nav accentText/wash($n)", accText, wash, 4.5f, errs)
                check(p, "nav textSecondary/wash($n)", p.textSecondary, wash, 4.5f, errs)
            }
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }

    @Test fun `component pairs - frosted glass and aurora panels, worst case over the lit backdrop`() {
        val errs = mutableListOf<String>()
        for (p in THEMES.filter { it.style.glassy }) {
            val frost = if (p.style == Style.Aurora) androidx.compose.ui.graphics.lerp(Color.White, p.accent2, 0.35f) else Color.White
            // the backdrop at its brightest: each light pool (accent / accent2 / glow3) over the palette colour
            val k = if (p.style == Style.Aurora) (if (p.light) 0.55f else 1f) else 1f
            val pools = if (p.style == Style.Aurora) listOf(p.accent to 0.19f, p.accent2 to 0.15f, p.glow3 to 0.12f)
                else listOf(p.accent to (if (p.light) 0.16f else 0.18f), p.accent2 to (if (p.light) 0.12f else 0.12f), p.glow3 to (if (p.light) 0.12f else 0.11f))
            val backs = pools.map { (c, a) -> over(c, a * k, p.bg) }
            for (back in backs) {
            val panels = if (p.light) listOf(
                "panel" to over(Color.White, 0.62f, back), "sheet" to over(Color.White, 0.90f, back), "bar" to over(Color.White, 0.90f, back),
            ) else listOf(
                "panel" to over(androidx.compose.ui.graphics.lerp(p.bg, frost, 0.06f), 0.74f, back),
                "sheet" to over(androidx.compose.ui.graphics.lerp(p.bg, frost, 0.10f), 0.95f, back),
                "bar" to over(androidx.compose.ui.graphics.lerp(p.bg, frost, 0.11f), 0.94f, back),
            )
            for ((n, f) in panels) {
                check(p, "glass $n textPrimary", p.textPrimary, f, 4.5f, errs)
                check(p, "glass $n textSecondary", p.textSecondary, f, 4.5f, errs)
                check(p, "glass $n accentText", p.accentAsText, f, 4.5f, errs)
            }
            // the page itself (text drawn straight on the backdrop)
            check(p, "glass page textPrimary", p.textPrimary, back, 4.5f, errs)
            check(p, "glass page textSecondary", p.textSecondary, back, 4.5f, errs)
            }
        }
        assertTrue(errs.joinToString("\n"), errs.isEmpty())
    }
}
