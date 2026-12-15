package com.e03.launcher.ui.shell

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Ui

/** 顶部页面指示胶囊（3 页）：激活页为青色长条，其余为小圆点；可点击切页。 */
class PageDotsView(context: Context) : View(context) {
    var count: Int = 3
    var index: Int = 0
        set(value) {
            field = value
            invalidate()
        }
    var onSelect: ((Int) -> Unit)? = null

    private val hits = ArrayList<RectF>()

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        hits.clear()
        val cw = 134f
        val ch = 36f
        val left = (width - cw) / 2f
        val top = (height - ch) / 2f
        val cy = top + ch / 2f
        Ui.pill(canvas, Ui.rect(left, top, left + cw, top + ch), p.surface, p.stroke)

        val activeW = 40f
        val dot = 9f
        val gap = 12f
        var total = 0f
        for (i in 0 until count) total += (if (i == index) activeW else dot) + (if (i < count - 1) gap else 0f)
        var x = left + (cw - total) / 2f
        for (i in 0 until count) {
            if (i == index) {
                Ui.fillRound(canvas, Ui.rect(x, cy - 5f, x + activeW, cy + 5f), 5f, p.accentLight)
                hits.add(Ui.rect(x - 2f, cy - 18f, x + activeW + 2f, cy + 18f))
                x += activeW + gap
            } else {
                Ui.circle(canvas, x + dot / 2f, cy, dot / 2f, Ui.withAlpha(p.text, 0x40))
                hits.add(Ui.rect(x - 6f, cy - 18f, x + dot + 6f, cy + 18f))
                x += dot + gap
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_UP -> {
                for (i in hits.indices) {
                    if (hits[i].contains(event.x, event.y)) {
                        onSelect?.invoke(i)
                        break
                    }
                }
            }
        }
        return true
    }
}
