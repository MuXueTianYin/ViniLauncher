package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 全部应用抽屉（v0.9.0 iOS App Library 风格）：磨砂玻璃面板 + 放大 squircle 图标 +
 * 仅显示应用名（隐藏包名）+ 居中搜索栏 + 6 列纵向滚动 + 点击启动。
 * 也作为「选择快捷应用」的选择器（[pickTitle] 非空时启用），点应用回传 [onPick]。
 */
class DrawerPage(
    context: Context,
    private var apps: List<InstalledApp>,
    private val onOpenApp: (InstalledApp) -> Unit,
    private val onClose: () -> Unit,
    private val pickTitle: String = "",
    private val showClear: Boolean = false,
    private val clearLabel: String = "清空该格",
    private val onPick: ((InstalledApp?) -> Unit)? = null,
) : EditText(context) {
    private val prefs = Prefs(context)
    private val panel = Ui.rect(48f, 84f, 1872f, 952f)
    private val closeRect = Ui.rect(1680f, 120f, 1826f, 180f)
    private val clearRect = Ui.rect(1360f, 120f, 1540f, 180f)
    private val searchRect: RectF
        get() = if (showClear) Ui.rect(820f, 120f, 1330f, 180f) else Ui.rect(1200f, 120f, 1650f, 180f)
    private val gridClip = Ui.rect(84f, 218f, 1848f, 902f)
    private val cellHits = ArrayList<Pair<RectF, InstalledApp>>()
    private val clipPath = Path()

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
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                hideKeyboard()
                true
            } else {
                false
            }
        }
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

    /** 应用安装/卸载/更新后原地刷新列表（保留当前搜索词与浏览状态）。 */
    fun updateApps(newApps: List<InstalledApp>) {
        apps = newApps
        scrollY = scrollY.coerceIn(0f, maxScroll)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.drawerOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 44f, strong = true)

        val pickMode = onPick != null
        Ui.text(canvas, Ui.fitText(pickTitle.ifEmpty { "全部应用" }, 44f, 660f, bold = true), 108f, 150f, 44f, p.text, bold = true)
        val subtitle = if (pickMode) {
            "共 ${apps.size} 个应用 · 点击选择，可输入关键字搜索"
        } else {
            "共 ${apps.size} 个应用 · 输入关键字搜索，点击图标启动"
        }
        Ui.text(canvas, subtitle, 108f, 198f, 20f, p.textDim)

        // 居中/右侧磨砂搜索栏
        Ui.pill(canvas, searchRect, p.surfaceSoft, p.stroke)
        Icons.draw(canvas, Icons.Kind.SEARCH, searchRect.left + 34f, searchRect.centerY(), 24f, p.textDim)
        val query = text.toString().trim()
        if (query.isEmpty()) {
            Ui.text(canvas, "搜索", searchRect.left + 60f, searchRect.centerY(), 22f, p.textFaint)
        } else {
            Ui.text(canvas, Ui.fitText(query, 22f, searchRect.width() - 112f), searchRect.left + 60f, searchRect.centerY(), 22f, p.text)
            val clearX = searchRect.right - 32f
            Ui.circle(canvas, clearX, searchRect.centerY(), 17f, Ui.withAlpha(p.text, 0x1F))
            Ui.line(canvas, clearX - 7f, searchRect.centerY() - 7f, clearX + 7f, searchRect.centerY() + 7f, p.textDim, 2.4f)
            Ui.line(canvas, clearX + 7f, searchRect.centerY() - 7f, clearX - 7f, searchRect.centerY() + 7f, p.textDim, 2.4f)
        }

        if (showClear) {
            Ui.pill(canvas, clearRect, p.surfaceSoft, p.stroke)
            Ui.text(canvas, Ui.fitText(clearLabel, 21f, clearRect.width() - 20f, bold = true), clearRect.centerX(), clearRect.centerY(), 21f, p.textDim, bold = true, align = Ui.Align.CENTER)
        }
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)

        cellHits.clear()
        val shown = apps.filter {
            query.isEmpty() || it.label.contains(query, ignoreCase = true) || it.pkg.contains(query, ignoreCase = true)
        }
        val cols = 6
        val gapX = 18f
        val gapY = 14f
        val cellW = 276f
        val cellH = 220f
        val startX = 87f
        val startY = 226f
        val viewportBottom = gridClip.bottom
        val rows = ceil(shown.size / cols.toFloat()).toInt()
        val contentH = if (rows == 0) 0f else rows * cellH + (rows - 1) * gapY
        val viewportH = viewportBottom - startY + 14f
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll

        canvas.save()
        canvas.clipRect(gridClip.left, gridClip.top, gridClip.right, gridClip.bottom)
        for ((index, app) in shown.withIndex()) {
            val left = startX + (index % cols) * (cellW + gapX)
            val top = startY + (index / cols) * (cellH + gapY) - scrollY
            if (top + cellH < gridClip.top || top > viewportBottom) continue
            val cell = Ui.rect(left, top, left + cellW, top + cellH)

            // iOS 风格：无卡片底，图标占主视觉（squircle 圆角 + 柔和底座）
            val iconSize = 124f
            val tile = Ui.rect(cell.centerX() - iconSize / 2f, top + 14f, cell.centerX() + iconSize / 2f, top + 14f + iconSize)
            Ui.fillRound(canvas, Ui.rect(tile.left - 4f, tile.top - 4f, tile.right + 4f, tile.bottom + 4f), 32f, Ui.withAlpha(p.text, 0x0E))
            drawIcon(canvas, app, tile, index)

            Ui.text(canvas, Ui.fitText(app.label, 24f, cellW - 16f, bold = true), cell.centerX(), top + 172f, 24f, p.text, bold = true, align = Ui.Align.CENTER)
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
            Ui.fillRound(canvas, Ui.rect(1856f, thumbTop, 1862f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }

        val footer = when {
            shown.isEmpty() -> "没有匹配的应用"
            maxScroll > 0f -> "共 ${shown.size} 个匹配应用 · 上下滑动查看更多"
            pickMode -> "点击应用即可选择"
            else -> "点击应用图标即可启动"
        }
        Ui.text(canvas, footer, panel.centerX(), 922f, 19f, p.textDim, align = Ui.Align.CENTER)
    }

    private fun drawIcon(canvas: Canvas, app: InstalledApp, tile: RectF, index: Int) {
        val drawable = app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon
        if (drawable != null) {
            // squircle 圆角裁切（iOS 图标观感）
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(tile, 30f, 30f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            drawable.bounds = Rect(tile.left.toInt(), tile.top.toInt(), tile.right.toInt(), tile.bottom.toInt())
            drawable.draw(canvas)
            canvas.restore()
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
                    requestFocusFromTouch()
                    post { if (hasFocus()) showKeyboard() }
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
                if (searchRect.contains(event.x, event.y)) {
                    if (text.isNotEmpty() && event.x >= searchRect.right - 56f &&
                        abs(event.y - searchRect.centerY()) <= 26f
                    ) {
                        setText("")
                        scrollY = 0f
                        invalidate()
                        return true
                    }
                    return super.onTouchEvent(event)
                }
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
