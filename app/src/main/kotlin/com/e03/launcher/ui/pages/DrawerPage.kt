package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.Ui
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 全部应用抽屉：真实应用列表 + 搜索 + 网格（可上下滑动，显示全部应用）+ 点击启动。
 * 也作为「选择快捷应用」的选择器（[pickTitle] 非空时启用），点应用回传 [onPick]。
 */
class DrawerPage(
    context: Context,
    private val apps: List<InstalledApp>,
    private val onOpenApp: (InstalledApp) -> Unit,
    private val onClose: () -> Unit,
    private val pickTitle: String = "",
    private val showClear: Boolean = false,
    private val onPick: ((InstalledApp?) -> Unit)? = null,
) : EditText(context) {
    private val panel = Ui.rect(48f, 96f, 1872f, 940f)
    private val closeRect = Ui.rect(1682f, 126f, 1794f, 180f)
    private val clearRect = Ui.rect(1486f, 126f, 1668f, 180f)
    private val searchRect: RectF
        get() = if (showClear) Ui.rect(900f, 126f, 1470f, 180f) else Ui.rect(1000f, 126f, 1650f, 180f)
    private val gridClip = Ui.rect(84f, 224f, 1840f, 892f)
    private val cellHits = ArrayList<Pair<RectF, InstalledApp>>()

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

    init {
        setBackgroundResource(0)
        setTextColor(Color.TRANSPARENT)
        isCursorVisible = false
        isFocusable = true
        isFocusableInTouchMode = true
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                scrollY = 0f
                fling = false
                invalidate()
            }
        })
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 36f, strong = true)

        val pickMode = onPick != null
        Ui.text(canvas, pickTitle.ifEmpty { "全部应用" }, 100f, 156f, 42f, p.text, bold = true)
        val subtitle = if (pickMode) {
            "已安装应用 · ${apps.size} 个 · 点应用替换，输入关键字搜索"
        } else {
            "已安装应用 · ${apps.size} 个 · 输入关键字搜索，点击启动"
        }
        Ui.text(canvas, subtitle, 100f, 200f, 20f, p.textDim)

        Ui.pill(canvas, searchRect, p.surfaceSoft, p.stroke)
        val query = text.toString().trim()
        if (query.isEmpty()) {
            Ui.text(canvas, "搜索应用名称或包名", searchRect.left + 20f, searchRect.centerY(), 20f, p.textFaint)
        } else {
            Ui.text(canvas, Ui.fitText(query, 20f, searchRect.width() - 40f), searchRect.left + 20f, searchRect.centerY(), 20f, p.text)
        }

        if (showClear) {
            Ui.pill(canvas, clearRect, p.surfaceSoft, p.stroke)
            Ui.text(canvas, "清空该格", clearRect.centerX(), clearRect.centerY(), 20f, p.textDim, bold = true, align = Ui.Align.CENTER)
        }
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)

        cellHits.clear()
        val shown = apps.filter {
            query.isEmpty() || it.label.contains(query, ignoreCase = true) || it.pkg.contains(query, ignoreCase = true)
        }
        val cols = 6
        val gapX = 20f
        val gapY = 20f
        val cellW = 270f
        val cellH = 304f
        val startX = 100f
        val startY = 236f
        val viewportBottom = gridClip.bottom
        val rows = ceil(shown.size / cols.toFloat()).toInt()
        val contentH = if (rows == 0) 0f else rows * cellH + (rows - 1) * gapY
        val viewportH = viewportBottom - startY
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll

        canvas.save()
        canvas.clipRect(gridClip.left, gridClip.top, gridClip.right, gridClip.bottom)
        for ((index, app) in shown.withIndex()) {
            val left = startX + (index % cols) * (cellW + gapX)
            val top = startY + (index / cols) * (cellH + gapY) - scrollY
            if (top + cellH < gridClip.top || top > viewportBottom) continue
            val cell = Ui.rect(left, top, left + cellW, top + cellH)
            Ui.fillRound(canvas, cell, 26f, p.surfaceSoft)
            Ui.strokeRound(canvas, cell, 26f, p.stroke, 1.2f)

            val tile = Ui.rect(cell.centerX() - 42f, top + 50f, cell.centerX() + 42f, top + 134f)
            drawIcon(canvas, app, tile, index)

            Ui.text(canvas, Ui.fitText(app.label, 23f, cellW - 28f, bold = true), cell.centerX(), top + 188f, 23f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(canvas, Ui.fitText(app.pkg, 17f, cellW - 28f), cell.centerX(), top + 224f, 17f, p.textDim, align = Ui.Align.CENTER)
            val hitTop = max(top, gridClip.top)
            val hitBottom = min(top + cellH, viewportBottom)
            if (hitBottom > hitTop) cellHits.add(Ui.rect(cell.left, hitTop, cell.right, hitBottom) to app)
        }
        canvas.restore()

        // 滚动条
        if (maxScroll > 0f) {
            val trackTop = gridClip.top + 8f
            val trackBottom = viewportBottom - 8f
            val trackH = trackBottom - trackTop
            val thumbH = max(48f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (scrollY / maxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(1852f, thumbTop, 1858f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }

        val footer = when {
            shown.isEmpty() -> "没有匹配的应用"
            maxScroll > 0f -> "共 ${shown.size} 个匹配应用 · 上下滑动查看更多"
            pickMode -> "点击应用即可替换到当前格"
            else -> "点击应用图标即可启动"
        }
        Ui.text(canvas, footer, panel.centerX(), 912f, 18f, p.textDim, align = Ui.Align.CENTER)
    }

    private fun drawIcon(canvas: Canvas, app: InstalledApp, tile: RectF, index: Int) {
        val drawable = app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon
        if (drawable != null) {
            drawable.bounds = Rect(tile.left.toInt(), tile.top.toInt(), tile.right.toInt(), tile.bottom.toInt())
            drawable.draw(canvas)
            return
        }
        AppIcons.draw(canvas, tile, AppItem(app.label, app.pkg.hashCode()), index)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                touchMode = 0
                scrollVel = 0f
                fling = false
                if (searchRect.contains(event.x, event.y)) {
                    requestFocus()
                    showKeyboard()
                    return super.onTouchEvent(event)
                }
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
                if (searchRect.contains(event.x, event.y)) return super.onTouchEvent(event)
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
                hideKeyboard()
                clearFocus()
                if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                    val x = event.x
                    val y = event.y
                    if (showClear && clearRect.contains(x, y)) {
                        onPick?.invoke(null)
                    } else if (!panel.contains(x, y) || closeRect.contains(x, y)) {
                        onClose()
                    } else if (y in gridClip.top..gridClip.bottom) {
                        for ((rect, app) in cellHits) {
                            if (rect.contains(x, y)) {
                                if (onPick != null) onPick.invoke(app) else onOpenApp(app)
                                break
                            }
                        }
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

    private fun showKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(windowToken, 0)
    }
}
