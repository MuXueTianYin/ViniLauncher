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
}
