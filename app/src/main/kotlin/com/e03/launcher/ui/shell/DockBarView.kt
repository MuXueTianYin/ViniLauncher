package com.e03.launcher.ui.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.util.Locale
import kotlin.math.abs

/**
 * 底部通栏 Dock（1920×96 设计坐标，置于内容层 y=984）：
 * 参考 macOS Dock 的居中分组 + 圆润悬浮底板 + 分组分隔线重排：
 * 分屏胶囊（最前）/ 返回 / 主页 / 应用 / 后台管理 / 360 · 迷你媒体 · 电源 / 主驾温度 / 风量 / 副驾温度 / 前除霜。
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
    var onSplitToggle: (() -> Unit)? = null

    /** 当前是否在第二页分屏（高亮分屏胶囊）。 */
    var splitActive: Boolean = false

    /** 悬浮窗常驻 Dock 使用：按屏幕宽度等比缩放 1920×96 设计坐标（桌面内 Dock 保持 1f）。 */
    var designScale: Float = 1f
        set(value) {
            field = value.coerceAtLeast(0.1f)
            invalidate()
        }

    private var downX = 0f
    private var downY = 0f

    companion object {
        /** Dock 高度（设计像素），与 LauncherView 里的 addChild(dock, 0, 984, …) 对应。 */
        const val HEIGHT = 96f
        private const val CY = 48f
        private val PLATE = Ui.rect(32f, 10f, 1888f, 86f)
        private val SPLIT_RECT = Ui.rect(78f, 26f, 206f, 70f)
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val ink = p.text
        val cy = CY
        val scaled = designScale != 1f
        if (scaled) {
            canvas.save()
            canvas.scale(designScale, designScale)
        }
        // macOS 风格悬浮圆角底板（不再铺满整条 1920 边，左右/上下留出壁纸边缘）
        Ui.fillRound(canvas, PLATE, 38f, p.dock)
        Ui.strokeRound(canvas, PLATE, 38f, p.stroke, 1.2f)

        // 左：分屏胶囊（最前）+ 返回 / 主页 / 应用 / 后台管理 / 360
        Ui.pill(canvas, SPLIT_RECT, if (splitActive) p.accentSoft else Ui.withAlpha(ink, 0x14), if (splitActive) p.accent else p.stroke)
        Icons.draw(canvas, Icons.Kind.SPLIT, SPLIT_RECT.left + 34f, cy, 22f, if (splitActive) p.accentLight else ink)
        Ui.text(canvas, "分屏", SPLIT_RECT.left + 86f, cy, 17f, if (splitActive) p.accentLight else ink, bold = splitActive, align = Ui.Align.CENTER)
        Icons.draw(canvas, Icons.Kind.BACK, 262f, cy, 28f, ink)
        Icons.draw(canvas, Icons.Kind.HOME, 354f, cy, 32f, ink)
        Icons.draw(canvas, Icons.Kind.GRID, 446f, cy, 30f, ink)
        Icons.draw(canvas, Icons.Kind.RECENTS, 538f, cy, 32f, ink)
        val pill360 = Ui.rect(592f, cy - 17f, 652f, cy + 17f)
        Ui.strokeRound(canvas, pill360, 12f, ink, 2.6f)
        Ui.text(canvas, "360", 622f, cy, 15f, ink, bold = true, align = Ui.Align.CENTER)

        Ui.line(canvas, 704f, 20f, 704f, 76f, p.stroke, 1.5f)

        // 迷你媒体
        val m = state.media
        val t = m.track
        drawThumb(canvas, Ui.rect(750f, 25f, 796f, 71f), t.title)
        val hasTrack = m.hasTrack
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.title else "暂无播放", 18f, 152f, bold = hasTrack), 812f, 34f, 18f, if (hasTrack) ink else p.textDim, bold = hasTrack)
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.artist else "未连接播放器", 13f, 152f), 812f, 58f, 13f, p.textDim)
        Ui.fillRound(canvas, Ui.rect(750f, 77f, 946f, 80f), 1.5f, Ui.withAlpha(ink, 0x24))
        val frac = if (t.durationMs > 0L) (m.positionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) else 0f
        if (frac > 0f) Ui.fillRound(canvas, Ui.rect(750f, 77f, 750f + 196f * frac, 80f), 1.5f, p.accentLight)
        val mediaInk = if (hasTrack) ink else p.textDim
        Icons.draw(canvas, Icons.Kind.PREV, 986f, cy, 19f, mediaInk)
        Icons.draw(canvas, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, 1028f, cy, 24f, mediaInk)
        Icons.draw(canvas, Icons.Kind.NEXT, 1070f, cy, 19f, mediaInk)

        Ui.line(canvas, 1156f, 20f, 1156f, 76f, p.stroke, 1.5f)

        // 电源
        val on = state.climate.power
        Icons.draw(canvas, Icons.Kind.POWER, 1252f, cy, 36f, if (on) ink else p.textDim)
        // 主驾温度
        drawTempGroup(canvas, 1316f, 1380f, 1444f, state.climate.driverTemp, on, 19f, 27f, 24f)
        // 风量（进空调详情）
        Icons.draw(canvas, Icons.Kind.FAN, 1526f, cy, 34f, if (on) ink else p.textDim)
        // 副驾温度
        drawTempGroup(canvas, 1586f, 1650f, 1714f, state.climate.passengerTemp, on, 19f, 27f, 23f)
        // 前除霜
        val defrost = on && state.climate.defrostFront
        Icons.draw(canvas, Icons.Kind.DEFROST, 1808f, cy, 40f, if (defrost) p.warn else ink)
        if (scaled) canvas.restore()
    }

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
        val x = event.x / designScale
        val y = event.y / designScale
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(x - downX) < 26f && abs(y - downY) < 26f) handleTap(x, y)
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
            x in 70f..214f && y in 20f..76f -> onSplitToggle?.invoke()
            hit(x, y, 262f, CY, 30f) -> onBack?.invoke()
            hit(x, y, 354f, CY, 30f) -> onHome?.invoke()
            hit(x, y, 446f, CY, 30f) -> onDrawer?.invoke()
            hit(x, y, 538f, CY, 30f) -> onRecents?.invoke()
            hit(x, y, 622f, CY, 32f) -> on360?.invoke()
            x in 744f..962f && y in 12f..84f -> onMediaTap?.invoke()
            hit(x, y, 986f, CY, 22f) -> onPrev?.invoke()
            hit(x, y, 1028f, CY, 24f) -> onPlayPause?.invoke()
            hit(x, y, 1070f, CY, 22f) -> onNext?.invoke()
            hit(x, y, 1252f, CY, 31f) -> onPower?.invoke()
            hit(x, y, 1316f, CY, 24f) -> onTemp?.invoke(true, -ClimateState.TEMP_STEP)
            hit(x, y, 1444f, CY, 24f) -> onTemp?.invoke(true, ClimateState.TEMP_STEP)
            hit(x, y, 1380f, CY, 34f) -> onClimate?.invoke()
            hit(x, y, 1526f, CY, 31f) -> onClimate?.invoke()
            hit(x, y, 1586f, CY, 24f) -> onTemp?.invoke(false, -ClimateState.TEMP_STEP)
            hit(x, y, 1714f, CY, 24f) -> onTemp?.invoke(false, ClimateState.TEMP_STEP)
            hit(x, y, 1650f, CY, 32f) -> onClimate?.invoke()
            hit(x, y, 1808f, CY, 31f) -> onDefrost?.invoke()
        }
    }
}
