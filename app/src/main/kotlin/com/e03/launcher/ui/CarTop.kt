package com.e03.launcher.ui

import android.graphics.Canvas
import com.e03.launcher.core.Skin

/** 俯视车模（默认车头朝右；horizontal=false 时车头朝上），用于胎压卡与全景页。 */
object CarTop {
    fun draw(c: Canvas, cx: Float, cy: Float, w: Float, h: Float, horizontal: Boolean = true) {
        if (horizontal) {
            drawInternal(c, cx, cy, w, h)
        } else {
            c.save()
            c.rotate(-90f, cx, cy)
            drawInternal(c, cx, cy, h, w)
            c.restore()
        }
    }

    private fun drawInternal(c: Canvas, cx: Float, cy: Float, w: Float, h: Float) {
        val p = Skin.pal
        val body = p.carBody
        val dark = 0xFF151C26.toInt()
        val glass = 0xFF273242.toInt()

        // 车底阴影
        Ui.fillRound(c, Ui.rect(cx - w * 0.48f, cy - h * 0.56f, cx + w * 0.48f, cy + h * 0.56f), h * 0.36f, 0x44000000)
        // 轮胎
        val wheelW = w * 0.16f
        val wheelH = h * 0.15f
        for (sx in floatArrayOf(-1f, 1f)) {
            val wx = cx + sx * w * 0.26f
            Ui.fillRound(c, Ui.rect(wx - wheelW / 2f, cy - h * 0.58f, wx + wheelW / 2f, cy - h * 0.58f + wheelH), 4f, dark)
            Ui.fillRound(c, Ui.rect(wx - wheelW / 2f, cy + h * 0.58f - wheelH, wx + wheelW / 2f, cy + h * 0.58f), 4f, dark)
        }
        // 车身
        Ui.fillRound(c, Ui.rect(cx - w * 0.5f, cy - h * 0.48f, cx + w * 0.5f, cy + h * 0.48f), h * 0.32f, body)
        Ui.strokeRound(c, Ui.rect(cx - w * 0.5f, cy - h * 0.48f, cx + w * 0.5f, cy + h * 0.48f), h * 0.32f, 0x33000000, 1.4f)
        // 车窗玻璃
        Ui.fillRound(c, Ui.rect(cx - w * 0.31f, cy - h * 0.35f, cx + w * 0.33f, cy + h * 0.35f), h * 0.2f, glass)
        // 车顶
        Ui.fillRound(c, Ui.rect(cx - w * 0.15f, cy - h * 0.3f, cx + w * 0.12f, cy + h * 0.3f), h * 0.14f, body)
        Ui.fillRound(c, Ui.rect(cx - w * 0.15f, cy - h * 0.3f, cx + w * 0.12f, cy + h * 0.3f), h * 0.14f, 0x1F000000)
        // 前灯 / 尾灯
        Ui.fillRound(c, Ui.rect(cx + w * 0.43f, cy - h * 0.36f, cx + w * 0.49f, cy - h * 0.22f), 2f, 0xFFFFF3C4.toInt())
        Ui.fillRound(c, Ui.rect(cx + w * 0.43f, cy + h * 0.22f, cx + w * 0.49f, cy + h * 0.36f), 2f, 0xFFFFF3C4.toInt())
        Ui.fillRound(c, Ui.rect(cx - w * 0.49f, cy - h * 0.36f, cx - w * 0.43f, cy - h * 0.22f), 2f, p.danger)
        Ui.fillRound(c, Ui.rect(cx - w * 0.49f, cy + h * 0.22f, cx - w * 0.43f, cy + h * 0.36f), 2f, p.danger)
        // 后视镜
        Ui.fillRound(c, Ui.rect(cx + w * 0.14f, cy - h * 0.58f, cx + w * 0.22f, cy - h * 0.46f), 3f, body)
        Ui.fillRound(c, Ui.rect(cx + w * 0.14f, cy + h * 0.46f, cx + w * 0.22f, cy + h * 0.58f), 3f, body)
    }
}
