package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlatformRulesTest {

    @Test
    fun classify_213dpi_1920_isE03() {
        assertEquals(CarPlatform.E03, PlatformRules.classify(213, 1920))
    }

    @Test
    fun classify_160dpi_1800_isE820A() {
        assertEquals(CarPlatform.E820A, PlatformRules.classify(160, 1800))
    }

    @Test
    fun classify_densityBoundaries() {
        // 161..260 命中 E03；261 起走「长边 >= 1800 → 820A」
        assertEquals(CarPlatform.E03, PlatformRules.classify(161, 1920))
        assertEquals(CarPlatform.E03, PlatformRules.classify(260, 1920))
        assertEquals(CarPlatform.E820A, PlatformRules.classify(261, 1920))
        assertEquals(CarPlatform.E820A, PlatformRules.classify(320, 1920))
    }

    @Test
    fun classify_smallScreenLowDensity_isE03() {
        assertEquals(CarPlatform.E03, PlatformRules.classify(160, 1280))
        assertEquals(CarPlatform.E03, PlatformRules.classify(120, 800))
    }

    @Test
    fun resolve_overrideWins() {
        // 213dpi/1920 自动是 E03；强制 820A 生效
        assertEquals(CarPlatform.E820A, PlatformRules.resolve(PlatformRules.OVERRIDE_E820A, 213, 1920))
        // 160dpi/1920 自动是 820A；强制 E03 生效
        assertEquals(CarPlatform.E03, PlatformRules.resolve(PlatformRules.OVERRIDE_E03, 160, 1920))
    }

    @Test
    fun resolve_autoAndUnknownFollowClassify() {
        assertEquals(CarPlatform.E03, PlatformRules.resolve(PlatformRules.OVERRIDE_AUTO, 213, 1920))
        assertEquals(CarPlatform.E820A, PlatformRules.resolve(99, 160, 1920))
    }

    @Test
    fun gatewayPriority_differsByPlatform() {
        assertEquals(listOf("AdaptAPI", "ECarX", "CarLib", "Mock"), PlatformRules.gatewayPriority(CarPlatform.E03))
        assertEquals(listOf("AdaptAPI", "CarLib", "ECarX", "Mock"), PlatformRules.gatewayPriority(CarPlatform.E820A))
    }

    @Test
    fun androidName_distinguishesApi28And29() {
        assertEquals("9", PlatformRules.androidName(28))
        assertEquals("10", PlatformRules.androidName(29))
        assertEquals("30", PlatformRules.androidName(30))
    }

    @Test
    fun designScale_fullHdAndCommonSizes() {
        assertEquals(1f, Design.scaleFor(1920, 1080), 0.0001f)
        assertEquals(2f / 3f, Design.scaleFor(1280, 720), 0.0001f)
        assertEquals(2f, Design.scaleFor(3840, 2160), 0.0001f)
        // 非 16:9 取较小边
        assertEquals(1f, Design.scaleFor(1920, 1200), 0.0001f)
    }

    @Test
    fun designScale_illegalAndTinyInputs() {
        assertEquals(1f, Design.scaleFor(0, 1080), 0.0001f)
        assertEquals(1f, Design.scaleFor(-100, 1080), 0.0001f)
        assertEquals(0.15f, Design.scaleFor(100, 100), 0.0001f)
    }

    @Test
    fun palettes_haveBothModes() {
        assertTrue(Palettes.night.dark)
        assertFalse(Palettes.day.dark)
        assertEquals(Palettes.night, Palettes.of(true))
        assertEquals(Palettes.day, Palettes.of(false))
    }
}
