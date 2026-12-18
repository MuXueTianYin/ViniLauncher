package com.e03.launcher.core

import com.e03.launcher.BootHome
import com.e03.launcher.core.key.OemKeyProtocol
import org.junit.Assert.*
import org.junit.Test

class E03RegressionTest {
    @Test fun updateRestoresOnlyOurHome() {
        assertTrue(BootHome.restoreAfterUpdate(true, false, true, true, false))
        assertTrue(BootHome.restoreAfterUpdate(false, true, false, true, false))
        assertFalse(BootHome.restoreAfterUpdate(true, true, false, false, false))
        assertFalse(BootHome.restoreAfterUpdate(true, false, false, true, false))
        assertFalse(BootHome.restoreAfterUpdate(false, false, true, true, false))
    }

    @Test fun bootCompetition() {
        val es = "com.estrongs.android.pop"
        assertTrue(BootHome.shouldRestore(es, false, false, false))
        assertTrue(BootHome.shouldRestore("factory", true, false, false))
        assertFalse(BootHome.shouldRestore(es, false, true, false))
        assertFalse(BootHome.shouldRestore(es, false, false, true))
        assertFalse(BootHome.shouldRestore("camera", false, false, false))
        assertFalse(BootHome.shouldRestore(null, false, false, false))
    }

    @Test fun tankCorrection() {
        assertNull(Refuel.e03Capacity(null))
        assertEquals("52", Refuel.e03Capacity("52"))
        val tank = Refuel.e03Capacity(Refuel.capacityLiters(55000f))
        assertEquals("50", tank)
        assertEquals(Refuel("5.50", "44.00"), Refuel.estimate(tank!!, "8", "89", true))
    }

    @Test fun wheelKeys() {
        for (code in listOf(87, 90, 200087)) assertEquals(87, OemKeyProtocol.trackCode(code))
        for (code in listOf(88, 89, 200088)) assertEquals(88, OemKeyProtocol.trackCode(code))
        assertEquals(85, OemKeyProtocol.trackCode(85))
    }
}
