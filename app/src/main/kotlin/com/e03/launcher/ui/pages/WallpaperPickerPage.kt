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

/** 照片、MP4 和 GIF 共用跨目录选择，按勾选顺序导入。 */
class WallpaperPickerPage(
    context: Context,
    private val onPick: (List<File>, String) -> Unit,
    private val onClose: () -> Unit,
    initialScope: String,
) : View(context) {
    private val selected = linkedSetOf<File>()
    private var scope = initialScope
    private val applyRect = Ui.rect(1410f, 898f, 1780f, 972f)
    private val scopes = listOf("both" to "日夜通用", "day" to "仅日间", "night" to "仅夜间")
    private fun scopeRect(i: Int) = Ui.rect(140f + i * 194f, 898f, 320f + i * 194f, 972f)
    private var importing = false

    private class Entry(
        val file: File,
        val isDir: Boolean,
        val count: Int,
        val sizeBytes: Long,
    )

    private val thumbs = android.util.LruCache<File, Bitmap>(40)
    private val requested = hashSetOf<File>()

    private val panel = Ui.rect(96f, 68f, 1824f, 1012f)
    private val closeRect = Ui.rect(1672f, 102f, 1782f, 158f)
    private val gridClip = Ui.rect(120f, 232f, 1800f, 880f)
    private val cellHits = ArrayList<Pair<RectF, Entry>>()
    private val rootDir: File = Environment.getExternalStorageDirectory() ?: File("/storage/emulated/0")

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

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startScan(currentDir)
    }

    private fun startScan(dir: File) {
        currentDir = dir
        requested.clear()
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
                dirs.add(Entry(child, true, count, 0L))
            } else if (child.isFile && acceptFile(name)) {
                files.add(Entry(child, false, 0, child.length()))
            }
        }
        dirs.sortBy { it.file.name.lowercase() }
        files.sortWith(compareByDescending<Entry> { it.file.lastModified() }.thenBy { it.file.name.lowercase() })
        return dirs + files
    }

    private fun requestThumb(file: File) {
        if (importing || !requested.add(file)) return
        val token = scanToken
        android.os.AsyncTask.SERIAL_EXECUTOR.execute {
            if (token != scanToken) return@execute
            val bitmap = if (file.extension.equals("mp4", true)) decodeVideoThumb(file) else decodeThumb(file)
            if (bitmap != null) post {
                if (token != scanToken) return@post
                requested.remove(file)
                thumbs.put(file, bitmap)
                postInvalidateOnAnimation()
            }
        }
    }

    private fun acceptFile(name: String) = ImageLibrary.isImagePath(name) ||
        name.endsWith(".gif", true) || name.endsWith(".mp4", true)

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
            centerCrop(frame)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun centerCrop(bmp: Bitmap): Bitmap {
        val side = min(bmp.width, bmp.height)
        val x = (bmp.width - side) / 2
        val y = (bmp.height - side) / 2
        val out = Bitmap.createBitmap(THUMB, THUMB, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(bmp, Rect(x, y, x + side, y + side), Rect(0, 0, THUMB, THUMB), android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
        bmp.recycle()
        return out
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        cellHits.clear()
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 40f, strong = true)

        Ui.text(canvas, "添加壁纸", 140f, 132f, 38f, p.text, bold = true)
        val pathText = currentDir.absolutePath
        Ui.text(canvas, Ui.fitText(pathText, 20f, 1440f), 140f, 186f, 20f, p.textDim)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.line(canvas, 140f, 214f, 1780f, 214f, Ui.withAlpha(p.text, 0x16), 1f)

        when {
            loading -> Ui.text(canvas, "正在读取目录…", panel.centerX(), 520f, 25f, p.textDim, align = Ui.Align.CENTER)
            items.isEmpty() -> {
                Ui.text(canvas, "该目录下没有可导入的文件", panel.centerX(), 500f, 25f, p.textDim, align = Ui.Align.CENTER)
                Ui.text(canvas, "可返回上一级目录，或把文件放到 Download 后重试", panel.centerX(), 546f, 19f, p.textFaint, align = Ui.Align.CENTER)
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
        val first = (scrollY / (cellH + gapY)).toInt() * cols
        val end = ceil((scrollY + viewportH) / (cellH + gapY)).toInt() * cols
        for (index in first until min(items.size, end)) {
            val entry = items[index]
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

        scopes.forEachIndexed { i, (key, label) ->
            val r = scopeRect(i)
            Ui.pill(canvas, r, if (scope == key) p.accentSoft else p.surfaceSoft)
            Ui.text(canvas, label, r.centerX(), r.centerY(), 22f, if (scope == key) p.accentLight else p.text, bold = scope == key, align = Ui.Align.CENTER)
        }
        Ui.text(canvas, "照片 · MP4 · GIF    可跨目录多选", 770f, 936f, 20f, p.textDim)
        Ui.pill(canvas, applyRect, if (selected.isEmpty()) p.surfaceSoft else p.accent)
        Ui.text(canvas, if (importing) "正在导入…" else "导入并应用（${selected.size}）",
            applyRect.centerX(), applyRect.centerY(), 24f, if (selected.isEmpty()) p.textDim else p.accentInk, bold = true, align = Ui.Align.CENTER)
    }

    private fun drawUpEntry(c: Canvas, p: com.e03.launcher.core.Palette) {
        val rect = Ui.rect(1648f, 168f, 1782f, 204f)
        Ui.pill(c, rect, p.surfaceSoft, p.stroke)
        Ui.text(c, "↑ 上一级", rect.centerX(), rect.centerY(), 18f, if (currentDir.absolutePath != rootDir.absolutePath) p.text else p.textFaint, bold = true, align = Ui.Align.CENTER)
        cellHits.add(rect to Entry(rootDir, true, -1, 0L))
    }

    private fun drawEntry(c: Canvas, entry: Entry, left: Float, top: Float, cellW: Float, cellH: Float) {
        val p = Skin.pal
        val cell = Ui.rect(left, top, left + cellW, top + cellH)
        val cx = cell.centerX()
        if (entry.isDir) {
            drawFolder(c, cx, top + 48f, p.accentLight, p.accentSoft)
            Ui.text(c, Ui.fitText(entry.file.name, 21f, cellW - 20f, bold = true), cx, top + 122f, 21f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(c, "文件夹 · ${entry.count} 文件", cx, top + 154f, 17f, p.textDim, align = Ui.Align.CENTER)
        } else {
            val tile = Ui.rect(cx - THUMB / 2f, top + 6f, cx + THUMB / 2f, top + 6f + THUMB)
            val bmp = thumbs.get(entry.file)
            if (bmp == null) requestThumb(entry.file)
            if (bmp != null && !bmp.isRecycled) {
                c.save()
                val clip = android.graphics.Path().apply { addRoundRect(tile, 20f, 20f, android.graphics.Path.Direction.CW) }
                c.clipPath(clip)
                c.drawBitmap(bmp, null, tile, null)
                c.restore()
            } else {
                Ui.fillRound(c, tile, 20f, p.surfaceSoft)
                Ui.strokeRound(c, tile, 20f, p.stroke, 1.2f)
                Ui.text(c, entry.file.extension.uppercase(), cx, tile.centerY(), 19f, p.textFaint, align = Ui.Align.CENTER)
            }
            Ui.text(c, Ui.fitText(entry.file.name, 20f, cellW - 16f, bold = true), cx, top + 144f, 20f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(c, "${entry.file.extension.uppercase()} · ${ImageLibrary.formatSize(entry.sizeBytes)}", cx, top + 174f, 17f, p.textDim, align = Ui.Align.CENTER)
        }
        if (entry.file in selected) {
            Ui.strokeRound(c, cell, 20f, p.accent, 3f)
            Ui.circle(c, cell.right - 32f, cell.top + 32f, 21f, p.accent)
            Icons.draw(c, Icons.Kind.CHECK, cell.right - 32f, cell.top + 32f, 24f, p.accentInk)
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
        if (importing) return true
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                touchMode = 0
                scrollVel = 0f
                fling = false
                if (maxScroll > 0f && event.y in gridClip.top..gridClip.bottom) {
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
                    if (applyRect.contains(x, y) && selected.isNotEmpty()) {
                        importing = true
                        scanToken++
                        invalidate()
                        onPick(selected.toList(), scope)
                        return true
                    }
                    for (i in scopes.indices) {
                        if (scopeRect(i).contains(x, y)) {
                            scope = scopes[i].first
                            invalidate()
                            return true
                        }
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
                            if (!selected.add(entry.file)) selected.remove(entry.file)
                            invalidate()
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
    }
}
