package com.e03.launcher.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** v0.10.0：GIF 壁纸规格 / 视频壁纸规格（嘟嘟口径）/ 分屏应用偏好纯函数。 */
class WallpaperAndSplitTest {

    private fun gifHeader(magic: String): ByteArray = magic.toByteArray(Charsets.US_ASCII) + byteArrayOf(0, 0, 0)

    @Test
    fun gifHeader_acceptsGif87aAndGif89a() {
        assertTrue(GifWallpaper.isGifHeader(gifHeader("GIF89a")))
        assertTrue(GifWallpaper.isGifHeader(gifHeader("GIF87a")))
        assertFalse(GifWallpaper.isGifHeader(gifHeader("GIF88a")))
        assertFalse(GifWallpaper.isGifHeader("PNG".toByteArray()))
        assertFalse(GifWallpaper.isGifHeader(null))
    }

    @Test
    fun gifValidate_rejectsOversizeEmptyAndNonGif() {
        assertEquals("文件不存在或为空", GifWallpaper.validate(0L, gifHeader("GIF89a")))
        assertTrue(GifWallpaper.validate(GifWallpaper.MAX_BYTES + 1, gifHeader("GIF89a"))!!.startsWith("动图超过 5MB"))
        assertEquals("仅支持 GIF 格式动图", GifWallpaper.validate(1024L, "JPEG".toByteArray()))
        assertNull(GifWallpaper.validate(1024L, gifHeader("GIF89a")))
        assertNull(GifWallpaper.validate(GifWallpaper.MAX_BYTES, gifHeader("GIF87a")))
    }

    @Test
    fun videoSpec_duduHardLimits_2560x1440_60fps_500mb() {
        val ok = VideoSpec.Info(2560, 1440, 60f, 5_000L, 1024L)
        assertTrue(VideoSpec.check(ok) is VideoSpec.Verdict.Warn) // 超软上限（1080p30）但允许导入
        val okSmall = VideoSpec.Info(1920, 1080, 30f, 5_000L, 1024L)
        assertEquals(VideoSpec.Verdict.Ok, VideoSpec.check(okSmall))
        assertTrue(VideoSpec.check(VideoSpec.Info(2561, 1440, 30f, 1L, 1L)) is VideoSpec.Verdict.Reject)
        assertTrue(VideoSpec.check(VideoSpec.Info(1920, 1441, 30f, 1L, 1L)) is VideoSpec.Verdict.Reject)
        assertTrue(VideoSpec.check(VideoSpec.Info(1920, 1080, 60.1f, 1L, 1L)) is VideoSpec.Verdict.Reject)
    }

    @Test
    fun videoSpec_rejectsOver500mb() {
        val over = VideoSpec.Info(1920, 1080, 30f, 1_000L, VideoSpec.MAX_BYTES + 1)
        val verdict = VideoSpec.check(over)
        assertTrue(verdict is VideoSpec.Verdict.Reject)
        assertEquals("视频文件超过 500MB", (verdict as VideoSpec.Verdict.Reject).reason)
        assertTrue(VideoSpec.check(VideoSpec.Info(1920, 1080, 30f, 1_000L, VideoSpec.MAX_BYTES)) is VideoSpec.Verdict.Ok)
    }

    @Test
    fun splitScreen_prefSemantics() {
        assertTrue(SplitScreen.isAuto(SplitScreen.AUTO))
        assertFalse(SplitScreen.isAuto(SplitScreen.OFF))
        assertTrue(SplitScreen.isOff(SplitScreen.OFF))
        assertFalse(SplitScreen.isOff("com.autonavi.amapauto"))
        assertTrue(SplitScreen.isAmap("com.autonavi.amapauto"))
        assertTrue(SplitScreen.isAmap("com.autonavi.amapautp.yh"))
        assertFalse(SplitScreen.isAmap("com.android.gallery3d"))
    }

    @Test
    fun amap_usesSplitEvenBeforeTaskAppears() {
        for (pkg in SplitScreen.AMAP_PACKAGES + "com.autonavi.channel") {
            assertTrue(SplitScreen.onDemand(pkg))
            assertTrue(SplitScreen.openInSplit(pkg, pkg, running = false))
            assertTrue(SplitScreen.openInSplit(pkg, pkg, running = true))
            assertFalse(SplitScreen.openInSplit(pkg, null, running = false))
            assertFalse(SplitScreen.openInSplit(pkg, "other.app", running = true))
        }
    }

    @Test
    fun otherApps_onlyReuseAnExistingSplitTask() {
        val pkg = "com.android.gallery3d"
        assertFalse(SplitScreen.onDemand(pkg))
        assertFalse(SplitScreen.openInSplit(pkg, pkg, running = false))
        assertTrue(SplitScreen.openInSplit(pkg, pkg, running = true))
    }

    @Test
    fun forwardedTouch_preservesFlagsAndKeepsFocusFromAndroid12() {
        for (sdk in 28..30) assertEquals(0x02, SplitLaunchPolicy.touchFlags(sdk, 0x02))
        for (sdk in 31..32) assertEquals(0x42, SplitLaunchPolicy.touchFlags(sdk, 0x02))
    }

    @Test
    fun splitLaunch_requiresLandscapeAndZeroRotation() {
        assertTrue(SplitLaunchPolicy.landscapeReady(1118, 670, 0))
        assertFalse(SplitLaunchPolicy.landscapeReady(670, 1118, 0))
        assertFalse(SplitLaunchPolicy.landscapeReady(1118, 0, 0))
        for (rotation in 1..3) assertFalse(SplitLaunchPolicy.landscapeReady(1118, 670, rotation))
    }

    @Test
    fun splitLaunch_portraitReadyForRightPane() {
        assertTrue(SplitLaunchPolicy.portraitReady(670, 1118, 0))
        assertFalse(SplitLaunchPolicy.portraitReady(1118, 670, 0))
        assertFalse(SplitLaunchPolicy.portraitReady(0, 1118, 0))
        assertFalse(SplitLaunchPolicy.portraitReady(670, 670, 0))
        for (rotation in 1..3) assertFalse(SplitLaunchPolicy.portraitReady(670, 1118, rotation))
    }

    @Test
    fun explicitRestart_requiresKnownMainDisplayTask() {
        assertTrue(SplitLaunchPolicy.canReclaim(405, 0, owned = true))
        assertFalse(SplitLaunchPolicy.canReclaim(405, 0, owned = false))
        assertFalse(SplitLaunchPolicy.canReclaim(405, 7, owned = true))
        assertTrue(SplitLaunchPolicy.canReclaim(405, 7, owned = true, emulatorTab = true))
        assertFalse(SplitLaunchPolicy.canReclaim(405, 7, owned = false, emulatorTab = true))
        assertFalse(SplitLaunchPolicy.canReclaim(405, -1, owned = true, emulatorTab = true))
        assertFalse(SplitLaunchPolicy.canReclaim(405, -1, owned = true))
        assertFalse(SplitLaunchPolicy.canReclaim(-1, 0, owned = true))
    }

    @Test
    fun cardLayout_fourFixedPresetsAndWidths() {
        val presets = CardLayout.Preset.values()
        assertEquals(4, presets.size)
        assertEquals(CardLayout.Preset.CLASSIC, CardLayout.DEFAULT)
        val classic = CardLayout.widths(CardLayout.Preset.CLASSIC)
        assertEquals(5, classic.size)
        assertEquals(CardLayout.ROW_WIDTH, classic.sumOf { it.second.toDouble() }.toFloat() + CardLayout.ROW_GAP * 4)
        // 右侧竖排：快捷/音乐/车控三卡，靠右竖排（非横向一行），包含快捷应用卡
        val stack = CardLayout.widths(CardLayout.Preset.RIGHT_STACK)
        assertEquals(listOf(CardLayout.QUICK, CardLayout.MUSIC, CardLayout.CLIMATE), stack.map { it.first })
        assertTrue(stack.all { it.second == CardLayout.SIDE_WIDTH && CardLayout.SIDE_WIDTH <= CardLayout.ROW_WIDTH })
        assertTrue(CardLayout.isVertical(CardLayout.Preset.RIGHT_STACK))
        assertTrue(CardLayout.hasQuick(CardLayout.Preset.RIGHT_STACK))
        // 双卡大组件：音乐 + 车控左右对半，合计铺满整行
        val dual = CardLayout.widths(CardLayout.Preset.DUAL_FOCUS)
        assertEquals(listOf(CardLayout.MUSIC to CardLayout.DUAL_WIDTH, CardLayout.CLIMATE to CardLayout.DUAL_WIDTH), dual)
        assertEquals(CardLayout.ROW_WIDTH, dual.sumOf { it.second.toDouble() }.toFloat() + CardLayout.ROW_GAP)
        assertFalse(CardLayout.isVertical(CardLayout.Preset.DUAL_FOCUS))
        assertFalse(CardLayout.hasQuick(CardLayout.Preset.DUAL_FOCUS))
        assertTrue(CardLayout.widths(CardLayout.Preset.HIDDEN).isEmpty())
        assertEquals(presets.size, presets.map { it.id }.toSet().size)
    }

    @Test
    fun cardLayout_encodeDecodeAndLegacyFallback() {
        for (preset in CardLayout.Preset.values()) {
            assertEquals(preset, CardLayout.decode(CardLayout.encode(preset)))
            assertEquals(preset, CardLayout.normalize(CardLayout.encode(preset)))
        }
        assertNull(CardLayout.decode("quick:AUTO:1,music:MEDIUM:1"))
        assertEquals(CardLayout.Preset.CLASSIC, CardLayout.normalize("quick:AUTO:1,music:MEDIUM:1"))
        // v0.18 之前的音乐大卡/车控大卡已被右侧竖排/双卡大组件替换，旧值回退默认经典五卡
        assertNull(CardLayout.decode("music_large"))
        assertNull(CardLayout.decode("climate_large"))
        assertEquals(CardLayout.Preset.CLASSIC, CardLayout.normalize("music_large"))
        assertEquals(CardLayout.Preset.CLASSIC, CardLayout.normalize("climate_large"))
        assertEquals(CardLayout.Preset.CLASSIC, CardLayout.normalize(""))
    }

    @Test
    fun wallpaperCatalog_nineNamedResources() {
        assertEquals(9, Wallpapers.COUNT)
        assertEquals(9, Wallpapers.SPECS.size)
        assertEquals(9, Wallpapers.NAMES.toSet().size)
        assertTrue(Wallpapers.SPECS.all { it.name.isNotBlank() && it.desc.isNotBlank() && it.resName.startsWith("preset_wallpaper_") })
        assertEquals(Wallpapers.SPECS.map { it.index }, (0..8).toList())
        assertEquals(0, Wallpapers.next(8))
        assertEquals(8, Wallpapers.prev(0))
        assertEquals(3, Wallpapers.spec(-6).index)
    }

    @Test
    fun manualSplit_reusesEmbeddedAndOnlyReclaimsOneTask() {
        for (single in listOf(true, false)) {
            assertEquals(SplitLaunchPolicy.Action.REUSE_OWN, SplitLaunchPolicy.decide(true, 1, single, true, false))
            assertEquals(SplitLaunchPolicy.Action.START_NEW, SplitLaunchPolicy.decide(false, 0, single, true, false))
            assertEquals(SplitLaunchPolicy.Action.RECLAIM_AND_START, SplitLaunchPolicy.decide(false, 1, single, true, false))
            assertEquals(SplitLaunchPolicy.Action.OCCUPIED, SplitLaunchPolicy.decide(false, 2, single, true, false))
            assertEquals(SplitLaunchPolicy.Action.ABORT_PREWARM, SplitLaunchPolicy.decide(false, 1, single, true, true))
            assertEquals(SplitLaunchPolicy.Action.ABORT_PREWARM, SplitLaunchPolicy.decide(false, 1, single, false, true))
        }
    }

    @Test
    fun splitLaunchPolicy_neverAutomaticallyMigratesSingleTaskTask() {
        // singleTask 应用（高德）在其它屏已有任务：自动路径只能占位，不能迁移/拉起
        assertEquals(
            SplitLaunchPolicy.Action.OCCUPIED,
            SplitLaunchPolicy.decide(false, 1, singleTaskApp = true, explicitReclaim = false, offscreenPrewarm = false),
        )
        // 用户显式重试：先回收其它屏任务再在虚拟屏新开
        assertEquals(
            SplitLaunchPolicy.Action.RECLAIM_AND_START,
            SplitLaunchPolicy.decide(false, 1, singleTaskApp = true, explicitReclaim = true, offscreenPrewarm = false),
        )
        // 后台预热命中其它屏任务：静默放弃
        assertEquals(
            SplitLaunchPolicy.Action.ABORT_PREWARM,
            SplitLaunchPolicy.decide(false, 1, singleTaskApp = true, explicitReclaim = false, offscreenPrewarm = true),
        )
        // 支持多实例的应用：自动进入时可在虚拟屏开独立任务
        assertEquals(
            SplitLaunchPolicy.Action.START_NEW,
            SplitLaunchPolicy.decide(false, 1, singleTaskApp = false, explicitReclaim = false, offscreenPrewarm = false),
        )
        // 虚拟屏已有任务：复用；完全没有任务：新开
        assertEquals(SplitLaunchPolicy.Action.REUSE_OWN, SplitLaunchPolicy.decide(true, 0, true, false, false))
        assertEquals(SplitLaunchPolicy.Action.START_NEW, SplitLaunchPolicy.decide(false, 0, true, false, false))
    }
}
