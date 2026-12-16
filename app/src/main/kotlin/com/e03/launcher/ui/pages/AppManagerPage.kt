package com.e03.launcher.ui.pages

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import com.e03.launcher.core.ApkFile
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.ManagedApp
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 应用管理（iOS/macOS 设置风格）：分组圆角列表 + 分段筛选 + 搜索 + 操作面板（启动 / 强制停止 /
 * 禁用启用 / 卸载 / 清除数据 / 清除缓存 / 提取 APK / 应用详情）；危险操作二次确认并保护核心应用。
 */
class AppManagerPage(
    context: Context,
    private val prefs: Prefs,
    private val onBack: () -> Unit,
) : EditText(context) {
    private val panel = Ui.rect(48f, 64f, 1872f, 1056f)
    private val backRect = Ui.rect(88f, 94f, 252f, 150f)
    private val closeRect = Ui.rect(1704f, 94f, 1832f, 150f)
    private val filterContainer = Ui.rect(88f, 186f, 660f, 242f)
    private val searchRect = Ui.rect(1240f, 186f, 1832f, 242f)
    private val listClip = Ui.rect(84f, 258f, 1840f, 968f)
    private val installRect = Ui.rect(1468f, 94f, 1684f, 150f)
    private val sheetRect = Ui.rect(516f, 280f, 1404f, 800f)
    private val confirmRect = Ui.rect(600f, 340f, 1320f, 740f)
    private val installSheetRect = Ui.rect(480f, 220f, 1440f, 880f)
    private val installCloseRect = Ui.rect(1296f, 248f, 1412f, 292f)
    private val clipPath = Path()

    private var apps: List<ManagedApp> = emptyList()
    private var filter = AppManager.Filter.ALL
    private var scrollY = 0f
    private var maxScroll = 0f
    private var downX = 0f
    private var downY = 0f
    private var touchMode = 0
    private var downScroll = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var scrollVel = 0f
    private var fling = false
    private var flingV = 0f

    private var activeApp: ManagedApp? = null
    private var confirmAction: (() -> Unit)? = null
    private var confirmTitle = ""
    private var confirmMessage = ""
    private val rowHits = ArrayList<Pair<RectF, ManagedApp>>()
    private val actionHits = ArrayList<Pair<RectF, () -> Unit>>()
    private val filterHits = ArrayList<Pair<RectF, AppManager.Filter>>()
    private val installHits = ArrayList<Pair<RectF, ApkFile>>()
    private var installSheetOpen = false
    private var installBusy = false
    private var apkFiles: List<ApkFile> = emptyList()
    private var apkScroll = 0f
    private var apkMaxScroll = 0f
    private var apkDownY = 0f
    private var apkDownScroll = 0f
    private var apkDragging = false

    private val flingRunnable = object : Runnable {
        override fun run() {
            if (!fling) return
            scrollY = (scrollY + flingV).coerceIn(0f, maxScroll)
            if (scrollY <= 0f || scrollY >= maxScroll || abs(flingV) < 40f) {
                fling = false
                invalidate()
                return
            }
            flingV *= 0.90f
            invalidate()
            postOnAnimation(this)
        }
    }

    init {
        setBackgroundResource(0)
        setTextColor(Color.TRANSPARENT)
        isCursorVisible = false
        isFocusable = true
        isFocusableInTouchMode = true
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI
        setOnEditorActionListener { _, actionId, event ->
            if (actionId == EditorInfo.IME_ACTION_SEARCH || actionId == EditorInfo.IME_ACTION_DONE ||
                (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            ) {
                hideKeyboard()
                true
            } else {
                false
            }
        }
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                scrollY = 0f
                fling = false
                invalidate()
            }
        })
        refreshApps()
    }

    fun onPackagesChanged() = refreshApps()

    private fun refreshApps() {
        apps = AppManager.listApps(context)
        activeApp = activeApp?.let { cur -> apps.firstOrNull { it.pkg == cur.pkg } }
        if (activeApp == null) {
            confirmAction = null
            confirmTitle = ""
            confirmMessage = ""
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.dialogOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 44f, strong = true)
        rowHits.clear()
        filterHits.clear()
        actionHits.clear()

        // 顶部导航：返回设置 / 标题 / 关闭
        Ui.pill(canvas, backRect, p.surfaceSoft, p.stroke)
        Icons.draw(canvas, Icons.Kind.BACK, backRect.left + 30f, backRect.centerY(), 20f, p.text)
        Ui.text(canvas, "设置", backRect.left + 52f, backRect.centerY(), 21f, p.text, bold = true)
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.pill(canvas, installRect, p.accentSoft, Ui.withAlpha(p.accentLight, 0x44))
        Ui.text(canvas, "安装/恢复", installRect.centerX(), installRect.centerY(), 20f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        Ui.text(canvas, "应用管理", panel.centerX(), 114f, 40f, p.text, bold = true, align = Ui.Align.CENTER)

        val query = text.toString().trim()
        val shown = AppManager.filterApps(apps, filter, query)
        Ui.text(
            canvas,
            "共 ${apps.size} 个应用 · 当前显示 ${shown.size} 个 · 点击应用打开操作面板",
            panel.centerX(),
            158f,
            18f,
            p.textDim,
            align = Ui.Align.CENTER,
        )

        // iOS 分段筛选
        Ui.pill(canvas, filterContainer, p.surfaceSoft, p.stroke)
        val innerLeft = filterContainer.left + 6f
        val innerW = filterContainer.width() - 12f
        val segGap = 6f
        val segW = (innerW - segGap * 3f) / 4f
        AppManager.Filter.values().forEachIndexed { i, f ->
            val rect = Ui.rect(innerLeft + i * (segW + segGap), filterContainer.top + 6f, innerLeft + i * (segW + segGap) + segW, filterContainer.bottom - 6f)
            val selected = f == filter
            if (selected) Ui.fillRound(canvas, rect, (rect.height()) / 2f, p.accent)
            Ui.text(
                canvas,
                f.label,
                rect.centerX(),
                rect.centerY(),
                19f,
                if (selected) p.accentInk else p.textDim,
                bold = selected,
                align = Ui.Align.CENTER,
            )
            filterHits.add(rect to f)
        }

        // 搜索栏
        Ui.pill(canvas, searchRect, p.surfaceSoft, p.stroke)
        Icons.draw(canvas, Icons.Kind.SEARCH, searchRect.left + 32f, searchRect.centerY(), 22f, p.textDim)
        if (query.isEmpty()) {
            Ui.text(canvas, "搜索应用名 / 包名", searchRect.left + 58f, searchRect.centerY(), 20f, p.textFaint)
        } else {
            Ui.text(canvas, Ui.fitText(query, 20f, searchRect.width() - 108f), searchRect.left + 58f, searchRect.centerY(), 20f, p.text)
            val cx = searchRect.right - 32f
            Ui.circle(canvas, cx, searchRect.centerY(), 15f, Ui.withAlpha(p.text, 0x1F))
            Ui.line(canvas, cx - 6f, searchRect.centerY() - 6f, cx + 6f, searchRect.centerY() + 6f, p.textDim, 2.2f)
            Ui.line(canvas, cx + 6f, searchRect.centerY() - 6f, cx - 6f, searchRect.centerY() + 6f, p.textDim, 2.2f)
        }

        // 列表
        val rowH = 88f
        val gap = 10f
        val startTop = listClip.top + 4f
        val contentH = if (shown.isEmpty()) 0f else shown.size * rowH + (shown.size - 1) * gap
        val viewportH = listClip.height() - 8f
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll
        canvas.save()
        canvas.clipRect(listClip.left, listClip.top, listClip.right, listClip.bottom)
        if (shown.isEmpty()) {
            Ui.text(canvas, "没有匹配的应用", panel.centerX(), 560f, 24f, p.textDim, align = Ui.Align.CENTER)
        }
        for ((index, app) in shown.withIndex()) {
            val top = startTop + index * (rowH + gap) - scrollY
            if (top + rowH < listClip.top || top > listClip.bottom) continue
            val row = Ui.rect(88f, top, 1832f, top + rowH)
            Ui.fillRound(canvas, row, 24f, p.surfaceSoft)
            Ui.strokeRound(canvas, row, 24f, Ui.withAlpha(p.text, if (p.dark) 0x1C else 0x14), 1f)
            val iconAlpha = if (app.enabled) 255 else 110
            val iconBox = Ui.rect(row.left + 18f, top + 17f, row.left + 72f, top + 71f)
            Ui.fillRound(canvas, iconBox, 16f, Ui.withAlpha(p.text, 0x12))
            drawIcon(canvas, app.icon, iconBox, app.label, app.pkg.hashCode(), iconAlpha)
            val ink = if (app.enabled) p.text else p.textDim
            Ui.text(canvas, Ui.fitText(app.label, 23f, 900f, bold = true), row.left + 92f, top + 31f, 23f, ink, bold = true)
            val ver = if (app.versionName.isBlank()) "v?" else "v${app.versionName}"
            val sub = "${app.pkg} · $ver · uid ${app.uid} · ${formatSize(app.apkSize)}"
            Ui.text(canvas, Ui.fitText(sub, 15f, 1280f), row.left + 92f, top + 61f, 15f, p.textDim)

            // 右侧标签与箭头
            var rightIcon = row.right - 36f
            drawChevron(canvas, rightIcon, top + rowH / 2f, p.textFaint)
            var rx = rightIcon - 26f
            if (!app.enabled) {
                val tag = "已禁用"
                val w = Ui.textWidth(tag, 16f, bold = true) + 20f
                val r = Ui.rect(rx - w, top + 30f, rx, top + 58f)
                Ui.fillRound(canvas, r, 14f, Ui.withAlpha(p.warn, 0x26))
                Ui.text(canvas, tag, r.centerX(), r.centerY(), 16f, p.warn, bold = true, align = Ui.Align.CENTER)
                rx -= w + 8f
            }
            val typeTag = if (app.isSystem) "系统" else "个人"
            val tw = Ui.textWidth(typeTag, 16f, bold = true) + 20f
            val tr = Ui.rect(rx - tw, top + 30f, rx, top + 58f)
            Ui.fillRound(canvas, tr, 14f, Ui.withAlpha(p.text, if (p.dark) 0x1A else 0x12))
            Ui.text(canvas, typeTag, tr.centerX(), tr.centerY(), 16f, p.textDim, bold = true, align = Ui.Align.CENTER)

            val hitTop = max(top, listClip.top)
            val hitBottom = min(top + rowH, listClip.bottom)
            if (hitBottom > hitTop) rowHits.add(Ui.rect(row.left, hitTop, row.right, hitBottom) to app)
        }
        canvas.restore()

        // 滚动条
        if (maxScroll > 0f && contentH > 0f) {
            val trackTop = listClip.top + 8f
            val trackBottom = listClip.bottom - 8f
            val trackH = trackBottom - trackTop
            val thumbH = max(48f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (scrollY / maxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(1848f, thumbTop, 1854f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }

        val footer = when {
            shown.isEmpty() && query.isNotEmpty() -> "未找到匹配「$query」的应用"
            shown.isEmpty() -> "当前分类没有应用"
            maxScroll > 0f -> "共 ${shown.size} 个应用 · 上下滑动查看更多 · 点击应用打开操作面板"
            else -> "共 ${shown.size} 个应用 · 点击应用打开操作面板"
        }
        Ui.text(canvas, footer, panel.centerX(), 1012f, 18f, p.textDim, align = Ui.Align.CENTER)

        activeApp?.let { drawSheet(canvas, it) }
        if (installSheetOpen) drawInstallSheet(canvas)
    }

    private fun drawInstallSheet(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(0x99000000.toInt())
        installHits.clear()
        Ui.card(canvas, installSheetRect, 34f, strong = true)
        Ui.text(canvas, "安装 APK / 恢复备份", installSheetRect.left + 36f, installSheetRect.top + 48f, 27f, p.text, bold = true)
        val sub = if (installBusy) "正在安装，请稍候…" else "扫描 Download 与 Download/E03Backup · 共 ${apkFiles.size} 个 APK"
        Ui.text(canvas, sub, installSheetRect.left + 36f, installSheetRect.top + 84f, 17f, if (installBusy) p.warn else p.textDim)
        Ui.pill(canvas, installCloseRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", installCloseRect.centerX(), installCloseRect.centerY(), 19f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.line(canvas, installSheetRect.left + 28f, installSheetRect.top + 108f, installSheetRect.right - 28f, installSheetRect.top + 108f, Ui.withAlpha(p.text, 0x1C), 1f)
        val listTop = installSheetRect.top + 124f
        val listBottom = installSheetRect.bottom - 56f
        val listRect = Ui.rect(installSheetRect.left + 24f, listTop, installSheetRect.right - 24f, listBottom)
        val rowH = 76f
        val gap = 8f
        val viewportH = listRect.height()
        val contentH = if (apkFiles.isEmpty()) 0f else apkFiles.size * rowH + (apkFiles.size - 1) * gap
        apkMaxScroll = max(0f, contentH - viewportH)
        if (apkScroll > apkMaxScroll) apkScroll = apkMaxScroll
        canvas.save()
        canvas.clipRect(listRect)
        if (apkFiles.isEmpty()) {
            Ui.text(canvas, "未找到 APK", installSheetRect.centerX(), listRect.centerY() - 14f, 24f, p.textDim, align = Ui.Align.CENTER)
            Ui.text(canvas, "把 .apk 复制到 Download 或 Download/E03Backup 后重新打开本页", installSheetRect.centerX(), listRect.centerY() + 26f, 17f, p.textFaint, align = Ui.Align.CENTER)
        }
        apkFiles.forEachIndexed { index, apk ->
            val top = listTop + index * (rowH + gap) - apkScroll
            if (top + rowH < listTop || top > listBottom) return@forEachIndexed
            val row = Ui.rect(listRect.left, top, listRect.right, top + rowH)
            Ui.fillRound(canvas, row, 20f, p.surfaceSoft)
            Ui.strokeRound(canvas, row, 20f, Ui.withAlpha(p.text, if (p.dark) 0x1A else 0x12), 1f)
            val box = Ui.rect(row.left + 16f, top + 16f, row.left + 60f, top + 60f)
            Ui.fillRound(canvas, box, 14f, Ui.withAlpha(p.accentLight, 0x22))
            Ui.text(canvas, "APK", box.centerX(), box.centerY(), 13f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            Ui.text(canvas, Ui.fitText(apk.name, 20f, 860f, bold = true), row.left + 76f, top + 29f, 20f, p.text, bold = true)
            Ui.text(canvas, Ui.fitText("${apk.displayPath} · ${formatSize(apk.size)}", 15f, 980f), row.left + 76f, top + 55f, 15f, p.textDim)
            val btn = Ui.rect(row.right - 138f, top + 16f, row.right - 16f, top + 60f)
            Ui.fillRound(canvas, btn, 16f, if (installBusy) p.surfaceSoft else p.accentSoft)
            Ui.text(canvas, "安装", btn.centerX(), btn.centerY(), 19f, if (installBusy) p.textFaint else p.accentLight, bold = true, align = Ui.Align.CENTER)
            val hitTop = max(top, listTop)
            val hitBottom = min(top + rowH, listBottom)
            if (hitBottom > hitTop) installHits.add(Ui.rect(row.left, hitTop, row.right, hitBottom) to apk)
        }
        canvas.restore()
        if (apkMaxScroll > 0f) {
            val trackTop = listTop + 6f
            val trackH = viewportH - 12f
            val thumbH = max(44f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (apkScroll / apkMaxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(installSheetRect.right - 20f, thumbTop, installSheetRect.right - 15f, thumbTop + thumbH), 2.5f, Ui.withAlpha(p.text, 0x55))
        }
        Ui.text(
            canvas,
            "点击条目安装/覆盖安装 · 卸载应用前会自动备份 APK 到 Download/E03Backup",
            installSheetRect.centerX(),
            installSheetRect.bottom - 26f,
            16f,
            p.textFaint,
            align = Ui.Align.CENTER,
        )
    }

    private fun openInstallSheet() {
        apkFiles = AppManager.listInstallableApks(context)
        apkScroll = 0f
        apkMaxScroll = 0f
        installSheetOpen = true
        invalidate()
    }

    private fun installApkFile(apk: ApkFile) {
        if (installBusy) {
            toast("正在安装，请稍候…")
            return
        }
        installBusy = true
        invalidate()
        toast("正在安装「${apk.name}」…")
        val started = AppManager.installApk(context, apk.file, apk.name) { ok, msg ->
            post {
                installBusy = false
                if (ok) refreshApps() else invalidate()
                toast(if (ok) "「${apk.name}」$msg" else msg)
            }
        }
        if (!started) {
            installBusy = false
            invalidate()
        }
    }

    private fun drawSheet(canvas: Canvas, app: ManagedApp) {
        val p = Skin.pal
        canvas.drawColor(0x99000000.toInt())
        actionHits.clear()
        if (confirmAction != null) {
            drawConfirm(canvas)
            return
        }
        Ui.card(canvas, sheetRect, 34f, strong = true)
        val iconBox = Ui.rect(sheetRect.left + 40f, sheetRect.top + 32f, sheetRect.left + 124f, sheetRect.top + 116f)
        Ui.fillRound(canvas, iconBox, 20f, Ui.withAlpha(p.text, 0x12))
        drawIcon(canvas, app.icon, iconBox, app.label, app.pkg.hashCode(), if (app.enabled) 255 else 110)
        Ui.text(canvas, Ui.fitText(app.label, 28f, 700f, bold = true), sheetRect.left + 148f, sheetRect.top + 58f, 28f, p.text, bold = true)
        Ui.text(canvas, Ui.fitText(app.pkg, 17f, 700f), sheetRect.left + 148f, sheetRect.top + 94f, 17f, p.textDim)
        val ver = if (app.versionName.isBlank()) "v?" else "v${app.versionName}"
        val type = if (app.isSystem) "系统应用" else "个人应用"
        val state = if (app.enabled) "已启用" else "已禁用"
        Ui.text(
            canvas,
            "$ver（${app.versionCode}） · uid ${app.uid} · $type · $state · ${formatSize(app.apkSize)}",
            sheetRect.left + 148f,
            sheetRect.top + 124f,
            16f,
            p.textDim,
        )
        Ui.line(canvas, sheetRect.left + 32f, sheetRect.top + 152f, sheetRect.right - 32f, sheetRect.top + 152f, Ui.withAlpha(p.text, 0x1C), 1f)

        val actions = listOf(
            "启动" to { actionLaunch(app) },
            "强制停止" to { actionForceStop(app) },
            if (app.enabled) "禁用" to { actionToggleEnabled(app, false) } else "启用" to { actionToggleEnabled(app, true) },
            "卸载" to { actionUninstall(app) },
            "清除数据" to { actionClearData(app) },
            "清除缓存" to { actionClearCache(app) },
            "提取 APK" to { actionExtract(app) },
            "应用详情" to { actionDetails(app) },
        )
        val colW = (sheetRect.width() - 64f - 16f) / 2f
        val btnH = 64f
        val btnGapY = 14f
        val startY = sheetRect.top + 172f
        actions.forEachIndexed { i, (label, action) ->
            val col = i % 2
            val row = i / 2
            val left = sheetRect.left + 32f + col * (colW + 16f)
            val top = startY + row * (btnH + btnGapY)
            val rect = Ui.rect(left, top, left + colW, top + btnH)
            val danger = label == "卸载" || label == "禁用" || label == "强制停止"
            val primary = label == "启动" || label == "启用"
            Ui.fillRound(canvas, rect, 18f, if (primary) p.accentSoft else p.surfaceSoft)
            Ui.strokeRound(canvas, rect, 18f, if (primary) Ui.withAlpha(p.accentLight, 0x44) else Ui.withAlpha(p.text, 0x18), 1f)
            Ui.text(
                canvas,
                label,
                rect.centerX(),
                rect.centerY(),
                21f,
                when {
                    !app.enabled && label == "启动" -> p.textFaint
                    primary -> p.accentLight
                    danger -> p.warn
                    else -> p.text
                },
                bold = true,
                align = Ui.Align.CENTER,
            )
            actionHits.add(rect to action)
        }
    }

    private fun drawConfirm(canvas: Canvas) {
        val p = Skin.pal
        Ui.card(canvas, confirmRect, 30f, strong = true)
        Ui.text(canvas, Ui.fitText(confirmTitle, 28f, confirmRect.width() - 88f, bold = true), confirmRect.left + 44f, confirmRect.top + 62f, 28f, p.text, bold = true)
        val lines = wrapLines(confirmMessage, 19f, confirmRect.width() - 88f, 4)
        lines.forEachIndexed { i, line ->
            Ui.text(canvas, line, confirmRect.left + 44f, confirmRect.top + 124f + i * 32f, 19f, p.textDim)
        }
        val cancel = Ui.rect(confirmRect.left + 44f, confirmRect.bottom - 92f, confirmRect.left + 332f, confirmRect.bottom - 32f)
        val ok = Ui.rect(confirmRect.right - 332f, confirmRect.bottom - 92f, confirmRect.right - 44f, confirmRect.bottom - 32f)
        Ui.fillRound(canvas, cancel, 18f, p.surfaceSoft)
        Ui.strokeRound(canvas, cancel, 18f, Ui.withAlpha(p.text, 0x18), 1f)
        Ui.text(canvas, "取消", cancel.centerX(), cancel.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        actionHits.add(cancel to {
            confirmAction = null
            invalidate()
        })
        Ui.fillRound(canvas, ok, 18f, Ui.withAlpha(p.warn, if (p.dark) 0x2E else 0x22))
        Ui.strokeRound(canvas, ok, 18f, Ui.withAlpha(p.warn, 0x66), 1f)
        Ui.text(canvas, "确定", ok.centerX(), ok.centerY(), 21f, p.warn, bold = true, align = Ui.Align.CENTER)
        val action = confirmAction
        actionHits.add(ok to {
            confirmAction = null
            action?.invoke()
            invalidate()
        })
    }

    // ------------------------------------------------------------------ 操作

    private fun actionLaunch(app: ManagedApp) {
        if (!app.enabled) {
            toast("「${app.label}」已禁用，请先启用")
            return
        }
        if (AppManager.launch(context, app.pkg)) {
            Logx.i(LogTags.SYS, "应用管理：启动应用", "pkg" to app.pkg)
            activeApp = null
            invalidate()
        } else {
            toast("无法启动「${app.label}」")
        }
    }

    private fun actionForceStop(app: ManagedApp) {
        if (AppManager.isProtected(context, app.pkg)) {
            toast("「${app.label}」为核心/当前应用，已保护")
            return
        }
        val ok = AppManager.forceStop(context, app.pkg)
        Logx.i(LogTags.SYS, "应用管理：强制停止", "pkg" to app.pkg, "ok" to ok)
        toast(if (ok) "已强制停止「${app.label}」" else "强制停止失败（需 system 包）")
    }

    private fun actionToggleEnabled(app: ManagedApp, enable: Boolean) {
        if (AppManager.isProtected(context, app.pkg)) {
            toast("「${app.label}」为核心/当前桌面，已保护禁止修改")
            return
        }
        if (enable) {
            applyEnabled(app, true)
            return
        }
        val warn = if (app.isSystem) "系统应用" else "个人应用"
        showConfirm(
            "禁用「${app.label}」？",
            "$warn · 禁用后将从桌面与应用列表隐藏且无法启动，可在本页「已禁用」中重新启用。",
        ) { applyEnabled(app, false) }
    }

    private fun applyEnabled(app: ManagedApp, enable: Boolean) {
        val ok = AppManager.setEnabled(context, app.pkg, enable)
        Logx.i(LogTags.SYS, if (enable) "应用管理：启用应用" else "应用管理：禁用应用", "pkg" to app.pkg, "ok" to ok)
        toast(
            when {
                ok && enable -> "已启用「${app.label}」"
                ok -> "已禁用「${app.label}」"
                enable -> "启用失败（需 system 包）"
                else -> "禁用失败（需 system 包）"
            },
        )
        activeApp = null
        refreshApps()
    }

    private fun actionUninstall(app: ManagedApp) {
        if (AppManager.isProtected(context, app.pkg)) {
            toast("「${app.label}」为核心/当前桌面，已保护禁止卸载")
            return
        }
        val msg = if (app.isSystem) {
            "系统应用！卸载可能影响车机功能，仅移除当前用户可用版本并保留系统分区原始包；卸载前会自动备份 APK 到 Download/E03Backup，请谨慎确认。"
        } else {
            "卸载前会自动备份 APK 到 Download/E03Backup，随后卸载应用并删除其数据，操作不可撤销。"
        }
        showConfirm("卸载「${app.label}」？", msg) {
            activeApp = null
            val backup = AppManager.extractApk(context, app)
            Logx.i(LogTags.SYS, "应用管理：卸载前备份", "pkg" to app.pkg, "backup" to (backup ?: "失败"))
            val started = AppManager.uninstall(context, app.pkg) { success ->
                post {
                    refreshApps()
                    toast(if (success) "已卸载「${app.label}」" else "卸载失败「${app.label}」")
                }
            }
            if (started) {
                toast("正在卸载「${app.label}」…")
            } else {
                toast("无法发起卸载（需 system 包）")
            }
            invalidate()
        }
    }

    private fun actionClearData(app: ManagedApp) {
        if (AppManager.isProtected(context, app.pkg)) {
            toast("「${app.label}」为核心/当前桌面，已保护禁止清除数据")
            return
        }
        showConfirm(
            "清除「${app.label}」数据？",
            "将删除该应用的全部数据与登录状态（相当于恢复首次安装状态），请谨慎确认。",
        ) {
            val ok = AppManager.clearData(context, app.pkg)
            Logx.i(LogTags.SYS, "应用管理：清除数据", "pkg" to app.pkg, "ok" to ok)
            toast(if (ok) "已清除「${app.label}」数据" else "清除数据失败（需 system 包）")
            activeApp = null
            refreshApps()
        }
    }

    private fun actionClearCache(app: ManagedApp) {
        val ok = AppManager.clearCache(context, app.pkg)
        Logx.i(LogTags.SYS, "应用管理：清除缓存", "pkg" to app.pkg, "ok" to ok)
        toast(if (ok) "已清除「${app.label}」缓存" else "清除缓存失败（需 system 包）")
    }

    private fun actionExtract(app: ManagedApp) {
        val saved = AppManager.extractApk(context, app)
        toast(if (saved != null) "APK 已提取到：$saved" else "提取 APK 失败")
        if (saved != null) {
            activeApp = null
            invalidate()
        }
    }

    private fun actionDetails(app: ManagedApp) {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", app.pkg, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) {
            activeApp = null
            invalidate()
        } else {
            toast("无法打开应用详情")
        }
    }

    private fun showConfirm(title: String, message: String, action: () -> Unit) {
        confirmTitle = title
        confirmMessage = message
        confirmAction = action
        invalidate()
    }

    // ------------------------------------------------------------------ 绘制辅助

    private fun drawIcon(canvas: Canvas, drawable: Drawable?, box: RectF, label: String, pkgHash: Int, alphaInt: Int) {
        if (drawable != null) {
            val d = drawable.constantState?.newDrawable()?.mutate() ?: drawable
            d.alpha = alphaInt
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(box, 15f, 15f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            d.bounds = Rect(box.left.toInt(), box.top.toInt(), box.right.toInt(), box.bottom.toInt())
            d.draw(canvas)
            canvas.restore()
        } else {
            AppIcons.draw(canvas, box, AppItem(label, pkgHash), 0)
        }
    }

    private fun drawChevron(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        Ui.strokePath(canvas, color, 2.4f) { path ->
            path.moveTo(cx - 5f, cy - 9f)
            path.lineTo(cx + 4f, cy)
            path.lineTo(cx - 5f, cy + 9f)
        }
    }

    private fun formatSize(bytes: Long): String {
        if (bytes <= 0L) return "—"
        val kb = 1024.0
        val mb = kb * 1024.0
        return when {
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    private fun wrapLines(text: String, size: Float, maxWidth: Float, maxLines: Int): List<String> {
        if (text.isEmpty() || maxLines <= 0) return emptyList()
        val lines = ArrayList<String>()
        var rest = text
        while (rest.isNotEmpty() && lines.size < maxLines) {
            var count = 0
            var width = 0f
            for (i in rest.indices) {
                val w = Ui.textWidth(rest[i].toString(), size)
                if (width + w > maxWidth && count > 0) break
                width += w
                count = i + 1
            }
            if (count == 0) count = 1
            if (lines.size == maxLines - 1 && count < rest.length) {
                lines.add(Ui.fitText(rest, size, maxWidth))
                break
            }
            lines.add(rest.substring(0, count))
            rest = rest.substring(count)
        }
        return lines
    }

    // ------------------------------------------------------------------ 触控

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        if (installSheetOpen) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = x
                    downY = y
                    apkDownY = y
                    apkDownScroll = apkScroll
                    apkDragging = false
                    return true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(y - apkDownY) > 12f) apkDragging = true
                    if (apkDragging) {
                        apkScroll = (apkDownScroll - (y - apkDownY)).coerceIn(0f, apkMaxScroll)
                        invalidate()
                    }
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    val wasDrag = apkDragging
                    apkDragging = false
                    if (!wasDrag && abs(x - downX) < 28f && abs(y - downY) < 28f) {
                        for ((rect, apk) in installHits) {
                            if (rect.contains(x, y)) {
                                installApkFile(apk)
                                return true
                            }
                        }
                        if (installCloseRect.contains(x, y) || !installSheetRect.contains(x, y)) {
                            installSheetOpen = false
                            invalidate()
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> {
                    apkDragging = false
                    return true
                }
            }
            return true
        }
        activeApp?.let { app ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = x
                    downY = y
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (abs(x - downX) < 26f && abs(y - downY) < 26f) {
                        for ((rect, action) in actionHits) {
                            if (rect.contains(x, y)) {
                                action()
                                return true
                            }
                        }
                        val card = if (confirmAction != null) confirmRect else sheetRect
                        if (!card.contains(x, y)) {
                            if (confirmAction != null) confirmAction = null else activeApp = null
                            invalidate()
                        }
                    }
                    return true
                }
                MotionEvent.ACTION_CANCEL -> return true
            }
            return true
        }

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = x
                downY = y
                touchMode = 0
                scrollVel = 0f
                fling = false
                if (searchRect.contains(x, y)) {
                    requestFocusFromTouch()
                    post { if (hasFocus()) showKeyboard() }
                    return super.onTouchEvent(event)
                }
                if (maxScroll > 0f && x in listClip.left..listClip.right && y in listClip.top..listClip.bottom) {
                    touchMode = 1
                    downScroll = scrollY
                    lastY = y
                    lastT = SystemClock.uptimeMillis()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (touchMode >= 1) {
                    val dy = y - downY
                    if (touchMode == 1 && abs(dy) > 12f) touchMode = 2
                    if (touchMode == 2) {
                        val now = SystemClock.uptimeMillis()
                        val dt = (now - lastT).coerceAtLeast(1L)
                        val vy = (y - lastY) / dt
                        scrollVel = scrollVel * 0.6f + vy * 0.4f
                        scrollY = (downScroll - dy).coerceIn(0f, maxScroll)
                        lastY = y
                        lastT = now
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (searchRect.contains(x, y)) {
                    if (text.isNotEmpty() && x >= searchRect.right - 56f && abs(y - searchRect.centerY()) <= 28f) {
                        setText("")
                        scrollY = 0f
                        invalidate()
                        return true
                    }
                    return super.onTouchEvent(event)
                }
                val mode = touchMode
                touchMode = 0
                if (mode == 2) {
                    if (abs(scrollVel) > 0.15f) {
                        flingV = (-scrollVel * 16f).coerceIn(-90f, 90f)
                        fling = true
                        postOnAnimation(flingRunnable)
                    }
                    return true
                }
                hideKeyboard()
                clearFocus()
                if (abs(x - downX) < 28f && abs(y - downY) < 28f) {
                    when {
                        backRect.contains(x, y) || closeRect.contains(x, y) || !panel.contains(x, y) -> onBack()
                        installRect.contains(x, y) -> openInstallSheet()
                        filterContainer.contains(x, y) -> {
                            for ((rect, f) in filterHits) {
                                if (rect.contains(x, y)) {
                                    filter = f
                                    scrollY = 0f
                                    fling = false
                                    invalidate()
                                    break
                                }
                            }
                        }
                        y in listClip.top..listClip.bottom -> {
                            for ((rect, app) in rowHits) {
                                if (rect.contains(x, y)) {
                                    activeApp = app
                                    confirmAction = null
                                    invalidate()
                                    break
                                }
                            }
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                touchMode = 0
                return true
            }
        }
        return true
    }

    private fun showKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun hideKeyboard() {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager ?: return
        imm.hideSoftInputFromWindow(windowToken, 0)
    }

    private fun toast(message: String) {
        android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
    }
}
