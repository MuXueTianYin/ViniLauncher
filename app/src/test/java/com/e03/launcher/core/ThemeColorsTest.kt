package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.11.0：日/夜/自动主题与强调色主题纯逻辑。 */
class ThemeColorsTest {

    @Test
    fun autoMode_dayIs0600To1800() {
        assertTrue(Themes.isNightAt(0))
        assertTrue(Themes.isNightAt(5 * 60 + 59))
        assertFalse(Themes.isNightAt(6 * 60))
        assertFalse(Themes.isNightAt(12 * 60))
        assertFalse(Themes.isNightAt(17 * 60 + 59))
        assertTrue(Themes.isNightAt(18 * 60))
        assertTrue(Themes.isNightAt(23 * 60 + 59))
    }

    @Test
    fun resolveNight_handlesModesAndNormalization() {
        assertFalse(Themes.resolveNight(Themes.MODE_DAY, 23 * 60, true))
        assertTrue(Themes.resolveNight(Themes.MODE_NIGHT, 12 * 60, false))
        assertTrue(Themes.resolveNight(Themes.MODE_AUTO, 20 * 60, false))
        assertFalse(Themes.resolveNight(Themes.MODE_AUTO, 10 * 60, true))
        assertTrue(Themes.resolveNight("bogus", 10 * 60, true))
        assertEquals(Themes.MODE_NIGHT, Themes.normalizeMode("bogus"))
        assertEquals("自动", Themes.modeLabel(Themes.MODE_AUTO))
    }

    @Test
    fun colorParsingAndHsv_roundTrip() {
        val lilac = Themes.parseHex("#7C3AED")!!
        assertEquals(0xFF7C3AED.toInt(), lilac)
        assertEquals("#7C3AED", Themes.toHex(lilac))
        assertEquals(null, Themes.parseHex("#12345"))
        assertEquals(null, Themes.parseHex("zzzzzz"))
        assertEquals(null, Themes.parseHex("+12345"))
        assertEquals(null, Themes.parseHex("#-12345"))
        assertEquals(null, Themes.parseHex("#FF3569EC"))
        assertEquals(Themes.DEFAULT_ACCENT, Themes.parseHex(" 3569ec "))

        val hue = Themes.hueOf(lilac)
        val recreated = Themes.hsvColor(hue, 0.72f, 0.84f)
        assertTrue(kotlin.math.abs(Themes.hueOf(recreated) - hue) < 3f)
        // 纯色相条端点：0° 红、120° 绿、240° 蓝
        val red = Themes.hsvColor(0f, 1f, 1f)
        assertEquals(255, Themes.red(red))
        assertEquals(0, Themes.green(red))
        assertEquals(0, Themes.blue(red))
        val green = Themes.hsvColor(120f, 1f, 1f)
        assertEquals(255, Themes.green(green))
        val blue = Themes.hsvColor(240f, 1f, 1f)
        assertEquals(255, Themes.blue(blue))
    }

    @Test
    fun withAccent_derivesPaletteAndContrast() {
        val baseNight = Palettes.night
        assertEquals(baseNight, Themes.withAccent(baseNight, 0))

        val lilac = 0xFF7C3AED.toInt()
        val night = Themes.withAccent(baseNight, lilac)
        assertEquals(lilac, night.accent)
        assertNotEquals(baseNight.accent, night.accent)
        assertTrue(Themes.alpha(night.accentSoft) in 1..255)
        assertEquals(0xFFFFFFFF.toInt(), night.accentInk) // 深紫配白字
        assertNotEquals(baseNight.glow, night.glow)

        val dayBase = Palettes.day
        val day = Themes.withAccent(dayBase, lilac)
        assertEquals(lilac, day.accent)
        assertTrue(Themes.luminance(day.accentLight) < Themes.luminance(lilac))
        // 浅色琥珀在夜间用深色字保证可读
        val amberNight = Themes.withAccent(baseNight, 0xFFF59E0B.toInt())
        assertEquals(0xFF06131A.toInt(), amberNight.accentInk)
    }

    @Test
    fun cloudBlue_keepsExactFillAndUsesIceReflection() {
        val day = Themes.withAccent(Palettes.day, Themes.DEFAULT_ACCENT)
        assertEquals("#3569EC", Themes.toHex(day.accent))
        assertEquals("#D0DCFA", Themes.toHex(day.accentSoft))
        assertEquals("#D0DCFA", Themes.toHex(GlassFx.glow(day)))
        assertEquals(Themes.DEFAULT_ACCENT, Themes.PRESETS.first().color)
        assertEquals(7, Themes.PRESETS.size)
        assertEquals(Palettes.day, Themes.withAccent(Palettes.day, 0))
    }

    @Test
    fun presets_includeReferenceProjectColors() {
        assertTrue(Themes.PRESETS.any { it.color == 0xFF7C3AED.toInt() })
        assertTrue(Themes.PRESETS.any { it.color == 0xFF2563EB.toInt() })
        assertEquals(0, Themes.PRESETS.first { it.id == "teal" }.color)
        assertEquals(Palettes.of(true).accent, Themes.swatchColor(Themes.PRESETS.first { it.id == "teal" }, true))
    }
}
