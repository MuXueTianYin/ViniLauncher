package com.e03.launcher.core

import com.e03.launcher.core.live.InstrumentCast
import com.e03.launcher.core.live.VehicleAuto
import org.junit.Assert.assertEquals
import org.junit.Test

class V023FeaturesTest {
    @Test
    fun autoRecircPhaseTransitions() {
        val innerMin = 30
        val outerMin = 5
        assertEquals(0, VehicleAuto.nextRecircPhase(true, 29 * 60_000L, innerMin, outerMin))
        assertEquals(1, VehicleAuto.nextRecircPhase(true, 30 * 60_000L, innerMin, outerMin))
        assertEquals(0, VehicleAuto.nextRecircPhase(false, 4 * 60_000L, innerMin, outerMin))
        assertEquals(2, VehicleAuto.nextRecircPhase(false, 5 * 60_000L, innerMin, outerMin))
    }

    @Test
    fun amapIconMappings() {
        assertEquals(1, InstrumentCast.mapAmapIcon(1))
        assertEquals(7, InstrumentCast.mapAmapIcon(2))
        assertEquals(6, InstrumentCast.mapAmapIcon(3))
        assertEquals(5, InstrumentCast.mapAmapIcon(4))
        assertEquals(4, InstrumentCast.mapAmapIcon(5))
        assertEquals(15, InstrumentCast.mapAmapIcon(10))
        assertEquals(1, InstrumentCast.mapAmapIcon(99))
        assertEquals(109, InstrumentCast.mapWhiteArrow(1))
        assertEquals(121, InstrumentCast.mapWhiteArrow(11))
    }
}
