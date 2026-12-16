package com.e03.launcher.core

import com.e03.launcher.core.live.Camera360Policy
import com.e03.launcher.core.media.MediaSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsTest {
    @Test
    fun parseAndSelectCurrentLine() {
        val raw = "[ti:测试]\n[00:00.00]第一句\n[00:05.00]第二句\n[00:10.50]第三句"
        val timeline = LrcParser.parse(raw)
        assertNotNull(timeline)
        val t = timeline!!
        assertEquals(3, t.lines.size)
        assertEquals(-1, t.indexAt(0L - 1L))
        assertEquals(0, t.indexAt(1000L))
        assertEquals(1, t.indexAt(5000L))
        assertEquals(2, t.indexAt(12000L))
        assertEquals("第一句", t.prev(1))
        assertEquals("第二句", t.current(1))
        assertEquals("第三句", t.next(1))
        assertEquals(0.5f, t.wipeFraction(7750L, 1, 15000L), 0.001f)
    }

    @Test
    fun invalidLyricReturnsNull() {
        assertNull(LrcParser.parse("没有时间戳的歌词"))
        assertNull(LrcParser.parse(null))
    }
}

class Camera360PolicyTest {
    private fun input(
        gear: Char? = 'P',
        prev: Char? = 'P',
        reverseTrigger: Boolean = true,
        rdTrigger: Boolean = true,
        dTrigger: Boolean = true,
        reverseView: Int = -1,
        rdView: Int = -1,
        dView: Int = -1,
        npClose: Boolean = false,
        radar: Boolean = false,
        radarOpen: Boolean = true,
        alreadyOpen: Boolean = false,
        turnLeft: Boolean = false,
        turnRight: Boolean = false,
        hazard: Boolean = false,
        doorActive: Boolean = false,
        prevDoor: Boolean = false,
        doorTrigger: Boolean = false,
    ) = Camera360Policy.Input(
        gear = gear, prevGear = prev,
        reverseTrigger = reverseTrigger, rdTrigger = rdTrigger, dTrigger = dTrigger,
        reverseView = reverseView, rdView = rdView, dView = dView,
        npClose = npClose, delayMs = 300, alreadyOpen = alreadyOpen,
        radarActive = radar, radarOpen = radarOpen,
        turnLeft = turnLeft, turnRight = turnRight, hazard = hazard,
        doorActive = doorActive, prevDoor = prevDoor, doorTrigger = doorTrigger,
    )

    @Test
    fun reverseOpensConfiguredViewOnlyWhenTriggerEnabled() {
        val actions = Camera360Policy.decide(input(gear = 'R', prev = 'P', reverseView = 5))
        assertEquals(1, actions.size)
        val action = actions[0] as Camera360Policy.Action.OpenAndView
        assertEquals(5, action.view)
        assertEquals(300, action.delayMs)
        assertTrue(Camera360Policy.decide(input(gear = 'R', prev = 'P', reverseView = 5, reverseTrigger = false)).isEmpty())
    }

    @Test
    fun rToDAndNpCloseAreIndependent() {
        val rd = Camera360Policy.decide(input(gear = 'D', prev = 'R', rdView = 4))
        assertEquals(4, (rd[0] as Camera360Policy.Action.OpenAndView).view)
        assertTrue(Camera360Policy.decide(input(gear = 'D', prev = 'R', rdView = 4, rdTrigger = false)).isEmpty())
        val close = Camera360Policy.decide(input(gear = 'N', prev = 'D', npClose = true))
        assertEquals(Camera360Policy.Action.Close, close[0])
        assertTrue(Camera360Policy.decide(input(gear = 'N', prev = 'D', npClose = false)).isEmpty())
    }

    @Test
    fun radarAndDoorOnlyWhenNotAlreadyOpen() {
        val radar = Camera360Policy.decide(input(radar = true))[0] as Camera360Policy.Action.OpenOnly
        assertEquals("雷达", radar.reason)
        assertTrue(Camera360Policy.decide(input(radar = true, alreadyOpen = true)).isEmpty())
        assertTrue(Camera360Policy.decide(input(radar = true, radarOpen = false)).isEmpty())
        val door = Camera360Policy.decide(input(doorTrigger = true, doorActive = true, prevDoor = false, dView = 2))[0] as Camera360Policy.Action.OpenAndView
        assertEquals("车门打开", door.reason)
        assertTrue(Camera360Policy.decide(input(doorTrigger = false, doorActive = true, prevDoor = false)).isEmpty())
        assertTrue(Camera360Policy.decide(input(gear = null)).isEmpty())
    }

    @Test
    fun gearMapping() {
        assertEquals('D', Camera360Policy.gearFromSignal(1))
        assertEquals('R', Camera360Policy.gearFromSignal(2))
        assertEquals('N', Camera360Policy.gearFromSignal(3))
        assertEquals('P', Camera360Policy.gearFromSignal(4))
        assertNull(Camera360Policy.gearFromSignal(9))
        assertEquals('R', Camera360Policy.gearFromText("r"))
    }

    @Test
    fun speedTriggerOpensOnlyOnDecelerationCrossing() {
        val base = input(gear = 'D', prev = 'D', dView = 4)
        val open = base.copy(speedTrigger = true, speedTriggerKmh = 15, prevSpeedKmh = 40, speedKmh = 10)
        val action = Camera360Policy.decide(open)[0] as Camera360Policy.Action.OpenAndView
        assertEquals(4, action.view)
        assertEquals("减速至阈值", action.reason)
        assertTrue(Camera360Policy.decide(open.copy(prevSpeedKmh = 10, speedKmh = 5)).isEmpty())
        assertTrue(Camera360Policy.decide(open.copy(prevSpeedKmh = 20, speedKmh = 18)).isEmpty())
        assertTrue(Camera360Policy.decide(open.copy(alreadyOpen = true)).isEmpty())
        assertTrue(Camera360Policy.decide(open.copy(speedTrigger = false)).isEmpty())
        assertEquals("减速至阈值", (Camera360Policy.decide(open.copy(dView = -1))[0] as Camera360Policy.Action.OpenOnly).reason)
    }

    @Test
    fun turnLampLeftRightHazardAreIndependent() {
        val base = input(gear = 'D', prev = 'D', dView = 2, turnLeft = true, turnRight = true)
        val left = Camera360Policy.decide(base.copy(prevTurnLamp = "off", turnLamp = "left"))[0] as Camera360Policy.Action.OpenAndView
        assertEquals(2, left.view)
        assertEquals("转向灯", left.reason)
        assertEquals("转向灯", (Camera360Policy.decide(base.copy(prevTurnLamp = "off", turnLamp = "right"))[0] as Camera360Policy.Action.OpenAndView).reason)
        assertTrue(Camera360Policy.decide(base.copy(prevTurnLamp = "left", turnLamp = "left")).isEmpty())
        assertTrue(Camera360Policy.decide(base.copy(prevTurnLamp = "left", turnLamp = "off")).isEmpty())
        assertTrue(Camera360Policy.decide(base.copy(prevTurnLamp = "off", turnLamp = "left", turnLeft = false)).isEmpty())
        assertTrue(Camera360Policy.decide(base.copy(prevTurnLamp = "off", turnLamp = "hazard")).isEmpty())
        val hazard = Camera360Policy.decide(base.copy(prevTurnLamp = "off", turnLamp = "hazard", hazard = true))[0] as Camera360Policy.Action.OpenAndView
        assertEquals("双闪", hazard.reason)
    }
}

class SystemPolicyTest {
    @Test
    fun buildsAndPreservesOtherSegments() {
        val current = "immersive.full=*:foo=bar:immersive.status=old"
        val target = SystemPolicy.build(current, hideStatus = true, hideDock = true)
        assertTrue(target.contains("immersive.full=*"))
        assertTrue(target.contains("foo=bar"))
        assertTrue(target.contains("immersive.status=*"))
        assertTrue(target.contains("immersive.navigation=*"))
        assertFalse(target.contains("immersive.status=old"))
    }

    @Test
    fun removesOwnedSegmentsWhenOff() {
        val target = SystemPolicy.build("immersive.full=*:immersive.status=*:immersive.navigation=*", false, false)
        assertEquals("immersive.full=*", target)
        assertEquals("null", SystemPolicy.build("immersive.status=*", false, false))
    }
}

class MediaSourcesTest {
    @Test
    fun fixedNineSourcesAndPackageMapping() {
        assertEquals(9, MediaSources.LIST.size)
        assertEquals("qq", MediaSources.idForPackage("com.tencent.qqmusiccar"))
        assertEquals("netease", MediaSources.idForPackage("com.netease.cloudmusic.iot"))
        assertEquals("kugou", MediaSources.idForPackage("com.kugou.android.auto"))
        assertEquals("soda", MediaSources.idForPackage("com.luna.music.car"))
        assertEquals("generic", MediaSources.idForPackage("com.unknown.player"))
        assertEquals("netease", MediaSources.resolveSourceId("netease", "qq"))
        assertEquals("qq", MediaSources.resolveSourceId("generic", "qq"))
    }
}

class ScheduledTasksTest {
    @Test
    fun encodeDecodeRoundTrip() {
        val list = listOf(
            ScheduledTask("a", ScheduledTasks.COND_BOOT, ScheduledTasks.ACTION_HOTSPOT_ON, "", 3, true),
            ScheduledTask("b", ScheduledTasks.COND_LAUNCH, ScheduledTasks.ACTION_APP, "com.autonavi.amapauto", 5, false),
        )
        val decoded = ScheduledTasks.decode(ScheduledTasks.encode(list))
        assertEquals(2, decoded.size)
        assertEquals("a", decoded[0].id)
        assertEquals(ScheduledTasks.COND_BOOT, decoded[0].condition)
        assertEquals(ScheduledTasks.ACTION_HOTSPOT_ON, decoded[0].action)
        assertEquals(3, decoded[0].delaySeconds)
        assertTrue(decoded[0].enabled)
        assertEquals("com.autonavi.amapauto", decoded[1].target)
        assertFalse(decoded[1].enabled)
    }

    @Test
    fun invalidFieldsFallBackAndLabelsWork() {
        val decoded = ScheduledTasks.decode("""[{"id":"x","condition":"BAD","action":"NOPE","delaySeconds":99,"enabled":true}]""")
        assertEquals(1, decoded.size)
        assertEquals(ScheduledTasks.COND_LAUNCH, decoded[0].condition)
        assertEquals(ScheduledTasks.ACTION_APP, decoded[0].action)
        assertEquals(ScheduledTasks.DELAY_MAX, decoded[0].delaySeconds)
        assertEquals("进入桌面后 5 秒", ScheduledTasks.conditionLabel(ScheduledTask("t", delaySeconds = 5)))
        assertEquals("开启热点", ScheduledTasks.actionLabel(ScheduledTask("t", action = ScheduledTasks.ACTION_HOTSPOT_ON)))
        assertTrue(ScheduledTasks.examples().isNotEmpty())
        assertTrue(ScheduledTasks.decode("not json").isEmpty())
    }
}
