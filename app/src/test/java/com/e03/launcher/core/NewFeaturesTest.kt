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
        reverseView: Int = -1,
        rdView: Int = -1,
        dView: Int = -1,
        npClose: Boolean = false,
        radar: Boolean = false,
        alreadyOpen: Boolean = false,
        enabled: Boolean = true,
    ) = Camera360Policy.Input(enabled, gear, prev, radar, reverseView, rdView, dView, npClose, true, 300, alreadyOpen)

    @Test
    fun reverseOpensConfiguredView() {
        val actions = Camera360Policy.decide(input(gear = 'R', prev = 'P', reverseView = 5))
        assertEquals(1, actions.size)
        val action = actions[0] as Camera360Policy.Action.OpenAndView
        assertEquals(5, action.view)
        assertEquals(300, action.delayMs)
    }

    @Test
    fun rToDAndNpClose() {
        val rd = Camera360Policy.decide(input(gear = 'D', prev = 'R', rdView = 4))
        assertEquals(4, (rd[0] as Camera360Policy.Action.OpenAndView).view)
        val close = Camera360Policy.decide(input(gear = 'N', prev = 'D', npClose = true))
        assertEquals(Camera360Policy.Action.Close, close[0])
    }

    @Test
    fun radarOnlyWhenNotAlreadyOpenAndMasterEnabled() {
        assertEquals(Camera360Policy.Action.OpenOnly, Camera360Policy.decide(input(radar = true))[0])
        assertTrue(Camera360Policy.decide(input(radar = true, alreadyOpen = true)).isEmpty())
        assertTrue(Camera360Policy.decide(input(radar = true, enabled = false)).isEmpty())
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
