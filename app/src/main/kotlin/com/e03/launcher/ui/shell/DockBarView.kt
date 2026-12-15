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
 * 底部通栏 Dock（1920×96 设计坐标，置于内容层 y=984，对照图一缩放后比例）：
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

    companion object {
        /** Dock 高度（设计像素），与 LauncherView 里的 addChild(dock, 0, 984, …) 对应。 */
        const val HEIGHT = 96f
        private const val CY = 48f
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val ink = p.text
        val cy = CY
        canvas.drawRect(0f, 0f, 1920f, HEIGHT, bgPaint(p.dock))
        Ui.line(canvas, 0f, 1f, 1920f, 1f, p.stroke, 1.2f)

        // 左：返回 / 主页 / 应用 / 后台管理 / 360
        Icons.draw(canvas, Icons.Kind.BACK, 64f, cy, 28f, ink)
        Icons.draw(canvas, Icons.Kind.HOME, 164f, cy, 32f, ink)
        Icons.draw(canvas, Icons.Kind.GRID, 264f, cy, 30f, ink)
        Icons.draw(canvas, Icons.Kind.RECENTS, 364f, cy, 32f, ink)
        val pill360 = Ui.rect(447f, cy - 17f, 505f, cy + 17f)
        Ui.strokeRound(canvas, pill360, 12f, ink, 2.6f)
        Ui.text(canvas, "360", 476f, cy, 15f, ink, bold = true, align = Ui.Align.CENTER)

        Ui.line(canvas, 540f, 18f, 540f, 78f, p.stroke, 1.5f)

        // 迷你媒体
        val m = state.media
        val t = m.track
        drawThumb(canvas, Ui.rect(556f, 25f, 602f, 71f), t.title)
        val hasTrack = m.hasTrack
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.title else "暂无播放", 18f, 128f, bold = hasTrack), 616f, 34f, 18f, if (hasTrack) ink else p.textDim, bold = hasTrack)
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.artist else "未连接播放器", 13f, 128f), 616f, 58f, 13f, p.textDim)
        Ui.fillRound(canvas, Ui.rect(556f, 77f, 752f, 80f), 1.5f, Ui.withAlpha(ink, 0x24))
        val frac = if (t.durationMs > 0L) (m.positionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) else 0f
        if (frac > 0f) Ui.fillRound(canvas, Ui.rect(556f, 77f, 556f + 196f * frac, 80f), 1.5f, p.accentLight)
        val mediaInk = if (hasTrack) ink else p.textDim
        Icons.draw(canvas, Icons.Kind.PREV, 772f, cy, 19f, mediaInk)
        Icons.draw(canvas, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, 814f, cy, 24f, mediaInk)
        Icons.draw(canvas, Icons.Kind.NEXT, 856f, cy, 19f, mediaInk)

        Ui.line(canvas, 882f, 18f, 882f, 78f, p.stroke, 1.5f)

        // 电源
        val on = state.climate.power
        Icons.draw(canvas, Icons.Kind.POWER, 963f, cy, 36f, if (on) ink else p.textDim)

        // 主驾温度
        drawTempGroup(canvas, 1015f, 1076f, 1136f, state.climate.driverTemp, on, 19f, 27f, 24f)
        // 风量（进空调详情）
        Icons.draw(canvas, Icons.Kind.FAN, 1300f, cy, 34f, if (on) ink else p.textDim)
        // 副驾温度
        drawTempGroup(canvas, 1358f, 1418f, 1479f, state.climate.passengerTemp, on, 19f, 27f, 23f)
        // 前除霜
        val defrost = on && state.climate.defrostFront
        Icons.draw(canvas, Icons.Kind.DEFROST, 1640f, cy, 40f, if (defrost) p.warn else ink)
        // 快捷位（已配置显示真实应用图标，空槽画「+」）
        drawQuickSlot(canvas, 1745f, quickApps.getOrNull(0))
        drawQuickSlot(canvas, 1850f, quickApps.getOrNull(1))
    }

    private fun drawQuickSlot(c: Canvas, cx: Float, app: InstalledApp?) {
        if (app == null) {
            Icons.draw(c, Icons.Kind.PLUS, cx, CY, 26f, Skin.pal.text)
            return
        }
        val bmp = quickIconFor(app)
        if (bmp == null) {
            Ui.text(c, app.label.take(1), cx, CY, 20f, Skin.pal.text, bold = true, align = Ui.Align.CENTER)
            return
        }
        val r = android.graphics.RectF(cx - 19f, 29f, cx + 19f, 67f)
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
        val clip = Path().apply { addRoundRect(r, 9f, 9f, Path.Direction.CW) }
        c.clipPath(clip)
        val artwork = state.media.artwork as? Bitmap
        if (artwork != null) {
            c.drawBitmap(artwork, null, r, null)
        } else {
            Ui.fillGradientRound(c, r, 0f, 0xFFE9B37C.toInt(), 0xFFB9637F.toInt())
            Ui.text(c, title.take(1), r.centerX(), r.centerY(), 20f, 0xF2FFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        }
        c.restore()
    }

    private fun drawTempGroup(
        c: Canvas,
        minusCx: Float,
        valueCx: Float,
        plusCx: Float,
        temp: Float,
        on: Boolean,
        minusSize: Float,
        valueSize: Float,
        plusSize: Float,
    ) {
        val p = Skin.pal
        val color = if (on) p.text else p.textDim
        Icons.draw(c, Icons.Kind.MINUS, minusCx, CY, minusSize, color)
        val value = String.format(Locale.US, "%.1f", temp)
        val vw = Ui.textWidth(value, valueSize, bold = true)
        Ui.text(c, value, valueCx, CY, valueSize, color, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, "°", valueCx + vw / 2f + 2f, CY - 6f, 14f, color, bold = true)
        Icons.draw(c, Icons.Kind.PLUS, plusCx, CY, plusSize, color)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 26f && abs(event.y - downY) < 26f) handleTap(event.x, event.y)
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
            hit(x, y, 64f, CY, 30f) -> onBack?.invoke()
            hit(x, y, 164f, CY, 30f) -> onHome?.invoke()
            hit(x, y, 264f, CY, 30f) -> onDrawer?.invoke()
            hit(x, y, 364f, CY, 30f) -> onRecents?.invoke()
            hit(x, y, 476f, CY, 32f) -> on360?.invoke()
            x in 544f..762f && y in 12f..84f -> onMediaTap?.invoke()
            hit(x, y, 772f, CY, 22f) -> onPrev?.invoke()
            hit(x, y, 814f, CY, 24f) -> onPlayPause?.invoke()
            hit(x, y, 856f, CY, 22f) -> onNext?.invoke()
            hit(x, y, 963f, CY, 31f) -> onPower?.invoke()
            hit(x, y, 1015f, CY, 24f) -> onTemp?.invoke(true, -ClimateState.TEMP_STEP)
            hit(x, y, 1136f, CY, 24f) -> onTemp?.invoke(true, ClimateState.TEMP_STEP)
            hit(x, y, 1076f, CY, 34f) -> onClimate?.invoke()
            hit(x, y, 1300f, CY, 31f) -> onClimate?.invoke()
            hit(x, y, 1358f, CY, 24f) -> onTemp?.invoke(false, -ClimateState.TEMP_STEP)
            hit(x, y, 1479f, CY, 24f) -> onTemp?.invoke(false, ClimateState.TEMP_STEP)
            hit(x, y, 1418f, CY, 32f) -> onClimate?.invoke()
            hit(x, y, 1640f, CY, 31f) -> onDefrost?.invoke()
            hit(x, y, 1745f, CY, 30f) -> onQuickSlot?.invoke(0)
            hit(x, y, 1850f, CY, 30f) -> onQuickSlot?.invoke(1)
        }
    }
}
