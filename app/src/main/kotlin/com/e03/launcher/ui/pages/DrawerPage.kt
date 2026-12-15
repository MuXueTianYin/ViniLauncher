package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.graphics.RectF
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

/** 真实应用抽屉：搜索 / 宫格 / 点击启动；查询不到应用时由 LauncherView 提供模拟兜底。 */
class DrawerPage(
    context: Context,
    private val apps: List<InstalledApp>,
    private val onOpenApp: (InstalledApp) -> Unit,
    private val onClose: () -> Unit,
) : EditText(context) {
    private val panel = Ui.rect(48f, 96f, 1872f, 940f)
    private val closeRect = Ui.rect(1682f, 126f, 1794f, 180f)
    private val searchRect = Ui.rect(1000f, 126f, 1650f, 180f)
    private val cellHits = ArrayList<Pair<RectF, InstalledApp>>()

    private var downX = 0f
    private var downY = 0f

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
            override fun afterTextChanged(s: Editable?) = invalidate()
        })
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 36f, strong = true)

        Ui.text(canvas, "全部应用", 100f, 156f, 42f, p.text, bold = true)
        Ui.text(canvas, "已安装应用 · ${apps.size} 个 · 输入关键字搜索，点击启动", 100f, 200f, 20f, p.textDim)

        Ui.pill(canvas, searchRect, p.surfaceSoft, p.stroke)
        val query = text.toString().trim()
        if (query.isEmpty()) {
            Ui.text(canvas, "搜索应用名称或包名", searchRect.left + 20f, searchRect.centerY(), 20f, p.textFaint)
        } else {
            Ui.text(canvas, Ui.fitText(query, 20f, searchRect.width() - 40f), searchRect.left + 20f, searchRect.centerY(), 20f, p.text)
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
        for ((index, app) in shown.withIndex()) {
            if (index >= cols * 2) break
            val left = startX + (index % cols) * (cellW + gapX)
            val top = startY + (index / cols) * (cellH + gapY)
            val cell = Ui.rect(left, top, left + cellW, top + cellH)
            Ui.fillRound(canvas, cell, 26f, p.surfaceSoft)
            Ui.strokeRound(canvas, cell, 26f, p.stroke, 1.2f)

            val tile = Ui.rect(cell.centerX() - 42f, top + 50f, cell.centerX() + 42f, top + 134f)
            drawIcon(canvas, app, tile, index)

            Ui.text(canvas, Ui.fitText(app.label, 23f, cellW - 28f, bold = true), cell.centerX(), top + 188f, 23f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(canvas, Ui.fitText(app.pkg, 17f, cellW - 28f), cell.centerX(), top + 224f, 17f, p.textDim, align = Ui.Align.CENTER)
            cellHits.add(cell to app)
        }

        val footer = if (shown.size > cols * 2) "共 ${shown.size} 个匹配应用，输入关键字缩小范围" else "点击应用图标即可启动"
        Ui.text(canvas, footer, panel.centerX(), 902f, 18f, p.textDim, align = Ui.Align.CENTER)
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
                if (searchRect.contains(event.x, event.y)) {
                    requestFocus()
                    showKeyboard()
                    return super.onTouchEvent(event)
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (searchRect.contains(event.x, event.y)) return super.onTouchEvent(event)
                hideKeyboard()
                clearFocus()
                if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                    val x = event.x
                    val y = event.y
                    if (!panel.contains(x, y) || closeRect.contains(x, y)) {
                        onClose()
                    } else {
                        for ((rect, app) in cellHits) {
                            if (rect.contains(x, y)) {
                                onOpenApp(app)
                                break
                            }
                        }
                    }
                }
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
