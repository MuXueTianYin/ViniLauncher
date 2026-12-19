package com.e03.launcher.core

import com.e03.launcher.core.live.fuelPercentFromMl
import com.e03.launcher.core.live.fuelPercentFromRaw
import com.e03.launcher.core.live.parseRangeKm
import com.e03.launcher.core.live.tireWarningLevel
import com.e03.launcher.core.live.VehicleSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleDisplayTest {

    @Test
    fun parseRangeKm_validKmAndMeters() {
        assertEquals(520, parseRangeKm(520.4f))
        assertEquals(1, parseRangeKm(1f))
        assertEquals(650, parseRangeKm(650_000f))
        assertEquals(2999, parseRangeKm(2999f))
    }

    @Test
    fun parseRangeKm_invalidValuesReturnNull() {
        assertNull(parseRangeKm(null))
        assertNull(parseRangeKm(0f))
        assertNull(parseRangeKm(-1f))
        assertNull(parseRangeKm(Float.NaN))
        assertNull(parseRangeKm(Float.POSITIVE_INFINITY))
        assertNull(parseRangeKm(3000f * 1000f))
    }

    @Test
    fun tireWarningLevel_prioritizesWarningThenLeakThenPressure() {
        assertEquals(0, tireWarningLevel(null, null, null))
        assertEquals(0, tireWarningLevel(0, false, false))
        assertEquals(1, tireWarningLevel(null, true, false))
        assertEquals(2, tireWarningLevel(null, false, true))
        assertEquals(2, tireWarningLevel(2, false, false))
        assertEquals(3, tireWarningLevel(3, false, false))
        assertEquals(3, tireWarningLevel(9, false, false))
    }

    @Test
    fun vehicleSnapshot_tireWarningsDefaultNull() {
        val s = VehicleSnapshot()
        assertNull(s.tireWarnings)
        assertTrue(VehicleState().tireWarnings.isEmpty())
    }

    @Test
    fun fuelPercent_matchesRealCarReadings() {
        // 实车：sensorFuel=46000mL, capacity=55000mL(标称55L,实际50L) -> 92
        assertEquals(92, fuelPercentFromMl(46000f, 55000f))
        assertEquals(92, fuelPercentFromMl(46000f, 50000f))
        assertEquals(92, fuelPercentFromMl(46000f, 50f))
        assertEquals(50, fuelPercentFromMl(25000f, 50000f))
        // 原厂 FuLvlIndcdVal：230 -> 46000mL -> 92%
        assertEquals(92, fuelPercentFromRaw(230, 55000f))
        assertEquals(92, fuelPercentFromRaw(230, 50000f))
        assertEquals(92, fuelPercentFromRaw(230, null))
    }

    @Test
    fun fuelPercent_invalidReturnsNull() {
        assertNull(fuelPercentFromRaw(null, 50000f))
        assertNull(fuelPercentFromRaw(0, 50000f))
        assertNull(fuelPercentFromRaw(-3, 50000f))
        assertNull(fuelPercentFromRaw(300, 50000f))
        assertNull(fuelPercentFromMl(null, 50000f))
        assertNull(fuelPercentFromMl(0f, 50000f))
        assertNull(fuelPercentFromMl(-1f, 50000f))
        assertNull(fuelPercentFromMl(46000f, null))
        assertNull(fuelPercentFromMl(51000f, 50000f))
    }
}
