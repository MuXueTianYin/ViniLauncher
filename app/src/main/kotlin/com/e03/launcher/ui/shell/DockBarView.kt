package com.e03.launcher.ui.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.util.Locale
import kotlin.math.abs

/**
 * 底部通栏 Dock（1920×108 设计坐标，置于内容层 y=972，对照图一）：
 * 返回 / 主页 / 应用 / 后台管理 / 360 · 迷你媒体 · 电源 · 主驾温度 / 风量 / 副驾温度 / 前除霜 / 两个快捷位。
 */
class DockBarView(context: Context, private val state: DeskState) : View(context) {
    var onBack: (() -> Unit)? = null
    var onHome: (() -> Unit)? = null
    var onDrawer: (() -> Unit)? = null
    var onRecents: (() -> Unit)? = null
    var on360: (() -> Unit)? = null
    var onMediaTap: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null
    var onPlayPause: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onPower: (() -> Unit)? = null
    var onTemp: ((Boolean, Float) -> Unit)? = null
    var onClimate: (() -> Unit)? = null
    var onDefrost: (() -> Unit)? = null
    var onQuickSlot: ((Int) -> Unit)? = null

    /** 两个快捷槽的应用（null = 空槽，画「+」）。 */
    var quickApps: List<InstalledApp?> = emptyList()

    private val quickIcons = HashMap<String, Bitmap>()
    private val quickPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)

    private var downX = 0f
    private var downY = 0f

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val ink = p.text
        val cy = 52f
        canvas.drawRect(0f, 0f, 1920f, 108f, bgPaint(p.dock))
        Ui.line(canvas, 0f, 1f, 1920f, 1f, p.stroke, 1.2f)

        // 左：返回 / 主页 / 应用 / 后台管理 / 360
        Icons.draw(canvas, Icons.Kind.BACK, 64f, cy, 32f, ink)
        Icons.draw(canvas, Icons.Kind.HOME, 164f, cy, 36f, ink)
        Icons.draw(canvas, Icons.Kind.GRID, 264f, cy, 34f, ink)
        Icons.draw(canvas, Icons.Kind.RECENTS, 364f, cy, 36f, ink)
        val pill360 = Ui.rect(447f, cy - 19f, 505f, cy + 19f)
        Ui.strokeRound(canvas, pill360, 13f, ink, 3f)
        Ui.text(canvas, "360", 476f, cy, 17f, ink, bold = true, align = Ui.Align.CENTER)

        Ui.line(canvas, 540f, 22f, 540f, 86f, p.stroke, 1.5f)

        // 迷你媒体
        val m = state.media
        val t = m.track
        drawThumb(canvas, Ui.rect(556f, 28f, 604f, 76f), t.title)
        val hasTrack = m.hasTrack
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.title else "暂无播放", 20f, 124f, bold = hasTrack), 618f, 38f, 20f, if (hasTrack) ink else p.textDim, bold = hasTrack)
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.artist else "未连接播放器", 15f, 124f), 618f, 64f, 15f, p.textDim)
        Ui.fillRound(canvas, Ui.rect(556f, 85f, 752f, 88f), 1.5f, Ui.withAlpha(ink, 0x24))
        val frac = if (t.durationMs > 0L) (m.positionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) else 0f
        if (frac > 0f) Ui.fillRound(canvas, Ui.rect(556f, 85f, 556f + 196f * frac, 88f), 1.5f, p.accentLight)
        val mediaInk = if (hasTrack) ink else p.textDim
        Icons.draw(canvas, Icons.Kind.PREV, 772f, cy, 22f, mediaInk)
        Icons.draw(canvas, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, 814f, cy, 28f, mediaInk)
        Icons.draw(canvas, Icons.Kind.NEXT, 856f, cy, 22f, mediaInk)

        Ui.line(canvas, 882f, 22f, 882f, 86f, p.stroke, 1.5f)

        // 电源
        val on = state.climate.power
        Icons.draw(canvas, Icons.Kind.POWER, 963f, cy, 42f, if (on) ink else p.textDim)

        // 主驾温度
        drawTempGroup(canvas, 1015f, 1076f, 1136f, state.climate.driverTemp, on)
        // 风量（进空调详情）
        Icons.draw(canvas, Icons.Kind.FAN, 1300f, cy, 40f, if (on) ink else p.textDim)
        // 副驾温度
        drawTempGroup(canvas, 1358f, 1418f, 1479f, state.climate.passengerTemp, on)
        // 前除霜
        val defrost = on && state.climate.defrostFront
        Icons.draw(canvas, Icons.Kind.DEFROST, 1640f, cy, 46f, if (defrost) p.warn else ink)
        // 快捷位（已配置显示真实应用图标，空槽画「+」）
        drawQuickSlot(canvas, 1745f, quickApps.getOrNull(0))
        drawQuickSlot(canvas, 1850f, quickApps.getOrNull(1))
    }

    private fun drawQuickSlot(c: Canvas, cx: Float, app: InstalledApp?) {
        if (app == null) {
            Icons.draw(c, Icons.Kind.PLUS, cx, 52f, 30f, Skin.pal.text)
            return
        }
        val bmp = quickIconFor(app)
        if (bmp == null) {
            Ui.text(c, app.label.take(1), cx, 52f, 22f, Skin.pal.text, bold = true, align = Ui.Align.CENTER)
            return
        }
        val r = android.graphics.RectF(cx - 22f, 30f, cx + 22f, 74f)
        c.drawBitmap(bmp, null, r, quickPaint)
    }

    private fun quickIconFor(app: InstalledApp): Bitmap? {
        quickIcons[app.pkg]?.let { return it }
        val d: android.graphics.drawable.Drawable = app.icon ?: return null
        val bmp = runCatching {
            val out = Bitmap.createBitmap(88, 88, Bitmap.Config.ARGB_8888)
            val c = Canvas(out)
            d.setBounds(0, 0, 88, 88)
            d.draw(c)
            out
        }.getOrNull() ?: return null
        quickIcons[app.pkg] = bmp
        return bmp
    }

    private val bgFill = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.FILL
    }

    private fun bgPaint(color: Int) = bgFill.apply { this.color = color }

    private fun drawThumb(c: Canvas, r: android.graphics.RectF, title: String) {
        c.save()
        val clip = Path().apply { addRoundRect(r, 10f, 10f, Path.Direction.CW) }
        c.clipPath(clip)
        val artwork = state.media.artwork as? Bitmap
        if (artwork != null) {
            c.drawBitmap(artwork, null, r, null)
        } else {
            Ui.fillGradientRound(c, r, 0f, 0xFFE9B37C.toInt(), 0xFFB9637F.toInt())
            Ui.text(c, title.take(1), r.centerX(), r.centerY(), 22f, 0xF2FFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        }
        c.restore()
    }

    private fun drawTempGroup(c: Canvas, minusCx: Float, valueCx: Float, plusCx: Float, temp: Float, on: Boolean) {
        val p = Skin.pal
        val color = if (on) p.text else p.textDim
        Icons.draw(c, Icons.Kind.MINUS, minusCx, 52f, 22f, color)
        val value = String.format(Locale.US, "%.1f", temp)
        val vw = Ui.textWidth(value, 31f, bold = true)
        Ui.text(c, value, valueCx, 52f, 31f, color, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, "°", valueCx + vw / 2f + 2f, 42f, 16f, color, bold = true)
        Icons.draw(c, Icons.Kind.PLUS, plusCx, 52f, 28f, color)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 30f && abs(event.y - downY) < 30f) handleTap(event.x, event.y)
                return true
            }
        }
        return true
    }

    private fun hit(x: Float, y: Float, cx: Float, cy: Float, r: Float): Boolean {
        val dx = x - cx
        val dy = y - cy
        return dx * dx + dy * dy <= r * r
    }

    private fun handleTap(x: Float, y: Float) {
        when {
            hit(x, y, 64f, 52f, 34f) -> onBack?.invoke()
            hit(x, y, 164f, 52f, 34f) -> onHome?.invoke()
            hit(x, y, 264f, 52f, 34f) -> onDrawer?.invoke()
            hit(x, y, 364f, 52f, 34f) -> onRecents?.invoke()
            hit(x, y, 476f, 52f, 36f) -> on360?.invoke()
            x in 544f..762f && y in 14f..98f -> onMediaTap?.invoke()
            hit(x, y, 772f, 52f, 24f) -> onPrev?.invoke()
            hit(x, y, 814f, 52f, 26f) -> onPlayPause?.invoke()
            hit(x, y, 856f, 52f, 24f) -> onNext?.invoke()
            hit(x, y, 963f, 52f, 34f) -> onPower?.invoke()
            hit(x, y, 1015f, 52f, 26f) -> onTemp?.invoke(true, -ClimateState.TEMP_STEP)
            hit(x, y, 1136f, 52f, 26f) -> onTemp?.invoke(true, ClimateState.TEMP_STEP)
            hit(x, y, 1076f, 52f, 38f) -> onClimate?.invoke()
            hit(x, y, 1300f, 52f, 34f) -> onClimate?.invoke()
            hit(x, y, 1358f, 52f, 26f) -> onTemp?.invoke(false, -ClimateState.TEMP_STEP)
            hit(x, y, 1479f, 52f, 26f) -> onTemp?.invoke(false, ClimateState.TEMP_STEP)
            hit(x, y, 1418f, 52f, 36f) -> onClimate?.invoke()
            hit(x, y, 1640f, 52f, 34f) -> onDefrost?.invoke()
            hit(x, y, 1745f, 52f, 32f) -> onQuickSlot?.invoke(0)
            hit(x, y, 1850f, 52f, 32f) -> onQuickSlot?.invoke(1)
        }
    }
}
