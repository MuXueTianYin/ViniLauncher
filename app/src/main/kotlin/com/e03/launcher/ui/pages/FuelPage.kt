package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Refuel
import com.e03.launcher.core.Skin
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.ui.Ui

class FuelPage(context: Context, private val prefs: Prefs, private val state: DeskState, private val status: VehicleStatusPage, val close: () -> Unit) : View(context) {
    private val liveTank = VehicleBridge.tankLiters
    private val values = arrayOf(liveTank ?: prefs.tankLiters, status.price, status.remaining)
    private var tankEdited = false
    private var field = if (values[1].isEmpty()) 1 else if (status.remaining.isNotBlank() || state.vehicle.fuelPct == null) 2 else 1
    private var replace = true
    private var percent = status.percent
    private var manual = status.remaining.isNotBlank()
    private val keys = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", ".", "0", "退格")
    private val buttons = mutableListOf<Pair<RectF, () -> Unit>>()
    private var down: Pair<RectF, () -> Unit>? = null

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        buttons.clear()
        canvas.drawColor(p.scrim)
        Ui.card(canvas, Ui.rect(340f, 160f, 1580f, 920f), 44f, strong = true)
        Ui.text(canvas, "加油估算", 400f, 238f, 42f, p.text, bold = true)
        Ui.text(canvas, when {
            liveTank != null -> "油箱容量来自车辆 · 可调整油价和剩余油量"
            prefs.hasSavedTank -> "已沿用保存的油箱容量 · 手填余量仅本次有效"
            else -> "50 L 为参考容量 · 请按车型核对"
        }, 400f, 288f, 20f, p.textDim)
        fun button(x: Float, y: Float, w: Float, h: Float, label: String, active: Boolean = false, action: () -> Unit) {
            val r = Ui.rect(x, y, x + w, y + h)
            Ui.fillRound(canvas, r, 22f, if (active) p.accent else p.surfaceSoft)
            Ui.text(canvas, label, r.centerX(), r.centerY(), 26f, if (active) p.accentInk else p.text, bold = true, align = Ui.Align.CENTER)
            buttons.add(r to action)
        }
        button(1380f, 200f, 140f, 72f, "关闭", action = close)
        val live = state.vehicle.fuelPct
        val auto = !manual && live != null
        val labels = listOf("油箱容量", "当前油价", if (auto) "车辆剩余" else "手填剩余")
        val units = listOf("L", "元/L", if (auto || percent) "%" else "L")
        for (i in values.indices) {
            val y = 316f + i * 108f
            val r = Ui.rect(400f, y, 1000f, y + 90f)
            val selected = field == i && !(i == 2 && auto)
            Ui.fillRound(canvas, r, 24f, if (selected) p.accentSoft else p.surfaceSoft)
            Ui.text(canvas, labels[i], 430f, r.centerY(), 26f, p.text)
            val value = if (i == 2 && auto) live.toString() else values[i].ifEmpty { "请输入" }
            Ui.text(canvas, value, 876f, r.centerY(), 32f, if (selected) p.accent else p.text, bold = true, align = Ui.Align.RIGHT)
            Ui.text(canvas, units[i], 898f, r.centerY(), 23f, p.textDim)
            if (i != 0 || liveTank == null) buttons.add(r to {
                field = i
                replace = true
                if (i == 2) {
                    if (auto) {
                        values[2] = live.toString()
                        percent = true
                    }
                    manual = true
                }
            })
        }
        fun unitMode(usePct: Boolean) {
            if (percent != usePct) values[2] = ""
            manual = true
            percent = usePct
            field = 2
            replace = true
        }
        button(400f, 642f, 180f, 64f, "升", !auto && !percent) { unitMode(false) }
        button(592f, 642f, 180f, 64f, "百分比", !auto && percent) { unitMode(true) }
        if (live != null) button(784f, 642f, 216f, 64f, "车辆读数", auto) { manual = false; field = 1; replace = true }
        val step = if (field == 1) 0.1 else 1.0
        for (dir in listOf(-1, 1)) {
            val label = (if (dir < 0) "− " else "＋ ") + if (field == 1) "0.10" else "1"
            button(if (dir < 0) 1058f else 1220f, 200f, 144f, 72f, label) {
                val n = values[field].toDoubleOrNull() ?: return@button
                val max = if (field == 2) {
                    if (percent) 100.0 else values[0].toDoubleOrNull() ?: return@button
                } else 999.99
                val next = n + dir * step
                if (next !in 0.0..max || (field != 2 && next < 0.01)) return@button
                if (field == 0) tankEdited = true
                values[field] = "%.2f".format(java.util.Locale.US, next).removeSuffix(".00")
                replace = true
            }
        }
        val remaining = if (auto) live.toString() else values[2]
        val result = Refuel.estimate(values[0], values[1], remaining, auto || percent)
        val valid = Refuel.estimate(values[0], values[1], "0", false) != null
        val hint = when {
            !valid -> "请填写油箱容量和油价，数值需大于零"
            remaining.isBlank() -> "请填写当前剩余油量"
            result == null -> if (percent) "请输入 0 到 100 之间的百分比" else "剩余升数不能超过油箱容量"
            else -> "预计加满 · 以实际加注为准"
        }
        Ui.text(canvas, hint, 400f, 766f, 24f, p.textDim)
        val summary = if (result == null) "— L     ¥ —" else "${result.liters} L     ¥ ${result.cost}"
        Ui.text(canvas, summary, 400f, 838f, if (Ui.textWidth(summary, 46f, true) > 600f) 32f else 46f, p.accent, bold = true)
        keys.forEachIndexed { index, key ->
            button(1060f + index % 3 * 158f, 316f + index / 3 * 108f, 144f, 90f, key) {
                if (field == 2) manual = true
                if (field == 0) tankEdited = true
                val old = values[field]
                val s = if (replace) "" else old
                values[field] = when {
                    key == "退格" -> old.dropLast(1)
                    key == "." && '.' !in s -> s.ifEmpty { "0" } + "."
                    key == "." || s.substringAfter('.', "").length >= 2 || ('.' !in s && s.length >= 3) -> s
                    else -> (if (s == "0") "" else s) + key
                }
                replace = false
            }
        }
        button(1060f, 772f, 460f, 94f, "保存并返回车况", valid && (remaining.isBlank() || result != null)) {
            if (!valid || (remaining.isNotBlank() && result == null)) {
                field = when {
                    (values[0].toDoubleOrNull() ?: 0.0) <= 0 -> 0
                    !valid -> 1
                    else -> 2
                }
                replace = true
            } else {
                prefs.saveFuel(values[0].takeIf { tankEdited }, values[1])
                status.remaining = if (auto) "" else remaining
                status.percent = percent
                close()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> down = buttons.firstOrNull { it.first.contains(event.x, event.y) }
            MotionEvent.ACTION_CANCEL -> down = null
            MotionEvent.ACTION_UP -> {
                down?.takeIf { it.first.contains(event.x, event.y) }?.second?.invoke()
                down = null
                invalidate()
            }
        }
        return true
    }
}
