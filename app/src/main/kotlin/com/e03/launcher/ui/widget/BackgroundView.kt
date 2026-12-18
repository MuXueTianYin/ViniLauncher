package com.e03.launcher.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.core.WallpaperLibrary
import com.e03.launcher.core.Wallpapers

/**
 * 桌面背景：优先视频壁纸（视频层由 LauncherView 的 VideoView 播放，本视图仅铺黑底），
 * 其次壁纸库当前生效的照片（[WallpaperLibrary]），否则按 [Wallpapers] 9 张程序化风景预设绘制。
 * 渲染器移植自 cardesk ui/widget/WallpaperRenderer.kt。
 */
class BackgroundView(context: Context) : View(context) {
    private val prefs = Prefs(context)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    var videoActive: Boolean = false

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val night = Skin.pal.dark
        if (videoActive) {
            fill.color = 0xFF000000.toInt()
            canvas.drawRect(0f, 0f, w, h, fill)
            return
        }
        val bmp = WallpaperLibrary.cachedActiveBitmap(prefs) ?: WallpaperLibrary.loadActiveBitmap(context, prefs)
        if (bmp != null && !bmp.isRecycled) {
            WallpaperRenderer.drawCustom(canvas, bmp, w, h, night)
            return
        }
        val spec = Wallpapers.SPECS.getOrElse(Wallpapers.normalize(prefs.wallpaper)) { Wallpapers.SPECS[0] }
        WallpaperRenderer.draw(canvas, spec, w, h, night, resources)
    }
}
