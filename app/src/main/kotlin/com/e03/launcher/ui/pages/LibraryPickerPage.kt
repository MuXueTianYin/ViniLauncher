package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ImageLibrary
import com.e03.launcher.core.Skin
import com.e03.launcher.core.VideoLibrary
import com.e03.launcher.ui.Ui
import kotlin.math.abs

/** 应用内图片/视频库选择器：系统没有相册 / DocumentsUI 时兜底列出共享目录里的文件（移植自 cardesk ImagePickerOverlay/VideoPickerOverlay 思路）。 */
class LibraryPickerPage(
    context: Context,
    private val video: Boolean,
    private val onPick: (String) -> Unit,
    private val onClose: () -> Unit,
) : View(context) {
    private data class Row(val title: String, val path: String, val rect: RectF)

    private var items: List<Pair<String, String>> = emptyList()
    private var loading = true
    private val rows = ArrayList<Row>()
    private var closeRect = RectF()
    private var downX = 0f
    private var downY = 0f

    init {
        Thread {
            val list = runCatching {
                if (video) {
                    VideoLibrary.scanLibrary(context).map { it.path to "${it.name}  ${VideoLibrary.formatSize(it.sizeBytes)}" }
                } else {
                    ImageLibrary.scanLibrary(context).map { it.path to "${it.name}  ${ImageLibrary.formatSize(it.sizeBytes)}" }
                }
            }.getOrDefault(emptyList())
            post {
                items = list
                loading = false
                invalidate()
            }
        }.apply {
            name = "library-picker-scan"
            isDaemon = true
        }.start()
    }

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        rows.clear()
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), android.graphics.Paint().apply { color = p.scrim })
        val panel = Ui.rect(120f, 90f, 1800f, 990f)
        Ui.card(canvas, panel, 28f, strong = true)
        Ui.text(canvas, if (video) "选择视频壁纸" else "选择图片壁纸", 160f, 138f, 30f, p.text, bold = true)
        closeRect = Ui.rect(1704f, 108f, 1760f, 164f)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "×", closeRect.centerX(), closeRect.centerY() - 2f, 28f, p.text, bold = true, align = Ui.Align.CENTER)

        when {
            loading -> Ui.text(canvas, "正在扫描共享目录…", 960f, 500f, 24f, p.textDim, align = Ui.Align.CENTER)
            items.isEmpty() -> {
                Ui.text(canvas, "没有找到可用的${if (video) "视频" else "图片"}文件", 960f, 480f, 24f, p.textDim, align = Ui.Align.CENTER)
                Ui.text(
                    canvas,
                    "可把文件放到 Download/E03Launcher/ 后再打开本页",
                    960f, 522f, 18f, p.textFaint, align = Ui.Align.CENTER,
                )
            }
            else -> {
                Ui.text(canvas, "共 ${items.size} 个，点选导入", 1760f, 138f, 18f, p.textDim, align = Ui.Align.RIGHT)
                val cols = 2
                val maxRows = 13
                val shown = items.take(cols * maxRows)
                val colW = 780f
                val rowH = 58f
                for ((i, item) in shown.withIndex()) {
                    val col = i % cols
                    val row = i / cols
                    val left = 160f + col * (colW + 40f)
                    val top = 190f + row * rowH
                    val rect = Ui.rect(left, top, left + colW, top + rowH - 8f)
                    val pressed = false
                    Ui.fillRound(canvas, rect, 14f, if (pressed) p.accentSoft else p.surfaceSoft)
                    Ui.text(canvas, Ui.fitText(item.second, 18f, colW - 32f), left + 16f, rect.centerY(), 18f, p.text)
                    rows.add(Row(item.second, item.first, rect))
                    if (i >= cols * maxRows - 1) break
                }
            }
        }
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
                    if (closeRect.contains(event.x, event.y)) {
                        onClose()
                        return true
                    }
                    for (row in rows) {
                        if (row.rect.contains(event.x, event.y)) {
                            onPick(row.path)
                            return true
                        }
                    }
                }
                return true
            }
        }
        return true
    }
}
