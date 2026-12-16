package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.InstalledApps
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** 开机启动应用选择页（参考 E03Tools BootAppsActivity / 车速事件 START_APP）：勾选即保存，可滚动。 */
class BootAppsPage(
    context: Context,
    private val prefs: Prefs,
    private val onBack: () -> Unit,
) : View(context) {
    private val panel = Ui.rect(48f, 64f, 1872f, 1056f)
    private val backRect = Ui.rect(88f, 94f, 252f, 150f)
    private val closeRect = Ui.rect(1704f, 94f, 1832f, 150f)
    private val listClip = Ui.rect(84f, 240f, 1840f, 968f)
    private val clipPath = Path()

    private var apps: List<InstalledApp> = emptyList()
    private var selected: MutableSet<String> = LinkedHashSet()
    private var scrollY = 0f
    private var maxScroll = 0f
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var downScroll = 0f
    private var dragging = false
    private var velocity = 0f
    private var fling = false
    private var flingV = 0f
    private val rowHits = ArrayList<Pair<RectF, InstalledApp>>()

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

    init {
        selected = LinkedHashSet(prefs.bootAppsList)
        apps = InstalledApps.query(context)
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.dialogOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 44f, strong = true)
        rowHits.clear()
        Ui.pill(canvas, backRect, p.surfaceSoft, p.stroke)
        Icons.draw(canvas, Icons.Kind.BACK, backRect.left + 30f, backRect.centerY(), 20f, p.text)
        Ui.text(canvas, "设置", backRect.left + 52f, backRect.centerY(), 21f, p.text, bold = true)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(canvas, "开机启动应用", panel.centerX(), 114f, 40f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(
            canvas,
            "勾选后每次开机按顺序自动启动 · 已选 ${selected.size} 个 · 延时 ${prefs.bootAppsDelaySec} 秒",
            panel.centerX(),
            170f,
            18f,
            p.textDim,
            align = Ui.Align.CENTER,
        )
        Ui.text(
            canvas,
            "直接拉起应用，不依赖其自身开机广播接收器；默认音乐源由音乐自启动接管，不会重复拉起",
            panel.centerX(),
            204f,
            16f,
            p.textFaint,
            align = Ui.Align.CENTER,
        )

        val rowH = 78f
        val gap = 8f
        val top0 = listClip.top + 4f
        val contentH = if (apps.isEmpty()) 0f else apps.size * rowH + (apps.size - 1) * gap
        val viewportH = listClip.height() - 8f
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll
        canvas.save()
        canvas.clipRect(listClip.left, listClip.top, listClip.right, listClip.bottom)
        for ((index, app) in apps.withIndex()) {
            val top = top0 + index * (rowH + gap) - scrollY
            if (top + rowH < listClip.top || top > listClip.bottom) continue
            val row = Ui.rect(88f, top, 1832f, top + rowH)
            val checked = app.pkg in selected
            Ui.fillRound(canvas, row, 22f, if (checked) Ui.withAlpha(p.accent, if (p.dark) 0x1F else 0x12) else p.surfaceSoft)
            Ui.strokeRound(canvas, row, 22f, if (checked) Ui.withAlpha(p.accentLight, 0x66) else Ui.withAlpha(p.text, if (p.dark) 0x1A else 0x12), 1.2f)
            val iconBox = Ui.rect(row.left + 18f, top + 17f, row.left + 62f, top + 61f)
            Ui.fillRound(canvas, iconBox, 14f, Ui.withAlpha(p.text, 0x12))
            drawIcon(canvas, app.icon, iconBox, app.label, app.pkg.hashCode())
            Ui.text(canvas, Ui.fitText(app.label, 22f, 1100f, bold = true), row.left + 80f, top + 31f, 22f, p.text, bold = true)
            Ui.text(canvas, Ui.fitText(app.pkg, 15f, 1100f), row.left + 80f, top + 57f, 15f, p.textDim)
            val cb = Ui.rect(row.right - 58f, top + 20f, row.right - 20f, top + 58f)
            if (checked) {
                Ui.fillRound(canvas, cb, 19f, p.accent)
                Ui.strokePath(canvas, p.accentInk, 3.2f) { path ->
                    path.moveTo(cb.left + 9f, cb.centerY() + 1f)
                    path.lineTo(cb.left + 16f, cb.centerY() + 8f)
                    path.lineTo(cb.left + 29f, cb.centerY() - 8f)
                }
            } else {
                Ui.strokeRound(canvas, cb, 19f, Ui.withAlpha(p.text, 0x45), 2f)
            }
            val hitTop = max(top, listClip.top)
            val hitBottom = min(top + rowH, listClip.bottom)
            if (hitBottom > hitTop) rowHits.add(Ui.rect(row.left, hitTop, row.right, hitBottom) to app)
        }
        canvas.restore()
        if (maxScroll > 0f) {
            val trackTop = listClip.top + 8f
            val trackH = listClip.bottom - listClip.top - 16f
            val thumbH = max(48f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (scrollY / maxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(1848f, thumbTop, 1854f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }
        val footer = when {
            apps.isEmpty() -> "没有可启动的应用"
            maxScroll > 0f -> "共 ${apps.size} 个可启动应用 · 上下滑动查看更多 · 勾选即保存"
            else -> "共 ${apps.size} 个可启动应用 · 勾选即保存"
        }
        Ui.text(canvas, footer, panel.centerX(), 1012f, 18f, p.textDim, align = Ui.Align.CENTER)
    }

    private fun toggle(app: InstalledApp) {
        if (!selected.remove(app.pkg)) selected.add(app.pkg)
        prefs.bootAppsList = selected.toList()
        Logx.i(LogTags.APP, "开机启动应用选择", "pkg" to app.pkg, "selected" to (app.pkg in selected), "count" to selected.size)
        invalidate()
    }

    private fun drawIcon(canvas: Canvas, drawable: Drawable?, box: RectF, label: String, pkgHash: Int) {
        if (drawable != null) {
            val d = drawable.constantState?.newDrawable()?.mutate() ?: drawable
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(box, 13f, 13f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            d.bounds = Rect(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
            d.draw(canvas)
            canvas.restore()
        } else {
            AppIcons.draw(canvas, box, com.e03.launcher.core.AppItem(label, pkgHash), 0)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                lastY = y
                lastT = SystemClock.uptimeMillis()
                downScroll = scrollY
                dragging = false
                velocity = 0f
                fling = false
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val dy = y - downY
                if (!dragging && abs(dy) > 12f) dragging = true
                if (dragging && maxScroll > 0f) {
                    val now = SystemClock.uptimeMillis()
                    val dt = (now - lastT).coerceAtLeast(1L)
                    val vy = (y - lastY) / dt
                    velocity = velocity * 0.6f + vy * 0.4f
                    scrollY = (downScroll - dy).coerceIn(0f, maxScroll)
                    lastY = y
                    lastT = now
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) {
                    if (maxScroll > 0f && abs(velocity) > 0.15f) {
                        flingV = (-velocity * 16f).coerceIn(-90f, 90f)
                        fling = true
                        postOnAnimation(flingRunnable)
                    }
                    dragging = false
                    return true
                }
                if (abs(x - downX) < 28f && abs(y - downY) < 28f) {
                    when {
                        backRect.contains(x, y) || closeRect.contains(x, y) || !panel.contains(x, y) -> onBack()
                        y in listClip.top..listClip.bottom -> {
                            for ((rect, app) in rowHits) {
                                if (rect.contains(x, y)) {
                                    toggle(app)
                                    break
                                }
                            }
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                dragging = false
                fling = false
                return true
            }
        }
        return true
    }
}
