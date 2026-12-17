package com.e03.launcher.ui

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import com.e03.launcher.core.GlassFx
import com.e03.launcher.core.Shape
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.widget.GlassBackdrop
import kotlin.math.cos
import kotlin.math.sin

/** Canvas 绘制辅助：全部按 1920×1080 设计坐标，不依赖任何图片资源。 */
object Ui {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val glassStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val rimStops = floatArrayOf(0f, 0.36f, 0.78f, 1f)
    private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val fontMetrics = Paint.FontMetrics()
    private val boldFont = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    private val normalFont = Typeface.create(Typeface.DEFAULT, Typeface.NORMAL)
    private val path = Path()

    enum class Align { LEFT, CENTER, RIGHT }

    fun rect(l: Float, t: Float, r: Float, b: Float): RectF = RectF(l, t, r, b)

    fun withAlpha(color: Int, alpha: Int): Int =
        (color and 0x00FFFFFF) or (alpha.coerceIn(0, 255) shl 24)

    fun fillRound(c: Canvas, r: RectF, radius: Float, color: Int) {
        fill.color = color
        c.drawRoundRect(r, radius, radius, fill)
    }

    fun fillGradientRound(c: Canvas, r: RectF, radius: Float, start: Int, end: Int, vertical: Boolean = true) {
        fill.shader = if (vertical) {
            LinearGradient(r.left, r.top, r.left, r.bottom, start, end, Shader.TileMode.CLAMP)
        } else {
            LinearGradient(r.left, r.top, r.right, r.bottom, start, end, Shader.TileMode.CLAMP)
        }
        c.drawRoundRect(r, radius, radius, fill)
        fill.shader = null
    }

    fun fillOval(c: Canvas, l: Float, t: Float, r: Float, b: Float, color: Int) {
        fill.color = color
        c.drawOval(l, t, r, b, fill)
    }

    fun strokeRound(c: Canvas, r: RectF, radius: Float, color: Int, width: Float = 1.5f) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawRoundRect(r, radius, radius, stroke)
    }

    fun strokeOval(c: Canvas, r: RectF, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        c.drawOval(r, stroke)
    }

    /** 玻璃卡片：半透明底 + 顶部微高光 + 细描边（参考 cardesk Glass.card）；玻璃主题下叠加壁纸模糊底 + 高光渐变描边。 */
    fun card(c: Canvas, r: RectF, radius: Float = Shape.CARD, strong: Boolean = false) {
        val p = Skin.pal
        if (Skin.glass && GlassBackdrop.draw(c, r, radius)) {
            fillRound(c, r, radius, GlassFx.tint(p, strong))
            sheen.shader = LinearGradient(
                r.left, r.top, r.left + r.height() * 0.16f, r.top + r.height() * 0.72f,
                GlassFx.sheenTop(p, strong), 0x00FFFFFF, Shader.TileMode.CLAMP,
            )
            c.drawRoundRect(r, radius, radius, sheen)
            sheen.shader = null
            val edge = GlassFx.stroke(p)
            glassStroke.shader = LinearGradient(
                r.left, r.top, r.right, r.bottom,
                intArrayOf(edge, GlassFx.glow(p), withAlpha(p.text, 0x16), edge),
                rimStops,
                Shader.TileMode.CLAMP,
            )
            glassStroke.strokeWidth = 1.6f
            c.drawRoundRect(r, radius, radius, glassStroke)
            glassStroke.shader = null
            return
        }
        fillRound(c, r, radius, if (strong) p.surfaceStrong else p.surface)
        sheen.shader = LinearGradient(
            r.left, r.top, r.left, r.top + r.height() * 0.42f,
            if (p.dark) 0x10FFFFFF else 0x33FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP,
        )
        c.drawRoundRect(r, radius, radius, sheen)
        sheen.shader = null
        strokeRound(c, r, radius, p.stroke, 1.2f)
    }

    fun pill(c: Canvas, r: RectF, fillColor: Int, strokeColor: Int? = null) {
        fillRound(c, r, r.height() / 2f, fillColor)
        if (strokeColor != null) strokeRound(c, r, r.height() / 2f, strokeColor, 1.5f)
    }

    /** y 为文字垂直中心。返回文字宽度。 */
    fun text(
        c: Canvas,
        s: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        bold: Boolean = false,
        align: Align = Align.LEFT,
    ): Float {
        textPaint.textSize = size
        textPaint.color = color
        textPaint.typeface = if (bold) boldFont else normalFont
        textPaint.textAlign = when (align) {
            Align.LEFT -> Paint.Align.LEFT
            Align.CENTER -> Paint.Align.CENTER
            Align.RIGHT -> Paint.Align.RIGHT
        }
        textPaint.getFontMetrics(fontMetrics)
        c.drawText(s, x, y - (fontMetrics.ascent + fontMetrics.descent) / 2f, textPaint)
        return textPaint.measureText(s)
    }

    fun textWidth(s: String, size: Float, bold: Boolean = false): Float {
        textPaint.textSize = size
        textPaint.typeface = if (bold) boldFont else normalFont
        return textPaint.measureText(s)
    }

    fun fitText(s: String, size: Float, maxWidth: Float, bold: Boolean = false): String {
        if (textWidth(s, size, bold) <= maxWidth) return s
        return TextUtils.ellipsize(s, textPaint, maxWidth, TextUtils.TruncateAt.END).toString()
    }

    fun circle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        fill.color = color
        c.drawCircle(cx, cy, r, fill)
    }

    fun ring(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        stroke.strokeCap = Paint.Cap.BUTT
        c.drawCircle(cx, cy, r, stroke)
        stroke.strokeCap = Paint.Cap.ROUND
    }

    fun arc(c: Canvas, cx: Float, cy: Float, r: Float, startAngle: Float, sweep: Float, color: Int, width: Float) {
        stroke.color = color
        stroke.strokeWidth = width
        stroke.strokeCap = Paint.Cap.ROUND
        c.drawArc(cx - r, cy - r, cx + r, cy + r, startAngle, sweep, false, stroke)
    }

    fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, color: Int, width: Float = 2f) {
        stroke.color = color
        stroke.strokeWidth = width
        stroke.strokeCap = Paint.Cap.ROUND
        c.drawLine(x1, y1, x2, y2, stroke)
    }

    fun fillPath(c: Canvas, color: Int, build: (Path) -> Unit) {
        path.reset()
        build(path)
        fill.color = color
        c.drawPath(path, fill)
    }

    fun strokePath(c: Canvas, color: Int, width: Float, build: (Path) -> Unit) {
        path.reset()
        build(path)
        stroke.color = color
        stroke.strokeWidth = width
        c.drawPath(path, stroke)
    }
}

/** 临时按浮层透明度缩放 surface 三层面后绘制（绘制结束恢复全局调色板）。 */
inline fun <T> withOverlayOpacity(opacity: Int, block: () -> T): T {
    if (opacity >= 100) return block()
    val old = Skin.pal
    Skin.pal = com.e03.launcher.core.CardStyle.applySurfaceOpacity(old, opacity)
    try {
        return block()
    } finally {
        Skin.pal = old
    }
}

/** 原创单色线性图标，统一以 (cx, cy) 为中心、size 为外接尺寸。 */
object Icons {
    enum class Kind {
        BACK, HOME, GRID, RECENTS, FAN, POWER, DEFROST, GEAR, PLAY, PAUSE, PREV, NEXT,
        PLUS, MINUS, CLOSE, MUSIC, TURN_RIGHT, CHECK, NAV, PIN, SUN, WIFI, BATTERY,
        HEART, SEAT_HEAT, SEAT_VENT, SWIRL, SPLIT, SEARCH,
        KEY, TIMER, IMAGE, LYRICS, DOCK, LAYERS, CLOUD, UPDATE, LIGHT, CAMERA, CAR, WRENCH, ACTIVITY, FILE, INFO,
        LOCK, TRASH,
    }

    fun draw(c: Canvas, kind: Kind, cx: Float, cy: Float, size: Float, color: Int, filled: Boolean = false) {
        val h = size / 2f
        val w = size * 0.11f
        when (kind) {
            Kind.BACK -> Ui.strokePath(c, color, w) { p ->
                p.moveTo(cx + h * 0.3f, cy - h * 0.72f)
                p.lineTo(cx - h * 0.42f, cy)
                p.lineTo(cx + h * 0.3f, cy + h * 0.72f)
            }
            Kind.HOME -> {
                Ui.strokePath(c, color, w) { p ->
                    p.moveTo(cx - h, cy - h * 0.05f)
                    p.lineTo(cx, cy - h * 0.95f)
                    p.lineTo(cx + h, cy - h * 0.05f)
                }
                Ui.strokePath(c, color, w) { p ->
                    p.moveTo(cx - h * 0.7f, cy - h * 0.1f)
                    p.lineTo(cx - h * 0.7f, cy + h * 0.85f)
                    p.lineTo(cx + h * 0.7f, cy + h * 0.85f)
                    p.lineTo(cx + h * 0.7f, cy - h * 0.1f)
                }
            }
            Kind.GRID -> {
                val cell = size * 0.2f
                val gap = size * 0.13f
                val total = cell * 3 + gap * 2
                val start = cx - total / 2f
                val top = cy - total / 2f
                for (row in 0 until 3) for (col in 0 until 3) {
                    val l = start + col * (cell + gap)
                    val t = top + row * (cell + gap)
                    Ui.circle(c, l + cell / 2f, t + cell / 2f, cell / 2f, color)
                }
            }
            Kind.RECENTS -> {
                // 叠放的任务卡：前面一张完整圆角卡 + 右上露出的后卡（与方框+竖线的分屏键区分开）
                val sw = w * 0.9f
                val r = h * 0.28f
                Ui.strokePath(c, color, sw) { p ->
                    p.moveTo(cx - h * 0.22f, cy - h * 0.52f)
                    p.lineTo(cx - h * 0.22f, cy - h * 0.62f)
                    p.quadTo(cx - h * 0.22f, cy - h * 0.78f, cx - h * 0.06f, cy - h * 0.78f)
                    p.lineTo(cx + h * 0.58f, cy - h * 0.78f)
                    p.quadTo(cx + h * 0.74f, cy - h * 0.78f, cx + h * 0.74f, cy - h * 0.62f)
                    p.lineTo(cx + h * 0.74f, cy - h * 0.52f)
                }
                Ui.strokeRound(c, Ui.rect(cx - h * 0.82f, cy - h * 0.46f, cx + h * 0.38f, cy + h * 0.80f), r, color, sw)
            }
            Kind.SPLIT -> {
                val sw = w * 0.85f
                val box = Ui.rect(cx - h * 0.88f, cy - h * 0.66f, cx + h * 0.88f, cy + h * 0.66f)
                Ui.strokeRound(c, box, h * 0.30f, color, sw)
                Ui.line(c, cx + h * 0.14f, box.top + h * 0.12f, cx + h * 0.14f, box.bottom - h * 0.12f, color, sw)
            }
            Kind.FAN -> Ui.strokePath(c, color, w * 0.85f) { p ->
                p.moveTo(cx - h * 0.82f, cy - h * 0.46f)
                p.lineTo(cx + h * 0.34f, cy - h * 0.46f)
                p.cubicTo(cx + h * 0.86f, cy - h * 0.46f, cx + h * 0.86f, cy - h * 0.98f, cx + h * 0.34f, cy - h * 0.84f)
                p.moveTo(cx - h * 0.82f, cy)
                p.lineTo(cx + h * 0.18f, cy)
                p.moveTo(cx - h * 0.82f, cy + h * 0.46f)
                p.lineTo(cx + h * 0.34f, cy + h * 0.46f)
                p.cubicTo(cx + h * 0.86f, cy + h * 0.46f, cx + h * 0.86f, cy + h * 0.98f, cx + h * 0.34f, cy + h * 0.84f)
            }
            Kind.POWER -> {
                Ui.arc(c, cx, cy + h * 0.06f, h * 0.68f, -52f, 284f, color, w * 0.95f)
                Ui.line(c, cx, cy - h * 0.78f, cx, cy - h * 0.04f, color, w)
            }
            Kind.DEFROST -> {
                Ui.strokePath(c, color, w * 0.7f) { p ->
                    p.moveTo(cx - h * 0.58f, cy - h * 0.02f)
                    p.quadTo(cx - h * 0.48f, cy - h * 0.55f, cx, cy - h * 0.55f)
                    p.quadTo(cx + h * 0.48f, cy - h * 0.55f, cx + h * 0.58f, cy - h * 0.02f)
                    p.lineTo(cx + h * 0.86f, cy + h * 0.08f)
                    p.quadTo(cx + h * 0.95f, cy + h * 0.16f, cx + h * 0.95f, cy + h * 0.4f)
                    p.lineTo(cx + h * 0.95f, cy + h * 0.48f)
                    p.lineTo(cx - h * 0.95f, cy + h * 0.48f)
                    p.lineTo(cx - h * 0.95f, cy + h * 0.4f)
                    p.quadTo(cx - h * 0.95f, cy + h * 0.16f, cx - h * 0.86f, cy + h * 0.08f)
                    p.close()
                }
                Ui.line(c, cx - h * 0.68f, cy + h * 0.64f, cx - h * 0.36f, cy + h * 0.64f, color, w * 0.85f)
                Ui.line(c, cx + h * 0.36f, cy + h * 0.64f, cx + h * 0.68f, cy + h * 0.64f, color, w * 0.85f)
                Ui.strokePath(c, color, w * 0.62f) { p ->
                    p.moveTo(cx - h * 0.38f, cy + h * 0.3f)
                    p.cubicTo(cx - h * 0.16f, cy + h * 0.08f, cx + h * 0.1f, cy + h * 0.32f, cx + h * 0.36f, cy - h * 0.12f)
                    p.moveTo(cx + h * 0.36f, cy - h * 0.12f)
                    p.lineTo(cx + h * 0.14f, cy - h * 0.04f)
                    p.moveTo(cx + h * 0.36f, cy - h * 0.12f)
                    p.lineTo(cx + h * 0.1f, cy - h * 0.28f)
                }
            }
            Kind.NAV -> Ui.strokePath(c, color, size * 0.1f) { p ->
                p.moveTo(cx - h * 0.85f, cy)
                p.lineTo(cx + h * 0.85f, cy - h * 0.8f)
                p.lineTo(cx + h * 0.3f, cy + h * 0.85f)
                p.lineTo(cx, cy + h * 0.15f)
                p.close()
            }
            Kind.SEARCH -> {
                Ui.ring(c, cx - h * 0.16f, cy - h * 0.16f, h * 0.55f, color, w * 0.95f)
                Ui.line(c, cx + h * 0.26f, cy + h * 0.26f, cx + h * 0.82f, cy + h * 0.82f, color, w * 0.95f)
            }
            Kind.SWIRL -> {
                c.save()
                c.translate(cx, cy)
                for (i in 0 until 4) {
                    c.save()
                    c.rotate(i * 90f)
                    Ui.strokeOval(c, Ui.rect(-h * 0.22f, -h * 0.95f, h * 0.22f, -h * 0.18f), color, size * 0.085f)
                    c.restore()
                }
                c.restore()
                Ui.circle(c, cx, cy, size * 0.1f, color)
            }
            Kind.GEAR -> {
                Ui.ring(c, cx, cy, h * 0.44f, color, w * 0.8f)
                Ui.ring(c, cx, cy, h * 0.16f, color, w * 0.7f)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val dx = cos(a).toFloat()
                    val dy = sin(a).toFloat()
                    Ui.line(c, cx + dx * h * 0.56f, cy + dy * h * 0.56f, cx + dx * h * 0.84f, cy + dy * h * 0.84f, color, w * 1.05f)
                }
            }
            Kind.PLAY -> Ui.fillPath(c, color) { p ->
                p.moveTo(cx - h * 0.45f, cy - h * 0.75f)
                p.lineTo(cx + h * 0.72f, cy)
                p.lineTo(cx - h * 0.45f, cy + h * 0.75f)
                p.close()
            }
            Kind.PAUSE -> {
                Ui.fillRound(c, Ui.rect(cx - h * 0.55f, cy - h * 0.78f, cx - h * 0.12f, cy + h * 0.78f), h * 0.13f, color)
                Ui.fillRound(c, Ui.rect(cx + h * 0.12f, cy - h * 0.78f, cx + h * 0.55f, cy + h * 0.78f), h * 0.13f, color)
            }
            Kind.PREV -> {
                Ui.fillRound(c, Ui.rect(cx - h * 0.75f, cy - h * 0.62f, cx - h * 0.52f, cy + h * 0.62f), h * 0.08f, color)
                Ui.fillPath(c, color) { p ->
                    p.moveTo(cx + h * 0.65f, cy - h * 0.68f)
                    p.lineTo(cx - h * 0.38f, cy)
                    p.lineTo(cx + h * 0.65f, cy + h * 0.68f)
                    p.close()
                }
            }
            Kind.NEXT -> {
                Ui.fillRound(c, Ui.rect(cx + h * 0.52f, cy - h * 0.62f, cx + h * 0.75f, cy + h * 0.62f), h * 0.08f, color)
                Ui.fillPath(c, color) { p ->
                    p.moveTo(cx - h * 0.65f, cy - h * 0.68f)
                    p.lineTo(cx + h * 0.38f, cy)
                    p.lineTo(cx - h * 0.65f, cy + h * 0.68f)
                    p.close()
                }
            }
            Kind.PLUS -> {
                Ui.line(c, cx - h * 0.65f, cy, cx + h * 0.65f, cy, color, w)
                Ui.line(c, cx, cy - h * 0.65f, cx, cy + h * 0.65f, color, w)
            }
            Kind.MINUS -> Ui.line(c, cx - h * 0.65f, cy, cx + h * 0.65f, cy, color, w)
            Kind.CLOSE -> {
                Ui.line(c, cx - h * 0.55f, cy - h * 0.55f, cx + h * 0.55f, cy + h * 0.55f, color, w)
                Ui.line(c, cx + h * 0.55f, cy - h * 0.55f, cx - h * 0.55f, cy + h * 0.55f, color, w)
            }
            Kind.MUSIC -> {
                val noteR = size * 0.135f
                val x1 = cx - h * 0.38f
                val x2 = cx + h * 0.5f
                Ui.circle(c, x1, cy + h * 0.52f, noteR, color)
                Ui.circle(c, x2, cy + h * 0.34f, noteR, color)
                Ui.line(c, x1 + noteR * 0.8f, cy + h * 0.52f, x1 + noteR * 0.8f, cy - h * 0.55f, color, size * 0.085f)
                Ui.line(c, x2 + noteR * 0.8f, cy + h * 0.34f, x2 + noteR * 0.8f, cy - h * 0.78f, color, size * 0.085f)
                Ui.line(c, x1 + noteR * 0.8f, cy - h * 0.55f, x2 + noteR * 0.8f, cy - h * 0.78f, color, size * 0.085f)
            }
            Kind.TURN_RIGHT -> {
                Ui.strokePath(c, color, size * 0.13f) { p ->
                    p.moveTo(cx - h * 0.32f, cy + h * 0.85f)
                    p.lineTo(cx - h * 0.32f, cy - h * 0.2f)
                    p.quadTo(cx - h * 0.32f, cy - h * 0.62f, cx + h * 0.08f, cy - h * 0.62f)
                    p.lineTo(cx + h * 0.62f, cy - h * 0.62f)
                }
                Ui.strokePath(c, color, size * 0.13f) { p ->
                    p.moveTo(cx + h * 0.32f, cy - h * 0.92f)
                    p.lineTo(cx + h * 0.66f, cy - h * 0.62f)
                    p.lineTo(cx + h * 0.32f, cy - h * 0.32f)
                }
            }
            Kind.CHECK -> Ui.strokePath(c, color, size * 0.12f) { p ->
                p.moveTo(cx - h * 0.62f, cy + h * 0.02f)
                p.lineTo(cx - h * 0.15f, cy + h * 0.5f)
                p.lineTo(cx + h * 0.68f, cy - h * 0.48f)
            }
            Kind.PIN -> {
                val py = cy - h * 0.2f
                Ui.ring(c, cx, py, h * 0.52f, color, w * 0.85f)
                Ui.circle(c, cx, py, h * 0.2f, color)
                Ui.strokePath(c, color, w * 0.85f) { p ->
                    p.moveTo(cx - h * 0.36f, py + h * 0.4f)
                    p.lineTo(cx, cy + h * 0.95f)
                    p.lineTo(cx + h * 0.36f, py + h * 0.4f)
                }
            }
            Kind.SUN -> {
                Ui.ring(c, cx, cy, h * 0.3f, color, w * 0.85f)
                Ui.circle(c, cx, cy, h * 0.14f, color)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val dx = cos(a).toFloat()
                    val dy = sin(a).toFloat()
                    Ui.line(c, cx + dx * h * 0.52f, cy + dy * h * 0.52f, cx + dx * h * 0.86f, cy + dy * h * 0.86f, color, w * 0.72f)
                }
            }
            Kind.WIFI -> {
                val dy = cy + h * 0.58f
                Ui.circle(c, cx, dy, h * 0.16f, color)
                Ui.arc(c, cx, dy, h * 0.62f, -135f, 90f, color, w * 0.72f)
                Ui.arc(c, cx, dy, h * 1.12f, -135f, 90f, color, w * 0.72f)
            }
            Kind.BATTERY -> {
                val body = Ui.rect(cx - h * 0.82f, cy - h * 0.46f, cx + h * 0.62f, cy + h * 0.46f)
                Ui.strokeRound(c, body, h * 0.24f, color, w * 0.82f)
                Ui.line(c, cx + h * 0.78f, cy - h * 0.18f, cx + h * 0.78f, cy + h * 0.18f, color, w * 1.25f)
                val inset = w * 0.62f
                val innerW = (body.width() - inset * 2f) * 0.62f
                if (innerW > 0f) {
                    Ui.fillRound(c, Ui.rect(body.left + inset, body.top + inset, body.left + inset + innerW, body.bottom - inset), h * 0.08f, color)
                }
            }
            Kind.HEART -> {
                fun heart(p: Path) {
                    p.moveTo(cx, cy + h * 0.78f)
                    p.cubicTo(cx - h * 1.05f, cy + h * 0.12f, cx - h * 0.74f, cy - h * 0.78f, cx, cy - h * 0.26f)
                    p.cubicTo(cx + h * 0.74f, cy - h * 0.78f, cx + h * 1.05f, cy + h * 0.12f, cx, cy + h * 0.78f)
                    p.close()
                }
                if (filled) Ui.fillPath(c, color) { heart(it) } else Ui.strokePath(c, color, w * 0.85f) { heart(it) }
            }
            Kind.KEY -> {
                Ui.ring(c, cx - h * 0.3f, cy, h * 0.42f, color, w * 0.85f)
                Ui.line(c, cx + h * 0.12f, cy, cx + h * 0.9f, cy, color, w)
                Ui.line(c, cx + h * 0.55f, cy, cx + h * 0.55f, cy + h * 0.36f, color, w)
                Ui.line(c, cx + h * 0.82f, cy, cx + h * 0.82f, cy + h * 0.32f, color, w)
            }
            Kind.TIMER -> {
                Ui.ring(c, cx, cy + h * 0.1f, h * 0.66f, color, w * 0.85f)
                Ui.line(c, cx, cy + h * 0.1f, cx, cy - h * 0.32f, color, w * 0.85f)
                Ui.line(c, cx, cy + h * 0.1f, cx + h * 0.32f, cy + h * 0.28f, color, w * 0.85f)
                Ui.line(c, cx - h * 0.22f, cy - h * 0.78f, cx + h * 0.22f, cy - h * 0.78f, color, w * 0.85f)
            }
            Kind.IMAGE -> {
                Ui.strokeRound(c, Ui.rect(cx - h * 0.85f, cy - h * 0.68f, cx + h * 0.85f, cy + h * 0.68f), h * 0.24f, color, w * 0.85f)
                Ui.circle(c, cx + h * 0.34f, cy - h * 0.26f, h * 0.14f, color)
                Ui.strokePath(c, color, w * 0.8f) { p ->
                    p.moveTo(cx - h * 0.65f, cy + h * 0.46f)
                    p.lineTo(cx - h * 0.14f, cy - h * 0.06f)
                    p.lineTo(cx + h * 0.18f, cy + h * 0.26f)
                    p.lineTo(cx + h * 0.42f, cy + h * 0.08f)
                    p.lineTo(cx + h * 0.7f, cy + h * 0.44f)
                }
            }
            Kind.LYRICS -> {
                for (i in -1..1) {
                    val y = cy + i * h * 0.46f
                    Ui.line(c, cx - h * 0.72f, y, cx + h * (if (i == 0) 0.72f else 0.36f), y, color, w * 0.85f)
                }
            }
            Kind.DOCK -> {
                Ui.strokeRound(c, Ui.rect(cx - h * 0.85f, cy - h * 0.68f, cx + h * 0.85f, cy + h * 0.68f), h * 0.26f, color, w * 0.85f)
                Ui.fillRound(c, Ui.rect(cx - h * 0.62f, cy + h * 0.18f, cx + h * 0.62f, cy + h * 0.5f), h * 0.12f, color)
            }
            Kind.LAYERS -> {
                Ui.strokePath(c, color, w * 0.8f) { p ->
                    p.moveTo(cx, cy - h * 0.72f)
                    p.lineTo(cx + h * 0.8f, cy - h * 0.26f)
                    p.lineTo(cx, cy + h * 0.22f)
                    p.lineTo(cx - h * 0.8f, cy - h * 0.26f)
                    p.close()
                }
                Ui.strokePath(c, color, w * 0.8f) { p ->
                    p.moveTo(cx - h * 0.8f, cy + h * 0.08f)
                    p.lineTo(cx, cy + h * 0.56f)
                    p.lineTo(cx + h * 0.8f, cy + h * 0.08f)
                }
            }
            Kind.CLOUD -> {
                Ui.strokePath(c, color, w * 0.9f) { p ->
                    p.moveTo(cx - h * 0.55f, cy + h * 0.42f)
                    p.cubicTo(cx - h * 1.02f, cy + h * 0.42f, cx - h * 1.0f, cy - h * 0.28f, cx - h * 0.45f, cy - h * 0.24f)
                    p.cubicTo(cx - h * 0.35f, cy - h * 0.86f, cx + h * 0.5f, cy - h * 0.82f, cx + h * 0.5f, cy - h * 0.18f)
                    p.cubicTo(cx + h * 0.98f, cy - h * 0.18f, cx + h * 1.0f, cy + h * 0.42f, cx + h * 0.55f, cy + h * 0.42f)
                    p.close()
                }
            }
            Kind.UPDATE -> {
                Ui.arc(c, cx, cy, h * 0.68f, -230f, 280f, color, w * 0.9f)
                Ui.strokePath(c, color, w * 0.9f) { p ->
                    p.moveTo(cx + h * 0.2f, cy - h * 0.82f)
                    p.lineTo(cx + h * 0.55f, cy - h * 0.52f)
                    p.lineTo(cx + h * 0.16f, cy - h * 0.3f)
                }
            }
            Kind.LIGHT -> {
                Ui.ring(c, cx, cy - h * 0.16f, h * 0.48f, color, w * 0.9f)
                Ui.line(c, cx - h * 0.24f, cy + h * 0.58f, cx + h * 0.24f, cy + h * 0.58f, color, w * 0.9f)
                Ui.line(c, cx - h * 0.16f, cy + h * 0.84f, cx + h * 0.16f, cy + h * 0.84f, color, w * 0.9f)
                Ui.line(c, cx - h * 0.16f, cy + h * 0.36f, cx + h * 0.16f, cy + h * 0.36f, color, w * 0.75f)
            }
            Kind.CAMERA -> {
                Ui.strokeRound(c, Ui.rect(cx - h * 0.85f, cy - h * 0.56f, cx + h * 0.85f, cy + h * 0.62f), h * 0.24f, color, w * 0.85f)
                Ui.ring(c, cx, cy + h * 0.04f, h * 0.32f, color, w * 0.85f)
                Ui.fillRound(c, Ui.rect(cx - h * 0.32f, cy - h * 0.8f, cx + h * 0.24f, cy - h * 0.56f), h * 0.1f, color)
            }
            Kind.CAR -> {
                Ui.strokePath(c, color, w * 0.85f) { p ->
                    p.moveTo(cx - h * 0.78f, cy + h * 0.4f)
                    p.lineTo(cx - h * 0.6f, cy - h * 0.22f)
                    p.quadTo(cx - h * 0.52f, cy - h * 0.46f, cx - h * 0.24f, cy - h * 0.46f)
                    p.lineTo(cx + h * 0.24f, cy - h * 0.46f)
                    p.quadTo(cx + h * 0.52f, cy - h * 0.46f, cx + h * 0.6f, cy - h * 0.22f)
                    p.lineTo(cx + h * 0.78f, cy + h * 0.4f)
                    p.close()
                }
                Ui.circle(c, cx - h * 0.44f, cy + h * 0.54f, h * 0.16f, color)
                Ui.circle(c, cx + h * 0.44f, cy + h * 0.54f, h * 0.16f, color)
            }
            Kind.WRENCH -> {
                Ui.strokePath(c, color, w * 1.1f) { p ->
                    p.moveTo(cx - h * 0.68f, cy + h * 0.68f)
                    p.lineTo(cx + h * 0.24f, cy - h * 0.24f)
                }
                Ui.ring(c, cx + h * 0.46f, cy - h * 0.46f, h * 0.32f, color, w * 0.9f)
            }
            Kind.ACTIVITY -> Ui.strokePath(c, color, w * 0.9f) { p ->
                p.moveTo(cx - h * 0.9f, cy + h * 0.06f)
                p.lineTo(cx - h * 0.4f, cy + h * 0.06f)
                p.lineTo(cx - h * 0.16f, cy - h * 0.58f)
                p.lineTo(cx + h * 0.18f, cy + h * 0.58f)
                p.lineTo(cx + h * 0.42f, cy - h * 0.1f)
                p.lineTo(cx + h * 0.9f, cy - h * 0.1f)
            }
            Kind.FILE -> {
                Ui.strokePath(c, color, w * 0.85f) { p ->
                    p.moveTo(cx - h * 0.62f, cy - h * 0.82f)
                    p.lineTo(cx + h * 0.16f, cy - h * 0.82f)
                    p.lineTo(cx + h * 0.66f, cy - h * 0.32f)
                    p.lineTo(cx + h * 0.66f, cy + h * 0.82f)
                    p.lineTo(cx - h * 0.62f, cy + h * 0.82f)
                    p.close()
                    p.moveTo(cx + h * 0.16f, cy - h * 0.82f)
                    p.lineTo(cx + h * 0.16f, cy - h * 0.32f)
                    p.lineTo(cx + h * 0.66f, cy - h * 0.32f)
                }
            }
            Kind.INFO -> {
                Ui.ring(c, cx, cy, h * 0.78f, color, w * 0.9f)
                Ui.circle(c, cx, cy - h * 0.34f, h * 0.12f, color)
                Ui.line(c, cx, cy - h * 0.06f, cx, cy + h * 0.44f, color, w * 0.9f)
            }
            Kind.LOCK -> {
                Ui.strokePath(c, color, w * 0.9f) { p ->
                    p.moveTo(cx - h * 0.42f, cy - h * 0.02f)
                    p.lineTo(cx - h * 0.42f, cy - h * 0.26f)
                    p.quadTo(cx - h * 0.42f, cy - h * 0.68f, cx, cy - h * 0.68f)
                    p.quadTo(cx + h * 0.42f, cy - h * 0.68f, cx + h * 0.42f, cy - h * 0.26f)
                    p.lineTo(cx + h * 0.42f, cy - h * 0.02f)
                }
                Ui.fillRound(c, Ui.rect(cx - h * 0.64f, cy - h * 0.08f, cx + h * 0.64f, cy + h * 0.72f), h * 0.16f, color)
            }
            Kind.TRASH -> {
                Ui.line(c, cx - h * 0.66f, cy - h * 0.48f, cx + h * 0.66f, cy - h * 0.48f, color, w)
                Ui.strokePath(c, color, w * 0.9f) { p ->
                    p.moveTo(cx - h * 0.24f, cy - h * 0.48f)
                    p.lineTo(cx - h * 0.18f, cy - h * 0.74f)
                    p.lineTo(cx + h * 0.18f, cy - h * 0.74f)
                    p.lineTo(cx + h * 0.24f, cy - h * 0.48f)
                }
                Ui.strokePath(c, color, w * 0.9f) { p ->
                    p.moveTo(cx - h * 0.48f, cy - h * 0.48f)
                    p.lineTo(cx - h * 0.38f, cy + h * 0.74f)
                    p.lineTo(cx + h * 0.38f, cy + h * 0.74f)
                    p.lineTo(cx + h * 0.48f, cy - h * 0.48f)
                }
                Ui.line(c, cx - h * 0.12f, cy - h * 0.24f, cx - h * 0.12f, cy + h * 0.48f, color, w * 0.75f)
                Ui.line(c, cx + h * 0.12f, cy - h * 0.24f, cx + h * 0.12f, cy + h * 0.48f, color, w * 0.75f)
            }
            Kind.SEAT_HEAT, Kind.SEAT_VENT -> {
                val vent = kind == Kind.SEAT_VENT
                val sw = size * 0.085f
                Ui.strokePath(c, color, sw) { p ->
                    p.moveTo(cx - h * 0.62f, cy - h * 0.5f)
                    p.lineTo(cx - h * 0.26f, cy + h * 0.32f)
                    p.lineTo(cx + h * 0.46f, cy + h * 0.32f)
                    p.lineTo(cx + h * 0.46f, cy + h * 0.68f)
                    p.moveTo(cx - h * 0.44f, cy + h * 0.82f)
                    p.lineTo(cx + h * 0.14f, cy + h * 0.82f)
                }
                if (vent) {
                    for (i in 0..2) {
                        val y = cy - h * 0.68f + i * h * 0.3f
                        Ui.line(c, cx + h * 0.16f, y, cx + h * 0.9f, y, color, sw)
                    }
                } else {
                    for (i in 0..2) {
                        val x = cx + h * (0.08f + i * 0.32f)
                        Ui.strokePath(c, color, sw) { p ->
                            p.moveTo(x, cy - h * 0.72f)
                            p.quadTo(x - h * 0.12f, cy - h * 0.52f, x, cy - h * 0.38f)
                            p.quadTo(x + h * 0.12f, cy - h * 0.24f, x, cy - h * 0.08f)
                        }
                    }
                }
            }
        }
    }
}
