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
 * 三段分组（左：分屏/返回/主页/应用/后台/360；中：迷你媒体；右：电源/主驾温度/风量/副驾温度/前除霜）
 * + 分组分隔线 + 最右侧独立收起圆钮；收起后缩为右下角小胶囊把手。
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
    /** 最右侧「收起」按钮：收起为右下角小胶囊把手 / 再次点击展开完整 Dock。 */
    var onCollapseToggle: (() -> Unit)? = null

    /** 当前是否在第二页分屏（高亮分屏胶囊）。 */
    var splitActive: Boolean = false

    /** 收起状态：只绘制右下角小胶囊把手；点击把手恢复完整 Dock。 */
    var collapsed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** 悬浮窗收起时窗口只覆盖最右切片，绘制坐标需减去该偏移；桌面内 Dock 为 0。 */
    var windowOffsetX: Float = 0f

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
        /** 悬浮窗收起时的窗口切片（覆盖设计坐标 1728..1920，含右下角把手）。 */
        const val COLLAPSED_SLICE_LEFT = 1728f
        const val COLLAPSED_SLICE_W = 192f
        private const val CY = 48f
        private val PLATE = Ui.rect(32f, 10f, 1840f, 86f)
        private val SPLIT_RECT = Ui.rect(78f, 26f, 206f, 70f)
        /** 独立收起圆钮（位于 Dock 底板右侧外，与除霜留足间距）。 */
        private const val COLLAPSE_CX = 1880f
        private const val COLLAPSE_R = 22f
        private val HANDLE_RECT = Ui.rect(1748f, 28f, 1872f, 84f)
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val ink = p.text
        val cy = CY
        canvas.save()
        if (designScale != 1f) canvas.scale(designScale, designScale)
        if (windowOffsetX != 0f) canvas.translate(-windowOffsetX, 0f)
        if (collapsed) {
            drawCollapsed(canvas)
            canvas.restore()
            return
        }
        // macOS 风格悬浮圆角底板（不再铺满整条 1920 边，左右/上下留出壁纸边缘）
        Ui.fillRound(canvas, PLATE, 38f, p.dock)
        Ui.strokeRound(canvas, PLATE, 38f, p.stroke, 1.2f)

        // 左组：分屏胶囊（最前）+ 返回 / 主页 / 应用 / 后台管理 / 360
        Ui.pill(canvas, SPLIT_RECT, if (splitActive) p.accentSoft else Ui.withAlpha(ink, 0x14), if (splitActive) p.accent else p.stroke)
        Icons.draw(canvas, Icons.Kind.SPLIT, SPLIT_RECT.left + 34f, cy, 22f, if (splitActive) p.accentLight else ink)
        Ui.text(canvas, "分屏", SPLIT_RECT.left + 86f, cy, 17f, if (splitActive) p.accentLight else ink, bold = splitActive, align = Ui.Align.CENTER)
        if (state.showDockBack) Icons.draw(canvas, Icons.Kind.BACK, 262f, cy, 28f, ink)
        Icons.draw(canvas, Icons.Kind.HOME, (if (state.showDockBack) 354f else 266f), cy, 32f, ink)
        Icons.draw(canvas, Icons.Kind.GRID, (if (state.showDockBack) 446f else 382f), cy, 30f, ink)
        Icons.draw(canvas, Icons.Kind.RECENTS, (if (state.showDockBack) 538f else 498f), cy, 32f, ink)
        val center = if (state.showDockBack) 622f else 614f
        val pill360 = Ui.rect(center - 30f, cy - 17f, center + 30f, cy + 17f)
        Ui.strokeRound(canvas, pill360, 12f, ink, 2.6f)
        Ui.text(canvas, "360", center, cy, 15f, ink, bold = true, align = Ui.Align.CENTER)

        Ui.line(canvas, 712f, 20f, 712f, 76f, p.stroke, 1.5f)

        // 中组：迷你媒体
        val m = state.media
        val t = m.track
        drawThumb(canvas, Ui.rect(762f, 25f, 808f, 71f), t.title)
        val hasTrack = m.hasTrack
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.title else "暂无播放", 18f, 152f, bold = hasTrack), 824f, 34f, 18f, if (hasTrack) ink else p.textDim, bold = hasTrack)
        Ui.text(canvas, Ui.fitText(if (hasTrack) t.artist else "未连接播放器", 13f, 152f), 824f, 58f, 13f, p.textDim)
        Ui.fillRound(canvas, Ui.rect(762f, 77f, 958f, 80f), 1.5f, Ui.withAlpha(ink, 0x24))
        val frac = if (t.durationMs > 0L) (m.positionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) else 0f
        if (frac > 0f) Ui.fillRound(canvas, Ui.rect(762f, 77f, 762f + 196f * frac, 80f), 1.5f, p.accentLight)
        val mediaInk = if (hasTrack) ink else p.textDim
        Icons.draw(canvas, Icons.Kind.PREV, 998f, cy, 19f, mediaInk)
        Icons.draw(canvas, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, 1040f, cy, 24f, mediaInk)
        Icons.draw(canvas, Icons.Kind.NEXT, 1082f, cy, 19f, mediaInk)

        Ui.line(canvas, 1162f, 20f, 1162f, 76f, p.stroke, 1.5f)

        // 右组：电源 / 主驾温度 / 风量 / 副驾温度 / 前除霜（均匀间距）
        val on = state.climate.power
        Ui.circle(canvas, 1224f, cy, 21f, if (on) p.accent else p.surfaceSoft)
        if (!on) Ui.ring(canvas, 1224f, cy, 21f, p.stroke, 1.2f)
        Icons.draw(canvas, Icons.Kind.POWER, 1224f, cy, 30f, if (on) p.accentInk else p.textDim)
        drawTempGroup(canvas, 1296f, 1360f, 1424f, state.climate.driverTemp, on, 19f, 27f, 24f)
        Icons.draw(canvas, Icons.Kind.FAN, 1508f, cy, 34f, if (on) ink else p.textDim)
        drawTempGroup(canvas, 1580f, 1644f, 1708f, state.climate.passengerTemp, on, 19f, 27f, 23f)
        val defrost = on && state.climate.defrostFront
        Icons.draw(canvas, Icons.Kind.DEFROST, 1786f, cy, 40f, if (defrost) p.warn else ink)

        // 独立收起圆钮（底板右侧外，不与车控组挤在一起）
        Ui.circle(canvas, COLLAPSE_CX + 1f, cy + 4f, COLLAPSE_R, Ui.withAlpha(0xFF000000.toInt(), if (p.dark) 0x33 else 0x1A))
        Ui.circle(canvas, COLLAPSE_CX, cy, COLLAPSE_R, p.dock)
        Ui.strokeRound(canvas, Ui.rect(COLLAPSE_CX - COLLAPSE_R, cy - COLLAPSE_R, COLLAPSE_CX + COLLAPSE_R, cy + COLLAPSE_R), COLLAPSE_R, p.stroke, 1.2f)
        Ui.strokePath(canvas, p.textDim, 2.4f) { path ->
            path.moveTo(COLLAPSE_CX - 6f, cy - 3f)
            path.lineTo(COLLAPSE_CX, cy + 3f)
            path.lineTo(COLLAPSE_CX + 6f, cy - 3f)
        }
        canvas.restore()
    }

    /** 收起后的右下角小胶囊把手（iOS/macOS 浮动 Dock 风格）：chevron-up + 展开。 */
    private fun drawCollapsed(canvas: Canvas) {
        val p = Skin.pal
        Ui.fillRound(canvas, Ui.rect(HANDLE_RECT.left + 1f, HANDLE_RECT.top + 4f, HANDLE_RECT.right + 1f, HANDLE_RECT.bottom + 4f), 28f, Ui.withAlpha(0xFF000000.toInt(), 0x33))
        Ui.fillRound(canvas, HANDLE_RECT, 28f, p.dock)
        Ui.strokeRound(canvas, HANDLE_RECT, 28f, p.stroke, 1.4f)
        val cx = HANDLE_RECT.left + 32f
        val cy = HANDLE_RECT.centerY()
        Ui.strokePath(canvas, p.accentLight, 2.8f) { path ->
            path.moveTo(cx - 8f, cy + 4f)
            path.lineTo(cx, cy - 5f)
            path.lineTo(cx + 8f, cy + 4f)
        }
        Ui.text(canvas, "展开", HANDLE_RECT.left + 52f, cy, 20f, p.text, bold = true)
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
        val x = event.x / designScale + windowOffsetX
        val y = event.y / designScale
        if (collapsed) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    if (!HANDLE_RECT.contains(x, y)) return false
                    downX = x
                    downY = y
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(x - downX) < 28f && abs(y - downY) < 28f && HANDLE_RECT.contains(x, y)) {
                        onCollapseToggle?.invoke()
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> return true
            }
            return true
        }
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
            hit(x, y, COLLAPSE_CX, CY, 26f) -> onCollapseToggle?.invoke()
            x in 70f..214f && y in 20f..76f -> onSplitToggle?.invoke()
            state.showDockBack && hit(x, y, 262f, CY, 30f) -> onBack?.invoke()
            hit(x, y, if (state.showDockBack) 354f else 266f, CY, 30f) -> onHome?.invoke()
            hit(x, y, if (state.showDockBack) 446f else 382f, CY, 30f) -> onDrawer?.invoke()
            hit(x, y, if (state.showDockBack) 538f else 498f, CY, 30f) -> onRecents?.invoke()
            hit(x, y, if (state.showDockBack) 622f else 614f, CY, 32f) -> on360?.invoke()
            x in 756f..974f && y in 12f..84f -> onMediaTap?.invoke()
            hit(x, y, 998f, CY, 22f) -> onPrev?.invoke()
            hit(x, y, 1040f, CY, 24f) -> onPlayPause?.invoke()
            hit(x, y, 1082f, CY, 22f) -> onNext?.invoke()
            hit(x, y, 1224f, CY, 31f) -> onPower?.invoke()
            hit(x, y, 1296f, CY, 24f) -> onTemp?.invoke(true, -ClimateState.TEMP_STEP)
            hit(x, y, 1424f, CY, 24f) -> onTemp?.invoke(true, ClimateState.TEMP_STEP)
            hit(x, y, 1360f, CY, 34f) -> onClimate?.invoke()
            hit(x, y, 1508f, CY, 31f) -> onClimate?.invoke()
            hit(x, y, 1580f, CY, 24f) -> onTemp?.invoke(false, -ClimateState.TEMP_STEP)
            hit(x, y, 1708f, CY, 24f) -> onTemp?.invoke(false, ClimateState.TEMP_STEP)
            hit(x, y, 1644f, CY, 32f) -> onClimate?.invoke()
            hit(x, y, 1786f, CY, 28f) -> onDefrost?.invoke()
        }
    }
}
