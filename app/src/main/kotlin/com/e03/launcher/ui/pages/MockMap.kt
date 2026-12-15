package com.e03.launcher.ui.pages

import android.graphics.Canvas
import android.graphics.RectF
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Ui

/** 两页共用的模拟地图（非真实地图数据）：路网 + 路线 + 车辆 / 终点标记；[route] 控制是否画路线。 */
object MockMap {
    fun draw(c: Canvas, r: RectF, showLabels: Boolean = true, route: Boolean = true) {
        val p = Skin.pal

        fun x(f: Float) = r.left + r.width() * f
        fun y(f: Float) = r.top + r.height() * f
        val roadW = (r.height() * 0.05f).coerceIn(7f, 16f)

        // 绿地
        Ui.fillRound(c, Ui.rect(x(0.66f), y(0.66f), x(0.82f), y(0.82f)), 14f, Ui.withAlpha(p.ok, 24))
        Ui.fillRound(c, Ui.rect(x(0.02f), y(0.06f), x(0.12f), y(0.22f)), 14f, Ui.withAlpha(p.ok, 24))

        // 水域（右下角）
        Ui.strokePath(c, Ui.withAlpha(0xFF3E9BFF.toInt(), 46), roadW * 2.4f) { path ->
            path.moveTo(x(0.58f), y(1.05f))
            path.quadTo(x(0.74f), y(0.90f), x(1.04f), y(0.80f))
        }

        // 路网
        val road = Ui.withAlpha(p.textDim, 42)
        Ui.line(c, x(0f), y(0.62f), x(1f), y(0.62f), road, roadW)
        Ui.line(c, x(0f), y(0.28f), x(1f), y(0.28f), road, roadW * 0.75f)
        Ui.line(c, x(0f), y(0.86f), x(1f), y(0.86f), road, roadW * 0.6f)
        Ui.line(c, x(0.16f), y(0f), x(0.16f), y(1f), road, roadW * 0.6f)
        Ui.line(c, x(0.38f), y(0f), x(0.38f), y(1f), road, roadW * 0.75f)
        Ui.line(c, x(0.60f), y(0f), x(0.60f), y(1f), road, roadW)
        Ui.line(c, x(0.84f), y(0f), x(0.84f), y(1f), road, roadW * 0.6f)

        if (showLabels) {
            Ui.text(c, "滨江大道", x(0.19f), y(0.555f) - 4f, 19f, Ui.withAlpha(p.textDim, 210))
            Ui.text(c, "科技园路", x(0.615f), y(0.40f), 18f, Ui.withAlpha(p.textDim, 190))
        }

        if (!route) return

        // 路线：沿滨江大道向东，在科技园路右转（向南）到终点
        Ui.strokePath(c, Ui.withAlpha(p.accent, 70), 20f) { path ->
            path.moveTo(x(0.12f), y(0.62f))
            path.lineTo(x(0.60f), y(0.62f))
            path.lineTo(x(0.60f), y(0.90f))
        }
        Ui.strokePath(c, p.accent, 10f) { path ->
            path.moveTo(x(0.12f), y(0.62f))
            path.lineTo(x(0.60f), y(0.62f))
            path.lineTo(x(0.60f), y(0.90f))
        }

        // 起点
        Ui.circle(c, x(0.12f), y(0.62f), 9f, p.surface)
        Ui.ring(c, x(0.12f), y(0.62f), 9f, p.accent, 4f)

        // 当前车辆位置（距路口约 300 米）
        val cx = x(0.44f)
        val cy = y(0.62f)
        Ui.circle(c, cx, cy, 17f, p.accentInk)
        Ui.ring(c, cx, cy, 17f, p.accent, 5f)
        Ui.fillPath(c, p.accent) { path ->
            path.moveTo(cx + 8f, cy)
            path.lineTo(cx - 5f, cy - 6f)
            path.lineTo(cx - 5f, cy + 6f)
            path.close()
        }

        // 终点
        val dx = x(0.60f)
        val dy = y(0.90f)
        Ui.circle(c, dx, dy, 15f, p.accent)
        Ui.circle(c, dx, dy, 6f, p.accentInk)
        if (showLabels) {
            Ui.text(c, "公司 · 科技园", dx + 24f, dy - 4f, 20f, p.text)
        }
    }
}
