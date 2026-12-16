package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.BootReceiverItem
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

/**
 * 自启动管理（iOS/macOS 设置风格）：按接收器列出监听 BOOT_COMPLETED 的组件，
 * 一键「禁止 / 允许」切换组件启用状态；默认仅个人应用，可切换显示系统应用；核心应用已保护。
 */
class AutoStartPage(
    context: Context,
    private val prefs: Prefs,
    private val onBack: () -> Unit,
) : View(context) {
    private val panel = Ui.rect(48f, 64f, 1872f, 1056f)
    private val backRect = Ui.rect(88f, 94f, 252f, 150f)
    private val closeRect = Ui.rect(1704f, 94f, 1832f, 150f)
    private val switchContainer = Ui.rect(1296f, 186f, 1832f, 242f)
    private val listClip = Ui.rect(84f, 258f, 1840f, 944f)
    private val clipPath = Path()

    private var includeSystem = false
    private var items: List<BootReceiverItem> = emptyList()
    private var scrollY = 0f
    private var maxScroll = 0f
    private var downX = 0f
    private var downY = 0f
    private var touchMode = 0
    private var downScroll = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var scrollVel = 0f
    private var fling = false
    private var flingV = 0f
    private val buttonHits = ArrayList<Pair<RectF, BootReceiverItem>>()
    private val switchHits = ArrayList<Pair<RectF, Boolean>>()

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
        refresh()
    }

    fun onPackagesChanged() = refresh()

    private fun refresh() {
        items = AppManager.listBootReceivers(context, includeSystem)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.dialogOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 44f, strong = true)
        buttonHits.clear()
        switchHits.clear()

        Ui.pill(canvas, backRect, p.surfaceSoft, p.stroke)
        Icons.draw(canvas, Icons.Kind.BACK, backRect.left + 30f, backRect.centerY(), 20f, p.text)
        Ui.text(canvas, "设置", backRect.left + 52f, backRect.centerY(), 21f, p.text, bold = true)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(canvas, "自启动管理", panel.centerX(), 114f, 40f, p.text, bold = true, align = Ui.Align.CENTER)

        val enabledCount = items.count { it.enabled }
        val disabledCount = items.size - enabledCount
        Ui.text(
            canvas,
            "共 ${items.size} 个开机广播接收器 · 已启用 $enabledCount · 已禁止 $disabledCount",
            panel.centerX(),
            158f,
            18f,
            p.textDim,
            align = Ui.Align.CENTER,
        )

        Ui.text(canvas, "仅管理开机广播（BOOT_COMPLETED）自启，按接收器组件禁止/允许", 96f, 214f, 19f, p.textDim)

        // 分段：个人应用 / 含系统应用
        Ui.pill(canvas, switchContainer, p.surfaceSoft, p.stroke)
        val labels = listOf("个人应用" to false, "含系统应用" to true)
        val innerLeft = switchContainer.left + 6f
        val innerW = switchContainer.width() - 12f
        val gap = 6f
        val segW = (innerW - gap) / 2f
        labels.forEachIndexed { i, (label, withSystem) ->
            val rect = Ui.rect(
                innerLeft + i * (segW + gap),
                switchContainer.top + 6f,
                innerLeft + i * (segW + gap) + segW,
                switchContainer.bottom - 6f,
            )
            val selected = withSystem == includeSystem
            if (selected) Ui.fillRound(canvas, rect, rect.height() / 2f, p.accent)
            Ui.text(
                canvas,
                label,
                rect.centerX(),
                rect.centerY(),
                19f,
                if (selected) p.accentInk else p.textDim,
                bold = selected,
                align = Ui.Align.CENTER,
            )
            switchHits.add(rect to withSystem)
        }

        val rowH = 86f
        val gapY = 10f
        val startTop = listClip.top + 4f
        val contentH = if (items.isEmpty()) 0f else items.size * rowH + (items.size - 1) * gapY
        val viewportH = listClip.height() - 8f
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll
        canvas.save()
        canvas.clipRect(listClip.left, listClip.top, listClip.right, listClip.bottom)
        if (items.isEmpty()) {
            Ui.text(canvas, "未发现开机广播接收器", panel.centerX(), 560f, 24f, p.textDim, align = Ui.Align.CENTER)
        }
        for ((index, item) in items.withIndex()) {
            val top = startTop + index * (rowH + gapY) - scrollY
            if (top + rowH < listClip.top || top > listClip.bottom) continue
            val row = Ui.rect(88f, top, 1832f, top + rowH)
            Ui.fillRound(canvas, row, 24f, p.surfaceSoft)
            Ui.strokeRound(canvas, row, 24f, Ui.withAlpha(p.text, if (p.dark) 0x1C else 0x14), 1f)
            val iconBox = Ui.rect(row.left + 18f, top + 17f, row.left + 70f, top + 69f)
            Ui.fillRound(canvas, iconBox, 15f, Ui.withAlpha(p.text, 0x12))
            drawIcon(canvas, item.icon, iconBox, item.label, item.component.flattenToString().hashCode())
            Ui.text(canvas, Ui.fitText(item.label, 22f, 820f, bold = true), row.left + 88f, top + 30f, 22f, p.text, bold = true)
            Ui.text(
                canvas,
                Ui.fitText(item.component.flattenToShortString(), 15f, 1280f),
                row.left + 88f,
                top + 59f,
                15f,
                p.textDim,
            )

            val protected = AppManager.isProtected(context, item.pkg)
            val stateColor = if (item.enabled) p.accentLight else p.textDim
            Ui.text(
                canvas,
                if (item.enabled) "已启用" else "已禁用",
                row.right - 170f,
                top + rowH / 2f,
                20f,
                stateColor,
                bold = true,
                align = Ui.Align.RIGHT,
            )
            val btn = Ui.rect(row.right - 152f, top + 21f, row.right - 24f, top + 65f)
            if (protected) {
                Ui.fillRound(canvas, btn, 22f, Ui.withAlpha(p.text, 0x14))
                Ui.text(canvas, "已保护", btn.centerX(), btn.centerY(), 18f, p.textDim, bold = true, align = Ui.Align.CENTER)
            } else if (item.enabled) {
                Ui.fillRound(canvas, btn, 22f, Ui.withAlpha(p.warn, if (p.dark) 0x26 else 0x1C))
                Ui.text(canvas, "禁止", btn.centerX(), btn.centerY(), 19f, p.warn, bold = true, align = Ui.Align.CENTER)
            } else {
                Ui.fillRound(canvas, btn, 22f, p.accentSoft)
                Ui.text(canvas, "允许", btn.centerX(), btn.centerY(), 19f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            }
            val hitTop = max(top, listClip.top)
            val hitBottom = min(top + rowH, listClip.bottom)
            if (hitBottom > hitTop) buttonHits.add(Ui.rect(btn.left, hitTop, btn.right, hitBottom) to item)
        }
        canvas.restore()

        if (maxScroll > 0f && contentH > 0f) {
            val trackTop = listClip.top + 8f
            val trackBottom = listClip.bottom - 8f
            val trackH = trackBottom - trackTop
            val thumbH = max(48f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (scrollY / maxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(1848f, thumbTop, 1854f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }

        Ui.text(canvas, "提示：自启动 = 开机广播拉起应用；禁止/允许仅切换接收器组件，不卸载应用本体。", panel.centerX(), 984f, 18f, p.textDim, align = Ui.Align.CENTER)
        Ui.text(canvas, "系统应用默认隐藏，显示后请勿随意禁止关键组件；核心应用已自动保护。", panel.centerX(), 1016f, 17f, p.textFaint, align = Ui.Align.CENTER)
    }

    private fun drawIcon(canvas: Canvas, drawable: Drawable?, box: RectF, label: String, hash: Int) {
        if (drawable != null) {
            val d = drawable.constantState?.newDrawable()?.mutate() ?: drawable
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(box, 14f, 14f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            d.bounds = Rect(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
            d.draw(canvas)
            canvas.restore()
        } else {
            AppIcons.draw(canvas, box, AppItem(label, hash), 0)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                touchMode = 0
                scrollVel = 0f
                fling = false
                if (maxScroll > 0f && x in listClip.left..listClip.right && y in listClip.top..listClip.bottom) {
                    touchMode = 1
                    downScroll = scrollY
                    lastY = y
                    lastT = SystemClock.uptimeMillis()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchMode >= 1) {
                    val dy = y - downY
                    if (touchMode == 1 && abs(dy) > 12f) touchMode = 2
                    if (touchMode == 2) {
                        val now = SystemClock.uptimeMillis()
                        val dt = (now - lastT).coerceAtLeast(1L)
                        val vy = (y - lastY) / dt
                        scrollVel = scrollVel * 0.6f + vy * 0.4f
                        scrollY = (downScroll - dy).coerceIn(0f, maxScroll)
                        lastY = y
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
                        flingV = (-scrollVel * 16f).coerceIn(-90f, 90f)
                        fling = true
                        postOnAnimation(flingRunnable)
                    }
                    return true
                }
                if (abs(x - downX) < 28f && abs(y - downY) < 28f) handleTap(x, y)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                touchMode = 0
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        if (backRect.contains(x, y) || closeRect.contains(x, y) || !panel.contains(x, y)) {
            onBack()
            return
        }
        for ((rect, withSystem) in switchHits) {
            if (rect.contains(x, y)) {
                if (includeSystem != withSystem) {
                    includeSystem = withSystem
                    scrollY = 0f
                    fling = false
                    refresh()
                }
                return
            }
        }
        for ((rect, item) in buttonHits) {
            if (rect.contains(x, y)) {
                toggle(item)
                return
            }
        }
    }

    private fun toggle(item: BootReceiverItem) {
        if (AppManager.isProtected(context, item.pkg)) {
            toast("「${item.label}」为核心应用，已保护禁止修改自启动")
            return
        }
        val target = !item.enabled
        val ok = AppManager.setBootReceiverEnabled(context, item.component, target)
        if (ok) {
            toast(if (target) "已允许「${item.label}」开机自启" else "已禁止「${item.label}」开机自启")
            refresh()
        } else {
            toast("操作失败：需安装 system 包（CHANGE_COMPONENT_ENABLED_STATE）")
            Logx.w(LogTags.SYS, "自启动管理：切换失败", "pkg" to item.pkg, "component" to item.component.flattenToShortString())
        }
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
}
