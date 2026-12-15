package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import java.util.Locale
import kotlin.math.abs

/** 空调浮层：主/副驾温度环、风量、A/C / AUTO / 内循环 / SYNC / 除霜、座椅加热通风（均作用于本地模拟状态）。 */
class ClimatePage(
    context: Context,
    private val state: DeskState,
    private val onChanged: () -> Unit,
    private val onClose: () -> Unit,
) : View(context) {
    private val prefs = Prefs(context)
    private val panel = Ui.rect(120f, 88f, 1800f, 948f)
    private val powerRect = Ui.rect(1368f, 122f, 1536f, 180f)
    private val closeRect = Ui.rect(1602f, 122f, 1744f, 180f)

    private val dialY = 452f
    private val dialR = 136f
    private val driverCx = 430f
    private val passengerCx = 1490f

    private val driverMinusRect = square(driverCx - 206f, dialY, 46f)
    private val driverPlusRect = square(driverCx + 206f, dialY, 46f)
    private val passengerMinusRect = square(passengerCx - 206f, dialY, 46f)
    private val passengerPlusRect = square(passengerCx + 206f, dialY, 46f)

    private val driverHeatRect = Ui.rect(driverCx - 160f, 636f, driverCx + 160f, 696f)
    private val driverVentRect = Ui.rect(driverCx - 160f, 712f, driverCx + 160f, 772f)
    private val passengerHeatRect = Ui.rect(passengerCx - 160f, 636f, passengerCx + 160f, 696f)

    private val chipLabels = listOf("A/C", "AUTO", "内循环", "SYNC", "前除霜", "后除霜")
    private val blowingLabels = listOf("吹脸", "吹脚", "脸+脚", "吹窗", "脸+窗", "脚+窗", "全吹")
    private val maxFanRect = Ui.rect(1180f, 262f, 1320f, 314f)
    private fun blowingRect(index: Int): RectF {
        val width = 96f
        val gap = 10f
        val total = 7 * width + 6 * gap
        val left = panel.centerX() - total / 2f + index * (width + gap)
        return Ui.rect(left, 804f, left + width, 854f)
    }
    private val fanStartX = 792f
    private val fanBarW = 36f
    private val fanGap = 14f
    private val fanBottom = 540f

    private var downX = 0f
    private var downY = 0f

    private fun square(cx: Float, cy: Float, half: Float): RectF = Ui.rect(cx - half, cy - half, cx + half, cy + half)

    private fun chipRects(): List<RectF> {
        val out = ArrayList<RectF>(6)
        for (row in 0 until 3) for (col in 0 until 2) {
            val left = 760f + col * 208f
            val top = 576f + row * 74f
            out.add(Ui.rect(left, top, left + 192f, top + 60f))
        }
        return out
    }

    private fun fanBarRect(index: Int): RectF {
        val left = fanStartX + index * (fanBarW + fanGap)
        val height = 30f + index * 17f
        return Ui.rect(left, fanBottom - height, left + fanBarW, fanBottom)
    }

    private fun fanHitRect(index: Int): RectF {
        val bar = fanBarRect(index)
        return Ui.rect(bar.left - 6f, fanBottom - 150f, bar.right + 6f, fanBottom + 10f)
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.climateOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        val cl = state.climate
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 36f, strong = true)

        // 标题
        Ui.text(canvas, "空调", 176f, 152f, 46f, p.text, bold = true)
        Ui.text(canvas, if (cl.power) "运行中" else "已关闭", 292f, 156f, 24f, if (cl.power) p.accent else p.textDim, bold = true)

        Ui.pill(canvas, powerRect, if (cl.power) p.accentSoft else p.surfaceSoft, if (cl.power) null else p.stroke)
        Ui.text(canvas, if (cl.power) "关闭空调" else "开启空调", powerRect.centerX(), powerRect.centerY(), 22f, if (cl.power) p.accent else p.text, bold = true, align = Ui.Align.CENTER)

        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "完成", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)

        Ui.line(canvas, 176f, 208f, 1744f, 208f, p.stroke, 1.5f)

        drawDial(canvas, cl, "主驾", cl.driverTemp, driverCx, p.accent)
        drawDial(canvas, cl, "副驾", cl.passengerTemp, passengerCx, p.accent)

        // 座椅加热 / 通风
        drawSeatPill(canvas, cl, driverHeatRect, "主驾加热", cl.driverHeat)
        drawSeatPill(canvas, cl, driverVentRect, "主驾通风", cl.driverVent)
        drawSeatPill(canvas, cl, passengerHeatRect, "副驾加热", cl.passengerHeat)
        Ui.text(canvas, "加热与通风互斥 · 档位 0–3 循环", passengerCx, 736f, 19f, p.textDim, align = Ui.Align.CENTER)

        // 中间列：风量
        val fanLabelW = Ui.textWidth("风量", 26f, bold = true)
        Ui.text(canvas, "风量", fanStartX, 290f, 26f, p.text, bold = true)
        Ui.text(canvas, "${cl.fan} 档", fanStartX + fanLabelW + 14f, 290f, 26f, if (cl.power) p.accent else p.textDim, bold = true)
        for (i in 0 until ClimateState.FAN_MAX) {
            val bar = fanBarRect(i)
            val active = cl.power && i < cl.fan
            Ui.fillRound(canvas, bar, 9f, if (active) p.accent else p.surfaceSoft)
        }
        val maxOn = cl.power && cl.fan >= ClimateState.FAN_MAX
        Ui.pill(canvas, maxFanRect, if (maxOn) p.accentSoft else p.surfaceSoft, if (maxOn) p.accent else p.stroke)
        Ui.text(canvas, "最大风量", maxFanRect.centerX(), maxFanRect.centerY(), 19f, if (maxOn) p.accentLight else if (cl.power) p.text else p.textDim, bold = maxOn, align = Ui.Align.CENTER)

        // 中间列：功能胶囊
        val chipRects = chipRects()
        val chipStates = listOf(cl.ac, cl.auto, cl.recirc, cl.sync, cl.defrostFront, cl.defrostRear)
        for (i in chipRects.indices) {
            val rect = chipRects[i]
            val on = chipStates[i] && cl.power
            Ui.pill(canvas, rect, if (on) p.accentSoft else p.surfaceSoft, if (on) p.accent else p.stroke)
            Ui.text(
                canvas,
                "${chipLabels[i]} ${if (chipStates[i]) "开" else "关"}",
                rect.centerX(),
                rect.centerY(),
                22f,
                when {
                    !cl.power -> p.textDim
                    on -> p.accentLight
                    else -> p.text
                },
                bold = on,
                align = Ui.Align.CENTER,
            )
        }

        for (i in 0 until 7) {
            val rect = blowingRect(i)
            val mask = i + 1
            val selected = cl.power && cl.blowingMask == mask
            Ui.pill(canvas, rect, if (selected) p.accent else p.surfaceSoft, if (selected) null else p.stroke)
            Ui.text(
                canvas,
                blowingLabels[i],
                rect.centerX(),
                rect.centerY(),
                17f,
                if (selected) p.accentInk else if (cl.power) p.text else p.textDim,
                bold = selected,
                align = Ui.Align.CENTER,
            )
        }

        val note = state.lastVehicleWrite.ifEmpty { "空调操作会写入车控通道；未连接车辆时只改本地状态，不假装成功" }
        Ui.text(canvas, note, panel.centerX(), 898f, 19f, p.textDim, align = Ui.Align.CENTER)
    }

    private fun drawDial(c: Canvas, cl: ClimateState, label: String, temp: Float, cx: Float, tint: Int) {
        val p = Skin.pal
        val color = if (cl.power) tint else p.stroke
        Ui.ring(c, cx, dialY, dialR, p.surfaceSoft, 22f)
        val fraction = ((temp - ClimateState.TEMP_MIN) / (ClimateState.TEMP_MAX - ClimateState.TEMP_MIN)).coerceIn(0f, 1f)
        Ui.arc(c, cx, dialY, dialR, 135f, 270f * fraction, color, 22f)

        Ui.text(c, label, cx, dialY - 58f, 26f, p.textDim, align = Ui.Align.CENTER)
        Ui.text(c, String.format(Locale.US, "%.1f°", temp), cx, dialY + 2f, 62f, if (cl.power) p.text else p.textDim, bold = true, align = Ui.Align.CENTER)

        // 两侧 - / +
        drawRoundButton(c, driverMinusRect, Icons.Kind.MINUS, color, !cl.power)
        drawRoundButton(c, driverPlusRect, Icons.Kind.PLUS, color, !cl.power)
        drawRoundButton(c, passengerMinusRect, Icons.Kind.MINUS, color, !cl.power)
        drawRoundButton(c, passengerPlusRect, Icons.Kind.PLUS, color, !cl.power)
    }

    private fun drawRoundButton(c: Canvas, rect: RectF, icon: Icons.Kind, iconColor: Int, dimmed: Boolean) {
        val p = Skin.pal
        Ui.circle(c, rect.centerX(), rect.centerY(), rect.width() / 2f, p.surfaceSoft)
        Ui.ring(c, rect.centerX(), rect.centerY(), rect.width() / 2f, p.stroke, 1.5f)
        Icons.draw(c, icon, rect.centerX(), rect.centerY(), 30f, if (dimmed) Ui.withAlpha(iconColor, 120) else iconColor)
    }

    private fun drawSeatPill(c: Canvas, cl: ClimateState, rect: RectF, name: String, level: Int) {
        val p = Skin.pal
        val on = cl.power && level > 0
        Ui.pill(c, rect, if (on) p.accentSoft else p.surfaceSoft, if (on) null else p.stroke)
        val text = "$name · ${if (level == 0) "关" else "${level}档"}"
        Ui.text(
            c,
            text,
            rect.centerX(),
            rect.centerY(),
            22f,
            when {
                !cl.power -> p.textDim
                on -> p.accent
                else -> p.textDim
            },
            bold = on,
            align = Ui.Align.CENTER,
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                    handleTap(event.x, event.y)
                }
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        if (!panel.contains(x, y) || closeRect.contains(x, y)) {
            onClose()
            return
        }
        if (powerRect.contains(x, y)) {
            state.climate = state.climate.togglePower()
            onChanged()
            invalidate()
            return
        }
        if (!state.climate.power) return

        val cl = state.climate
        when {
            driverMinusRect.contains(x, y) -> state.climate = cl.adjustTemp(driver = true, delta = -ClimateState.TEMP_STEP)
            driverPlusRect.contains(x, y) -> state.climate = cl.adjustTemp(driver = true, delta = ClimateState.TEMP_STEP)
            passengerMinusRect.contains(x, y) -> state.climate = cl.adjustTemp(driver = false, delta = -ClimateState.TEMP_STEP)
            passengerPlusRect.contains(x, y) -> state.climate = cl.adjustTemp(driver = false, delta = ClimateState.TEMP_STEP)
            driverHeatRect.contains(x, y) -> state.climate = cl.cycleDriverHeat()
            driverVentRect.contains(x, y) -> state.climate = cl.cycleDriverVent()
            passengerHeatRect.contains(x, y) -> state.climate = cl.cyclePassengerHeat()
            maxFanRect.contains(x, y) -> state.climate = cl.toggleMaxFan()
            else -> {
                var handled = false
                for (i in 0 until 7) {
                    if (blowingRect(i).contains(x, y)) {
                        state.climate = cl.setBlowingMask(i + 1)
                        handled = true
                        break
                    }
                }
                if (!handled) {
                    for (i in 0 until ClimateState.FAN_MAX) {
                        if (fanHitRect(i).contains(x, y)) {
                            state.climate = cl.setFan(i + 1)
                            handled = true
                            break
                        }
                    }
                }
                if (!handled) {
                    val rects = chipRects()
                    for (i in rects.indices) {
                        if (!rects[i].contains(x, y)) continue
                        state.climate = when (i) {
                            0 -> cl.toggleAc()
                            1 -> cl.toggleAuto()
                            2 -> cl.toggleRecirc()
                            3 -> cl.toggleSync()
                            4 -> cl.toggleDefrostFront()
                            5 -> cl.toggleDefrostRear()
                            else -> cl
                        }
                        break
                    }
                }
            }
        }
        onChanged()
        invalidate()
    }
}
