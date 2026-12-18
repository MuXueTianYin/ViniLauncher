package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DayNightSyncTest {
    @Test fun normalizeAndLabels() {
        assertEquals(DayNightSync.SOURCE_TIME, DayNightSync.normalize(null))
        assertEquals(DayNightSync.SOURCE_TIME, DayNightSync.normalize("bogus"))
        assertEquals(DayNightSync.SOURCE_AMAP, DayNightSync.normalize("amap"))
        assertEquals(listOf("time", "amap", "light", "headlight"), DayNightSync.SOURCES)
        assertEquals("跟随时间", DayNightSync.label("x"))
        assertEquals("跟随高德", DayNightSync.label("amap"))
        assertEquals("跟随光感", DayNightSync.label("light"))
        assertEquals("跟随车灯", DayNightSync.label("headlight"))
        assertTrue(DayNightSync.description("time").contains("06:00"))
        assertTrue(DayNightSync.description("time").contains("18:00"))
        assertEquals("随高德导航日夜切换", DayNightSync.description("amap"))
        assertEquals("依据环境光传感器", DayNightSync.description("light"))
        assertEquals("大灯开启即夜间", DayNightSync.description("headlight"))
    }

    @Test fun resolve_followsTimeWindow() {
        val day = DayNightSync.resolve("time", 10 * 60, true, true, true)
        assertFalse(day.night)
        assertFalse(day.fallback)
        assertEquals("time", day.used)
        assertTrue(DayNightSync.resolve("time", 6 * 60, null, null, null).night.not())
        assertTrue(DayNightSync.resolve("time", 18 * 60 - 1, false, false, false).night.not())
        assertTrue(DayNightSync.resolve("time", 18 * 60, false, false, false).night)
        assertTrue(DayNightSync.resolve("time", 3 * 60, false, false, false).night)
    }

    @Test fun resolve_usesEachSignalAndFallsBackToTime() {
        val amapNight = DayNightSync.resolve("amap", 10 * 60, amapNight = true, lightDark = null, headlightNight = null)
        assertTrue(amapNight.night)
        assertEquals("amap", amapNight.used)
        assertFalse(amapNight.fallback)

        val amapDayAtNight = DayNightSync.resolve("amap", 22 * 60, amapNight = false, lightDark = null, headlightNight = null)
        assertFalse(amapDayAtNight.night)
        assertFalse(amapDayAtNight.fallback)

        val amapFallback = DayNightSync.resolve("amap", 10 * 60, amapNight = null, lightDark = null, headlightNight = null)
        assertFalse(amapFallback.night)
        assertTrue(amapFallback.fallback)
        assertEquals("time", amapFallback.used)

        val light = DayNightSync.resolve("light", 10 * 60, amapNight = null, lightDark = true, headlightNight = null)
        assertTrue(light.night)
        assertEquals("light", light.used)
        assertFalse(light.fallback)

        val lightFallback = DayNightSync.resolve("light", 19 * 60, amapNight = null, lightDark = null, headlightNight = null)
        assertTrue(lightFallback.night)
        assertTrue(lightFallback.fallback)
        assertEquals("time", lightFallback.used)

        val headlight = DayNightSync.resolve("headlight", 10 * 60, amapNight = null, lightDark = null, headlightNight = true)
        assertTrue(headlight.night)
        assertEquals("headlight", headlight.used)
        assertFalse(headlight.fallback)

        val headlightFallback = DayNightSync.resolve("headlight", 10 * 60, amapNight = null, lightDark = null, headlightNight = null)
        assertFalse(headlightFallback.night)
        assertTrue(headlightFallback.fallback)

        // 其他来源的信号不会串台
        val isolated = DayNightSync.resolve("headlight", 10 * 60, amapNight = true, lightDark = true, headlightNight = null)
        assertFalse(isolated.night)
        assertTrue(isolated.fallback)

        // 未知来源按跟随时间处理
        val bogus = DayNightSync.resolve("nope", 22 * 60, amapNight = false, lightDark = false, headlightNight = false)
        assertTrue(bogus.night)
        assertEquals("time", bogus.used)
        assertFalse(bogus.fallback)
    }

    @Test fun headlightFromSensor_mapsAdaptApiConstants() {
        assertEquals(false, DayNightSync.headlightFromSensor(2101249f))
        assertEquals(true, DayNightSync.headlightFromSensor(2101250f))
        assertNull(DayNightSync.headlightFromSensor(null))
        assertNull(DayNightSync.headlightFromSensor(0f))
        assertNull(DayNightSync.headlightFromSensor(2101248f))
        assertNull(DayNightSync.headlightFromSensor(Float.NaN))
    }
}

class LightSensorPolicyTest {
    @Test fun hysteresis_honoursDeadBand() {
        assertFalse(LightSensorPolicy.next(null, 100f)!!)
        assertTrue(LightSensorPolicy.next(null, 5f)!!)

        assertFalse(LightSensorPolicy.next(false, 40f)!!)
        assertFalse(LightSensorPolicy.next(false, 12f)!!)
        assertTrue(LightSensorPolicy.next(false, 11.9f)!!)

        assertTrue(LightSensorPolicy.next(true, 20f)!!)
        assertTrue(LightSensorPolicy.next(true, 40f)!!)
        assertFalse(LightSensorPolicy.next(true, 40.1f)!!)
    }

    @Test fun invalidSample_keepsPreviousState() {
        assertNull(LightSensorPolicy.next(null, Float.NaN))
        assertTrue(LightSensorPolicy.next(true, Float.NaN)!!)
        assertFalse(LightSensorPolicy.next(false, -3f)!!)
        assertFalse(LightSensorPolicy.next(false, Float.POSITIVE_INFINITY)!!)
        assertTrue(LightSensorPolicy.next(true, 0f)!!)
    }
}

class WallpaperLibraryPureTest {
    private val image = WallpaperLibrary.Kind.IMAGE
    private val video = WallpaperLibrary.Kind.VIDEO
    private val gif = WallpaperLibrary.Kind.GIF

    @Test fun kindOfName_acceptsLibraryAndLegacyNames() {
        assertEquals(image, WallpaperLibrary.kindOfName("img_1700000000.jpg"))
        assertEquals(image, WallpaperLibrary.kindOfName("img_legacy_day.jpg"))
        assertEquals(image, WallpaperLibrary.kindOfName("IMG_123.JPG"))
        assertEquals(video, WallpaperLibrary.kindOfName("vid_123-1.mp4"))
        assertEquals(video, WallpaperLibrary.kindOfName("vid_legacy_night.mp4"))
        assertEquals(gif, WallpaperLibrary.kindOfName("gif_legacy_day.gif"))
        assertEquals(gif, WallpaperLibrary.kindOfName("gif_9.GIF"))
        assertNull(WallpaperLibrary.kindOfName("wallpaper.jpg"))
        assertNull(WallpaperLibrary.kindOfName("img_1.png"))
        assertNull(WallpaperLibrary.kindOfName("vid_.mp4.tmp"))
        assertNull(WallpaperLibrary.kindOfName(".nomedia"))
    }

    @Test fun newIdAndUniqueId() {
        assertEquals("img_5.jpg", WallpaperLibrary.newId(image, 5))
        assertEquals("vid_5.mp4", WallpaperLibrary.newId(video, 5))
        assertEquals("gif_5.gif", WallpaperLibrary.newId(gif, 5))
        assertEquals("img_9.jpg", WallpaperLibrary.uniqueId(image, 9) { false })
        assertEquals("img_9-1.jpg", WallpaperLibrary.uniqueId(image, 9) { it == "img_9.jpg" })
        assertEquals(
            "vid_9-2.mp4",
            WallpaperLibrary.uniqueId(video, 9) { it == "vid_9.mp4" || it == "vid_9-1.mp4" },
        )
    }

    @Test fun chooseLegacyActive_priorityAndSlotFallback() {
        // GIF > 视频 > 静态；夜间优先夜间版
        assertEquals(
            "gif_legacy_night.gif",
            WallpaperLibrary.chooseLegacyActive(true, true, true, true, true, true, true, true, true, night = true),
        )
        assertEquals(
            "gif_legacy_day.gif",
            WallpaperLibrary.chooseLegacyActive(true, true, true, true, true, true, true, true, true, night = false),
        )
        // GIF 关闭 → 视频
        assertEquals(
            "vid_legacy_day.mp4",
            WallpaperLibrary.chooseLegacyActive(false, true, true, true, true, true, true, true, true, night = false),
        )
        assertEquals(
            "vid_legacy_night.mp4",
            WallpaperLibrary.chooseLegacyActive(false, true, true, true, true, true, true, true, true, night = true),
        )
        // GIF / 视频关闭 → 静态
        assertEquals(
            "img_legacy_day.jpg",
            WallpaperLibrary.chooseLegacyActive(false, false, false, false, false, false, true, true, true, night = false),
        )
        // 夜间只导入夜间版：日间也会兜底用夜间版；反之亦然
        assertEquals(
            "img_legacy_night.jpg",
            WallpaperLibrary.chooseLegacyActive(false, false, false, false, false, false, true, false, true, night = false),
        )
        assertEquals(
            "img_legacy_day.jpg",
            WallpaperLibrary.chooseLegacyActive(false, false, false, false, false, false, true, true, false, night = true),
        )
        // 开关启用但文件缺失 → 顺延到下一优先级
        assertEquals(
            "img_legacy_day.jpg",
            WallpaperLibrary.chooseLegacyActive(true, false, false, true, false, false, true, true, false, night = false),
        )
        // 全关或全无文件 → null
        assertNull(WallpaperLibrary.chooseLegacyActive(false, true, true, false, true, true, false, true, true, night = true))
        assertNull(WallpaperLibrary.chooseLegacyActive(true, false, false, false, false, false, false, false, false, night = true))
    }

    @Test fun activeIdAfterDelete_onlyClearsDeletedActive() {
        assertEquals("", WallpaperLibrary.activeIdAfterDelete("img_1.jpg", "img_1.jpg"))
        assertEquals("img_2.jpg", WallpaperLibrary.activeIdAfterDelete("img_2.jpg", "img_1.jpg"))
        assertEquals("", WallpaperLibrary.activeIdAfterDelete(null, "img_1.jpg"))
        assertEquals("", WallpaperLibrary.activeIdAfterDelete("", "img_1.jpg"))
    }
}

class WallpaperScopeTest {
    private val entries = linkedMapOf("preset_0" to "day", "img_1.jpg" to "night", "preset_2" to "both")

    @Test fun changingScopeKeepsOtherPeriodSelection() {
        assertEquals("preset_0", chooseWallpaper(entries, "day", "preset_0", "preset_2"))
        assertEquals("img_1.jpg", chooseWallpaper(entries, "night", "preset_0", "img_1.jpg"))
        assertEquals("preset_2", chooseWallpaper(entries, "night", "preset_2", "img_1.jpg"))
    }

    @Test fun removingCurrentFallsBackOnlyWithinPeriod() {
        val remaining = entries - "img_1.jpg"
        assertEquals("preset_2", chooseWallpaper(remaining, "night", null, "img_1.jpg"))
        assertNull(chooseWallpaper(remaining - "preset_2", "night", null, "preset_2"))
    }
}
