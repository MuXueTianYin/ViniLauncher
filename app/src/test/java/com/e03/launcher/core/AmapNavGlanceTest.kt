package com.e03.launcher.core

import com.e03.launcher.core.live.AmapNavBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AmapNavGlanceTest {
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
        assertEquals("→", AmapNavBridge.turnArrow(7))
        assertEquals("→", AmapNavBridge.turnArrow(66))
        assertEquals("↑", AmapNavBridge.turnArrow(1))
    }

    @Test
    fun favoriteKeyTypesMatchProtocol() {
        assertEquals(10040, AmapNavBridge.KEY_GO_HOME)
        assertEquals(10042, AmapNavBridge.KEY_GO_COMPANY)
        assertEquals("AUTO_WIDGET_GO_HOME", AmapNavBridge.ACTION_WIDGET_HOME)
        assertEquals("AUTO_WIDGET_GO_COMPANY", AmapNavBridge.ACTION_WIDGET_COMPANY)
        assertEquals("ecarx.navi.GO_HOME", AmapNavBridge.ACTION_ECARX_HOME)
        assertEquals("ecarx.navi.GO_COMPANY", AmapNavBridge.ACTION_ECARX_COMPANY)
    }

    @Test
    fun voiceKeyActionsIncludeHomeCompany() {
        assertTrue(Prefs.KEY_ACTION_VALUES.contains(Prefs.ACTION_NAVI_HOME))
        assertTrue(Prefs.KEY_ACTION_VALUES.contains(Prefs.ACTION_NAVI_COMPANY))
        assertEquals(Prefs.KEY_ACTION_LABELS.size, Prefs.KEY_ACTION_VALUES.size)
        assertEquals("回家", Prefs.KEY_ACTION_LABELS[Prefs.KEY_ACTION_VALUES.indexOf(Prefs.ACTION_NAVI_HOME)])
        assertEquals("公司", Prefs.KEY_ACTION_LABELS[Prefs.KEY_ACTION_VALUES.indexOf(Prefs.ACTION_NAVI_COMPANY)])
    }

    @Test
    fun instructionKeepsLegacyWording() {
        assertEquals("向左进入人民路", AmapNavBridge.instruction(2, "人民路"))
        assertEquals("向右进入滨江大道", AmapNavBridge.instruction(3, "滨江大道"))
        assertEquals("掉头", AmapNavBridge.instruction(8, ""))
        assertEquals("直行", AmapNavBridge.instruction(1, ""))
    }
}
