package com.e03.launcher.ui.pages

import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.Design
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.RecentTasks
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import java.util.Locale
import kotlin.math.abs

/**
 * 后台管理（最近任务）浮层：对照 cardesk `RecentTasksPage` 与手机最近任务逻辑——
 * 四列卡片列出最近任务，点击切回前台，单条关闭 / 锁定，底部清空（跳过锁定与自身），右上显示运行内存。
 */
class RecentsPage(
    context: Context,
    private val tasks: RecentTasks,
    private val onOpenApp: (RecentTasks.App) -> Unit,
    private val onClose: () -> Unit,
) : View(context) {
    private companion object {
        const val PANEL_LEFT = 100f
        const val PANEL_TOP = Design.STATUS_BAR_H
        const val PANEL_W = 1720f
        const val PANEL_H = 884f
        const val PAD = 40f
        const val COLS = 4
        const val GAP = 20f
        const val CELL_H = 176f
        const val GRID_TOP = PANEL_TOP + 128f
        const val CELL_W = (PANEL_W - PAD * 2f - GAP * (COLS - 1)) / COLS
    }

    private val prefs = Prefs(context)
    private val panel = Ui.rect(PANEL_LEFT, PANEL_TOP, PANEL_LEFT + PANEL_W, PANEL_TOP + PANEL_H)
    private val closeRect = Ui.rect(PANEL_LEFT + PANEL_W - PAD - 112f, PANEL_TOP + 30f, PANEL_LEFT + PANEL_W - PAD, PANEL_TOP + 82f)
    private val clearRect = Ui.rect(
        PANEL_LEFT + PANEL_W / 2f - 100f, PANEL_TOP + PANEL_H - 22f - 54f,
        PANEL_LEFT + PANEL_W / 2f + 100f, PANEL_TOP + PANEL_H - 22f,
    )

    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val icons = HashMap<String, Bitmap>()
    private val lockHits = HashMap<String, RectF>()
    private val closeHits = HashMap<String, RectF>()
    private val cardHits = ArrayList<Pair<RectF, RecentTasks.App>>()

    private var apps: List<RecentTasks.App> = emptyList()
    private var memText = "-- / -- GB"
    private var memFill = 0f
    private var loading = false
    private var loadVersion = 0
    private var clearResult = ""
    private var canRemove = false
    private var downX = 0f
    private var downY = 0f

    init {
        reload()
    }

    /** 在主线程外读取任务与缩略图（getTaskSnapshot 是 binder + 位图拷贝，不能压在 UI 线程）。 */
    fun reload(closing: RecentTasks.App? = null) {
        val version = ++loadVersion
        icons.clear()
        lockHits.clear()
        closeHits.clear()
        cardHits.clear()
        loading = true
        invalidate()
        Thread {
            val removed = closing != null && tasks.close(closing)
            val loaded = tasks.list()
            val removable = tasks.canRemove
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val info = ActivityManager.MemoryInfo()
            var text = "-- / -- GB"
            var fill = 0f
            if (am != null && runCatching { am.getMemoryInfo(info) }.isSuccess && info.totalMem > 0L) {
                val total = info.totalMem / 1073741824.0
                val used = (info.totalMem - info.availMem) / 1073741824.0
                text = String.format(Locale.US, "%.1f / %.1f GB", used, total)
                fill = (used / total).toFloat().coerceIn(0f, 1f)
            }
            post {
                if (version != loadVersion) return@post
                if (closing != null) {
                    clearResult = when {
                        loaded.any { it.pkg == closing.pkg } -> "「${closing.label}」仍有任务"
                        removed -> "已关闭「${closing.label}」"
                        else -> "未能确认「${closing.label}」已关闭"
                    }
                }
                apps = loaded
                memText = text
                memFill = fill
                canRemove = removable
                loading = false
                invalidate()
            }
        }.apply { name = "e03-recents"; isDaemon = true }.start()
    }

    private fun iconFor(app: RecentTasks.App): Bitmap? {
        icons[app.pkg]?.let { return it }
        val d: Drawable = app.icon ?: return null
        val bmp = runCatching {
            val out = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            d.setBounds(0, 0, 96, 96)
            d.draw(c)
            out
        }.getOrNull() ?: return null
        icons[app.pkg] = bmp
        return bmp
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.floatOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 36f, strong = true)

        // 标题 + 数量徽标
        Ui.text(canvas, "最近任务", PANEL_LEFT + PAD, PANEL_TOP + 56f, 40f, p.text, bold = true)
        val titleW = Ui.textWidth("最近任务", 40f, bold = true)
        val badge = Ui.rect(PANEL_LEFT + PAD + titleW + 16f, PANEL_TOP + 38f, PANEL_LEFT + PAD + titleW + 88f, PANEL_TOP + 74f)
        Ui.pill(canvas, badge, p.surfaceSoft, null)
        Ui.text(canvas, "${apps.size} 个", badge.centerX(), badge.centerY(), 19f, p.text, bold = true, align = Ui.Align.CENTER)

        // 运行内存
        val memRight = closeRect.left - 36f
        val memLeft = memRight - 300f
        Ui.text(canvas, "运行内存", memLeft, PANEL_TOP + 42f, 19f, p.textDim)
        Ui.text(canvas, memText, memRight, PANEL_TOP + 42f, 22f, p.text, bold = true, align = Ui.Align.RIGHT)
        val memBar = Ui.rect(memLeft, PANEL_TOP + 62f, memRight, PANEL_TOP + 68f)
        Ui.fillRound(canvas, memBar, 3f, p.surfaceSoft)
        if (memFill > 0f) Ui.fillRound(canvas, Ui.rect(memBar.left, memBar.top, memBar.left + memBar.width() * memFill, memBar.bottom), 3f, p.accent)

        // 关闭
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)

        Ui.line(canvas, PANEL_LEFT + PAD, PANEL_TOP + 106f, PANEL_LEFT + PANEL_W - PAD, PANEL_TOP + 106f, p.stroke, 1.2f)

        if (!tasks.available) {
            val hint = when (tasks.state) {
                RecentTasks.State.NO_PERMISSION -> "当前应用没有最近任务权限（需系统签名与 REAL_GET_TASKS 权限）"
                RecentTasks.State.UNSUPPORTED -> "此设备不支持最近任务"
                else -> ""
            }
            Ui.text(canvas, hint, panel.centerX(), panel.centerY(), 24f, p.textDim, align = Ui.Align.CENTER)
            return
        }
        if (loading && apps.isEmpty()) {
            Ui.text(canvas, "正在读取最近任务…", panel.centerX(), panel.centerY(), 24f, p.textDim, align = Ui.Align.CENTER)
            return
        }
        if (apps.isEmpty()) {
            Ui.text(canvas, "暂无最近任务", panel.centerX(), panel.centerY(), 24f, p.textDim, align = Ui.Align.CENTER)
            if (clearResult.isNotEmpty()) {
                Ui.text(canvas, clearResult, panel.centerX(), panel.centerY() + 44f, 20f, p.accentLight, align = Ui.Align.CENTER)
            }
            return
        }

        cardHits.clear()
        lockHits.clear()
        closeHits.clear()
        for ((i, app) in apps.withIndex()) {
            val row = i / COLS
            if (row >= 3) break
            val col = i % COLS
            val left = PANEL_LEFT + PAD + col * (CELL_W + GAP)
            val top = GRID_TOP + row * (CELL_H + GAP)
            val cell = Ui.rect(left, top, left + CELL_W, top + CELL_H)
            drawTaskCard(canvas, cell, app)
            cardHits.add(cell to app)
        }

        // 底部清空（无 REMOVE_TASKS 权限时置灰并说明原因）
        Ui.pill(canvas, clearRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "清空", clearRect.centerX(), clearRect.centerY(), 22f, if (canRemove) p.text else p.textDim, bold = true, align = Ui.Align.CENTER)
        val hint = clearResult.ifEmpty {
            if (canRemove) "" else "没有关闭任务的权限：需 system 包（REMOVE_TASKS）"
        }
        if (hint.isNotEmpty()) {
            Ui.text(canvas, hint, clearRect.right + 24f, clearRect.centerY(), 18f, p.textDim)
        }
    }

    private fun drawTaskCard(c: Canvas, cell: RectF, app: RecentTasks.App) {
        val p = Skin.pal
        Ui.fillRound(c, cell, 24f, p.surfaceSoft)
        Ui.strokeRound(c, cell, 24f, p.stroke, 1.2f)

        // 真实任务缩略图（getTaskSnapshot 拿不到就留空，不画假截图）
        val preview = Ui.rect(cell.right - 140f, cell.top + 14f, cell.right - 20f, cell.top + 96f)
        val thumb = app.thumbnail
        if (thumb != null) {
            c.save()
            val clip = android.graphics.Path().apply { addRoundRect(preview, 12f, 12f, android.graphics.Path.Direction.CW) }
            c.clipPath(clip)
            c.drawBitmap(thumb, centerCrop(thumb, preview), preview, iconPaint)
            c.restore()
            Ui.strokeRound(c, preview, 12f, p.stroke, 1f)
        }

        val iconBox = Ui.rect(cell.left + 20f, cell.top + 18f, cell.left + 72f, cell.top + 70f)
        Ui.fillRound(c, iconBox, 16f, Ui.withAlpha(p.text, 0x14))
        val bmp = iconFor(app)
        if (bmp != null) {
            c.drawBitmap(bmp, null, iconBox, iconPaint)
        } else {
            Ui.text(c, app.label.take(1), iconBox.centerX(), iconBox.centerY(), 26f, p.text, bold = true, align = Ui.Align.CENTER)
        }

        val tx = iconBox.right + 14f
        val maxW = ((if (thumb != null) preview.left else cell.right) - 16f - tx).coerceAtLeast(60f)
        Ui.text(c, Ui.fitText(app.label, 23f, maxW, bold = true), tx, cell.top + 36f, 23f, p.text, bold = true)
        Ui.text(c, Ui.fitText(app.pkg, 15f, maxW), tx, cell.top + 64f, 15f, p.textDim)

        val locked = tasks.isLocked(app.pkg)
        val lockRect = Ui.rect(cell.left + 18f, cell.bottom - 52f, cell.left + 118f, cell.bottom - 14f)
        Ui.pill(c, lockRect, if (locked) p.accent else p.surfaceSoft, if (locked) null else p.stroke)
        Ui.text(c, if (locked) "已锁定" else "锁定", lockRect.centerX(), lockRect.centerY(), 17f, if (locked) p.accentInk else p.text, bold = locked, align = Ui.Align.CENTER)
        val closeBtn = Ui.rect(lockRect.right + 10f, cell.bottom - 52f, lockRect.right + 10f + 112f, cell.bottom - 14f)
        Ui.pill(c, closeBtn, p.surfaceSoft, p.stroke)
        Ui.text(c, "关闭任务", closeBtn.centerX(), closeBtn.centerY(), 17f, if (canRemove) p.text else p.textDim, align = Ui.Align.CENTER)
        lockHits[app.pkg] = lockRect
        closeHits[app.pkg] = closeBtn
    }

    /** 缩略图按卡片比例居中裁切，避免任务截图被拉伸。 */
    private fun centerCrop(src: Bitmap, dst: RectF): Rect {
        val scale = maxOf(dst.width() / src.width, dst.height() / src.height)
        val w = dst.width() / scale
        val h = dst.height() / scale
        val dx = (src.width - w) / 2f
        val dy = (src.height - h) / 2f
        return Rect(dx.toInt(), dy.toInt(), (dx + w).toInt(), (dy + h).toInt())
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                    handleTap(event.x, event.y)
                }
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        if (!panel.contains(x, y) || closeRect.contains(x, y)) {
            onClose()
            return
        }
        if (loading || !tasks.available || apps.isEmpty()) return
        if (clearRect.contains(x, y)) {
            if (!canRemove) {
                clearResult = "没有关闭任务的权限（需 system 包）"
                invalidate()
                return
            }
            val removed = tasks.clear()
            clearResult = if (removed > 0) "已清理 $removed 个任务" else "没有可清理的任务"
            invalidate()
            reload()
            return
        }
        for (app in apps) {
            if (closeHits[app.pkg]?.contains(x, y) == true) {
                if (!canRemove) {
                    clearResult = "没有关闭任务的权限（需 system 包）"
                } else if (tasks.isLocked(app.pkg)) {
                    clearResult = "「${app.label}」已锁定，先解锁"
                } else {
                    clearResult = "正在关闭「${app.label}」…"
                    reload(closing = app)
                }
                invalidate()
                return
            }
            if (lockHits[app.pkg]?.contains(x, y) == true) {
                tasks.toggleLock(app.pkg)
                reload()
                return
            }
        }
        for ((cell, app) in cardHits) {
            if (cell.contains(x, y)) {
                onOpenApp(app)
                return
            }
        }
    }
}
