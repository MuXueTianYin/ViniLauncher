package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.Skin
import com.e03.launcher.core.media.MediaSource
import com.e03.launcher.core.media.MediaSources
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity

/**
 * 桌面音乐卡「来源」行点击后弹出的播放器/来源选择器：
 * 直接切换 [MediaSources.LIST] 的 9 个来源；已安装应用会在选中后拉起。
 */
class MusicSourcePickerPage(
    context: Context,
    private val currentId: String,
    private val opacity: Int,
    private val onPick: (MediaSource) -> Unit,
    private val onClose: () -> Unit,
) : View(context) {
    private val panel = Ui.rect(560f, 116f, 1360f, 964f)
    private val closeRect = Ui.rect(1240f, 146f, 1320f, 198f)
    private val rows = ArrayList<Pair<RectF, MediaSource>>()

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(opacity) {
            val p = Skin.pal
            rows.clear()
            canvas.drawColor(p.scrim)
            Ui.card(canvas, panel, 34f, strong = true)
            Ui.text(canvas, "选择音乐播放器", panel.left + 40f, panel.top + 54f, 34f, p.text, bold = true)
            Ui.text(canvas, "点击即可切换音乐来源，已安装的播放器会自动拉起", panel.left + 40f, panel.top + 96f, 19f, p.textDim)
            Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
            Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)

            val rowH = 64f
            val startY = panel.top + 136f
            MediaSources.LIST.forEachIndexed { i, source ->
                val top = startY + i * rowH
                val row = Ui.rect(panel.left + 20f, top, panel.right - 20f, top + rowH - 8f)
                val selected = source.id == currentId
                if (selected) Ui.fillRound(canvas, row, 20f, p.accentSoft)
                Ui.fillRound(canvas, Ui.rect(row.left + 16f, row.top + 14f, row.left + 44f, row.top + 42f), 10f, source.color)
                Icons.draw(canvas, Icons.Kind.MUSIC, row.left + 30f, row.top + 28f, 18f, 0xFFFFFFFF.toInt())
                Ui.text(canvas, source.label, row.left + 64f, row.centerY(), 23f, p.text, bold = selected)
                val status = if (selected) "当前" else MediaSources.status(context, source)
                Ui.text(
                    canvas,
                    status,
                    row.right - 52f,
                    row.centerY(),
                    19f,
                    if (selected) p.accentLight else p.textDim,
                    align = Ui.Align.RIGHT,
                )
                if (selected) Icons.draw(canvas, Icons.Kind.CHECK, row.right - 24f, row.centerY(), 22f, p.accentLight)
                rows.add(row to source)
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            val x = event.x
            val y = event.y
            if (closeRect.contains(x, y) || !panel.contains(x, y)) {
                onClose()
                return true
            }
            for ((rect, source) in rows) {
                if (rect.contains(x, y)) {
                    onPick(source)
                    return true
                }
            }
        }
        return true
    }
}
