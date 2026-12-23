package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.CardLayout
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.Skin
import com.e03.launcher.core.TripLedger
import com.e03.launcher.core.TripLedgerStore
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.CarTop
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * 第一页（对照参考图一 LynkDesk 主场景）：中央日期 / 大时钟 / 三行逐字高亮歌词，右上天气；
 * 底部卡片行按 [CardLayout.Preset] 4 套固定方案排布（经典五卡 / 右侧竖排 / 双卡大组件 / 隐藏卡片）。
 */
class ScenePage(context: Context, private val state: DeskState) : View(context) {
    var onPlayPause: (() -> Unit)? = null
    var onClimateChanged: (() -> Unit)? = null
    var onRange: (() -> Unit)? = null
    var onQuickApp: ((InstalledApp) -> Unit)? = null
    var onQuickToggleEdit: (() -> Unit)? = null
    var onQuickPick: ((Int) -> Unit)? = null
    var onQuickSwap: ((Int, Int) -> Unit)? = null
    var onOpenPlayer: (() -> Unit)? = null
    /** 音乐卡左上角「来源 ⌄」点击：直接弹出音乐来源/播放器选择器。 */
    var onPickSource: (() -> Unit)? = null
    var lyricEnabled = true
    var lyricScale = 1f

    /** 首页左下快捷应用卡 4 格（null = 空槽，显示「添加」）。 */
    var quickApps: List<InstalledApp?> = emptyList()
        set(value) {
            field = value.map { app ->
                app?.copy(icon = app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon)
            }
            invalidate()
        }

    /** 快捷应用卡编辑态：点格子从全部应用选择，拖动格子交换位置。 */
    var quickEditing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val rowLeft = 48f
    private val rowRight = 1872f
    private val rowGap = CardLayout.ROW_GAP
    private val cardTop = 804f
    private val cardBottom = 948f
    private var cardRects = layoutRects(CardLayout.DEFAULT)
    private var verticalLayout = CardLayout.isVertical(CardLayout.DEFAULT)
    private val sourcePill = RectF()
    private val heart = PointF()
    private val play = PointF()
    private val albumClip = Path()

    private var favorite = false
    private var downX = 0f
    private var downY = 0f
    private var quickTouchMode = 0
    private var quickDownSlot = -1
    private var quickTargetSlot = -1
    private var quickDrag = false
    private var quickLastX = 0f
    private var quickLastY = 0f
    private val dateFormat = SimpleDateFormat("yyyy年M月d日 · EEEE", Locale.CHINA)
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    /** 快捷应用卡矩形（设计坐标），供 LauncherView 在编辑/拖拽时屏蔽翻页手势。 */
    fun quickCardRect(): RectF? = cardRects[CardLayout.QUICK]

    fun setCardLayout(preset: CardLayout.Preset) {
        verticalLayout = CardLayout.isVertical(preset)
        cardRects = layoutRects(preset)
        invalidate()
    }

    private fun layoutRects(preset: CardLayout.Preset): Map<String, RectF> {
        val row = CardLayout.widths(preset)
        val map = LinkedHashMap<String, RectF>()
        if (CardLayout.isVertical(preset)) {
            val cardH = cardBottom - cardTop
            val totalH = row.size * cardH + rowGap * (row.size - 1).coerceAtLeast(0)
            var y = cardBottom - totalH
            for ((id, w) in row) {
                map[id] = Ui.rect(rowRight - w, y, rowRight, y + cardH)
                y += cardH + rowGap
            }
            return map
        }
        var x = rowLeft
        for ((id, w) in row) {
            map[id] = Ui.rect(x, cardTop, x + w, cardBottom)
            x += w + rowGap
        }
        return map
    }

    override fun onDraw(canvas: Canvas) {
        drawClockBlock(canvas)
        drawWeatherBlock(canvas)
        for ((id, r) in cardRects) {
            when (id) {
                CardLayout.QUICK -> drawQuickCard(canvas, r)
                CardLayout.MUSIC -> drawMusicCard(canvas, r)
                CardLayout.CLIMATE -> drawClimateCard(canvas, r)
                CardLayout.TIRE -> drawTireCard(canvas, r)
                CardLayout.RANGE -> drawRangeCard(canvas, r)
            }
        }
    }

    // ---------------------------------------------------------------- 中央：日期 / 时钟 / 歌词

    private var clockMinute = -1L
    private var dateText = ""
    private var timeText = ""

    private fun drawClockBlock(c: Canvas) {
        val p = Skin.pal
        val minute = System.currentTimeMillis() / 60000L
        if (clockMinute != minute) {
            clockMinute = minute
            val now = Date(minute * 60000L)
            dateText = dateFormat.format(now)
            timeText = timeFormat.format(now)
        }
        Ui.text(c, dateText, 960f, 104f, 25f, Ui.withAlpha(p.text, if (p.dark) 0xD9 else 0xCC), align = Ui.Align.CENTER)
        Ui.text(c, timeText, 960f, 208f, 122f, p.text, bold = true, align = Ui.Align.CENTER)

        val m = state.media
        val timeline = m.lyrics
        if (timeline != null) {
            if (!lyricEnabled) return
            val idx = m.lyricIndex
            if (idx < 0) {
                Ui.text(c, if (m.lyricPending) "歌词加载中…" else "暂无歌词", 960f, 484f, 28f, p.textDim, align = Ui.Align.CENTER)
                return
            }
            val scale = lyricScale.coerceIn(0.7f, 1.4f)
            val neighborColor = Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99)
            // 右侧竖排时卡片占据右侧 1472..1872，歌词收窄居中避免压到卡片
            val lyricMaxW = if (verticalLayout) 980f else 1300f
            val prev = Ui.fitText(timeline.prev(idx), 30f * scale, lyricMaxW - 100f)
            val current = Ui.fitText(timeline.current(idx), 42f * scale, lyricMaxW, bold = true)
            val next = Ui.fitText(timeline.next(idx), 30f * scale, lyricMaxW - 100f)
            Ui.text(c, prev, 960f, 404f, 30f * scale, neighborColor, align = Ui.Align.CENTER)
            val size = 42f * scale
            val fullW = Ui.textWidth(current, size, bold = true)
            val left = 960f - fullW / 2f
            Ui.text(c, current, 960f, 488f, size, p.text, bold = true, align = Ui.Align.CENTER)
            if (m.lyricWipe > 0f) {
                c.save()
                c.clipRect(left, 454f, left + fullW * m.lyricWipe, 524f)
                Ui.text(c, current, 960f, 488f, size, p.accentLight, bold = true, align = Ui.Align.CENTER)
                c.restore()
            }
            Ui.text(c, next, 960f, 572f, 30f * scale, neighborColor, align = Ui.Align.CENTER)
            return
        }
        // 没有真实会话 / 没有真实歌词时不再画模拟歌词
        if (!m.real || !m.hasTrack) return
        if (lyricEnabled) {
            Ui.text(c, if (m.lyricPending) "歌词加载中…" else "暂无歌词", 960f, 484f, 28f, p.textDim, align = Ui.Align.CENTER)
        }
    }

    // ---------------------------------------------------------------- 右上：天气

    private fun drawWeatherBlock(c: Canvas) {
        val p = Skin.pal
        val w = state.weather
        val right = 1872f
        Ui.text(c, "${w.tempC}", 1842f, 114f, 96f, p.text, bold = true, align = Ui.Align.RIGHT)
        Ui.ring(c, 1862f, 86f, 6.5f, p.text, 2.6f)

        val detail = "${w.city} · ${w.condition} · ${w.airQuality}"
        val detailW = Ui.textWidth(detail, 22f)
        Ui.text(c, detail, right, 182f, 22f, Ui.withAlpha(p.text, if (p.dark) 0xCC else 0xC8), align = Ui.Align.RIGHT)
        Icons.draw(c, Icons.Kind.SUN, right - detailW - 20f, 182f, 22f, Ui.withAlpha(p.text, if (p.dark) 0xCC else 0xC8))
        Ui.text(c, "海拔 ${w.altitudeM}m", right, 216f, 20f, Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99), align = Ui.Align.RIGHT)
    }

    // ---------------------------------------------------------------- 卡片：快捷应用

    private fun quickEditRect(r: RectF): RectF = Ui.rect(r.right - 70f, r.top + 12f, r.right - 14f, r.top + 40f)

    private fun quickSlotAt(r: RectF, x: Float, y: Float): Int {
        if (!r.contains(x, y) || y < r.top + 42f) return -1
        val pad = 16f
        val slotW = (r.width() - pad * 2f) / 4f
        return ((x - r.left - pad) / slotW).toInt().coerceIn(0, 3)
    }

    private fun drawQuickIcon(c: Canvas, tile: RectF, app: InstalledApp, index: Int) {
        val drawable = app.icon
        if (drawable != null) {
            drawable.setBounds(tile.left.toInt(), tile.top.toInt(), tile.right.toInt(), tile.bottom.toInt())
            drawable.draw(c)
        } else {
            AppIcons.draw(c, tile, AppItem(app.label, app.pkg.hashCode()), index)
        }
    }

    private fun drawQuickCard(c: Canvas, r: RectF) {
        val p = Skin.pal
        Ui.card(c, r)
        val pad = 16f
        val slotW = (r.width() - pad * 2f) / 4f
        // iOS 小组件头部：标题与编辑胶囊各占一头，图标行从头部下方开始，互不遮挡
        Ui.text(c, "快捷应用", r.left + 18f, r.top + 25f, 15f, p.textDim, bold = true)
        val editRect = quickEditRect(r)
        Ui.fillRound(c, editRect, editRect.height() / 2f, if (quickEditing) p.accent else Ui.withAlpha(p.text, if (p.dark) 0x1F else 0x14))
        Ui.text(c, if (quickEditing) "完成" else "编辑", editRect.centerX(), editRect.centerY(), 14f, if (quickEditing) p.accentInk else p.text, bold = true, align = Ui.Align.CENTER)
        for (i in 0 until 4) {
            val cx = r.left + pad + slotW * (i + 0.5f)
            val app = quickApps.getOrNull(i)
            val dragging = quickEditing && quickDrag && quickDownSlot == i
            val target = quickEditing && quickDrag && quickTargetSlot == i && quickTargetSlot != quickDownSlot
            if (quickEditing) {
                val box = Ui.rect(cx - slotW * 0.46f, r.top + 44f, cx + slotW * 0.46f, r.bottom - 10f)
                Ui.fillRound(c, box, 16f, if (target) p.accentSoft else Ui.withAlpha(p.text, 0x12))
                if (target) Ui.strokeRound(c, box, 16f, p.accent, 1.6f)
            }
            val tile = Ui.rect(cx - 19f, r.top + 48f, cx + 19f, r.top + 86f)
            if (app != null) {
                if (!dragging) {
                    drawQuickIcon(c, tile, app, i)
                    Ui.text(c, Ui.fitText(app.label, 15f, slotW - 4f), cx, r.top + 108f, 15f, p.text, align = Ui.Align.CENTER)
                }
            } else {
                Ui.fillRound(c, tile, 12f, Ui.withAlpha(p.text, 0x14))
                Ui.strokeRound(c, tile, 12f, p.stroke, 1.2f)
                Icons.draw(c, Icons.Kind.PLUS, cx, tile.centerY(), 18f, p.textDim)
                Ui.text(c, "添加", cx, r.top + 108f, 15f, p.textDim, align = Ui.Align.CENTER)
            }
        }
        if (quickEditing && quickDrag && quickDownSlot in 0..3) {
            val app = quickApps.getOrNull(quickDownSlot)
            Ui.fillRound(c, Ui.rect(quickLastX - 28f, quickLastY - 28f, quickLastX + 28f, quickLastY + 28f), 16f, Ui.withAlpha(p.surface, 0xF2))
            Ui.strokeRound(c, Ui.rect(quickLastX - 28f, quickLastY - 28f, quickLastX + 28f, quickLastY + 28f), 16f, p.stroke, 1.2f)
            val tile = Ui.rect(quickLastX - 21f, quickLastY - 21f, quickLastX + 21f, quickLastY + 21f)
            if (app != null) drawQuickIcon(c, tile, app, quickDownSlot) else Icons.draw(c, Icons.Kind.PLUS, quickLastX, quickLastY, 22f, p.text)
        }
    }

    // ---------------------------------------------------------------- 卡片：音乐

    private fun musicWide(r: RectF): Boolean = r.width() > 700f

    private fun drawMusicCard(c: Canvas, r: RectF) {
        val p = Skin.pal
        val m = state.media
        val t = m.track
        val wide = musicWide(r)
        Ui.card(c, r)

        // 顶部来源胶囊（可点击切源）
        val srcX = r.left + if (wide) 154f else 20f
        val srcY = r.top + if (wide) 34f else 26f
        val sourceText = Ui.fitText(m.source, 16f, if (wide) 360f else r.width() - 150f, bold = true)
        val srcW = Ui.textWidth(sourceText, 16f, bold = true)
        sourcePill.set(srcX - 8f, srcY - 16f, srcX + 24f + srcW + 28f, srcY + 16f)
        Ui.fillRound(c, sourcePill, 16f, Ui.withAlpha(p.text, if (p.dark) 0x1C else 0x10))
        Ui.fillRound(c, Ui.rect(srcX, srcY - 8f, srcX + 16f, srcY + 8f), 4.5f, 0xFFE5352B.toInt())
        Ui.circle(c, srcX + 5.4f, srcY + 6.2f, 2.2f, 0xFFFFFFFF.toInt())
        Ui.line(c, srcX + 7f, srcY + 5.5f, srcX + 7f, srcY - 4.5f, 0xFFFFFFFF.toInt(), 1.6f)
        Ui.line(c, srcX + 7f, srcY - 4.5f, srcX + 11.5f, srcY - 3f, 0xFFFFFFFF.toInt(), 1.6f)
        Ui.text(c, sourceText, srcX + 24f, srcY, 16f, p.text, bold = true)
        chevron(c, srcX + 24f + srcW + 11f, srcY, p.textDim)

        val cover = if (wide) {
            Ui.rect(r.left + 24f, r.top + 20f, r.left + 128f, r.top + 124f)
        } else {
            Ui.rect(r.left + 20f, r.top + 46f, r.left + 104f, r.top + 130f)
        }
        drawAlbumArt(c, cover, t.title)

        // 经典卡右侧竖排，宽卡横排。点击沿用实际绘制的中心点。
        heart.set(r.right - (if (wide) 160f else 44f), r.top + (if (wide) 72f else 26f))
        play.set(r.right - (if (wide) 76f else 44f), r.top + (if (wide) 72f else 94f))
        val heartR = if (wide) 24f else 18f
        val playR = if (wide) 32f else 24f
        val textX = cover.right + if (wide) 26f else 14f
        val textRight = if (wide) heart.x - 36f else play.x - 44f
        val maxW = textRight - textX
        val title = if (m.hasTrack) t.title else "暂无播放"
        val subtitle = if (m.hasTrack) t.artist else "点击打开"
        val titleSize = if (wide) 30f else 23f
        val subSize = if (wide) 18f else 17f
        val titleY = r.top + if (wide) 84f else 70f
        val subY = r.top + if (wide) 112f else 102f
        Ui.text(c, Ui.fitText(title, titleSize, maxW, bold = m.hasTrack), textX, titleY, titleSize, if (m.hasTrack) p.text else p.textDim, bold = m.hasTrack)
        Ui.text(c, Ui.fitText(subtitle, subSize, maxW), textX, subY, subSize, p.textDim)
        if (wide) {
            // 大卡补一条播放进度（仅展示，不拦截触摸）
            val barLeft = textX
            val barRight = (r.right - 240f).coerceAtLeast(barLeft + 120f)
            val bar = Ui.rect(barLeft, r.top + 128f, barRight, r.top + 132f)
            Ui.fillRound(c, bar, 2f, Ui.withAlpha(p.text, 0x24))
            val dur = t.durationMs
            val ratio = if (m.hasTrack && dur > 0L) (m.positionMs.toFloat() / dur).coerceIn(0f, 1f) else 0f
            if (ratio > 0f) {
                Ui.fillRound(c, Ui.rect(barLeft, bar.top, barLeft + (barRight - barLeft) * ratio, bar.bottom), 2f, p.accent)
            }
        }

        Ui.circle(c, heart.x, heart.y, heartR, Ui.withAlpha(p.text, if (p.dark) 0x1F else 0x12))
        Ui.ring(c, heart.x, heart.y, heartR, p.stroke, 1f)
        Icons.draw(c, Icons.Kind.HEART, heart.x, heart.y, if (wide) 28f else 22f, if (favorite) p.danger else p.text, filled = favorite)
        Ui.circle(c, play.x, play.y, playR, p.accent)
        Ui.ring(c, play.x, play.y, playR, Ui.withAlpha(0xFFFFFFFF.toInt(), 0x2E), 1.2f)
        Icons.draw(c, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, play.x + (if (m.playing) 0f else 2f), play.y, if (wide) 26f else 20f, p.accentInk)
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
        albumClip.rewind()
        albumClip.addRoundRect(r, 18f, 18f, Path.Direction.CW)
        c.clipPath(albumClip)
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
        Ui.strokeRound(c, r, 18f, Ui.withAlpha(0xFFFFFFFF.toInt(), 0x2E), 1.2f)
    }

    // ---------------------------------------------------------------- 卡片：快捷车控

    private fun climateWide(r: RectF): Boolean = r.width() > 600f

    private fun drawClimateCard(c: Canvas, r: RectF) {
        val p = Skin.pal
        val cl = state.climate
        val wide = climateWide(r)
        Ui.card(c, r)
        Ui.text(c, "座舱舒适", r.left + 18f, r.top + 25f, if (wide) 17f else 15f, p.textDim, bold = true)
        val pad = if (wide) 40f else 16f
        val colW = (r.width() - pad * 2f) / 3f
        val cx0 = r.left + pad + colW * 0.5f
        val centers = floatArrayOf(cx0, cx0 + colW, cx0 + colW * 2f)
        val cy = r.top + if (wide) 64f else 68f
        val radius = if (wide) 32f else 24f
        val iconSize = if (wide) 30f else 24f
        val labelSize = if (wide) 18f else 15f
        val labelY = r.top + if (wide) 108f else 106f
        val dashY = r.top + if (wide) 130f else 124f

        val heat = if (cl.power) cl.driverHeat else 0
        controlDisc(c, centers[0], cy, Icons.Kind.SEAT_HEAT, heat > 0, p.warn, radius, iconSize)
        Ui.text(c, "主驾加热", centers[0], labelY, labelSize, p.text, align = Ui.Align.CENTER)
        dashes(c, centers[0], dashY, heat, p.warn, wide)

        val vent = if (cl.power) cl.driverVent else 0
        controlDisc(c, centers[1], cy, Icons.Kind.SEAT_VENT, vent > 0, p.accentLight, radius, iconSize)
        Ui.text(c, "主驾通风", centers[1], labelY, labelSize, p.text, align = Ui.Align.CENTER)
        dashes(c, centers[1], dashY, vent, p.accentLight, wide)

        val maxFan = cl.power && cl.fan >= ClimateState.FAN_MAX
        controlDisc(c, centers[2], cy, Icons.Kind.SWIRL, maxFan, p.accentLight, radius, iconSize)
        Ui.text(c, "最大风量", centers[2], labelY, labelSize, p.text, align = Ui.Align.CENTER)
        dashes(c, centers[2], dashY, if (maxFan) 3 else 0, p.accentLight, wide)
    }

    private fun controlDisc(
        c: Canvas,
        cx: Float,
        cy: Float,
        kind: Icons.Kind,
        active: Boolean,
        activeColor: Int,
        radius: Float = 24f,
        iconSize: Float = 24f,
    ) {
        val p = Skin.pal
        Ui.circle(c, cx, cy, radius, if (active) p.accentSoft else Ui.withAlpha(p.text, if (p.dark) 0x1C else 0x10))
        Ui.ring(c, cx, cy, radius, if (active) Ui.withAlpha(activeColor, 0xAA) else p.stroke, 1.4f)
        Icons.draw(c, kind, cx, cy, iconSize, if (active) activeColor else p.text)
    }

    private fun dashes(c: Canvas, cx: Float, y: Float, activeCount: Int, activeColor: Int, wide: Boolean = false) {
        val p = Skin.pal
        val w = if (wide) 16f else 12f
        val gap = if (wide) 6f else 5f
        val h = if (wide) 4.4f else 3.5f
        val start = cx - (w * 3f + gap * 2f) / 2f
        for (i in 0 until 3) {
            val l = start + i * (w + gap)
            Ui.fillRound(c, Ui.rect(l, y - h / 2f, l + w, y + h / 2f), h / 2f, if (i < activeCount) activeColor else Ui.withAlpha(p.text, 0x3D))
        }
    }

    // ---------------------------------------------------------------- 卡片：胎压

    private fun drawTireCard(c: Canvas, r: RectF) {
        val p = Skin.pal
        val v = state.vehicle
        val ink = if (state.vehicleReal) p.text else p.textDim
        Ui.card(c, r)
        Ui.text(c, "胎压监测", r.left + 18f, r.top + 25f, 15f, p.textDim, bold = true)
        if (!state.vehicleReal) {
            val badge = Ui.rect(r.right - 96f, r.top + 12f, r.right - 14f, r.top + 38f)
            Ui.fillRound(c, badge, 13f, Ui.withAlpha(p.text, if (p.dark) 0x1C else 0x10))
            Ui.text(c, "未连接 ›", badge.centerX(), badge.centerY(), 13f, p.textDim, align = Ui.Align.CENTER)
        } else {
            val read = (0..3).count { (v.tiresKpa.getOrNull(it) ?: 0) > 0 }
            val warn = (0..3).any { (v.tireWarnings.getOrNull(it) ?: 0) != 0 }
            val status = when {
                warn -> "胎压异常"
                read == 4 -> "胎压正常"
                read > 0 -> "读数不全"
                else -> "暂无读数"
            }
            val color = when {
                warn -> p.danger
                read == 4 -> p.ok
                else -> p.textDim
            }
            Ui.text(c, status, r.right - 14f, r.top + 25f, 13f, color, bold = true, align = Ui.Align.RIGHT)
        }
        CarTop.draw(c, r.centerX(), r.top + 86f, 120f, 50f, horizontal = true)
        val left = r.left + 20f
        val right = r.right - 20f
        fun warnAt(i: Int) = if (state.vehicleReal) v.tireWarnings.getOrNull(i) ?: 0 else 0
        tireValue(c, v.tiresKpa.getOrNull(0).takeIf { state.vehicleReal }, left, r.top + 58f, false, ink, warnAt(0))
        tireValue(c, v.tiresKpa.getOrNull(1).takeIf { state.vehicleReal }, right, r.top + 58f, true, ink, warnAt(1))
        tireValue(c, v.tiresKpa.getOrNull(2).takeIf { state.vehicleReal }, left, r.top + 122f, false, ink, warnAt(2))
        tireValue(c, v.tiresKpa.getOrNull(3).takeIf { state.vehicleReal }, right, r.top + 122f, true, ink, warnAt(3))
    }

    private fun tireValue(c: Canvas, kpa: Int?, x: Float, cy: Float, alignRight: Boolean, ink: Int, warning: Int = 0) {
        val p = Skin.pal
        val value = kpa?.takeIf { it > 0 }?.toString() ?: "—"
        val color = when (warning) {
            1 -> p.warn
            2, 3 -> p.danger
            else -> ink
        }
        val unitColor = if (warning == 0) p.textDim else color
        val vw = Ui.textWidth(value, 28f, bold = true)
        val uw = Ui.textWidth("kPa", 12f)
        if (!alignRight) {
            Ui.text(c, value, x, cy, 28f, color, bold = true)
            Ui.text(c, "kPa", x + vw + 4f, cy + 7f, 12f, unitColor)
        } else {
            Ui.text(c, "kPa", x, cy + 7f, 12f, unitColor, align = Ui.Align.RIGHT)
            Ui.text(c, value, x - uw - 4f, cy, 28f, color, bold = true, align = Ui.Align.RIGHT)
        }
    }

    // ---------------------------------------------------------------- 卡片：续航

    private fun drawRangeCard(c: Canvas, r: RectF) {
        val p = Skin.pal
        val v = state.vehicle
        val ink = if (state.vehicleReal) p.text else p.textDim
        Ui.card(c, r)
        val x = r.left + 20f
        val innerW = r.width() - 40f
        Ui.text(c, "续航", x, r.top + 25f, 15f, p.textDim, bold = true)
        if (!state.vehicleReal) {
            val badge = Ui.rect(r.right - 86f, r.top + 12f, r.right - 14f, r.top + 38f)
            Ui.fillRound(c, badge, 13f, Ui.withAlpha(p.text, if (p.dark) 0x1C else 0x10))
            Ui.text(c, "未连接", badge.centerX(), badge.centerY(), 13f, p.textDim, align = Ui.Align.CENTER)
        }

        val value = v.rangeKm?.toString() ?: "—"
        val vw = Ui.textWidth(value, 50f, bold = true)
        Ui.text(c, value, x, r.top + 74f, 50f, ink, bold = true)
        Ui.text(c, "km", x + vw + 8f, r.top + 82f, 15f, p.textDim)

        val track = Ui.rect(x, r.top + 102f, x + innerW, r.top + 110f)
        Ui.fillRound(c, track, 4f, Ui.withAlpha(p.text, 0x1F))
        val ratio = (v.fuelPct ?: 0) / 100f
        if (ratio > 0f) {
            Ui.fillRound(c, Ui.rect(x, r.top + 102f, x + innerW * ratio, r.top + 110f), 4f, p.accent)
            Ui.circle(c, (x + innerW * ratio).coerceIn(x + 4f, x + innerW - 4f), r.top + 106f, 4.5f, 0xFFFFFFFF.toInt())
        }

        // 本段行程：仅实车 + TripLedger 活动行程；费用为估算（约 ¥）
        val footer = rangeCardFooter(innerW)
        Ui.text(c, footer, x, r.top + 127f, 15f, p.textDim)
    }

    /** 续航卡脚注：有活动行程显示本段 km / 约 ¥；否则油量% + 入口。 */
    private fun rangeCardFooter(innerW: Float): String {
        if (state.vehicleReal) {
            val trip = TripLedgerStore.get(context).currentTrip()
            if (trip != null && trip.km >= TripLedger.MIN_TRIP_KM) {
                val cost = "约 ¥%.0f".format(Locale.US, trip.costYuan)
                return Ui.fitText("本段 %.1f km · %s  ›".format(Locale.US, trip.km, cost), 15f, innerW)
            }
        }
        val base = state.vehicle.fuelPct?.let { "剩余 $it% · 车况 · 加油 · 保养  ›" } ?: "车况 · 加油 · 保养  ›"
        return Ui.fitText(base, 15f, innerW)
    }

    // ---------------------------------------------------------------- 交互

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val quick = quickCardRect()
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                quickTouchMode = 0
                quickDownSlot = -1
                quickTargetSlot = -1
                quickDrag = false
                if (quick != null && quick.contains(event.x, event.y)) {
                    if (quickEditRect(quick).contains(event.x, event.y)) {
                        quickTouchMode = 3
                    } else {
                        val idx = quickSlotAt(quick, event.x, event.y)
                        if (idx >= 0) {
                            quickTouchMode = 1
                            quickDownSlot = idx
                            if (quickEditing) (parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (quickTouchMode == 1 && quickEditing) {
                    if (!quickDrag && abs(event.x - downX) + abs(event.y - downY) > 24f) {
                        quickDrag = true
                        (parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (quickDrag) {
                        quickLastX = event.x
                        quickLastY = event.y
                        quickTargetSlot = quick?.let { quickSlotAt(it, event.x, event.y) } ?: -1
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (quickTouchMode != 0) {
                    val moved = abs(event.x - downX) >= 24f || abs(event.y - downY) >= 24f
                    when (quickTouchMode) {
                        3 -> if (!moved) onQuickToggleEdit?.invoke()
                        1 -> {
                            if (quickDrag) {
                                val target = quick?.let { quickSlotAt(it, event.x, event.y) } ?: -1
                                if (target >= 0 && target != quickDownSlot) onQuickSwap?.invoke(quickDownSlot, target)
                            } else if (!moved) {
                                val slot = quickDownSlot
                                val app = quickApps.getOrNull(slot)
                                if (quickEditing || app == null) onQuickPick?.invoke(slot)
                                else onQuickApp?.invoke(app)
                            }
                        }
                    }
                    quickTouchMode = 0
                    quickDrag = false
                    quickDownSlot = -1
                    quickTargetSlot = -1
                    invalidate()
                    return true
                }
                if (abs(event.x - downX) < 24f && abs(event.y - downY) < 24f) {
                    handleTap(event.x, event.y)
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                quickTouchMode = 0
                quickDrag = false
                quickDownSlot = -1
                quickTargetSlot = -1
                invalidate()
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        if (cardRects[CardLayout.RANGE]?.contains(x, y) == true) {
            onRange?.invoke()
            return
        }
        cardRects[CardLayout.MUSIC]?.takeIf { it.contains(x, y) }?.let { r ->
            if (sourcePill.contains(x, y)) {
                onPickSource?.invoke()
                return
            }
            val wide = musicWide(r)
            val playHit = if (wide) 44f else 34f
            val heartHit = if (wide) 30f else 24f
            val pdx = x - play.x
            val pdy = y - play.y
            if (pdx * pdx + pdy * pdy <= playHit * playHit) {
                onPlayPause?.invoke()
                return
            }
            if (abs(x - heart.x) <= heartHit && abs(y - heart.y) <= heartHit) {
                favorite = !favorite
                invalidate()
                return
            }
            // 空态：点卡片任意位置拉起播放器
            if (!state.media.hasTrack) {
                onOpenPlayer?.invoke()
                return
            }
        }
        cardRects[CardLayout.CLIMATE]?.let { r ->
            if (r.contains(x, y)) {
                val pad = if (climateWide(r)) 40f else 16f
                val colW = (r.width() - pad * 2f) / 3f
                val col = ((x - r.left - pad) / colW).toInt().coerceIn(0, 2)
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
}
