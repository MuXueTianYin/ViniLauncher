package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.CarTop
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 第一页（对照参考图一 LynkDesk 主场景）：中央日期 / 大时钟 / 两行逐字高亮歌词，右上天气；
 * 底部五卡：快捷应用、音乐、快捷车控、胎压、续航。
 */
class ScenePage(context: Context, private val state: DeskState) : View(context) {
    var onPlayPause: (() -> Unit)? = null
    var onClimateChanged: (() -> Unit)? = null
    var onQuickApp: ((AppItem) -> Unit)? = null
    var lyricEnabled = true
    var lyricScale = 1f

    private val quickRect = Ui.rect(48f, 804f, 422f, 948f)
    private val musicRect = Ui.rect(438f, 804f, 830f, 948f)
    private val climateRect = Ui.rect(846f, 804f, 1210f, 948f)
    private val tireRect = Ui.rect(1226f, 804f, 1554f, 948f)
    private val rangeRect = Ui.rect(1570f, 804f, 1872f, 948f)

    private val heartCx = 714f
    private val heartCy = 882f
    private val playCx = 768f
    private val playCy = 882f
    private val playR = 25f

    private var favorite = false
    private var downX = 0f
    private var downY = 0f
    private val dateFormat = SimpleDateFormat("yyyy年M月d日 · EEEE", Locale.CHINA)
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    override fun onDraw(canvas: Canvas) {
        drawClockBlock(canvas)
        drawWeatherBlock(canvas)
        drawQuickCard(canvas)
        drawMusicCard(canvas)
        drawClimateCard(canvas)
        drawTireCard(canvas)
        drawRangeCard(canvas)
    }

    // ---------------------------------------------------------------- 中央：日期 / 时钟 / 歌词

    private fun drawClockBlock(c: Canvas) {
        val p = Skin.pal
        val now = Date()
        Ui.text(c, dateFormat.format(now), 960f, 120f, 25f, Ui.withAlpha(p.text, if (p.dark) 0xD9 else 0xCC), align = Ui.Align.CENTER)
        Ui.text(c, timeFormat.format(now), 960f, 224f, 122f, p.text, bold = true, align = Ui.Align.CENTER)

        val m = state.media
        val timeline = m.lyrics
        if (timeline != null) {
            if (!lyricEnabled) return
            val idx = m.lyricIndex
            if (idx < 0) {
                Ui.text(c, if (m.lyricPending) "歌词加载中…" else "暂无歌词", 960f, 500f, 28f, p.textDim, align = Ui.Align.CENTER)
                return
            }
            val scale = lyricScale.coerceIn(0.7f, 1.4f)
            val neighborColor = Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99)
            val prev = Ui.fitText(timeline.prev(idx), 30f * scale, 1200f)
            val current = Ui.fitText(timeline.current(idx), 42f * scale, 1300f, bold = true)
            val next = Ui.fitText(timeline.next(idx), 30f * scale, 1200f)
            Ui.text(c, prev, 960f, 420f, 30f * scale, neighborColor, align = Ui.Align.CENTER)
            val size = 42f * scale
            val fullW = Ui.textWidth(current, size, bold = true)
            val left = 960f - fullW / 2f
            Ui.text(c, current, 960f, 504f, size, p.text, bold = true, align = Ui.Align.CENTER)
            if (m.lyricWipe > 0f) {
                c.save()
                c.clipRect(left, 470f, left + fullW * m.lyricWipe, 540f)
                Ui.text(c, current, 960f, 504f, size, p.accentLight, bold = true, align = Ui.Align.CENTER)
                c.restore()
            }
            Ui.text(c, next, 960f, 588f, 30f * scale, neighborColor, align = Ui.Align.CENTER)
            return
        }
        if (m.real) {
            if (lyricEnabled) {
                Ui.text(c, if (m.lyricPending) "歌词加载中…" else "暂无歌词", 960f, 500f, 28f, p.textDim, align = Ui.Align.CENTER)
            }
            return
        }
        val track = m.track
        if (track.mainLine.isEmpty()) return
        Ui.text(c, track.prevLine, 960f, 440f, 30f, Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99), align = Ui.Align.CENTER)
        val size = 42f
        val fullW = Ui.textWidth(track.mainLine, size, bold = true)
        val left = 960f - fullW / 2f
        Ui.text(c, track.mainLine, 960f, 504f, size, p.text, bold = true, align = Ui.Align.CENTER)
        val fraction = if (track.durationMs > 0L) (m.positionMs.toFloat() / track.durationMs).coerceIn(0f, 1f) else 0f
        if (fraction > 0f) {
            c.save()
            c.clipRect(left, 470f, left + fullW * fraction, 540f)
            Ui.text(c, track.mainLine, 960f, 504f, size, p.accentLight, bold = true, align = Ui.Align.CENTER)
            c.restore()
        }
    }

    // ---------------------------------------------------------------- 右上：天气

    private fun drawWeatherBlock(c: Canvas) {
        val p = Skin.pal
        val w = state.weather
        val right = 1872f
        Ui.text(c, "${w.tempC}", 1842f, 130f, 96f, p.text, bold = true, align = Ui.Align.RIGHT)
        Ui.ring(c, 1862f, 102f, 6.5f, p.text, 2.6f)

        val detail = "${w.city} · ${w.condition} · ${w.airQuality}"
        val detailW = Ui.textWidth(detail, 22f)
        Ui.text(c, detail, right, 198f, 22f, Ui.withAlpha(p.text, if (p.dark) 0xCC else 0xC8), align = Ui.Align.RIGHT)
        Icons.draw(c, Icons.Kind.SUN, right - detailW - 20f, 198f, 22f, Ui.withAlpha(p.text, if (p.dark) 0xCC else 0xC8))
        Ui.text(c, "海拔 ${w.altitudeM}m", right, 232f, 20f, Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99), align = Ui.Align.RIGHT)
    }

    // ---------------------------------------------------------------- 卡片：快捷应用

    private fun drawQuickCard(c: Canvas) {
        val p = Skin.pal
        Ui.card(c, quickRect)
        val pad = 18f
        val slotW = (quickRect.width() - pad * 2f) / 4f
        val apps = state.apps.take(4)
        for (i in apps.indices) {
            val cx = quickRect.left + pad + slotW * (i + 0.5f)
            val tile = Ui.rect(cx - 21f, 841f, cx + 21f, 883f)
            AppIcons.draw(c, tile, apps[i], i)
            Ui.text(c, Ui.fitText(apps[i].name, 17f, slotW - 4f), cx, 904f, 17f, p.text, align = Ui.Align.CENTER)
        }
    }

    // ---------------------------------------------------------------- 卡片：音乐

    private fun drawMusicCard(c: Canvas) {
        val p = Skin.pal
        val m = state.media
        val t = m.track
        Ui.card(c, musicRect)

        // 来源行
        val srcX = musicRect.left + 22f
        val srcY = 823f
        Ui.fillRound(c, Ui.rect(srcX, srcY - 8f, srcX + 16f, srcY + 8f), 4f, 0xFFE5352B.toInt())
        Ui.circle(c, srcX + 5.4f, srcY + 6.2f, 2.2f, 0xFFFFFFFF.toInt())
        Ui.line(c, srcX + 7f, srcY + 5.5f, srcX + 7f, srcY - 4.5f, 0xFFFFFFFF.toInt(), 1.6f)
        Ui.line(c, srcX + 7f, srcY - 4.5f, srcX + 11.5f, srcY - 3f, 0xFFFFFFFF.toInt(), 1.6f)
        Ui.text(c, m.source, srcX + 24f, srcY, 17f, p.text)
        val srcW = Ui.textWidth(m.source, 17f)
        chevron(c, srcX + 24f + srcW + 11f, srcY, p.textDim)

        // 封面
        val cover = Ui.rect(musicRect.left + 44f, 842f, musicRect.left + 44f + 92f, 934f)
        drawAlbumArt(c, cover, t.title)

        // 歌名 / 歌手
        val textX = cover.right + 14f
        val maxW = heartCx - 26f - textX
        Ui.text(c, Ui.fitText(t.title, 24f, maxW, bold = true), textX, 858f, 24f, p.text, bold = true)
        Ui.text(c, Ui.fitText(t.artist, 18f, maxW), textX, 894f, 18f, p.textDim)

        // 收藏心形 + 播放圆环
        Icons.draw(c, Icons.Kind.HEART, heartCx, heartCy, 34f, if (favorite) p.danger else Ui.withAlpha(p.text, 0xCC), filled = favorite)
        Ui.circle(c, playCx, playCy, playR, Ui.withAlpha(p.text, if (p.dark) 0x14 else 0x0F))
        Ui.ring(c, playCx, playCy, playR, Ui.withAlpha(p.text, 0xE6), 2.2f)
        Icons.draw(c, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, playCx + (if (m.playing) 0f else 2f), playCy, 22f, p.text)
    }

    private fun chevron(c: Canvas, cx: Float, cy: Float, color: Int) {
        Ui.strokePath(c, color, 2f) { path ->
            path.moveTo(cx - 4.5f, cy - 3f)
            path.lineTo(cx, cy + 2.5f)
            path.lineTo(cx + 4.5f, cy - 3f)
        }
    }

    private fun drawAlbumArt(c: Canvas, r: RectF, title: String) {
        c.save()
        val clip = Path().apply { addRoundRect(r, 14f, 14f, Path.Direction.CW) }
        c.clipPath(clip)
        val artwork = state.media.artwork as? Bitmap
        if (artwork != null) {
            c.drawBitmap(artwork, null, r, null)
        } else {
            Ui.fillGradientRound(c, r, 0f, 0xFFE9B37C.toInt(), 0xFFB9637F.toInt())
            Ui.circle(c, r.left + r.width() * 0.7f, r.top + r.height() * 0.32f, r.width() * 0.2f, 0x99FFE7B0.toInt())
            Ui.fillPath(c, 0x2E5A2340) { p ->
                p.moveTo(r.left, r.bottom)
                p.lineTo(r.left + r.width() * 0.33f, r.bottom - r.height() * 0.3f)
                p.lineTo(r.left + r.width() * 0.56f, r.bottom - r.height() * 0.14f)
                p.lineTo(r.left + r.width() * 0.72f, r.bottom - r.height() * 0.32f)
                p.lineTo(r.right, r.bottom - r.height() * 0.15f)
                p.lineTo(r.right, r.bottom)
                p.close()
            }
            Ui.text(c, title.take(1), r.centerX(), r.centerY() + 4f, 34f, 0xF2FFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        }
        c.restore()
        Ui.strokeRound(c, r, 14f, Ui.withAlpha(0xFFFFFFFF.toInt(), 0x2E), 1.2f)
    }

    // ---------------------------------------------------------------- 卡片：快捷车控

    private fun drawClimateCard(c: Canvas) {
        val p = Skin.pal
        val cl = state.climate
        Ui.card(c, climateRect)
        val pad = 14f
        val colW = (climateRect.width() - pad * 2f) / 3f
        val cx0 = climateRect.left + pad + colW * 0.5f
        val centers = floatArrayOf(cx0, cx0 + colW, cx0 + colW * 2f)

        val heat = if (cl.power) cl.driverHeat else 0
        Icons.draw(c, Icons.Kind.SEAT_HEAT, centers[0], 858f, 36f, if (heat > 0) p.warn else p.text)
        Ui.text(c, "主驾加热", centers[0], 892f, 17f, p.text, align = Ui.Align.CENTER)
        dashes(c, centers[0], 916f, heat, p.warn)

        val vent = if (cl.power) cl.driverVent else 0
        Icons.draw(c, Icons.Kind.SEAT_VENT, centers[1], 858f, 36f, if (vent > 0) p.accentLight else p.text)
        Ui.text(c, "主驾通风", centers[1], 892f, 17f, p.text, align = Ui.Align.CENTER)
        dashes(c, centers[1], 916f, vent, p.accentLight)

        val maxFan = cl.power && cl.fan >= ClimateState.FAN_MAX
        Icons.draw(c, Icons.Kind.SWIRL, centers[2], 858f, 36f, if (maxFan) p.accentLight else p.text)
        Ui.text(c, "最大风量", centers[2], 892f, 17f, p.text, align = Ui.Align.CENTER)
        dashes(c, centers[2], 916f, if (maxFan) 3 else 0, p.accentLight)
    }

    private fun dashes(c: Canvas, cx: Float, y: Float, activeCount: Int, activeColor: Int) {
        val p = Skin.pal
        val w = 12f
        val gap = 5f
        val start = cx - (w * 3f + gap * 2f) / 2f
        for (i in 0 until 3) {
            val l = start + i * (w + gap)
            Ui.fillRound(c, Ui.rect(l, y - 1.75f, l + w, y + 1.75f), 1.75f, if (i < activeCount) activeColor else Ui.withAlpha(p.text, 0x3D))
        }
    }

    // ---------------------------------------------------------------- 卡片：胎压

    private fun drawTireCard(c: Canvas) {
        val v = state.vehicle
        Ui.card(c, tireRect)
        CarTop.draw(c, 1390f, 881f, 140f, 58f, horizontal = true)
        val left = tireRect.left + 22f
        val right = tireRect.right - 22f
        tireValue(c, v.tiresKpa.getOrElse(0) { 0 }, left, 838f, false)
        tireValue(c, v.tiresKpa.getOrElse(1) { 0 }, right, 838f, true)
        tireValue(c, v.tiresKpa.getOrElse(2) { 0 }, left, 920f, false)
        tireValue(c, v.tiresKpa.getOrElse(3) { 0 }, right, 920f, true)
    }

    private fun tireValue(c: Canvas, kpa: Int, x: Float, cy: Float, alignRight: Boolean) {
        val p = Skin.pal
        val value = "$kpa"
        val vw = Ui.textWidth(value, 32f, bold = true)
        val uw = Ui.textWidth("kPa", 13f)
        if (!alignRight) {
            Ui.text(c, value, x, cy, 32f, p.text, bold = true)
            Ui.text(c, "kPa", x + vw + 4f, cy + 8f, 13f, p.textDim)
        } else {
            Ui.text(c, "kPa", x, cy + 8f, 13f, p.textDim, align = Ui.Align.RIGHT)
            Ui.text(c, value, x - uw - 4f, cy, 32f, p.text, bold = true, align = Ui.Align.RIGHT)
        }
    }

    // ---------------------------------------------------------------- 卡片：续航

    private fun drawRangeCard(c: Canvas) {
        val p = Skin.pal
        val v = state.vehicle
        Ui.card(c, rangeRect)
        val x = rangeRect.left + 22f
        val innerW = rangeRect.width() - 44f
        Ui.text(c, "续航", x, 830f, 18f, p.textDim)

        val value = "${v.rangeKm}"
        val vw = Ui.textWidth(value, 54f, bold = true)
        Ui.text(c, value, x, 885f, 54f, p.text, bold = true)
        Ui.text(c, "km", x + vw + 8f, 896f, 17f, p.textDim)

        val track = Ui.rect(x, 906f, x + innerW, 914f)
        Ui.fillRound(c, track, 4f, Ui.withAlpha(p.text, 0x1F))
        val ratio = v.fuelPct.coerceIn(0, 100) / 100f
        if (ratio > 0f) Ui.fillRound(c, Ui.rect(x, 906f, x + innerW * ratio, 914f), 4f, p.accent)

        val footer = String.format(Locale.US, "燃料剩余 · %.1f L · %d%%", v.fuelL, v.fuelPct)
        Ui.text(c, footer, x, 930f, 16f, p.textDim)
    }

    // ---------------------------------------------------------------- 交互

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 24f && abs(event.y - downY) < 24f) {
                    handleTap(event.x, event.y)
                }
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        val pdx = x - playCx
        val pdy = y - playCy
        if (pdx * pdx + pdy * pdy <= 34f * 34f) {
            onPlayPause?.invoke()
            return
        }
        if (abs(x - heartCx) <= 24f && abs(y - heartCy) <= 22f) {
            favorite = !favorite
            invalidate()
            return
        }
        if (quickRect.contains(x, y)) {
            val pad = 18f
            val slotW = (quickRect.width() - pad * 2f) / 4f
            val idx = ((x - quickRect.left - pad) / slotW).toInt().coerceIn(0, 3)
            state.apps.getOrNull(idx)?.let { onQuickApp?.invoke(it) }
            return
        }
        if (climateRect.contains(x, y)) {
            val pad = 14f
            val colW = (climateRect.width() - pad * 2f) / 3f
            val col = ((x - climateRect.left - pad) / colW).toInt().coerceIn(0, 2)
            val cl = state.climate
            state.climate = when (col) {
                0 -> cl.cycleDriverHeat()
                1 -> cl.cycleDriverVent()
                else -> if (cl.power && cl.fan >= ClimateState.FAN_MAX) cl.setFan(ClimateState.FAN_DEFAULT) else cl.setFan(ClimateState.FAN_MAX)
            }
            onClimateChanged?.invoke()
            invalidate()
        }
    }
}
