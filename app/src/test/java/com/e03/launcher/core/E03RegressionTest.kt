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

    @Test fun interceptionOnlyRequestsTrackKeys() {
        val keys = OemKeyProtocol.trackKeys
        assertEquals(setOf(87, 88, 89, 90, 200087, 200088), keys.toSet())
        assertTrue(keys.all { OemKeyProtocol.trackCode(it) in 87..88 })
    }

    @Test fun wheelKeys() {
        for (code in listOf(87, 90, 200087)) assertEquals(87, OemKeyProtocol.trackCode(code))
        for (code in listOf(88, 89, 200088)) assertEquals(88, OemKeyProtocol.trackCode(code))
        assertEquals(85, OemKeyProtocol.trackCode(85))
    }

    @Test fun wheelLogTapParsesMediaKeys() {
        assertEquals(87, com.e03.launcher.core.key.WheelLogTap.keyCodeOf("D/ECARX ( 1388): injectInputEvent MEDIA_NEXT"))
        assertEquals(88, com.e03.launcher.core.key.WheelLogTap.keyCodeOf("D/ECARX ( 1388): injectInputEvent MEDIA_PREVIOUS"))
        assertEquals(85, com.e03.launcher.core.key.WheelLogTap.keyCodeOf("D/ECARX ( 1388): injectInputEvent MEDIA_PLAY_PAUSE"))
        assertEquals(87, com.e03.launcher.core.key.WheelLogTap.keyCodeOf("D/ECARX ( 1388): injectInputEvent KEYCODE_MEDIA_FAST_FORWARD"))
        assertEquals(88, com.e03.launcher.core.key.WheelLogTap.keyCodeOf("D/ECARX ( 1388): injectInputEvent KEYCODE_MEDIA_REWIND"))
        assertNull(com.e03.launcher.core.key.WheelLogTap.keyCodeOf("D/ECARX ( 1388): injectInputEvent KEYCODE_BACK"))
    }

    @Test fun carSignalMapsMediaKeys() {
        val watch = com.e03.launcher.core.key.CarSignalWatcher
        assertEquals(88, watch.mediaKeyOf(29500, 1))
        assertEquals(87, watch.mediaKeyOf(29500, 2))
        assertNull(watch.mediaKeyOf(29500, 0))
        assertEquals(85, watch.mediaKeyOf(29502, 1))
        assertNull(watch.mediaKeyOf(29502, 0))
        assertNull(watch.mediaKeyOf(29498, 1))
        assertEquals(2, Prefs.MEDIA_KEY_SOURCE_LABELS.size)
        assertNotEquals(Prefs.MEDIA_KEY_SOURCE_CAR_SIGNAL, Prefs.MEDIA_KEY_SOURCE_LOG_TAP)
    }
}
