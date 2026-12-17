package com.e03.launcher.ui.pages

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.Toast
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.InstalledApps
import com.e03.launcher.core.ManagedApp
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.ui.AppIcons
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * 全部应用抽屉（v0.9.0 iOS App Library 风格）：磨砂玻璃面板 + 放大 squircle 图标 +
 * 仅显示应用名（隐藏包名）+ 居中搜索栏 + 6 列纵向滚动 + 点击启动。
 * 也作为「选择快捷应用」的选择器（[pickTitle] 非空时启用），点应用回传 [onPick]。
 *
 * v0.24.2：普通抽屉模式长按应用图标弹出 iOS/macOS 风格毛玻璃上下文菜单（应用详情 / 强制停止 /
 * 清除缓存 / 禁用（冻结）/ 清除数据 / 卸载），危险操作走确认弹窗，核心应用自动隐藏不可用项；
 * 复用 [AppManager]（卸载前备份 APK、禁用后隐藏可到应用管理恢复）。
 */
class DrawerPage(
    context: Context,
    private var apps: List<InstalledApp>,
    private val onOpenApp: (InstalledApp) -> Unit,
    private val onClose: () -> Unit,
    private val pickTitle: String = "",
    private val showClear: Boolean = false,
    private val clearLabel: String = "清空该格",
    private val onPick: ((InstalledApp?) -> Unit)? = null,
    private val onMutated: () -> Unit = {},
) : EditText(context) {
    private val prefs = Prefs(context)
    private val panel = Ui.rect(48f, 84f, 1872f, 952f)
    private val closeRect = Ui.rect(1680f, 120f, 1826f, 180f)
    private val clearRect = Ui.rect(1360f, 120f, 1540f, 180f)
    private val searchRect: RectF
        get() = if (showClear) Ui.rect(820f, 120f, 1330f, 180f) else Ui.rect(1200f, 120f, 1650f, 180f)
    private val gridClip = Ui.rect(84f, 218f, 1848f, 902f)
    private val cellHits = ArrayList<Pair<RectF, InstalledApp>>()
    private val clipPath = Path()

    private var downX = 0f
    private var downY = 0f
    private var scrollY = 0f
    private var maxScroll = 0f
    private var touchMode = 0
    private var downScroll = 0f
    private var lastY = 0f
    private var lastT = 0L
    private var scrollVel = 0f
    private var fling = false
    private var flingV = 0f

    // 长按上下文菜单（iOS/macOS 风格）
    private data class MenuItem(
        val label: String,
        val kind: Icons.Kind,
        val destructive: Boolean = false,
        val warning: Boolean = false,
        val dividerBefore: Boolean = false,
        val action: () -> Unit,
    )

    private var menuApp: InstalledApp? = null
    private var menuManaged: ManagedApp? = null
    private var menuCell: RectF? = null
    private val menuRect = RectF()
    private val menuHits = ArrayList<Pair<RectF, () -> Unit>>()
    private var confirmTitle = ""
    private var confirmMessage = ""
    private var confirmOkLabel = "确定"
    private var confirmDanger = true
    private var confirmAction: (() -> Unit)? = null
    private val confirmHits = ArrayList<Pair<RectF, () -> Unit>>()
    private var pressCandidate: InstalledApp? = null
    private var pressCell: RectF? = null
    private var longPressFired = false

    private val longPressRunnable = Runnable {
        val app = pressCandidate ?: return@Runnable
        if (onPick != null || menuApp != null || confirmAction != null) return@Runnable
        menuApp = app
        menuManaged = runCatching { AppManager.listApps(context).firstOrNull { it.pkg == app.pkg } }.getOrNull()
        menuCell = pressCell?.let { RectF(it) }
        confirmAction = null
        longPressFired = true
        hideKeyboard()
        clearFocus()
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        Logx.i(LogTags.SYS, "应用抽屉：长按打开操作菜单", "pkg" to app.pkg, "label" to app.label)
        invalidate()
    }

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
    }

    /** 应用安装/卸载/更新后原地刷新列表（保留当前搜索词与浏览状态）。 */
    fun updateApps(newApps: List<InstalledApp>) {
        apps = newApps
        val current = menuApp
        if (current != null && newApps.none { it.pkg == current.pkg }) {
            menuApp = null
            menuManaged = null
            menuCell = null
            confirmAction = null
        }
        scrollY = scrollY.coerceIn(0f, maxScroll)
        invalidate()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.drawerOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        canvas.drawColor(p.scrim)
        Ui.card(canvas, panel, 44f, strong = true)

        val pickMode = onPick != null
        Ui.text(canvas, Ui.fitText(pickTitle.ifEmpty { "全部应用" }, 44f, 660f, bold = true), 108f, 150f, 44f, p.text, bold = true)
        val subtitle = if (pickMode) {
            "共 ${apps.size} 个应用 · 点击选择，可输入关键字搜索"
        } else {
            "共 ${apps.size} 个应用 · 点击启动，长按图标可管理，支持搜索"
        }
        Ui.text(canvas, subtitle, 108f, 198f, 20f, p.textDim)

        // 居中/右侧磨砂搜索栏
        Ui.pill(canvas, searchRect, p.surfaceSoft, p.stroke)
        Icons.draw(canvas, Icons.Kind.SEARCH, searchRect.left + 34f, searchRect.centerY(), 24f, p.textDim)
        val query = text.toString().trim()
        if (query.isEmpty()) {
            Ui.text(canvas, "搜索", searchRect.left + 60f, searchRect.centerY(), 22f, p.textFaint)
        } else {
            Ui.text(canvas, Ui.fitText(query, 22f, searchRect.width() - 112f), searchRect.left + 60f, searchRect.centerY(), 22f, p.text)
            val clearX = searchRect.right - 32f
            Ui.circle(canvas, clearX, searchRect.centerY(), 17f, Ui.withAlpha(p.text, 0x1F))
            Ui.line(canvas, clearX - 7f, searchRect.centerY() - 7f, clearX + 7f, searchRect.centerY() + 7f, p.textDim, 2.4f)
            Ui.line(canvas, clearX + 7f, searchRect.centerY() - 7f, clearX - 7f, searchRect.centerY() + 7f, p.textDim, 2.4f)
        }

        if (showClear) {
            Ui.pill(canvas, clearRect, p.surfaceSoft, p.stroke)
            Ui.text(canvas, Ui.fitText(clearLabel, 21f, clearRect.width() - 20f, bold = true), clearRect.centerX(), clearRect.centerY(), 21f, p.textDim, bold = true, align = Ui.Align.CENTER)
        }
        Ui.pill(canvas, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(canvas, "关闭", closeRect.centerX(), closeRect.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)

        cellHits.clear()
        val shown = apps.filter {
            query.isEmpty() || it.label.contains(query, ignoreCase = true) || it.pkg.contains(query, ignoreCase = true)
        }
        val cols = 6
        val gapX = 18f
        val gapY = 14f
        val cellW = 276f
        val cellH = 220f
        val startX = 87f
        val startY = 226f
        val viewportBottom = gridClip.bottom
        val rows = ceil(shown.size / cols.toFloat()).toInt()
        val contentH = if (rows == 0) 0f else rows * cellH + (rows - 1) * gapY
        val viewportH = viewportBottom - startY + 14f
        maxScroll = max(0f, contentH - viewportH)
        if (scrollY > maxScroll) scrollY = maxScroll

        canvas.save()
        canvas.clipRect(gridClip.left, gridClip.top, gridClip.right, gridClip.bottom)
        for ((index, app) in shown.withIndex()) {
            val left = startX + (index % cols) * (cellW + gapX)
            val top = startY + (index / cols) * (cellH + gapY) - scrollY
            if (top + cellH < gridClip.top || top > viewportBottom) continue
            val cell = Ui.rect(left, top, left + cellW, top + cellH)

            // iOS 风格：无卡片底，图标占主视觉（squircle 圆角 + 柔和底座）
            val iconSize = 124f
            val tile = Ui.rect(cell.centerX() - iconSize / 2f, top + 14f, cell.centerX() + iconSize / 2f, top + 14f + iconSize)
            Ui.fillRound(canvas, Ui.rect(tile.left - 4f, tile.top - 4f, tile.right + 4f, tile.bottom + 4f), 32f, Ui.withAlpha(p.text, 0x0E))
            drawIcon(canvas, app, tile, index)

            Ui.text(canvas, Ui.fitText(app.label, 24f, cellW - 16f, bold = true), cell.centerX(), top + 172f, 24f, p.text, bold = true, align = Ui.Align.CENTER)
            val hitTop = max(top, gridClip.top)
            val hitBottom = min(top + cellH, viewportBottom)
            if (hitBottom > hitTop) cellHits.add(Ui.rect(cell.left, hitTop, cell.right, hitBottom) to app)
        }
        canvas.restore()

        // 滚动条
        if (maxScroll > 0f) {
            val trackTop = gridClip.top + 8f
            val trackBottom = viewportBottom - 8f
            val trackH = trackBottom - trackTop
            val thumbH = max(48f, trackH * viewportH / contentH)
            val thumbTop = trackTop + (scrollY / maxScroll) * (trackH - thumbH)
            Ui.fillRound(canvas, Ui.rect(1856f, thumbTop, 1862f, thumbTop + thumbH), 3f, Ui.withAlpha(p.text, 0x55))
        }

        val footer = when {
            shown.isEmpty() -> "没有匹配的应用"
            maxScroll > 0f -> "共 ${shown.size} 个匹配应用 · 上下滑动查看更多"
            pickMode -> "点击应用即可选择"
            else -> "点击应用图标即可启动 · 长按图标可管理"
        }
        Ui.text(canvas, footer, panel.centerX(), 922f, 19f, p.textDim, align = Ui.Align.CENTER)

        if (menuApp != null && !pickMode) drawAppMenu(canvas)
        if (confirmAction != null) drawConfirm(canvas)
    }

    private fun drawIcon(canvas: Canvas, app: InstalledApp, tile: RectF, index: Int) {
        val drawable = app.icon?.constantState?.newDrawable()?.mutate() ?: app.icon
        if (drawable != null) {
            // squircle 圆角裁切（iOS 图标观感）
            canvas.save()
            clipPath.reset()
            clipPath.addRoundRect(tile, 30f, 30f, Path.Direction.CW)
            canvas.clipPath(clipPath)
            drawable.bounds = Rect(tile.left.toInt(), tile.top.toInt(), tile.right.toInt(), tile.bottom.toInt())
            drawable.draw(canvas)
            canvas.restore()
            return
        }
        AppIcons.draw(canvas, tile, AppItem(app.label, app.pkg.hashCode()), index)
    }

    // ------------------------------------------------------------------ 长按上下文菜单（iOS/macOS 风格）

    private fun drawAppMenu(canvas: Canvas) {
        val app = menuApp ?: return
        val p = Skin.pal
        val managed = menuManaged
        val protectedApp = AppManager.isProtected(context, app.pkg)
        val enabled = managed?.enabled ?: true

        // 仅列出当前可用操作（遵循 HIG：隐藏不可用项而不是置灰）；破坏性操作放最后并标红
        val items = ArrayList<MenuItem>()
        items.add(MenuItem("应用详情", Icons.Kind.INFO) { actionDetails(app) })
        if (!protectedApp) {
            items.add(MenuItem("强制停止", Icons.Kind.POWER) { actionForceStop(app) })
            items.add(MenuItem("清除缓存", Icons.Kind.FILE) { actionClearCache(app) })
            if (enabled) {
                items.add(MenuItem("禁用（冻结）", Icons.Kind.LOCK, warning = true, dividerBefore = true) { confirmDisable(app) })
            } else {
                items.add(MenuItem("启用", Icons.Kind.CHECK, dividerBefore = true) { applyEnabled(app, true) })
            }
            items.add(MenuItem("清除数据", Icons.Kind.WRENCH, warning = true) { confirmClearData(app) })
            items.add(MenuItem("卸载", Icons.Kind.TRASH, destructive = true, dividerBefore = true) { confirmUninstall(app) })
        } else {
            items.add(MenuItem("清除缓存", Icons.Kind.FILE) { actionClearCache(app) })
        }

        val width = 384f
        val padV = 10f
        val headerH = 104f
        val rowH = 54f
        val divH = 13f
        var height = padV + headerH + 2f
        for (item in items) {
            if (item.dividerBefore) height += divH
            height += rowH
        }
        height += padV

        val cell = menuCell
        val innerL = panel.left + 16f
        val innerR = panel.right - 16f
        val innerT = panel.top + 16f
        val innerB = panel.bottom - 16f
        val left = if (cell != null && cell.right + 24f + width <= innerR) {
            cell.right + 24f
        } else if (cell != null) {
            (cell.left - 24f - width).coerceAtLeast(innerL)
        } else {
            panel.centerX() - width / 2f
        }.coerceIn(innerL, innerR - width)
        val top = if (cell != null) cell.centerY() - height / 2f else panel.centerY() - height / 2f
        val menuTop = top.coerceIn(innerT, innerB - height)
        menuRect.set(left, menuTop, left + width, menuTop + height)

        Ui.fillRound(canvas, panel, 44f, 0x66000000)
        Ui.card(canvas, menuRect, 28f, strong = true)

        val iconTile = Ui.rect(left + 22f, menuTop + padV + 14f, left + 22f + 64f, menuTop + padV + 78f)
        Ui.fillRound(canvas, Ui.rect(iconTile.left - 3f, iconTile.top - 3f, iconTile.right + 3f, iconTile.bottom + 3f), 18f, Ui.withAlpha(p.text, 0x10))
        drawIcon(canvas, app, iconTile, 0)
        Ui.text(canvas, Ui.fitText(app.label, 24f, width - 126f, bold = true), left + 104f, menuTop + padV + 30f, 24f, p.text, bold = true)
        val meta = if (managed != null) {
            val ver = managed.versionName.ifBlank { "?" }
            "v$ver · ${app.pkg}"
        } else {
            app.pkg
        }
        Ui.text(canvas, Ui.fitText(meta, 15f, width - 122f), left + 104f, menuTop + padV + 60f, 15f, p.textDim)
        val lineColor = Ui.withAlpha(p.text, 0x1A)
        Ui.line(canvas, left + 18f, menuTop + padV + headerH - 6f, left + width - 18f, menuTop + padV + headerH - 6f, lineColor, 1f)

        menuHits.clear()
        var y = menuTop + padV + headerH + 2f
        for (item in items) {
            if (item.dividerBefore) {
                Ui.line(canvas, left + 18f, y + 6f, left + width - 18f, y + 6f, lineColor, 1f)
                y += divH
            }
            val row = Ui.rect(left + 8f, y, left + width - 8f, y + rowH)
            val tint = when {
                item.destructive -> p.danger
                item.warning -> p.warn
                else -> p.text
            }
            val cy = y + rowH / 2f
            Ui.circle(canvas, left + 38f, cy, 18f, Ui.withAlpha(tint, 0x16))
            Icons.draw(canvas, item.kind, left + 38f, cy, 20f, tint)
            Ui.text(canvas, item.label, left + 68f, cy, 21f, tint, bold = item.destructive)
            menuHits.add(row to item.action)
            y += rowH
        }
    }

    private fun drawConfirm(canvas: Canvas) {
        val p = Skin.pal
        confirmHits.clear()
        Ui.fillRound(canvas, panel, 44f, 0x99000000.toInt())
        val w = 760f
        val h = 320f
        val rect = Ui.rect(panel.centerX() - w / 2f, panel.centerY() - h / 2f, panel.centerX() + w / 2f, panel.centerY() + h / 2f)
        Ui.card(canvas, rect, 30f, strong = true)
        Ui.text(canvas, Ui.fitText(confirmTitle, 28f, w - 88f, bold = true), rect.left + 44f, rect.top + 58f, 28f, p.text, bold = true)
        val lines = wrapText(confirmMessage, 19f, w - 88f).take(5)
        lines.forEachIndexed { i, ln ->
            Ui.text(canvas, ln, rect.left + 44f, rect.top + 112f + i * 30f, 19f, p.textDim)
        }
        val cancel = Ui.rect(rect.left + 44f, rect.bottom - 88f, rect.left + 332f, rect.bottom - 32f)
        val ok = Ui.rect(rect.right - 332f, rect.bottom - 88f, rect.right - 44f, rect.bottom - 32f)
        Ui.fillRound(canvas, cancel, 18f, p.surfaceSoft)
        Ui.strokeRound(canvas, cancel, 18f, Ui.withAlpha(p.text, 0x18), 1f)
        Ui.text(canvas, "取消", cancel.centerX(), cancel.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        confirmHits.add(cancel to {
            confirmAction = null
            invalidate()
        })
        val accent = if (confirmDanger) p.danger else p.accent
        Ui.fillRound(canvas, ok, 18f, Ui.withAlpha(accent, if (p.dark) 0x2E else 0x22))
        Ui.strokeRound(canvas, ok, 18f, Ui.withAlpha(accent, 0x66), 1f)
        Ui.text(canvas, confirmOkLabel, ok.centerX(), ok.centerY(), 21f, accent, bold = true, align = Ui.Align.CENTER)
        confirmHits.add(ok to {
            val action = confirmAction
            confirmAction = null
            invalidate()
            action?.invoke()
        })
    }

    private fun showConfirm(title: String, message: String, okLabel: String, danger: Boolean, action: () -> Unit) {
        confirmTitle = title
        confirmMessage = message
        confirmOkLabel = okLabel
        confirmDanger = danger
        confirmAction = action
        invalidate()
    }

    private fun closeMenu() {
        menuApp = null
        menuManaged = null
        menuCell = null
        confirmAction = null
        invalidate()
    }

    private fun reloadApps() {
        apps = InstalledApps.query(context)
        scrollY = scrollY.coerceIn(0f, maxScroll)
        invalidate()
    }

    private fun actionDetails(app: InstalledApp) {
        closeMenu()
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", app.pkg, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) toast("无法打开应用详情")
    }

    private fun actionForceStop(app: InstalledApp) {
        if (AppManager.isProtected(context, app.pkg)) {
            toast("「${app.label}」为核心/当前应用，已保护")
            return
        }
        closeMenu()
        val ok = AppManager.forceStop(context, app.pkg)
        Logx.i(LogTags.SYS, "应用抽屉：强制停止", "pkg" to app.pkg, "ok" to ok)
        toast(if (ok) "已强制停止「${app.label}」" else "强制停止失败（需 system 包）")
    }

    private fun actionClearCache(app: InstalledApp) {
        closeMenu()
        val ok = AppManager.clearCache(context, app.pkg)
        Logx.i(LogTags.SYS, "应用抽屉：清除缓存", "pkg" to app.pkg, "ok" to ok)
        toast(if (ok) "已清除「${app.label}」缓存" else "清除缓存失败（需 system 包）")
    }

    private fun confirmDisable(app: InstalledApp) {
        showConfirm(
            "禁用（冻结）「${app.label}」？",
            "禁用后应用将从桌面与全部应用列表中隐藏且无法启动，可在「设置 → 应用管理 → 已禁用」中重新启用。",
            "禁用",
            true,
        ) { applyEnabled(app, false) }
    }

    private fun applyEnabled(app: InstalledApp, enable: Boolean) {
        closeMenu()
        val ok = AppManager.setEnabled(context, app.pkg, enable)
        Logx.i(LogTags.SYS, if (enable) "应用抽屉：启用应用" else "应用抽屉：禁用应用", "pkg" to app.pkg, "ok" to ok)
        toast(
            when {
                ok && enable -> "已启用「${app.label}」"
                ok -> "已禁用（冻结）「${app.label}」，可在应用管理→已禁用中恢复"
                enable -> "启用失败（需 system 包）"
                else -> "禁用失败（需 system 包）"
            },
        )
        if (ok) {
            reloadApps()
            onMutated()
        }
    }

    private fun confirmClearData(app: InstalledApp) {
        showConfirm(
            "清除「${app.label}」数据？",
            "将删除该应用的全部数据与登录状态（相当于恢复首次安装状态），请谨慎确认。",
            "清除",
            true,
        ) {
            closeMenu()
            val ok = AppManager.clearData(context, app.pkg)
            Logx.i(LogTags.SYS, "应用抽屉：清除数据", "pkg" to app.pkg, "ok" to ok)
            toast(if (ok) "已清除「${app.label}」数据" else "清除数据失败（需 system 包）")
            if (ok) reloadApps()
        }
    }

    private fun confirmUninstall(app: InstalledApp) {
        val managed = menuManaged
        val msg = if (managed?.isSystem == true) {
            "系统应用！卸载可能影响车机功能，仅移除当前用户可用版本并保留系统分区原始包；卸载前会自动备份 APK 到 Download/E03Backup，请谨慎确认。"
        } else {
            "卸载前会自动备份 APK 到 Download/E03Backup，随后卸载应用并删除其数据，操作不可撤销。"
        }
        showConfirm("卸载「${app.label}」？", msg, "卸载", true) {
            closeMenu()
            val backup = managed?.let { AppManager.extractApk(context, it) }
            Logx.i(LogTags.SYS, "应用抽屉：卸载前备份", "pkg" to app.pkg, "backup" to (backup ?: "失败"))
            val started = AppManager.uninstall(context, app.pkg) { success ->
                post {
                    toast(if (success) "已卸载「${app.label}」" else "卸载失败「${app.label}」")
                    reloadApps()
                    if (success) onMutated()
                }
            }
            if (started) toast("正在卸载「${app.label}」…") else toast("无法发起卸载（需 system 包）")
        }
    }

    private fun wrapText(text: String, size: Float, maxWidth: Float): List<String> {
        val out = ArrayList<String>()
        for (raw in text.split('\n')) {
            val line = raw.trimEnd()
            if (line.isEmpty()) {
                out.add("")
                continue
            }
            var start = 0
            while (start < line.length) {
                var end = start + 1
                while (end < line.length && Ui.textWidth(line.substring(start, end + 1), size) <= maxWidth) end++
                out.add(line.substring(start, end))
                start = end
            }
        }
        return out
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // ------------------------------------------------------------------ 触摸

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (confirmAction != null) {
            if (event.actionMasked == MotionEvent.ACTION_UP) {
                for ((rect, action) in confirmHits) {
                    if (rect.contains(event.x, event.y)) {
                        action()
                        return true
                    }
                }
            }
            return true
        }
        if (menuApp != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    longPressFired = false
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    if (longPressFired) {
                        longPressFired = false
                        return true
                    }
                    for ((rect, action) in menuHits) {
                        if (rect.contains(event.x, event.y)) {
                            action()
                            return true
                        }
                    }
                    closeMenu()
                }
            }
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                touchMode = 0
                scrollVel = 0f
                fling = false
                longPressFired = false
                pressCandidate = null
                pressCell = null
                if (searchRect.contains(event.x, event.y)) {
                    requestFocusFromTouch()
                    post { if (hasFocus()) showKeyboard() }
                    return super.onTouchEvent(event)
                }
                if (onPick == null && event.y in gridClip.top..gridClip.bottom) {
                    val hit = cellHits.firstOrNull { it.first.contains(event.x, event.y) }
                    if (hit != null) {
                        pressCandidate = hit.second
                        pressCell = RectF(hit.first)
                        removeCallbacks(longPressRunnable)
                        postDelayed(longPressRunnable, 450L)
                    }
                }
                if (maxScroll > 0f && event.y in gridClip.top..gridClip.bottom) {
                    touchMode = 1
                    downScroll = scrollY
                    lastY = event.y
                    lastT = SystemClock.uptimeMillis()
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > 12f || abs(event.y - downY) > 12f) {
                    removeCallbacks(longPressRunnable)
                    pressCandidate = null
                }
                if (touchMode >= 1) {
                    val dy = event.y - downY
                    if (touchMode == 1 && abs(dy) > 12f) touchMode = 2
                    if (touchMode == 2) {
                        val now = SystemClock.uptimeMillis()
                        val dt = (now - lastT).coerceAtLeast(1L)
                        val vy = (event.y - lastY) / dt
                        scrollVel = scrollVel * 0.6f + vy * 0.4f
                        scrollY = (downScroll - dy).coerceIn(0f, maxScroll)
                        lastY = event.y
                        lastT = now
                        invalidate()
                    }
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                pressCandidate = null
                pressCell = null
                if (longPressFired) {
                    longPressFired = false
                    return true
                }
                if (searchRect.contains(event.x, event.y)) {
                    if (text.isNotEmpty() && event.x >= searchRect.right - 56f &&
                        abs(event.y - searchRect.centerY()) <= 26f
                    ) {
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
                if (abs(event.x - downX) < 28f && abs(event.y - downY) < 28f) {
                    val x = event.x
                    val y = event.y
                    if (showClear && clearRect.contains(x, y)) {
                        onPick?.invoke(null)
                    } else if (!panel.contains(x, y) || closeRect.contains(x, y)) {
                        onClose()
                    } else if (y in gridClip.top..gridClip.bottom) {
                        for ((rect, app) in cellHits) {
                            if (rect.contains(x, y)) {
                                if (onPick != null) onPick.invoke(app) else onOpenApp(app)
                                break
                            }
                        }
                    }
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                pressCandidate = null
                pressCell = null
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
}
