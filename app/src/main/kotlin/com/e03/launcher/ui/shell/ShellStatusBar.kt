package com.e03.launcher.ui.shell

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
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
 * 顶部状态栏（1920×48 设计坐标）：左齿轮（设置）+ 驾驶模式胶囊；
 * 导航中在中部显示下一机动瞥视；右定位城市 / 天气 / WiFi / 油量电量 / 时间。
 * 页面指示胶囊由 PageDotsView 居中叠放。
 */
class ShellStatusBar(context: Context, private val state: DeskState) : View(context) {
    var onSettings: (() -> Unit)? = null
    var onMode: (() -> Unit)? = null
    /** 点击下一机动瞥视 → 进入分屏导航页。 */
    var onNavGlance: (() -> Unit)? = null

    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())
    private val gearHit = Ui.rect(20f, 0f, 92f, Design.STATUS_BAR_H)
    private val modeRect = Ui.rect(86f, 8f, 260f, 40f)
    private val modeHit = Ui.rect(80f, 2f, 266f, 46f)
    private val navGlanceHit = RectF()

    private var downX = 0f
    private var downY = 0f

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val cy = Design.STATUS_BAR_H / 2f
        val navigating = state.navActive && state.nav.glanceText.isNotBlank()

        // 齿轮按钮（玻璃圆底）
        Ui.circle(canvas, 56f, cy, 18f, p.surface)
        Ui.ring(canvas, 56f, cy, 18f, p.stroke, 1.2f)
        Icons.draw(canvas, Icons.Kind.GEAR, 56f, cy, 22f, p.text)

        // 驾驶模式胶囊：导航中缩短为模式名，把空间让给下一机动
        if (navigating) {
            val short = Ui.rect(86f, 8f, 178f, 40f)
            Ui.pill(canvas, short, p.surface, p.stroke)
            Ui.circle(canvas, 104f, cy, 7f, Ui.withAlpha(p.accentLight, 42))
            Ui.circle(canvas, 104f, cy, 3.5f, p.accentLight)
            Ui.text(canvas, state.driveModeLabel, 118f, cy, 15f, p.text)
        } else {
            Ui.pill(canvas, modeRect, p.surface, p.stroke)
            Ui.circle(canvas, 104f, cy, 7f, Ui.withAlpha(p.accentLight, 42))
            Ui.circle(canvas, 104f, cy, 3.5f, p.accentLight)
            Ui.text(canvas, "驾驶模式 · ${state.driveModeLabel}", 118f, cy, 16f, p.text)
        }

        // 下一机动瞥视（导航中）：驾驶模式右侧 → 页面胶囊左侧
        navGlanceHit.setEmpty()
        if (navigating) {
            val raw = state.nav.glanceText
            val label = Ui.fitText(raw, 17f, 520f, bold = true)
            val tw = Ui.textWidth(label, 17f, bold = true)
            val left = 196f
            val right = (left + tw + 36f).coerceAtMost(860f)
            navGlanceHit.set(left, 4f, right, Design.STATUS_BAR_H - 4f)
            Ui.pill(canvas, navGlanceHit, Ui.withAlpha(p.accent, if (p.dark) 0x38 else 0x28), p.stroke)
            Icons.draw(canvas, Icons.Kind.NAV, left + 16f, cy, 18f, p.accentLight)
            Ui.text(canvas, label, left + 30f, cy, 17f, p.text, bold = true)
        }

        // 右侧信息（右对齐）；导航中省略城市，给瞥视留视觉重心
        var x = 1872f
        val time = timeFormat.format(Date())
        val tw = Ui.text(canvas, time, x, cy, 20f, p.text, bold = true, align = Ui.Align.RIGHT)
        x -= tw + 16f

        val pct = state.vehicle.fuelPct?.let { "$it%" } ?: "—"
        val pw = Ui.text(canvas, pct, x, cy, 17f, p.text, align = Ui.Align.RIGHT)
        x -= pw + 7f
        Icons.draw(canvas, Icons.Kind.BATTERY, x - 11f, cy, 22f, p.text)
        x -= 22f + 14f

        Icons.draw(canvas, Icons.Kind.WIFI, x - 10f, cy, 20f, p.text)
        x -= 20f + 14f

        val temp = "${state.weather.tempC}°"
        val tempW = Ui.text(canvas, temp, x, cy, 18f, p.text, align = Ui.Align.RIGHT)
        x -= tempW + 5f
        Icons.draw(canvas, Icons.Kind.SUN, x - 9f, cy, 18f, p.text)
        x -= 18f + 14f

        if (!navigating) {
            val city = state.weather.city
            val soft = Ui.withAlpha(p.text, if (p.dark) 0xBC else 0xB8)
            val cw = Ui.text(canvas, city, x, cy, 17f, soft, align = Ui.Align.RIGHT)
            x -= cw + 5f
            Icons.draw(canvas, Icons.Kind.PIN, x - 8f, cy, 18f, p.accentLight)
        }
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
                        !navGlanceHit.isEmpty && navGlanceHit.contains(event.x, event.y) -> onNavGlance?.invoke()
                        modeHit.contains(event.x, event.y) -> onMode?.invoke()
                    }
                }
                return true
            }
        }
        return true
    }
}
