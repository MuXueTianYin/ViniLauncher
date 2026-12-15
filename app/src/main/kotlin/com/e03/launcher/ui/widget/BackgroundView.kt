package com.e03.launcher.ui.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import com.e03.launcher.core.Skin

/** 桌面背景：程序化夜色 / 日景风景（天空 + 右上青绿柔光 + 日月 + 三层山峦），按 1920×1080 设计坐标铺满实际屏幕。 */
class BackgroundView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.save()
        canvas.scale(w / 1920f, h / 1080f)

        // 天空底色
        paint.shader = LinearGradient(
            0f, 0f, 0f, 1080f,
            if (p.dark) intArrayOf(0xFF252937.toInt(), 0xFF151C29.toInt(), 0xFF0F141D.toInt())
            else intArrayOf(0xFFF2F7FA.toInt(), 0xFFE4EFF5.toInt(), 0xFFD9E7F0.toInt()),
            floatArrayOf(0f, 0.46f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)

        // 右上青绿柔光
        paint.shader = RadialGradient(
            1770f, 10f, 920f,
            if (p.dark) intArrayOf(0xE00B6464.toInt(), 0x66104E52, 0x00104E52)
            else intArrayOf(0xCCD6F1F0.toInt(), 0x55D3EEF0, 0x00D3EEF0),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)

        // 左上淡柔光
        paint.shader = RadialGradient(
            80f, 40f, 780f,
            if (p.dark) intArrayOf(0x50303644, 0x00303644) else intArrayOf(0x55FFFFFF, 0x00FFFFFF),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, 1920f, 1080f, paint)
        paint.shader = null

        // 日 / 月
        paint.color = if (p.dark) 0xFF6A7D66.toInt() else 0xFFF4D488.toInt()
        canvas.drawCircle(1341f, 443f, 43f, paint)

        // 远山（浅灰蓝亮带）
        path.reset()
        path.moveTo(0f, 578f)
        path.quadTo(120f, 548f, 205f, 516f)
        path.quadTo(258f, 502f, 318f, 534f)
        path.quadTo(372f, 520f, 430f, 528f)
        path.quadTo(492f, 542f, 548f, 576f)
        path.quadTo(700f, 548f, 820f, 552f)
        path.quadTo(940f, 540f, 1060f, 556f)
        path.quadTo(1180f, 542f, 1300f, 552f)
        path.quadTo(1400f, 518f, 1500f, 514f)
        path.quadTo(1580f, 512f, 1660f, 532f)
        path.quadTo(1790f, 518f, 1920f, 540f)
        path.lineTo(1920f, 624f)
        path.lineTo(0f, 624f)
        path.close()
        paint.shader = LinearGradient(
            0f, 0f, 1920f, 0f,
            if (p.dark) intArrayOf(0xFF586178.toInt(), 0xFF4D6574.toInt())
            else intArrayOf(0xFFC6D8E4.toInt(), 0xFFBAD1DE.toInt()),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        // 中部暗紫山影
        path.reset()
        path.moveTo(520f, 624f)
        path.lineTo(590f, 588f)
        path.quadTo(660f, 548f, 740f, 584f)
        path.quadTo(820f, 532f, 900f, 564f)
        path.quadTo(990f, 552f, 1060f, 590f)
        path.quadTo(1110f, 580f, 1160f, 624f)
        path.close()
        paint.color = if (p.dark) 0xFF24222F.toInt() else 0xFFA2B8C9.toInt()
        canvas.drawPath(path, paint)

        // 中景深蓝山脊
        path.reset()
        path.moveTo(0f, 676f)
        path.quadTo(120f, 634f, 260f, 670f)
        path.quadTo(420f, 706f, 560f, 668f)
        path.quadTo(700f, 640f, 820f, 690f)
        path.quadTo(960f, 716f, 1100f, 676f)
        path.quadTo(1230f, 650f, 1380f, 662f)
        path.quadTo(1520f, 670f, 1640f, 650f)
        path.quadTo(1780f, 664f, 1920f, 646f)
        path.lineTo(1920f, 850f)
        path.lineTo(0f, 850f)
        path.close()
        paint.shader = LinearGradient(
            0f, 630f, 0f, 850f,
            if (p.dark) intArrayOf(0xFF172A41.toInt(), 0xFF141F2D.toInt())
            else intArrayOf(0xFFA9C1D5.toInt(), 0xFF9CB8CE.toInt()),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        // 前景暗丘
        path.reset()
        path.moveTo(0f, 812f)
        path.cubicTo(260f, 764f, 470f, 746f, 700f, 794f)
        path.cubicTo(880f, 834f, 1080f, 742f, 1300f, 778f)
        path.cubicTo(1500f, 810f, 1700f, 742f, 1920f, 764f)
        path.lineTo(1920f, 1080f)
        path.lineTo(0f, 1080f)
        path.close()
        paint.shader = LinearGradient(
            0f, 760f, 0f, 1080f,
            if (p.dark) intArrayOf(0xFF191F2E.toInt(), 0xFF10151D.toInt())
            else intArrayOf(0xFF93AFC5.toInt(), 0xFF89A6BE.toInt()),
            floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        // 底部压暗，托起卡片行
        if (p.dark) {
            paint.shader = LinearGradient(
                0f, 860f, 0f, 1080f,
                intArrayOf(0x000B1017, 0x990B1017.toInt()), floatArrayOf(0f, 1f), Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 860f, 1920f, 1080f, paint)
            paint.shader = null
        }
        canvas.restore()
    }
}
