package com.e03.launcher.ui.widget

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.e03.launcher.core.Wallpapers.WallpaperSpec
import kotlin.math.max

/**
 * 壁纸渲染器（v0.13.0）：预设壁纸改为 Bitmap 资源绘制（解码降采样 + LRU 缓存 + 居中裁切填满），
 * 夜间统一叠加 40% 暗部罩层与顶部渐深，保证浅色文字可读。
 *
 * 缓存按 `(资源名, 请求宽高)` 区分：全屏与设置页缩略图各用自己需要的最小解码尺寸；
 * 总条目 10、总字节 40MB 双闸，避免把全屏成品挤出缓存。
 */
object WallpaperRenderer {

    private const val MAX_CACHE = 10
    private const val MAX_CACHE_BYTES = 40L * 1024 * 1024

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size <= MAX_CACHE) return false
            eldest?.value?.let { recycle(it) }
            return true
        }
    }
    private var cacheBytes = 0L

    private fun recycle(bitmap: Bitmap) {
        if (!bitmap.isRecycled) {
            cacheBytes -= bitmap.byteCount.toLong()
            bitmap.recycle()
        }
    }

    /** 预设壁纸：从 drawable-nodpi 解码并按居中裁切铺满目标区域。 */
    fun draw(
        canvas: Canvas,
        spec: WallpaperSpec,
        w: Float,
        h: Float,
        night: Boolean,
        resources: Resources,
    ) {
        if (w < 2f || h < 2f) return
        val iw = w.toInt()
        val ih = h.toInt()
        val key = "${spec.resName}|${iw}x$ih"
        val cached = cache[key]
        val bmp: Bitmap = if (cached == null || cached.isRecycled) {
            val resId = resources.getIdentifier(spec.resName, "drawable", "com.e03.launcher")
            val decoded = if (resId != 0) decodeSampled(resources, resId, iw, ih) else null
            if (decoded == null) return
            cache[key] = decoded
            cacheBytes += decoded.byteCount.toLong()
            while (cacheBytes > MAX_CACHE_BYTES && cache.size > 1) {
                val it = cache.entries.iterator()
                if (!it.hasNext()) break
                val eldest = it.next()
                it.remove()
                recycle(eldest.value)
            }
            decoded
        } else {
            cached
        }
        drawBitmapFill(canvas, bmp, w, h)
        if (night) drawNightScrim(canvas, w, h)
    }

    /** 丢掉缓存（内存吃紧时可以调）。 */
    fun clearCache() {
        cache.values.forEach { recycle(it) }
        cache.clear()
        cacheBytes = 0L
    }

    /** 自定义静态壁纸（用户导入）：与预设共用居中裁切与夜间罩层，不入缓存。 */
    fun drawCustom(canvas: Canvas, bitmap: Bitmap?, w: Float, h: Float, night: Boolean) {
        if (w < 2f || h < 2f) return
        if (bitmap == null || bitmap.isRecycled) return
        drawBitmapFill(canvas, bitmap, w, h)
        if (night) drawNightScrim(canvas, w, h)
    }

    private fun drawBitmapFill(canvas: Canvas, bitmap: Bitmap, w: Float, h: Float) {
        val srcW = bitmap.width.toFloat()
        val srcH = bitmap.height.toFloat()
        val scale = max(w / srcW, h / srcH)
        val dw = srcW * scale
        val dh = srcH * scale
        val left = (w - dw) / 2f
        val top = (h - dh) / 2f
        paint.alpha = 255
        paint.shader = null
        paint.isFilterBitmap = true
        canvas.drawBitmap(
            bitmap,
            Rect(0, 0, bitmap.width, bitmap.height),
            RectF(left, top, left + dw, top + dh),
            paint,
        )
    }

    /** 夜间罩层：40% 黑 + 顶部渐深（与自定义壁纸口径一致）。 */
    private fun drawNightScrim(canvas: Canvas, w: Float, h: Float) {
        canvas.save()
        canvas.drawColor(0x66000000)
        paint.shader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(0x40000000, 0x00000000),
            floatArrayOf(0f, 0.55f),
            Shader.TileMode.CLAMP,
        )
        paint.alpha = 255
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null
        canvas.restore()
    }

    private fun decodeSampled(resources: Resources, resId: Int, reqW: Int, reqH: Int): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(resources, resId, bounds)
            var sample = 1
            var halfW = bounds.outWidth / 2
            var halfH = bounds.outHeight / 2
            while (halfW >= reqW && halfH >= reqH && halfW > 0 && halfH > 0) {
                sample *= 2
                halfW /= 2
                halfH /= 2
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            BitmapFactory.decodeResource(resources, resId, opts)
        }.getOrNull()
    }
}
