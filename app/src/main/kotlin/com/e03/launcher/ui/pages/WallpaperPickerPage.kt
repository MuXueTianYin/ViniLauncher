package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.RectF
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ImageLibrary
import com.e03.launcher.core.Skin
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.io.File
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 壁纸导入选择器（参考嘟嘟桌面「我的壁纸 → 导入壁纸」）：
 * 先弹出规格提示（图片 ≤5000×4000、视频 ≤2560×1440@60帧/MP4/<500MB、GIF ≤5MB），
 * 再用应用内文件浏览器按目录浏览（缩略图 + 文件大小），不依赖系统相册 / DocumentsUI。
 * 静态图片、动态视频、GIF 动图共用本模块（[Kind]）。
 */
class WallpaperPickerPage(
    context: Context,
    private val onPick: (String) -> Unit,
    private val onClose: () -> Unit,
    private val kind: Kind = Kind.IMAGE,
) : View(context) {
    enum class Kind { IMAGE, VIDEO, GIF }

    private class Entry(
        val file: File,
        val isDir: Boolean,
        val count: Int,
        val sizeBytes: Long,
        @Volatile var thumb: Bitmap?,
    )

    private val panel = Ui.rect(96f, 68f, 1824f, 1012f)
    private val closeRect = Ui.rect(1672f, 102f, 1782f, 158f)
    private val noticeCard = Ui.rect(520f, 220f, 1400f, 860f)
    private val knowRect = Ui.rect(770f, 744f, 1150f, 808f)
    private val gridClip = Ui.rect(120f, 232f, 1800f, 946f)
    private val cellHits = ArrayList<Pair<RectF, Entry>>()
    private val rootDir: File = Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")

    private var showNotice = true
    private var currentDir: File = rootDir
    private var items: List<Entry> = emptyList()
    private var loading = false
    @Volatile
    private var scanToken = 0

    private var downX = 0f
    private var downY = 0f
    private var scrollY = 0f
    private var maxScroll = 0f
    private var touchMode = 0
    private var downScroll = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var scrollVel = 0f
    private var fling = false
    private var flingV = 0f

    private val flingRunnable = object : Runnable {
        override fun run() {
            if (!fling) return
            scrollY = (scrollY + flingV).coerceIn(0f, maxScroll)
            if (scrollY <= 0f || scrollY >= maxScroll || abs(flingV) < 40f) {
                fling = false
                invalidate()
                return
            }
            flingV *= 0.90f
            invalidate()
            postOnAnimation(this)
        }
    }

    private fun startScan(dir: File) {
        currentDir = dir
        loading = true
        items = emptyList()
        scrollY = 0f
        fling = false
        maxScroll = 0f
        invalidate()
        val token = ++scanToken
        Thread {
            val list = runCatching { readDir(dir) }.getOrDefault(emptyList())
            post {
                if (token != scanToken) return@post
                items = list
                loading = false
                invalidate()
                Logx.i(LogTags.SETTING, "壁纸选择器：目录扫描完成", "dir" to dir.absolutePath, "count" to list.size)
            }
            // 缩略图延迟加载：先把文件列表放出来，再逐张解码回填（大图多时不会卡在「正在读取目录」）
            var decoded = 0
            for (entry in list) {
                if (token != scanToken) break
                if (entry.isDir) continue
                if (kind == Kind.VIDEO && decoded >= 48) continue
                entry.thumb = if (kind == Kind.VIDEO) decodeVideoThumb(entry.file) else decodeThumb(entry.file)
                decoded++
                if (decoded % 3 == 0) {
                    post { if (token == scanToken) invalidate() }
                }
            }
            if (decoded % 3 != 0) post { if (token == scanToken) invalidate() }
        }.apply {
            name = "wallpaper-picker-scan"
            isDaemon = true
        }.start()
    }

    private fun readDir(dir: File): List<Entry> {
        val children = dir.listFiles() ?: return emptyList()
        val dirs = ArrayList<Entry>()
        val files = ArrayList<Entry>()
        for (child in children) {
            val name = child.name
            if (name.startsWith(".")) continue
            if (child.isDirectory) {
                val count = runCatching {
                    child.listFiles()?.count { !it.isDirectory && acceptFile(it.name) } ?: 0
                }.getOrDefault(0)
                dirs.add(Entry(child, true, count, 0L, null))
            } else if (child.isFile && acceptFile(name)) {
                files.add(Entry(child, false, 0, child.length(), null))
            }
        }
        dirs.sortBy { it.file.name.lowercase() }
        files.sortWith(compareByDescending<Entry> { it.file.lastModified() }.thenBy { it.file.name.lowercase() })
        return (dirs + files).take(MAX_ITEMS)
    }

    private fun acceptFile(name: String): Boolean = when (kind) {
        Kind.IMAGE -> ImageLibrary.isImagePath(name)
        Kind.VIDEO -> name.lowercase().endsWith(".mp4")
        Kind.GIF -> name.lowercase().endsWith(".gif")
    }

    private fun decodeThumb(file: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB && bounds.outHeight / (sample * 2) >= THUMB) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        val bmp = BitmapFactory.decodeFile(file.absolutePath, opts) ?: return null
        centerCrop(bmp)
    }.getOrNull()

    private fun decodeVideoThumb(file: File): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            val frame = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.getFrameAtTime(0L)
                ?: return null
            val out = centerCrop(frame)
            if (out !== frame) frame.recycle()
            out
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun centerCrop(bmp: Bitmap): Bitmap {
        val scale = max(THUMB.toFloat() / bmp.width, THUMB.toFloat() / bmp.height)
        val nw = max(1, (bmp.width * scale).toInt())
        val nh = max(1, (bmp.height * scale).toInt())
        val scaled = Bitmap.createScaledBitmap(bmp, nw, nh, true)
        if (scaled !== bmp) bmp.recycle()
        val x = ((nw - THUMB) / 2).coerceAtLeast(0)
        val y = ((nh - THUMB) / 2).coerceAtLeast(0)
        val out = Bitmap.createBitmap(scaled, x, y, THUMB, THUMB)
        if (out !== scaled) scaled.recycle()
        return out
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        cellHits.clear()
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 40f, strong = true)

        Ui.text(canvas, pickerTitle(), 140f, 132f, 38f, p.text, bold = true)
        val pathText = currentDir.absolutePath
        Ui.text(canvas, Ui.fitText(pathText, 20f, 1440f), 140f, 186f, 20f, p.textDim)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.line(canvas, 140f, 214f, 1780f, 214f, Ui.withAlpha(p.text, 0x16), 1f)

        if (showNotice) {
            drawNotice(canvas)
            return
        }

        when {
            loading -> Ui.text(canvas, "正在读取目录…", panel.centerX(), 520f, 25f, p.textDim, align = Ui.Align.CENTER)
            items.isEmpty() -> {
                Ui.text(canvas, "该目录下没有可导入的${kindUnit()}", panel.centerX(), 500f, 25f, p.textDim, align = Ui.Align.CENTER)
                Ui.text(canvas, "可返回上一级目录，或把${kindUnit()}放到 Download 后重试", panel.centerX(), 546f, 19f, p.textFaint, align = Ui.Align.CENTER)
            }
        }

        drawUpEntry(canvas, p)

        val cols = 5
        val gapX = 16f
        val gapY = 10f
        val cellW = 320f
        val cellH = 196f
        val startX = 124f
        val startY = 232f
        val viewportBottom = gridClip.bottom
        val rows = ceil(items.size / cols.toFloat()).toInt()
        val contentH = if (rows == 0) 0f else rows * cellH + (rows - 1) * gapY
        val viewportH = viewportBottom - startY
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll

        canvas.save()
        canvas.clipRect(gridClip.left, gridClip.top, gridClip.right, gridClip.bottom)
        for ((index, entry) in items.withIndex()) {
            val left = startX + (index % cols) * (cellW + gapX)
            val top = startY + (index / cols) * (cellH + gapY) - scrollY
            if (top + cellH < gridClip.top || top > viewportBottom) continue
            drawEntry(canvas, entry, left, top, cellW, cellH)
        }
        canvas.restore()

        if (maxScroll > 0f) {
            val trackTop = gridClip.top + 8f
            val trackBottom = viewportBottom - 8f
            val trackH = trackBottom - trackTop
            val thumbH = max(48f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (scrollY / maxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(1806f, thumbTop, 1812f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }

        if (!loading && items.isNotEmpty()) {
            Ui.text(canvas, "点${kindUnit()}导入 · 点文件夹进入 · 共 ${items.size} 项", panel.centerX(), 974f, 18f, p.textDim, align = Ui.Align.CENTER)
        }
    }

    private fun drawUpEntry(c: Canvas, p: com.e03.launcher.core.Palette) {
        val rect = Ui.rect(1648f, 168f, 1782f, 204f)
        Ui.pill(c, rect, p.surfaceSoft, p.stroke)
        Ui.text(c, "↑ 上一级", rect.centerX(), rect.centerY(), 18f, if (currentDir.absolutePath != rootDir.absolutePath) p.text else p.textFaint, bold = true, align = Ui.Align.CENTER)
        cellHits.add(rect to Entry(rootDir, true, -1, 0L, null))
    }

    private fun pickerTitle(): String = when (kind) {
        Kind.IMAGE -> "请选择一张壁纸文件"
        Kind.VIDEO -> "请选择一段视频文件"
        Kind.GIF -> "请选择一段动图文件"
    }

    private fun kindUnit(): String = when (kind) {
        Kind.IMAGE -> "图片"
        Kind.VIDEO -> "视频"
        Kind.GIF -> "动图"
    }

    private fun noticeTitle(): String = when (kind) {
        Kind.IMAGE -> "导入壁纸规格"
        Kind.VIDEO -> "导入视频壁纸规格"
        Kind.GIF -> "导入动图壁纸规格"
    }

    private fun noticeLines(): List<String> = when (kind) {
        Kind.IMAGE -> listOf(
            "图片尺寸不大于 5000×4000",
            "支持 PNG、JPG、JPEG、WEBP、BMP 格式",
            "建议使用 16:9 横图（如 1920×1080），导入后居中裁切",
            "超出尺寸或无法解码的图片会被拒绝并提示原因",
        )
        Kind.VIDEO -> listOf(
            "视频不大于 2560×1440（60 帧）",
            "支持 MP4 格式，文件小于 500MB",
            "建议 1920×1080 / 30 帧以内播放更流畅",
            "超出规格或无法解码的视频会被拒绝并提示原因",
        )
        Kind.GIF -> listOf(
            "动画文件不大于 5MB，GIF 格式",
            "建议使用 16:9 横屏动图（如 1280×720）",
            "导入后按屏幕等比铺满，可随时在壁纸页切换",
            "超出大小或无法解码的动图会被拒绝并提示原因",
        )
    }

    private fun drawNotice(c: Canvas) {
        val p = Skin.pal
        c.drawRect(panel.left, panel.top, panel.right, panel.bottom, android.graphics.Paint().apply { color = p.scrim })
        Ui.card(c, noticeCard, 36f, strong = true)
        val cx = noticeCard.centerX()
        Ui.ring(c, cx, noticeCard.top + 74f, 26f, p.accentLight, 3.5f)
        Ui.text(c, "!", cx, noticeCard.top + 74f, 32f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, noticeTitle(), cx, noticeCard.top + 132f, 32f, p.text, bold = true, align = Ui.Align.CENTER)
        noticeLines().forEachIndexed { i, line ->
            Ui.text(c, line, cx, noticeCard.top + 206f + i * 54f, 23f, p.textDim, align = Ui.Align.CENTER)
        }
        Ui.pill(c, knowRect, p.accent, null)
        Ui.text(c, "看懂了", knowRect.centerX(), knowRect.centerY(), 24f, p.accentInk, bold = true, align = Ui.Align.CENTER)
    }

    private fun drawEntry(c: Canvas, entry: Entry, left: Float, top: Float, cellW: Float, cellH: Float) {
        val p = Skin.pal
        val cell = Ui.rect(left, top, left + cellW, top + cellH)
        val cx = cell.centerX()
        if (entry.isDir) {
            drawFolder(c, cx, top + 48f, p.accentLight, p.accentSoft)
            Ui.text(c, Ui.fitText(entry.file.name, 21f, cellW - 20f, bold = true), cx, top + 122f, 21f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(c, "文件夹 · ${entry.count} ${kindUnit()}", cx, top + 154f, 17f, p.textDim, align = Ui.Align.CENTER)
        } else {
            val tile = Ui.rect(cx - THUMB / 2f, top + 22f, cx + THUMB / 2f, top + 22f + THUMB)
            val bmp = entry.thumb
            if (bmp != null && !bmp.isRecycled) {
                c.save()
                val clip = android.graphics.Path().apply { addRoundRect(tile, 20f, 20f, android.graphics.Path.Direction.CW) }
                c.clipPath(clip)
                c.drawBitmap(bmp, null, tile, null)
                c.restore()
            } else {
                Ui.fillRound(c, tile, 20f, p.surfaceSoft)
                Ui.strokeRound(c, tile, 20f, p.stroke, 1.2f)
                Ui.text(c, kindUnit(), cx, tile.centerY(), 19f, p.textFaint, align = Ui.Align.CENTER)
            }
            Ui.text(c, Ui.fitText(entry.file.name, 20f, cellW - 16f, bold = true), cx, top + 132f, 20f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(c, "文件大小: ${ImageLibrary.formatSize(entry.sizeBytes)}", cx, top + 162f, 17f, p.textDim, align = Ui.Align.CENTER)
        }
        val hitTop = max(top, gridClip.top)
        val hitBottom = min(top + cellH, gridClip.bottom)
        if (hitBottom > hitTop) cellHits.add(Ui.rect(left, hitTop, left + cellW, hitBottom) to entry)
    }

    private fun drawFolder(c: Canvas, cx: Float, cy: Float, color: Int, soft: Int) {
        val w = 96f
        val h = 72f
        val body = Ui.rect(cx - w / 2f, cy - h / 2f + 8f, cx + w / 2f, cy + h / 2f)
        Ui.fillRound(c, Ui.rect(cx - w / 2f, cy - h / 2f, cx - w / 2f + 42f, cy - h / 2f + 22f), 8f, color)
        Ui.fillRound(c, body, 12f, color)
        Ui.fillRound(c, Ui.rect(body.left + 4f, body.top + 4f, body.right - 4f, body.top + 16f), 6f, soft)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                touchMode = 0
                scrollVel = 0f
                fling = false
                if (!showNotice && maxScroll > 0f && event.y in gridClip.top..gridClip.bottom) {
                    touchMode = 1
                    downScroll = scrollY
                    lastY = event.y
                    lastT = SystemClock.uptimeMillis()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchMode >= 1) {
                    val dy = event.y - downY
                    if (touchMode == 1 && abs(dy) > 12f) touchMode = 2
                    if (touchMode == 2) {
                        val now = SystemClock.uptimeMillis()
                        val dt = (now - lastT).coerceAtLeast(1L)
                        val vy = (event.y - lastY) / dt
                        scrollVel = scrollVel * 0.6f + vy * 0.4f
                        scrollY = (downScroll - dy).coerceIn(0f, maxScroll)
                        lastY = event.y
                        lastT = now
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (showNotice) {
                    if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                        when {
                            knowRect.contains(event.x, event.y) -> {
                                showNotice = false
                                startScan(currentDir)
                            }
                            closeRect.contains(event.x, event.y) -> onClose()
                        }
                    }
                    return true
                }
                val mode = touchMode
                touchMode = 0
                if (mode == 2) {
                    if (abs(scrollVel) > 0.15f) {
                        flingV = (-scrollVel * 16f).coerceIn(-70f, 70f)
                        fling = true
                        postOnAnimation(flingRunnable)
                    }
                    return true
                }
                if (abs(event.x - downX) < 26f && abs(event.y - downY) < 26f) {
                    val x = event.x
                    val y = event.y
                    if (closeRect.contains(x, y) || !panel.contains(x, y)) {
                        onClose()
                        return true
                    }
                    for ((rect, entry) in cellHits) {
                        if (!rect.contains(x, y)) continue
                        if (entry.count == -1) {
                            // 上一级
                            val parent = currentDir.parentFile
                            if (parent != null && currentDir.absolutePath != rootDir.absolutePath) startScan(parent)
                        } else if (entry.isDir) {
                            startScan(entry.file)
                        } else {
                            onPick(entry.file.absolutePath)
                        }
                        return true
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                touchMode = 0
                return true
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        scanToken++
        super.onDetachedFromWindow()
    }

    private companion object {
        const val THUMB = 112
        const val MAX_ITEMS = 120
    }
}
