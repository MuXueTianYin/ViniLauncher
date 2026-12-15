package com.e03.launcher.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.RectF
import com.e03.launcher.core.AppItem

/** 快捷应用 / 抽屉共用图标：前 4 个模拟应用用程序化图形，其余用彩色圆角块 + 首字。 */
object AppIcons {
    fun draw(c: Canvas, r: RectF, app: AppItem, index: Int) {
        val s = r.width()
        val radius = s * 0.26f
        when (index) {
            0 -> { // Lawnchair：蓝绿渐变 + 黄日 + 白色交叉
                Ui.fillGradientRound(c, r, radius, 0xFF2F7BEA.toInt(), 0xFF21B573.toInt(), vertical = false)
                Ui.circle(c, r.left + s * 0.74f, r.top + s * 0.26f, s * 0.15f, 0xFFFFD54A.toInt())
                Ui.line(c, r.left + s * 0.25f, r.top + s * 0.68f, r.left + s * 0.57f, r.top + s * 0.36f, Color.WHITE, s * 0.09f)
                Ui.line(c, r.left + s * 0.3f, r.top + s * 0.34f, r.left + s * 0.56f, r.top + s * 0.66f, Color.WHITE, s * 0.09f)
            }
            1 -> { // 相机
                Ui.fillRound(c, r, radius, 0xFF2E7BF6.toInt())
                val cx = r.centerX()
                val cy = r.centerY()
                Ui.fillRound(c, Ui.rect(cx - s * 0.3f, cy - s * 0.13f, cx + s * 0.3f, cy + s * 0.24f), s * 0.08f, Color.WHITE)
                Ui.fillRound(c, Ui.rect(cx - s * 0.12f, cy - s * 0.22f, cx + s * 0.12f, cy - s * 0.09f), s * 0.04f, Color.WHITE)
                Ui.circle(c, cx, cy + s * 0.055f, s * 0.135f, 0xFF2E7BF6.toInt())
                Ui.circle(c, cx, cy + s * 0.055f, s * 0.055f, Color.WHITE)
            }
            2 -> { // 浏览器
                Ui.fillRound(c, r, radius, 0xFFF3F6F9.toInt())
                val cx = r.centerX()
                val cy = r.centerY()
                Ui.ring(c, cx, cy, s * 0.27f, 0xFF2F80ED.toInt(), s * 0.1f)
                Ui.circle(c, cx, cy, s * 0.11f, 0xFF4FA3FF.toInt())
            }
            3 -> { // 图库
                Ui.fillGradientRound(c, r, radius, 0xFF7B5CFF.toInt(), 0xFFA78BFA.toInt())
                c.save()
                val clip = Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) }
                c.clipPath(clip)
                Ui.fillPath(c, Color.WHITE) { p ->
                    p.moveTo(r.left + s * 0.14f, r.bottom - s * 0.18f)
                    p.lineTo(r.left + s * 0.42f, r.top + s * 0.5f)
                    p.lineTo(r.left + s * 0.58f, r.top + s * 0.72f)
                    p.lineTo(r.left + s * 0.74f, r.top + s * 0.56f)
                    p.lineTo(r.right - s * 0.1f, r.bottom - s * 0.18f)
                    p.close()
                }
                Ui.circle(c, r.left + s * 0.72f, r.top + s * 0.27f, s * 0.085f, 0xE6FFFFFF.toInt())
                c.restore()
            }
            else -> {
                Ui.fillRound(c, r, radius, app.color)
                Ui.text(c, app.name.take(1), r.centerX(), r.centerY(), s * 0.44f, Color.WHITE, bold = true, align = Ui.Align.CENTER)
            }
        }
    }
}
