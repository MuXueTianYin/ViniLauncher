package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.CarTop
import com.e03.launcher.ui.Ui
import java.util.Locale

/** 第三页：360° 全景影像（模拟四路画面）+ 车辆状态（俯视车模、四轮胎压、行程统计）。 */
class PanoPage(context: Context, private val state: DeskState) : View(context) {
    private val camCard = Ui.rect(48f, 104f, 1240f, 948f)
    private val carCard = Ui.rect(1264f, 104f, 1872f, 948f)

    private val gridRect = Ui.rect(88f, 196f, 1200f, 920f)
    private val cellGap = 16f
    private val cellW = (gridRect.width() - cellGap) / 2f
    private val cellH = (gridRect.height() - cellGap) / 2f

    override fun onDraw(canvas: Canvas) {
        drawCameras(canvas)
        drawVehicle(canvas)
    }

    // ---------------------------------------------------------------- 左：360 全景

    private fun drawCameras(c: Canvas) {
        val p = Skin.pal
        Ui.card(c, camCard, strong = true)
        Ui.text(c, "360° 全景影像", 88f, 150f, 32f, p.text, bold = true)
        val titleW = Ui.textWidth("360° 全景影像", 32f, bold = true)
        val badge = Ui.rect(88f + titleW + 18f, 131f, 88f + titleW + 18f + 104f, 169f)
        Ui.pill(c, badge, p.accentSoft, null)
        Ui.text(c, "模拟画面", badge.centerX(), badge.centerY(), 17f, p.accentLight, bold = true, align = Ui.Align.CENTER)

        val labels = arrayOf("前视", "后视", "左视", "右视")
        for (i in 0 until 4) {
            val left = gridRect.left + (i % 2) * (cellW + cellGap)
            val top = gridRect.top + (i / 2) * (cellH + cellGap)
            val r = Ui.rect(left, top, left + cellW, top + cellH)
            drawFeed(c, r, i)
            // 右下角画面标签右对齐，避开四路交汇处的中央车模圆
            if (i == 3) Ui.text(c, labels[i], r.right - 22f, r.top + 28f, 18f, p.text, bold = true, align = Ui.Align.RIGHT)
            else Ui.text(c, labels[i], r.left + 22f, r.top + 28f, 18f, p.text, bold = true)
        }

        // 中央俯视车模衔接四路画面
        val cx = gridRect.centerX()
        val cy = gridRect.centerY()
        Ui.circle(c, cx, cy, 58f, p.surfaceStrong)
        Ui.ring(c, cx, cy, 58f, p.stroke, 1.5f)
        CarTop.draw(c, cx, cy, 50f, 112f, horizontal = false)
    }

    private fun drawFeed(c: Canvas, r: RectF, index: Int) {
        val p = Skin.pal
        val road = if (p.dark) 0xFF0D141D.toInt() else 0xFF5F768A.toInt()
        val lane = Ui.withAlpha(p.text, 0x88)
        c.save()
        val clip = Path().apply { addRoundRect(r, 20f, 20f, Path.Direction.CW) }
        c.clipPath(clip)

        // 背景（天空 / 地面）
        Ui.fillGradientRound(c, r, 0f, if (p.dark) 0xFF243545.toInt() else 0xFFA3B7C7.toInt(), if (p.dark) 0xFF101922.toInt() else 0xFF6D8599.toInt())

        if (index == 0 || index == 1) {
            // 纵向视角：车道透视
            val horizon = r.top + r.height() * 0.36f
            val cx = r.centerX()
            Ui.fillRound(c, Ui.rect(r.left, horizon - 4f, r.right, r.bottom), 0f, if (p.dark) 0x55000000 else 0x22000000)
            Ui.fillPath(c, road) { path ->
                path.moveTo(r.left + r.width() * 0.1f, r.bottom)
                path.lineTo(cx - r.width() * 0.14f, horizon)
                path.lineTo(cx + r.width() * 0.14f, horizon)
                path.lineTo(r.right - r.width() * 0.1f, r.bottom)
                path.close()
            }
            // 车道边线
            Ui.line(c, cx - r.width() * 0.09f, horizon, r.left + r.width() * 0.27f, r.bottom, lane, 3f)
            Ui.line(c, cx + r.width() * 0.09f, horizon, r.right - r.width() * 0.27f, r.bottom, lane, 3f)
            // 中央虚线
            for (k in 0 until 4) {
                val y0 = horizon + (r.bottom - horizon) * (0.12f + k * 0.22f)
                val y1 = y0 + (r.bottom - horizon) * 0.1f
                Ui.line(c, cx, y0, cx, y1, lane, 4f)
            }
            // 倒车辅助线（青色，随距离外扩）
            Ui.strokePath(c, p.accentLight, 4f) { path ->
                path.moveTo(cx - r.width() * 0.08f, r.bottom)
                path.quadTo(cx - r.width() * 0.16f, r.bottom - r.height() * 0.24f, cx - r.width() * 0.1f, horizon + r.height() * 0.16f)
                path.moveTo(cx + r.width() * 0.08f, r.bottom)
                path.quadTo(cx + r.width() * 0.16f, r.bottom - r.height() * 0.24f, cx + r.width() * 0.1f, horizon + r.height() * 0.16f)
            }
        } else {
            // 横向视角：侧向道路
            val horizon = r.top + r.height() * 0.3f
            val roadTop = r.top + r.height() * 0.44f
            Ui.fillRound(c, Ui.rect(r.left, horizon, r.right, roadTop), 0f, if (p.dark) 0x44000000 else 0x1A000000)
            Ui.fillRound(c, Ui.rect(r.left, roadTop, r.right, r.bottom), 0f, road)
            Ui.line(c, r.left, roadTop, r.right, roadTop, lane, 3f)
            Ui.line(c, r.left, r.bottom - r.height() * 0.1f, r.right, r.bottom - r.height() * 0.1f, lane, 3f)
            for (k in 0 until 5) {
                val x0 = r.left + r.width() * (0.08f + k * 0.2f)
                Ui.line(c, x0, roadTop + (r.bottom - roadTop) * 0.46f, x0 + r.width() * 0.1f, roadTop + (r.bottom - roadTop) * 0.46f, lane, 4f)
            }
            val dir = if (index == 2) -1f else 1f
            val ex = r.centerX() + dir * r.width() * 0.22f
            Ui.strokePath(c, p.accentLight, 4f) { path ->
                path.moveTo(r.centerX() - dir * r.width() * 0.12f, r.bottom)
                path.quadTo(ex, r.bottom - r.height() * 0.18f, r.centerX() + dir * r.width() * 0.3f, roadTop + r.height() * 0.12f)
            }
        }
        Ui.fillGradientRound(c, r, 0f, 0x33000000, 0x00000000)
        c.restore()
        Ui.strokeRound(c, r, 20f, p.stroke, 1.2f)
    }

    // ---------------------------------------------------------------- 右：车辆状态

    private fun drawVehicle(c: Canvas) {
        val p = Skin.pal
        val v = state.vehicle
        Ui.card(c, carCard, strong = true)
        Ui.text(c, "车辆状态", carCard.left + 36f, 150f, 30f, p.text, bold = true)
        Ui.text(c, "本地模拟数据", carCard.right - 36f, 152f, 18f, p.textDim, align = Ui.Align.RIGHT)

        val left = carCard.left + 36f
        val right = carCard.right - 36f
        tireBadge(c, "左前", v.tiresKpa.getOrElse(0) { 0 }, left, 350f, false)
        tireBadge(c, "右前", v.tiresKpa.getOrElse(1) { 0 }, right, 350f, true)
        tireBadge(c, "左后", v.tiresKpa.getOrElse(2) { 0 }, left, 544f, false)
        tireBadge(c, "右后", v.tiresKpa.getOrElse(3) { 0 }, right, 544f, true)
        CarTop.draw(c, carCard.centerX(), 446f, 50f, 140f, horizontal = false)

        Ui.line(c, left, 634f, right, 634f, p.stroke, 1.2f)

        val col2 = left + 180f
        val col3 = left + 360f
        stat(c, left, 684f, "${v.rangeKm} km", "续航里程")
        stat(c, col2, 684f, "${v.fuelPct}%", "燃料剩余")
        stat(c, col3, 684f, "${v.odoKm} km", "总里程")
        stat(c, left, 772f, String.format(Locale.US, "%.1f km", v.tripKm), "今日里程")
        stat(c, col2, 772f, "${v.tripMin} 分钟", "驾驶时长")
        stat(c, col3, 772f, String.format(Locale.US, "%.1f kWh", v.avgEnergy), "平均电耗")

        val fuel = String.format(Locale.US, "燃料剩余 · %.1f L · %d%%", v.fuelL, v.fuelPct)
        Ui.text(c, fuel, carCard.centerX(), 894f, 18f, p.textDim, align = Ui.Align.CENTER)
    }

    private fun tireBadge(c: Canvas, label: String, kpa: Int, x: Float, y: Float, alignRight: Boolean) {
        val p = Skin.pal
        val align = if (alignRight) Ui.Align.RIGHT else Ui.Align.LEFT
        Ui.text(c, label, x, y - 28f, 17f, p.textDim, align = align)
        val value = "$kpa"
        val unit = "kPa"
        val vw = Ui.textWidth(value, 28f, bold = true)
        val uw = Ui.textWidth(unit, 14f)
        if (!alignRight) {
            Ui.text(c, value, x, y, 28f, p.text, bold = true)
            Ui.text(c, unit, x + vw + 4f, y + 6f, 14f, p.textDim)
        } else {
            Ui.text(c, unit, x, y + 6f, 14f, p.textDim, align = Ui.Align.RIGHT)
            Ui.text(c, value, x - uw - 4f, y, 28f, p.text, bold = true, align = Ui.Align.RIGHT)
        }
    }

    private fun stat(c: Canvas, x: Float, y: Float, value: String, label: String) {
        val p = Skin.pal
        Ui.text(c, value, x, y, 26f, p.text, bold = true)
        Ui.text(c, label, x, y + 28f, 16f, p.textDim)
    }
}
