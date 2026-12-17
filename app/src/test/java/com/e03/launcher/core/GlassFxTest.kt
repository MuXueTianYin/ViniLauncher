package com.e03.launcher.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Test

class GlassFxTest {
    @Test fun boxBlur_flatAndDisabled() {
        val flat = IntArray(8 * 6) { 0xFF336699.toInt() }
        assertArrayEquals(flat, GlassFx.boxBlur(flat, 8, 6, 2))
        val small = intArrayOf(1, 2, 3, 4)
        val zero = GlassFx.boxBlur(small, 2, 2, 0)
        assertArrayEquals(small, zero)
        assertNotSame(small, zero)
        val flat2 = IntArray(4) { 0xFF102030.toInt() }
        assertArrayEquals(flat2, GlassFx.boxBlur(flat2, 2, 2, 5))
        assertArrayEquals(small, GlassFx.boxBlur(small, 0, 2, 1))
    }

    @Test fun boxBlur_spreadsBrightPixelAndAveragesAlpha() {
        val w = 9
        val h = 9
        val src = IntArray(w * h) { 0xFF000000.toInt() }
        src[4 * w + 4] = 0xFFFFFFFF.toInt()
        val out = GlassFx.boxBlur(src, w, h, 1)
        assertEquals(0xFF1C1C1C.toInt(), out[4 * w + 4])
        assertEquals(0xFF000000.toInt(), out[0])
        assertEquals(0xFF000000.toInt(), out[w * h - 1])
        assertEquals(255, Themes.alpha(out[4 * w + 4]))

        val alphaSrc = intArrayOf(0x00000000, 0x00000000, 0x80000000.toInt(), 0x00000000, 0x00000000)
        val blurred = GlassFx.boxBlur(alphaSrc, 5, 1, 1)
        assertEquals(0x2A000000, blurred[2])
        assertEquals(0, Themes.alpha(blurred[0]))
    }

    @Test fun tint_scalesWithStrongAndCardOpacity() {
        val night = Palettes.night
        val day = Palettes.day
        assertEquals(0x66161B22, GlassFx.tint(night, false))
        assertEquals(0x8C141A22.toInt(), GlassFx.tint(night, true))
        assertEquals(0xB8F7FAFC.toInt(), GlassFx.tint(day, true))
        assertEquals(0x80FFFFFF.toInt(), GlassFx.tint(day, false))

        val halfNight = night.copy(surface = 0x62161B22, surfaceStrong = 0x62141A22)
        assertEquals(0x33161B22, GlassFx.tint(halfNight, false))
        assertEquals(0x46141A22, GlassFx.tint(halfNight, true))
        val halfDay = day.copy(surface = 0x64FFFFFF, surfaceStrong = 0x64F7FAFC)
        assertEquals(0x40FFFFFF, GlassFx.tint(halfDay, false))
        assertEquals(0x5CF7FAFC, GlassFx.tint(halfDay, true))
        val transparent = night.copy(surface = 0x00161B22, surfaceStrong = 0x00141A22)
        assertEquals(0, Themes.alpha(GlassFx.tint(transparent, true)))
        assertEquals(0, Themes.alpha(GlassFx.tint(transparent, false)))
    }

    @Test fun strokeSheenGlow_dayNightValues() {
        val night = Palettes.night
        val day = Palettes.day
        assertEquals(0x40FFFFFF, GlassFx.stroke(night))
        assertEquals(0x99FFFFFF.toInt(), GlassFx.stroke(day))
        assertEquals(0x2BFFFFFF, GlassFx.sheenTop(night, true))
        assertEquals(0x1FFFFFFF, GlassFx.sheenTop(night, false))
        assertEquals(0x59FFFFFF, GlassFx.sheenTop(day, true))
        assertEquals(0x40FFFFFF, GlassFx.sheenTop(day, false))
        assertEquals(0x59, Themes.alpha(GlassFx.glow(night)))
        assertEquals(0x40, Themes.alpha(GlassFx.glow(day)))
        assertEquals(Themes.withAlpha(night.accentLight, 0x59), GlassFx.glow(night))
        assertEquals(Themes.withAlpha(day.accentLight, 0x40), GlassFx.glow(day))
    }
}
