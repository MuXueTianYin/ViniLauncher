package com.e03.launcher.core

import com.e03.launcher.core.live.AmapNavBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapNavBridgeTest {
    @Test
    fun glanceTextUsesArrowDistanceAndRoad() {
        assertEquals("← 320 米 · 人民路", AmapNavBridge.glanceText(2, "320 米", "人民路", "当前路"))
        assertEquals("→ 1.2 km · 滨江大道", AmapNavBridge.glanceText(3, "1.2 km", "滨江大道", ""))
        assertEquals("↑ 直行路", AmapNavBridge.glanceText(1, "—", "直行路", ""))
        assertEquals("↩ 掉头处", AmapNavBridge.glanceText(8, "", "掉头处", ""))
    }

    @Test
    fun turnArrowMapping() {
        assertEquals("↩", AmapNavBridge.turnArrow(8))
        assertEquals("←", AmapNavBridge.turnArrow(2))
        assertEquals("←", AmapNavBridge.turnArrow(65))
        assertEquals("→", AmapNavBridge.turnArrow(3))
        assertEquals("→", AmapNavBridge.turnArrow(66))
        assertEquals("↑", AmapNavBridge.turnArrow(1))
        assertEquals("↑", AmapNavBridge.turnArrow(99))
    }

    @Test
    fun instructionKeepsDirectionAndRoad() {
        assertEquals("向左进入人民路", AmapNavBridge.instruction(2, "人民路"))
        assertEquals("向右进入滨江大道", AmapNavBridge.instruction(3, "滨江大道"))
        assertEquals("掉头", AmapNavBridge.instruction(8, ""))
        assertEquals("直行进入环城路", AmapNavBridge.instruction(1, "环城路"))
    }

    @Test
    fun favoriteKeyTypesMatchProtocol() {
        assertEquals(10040, AmapNavBridge.KEY_GO_HOME)
        assertEquals(10042, AmapNavBridge.KEY_GO_COMPANY)
        assertTrue(AmapNavBridge.ACTION_WIDGET_HOME.contains("HOME"))
        assertTrue(AmapNavBridge.ACTION_WIDGET_COMPANY.contains("COMPANY"))
        assertTrue(AmapNavBridge.ACTION_ECARX_HOME.contains("GO_HOME"))
        assertTrue(AmapNavBridge.ACTION_ECARX_COMPANY.contains("GO_COMPANY"))
    }

    @Test
    fun voiceActionIdsAreStable() {
        assertEquals(7, Prefs.ACTION_NAVI_HOME)
        assertEquals(8, Prefs.ACTION_NAVI_COMPANY)
        assertTrue(Prefs.KEY_ACTION_VALUES.contains(Prefs.ACTION_NAVI_HOME))
        assertTrue(Prefs.KEY_ACTION_VALUES.contains(Prefs.ACTION_NAVI_COMPANY))
        assertEquals(Prefs.KEY_ACTION_LABELS.size, Prefs.KEY_ACTION_VALUES.size)
    }
}
