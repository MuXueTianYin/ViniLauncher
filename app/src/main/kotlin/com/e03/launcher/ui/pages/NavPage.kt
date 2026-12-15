package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.util.Locale
import kotlin.math.abs

/** 第二页：导航 + 媒体（对照 cardesk s02 设计：左大地图卡内嵌指令浮层与车道提示，右音乐播放器大卡）。 */
class NavPage(context: Context, private val state: DeskState) : View(context) {
    var onPlayPause: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onOpenMap: (() -> Unit)? = null
    var onOpenPlayer: (() -> Unit)? = null

    private val mapCard = Ui.rect(48f, 104f, 1268f, 948f)
    private val mapInner = Ui.rect(68f, 124f, 1248f, 928f)
    private val mediaCard = Ui.rect(1284f, 104f, 1872f, 948f)
    private val mapOpenRect = Ui.rect(112f, 252f, 352f, 300f)

    private val prevCx = 1440f
    private val playCx = 1578f
    private val nextCx = 1716f
    private val controlCy = 784f

    private var downX = 0f
    private var downY = 0f

    override fun onDraw(canvas: Canvas) {
        drawMapCard(canvas)
        drawMediaCard(canvas)
    }

    private fun drawMapCard(c: Canvas) {
        val p = Skin.pal
        Ui.card(c, mapCard, strong = true)

        c.save()
        val clip = Path().apply { addRoundRect(mapInner, 22f, 22f, Path.Direction.CW) }
        c.clipPath(clip)
        MockMap.draw(c, mapInner, route = state.navActive)
        c.restore()
        Ui.strokeRound(c, mapInner, 22f, p.stroke, 1.2f)

        if (!state.navActive) {
            // 没收到高德真实引导 → 明确「未在导航」，不再画假转向与假剩余里程
            val panel = Ui.rect(88f, 144f, 730f, 300f)
            Ui.card(c, panel, 24f, strong = true)
            Ui.text(c, "未在导航", 112f, 190f, 34f, p.text, bold = true)
            Ui.text(c, "打开高德地图开始导航后，这里会同步真实转向、剩余里程与到达时间。", 112f, 226f, 19f, p.textDim)
            Ui.pill(c, mapOpenRect, p.accentSoft, p.accent)
            Ui.text(c, "打开高德地图", mapOpenRect.centerX(), mapOpenRect.centerY(), 19f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            val simRect = Ui.rect(1116f, 854f, 1228f, 900f)
            Ui.pill(c, simRect, Ui.withAlpha(p.surface, 0xE6), p.stroke)
            Ui.text(c, "静态底图", simRect.centerX(), simRect.centerY(), 19f, p.textDim, align = Ui.Align.CENTER)
            return
        }

        // 下一步指令浮层
        val panel = Ui.rect(88f, 144f, 816f, 272f)
        Ui.card(c, panel, 24f, strong = true)
        Ui.fillRound(c, Ui.rect(104f, 160f, 184f, 240f), 18f, p.accent)
        Icons.draw(c, Icons.Kind.TURN_RIGHT, 144f, 200f, 50f, p.accentInk)
        Ui.text(c, state.nav.distanceText, 204f, 184f, 26f, p.textDim)
        Ui.text(c, Ui.fitText(state.nav.instruction, 40f, 590f, bold = true), 204f, 228f, 40f, p.text, bold = true)

        // 车道提示（右转走最右车道）
        val laneTop = 140f
        for (i in 0 until 3) {
            val left = 1016f + i * 76f
            val box = Ui.rect(left, laneTop, left + 64f, laneTop + 84f)
            val selected = i == 2
            Ui.fillRound(c, box, 16f, if (selected) p.accentSoft else Ui.withAlpha(p.surface, 0xF2))
            Ui.strokeRound(c, box, 16f, if (selected) p.accent else p.stroke, if (selected) 2.5f else 1.5f)
            val color = if (selected) p.accentLight else p.textDim
            if (selected) {
                Icons.draw(c, Icons.Kind.TURN_RIGHT, box.centerX(), box.centerY(), 36f, color)
            } else {
                val cx = box.centerX()
                val cy = box.centerY()
                Ui.line(c, cx, cy + 18f, cx, cy - 16f, color, 5f)
                Ui.strokePath(c, color, 5f) { path ->
                    path.moveTo(cx - 11f, cy - 4f)
                    path.lineTo(cx, cy - 17f)
                    path.lineTo(cx + 11f, cy - 4f)
                }
            }
        }

        // 底部信息胶囊
        val info = "剩余 ${state.nav.remainText} · ${state.nav.remainMin} 分钟 · ${state.nav.eta} 到达"
        val infoWidth = Ui.textWidth(info, 24f) + 52f
        val infoRect = Ui.rect(96f, 848f, 96f + infoWidth, 904f)
        Ui.pill(c, infoRect, Ui.withAlpha(p.surface, 0xF2), p.stroke)
        Ui.text(c, info, infoRect.left + 26f, infoRect.centerY(), 24f, p.text)

        val liveRect = Ui.rect(1116f, 854f, 1228f, 900f)
        Ui.pill(c, liveRect, Ui.withAlpha(p.surface, 0xE6), p.stroke)
        Ui.text(c, "高德实时", liveRect.centerX(), liveRect.centerY(), 17f, p.accentLight, bold = true, align = Ui.Align.CENTER)
    }

    private fun drawMediaCard(c: Canvas) {
        val p = Skin.pal
        val m = state.media
        val t = m.track
        Ui.card(c, mediaCard, strong = true)

        // 来源行
        val srcX = 1324f
        val srcY = 158f
        Ui.fillRound(c, Ui.rect(srcX, srcY - 9f, srcX + 18f, srcY + 9f), 4f, 0xFFE5352B.toInt())
        Ui.circle(c, srcX + 6f, srcY + 6.5f, 2.4f, 0xFFFFFFFF.toInt())
        Ui.line(c, srcX + 8f, srcY + 6f, srcX + 8f, srcY - 5f, 0xFFFFFFFF.toInt(), 1.8f)
        Ui.line(c, srcX + 8f, srcY - 5f, srcX + 13f, srcY - 3.5f, 0xFFFFFFFF.toInt(), 1.8f)
        Ui.text(c, m.source, srcX + 26f, srcY, 22f, p.text)
        val srcW = Ui.textWidth(m.source, 22f)
        Ui.strokePath(c, p.textDim, 2.4f) { path ->
            val cx = srcX + 26f + srcW + 14f
            path.moveTo(cx - 5f, srcY - 3.5f)
            path.lineTo(cx, srcY + 3f)
            path.lineTo(cx + 5f, srcY - 3.5f)
        }

        // 封面
        val cover = Ui.rect(1324f, 198f, 1474f, 348f)
        drawArt(c, cover, t.title)
        val title = if (m.hasTrack) t.title else "暂无播放"
        val artist = if (m.hasTrack) t.artist else "点击打开播放器"
        Ui.text(c, Ui.fitText(title, 38f, 352f, bold = m.hasTrack), 1496f, 242f, 38f, if (m.hasTrack) p.text else p.textDim, bold = m.hasTrack)
        Ui.text(c, Ui.fitText(artist, 24f, 352f), 1496f, 290f, 24f, p.textDim)
        Ui.text(c, if (m.real) "系统媒体会话 · 已连接" else "未连接播放器", 1496f, 332f, 18f, p.textDim)

        // 歌词（真实时间轴：上句 / 当前句 / 下句；无歌词时显示占位）
        val midX = mediaCard.centerX()
        val timeline = m.lyrics
        val idx = m.lyricIndex
        var prevText = ""
        var mainText = ""
        var nextText = ""
        var fraction = if (t.durationMs > 0L) (m.positionMs.toFloat() / t.durationMs).coerceIn(0f, 1f) else 0f
        if (timeline != null && idx >= 0) {
            prevText = timeline.prev(idx)
            mainText = timeline.current(idx)
            nextText = timeline.next(idx)
            fraction = m.lyricWipe
        } else if (m.real && m.hasTrack) {
            mainText = if (m.lyricPending) "歌词加载中…" else "暂无歌词"
            fraction = 0f
        }
        Ui.text(c, Ui.fitText(prevText, 26f, 500f), midX, 436f, 26f, Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99), align = Ui.Align.CENTER)
        val mainSize = 38f
        val shownMain = Ui.fitText(mainText, mainSize, 500f, bold = true)
        val fullW = Ui.textWidth(shownMain, mainSize, bold = true)
        Ui.text(c, shownMain, midX, 514f, mainSize, if (mainText == "暂无歌词" || mainText == "歌词加载中…") p.textDim else p.text, bold = mainText != "暂无歌词" && mainText != "歌词加载中…", align = Ui.Align.CENTER)
        if (fraction > 0f && mainText.isNotEmpty()) {
            c.save()
            c.clipRect(midX - fullW / 2f, 484f, midX - fullW / 2f + fullW * fraction, 546f)
            Ui.text(c, shownMain, midX, 514f, mainSize, p.accentLight, bold = true, align = Ui.Align.CENTER)
            c.restore()
        }
        if (nextText.isNotEmpty()) {
            Ui.text(c, Ui.fitText(nextText, 26f, 500f), midX, 576f, 26f, Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99), align = Ui.Align.CENTER)
        }

        // 进度条
        val bar = Ui.rect(1324f, 660f, 1832f, 668f)
        Ui.fillRound(c, bar, 4f, p.surfaceSoft)
        if (fraction > 0f) Ui.fillRound(c, Ui.rect(1324f, 660f, 1324f + 508f * fraction, 668f), 4f, p.accent)
        Ui.text(c, formatTime(m.positionMs), 1324f, 692f, 18f, p.textDim)
        Ui.text(c, formatTime(t.durationMs), 1832f, 692f, 18f, p.textDim, align = Ui.Align.RIGHT)

        // 控制键
        Icons.draw(c, Icons.Kind.PREV, prevCx, controlCy, 40f, p.text)
        Ui.circle(c, playCx, controlCy, 42f, p.accent)
        Icons.draw(c, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, playCx + (if (m.playing) 0f else 3f), controlCy, 34f, p.accentInk)
        Icons.draw(c, Icons.Kind.NEXT, nextCx, controlCy, 40f, p.text)
        Ui.text(
            c,
            if (m.real) "已连接系统媒体会话 · 控制将下发到播放器" else "未连接播放器 · 点击卡片打开播放器",
            midX,
            900f,
            18f,
            p.textDim,
            align = Ui.Align.CENTER,
        )
    }

    private fun drawArt(c: Canvas, r: RectF, title: String) {
        c.save()
        val clip = Path().apply { addRoundRect(r, 24f, 24f, Path.Direction.CW) }
        c.clipPath(clip)
        val artwork = state.media.artwork as? Bitmap
        if (artwork != null) {
            c.drawBitmap(artwork, null, r, null)
        } else {
            Ui.fillGradientRound(c, r, 0f, 0xFFE9B37C.toInt(), 0xFFB9637F.toInt())
            Ui.circle(c, r.left + r.width() * 0.7f, r.top + r.height() * 0.3f, r.width() * 0.19f, 0x99FFE7B0.toInt())
            Ui.fillPath(c, 0x2E5A2340) { p ->
                p.moveTo(r.left, r.bottom)
                p.lineTo(r.left + r.width() * 0.33f, r.bottom - r.height() * 0.3f)
                p.lineTo(r.left + r.width() * 0.56f, r.bottom - r.height() * 0.14f)
                p.lineTo(r.left + r.width() * 0.72f, r.bottom - r.height() * 0.32f)
                p.lineTo(r.right, r.bottom - r.height() * 0.15f)
                p.lineTo(r.right, r.bottom)
                p.close()
            }
            Ui.text(c, title.take(1), r.centerX(), r.centerY() + 4f, 52f, 0xF2FFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        }
        c.restore()
        Ui.strokeRound(c, r, 24f, Ui.withAlpha(0xFFFFFFFF.toInt(), 0x2E), 1.2f)
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 24f && abs(event.y - downY) < 24f) {
                    val x = event.x
                    val y = event.y
                    when {
                        !state.navActive && mapOpenRect.contains(x, y) -> onOpenMap?.invoke()
                        dist(x, y, prevCx, controlCy) <= 46f -> onPrev?.invoke()
                        dist(x, y, playCx, controlCy) <= 50f -> onPlayPause?.invoke()
                        dist(x, y, nextCx, controlCy) <= 46f -> onNext?.invoke()
                        !state.media.hasTrack && mediaCard.contains(x, y) -> onOpenPlayer?.invoke()
                    }
                }
                return true
            }
        }
        return true
    }

    private fun dist(x: Float, y: Float, cx: Float, cy: Float): Float {
        val dx = x - cx
        val dy = y - cy
        return kotlin.math.sqrt(dx * dx + dy * dy)
    }
}
