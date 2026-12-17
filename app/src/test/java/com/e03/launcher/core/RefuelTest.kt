package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RefuelTest {
    @Test fun capacityFromCar() {
        assertEquals("50", Refuel.capacityLiters(50000f))
        assertEquals("52.5", Refuel.capacityLiters(52.5f))
        for (invalid in listOf(null, 0f, -1f, Float.NaN, Float.MIN_VALUE, Float.POSITIVE_INFINITY)) {
            assertNull(Refuel.capacityLiters(invalid))
        }
    }

    @Test fun needDoesNotRequirePrice() {
        assertEquals("37.50", Refuel.needed("50", "25", true)?.toPlainString())
        assertNull(Refuel.estimate("50", "", "25", true))
        assertNull(Refuel.needed("50", "", true))
        assertNull(Refuel.needed("50", "51", false))
    }

    @Test fun equivalentUnits() {
        val expected = Refuel("37.50", "295.50")
        assertEquals(expected, Refuel.estimate("50", "7.88", "12.5", false))
        assertEquals(expected, Refuel.estimate("50", "7.88", "25", true))
    }

    @Test fun limitsAndRounding() {
        assertEquals(Refuel("0.00", "0.00"), Refuel.estimate("50", "7", "100", true))
        assertEquals(Refuel("50.00", "350.00"), Refuel.estimate("50", "7", "0", false))
        assertEquals(Refuel("0.50", "3.51"), Refuel.estimate("50", "7.01", "49.5", false))
        for (invalid in listOf("", "NaN", "-1", "0")) {
            assertNull(Refuel.estimate(invalid, "7", "1", false))
            assertNull(Refuel.estimate("50", invalid, "1", false))
        }
        assertNull(Refuel.estimate("50", "7", "51", false))
        assertNull(Refuel.estimate("50", "7", "101", true))
        assertNull(Refuel.estimate("50", "7", "-1", true))
    }

    @Test fun sensorSamples() {
        for (missing in listOf(null, Float.NaN, Float.MIN_VALUE, 0f, -1f, 120f)) {
            assertNull(Refuel.sensorPercent(missing, null))
        }
        assertEquals(25, Refuel.sensorPercent(25f, null))
        assertEquals(25, Refuel.sensorPercent(12500f, 50000f))
        assertEquals(25, Refuel.sensorPercent(12.5f, 50000f))
        assertNull(Refuel.sensorPercent(51000f, 50000f))
    }
}
