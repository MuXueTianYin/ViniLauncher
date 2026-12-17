package com.e03.launcher.ui.shell

import android.content.Context
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Design
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 顶部状态栏（1920×64 设计坐标，对照图一）：左齿轮（设置）+ 驾驶模式胶囊；
 * 右定位城市 / 天气 / WiFi / 油量电量 / 时间。页面指示胶囊由 PageDotsView 居中叠放。
 */
class ShellStatusBar(context: Context, private val state: DeskState) : View(context) {
    var onSettings: (() -> Unit)? = null
    var onMode: (() -> Unit)? = null

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val gearHit = Ui.rect(20f, 4f, 90f, 60f)
    private val modeRect = Ui.rect(86f, 12f, 276f, 52f)

    private var downX = 0f
    private var downY = 0f

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val cy = Design.STATUS_BAR_H / 2f

        // 齿轮按钮（玻璃圆底）
        Ui.circle(canvas, 56f, cy, 21f, p.surface)
        Ui.ring(canvas, 56f, cy, 21f, p.stroke, 1.2f)
        Icons.draw(canvas, Icons.Kind.GEAR, 56f, cy, 26f, p.text)

        // 驾驶模式胶囊
        Ui.pill(canvas, modeRect, p.surface, p.stroke)
        Ui.circle(canvas, 110f, cy, 9f, Ui.withAlpha(p.accentLight, 42))
        Ui.circle(canvas, 110f, cy, 5f, p.accentLight)
        Ui.text(canvas, "驾驶模式 · 待命", 126f, cy, 19f, p.text)

        // 右侧信息（右对齐）
        var x = 1872f
        val time = timeFormat.format(Date())
        val tw = Ui.text(canvas, time, x, cy, 23f, p.text, bold = true, align = Ui.Align.RIGHT)
        x -= tw + 20f

        val pct = state.vehicle.fuelPct?.let { "$it%" } ?: "—"
        val pw = Ui.text(canvas, pct, x, cy, 19f, p.text, align = Ui.Align.RIGHT)
        x -= pw + 9f
        Icons.draw(canvas, Icons.Kind.BATTERY, x - 13f, cy, 26f, p.text)
        x -= 27f + 18f

        Icons.draw(canvas, Icons.Kind.WIFI, x - 12f, cy, 23f, p.text)
        x -= 25f + 18f

        val temp = "${state.weather.tempC}°"
        val tempW = Ui.text(canvas, temp, x, cy, 20f, p.text, align = Ui.Align.RIGHT)
        x -= tempW + 7f
        Icons.draw(canvas, Icons.Kind.SUN, x - 10f, cy, 20f, p.text)
        x -= 21f + 18f

        val city = state.weather.city
        val soft = Ui.withAlpha(p.text, if (p.dark) 0xBC else 0xB8)
        val cw = Ui.text(canvas, city, x, cy, 19f, soft, align = Ui.Align.RIGHT)
        x -= cw + 6f
        Icons.draw(canvas, Icons.Kind.PIN, x - 9f, cy, 20f, p.accentLight)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 20f && abs(event.y - downY) < 20f) {
                    when {
                        gearHit.contains(event.x, event.y) -> onSettings?.invoke()
                        modeRect.contains(event.x, event.y) -> onMode?.invoke()
                    }
                }
                return true
            }
        }
        return true
    }
}
