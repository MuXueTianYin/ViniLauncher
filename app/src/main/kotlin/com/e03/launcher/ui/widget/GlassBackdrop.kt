package com.e03.launcher.ui.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.e03.launcher.core.GlassFx
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.WallpaperLibrary
import com.e03.launcher.core.Wallpapers

/**
 * 玻璃琉璃质感（v0.26.0）：预计算当前壁纸 1/8 缩略图（192×108）的盒式模糊底，
 * 供 [com.e03.launcher.ui.Ui.card] 裁剪绘制。切壁纸/主题/开关时重建，绘制时按 1920×1080 设计坐标对齐贴图。
 */
object GlassBackdrop {
    private const val W = GlassFx.BACKDROP_W
    private const val H = GlassFx.BACKDROP_H
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val path = Path()
    private val full = RectF(0f, 0f, 1920f, 1080f)

    @Volatile
    private var blurred: Bitmap? = null
    private var backdropKey: String? = null

    /** 按当前壁纸/主题重建模糊底；glass 关闭时释放缓存，black（视频壁纸黑底）时贴图透明。 */
    fun update(context: Context, prefs: Prefs, night: Boolean, glass: Boolean = true, black: Boolean = false) {
        val old = blurred
        if (!glass) {
            blurred = null
            backdropKey = null
            if (old != null && !old.isRecycled) old.recycle()
            return
        }
        val key = "${prefs.currentWallpaperKey()}|${prefs.wallpaper}|$night|$black"
        if (key == backdropKey && old != null && !old.isRecycled) return
        val bmp = build(context, prefs, night, black) ?: return
        backdropKey = key
        blurred = bmp
        if (old != null && old !== bmp && !old.isRecycled) old.recycle()
    }

    private fun build(context: Context, prefs: Prefs, night: Boolean, black: Boolean): Bitmap? = try {
        val src = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        if (!black) {
            val c = Canvas(src)
            val custom = WallpaperLibrary.cachedActiveBitmap(prefs) ?: WallpaperLibrary.loadActiveBitmap(context, prefs)
            if (custom != null && !custom.isRecycled) {
                WallpaperRenderer.drawCustom(c, custom, W.toFloat(), H.toFloat(), night)
            } else {
                val spec = Wallpapers.SPECS.getOrElse(Wallpapers.normalize(prefs.wallpaper)) { Wallpapers.SPECS[0] }
                WallpaperRenderer.draw(c, spec, W.toFloat(), H.toFloat(), night, context.resources)
            }
        }
        val px = IntArray(W * H)
        src.getPixels(px, 0, W, 0, 0, W, H)
        src.recycle()
        val out = GlassFx.boxBlur(px, W, H, GlassFx.BLUR_RADIUS)
        val dst = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        dst.setPixels(out, 0, W, 0, 0, W, H)
        dst
    } catch (t: Throwable) {
        null
    }

    /** 在圆角矩形 [r] 内贴出全屏模糊底；无模糊底时返回 false（调用方回退普通卡片）。 */
    fun draw(c: Canvas, r: RectF, radius: Float): Boolean {
        val bmp = blurred ?: return false
        if (bmp.isRecycled) return false
        c.save()
        path.reset()
        path.addRoundRect(r, radius, radius, Path.Direction.CW)
        c.clipPath(path)
        c.drawBitmap(bmp, null, full, paint)
        c.restore()
        return true
    }
}
