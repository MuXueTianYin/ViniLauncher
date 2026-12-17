package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Design
import com.e03.launcher.core.Palette
import com.e03.launcher.core.Skin
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

/**
 * 第二页：导航 + 媒体（对照 cardesk s02 设计：左大地图卡内嵌指令浮层与车道提示，右音乐播放器大卡）。
 * v0.8.0：外边距收窄到 20、卡间 12；左右卡宽度由可拖动分隔条决定（[splitRatio] 持久化），
 * 音乐卡按实际宽度响应式排版，进度条支持点按/拖动 seek。
 * v0.19.0：右侧卡可从「音乐卡」切换为「内嵌应用」（如哔哩哔哩），顶栏保留应用图标/名称与
 * 「切换」「音乐」胶囊，内嵌区由宿主第二个 [MapEmbed] 覆盖渲染，加载/失败占位由本视图绘制。
 */
class NavPage(context: Context, private val state: DeskState) : View(context) {
    var onPlayPause: (() -> Unit)? = null
    var onPrev: (() -> Unit)? = null
    var onNext: (() -> Unit)? = null
    var onOpenPlayer: (() -> Unit)? = null
    var onSeek: ((Long) -> Unit)? = null
    var onSplitChange: ((Float, Boolean) -> Unit)? = null
    /** 音乐卡「来源 ⌄」点击：直接切换音乐来源/播放器。 */
    var onPickSource: (() -> Unit)? = null
    /** 分屏占位：点击选择分屏应用 / 重试。 */
    var onPickSplitApp: (() -> Unit)? = null
    var onRetrySplit: (() -> Unit)? = null
    /** 右侧面板：音乐卡「切换应用」/ 应用模式头栏「切换」。 */
    var onPickRightApp: (() -> Unit)? = null
    /** 应用模式头栏「音乐」：恢复默认音乐卡。 */
    var onExitRightApp: (() -> Unit)? = null
    /** 右侧应用加载失败占位主按钮（重试 / 全屏打开 / 重启到分屏 / 重新选择）。 */
    var onRetryRight: (() -> Unit)? = null

    /** 右侧内嵌应用模式（非空包名即应用模式；空串 = 默认音乐卡）。 */
    var rightAppPkg: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    var rightAppLabel: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    var rightAppIcon: Drawable? = null
        set(value) {
            if (field === value) return
            field = value
            invalidate()
        }
    var rightEmbedded: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    var rightFailed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    var rightOccupied: Boolean = false
    var rightFailReason: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** 内嵌分屏应用已真正出画面后不再画占位。 */
    var mapEmbedded: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var splitConfigured: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var splitFailed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var splitOccupied: Boolean = false
    var splitFailReason: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    var splitAppLabel: String = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /** 地图卡占左右卡总宽度的比例（0..1，按最小宽度约束夹紧）。 */
    var splitRatio: Float = DEFAULT_RATIO
        set(value) {
            val clamped = clampRatio(value)
            if (field == clamped) return
            field = clamped
            invalidate()
        }

    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private var scrubFraction = 0f
    private var dividerDragging = false

    // ---------------------------------------------------------------- 分屏尺寸计算

    private fun cardsWidth(): Float = WIDTH - MARGIN * 2f - GAP

    private fun clampRatio(r: Float): Float {
        val total = cardsWidth()
        val minR = MIN_MAP_W / total
        val maxR = 1f - MIN_MEDIA_W / total
        return r.coerceIn(minR, maxR)
    }

    fun mapCardRect(): RectF {
        val mapW = cardsWidth() * splitRatio
        return Ui.rect(MARGIN, CARD_TOP, MARGIN + mapW, CARD_BOTTOM)
    }

    fun mapInnerRect(): RectF {
        val m = mapCardRect()
        return Ui.rect(m.left + MAP_INNER_PAD, m.top + MAP_INNER_PAD, m.right - MAP_INNER_PAD, m.bottom - MAP_INNER_PAD)
    }

    fun mediaCardRect(): RectF {
        val m = mapCardRect()
        return Ui.rect(m.right + GAP, CARD_TOP, WIDTH - MARGIN, CARD_BOTTOM)
    }

    /** 右侧内嵌应用区域：顶栏（72）保留给图标/名称/切换按钮，其余内缩 20 与左侧地图卡对齐。 */
    fun mediaEmbedRect(): RectF {
        val card = mediaCardRect()
        return Ui.rect(card.left + INNER_PAD, card.top + MEDIA_HEADER_H, card.right - INNER_PAD, card.bottom - INNER_PAD)
    }

    fun dividerCenterX(): Float = mapCardRect().right + GAP / 2f

    /** 分隔条命中区（只在卡间原有空隙附近，不抢地图内的拖动）。 */
    fun isDividerHit(x: Float, y: Float): Boolean =
        y in CARD_TOP..CARD_BOTTOM && abs(x - dividerCenterX()) <= DIVIDER_HALF

    /** 音乐卡里的进度条 / 控制键区域：横滑翻页不抢这些手势。 */
    fun isMediaControlArea(x: Float, y: Float): Boolean {
        val card = mediaCardRect()
        val barHit = barHitRect(card)
        if (barHit.contains(x, y)) return true
        val cx = card.centerX()
        val off = controlOffset(card)
        val cy = card.top + CONTROL_Y_OFFSET
        return dist(x, y, cx - off, cy) <= 58f || dist(x, y, cx, cy) <= 58f || dist(x, y, cx + off, cy) <= 58f
    }

    private fun controlOffset(card: RectF): Float = min(138f, card.width() * 0.24f)

    private fun barRect(card: RectF): RectF {
        val pad = if (card.width() < COMPACT_WIDTH) 22f else 24f
        return Ui.rect(card.left + pad, card.top + BAR_Y_OFFSET, card.right - pad, card.top + BAR_Y_OFFSET + 8f)
    }

    private fun barHitRect(card: RectF): RectF {
        val bar = barRect(card)
        return Ui.rect(bar.left - 14f, bar.top - 18f, bar.right + 14f, bar.bottom + 18f)
    }

    override fun onDraw(canvas: Canvas) {
        drawMapCard(canvas)
        drawMediaCard(canvas)
        drawDivider(canvas)
    }

    private fun drawDivider(c: Canvas) {
        val p = Skin.pal
        val cx = dividerCenterX()
        val cy = (CARD_TOP + CARD_BOTTOM) / 2f
        val color = if (dividerDragging) p.accentLight else Ui.withAlpha(p.text, 0x40)
        Ui.fillRound(c, Ui.rect(cx - 2.5f, cy - 56f, cx + 2.5f, cy + 56f), 2.5f, color)
        // 上下两个小点，提示可拖动（macOS 分隔条观感）
        Ui.circle(c, cx, cy - 76f, 2.4f, color)
        Ui.circle(c, cx, cy + 76f, 2.4f, color)
    }

    /** 分屏占位主按钮：选择分屏应用。 */
    private fun pickSplitRect(): RectF {
        val inner = mapInnerRect()
        val cy = inner.top + inner.height() * 0.64f
        return if (splitConfigured && splitFailed) {
            Ui.rect(inner.centerX() - 28f, cy - 28f, inner.centerX() + 232f, cy + 28f)
        } else {
            Ui.rect(inner.centerX() - 140f, cy - 28f, inner.centerX() + 140f, cy + 28f)
        }
    }

    /** 分屏加载失败时的重试按钮。 */
    private fun retrySplitRect(): RectF {
        val inner = mapInnerRect()
        val cy = inner.top + inner.height() * 0.64f
        return Ui.rect(inner.centerX() - 252f, cy - 28f, inner.centerX() - 48f, cy + 28f)
    }

    private fun drawMapCard(c: Canvas) {
        val p = Skin.pal
        val mapCard = mapCardRect()
        val mapInner = mapInnerRect()
        Ui.card(c, mapCard, strong = true)
        if (mapEmbedded) return

        c.save()
        val clip = Path().apply { addRoundRect(mapInner, 22f, 22f, Path.Direction.CW) }
        c.clipPath(clip)
        Ui.fillGradientRound(
            c, mapInner, 0f,
            if (p.dark) 0xFF121A24.toInt() else 0xFFF4F8FB.toInt(),
            if (p.dark) 0xFF0C1219.toInt() else 0xFFE4EEF5.toInt(),
        )
        c.restore()
        Ui.strokeRound(c, mapInner, 22f, p.stroke, 1.2f)

        val cx = mapInner.centerX()
        val iconCy = mapInner.top + mapInner.height() * 0.30f
        val iconBox = Ui.rect(cx - 44f, iconCy - 44f, cx + 44f, iconCy + 44f)
        Ui.fillRound(c, iconBox, 24f, p.accentSoft)
        Ui.strokeRound(c, iconBox, 24f, Ui.withAlpha(p.accent, 0x55), 1.4f)
        Icons.draw(c, Icons.Kind.SPLIT, cx, iconCy, 44f, p.accentLight)

        val titleY = mapInner.top + mapInner.height() * 0.44f
        val sub1Y = titleY + 48f
        val sub2Y = titleY + 82f
        val maxTextW = mapInner.width() - 120f
        val loading = splitConfigured && !splitFailed && !mapEmbedded
        when {
            splitFailed -> {
                Ui.text(c, Ui.fitText("「${splitAppLabel.ifEmpty { "分屏应用" }}」未能显示", 34f, maxTextW, bold = true), cx, titleY, 34f, p.text, bold = true, align = Ui.Align.CENTER)
                val reason = splitFailReason.ifEmpty { "该应用可能不支持多屏显示" }
                Ui.text(c, Ui.fitText(reason, 21f, maxTextW), cx, sub1Y, 21f, p.warn, align = Ui.Align.CENTER)
                val hint = when {
                    splitOccupied -> "重启到分屏会结束主屏任务，可能中断导航"
                    splitFailReason.contains("system") -> "可全屏打开，或安装匹配本机的车机版"
                    else -> "可以重试或选择其他应用"
                }
                Ui.text(c, hint, cx, sub2Y, 20f, p.textDim, align = Ui.Align.CENTER)
            }
            loading -> {
                Ui.text(c, "正在加载「${splitAppLabel.ifEmpty { "分屏应用" }}」…", cx, titleY, 34f, p.text, bold = true, align = Ui.Align.CENTER)
                Ui.text(c, "首次启动需要几秒，加载失败会自动回退占位", cx, sub1Y, 21f, p.textDim, align = Ui.Align.CENTER)
                Ui.text(c, "也可以在 设置 → 布局与显示 → 分屏与画中画 中更改", cx, sub2Y, 19f, p.textFaint, align = Ui.Align.CENTER)
            }
            else -> {
                Ui.text(c, "未启用分屏应用", cx, titleY, 34f, p.text, bold = true, align = Ui.Align.CENTER)
                Ui.text(c, "点击下方按钮选择已安装应用（如高德地图）", cx, sub1Y, 21f, p.textDim, align = Ui.Align.CENTER)
                Ui.text(c, "也可以在 设置 → 布局与显示 → 分屏与画中画 中更改", cx, sub2Y, 19f, p.textFaint, align = Ui.Align.CENTER)
            }
        }
        val pick = pickSplitRect()
        Ui.pill(c, pick, p.accent, null)
        Ui.text(c, "选择分屏应用", pick.centerX(), pick.centerY(), 22f, p.accentInk, bold = true, align = Ui.Align.CENTER)
        if (splitConfigured && splitFailed) {
            val retry = retrySplitRect()
            Ui.pill(c, retry, p.surfaceSoft, p.stroke)
            val retryLabel = when {
                splitFailReason.contains("system") -> "全屏打开"
                splitOccupied -> "重启到分屏"
                else -> "重试"
            }
            Ui.text(c, retryLabel, retry.centerX(), retry.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        }
    }

    // ---------------------------------------------------------------- 右侧面板：音乐卡 / 内嵌应用

    /** 音乐卡右上角「切换应用」胶囊（图标 + 文字），右侧与来源行对齐。 */
    private fun musicSwitchRect(card: RectF): RectF {
        val compact = card.width() < COMPACT_WIDTH
        val pad = if (compact) 22f else 24f
        val size = if (compact) 17f else 18f
        val w = 34f + Ui.textWidth("切换应用", size, bold = true) + 12f
        val cy = card.top + 52f
        return Ui.rect(card.right - pad - w, cy - 19f, card.right - pad, cy + 19f)
    }

    /** 来源文字最大宽度：给右侧「切换应用」胶囊留位，避免两者重叠。 */
    private fun sourceTextMaxW(card: RectF, compact: Boolean): Float {
        val pad = if (compact) 22f else 24f
        val textStart = card.left + pad + 26f
        return (musicSwitchRect(card).left - 12f - textStart - 26f).coerceAtLeast(60f)
    }

    /** 应用模式头栏右侧「音乐」胶囊：一键恢复音乐卡。 */
    private fun headerMusicRect(card: RectF): RectF {
        val cy = card.top + MEDIA_HEADER_H / 2f
        val right = card.right - INNER_PAD
        return Ui.rect(right - 66f, cy - 20f, right, cy + 20f)
    }

    /** 应用模式头栏「切换」胶囊：重新选择右侧应用。 */
    private fun headerSwitchRect(card: RectF): RectF {
        val cy = card.top + MEDIA_HEADER_H / 2f
        val right = headerMusicRect(card).left - 8f
        return Ui.rect(right - 66f, cy - 20f, right, cy + 20f)
    }

    /** 右侧应用失败占位的主按钮（重试 / 全屏打开 / 重启到分屏 / 重新选择）。 */
    private fun rightActionRect(): RectF {
        val inner = mediaEmbedRect()
        val cy = inner.top + 566f
        return Ui.rect(inner.centerX() - 104f, cy - 28f, inner.centerX() + 104f, cy + 28f)
    }

    private fun rightActionLabel(): String = when {
        rightFailReason.contains("system") -> "全屏打开"
        rightFailReason.startsWith("未找到所选") -> "重新选择"
        rightOccupied -> "重启到分屏"
        else -> "重试"
    }

    private fun drawAppIcon(c: Canvas, box: RectF, radius: Float) {
        val d = rightAppIcon
        if (d != null) {
            c.save()
            val clip = Path().apply { addRoundRect(box, radius, radius, Path.Direction.CW) }
            c.clipPath(clip)
            d.setBounds(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
            d.draw(c)
            c.restore()
        } else {
            Ui.fillRound(c, box, radius, Skin.pal.accentSoft)
            Icons.draw(c, Icons.Kind.SPLIT, box.centerX(), box.centerY(), box.width() * 0.55f, Skin.pal.accentLight)
        }
    }

    private fun drawRightAppHeader(c: Canvas, card: RectF, p: Palette) {
        val cy = card.top + MEDIA_HEADER_H / 2f
        val icon = Ui.rect(card.left + INNER_PAD, cy - 17f, card.left + INNER_PAD + 34f, cy + 17f)
        drawAppIcon(c, icon, 10f)
        val music = headerMusicRect(card)
        val switch = headerSwitchRect(card)
        val labelX = icon.right + 10f
        val maxW = (switch.left - 10f - labelX).coerceAtLeast(48f)
        Ui.text(c, Ui.fitText(rightAppLabel.ifEmpty { "右侧应用" }, 22f, maxW, bold = true), labelX, cy, 22f, p.text, bold = true)
        Ui.pill(c, switch, Ui.withAlpha(p.text, if (p.dark) 0x22 else 0x14), null)
        Ui.text(c, "切换", switch.centerX(), switch.centerY(), 18f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.pill(c, music, p.accentSoft, null)
        Ui.text(c, "音乐", music.centerX(), music.centerY(), 18f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        Ui.line(
            c,
            card.left + INNER_PAD,
            card.top + MEDIA_HEADER_H - 0.5f,
            card.right - INNER_PAD,
            card.top + MEDIA_HEADER_H - 0.5f,
            Ui.withAlpha(p.text, if (p.dark) 0x1A else 0x12),
            1f,
        )
    }

    private fun drawRightAppPlaceholder(c: Canvas, card: RectF, p: Palette) {
        val inner = mediaEmbedRect()
        c.save()
        val clip = Path().apply { addRoundRect(inner, 22f, 22f, Path.Direction.CW) }
        c.clipPath(clip)
        Ui.fillGradientRound(
            c, inner, 0f,
            if (p.dark) 0xFF121A24.toInt() else 0xFFF4F8FB.toInt(),
            if (p.dark) 0xFF0C1219.toInt() else 0xFFE4EEF5.toInt(),
        )
        c.restore()
        Ui.strokeRound(c, inner, 22f, p.stroke, 1.2f)

        val cx = inner.centerX()
        val label = rightAppLabel.ifEmpty { "右侧应用" }
        val maxTextW = (inner.width() - 56f).coerceAtLeast(120f)
        val iconCy = inner.top + 204f
        val tile = Ui.rect(cx - 46f, iconCy - 46f, cx + 46f, iconCy + 46f)
        Ui.fillRound(c, tile, 24f, p.accentSoft)
        Ui.strokeRound(c, tile, 24f, Ui.withAlpha(p.accent, 0x55), 1.4f)
        drawAppIcon(c, Ui.rect(tile.left + 16f, tile.top + 16f, tile.right - 16f, tile.bottom - 16f), 14f)

        val titleY = inner.top + 338f
        if (rightFailed) {
            Ui.text(c, Ui.fitText("「$label」未能显示", 28f, maxTextW, bold = true), cx, titleY, 28f, p.text, bold = true, align = Ui.Align.CENTER)
            val reason = rightFailReason.ifEmpty { "该应用可能不支持多屏显示" }
            val reasonLines = wrapLines(reason, 20f, maxTextW, 2)
            reasonLines.forEachIndexed { i, line ->
                Ui.text(c, line, cx, titleY + 44f + i * 28f, 20f, p.warn, align = Ui.Align.CENTER)
            }
            val hint = when {
                rightOccupied -> "重启到分屏会结束主屏任务，可能中断播放浏览"
                rightFailReason.contains("system") -> "可全屏打开，或安装匹配本机的车机版"
                rightFailReason.startsWith("未找到所选") -> "应用可能已被卸载，请重新选择"
                else -> "可以重试或切换其他应用"
            }
            val hintStart = titleY + 44f + reasonLines.size * 28f + 18f
            wrapLines(hint, 18f, maxTextW, 2).forEachIndexed { i, line ->
                Ui.text(c, line, cx, hintStart + i * 26f, 18f, p.textDim, align = Ui.Align.CENTER)
            }
            val btn = rightActionRect()
            Ui.pill(c, btn, p.accent, null)
            Ui.text(c, rightActionLabel(), btn.centerX(), btn.centerY(), 21f, p.accentInk, bold = true, align = Ui.Align.CENTER)
        } else {
            Ui.text(c, Ui.fitText("正在加载「$label」…", 28f, maxTextW, bold = true), cx, titleY, 28f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(c, Ui.fitText("首次启动需要几秒，请稍候", 20f, maxTextW), cx, titleY + 46f, 20f, p.textDim, align = Ui.Align.CENTER)
            Ui.text(c, Ui.fitText("失败后可点右上角「切换」更换应用", 18f, maxTextW), cx, titleY + 78f, 18f, p.textFaint, align = Ui.Align.CENTER)
        }
    }

    /** 按宽度折行（中文逐字、英文优先在空格处断词），最多 [maxLines] 行，末行超长自动省略。 */
    private fun wrapLines(text: String, size: Float, maxWidth: Float, maxLines: Int, bold: Boolean = false): List<String> {
        if (text.isEmpty()) return emptyList()
        val out = ArrayList<String>()
        var start = 0
        while (start < text.length && out.size < maxLines) {
            var end = start + 1
            while (end <= text.length && Ui.textWidth(text.substring(start, end), size, bold) <= maxWidth) end++
            var fitEnd = (end - 1).coerceAtLeast(start + 1).coerceAtMost(text.length)
            if (out.size == maxLines - 1 && fitEnd < text.length) {
                out.add(Ui.fitText(text.substring(start).trimStart(), size, maxWidth, bold))
                break
            }
            if (fitEnd < text.length) {
                // 英文等带空格文本尽量在空格处换行，避免把单词截成两半；中文无空格时保持逐字折行
                val slice = text.substring(start, fitEnd)
                val space = slice.lastIndexOf(' ')
                if (space > 0 && space >= slice.length / 2) {
                    val cut = start + space
                    out.add(text.substring(start, cut).trimEnd())
                    start = cut + 1
                    if (start < text.length && text[start] == ' ') start++
                    continue
                }
            }
            out.add(text.substring(start, fitEnd).trimEnd())
            start = fitEnd
        }
        return out
    }

    private fun drawMediaCard(c: Canvas) {
        val p = Skin.pal
        val m = state.media
        val t = m.track
        val card = mediaCardRect()
        Ui.card(c, card, strong = true)
        if (rightAppPkg.isNotEmpty()) {
            drawRightAppHeader(c, card, p)
            if (!rightEmbedded) drawRightAppPlaceholder(c, card, p)
            return
        }
        val compact = card.width() < COMPACT_WIDTH
        val pad = if (compact) 22f else 24f

        // 来源行
        val srcX = card.left + pad
        val srcY = card.top + 52f
        val srcSize = if (compact) 19f else 22f
        Ui.fillRound(c, Ui.rect(srcX, srcY - 9f, srcX + 18f, srcY + 9f), 4f, 0xFFE5352B.toInt())
        Ui.circle(c, srcX + 6f, srcY + 6.5f, 2.4f, 0xFFFFFFFF.toInt())
        Ui.line(c, srcX + 8f, srcY + 6f, srcX + 8f, srcY - 5f, 0xFFFFFFFF.toInt(), 1.8f)
        Ui.line(c, srcX + 8f, srcY - 5f, srcX + 13f, srcY - 3.5f, 0xFFFFFFFF.toInt(), 1.8f)
        val switch = musicSwitchRect(card)
        val shownSource = Ui.fitText(m.source, srcSize, sourceTextMaxW(card, compact))
        Ui.text(c, shownSource, srcX + 26f, srcY, srcSize, p.text)
        val srcW = Ui.textWidth(shownSource, srcSize)
        Ui.strokePath(c, p.textDim, 2.4f) { path ->
            val cx = (srcX + 26f + srcW + 14f).coerceAtMost(switch.left - 24f)
            path.moveTo(cx - 5f, srcY - 3.5f)
            path.lineTo(cx, srcY + 3f)
            path.lineTo(cx + 5f, srcY - 3.5f)
        }

        // 右上角「切换应用」：把右侧卡从音乐卡换成内嵌应用（B 站等）
        Ui.pill(c, switch, p.accentSoft, null)
        val swapCx = switch.left + 20f
        Ui.strokePath(c, p.accentLight, 2.2f) { path ->
            path.moveTo(swapCx - 7f, srcY - 4f)
            path.lineTo(swapCx + 7f, srcY - 4f)
            path.moveTo(swapCx + 3f, srcY - 7.5f)
            path.lineTo(swapCx + 7f, srcY - 4f)
            path.lineTo(swapCx + 3f, srcY - 0.5f)
            path.moveTo(swapCx + 7f, srcY + 4f)
            path.lineTo(swapCx - 7f, srcY + 4f)
            path.moveTo(swapCx - 3f, srcY + 0.5f)
            path.lineTo(swapCx - 7f, srcY + 4f)
            path.lineTo(swapCx - 3f, srcY + 7.5f)
        }
        Ui.text(c, "切换应用", switch.left + 34f, switch.centerY(), if (compact) 17f else 18f, p.accentLight, bold = true)

        // 封面 + 标题
        val coverSize = if (compact) 132f else 150f
        val coverTop = card.top + 92f
        val cover = Ui.rect(card.left + pad, coverTop, card.left + pad + coverSize, coverTop + coverSize)
        drawArt(c, cover, t.title, if (compact) 20f else 24f)
        val textX = cover.right + if (compact) 16f else 22f
        val maxW = (card.right - pad - textX).coerceAtLeast(80f)
        val title = if (m.hasTrack) t.title else "暂无播放"
        val titleSize = if (compact) 30f else 36f
        val artist = if (m.hasTrack) t.artist else "点击打开播放器"
        val artistSize = if (compact) 21f else 24f
        val metaSize = if (compact) 16f else 18f
        Ui.text(c, Ui.fitText(title, titleSize, maxW, bold = m.hasTrack), textX, card.top + 138f, titleSize, if (m.hasTrack) p.text else p.textDim, bold = m.hasTrack)
        Ui.text(c, Ui.fitText(artist, artistSize, maxW), textX, card.top + 182f, artistSize, p.textDim)
        Ui.text(c, Ui.fitText(if (m.real) "系统媒体会话 · 已连接" else "未连接播放器", metaSize, maxW), textX, card.top + 222f, metaSize, p.textDim)

        // 歌词（真实时间轴：上句 / 当前句 / 下句；无歌词时显示占位）
        val midX = card.centerX()
        val timeline = m.lyrics
        val idx = m.lyricIndex
        var prevText = ""
        var mainText = ""
        var nextText = ""
        var wipe = 0f
        if (timeline != null && idx >= 0) {
            prevText = timeline.prev(idx)
            mainText = timeline.current(idx)
            nextText = timeline.next(idx)
            wipe = m.lyricWipe
        } else if (m.real && m.hasTrack) {
            mainText = if (m.lyricPending) "歌词加载中…" else "暂无歌词"
        }
        val neighborSize = if (compact) 22f else 26f
        val mainSize = if (compact) 32f else 38f
        val lyricMaxW = (card.width() - 44f).coerceAtLeast(120f)
        val lyricMainY = card.top + LYRIC_MAIN_OFFSET
        val mainPlaceholder = mainText == "暂无歌词" || mainText == "歌词加载中…"
        val mainBold = !mainPlaceholder
        val mainLines = wrapLines(mainText, mainSize, lyricMaxW, 2, bold = mainBold)
        val prevLines = wrapLines(prevText, neighborSize, lyricMaxW, 2)
        val nextLines = wrapLines(nextText, neighborSize, lyricMaxW, 2)
        val mainLh = mainSize * LYRIC_LINE_HEIGHT_FACTOR
        val neighborLh = neighborSize * LYRIC_LINE_HEIGHT_FACTOR
        // 当前句以 LYRIC_MAIN_OFFSET 为中心上下展开（最多 2 行），上/下句按行数动态避让进度条
        val mainFirstY = lyricMainY - (mainLines.size - 1) * mainLh / 2f
        val mainTop = mainFirstY - mainLh / 2f
        val mainBottom = mainFirstY + (mainLines.size - 1).coerceAtLeast(0) * mainLh + mainLh / 2f
        val neighborColor = Ui.withAlpha(p.text, if (p.dark) 0x8C else 0x99)
        if (prevLines.isNotEmpty()) {
            val prevBottomY = mainTop - LYRIC_LINE_GAP - neighborLh / 2f
            prevLines.forEachIndexed { i, line ->
                val y = prevBottomY - (prevLines.size - 1 - i) * neighborLh
                Ui.text(c, line, midX, y, neighborSize, neighborColor, align = Ui.Align.CENTER)
            }
        }
        if (mainLines.isNotEmpty()) {
            val mainColor = if (mainPlaceholder) p.textDim else p.text
            val widths = mainLines.map { Ui.textWidth(it, mainSize, bold = mainBold) }
            mainLines.forEachIndexed { i, line ->
                Ui.text(c, line, midX, mainFirstY + i * mainLh, mainSize, mainColor, bold = mainBold, align = Ui.Align.CENTER)
            }
            if (wipe > 0f && !mainPlaceholder) {
                // 高亮按整句总宽度连续擦除：第一行填满后继续擦除第二行
                val totalW = widths.sum().coerceAtLeast(1f)
                var remain = totalW * wipe.coerceIn(0f, 1f)
                val accent = p.accentLight
                mainLines.forEachIndexed { i, line ->
                    if (remain <= 0f) return@forEachIndexed
                    val w = widths[i]
                    val fill = remain.coerceAtMost(w)
                    val left = midX - w / 2f
                    val y = mainFirstY + i * mainLh
                    c.save()
                    c.clipRect(left, y - mainLh * 0.62f, left + fill, y + mainLh * 0.62f)
                    Ui.text(c, line, midX, y, mainSize, accent, bold = mainBold, align = Ui.Align.CENTER)
                    c.restore()
                    remain -= w
                }
            }
        }
        if (nextLines.isNotEmpty()) {
            val nextTopY = mainBottom + LYRIC_LINE_GAP + neighborLh / 2f
            nextLines.forEachIndexed { i, line ->
                Ui.text(c, line, midX, nextTopY + i * neighborLh, neighborSize, neighborColor, align = Ui.Align.CENTER)
            }
        }

        // 进度条（可拖动 seek）
        val duration = t.durationMs
        val progress = when {
            scrubbing -> scrubFraction
            duration > 0L && m.hasTrack -> (m.positionMs.toFloat() / duration).coerceIn(0f, 1f)
            else -> 0f
        }
        val bar = barRect(card)
        Ui.fillRound(c, bar, 4f, p.surfaceSoft)
        if (progress > 0f) Ui.fillRound(c, Ui.rect(bar.left, bar.top, bar.left + bar.width() * progress, bar.bottom), 4f, p.accent)
        if (m.hasTrack && duration > 0L) {
            val tx = bar.left + bar.width() * progress
            if (scrubbing) {
                Ui.circle(c, tx, bar.centerY(), 10f, Ui.withAlpha(p.accent, 0x33))
                Ui.circle(c, tx, bar.centerY(), 7f, p.accentLight)
            } else {
                Ui.circle(c, tx, bar.centerY(), 5f, p.accent)
            }
        }
        val shownPos = if (scrubbing && duration > 0L) (scrubFraction * duration).toLong() else m.positionMs
        Ui.text(c, formatTime(shownPos), card.left + pad, card.top + TIME_Y_OFFSET, 18f, if (scrubbing) p.accentLight else p.textDim)
        Ui.text(c, formatTime(duration), card.right - pad, card.top + TIME_Y_OFFSET, 18f, p.textDim, align = Ui.Align.RIGHT)

        // 控制键
        val off = controlOffset(card)
        val prevCx = midX - off
        val playCx = midX
        val nextCx = midX + off
        val controlCy = card.top + CONTROL_Y_OFFSET
        val playR = if (compact) 38f else 42f
        Icons.draw(c, Icons.Kind.PREV, prevCx, controlCy, if (compact) 36f else 40f, p.text)
        Ui.circle(c, playCx, controlCy, playR, p.accent)
        Icons.draw(c, if (m.playing) Icons.Kind.PAUSE else Icons.Kind.PLAY, playCx + (if (m.playing) 0f else 3f), controlCy, if (compact) 30f else 34f, p.accentInk)
        Icons.draw(c, Icons.Kind.NEXT, nextCx, controlCy, if (compact) 36f else 40f, p.text)
        Ui.text(
            c,
            Ui.fitText(
                if (m.real) "已连接系统媒体会话 · 控制将下发到播放器" else "未连接播放器 · 点击卡片打开播放器",
                18f, card.width() - pad * 2f,
            ),
            midX,
            card.top + HINT_Y_OFFSET,
            18f,
            p.textDim,
            align = Ui.Align.CENTER,
        )
    }

    private fun drawArt(c: Canvas, r: RectF, title: String, radius: Float) {
        c.save()
        val clip = Path().apply { addRoundRect(r, radius, radius, Path.Direction.CW) }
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
            Ui.text(c, title.take(1), r.centerX(), r.centerY() + 4f, r.width() * 0.35f, 0xF2FFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        }
        c.restore()
        Ui.strokeRound(c, r, radius, Ui.withAlpha(0xFFFFFFFF.toInt(), 0x2E), 1.2f)
    }

    private fun formatTime(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        return String.format(Locale.US, "%d:%02d", totalSec / 60, totalSec % 60)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val card = mediaCardRect()
        val bar = barRect(card)
        val barHit = barHitRect(card)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                scrubbing = false
                dividerDragging = false
                val duration = state.media.track.durationMs
                if (rightAppPkg.isEmpty() && barHit.contains(event.x, event.y) && state.media.hasTrack && duration > 0L) {
                    scrubbing = true
                    scrubFraction = ((event.x - bar.left) / bar.width()).coerceIn(0f, 1f)
                    (parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                    return true
                }
                if (isDividerHit(event.x, event.y)) {
                    dividerDragging = true
                    (parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
                    invalidate()
                    return true
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (scrubbing) {
                    scrubFraction = ((event.x - bar.left) / bar.width()).coerceIn(0f, 1f)
                    invalidate()
                    return true
                }
                if (dividerDragging) {
                    val ratio = ((event.x - MARGIN) / cardsWidth()).coerceIn(0f, 1f)
                    splitRatio = ratio
                    onSplitChange?.invoke(splitRatio, false)
                    invalidate()
                    return true
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (scrubbing) {
                    scrubbing = false
                    val duration = state.media.track.durationMs
                    if (duration > 0L) onSeek?.invoke((scrubFraction * duration).toLong())
                    invalidate()
                    return true
                }
                if (dividerDragging) {
                    dividerDragging = false
                    onSplitChange?.invoke(splitRatio, true)
                    invalidate()
                    return true
                }
                if (abs(event.x - downX) < 24f && abs(event.y - downY) < 24f) {
                    val x = event.x
                    val y = event.y
                    if (rightAppPkg.isNotEmpty()) {
                        when {
                            headerMusicRect(card).contains(x, y) -> onExitRightApp?.invoke()
                            headerSwitchRect(card).contains(x, y) -> onPickRightApp?.invoke()
                            rightFailed && rightActionRect().contains(x, y) -> onRetryRight?.invoke()
                        }
                    } else {
                        val midX = card.centerX()
                        val off = controlOffset(card)
                        val cy = card.top + CONTROL_Y_OFFSET
                        val compact = card.width() < COMPACT_WIDTH
                        val pad = if (compact) 22f else 24f
                        val srcX = card.left + pad
                        val srcY = card.top + 52f
                        val srcTextSize = if (compact) 19f else 22f
                        val shownSource = Ui.fitText(state.media.source, srcTextSize, sourceTextMaxW(card, compact))
                        val sourceRect = Ui.rect(
                            srcX - 10f,
                            srcY - 24f,
                            (srcX + 26f + Ui.textWidth(shownSource, srcTextSize) + 34f).coerceAtMost(musicSwitchRect(card).left - 8f),
                            srcY + 24f,
                        )
                        when {
                            musicSwitchRect(card).contains(x, y) -> onPickRightApp?.invoke()
                            !mapEmbedded && splitFailed && retrySplitRect().contains(x, y) -> onRetrySplit?.invoke()
                            !mapEmbedded && pickSplitRect().contains(x, y) -> onPickSplitApp?.invoke()
                            sourceRect.contains(x, y) -> onPickSource?.invoke()
                            dist(x, y, midX - off, cy) <= 58f -> onPrev?.invoke()
                            dist(x, y, midX, cy) <= 60f -> onPlayPause?.invoke()
                            dist(x, y, midX + off, cy) <= 58f -> onNext?.invoke()
                            !state.media.hasTrack && card.contains(x, y) -> onOpenPlayer?.invoke()
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                if (scrubbing) {
                    scrubbing = false
                    invalidate()
                }
                if (dividerDragging) {
                    dividerDragging = false
                    onSplitChange?.invoke(splitRatio, true)
                    invalidate()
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

    private companion object {
        const val WIDTH = 1920f
        const val MARGIN = 20f
        const val GAP = 12f
        const val CARD_TOP = Design.STATUS_BAR_H
        const val CARD_BOTTOM = 976f
        const val MAP_INNER_PAD = 6f
        const val INNER_PAD = 20f
        const val MEDIA_HEADER_H = 72f
        const val MIN_MAP_W = 1000f
        const val MIN_MEDIA_W = 420f
        const val DIVIDER_HALF = 34f
        const val DEFAULT_RATIO = 0.74f
        const val COMPACT_WIDTH = 520f
        const val LYRIC_MAIN_OFFSET = 420f
        const val LYRIC_LINE_GAP = 26f
        const val LYRIC_LINE_HEIGHT_FACTOR = 1.28f
        const val BAR_Y_OFFSET = 584f
        const val TIME_Y_OFFSET = 618f
        const val CONTROL_Y_OFFSET = 724f
        const val HINT_Y_OFFSET = 848f
    }
}
