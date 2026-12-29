package com.daybook.app.ui.theme

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentAccentTest {
    private val fjordDark = themeOf("slate").toThemeColors()
    private val fjordLight = themeOf("slate-light").toThemeColors()

    @Test fun `result clears 4_5 on surface or is exactly the theme accent`() {
        val hues = listOf(0xFFE23D5B, 0xFF2DD4BF, 0xFFFBBF24, 0xFFA78BFA, 0xFF60A5FA, 0xFF16A34A)
        for (spec in THEMES) for (h in hues) {
            val dark = !spec.light
            val c = spec.toThemeColors()
            val r = harmonize(Color(h), c.accent, dark, c.surface)
            assertTrue(
                "${spec.id} dark=$dark ${h.toString(16)}",
                r == c.accent || contrast(r, c.surface) >= 4.5
            )
        }
    }

    @Test fun `hue moves 30 percent toward accent`() {
        // red (0deg) toward Fjord dark accent; shortest arc goes negative (via 360)
        val r = harmonize(Color(0xFFE23D5B), fjordDark.accent, true, fjordDark.surface)
        val hRed = toHsl(Color(0xFFE23D5B))[0]
        val hAcc = toHsl(fjordDark.accent)[0]
        val hOut = toHsl(r)[0]
        var d = hAcc - hRed; if (d > 180) d -= 360; if (d < -180) d += 360
        var exp = (hRed + d * 0.3f + 360f) % 360f
        var diff = Math.abs(hOut - exp); if (diff > 180) diff = 360 - diff
        assertTrue("hue $hOut expected ~$exp", diff < 3f)
    }

    @Test fun `falls back to theme accent when contrast cannot be met`() {
        // Surface so close to the lightness clamp range that nothing in range clears 4.5.
        val midSurface = Color(0xFF808080)
        assertEquals(fjordDark.accent, harmonize(Color(0xFFE23D5B), fjordDark.accent, true, midSurface))
    }

    @Test fun `grey content uses accent`() {
        assertEquals(fjordLight.accent, harmonize(Color(0xFF888888), fjordLight.accent, false, fjordLight.surface))
    }

    @Test fun `distinct content hues stay distinct`() {
        val a = harmonize(Color(0xFFE23D5B), fjordDark.accent, true, fjordDark.surface)
        val b = harmonize(Color(0xFF16A34A), fjordDark.accent, true, fjordDark.surface)
        assertNotEquals(a, b)
    }

    @Test fun `hsl round trip`() {
        val c = Color(0xFF2DD4BF)
        val h = toHsl(c)
        val back = fromHsl(h[0], h[1], h[2])
        assertTrue(Math.abs(back.red - c.red) < 0.01f && Math.abs(back.green - c.green) < 0.01f && Math.abs(back.blue - c.blue) < 0.01f)
    }
}
