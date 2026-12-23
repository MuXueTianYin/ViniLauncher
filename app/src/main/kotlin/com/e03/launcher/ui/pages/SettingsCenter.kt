package com.e03.launcher.ui.pages

import com.e03.launcher.core.dockToast
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.OverScroller
import com.e03.launcher.MainActivity
import com.e03.launcher.core.AdbBridge
import com.e03.launcher.core.AdbController
import com.e03.launcher.core.AdbDebug
import com.e03.launcher.core.AdbDiagnostics
import com.e03.launcher.core.AdbOutcome
import com.e03.launcher.core.AdbState
import com.e03.launcher.core.AdbSupport
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.CardLayout
import com.e03.launcher.core.CardStyle
import com.e03.launcher.core.ClimateScenes
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DayNightSync
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Design
import com.e03.launcher.core.HomeGuard
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.ImageLibrary
import com.e03.launcher.core.InstalledApps
import com.e03.launcher.core.PlatformInfo
import com.e03.launcher.core.PlatformRules
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.key.CarSignalWatcher
import com.e03.launcher.core.ScheduledTask
import com.e03.launcher.core.ScheduledTasks
import com.e03.launcher.core.Skin
import com.e03.launcher.core.SplitScreen
import com.e03.launcher.core.SystemOps
import com.e03.launcher.core.SystemPolicy
import com.e03.launcher.core.SystemSettingsCatalog
import com.e03.launcher.core.TaskScheduler
import com.e03.launcher.core.Themes
import com.e03.launcher.core.UsbStorage
import com.e03.launcher.core.WallpaperCarousel
import com.e03.launcher.core.WallpaperLibrary
import com.e03.launcher.core.Wallpapers
import com.e03.launcher.core.live.AmapNavBridge
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.LightSensorBridge
import com.e03.launcher.core.live.InstrumentCast
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.log.Diagnostics
import com.e03.launcher.core.log.LogLevel
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.LogTools
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.cloud.CloudApi
import com.e03.launcher.core.cloud.CloudCenter
import com.e03.launcher.core.media.MediaBridge
import com.e03.launcher.core.media.MediaSources
import com.e03.launcher.core.net.LanServer
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.widget.MapEmbed
import com.e03.launcher.ui.widget.WallpaperRenderer
import com.e03.launcher.ui.withOverlayOpacity
import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** 双栏 Canvas 设置中心：左分组导航、右内容页；未接入入口显示占位页。 */
class SettingsCenter(
    context: Context,
    private val prefs: Prefs,
    private val state: DeskState,
    initialProfile: PlatformInfo,
    private val versionName: String,
    private val versionCode: Long,
    private val onThemeModeChange: (String) -> Unit,
    private val onAccentChange: (Int) -> Unit = {},
    private val applySystemPolicy: () -> Boolean,
    private val onSourceChanged: (String) -> Unit,
    private val onUiPrefsChanged: () -> Unit,
    private val onWallpaperChanged: () -> Unit,
    private val onAddWallpapers: (String) -> Unit,
    private val onPickSplitApp: () -> Unit = {},
    private val onSplitAppChanged: () -> Unit = {},
    private val onPickRightApp: () -> Unit = {},
    private val onRightAppChanged: () -> Unit = {},
    private val onReloadSplit: () -> Unit = {},
    private val onReprobe: () -> Unit,
    private val onClose: () -> Unit,
    private val onCardLayoutChanged: () -> Unit = {},
    private val onCardStyleChanged: () -> Unit = {},
    private val onOpenQuickEdit: () -> Unit = {},
    private val onOpenAppManager: () -> Unit = {},
    private val onOpenAutoStart: () -> Unit = {},
    private val onOpenBootApps: () -> Unit = {},
    private val onPickKeyApp: () -> Unit = {},
    initialKey: String = "boot",
) : View(context) {
    var profile: PlatformInfo = initialProfile
        set(value) { field = value; invalidate() }

    private data class NavItem(val key: String, val label: String, val group: String)
    private data class Hit(val rect: RectF, val wallpaperId: String? = null, val action: () -> Unit)
    private data class SliderHit(val rect: RectF, val min: Int, val max: Int, val onChange: (Int) -> Unit)

    private val leftPanel = Ui.rect(24f, Design.STATUS_BAR_H, 396f, 1056f)
    private val leftOutline = Path().apply { addRoundRect(leftPanel, 28f, 28f, Path.Direction.CW) }
    private val previewClip = Path()
    private val scrimPaint = android.graphics.Paint()
    private val rightPanel = Ui.rect(420f, Design.STATUS_BAR_H, 1896f, 1056f)
    private val closeRect = Ui.rect(1816f, 70f, 1868f, 122f)
    private val hits = ArrayList<Hit>()
    private val pickerHits = ArrayList<Hit>()
    private val editorHits = ArrayList<Hit>()
    private val sliders = ArrayList<SliderHit>()
    private val cardStore = CardLayout.PrefsStore(prefs)
    private val cloudListener: () -> Unit = { invalidate() }
    private var pickerOpen = false
    private var taskEditorOpen = false
    private var draftConditionIdx = 1
    private var draftActionIdx = 0
    private var draftDelayIdx = 2
    private var draftTarget = ""
    private var taskTargets: List<Pair<String, String>> = emptyList()
    private var activeSlider: SliderHit? = null
    private var issState: String? = null
    private var issLoading = false
    /** 重启车机确认态：0 无，1 重启，2 关机；powerBusy 时禁止重复触发。 */
    private var powerArmed = 0
    private var powerBusy = false
    private val powerSteps = ArrayList<String>()
    private val thumbRequested = HashSet<String>()
    private var rightScroll = 0f
    private var rightMaxScroll = 0f
    private var rightTouchActive = false
    private var rightDragging = false
    private var rightDownY = 0f
    private var rightLastY = 0f
    private var rightLastT = 0L
    private var rightVelocity = 0f
    private var hitOffsetY = 0f
    private var scrollHitFilter = false
    /** 环境优化确认弹窗：0 无，1 禁用360，2 禁用OTA，3 恢复360，4 恢复OTA。 */
    private var envConfirm = 0
    private val rightScroller by lazy { OverScroller(context) }
    private val rightFlingRunnable = object : Runnable {
        override fun run() {
            if (rightScroller.computeScrollOffset()) {
                rightScroll = rightScroller.currY.toFloat().coerceIn(0f, rightMaxScroll)
                invalidate()
                postOnAnimation(this)
            } else {
                invalidate()
            }
        }
    }
    private enum class PermStep { RUNTIME, HOME, NOTIFY, BATTERY, OVERLAY }
    private data class PermRow(
        val title: String,
        val status: String,
        val ok: Boolean,
        val actionLabel: String? = null,
        val action: (() -> Unit)? = null,
        val step: PermStep? = null,
    )
    private var permFlowActive = false
    private var permFlowSteps: List<PermStep> = emptyList()
    private var permFlowIndex = 0
    private var permPendingStep: PermStep? = null
    private var permHostLeft = false
    private val permRuntimeFallback = Runnable {
        if (permFlowActive && permPendingStep == PermStep.RUNTIME) {
            Logx.w(LogTags.SETTING, "一键申请权限运行时权限回调超时，继续下一项")
            completePermStepAndContinue()
        }
    }
    private val cardColors = listOf(
        "跟随主题" to 0,
        "墨蓝" to 0xFF16202E.toInt(),
        "暮紫" to 0xFF2A2038.toInt(),
        "暖棕" to 0xFF332820.toInt(),
        "石墨" to 0xFF1E2228.toInt(),
        "奶白" to 0xFFF4F1EA.toInt(),
    )
    private var adbLast = ""
    private var adbState: AdbState? = null
    private var adbSupport: AdbSupport? = null
    private var caps: List<Pair<SystemOps.Capability, Boolean>>? = null
    private var capsLoading = false
    private var usbVolumes: List<UsbStorage.Volume> = emptyList()
    private var usbVolumeIdx = 0
    private var usbDir: File? = null
    private var usbEntries: List<UsbStorage.Entry> = emptyList()
    private var usbLoading = false
    private var usbBusy = false
    private var usbScanned = false // 仅手动刷新后为 true；禁止 draw 循环自动扫盘
    private var usbScroll = 0f
    private var usbMaxScroll = 0f
    private var usbDeleteTarget: UsbStorage.Entry? = null
    private var selectedKey = when (initialKey) {
        "landebug" -> "lan"
        "ambient" -> "p360" // 氛围灯入口已下线
        else -> initialKey
    }
    private var downX = 0f
    private var downY = 0f
    private var navScroll = 0f
    private var navMaxScroll = 0f
    private var navAutoScroll = true
    private var navTouchActive = false
    private var navDragging = false
    private var navDownY = 0f
    private var navLastY = 0f
    private var navLastT = 0L
    private var navVelocity = 0f
    private val navScroller by lazy { OverScroller(context) }
    private val navFlingRunnable = object : Runnable {
        override fun run() {
            if (navScroller.computeScrollOffset()) {
                navScroll = navScroller.currY.toFloat().coerceIn(0f, navMaxScroll)
                invalidate()
                postOnAnimation(this)
            } else {
                invalidate()
            }
        }
    }

    private val navGroups = listOf(
        "智能功能" to listOf(
            NavItem("boot", "启动与开机", "智能功能"),
            NavItem("cluster", "方控仪表", "智能功能"),
            NavItem("media", "媒体源", "智能功能"),
        ),
        "布局与显示" to listOf(
            NavItem("daynight", "日夜模式", "布局与显示"),
            NavItem("wallpaper", "壁纸", "布局与显示"),
            NavItem("cards", "桌面卡片", "布局与显示"),
            NavItem("lyrics", "歌词", "布局与显示"),
            NavItem("dualpip", "分屏与画中画", "布局与显示"),
            NavItem("dock", "Dock 与导航栏", "布局与显示"),
            NavItem("overlays", "弹窗与浮层", "布局与显示"),
        ),
        "应用" to listOf(
            NavItem("apps", "应用管理", "应用"),
            NavItem("usbfiles", "U盘文件", "应用"),
            NavItem("autostart", "自启动管理", "应用"),
        ),
        "网络与升级" to listOf(
            NavItem("lan", "局域网", "网络与升级"),
            NavItem("apkstore", "云端应用", "网络与升级"),
            NavItem("update", "在线更新", "网络与升级"),
        ),
        "车控" to listOf(
            NavItem("p360", "360 环影", "车控"),
            NavItem("autostop", "启停控制", "车控"),
            NavItem("hvac", "空调联动", "车控"),
            NavItem("carinfo", "车辆信息", "车控"),
            NavItem("hotspot", "自动热点", "车控"),
            NavItem("adb", "ADB 调试", "车控"),
        ),
        "系统" to listOf(
            NavItem("oemsettings", "原厂设置", "系统"),
            NavItem("native", "默认设置", "系统"),
            NavItem("env", "环境优化", "系统"),
            NavItem("diagnostics", "系统诊断", "系统"),
            NavItem("restart", "重启车机", "系统"),
            NavItem("logs", "诊断日志", "系统"),
            NavItem("about", "关于", "系统"),
        ),
    )

    private val navItems = navGroups.flatMap { it.second }
    private val navHits = ArrayList<Pair<RectF, String>>()

    override fun onDraw(canvas: Canvas) {
        withOverlayOpacity(prefs.dialogOpacity) { drawContent(canvas) }
    }

    private fun drawContent(canvas: Canvas) {
        val p = Skin.pal
        hits.clear()
        pickerHits.clear()
        editorHits.clear()
        sliders.clear()
        navHits.clear()
        scrimPaint.color = p.scrim
        canvas.drawRect(0f, Design.STATUS_BAR_H, 1920f, 1080f, scrimPaint)
        Ui.card(canvas, leftPanel, 28f, strong = true)
        Ui.card(canvas, rightPanel, 28f, strong = true)

        drawNav(canvas)
        drawPage(canvas)
        drawClose(canvas)
        if (pickerOpen) drawSourcePicker(canvas)
        if (taskEditorOpen) drawTaskEditor(canvas)
    }

    private fun drawNav(c: Canvas) {
        val p = Skin.pal
        val pitch = 44f
        val rowH = 40f
        val headerStep = 35f
        val startCenter = 30f
        val viewH = leftPanel.height()
        // 先量内容总高与当前选中项位置（用于滚动范围与打开时自动定位）
        var cy = startCenter
        var selectedCenter = -1f
        for ((_, items) in navGroups) {
            cy += headerStep
            for (item in items) {
                if (item.key == selectedKey) selectedCenter = cy
                cy += pitch
            }
        }
        val contentH = cy
        navMaxScroll = (contentH - viewH).coerceAtLeast(0f)
        if (navAutoScroll) {
            navAutoScroll = false
            navScroller.abortAnimation()
            navScroll = if (selectedCenter > 0f) (selectedCenter - viewH / 2f).coerceIn(0f, navMaxScroll) else 0f
        }
        navScroll = navScroll.coerceIn(0f, navMaxScroll)
        c.save()
        c.clipPath(leftOutline)
        var y = leftPanel.top + startCenter - navScroll
        for ((group, items) in navGroups) {
            Ui.text(c, group, 54f, y, 17f, p.textFaint, bold = true)
            y += headerStep
            for (item in items) {
                val selected = item.key == selectedKey
                val row = Ui.rect(34f, y - rowH / 2f, 388f, y + rowH / 2f)
                if (row.bottom >= leftPanel.top && row.top <= leftPanel.bottom) {
                    if (selected) {
                        Ui.fillRound(c, row, 16f, p.accentSoft)
                        Ui.fillRound(c, Ui.rect(34f, y - 11f, 38f, y + 11f), 2f, p.accent)
                    }
                    val (kind, tint) = navGlyph(item.key)
                    Ui.fillRound(c, Ui.rect(49f, y - 14f, 77f, y + 14f), 8f, tint)
                    Icons.draw(c, kind, 63f, y, 16f, 0xFFFFFFFF.toInt())
                    Ui.text(
                        c,
                        Ui.fitText(item.label, 22f, 388f - 92f - 8f, bold = selected),
                        92f, y, 22f,
                        if (selected) p.accentLight else p.text,
                        bold = selected,
                    )
                    navHits.add(row to item.key)
                }
                y += pitch
            }
        }
        c.restore()
        if (navMaxScroll > 0f) {
            val trackTop = leftPanel.top + 18f
            val trackBottom = leftPanel.bottom - 18f
            val trackH = trackBottom - trackTop
            val thumbH = (trackH * viewH / contentH).coerceAtLeast(44f)
            val frac = (navScroll / navMaxScroll).coerceIn(0f, 1f)
            val top = trackTop + (trackH - thumbH) * frac
            val active = navDragging || !navScroller.isFinished
            Ui.fillRound(c, Ui.rect(385f, top, 389f, top + thumbH), 2f, Ui.withAlpha(p.text, if (active) 0x66 else 0x33))
        }
    }

    private fun navGlyph(key: String): Pair<Icons.Kind, Int> = when (key) {
        "boot" -> Icons.Kind.POWER to 0xFF30D158.toInt()
        "cluster" -> Icons.Kind.GEAR to 0xFF8E8E93.toInt()
        "media" -> Icons.Kind.MUSIC to 0xFFFF375F.toInt()
        "daynight" -> Icons.Kind.SUN to 0xFFFFD60A.toInt()
        "wallpaper" -> Icons.Kind.IMAGE to 0xFF0A84FF.toInt()
        "cards" -> Icons.Kind.GRID to 0xFFBF5AF2.toInt()
        "lyrics" -> Icons.Kind.LYRICS to 0xFF64D2FF.toInt()
        "dualpip" -> Icons.Kind.SPLIT to 0xFF5E5CE6.toInt()
        "dock" -> Icons.Kind.DOCK to 0xFF0A84FF.toInt()
        "overlays" -> Icons.Kind.LAYERS to 0xFF8E8E93.toInt()
        "apps" -> Icons.Kind.GRID to 0xFF0A84FF.toInt()
        "autostart" -> Icons.Kind.ACTIVITY to 0xFF30D158.toInt()
        "lan" -> Icons.Kind.WIFI to 0xFF0A84FF.toInt()
        "apkstore" -> Icons.Kind.CLOUD to 0xFF64D2FF.toInt()
        "update" -> Icons.Kind.UPDATE to 0xFF30D158.toInt()
        "usbfiles" -> Icons.Kind.FILE to 0xFF64D2FF.toInt()
        "p360" -> Icons.Kind.CAMERA to 0xFF8E8E93.toInt()
        "autostop" -> Icons.Kind.POWER to 0xFFFF9F0A.toInt()
        "hvac" -> Icons.Kind.FAN to 0xFF5AC8FA.toInt()
        "carinfo" -> Icons.Kind.CAR to 0xFFFF453A.toInt()
        "hotspot" -> Icons.Kind.WIFI to 0xFFFF9F0A.toInt()
        "adb" -> Icons.Kind.WRENCH to 0xFF8E8E93.toInt()
        "oemsettings" -> Icons.Kind.GEAR to 0xFF8E8E93.toInt()
        "native" -> Icons.Kind.HOME to 0xFF0A84FF.toInt()
        "env" -> Icons.Kind.WRENCH to 0xFF30D158.toInt()
        "diagnostics" -> Icons.Kind.ACTIVITY to 0xFFFF453A.toInt()
        "restart" -> Icons.Kind.POWER to 0xFFFF453A.toInt()
        "logs" -> Icons.Kind.FILE to 0xFFFF9F0A.toInt()
        else -> Icons.Kind.INFO to 0xFF8E8E93.toInt()
    }

    private fun drawClose(c: Canvas) {
        val p = Skin.pal
        Ui.pill(c, closeRect, p.surfaceSoft, p.stroke)
        Icons.draw(c, Icons.Kind.CLOSE, closeRect.centerX(), closeRect.centerY(), 20f, p.text)
        hit(closeRect) { onClose() }
    }

    private fun drawPage(c: Canvas) {
        val item = navItems.firstOrNull { it.key == selectedKey }
        val title = item?.label ?: "设置"
        Ui.text(c, title, 460f, 100f, 44f, Skin.pal.text, bold = true)
        if (selectedKey == "wallpaper") {
            if (editingWallpapers) {
                button(c, 1210f, 76f, "取消", 160f) { finishWallpaperEdit() }
                button(c, 1390f, 76f, "管理所选（${wallSelection.size}）", 300f) {
                    if (wallSelection.isNotEmpty()) manageWallpapers()
                }
            } else {
                button(c, 1260f, 76f, "多选", 150f) { editingWallpapers = true; invalidate() }
                button(c, 1430f, 76f, "＋ 添加壁纸", 260f) { onAddWallpapers(wallFilter.ifEmpty { "both" }) }
            }
        }
        // 内容较多的页（360 / 云端应用 / 关于 / 日夜 / 壁纸）：内容区可上下滚动（标题固定，仅裁剪标题下方区域）
        if (selectedKey == "boot" || selectedKey == "cluster" || selectedKey == "p360" || selectedKey == "apkstore" || selectedKey == "about" ||
            selectedKey == "daynight" || selectedKey == "wallpaper" || selectedKey == "lan" || selectedKey == "hvac" || selectedKey == "usbfiles" ||
            selectedKey == "adb"
        ) {
            val tasks = if (selectedKey == "boot") ScheduledTasks.load(prefs) else emptyList()
            rightMaxScroll = when (selectedKey) {
                "boot" -> if (tasks.isEmpty()) 56f else 580f
                "cluster" -> if (prefs.keysEnhanced) 300f else 52f
                "p360" -> camera360ScrollMax()
                "hvac" -> hvacScrollMax()
                "usbfiles" -> usbScrollMax()
                "adb" -> 80f
                "apkstore" -> apkStoreScrollMax()
                "about" -> 0f
                "daynight" -> dayNightScrollMax()
                "lan" -> lanScrollMax()
                else -> wallpaperScrollMax()
            }
            rightScroll = rightScroll.coerceIn(0f, rightMaxScroll)
            c.save()
            c.clipRect(rightPanel.left, 150f, rightPanel.right, rightPanel.bottom)
            c.translate(0f, -rightScroll)
            hitOffsetY = -rightScroll
            scrollHitFilter = true
            when (selectedKey) {
                "boot" -> { drawBoot(c); drawTasks(c, tasks) }
                "cluster" -> drawCluster(c)
                "p360" -> drawCamera360(c)
                "hvac" -> drawAutoHvac(c)
                "usbfiles" -> drawUsbFiles(c)
                "adb" -> drawAdb(c)
                "apkstore" -> drawApkStore(c)
                "about" -> drawAbout(c)
                "daynight" -> drawDayNight(c)
                "lan" -> drawLan(c)
                else -> drawWallpaper(c)
            }
            scrollHitFilter = false
            hitOffsetY = 0f
            c.restore()
            if (rightMaxScroll > 0f) {
                val trackTop = 170f
                val trackH = rightPanel.bottom - 24f - trackTop
                val thumbH = (trackH * 0.45f).coerceAtLeast(44f)
                val frac = (rightScroll / rightMaxScroll).coerceIn(0f, 1f)
                val top = trackTop + (trackH - thumbH) * frac
                Ui.fillRound(c, Ui.rect(1878f, top, 1882f, top + thumbH), 2f, Ui.withAlpha(Skin.pal.text, 0x33))
            }
            return
        }
        if (rightScroll != 0f || rightMaxScroll != 0f) {
            rightScroller.abortAnimation()
            rightScroll = 0f
            rightMaxScroll = 0f
        }
        when (selectedKey) {
            "media" -> drawMedia(c)
            "lyrics" -> drawLyrics(c)
            "p360" -> drawCamera360(c)
            "dock" -> drawSystemBars(c)
            "native" -> drawNative(c)
            "daynight" -> drawDayNight(c)
            "wallpaper" -> drawWallpaper(c)
            "cards" -> drawCards(c)
            "dualpip" -> drawSplit(c)
            "apps" -> drawModuleEntry(c, "apps")
            "autostart" -> drawModuleEntry(c, "autostart")
            "overlays" -> drawOverlays(c)
            "autostop" -> drawAutostop(c)
            "usbfiles" -> drawUsbFiles(c)
            "hvac" -> drawAutoHvac(c)
            "oemsettings" -> drawOemSettings(c)
            "env" -> drawEnv(c)
            "carinfo" -> drawVehicleInfo(c)
            "apkstore" -> drawApkStore(c)
            "update" -> drawUpdate(c)
            "diagnostics" -> drawDiagnostics(c)
            "restart" -> drawRestart(c)
            "logs" -> drawLogs(c)
            "hotspot" -> drawHotspot(c)
            "adb" -> drawAdb(c)
            else -> drawPlaceholder(c)
        }
    }

    private fun drawPlaceholder(c: Canvas) {
        val p = Skin.pal
        Ui.text(c, "该功能暂未接入本轮", 460f, 220f, 24f, p.textDim)
        Ui.text(c, "当前版本保留入口占位，后续再逐步完善。", 460f, 262f, 19f, p.textFaint)
    }

    /** 应用管理 / 自启动管理模块在设置右侧的概览入口（点击左侧导航直接打开对应模块页）。 */
    private fun drawModuleEntry(c: Canvas, key: String) {
        val p = Skin.pal
        if (key == "apps") {
            val all = runCatching { AppManager.listApps(context) }.getOrDefault(emptyList())
            val user = all.count { !it.isSystem }
            val disabled = all.count { !it.enabled }
            section(c, "应用概览", 166f)
            group(c, 186f, 330f)
            valueRow(c, 222f, "已安装应用", "共 ${all.size} 个 · 个人 $user · 系统 ${all.size - user}")
            line(c, 258f)
            valueRow(c, 294f, "已禁用应用", "$disabled 个")
            section(c, "应用管理", 372f)
            group(c, 392f, 494f)
            actionRow(
                c,
                442f,
                "操作面板",
                "启动 / 强制停止 / 禁用启用 / 卸载 / 清数据 / 清缓存 / 提取 APK / 详情",
                listOf("打开" to onOpenAppManager),
            )
            Ui.text(c, "核心应用与当前桌面已保护；危险操作需二次确认；完整操作需要 system 包（平台签名 + uid 1000）。", 460f, 536f, 18f, p.textFaint)
        } else {
            val list = runCatching { AppManager.listBootReceivers(context, false) }.getOrDefault(emptyList())
            val disabled = list.count { !it.enabled }
            section(c, "自启动概览", 166f)
            group(c, 186f, 330f)
            valueRow(c, 222f, "个人应用开机接收器", "共 ${list.size} 个 · 已禁止 $disabled 个")
            line(c, 258f)
            valueRow(c, 294f, "管理范围", "BOOT_COMPLETED 开机广播")
            section(c, "自启动管理", 372f)
            group(c, 392f, 494f)
            actionRow(
                c,
                442f,
                "接收器列表",
                "按接收器禁止 / 允许开机自启，可切换显示系统应用",
                listOf("打开" to onOpenAutoStart),
            )
            Ui.text(c, "核心应用已自动保护；仅切换开机广播接收器组件，不卸载应用本体。", 460f, 536f, 18f, p.textFaint)
        }
    }

    // ---------------------------------------------------------------- 启动与开机

    private fun drawBoot(c: Canvas) {
        val p = Skin.pal
        section(c, "开机自启", 166f)
        group(c, 186f, 384f)
        switchRow(c, 218f, "桌面开机启动", prefs.bootAutostart) {
            prefs.bootAutostart = it
            invalidate()
        }
        line(c, 252f)
        switchRow(c, 288f, "自动切换驾驶模式", prefs.startSwitchEnabled) {
            prefs.startSwitchEnabled = it
            invalidate()
        }
        line(c, 316f)
        chipRow(c, 350f, "目标驾驶模式", Prefs.DRIVE_MODE_LABELS.asList(), Prefs.DRIVE_MODES.indexOf(prefs.startSwitchMode)) { idx ->
            prefs.startSwitchMode = Prefs.DRIVE_MODES[idx]
            invalidate()
        }
        Ui.text(c, "关闭「桌面开机启动」后，开机停在系统桌面，需要手动打开 viniLauncher。", 460f, 442f, 19f, p.textDim)
        Ui.text(c, "说明：真实车机不一定向普通应用派发 BOOT_COMPLETED，开机自启需实车验证。", 460f, 476f, 18f, p.textFaint)
        section(c, "开机启动应用（任意应用）", 520f)
        group(c, 540f, 744f)
        switchRow(c, 572f, "启用开机启动应用", prefs.bootAppsEnabled) {
            prefs.bootAppsEnabled = it
            invalidate()
        }
        line(c, 602f)
        chipRow(c, 630f, "启动延时", Prefs.BOOT_APPS_DELAY_OPTIONS.map { "${it} 秒" }, Prefs.BOOT_APPS_DELAY_OPTIONS.indexOf(prefs.bootAppsDelaySec)) { idx ->
            prefs.bootAppsDelaySec = Prefs.BOOT_APPS_DELAY_OPTIONS[idx]
            invalidate()
        }
        line(c, 660f)
        actionRow(c, 692f, "开机启动列表", "已选 ${prefs.bootAppsList.size} 个应用", listOf("管理" to onOpenBootApps))
        Ui.text(c, "按顺序拉起，已在前台跳过，每次开机只执行一次；默认音乐源由音乐自启动接管避免重复。", 460f, 772f, 18f, p.textFaint)
    }

    // ---------------------------------------------------------------- 按键增强

    private val refreshKeys = Runnable { if (selectedKey == "cluster") invalidate() }

    private fun drawKeys(c: Canvas) {
        removeCallbacks(refreshKeys)
        postDelayed(refreshKeys, 750L)
        val enabled = prefs.keysEnhanced
        section(c, "语音助手 / * 键", 166f)
        // 启用时多两行动作 chips（回家/公司），组高略增；地址仅在高德内设置
        group(c, 186f, if (enabled) 560f else 256f)
        switchRow(c, 220f, "启用按键增强", prefs.keysEnhanced) {
            prefs.keysEnhanced = it
            invalidate()
        }
        if (enabled) {
            line(c, 254f)
            keySlot(c, 292f, "单击", prefs.voiceClickAction, { prefs.voiceClickAction = it }, prefs.voiceClickMode, { prefs.voiceClickMode = it })
            keySlot(c, 382f, "双击", prefs.voiceDoubleAction, { prefs.voiceDoubleAction = it }, prefs.voiceDoubleMode, { prefs.voiceDoubleMode = it })
            keySlot(c, 472f, "长按", prefs.voiceLongAction, { prefs.voiceLongAction = it }, prefs.voiceLongMode, { prefs.voiceLongMode = it })
            Ui.text(c, "「回家 / 公司」使用高德内已保存地址；请先在高德设置家与公司。", 460f, 540f, 17f, Skin.pal.textFaint)
        }

        val baseY = if (enabled) 0f else -248f
        section(c, "方控多媒体键接管", 566f + baseY)
        group(c, 586f + baseY, 886f + baseY)
        switchRow(c, 616f + baseY, "接管方向盘多媒体键（上/下一曲、播放暂停）", prefs.mediaKeyTakeover) {
            prefs.mediaKeyTakeover = it
            CarSignalWatcher.sync(context, it)
            invalidate()
        }
        line(c, 646f + baseY)
        Ui.text(c, "车控信号：订阅原车 29500/29502 方向键信号（car_signal），不改原厂组件", 460f, 678f + baseY, 18f, Skin.pal.textFaint)
        line(c, 716f + baseY)
        val lastKey = prefs.lastKeyDiag.ifEmpty { "还没收到（在车上按一下方控键）" }
        valueRow(c, 744f + baseY, "最近按键", lastKey)
        line(c, 772f + baseY)
        valueRow(c, 800f + baseY, "当前播放器", MediaBridge.get().currentPackage().ifBlank { "无媒体会话" })
        line(c, 828f + baseY)
        actionRow(
            c,
            856f + baseY,
            "自测",
            "模拟一次方控按键，验证接管是否生效",
            listOf(
                "单击" to {
                    KeyRuntimeBridge.simulate(context, "CLICK")
                    invalidate()
                },
                "长按" to {
                    KeyRuntimeBridge.simulate(context, "LONG")
                    invalidate()
                },
            ),
        )

    }

    private fun keySlot(
        c: Canvas,
        y: Float,
        label: String,
        action: Int,
        onAction: (Int) -> Unit,
        mode: Int,
        onMode: (Int) -> Unit,
    ) {
        val idx = Prefs.KEY_ACTION_VALUES.indexOf(action).coerceAtLeast(0)
        chipRow(c, y, label, Prefs.KEY_ACTION_LABELS.asList(), idx) { i ->
            onAction(Prefs.KEY_ACTION_VALUES[i])
            invalidate()
        }
        if (action == Prefs.ACTION_DRIVE_MODE) {
            val mIdx = Prefs.DRIVE_MODES.indexOf(mode).coerceAtLeast(1)
            chipRow(c, y + 34f, "目标驾驶模式", Prefs.DRIVE_MODE_LABELS.asList(), mIdx) { i ->
                onMode(Prefs.DRIVE_MODES[i])
                invalidate()
            }
        }
        if (action == Prefs.ACTION_OPEN_APP) {
            val pkg = prefs.voiceOpenAppPkg
            val label = if (pkg.isBlank()) {
                "未选择（点击选择）"
            } else {
                runCatching {
                    val pm = context.packageManager
                    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
                }.getOrDefault(pkg)
            }
            valueRow(c, y + 34f, "目标应用", label, clickable = true) { onPickKeyApp() }
        }
    }

    // ---------------------------------------------------------------- 方控仪表

    private fun drawCluster(c: Canvas) {
        val p = Skin.pal
        drawKeys(c)
        val dy = if (prefs.keysEnhanced) 460f else 212f
        section(c, "仪表盘投屏（DIM）", 470f + dy)
        group(c, 490f + dy, 760f + dy)
        switchRow(c, 520f + dy, "导航投屏（高德 → 仪表）", prefs.dimNavCast) { on ->
            prefs.dimNavCast = on
            InstrumentCast.sync(context)
            invalidate()
        }
        line(c, 550f + dy)
        switchRow(c, 580f + dy, "媒体投屏（歌名/歌手/专辑/封面）", prefs.dimMediaCast) { on ->
            prefs.dimMediaCast = on
            InstrumentCast.sync(context)
            invalidate()
        }
        line(c, 610f + dy)
        valueRow(c, 638f + dy, "DIM 连接", InstrumentCast.status())
        line(c, 664f + dy)
        valueRow(c, 692f + dy, "投屏状态", "导航：${InstrumentCast.navStatus()} · 媒体：${InstrumentCast.mediaStatus()}")
        Ui.text(c, "双接口反射：AdaptAPI DimInteraction + 原车 DiServer。", 460f, 808f + dy, 18f, p.textFaint)
        Ui.text(c, "模拟器无 DIM 服务会显示不可用且不崩溃，实车投屏效果待真机验证。", 460f, 840f + dy, 18f, p.textFaint)
    }

    // ---------------------------------------------------------------- 媒体源

    private fun drawMedia(c: Canvas) {
        val p = Skin.pal
        val current = MediaSources.byId(prefs.defaultMusicSource)
        group(c, 158f, 288f)
        valueRow(c, 194f, "默认媒体源", current.label, clickable = true) {
            pickerOpen = true
            invalidate()
        }
        line(c, 224f)
        switchRow(c, 258f, "启动后自动启动并播放", prefs.autoLaunchMediaApp) {
            prefs.autoLaunchMediaApp = it
            invalidate()
        }
        Ui.text(c, "通用音乐 / 蓝牙 / USB 为兜底来源，不锁定具体播放器包。", 460f, 318f, 18f, p.textFaint)
        section(c, "媒体来源（固定 9 个）", 360f)
        group(c, 382f, 662f)
        val left = MediaSources.LIST.take(5)
        val right = MediaSources.LIST.drop(5)
        drawSourceColumn(c, left, 460f, 424f)
        drawSourceColumn(c, right, 1160f, 424f)
    }

    private fun drawSourceColumn(c: Canvas, list: List<com.e03.launcher.core.media.MediaSource>, x: Float, startY: Float) {
        val p = Skin.pal
        list.forEachIndexed { i, source ->
            val y = startY + i * 54f
            Ui.text(c, source.label, x, y, 21f, p.text)
            val status = MediaSources.status(context, source)
            val selected = source.id == prefs.defaultMusicSource
            val pill = Ui.rect(x + 470f, y - 17f, x + 590f, y + 17f)
            val fill = when {
                selected -> p.accent
                status == "已安装" -> p.accentSoft
                else -> p.surfaceSoft
            }
            Ui.pill(c, pill, fill, if (status == "已安装" || selected) null else p.stroke)
            Ui.text(
                c,
                if (selected) "当前" else status,
                pill.centerX(),
                pill.centerY(),
                18f,
                if (selected) p.accentInk else if (status == "已安装") p.accentLight else p.textDim,
                bold = status == "已安装" || selected,
                align = Ui.Align.CENTER,
            )
            hit(Ui.rect(x - 10f, y - 22f, x + 600f, y + 22f)) {
                prefs.defaultMusicSource = source.id
                prefs.musicSource = source.id
                onSourceChanged(source.id)
                invalidate()
            }
        }
    }

    private fun drawSourcePicker(c: Canvas) {
        val p = Skin.pal
        val panel = Ui.rect(1330f, 120f, 1860f, 760f)
        Ui.card(c, panel, 24f, strong = true)
        Ui.text(c, "切换音乐来源", panel.left + 28f, 156f, 27f, p.text, bold = true)
        MediaSources.LIST.forEachIndexed { i, source ->
            val y = 206f + i * 54f
            val row = Ui.rect(panel.left + 16f, y - 22f, panel.right - 16f, y + 22f)
            if (source.id == prefs.defaultMusicSource) Ui.fillRound(c, row, 20f, p.accentSoft)
            Ui.circle(c, panel.left + 46f, y, 8f, source.color)
            Ui.text(c, source.label, panel.left + 68f, y, 22f, p.text, bold = source.id == prefs.defaultMusicSource)
            Ui.text(
                c,
                if (source.id == prefs.defaultMusicSource) "当前" else MediaSources.status(context, source),
                panel.right - 34f,
                y,
                19f,
                if (source.id == prefs.defaultMusicSource) p.accentLight else p.textDim,
                align = Ui.Align.RIGHT,
            )
            pickerHits.add(Hit(row) {
                prefs.defaultMusicSource = source.id
                prefs.musicSource = source.id
                pickerOpen = false
                onSourceChanged(source.id)
                invalidate()
            })
        }
    }

    // ---------------------------------------------------------------- 歌词

    private fun drawLyrics(c: Canvas) {
        val p = Skin.pal
        section(c, "桌面歌词", 166f)
        group(c, 186f, 396f)
        switchRow(c, 220f, "显示桌面歌词", prefs.sceneLyricEnabled) {
            prefs.sceneLyricEnabled = it
            onUiPrefsChanged()
            invalidate()
        }
        line(c, 254f)
        switchRow(c, 288f, "播放器无歌词时联网查询", prefs.onlineLyricEnabled) {
            prefs.onlineLyricEnabled = it
            invalidate()
        }
        line(c, 322f)
        chipRow(c, 360f, "歌词字号（${prefs.sceneLyricScalePct}%）", listOf("缩小", "默认", "放大"), -1) { idx ->
            prefs.sceneLyricScalePct = when (idx) {
                0 -> prefs.sceneLyricScalePct - 10
                1 -> 100
                else -> prefs.sceneLyricScalePct + 10
            }
            onUiPrefsChanged()
            invalidate()
        }
        Ui.text(c, "歌词优先使用播放器自带内容；联网兜底会按歌名/歌手查询公开歌词接口。", 460f, 436f, 18f, p.textFaint)
    }

    // ---------------------------------------------------------------- 系统环境检测与优化（参考 HYWebview check.html）

    private fun drawEnv(c: Canvas) {
        val p = Skin.pal
        val storageOk = storagePermissionsNeeded().isEmpty()
        val installGranted = checkPermission("android.permission.INSTALL_PACKAGES")
        val installAllowed = Build.VERSION.SDK_INT < 26 || installGranted ||
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        val overlayDraw = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        val overlayOk = overlayDraw || checkPermission("android.permission.INTERNAL_SYSTEM_WINDOW")
        val notifyOk = MediaBridge.get().notificationAccessGranted(context)
        val gpsOk = checkPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) ||
            checkPermission(android.Manifest.permission.ACCESS_FINE_LOCATION)
        val rows = listOf(
            PermRow("文件读写权限", if (storageOk) "已获得权限" else "未授权（文件/壁纸需要）", storageOk,
                if (!storageOk) "去申请" else null, { requestRuntimePermissions() }),
            PermRow(
                "安装 APK 文件",
                when {
                    installGranted -> "已获得权限（系统安装权限）"
                    installAllowed -> "已获得权限"
                    else -> "未允许（安装第三方 APK 需要）"
                },
                installAllowed,
                if (!installAllowed) "去设置" else null,
                {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }
                    invalidate()
                },
            ),
            PermRow(
                "悬浮窗权限",
                when {
                    overlayDraw -> "已获得权限"
                    overlayOk -> "已获得权限（系统包免申请）"
                    else -> "未允许（全局悬浮菜单/Dock 需要）"
                },
                overlayOk,
                if (!overlayOk) "去授权" else null,
                {
                    openOverlaySettings()
                    invalidate()
                },
            ),
            PermRow(
                "通知使用权（媒体信息）",
                if (notifyOk) "已获得权限" else "未授权（仪表/媒体信息读取需要）",
                notifyOk,
                if (!notifyOk) "一键授权" else null,
                { requestMediaAccess() },
            ),
            PermRow(
                "GPS 定位权限",
                if (gpsOk) "已获得权限" else "未授权（地图/天气需要）",
                gpsOk,
                if (!gpsOk) "去申请" else null,
                { requestRuntimePermissions() },
            ),
        )
        section(c, "环境检测", 166f)
        group(c, 186f, 404f)
        rows.forEachIndexed { i, row ->
            val y = 186f + 10f + 20f + i * 40f
            drawPermRow(c, y, row, 20f)
            if (i < rows.lastIndex) line(c, y + 20f)
        }

        section(c, "系统优化", 442f)
        group(c, 462f, 606f)
        val targets = listOf(
            "360 车机卫士" to "com.qihoo360.vehiclesafe",
            "官方 OTA 升级" to "com.ecarx.eas.otaservice",
        )
        targets.forEachIndexed { i, (label, pkg) ->
            val state = AppManager.packageEnabledState(context, pkg)
            val status = when (state) {
                null -> "未安装"
                true -> "已启用（运行中）"
                false -> "已禁用"
            }
            val y = 500f + i * 64f
            val actions = when (state) {
                null -> emptyList()
                true -> listOf("禁用" to { envConfirm = if (i == 0) 1 else 2; invalidate() })
                false -> listOf("恢复" to { envConfirm = if (i == 0) 3 else 4; invalidate() })
            }
            actionRow(c, y, label, status, actions)
            if (i == 0) line(c, 532f)
        }

        val notes = listOf(
            "风险说明：部分车机自带《360车机卫士基础服务》会在每次开机后重置第三方应用权限，导致高德/音乐无法自启、语音无法唤醒；",
            "官方 OTA 升级也可能进一步限制第三方应用。禁用前请自行评估风险，禁用后可随时在本页「恢复」重新启用。",
            "不会自动禁用任何应用；操作需要 system 包（平台签名 + uid 1000）。",
        )
        notes.forEachIndexed { i, line ->
            Ui.text(c, Ui.fitText(line, 18f, 1396f), 460f, 650f + i * 32f, 18f, p.textFaint)
        }
        if (envConfirm != 0) drawEnvConfirm(c)
    }

    private fun drawEnvConfirm(c: Canvas) {
        val p = Skin.pal
        val action = envConfirm
        val is360 = action == 1 || action == 3
        val label = if (is360) "360 车机卫士" else "官方 OTA 升级"
        val enable = action >= 3
        c.drawColor(p.scrim)
        val panel = Ui.rect(600f, 330f, 1320f, 730f)
        Ui.card(c, panel, 30f, strong = true)
        Ui.text(c, if (enable) "恢复「$label」？" else "禁用「$label」？", panel.left + 44f, panel.top + 62f, 28f, p.text, bold = true)
        val lines = if (enable) {
            listOf("恢复后该系统应用将重新启用并可能恢复其原有行为，", "可在本页再次禁用。")
        } else if (is360) {
            listOf("禁用后该应用将停止运行并从系统停用。", "可避免其每次开机重置第三方应用权限；可随时在本页恢复。")
        } else {
            listOf("禁用后该应用将停止运行并从系统停用。", "官方 OTA 升级停用后不再自动升级；可随时在本页恢复。")
        }
        lines.forEachIndexed { i, text ->
            Ui.text(c, text, panel.left + 44f, panel.top + 126f + i * 32f, 19f, if (i == 0 && !enable) p.warn else p.textDim)
        }
        val cancel = Ui.rect(panel.left + 44f, panel.bottom - 92f, panel.left + 332f, panel.bottom - 32f)
        val ok = Ui.rect(panel.right - 332f, panel.bottom - 92f, panel.right - 44f, panel.bottom - 32f)
        Ui.fillRound(c, cancel, 18f, p.surfaceSoft)
        Ui.strokeRound(c, cancel, 18f, Ui.withAlpha(p.text, 0x18), 1f)
        Ui.text(c, "取消", cancel.centerX(), cancel.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.fillRound(c, ok, 18f, if (enable) p.accentSoft else Ui.withAlpha(p.warn, if (p.dark) 0x2E else 0x22))
        Ui.strokeRound(c, ok, 18f, if (enable) Ui.withAlpha(p.accentLight, 0x55) else Ui.withAlpha(p.warn, 0x66), 1f)
        Ui.text(c, "确定", ok.centerX(), ok.centerY(), 21f, if (enable) p.accentLight else p.warn, bold = true, align = Ui.Align.CENTER)
        hit(Ui.rect(0f, 0f, 1920f, 1080f)) { envConfirm = 0; invalidate() }
        hit(cancel) { envConfirm = 0; invalidate() }
        hit(ok) { executeEnvConfirm(action); invalidate() }
    }

    private fun executeEnvConfirm(action: Int) {
        envConfirm = 0
        val enable = action >= 3
        val is360 = action == 1 || action == 3
        val pkg = if (is360) "com.qihoo360.vehiclesafe" else "com.ecarx.eas.otaservice"
        val label = if (is360) "360 车机卫士" else "官方 OTA 升级"
        val ok = AppManager.setEnabled(context, pkg, enable)
        Logx.i(LogTags.SYS, "系统环境优化", "pkg" to pkg, "enabled" to enable, "ok" to ok)
        toast(if (ok) "「$label」已${if (enable) "恢复" else "禁用"}" else "操作失败：未安装或缺少 system 权限")
    }

    // ---------------------------------------------------------------- 360 环影

    private fun drawCamera360(c: Canvas) {
        val p = Skin.pal
        section(c, "视角与延迟", 166f)
        group(c, 186f, 350f)
        chipRow(c, 216f, "视角延迟", listOf("100ms", "300ms", "800ms"), Prefs.CAMERA360_DELAYS.indexOf(prefs.camera360DelayMs)) { idx ->
            prefs.camera360DelayMs = Prefs.CAMERA360_DELAYS[idx]
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 246f)
        viewCycleRow(c, 274f, "按键视角", prefs.camera360KeyView) { prefs.camera360KeyView = it; Camera360Link.refresh(); invalidate() }
        viewCycleRow(c, 316f, "默认视角（车速/转向/车门）", prefs.camera360DView) { prefs.camera360DView = it; Camera360Link.refresh(); invalidate() }
        Ui.text(c, "挡位联动由原车自行处理，本桌面不接管挂挡/换挡；默认视角用于车速、转向灯与车门触发。", 460f, 382f, 18f, p.textFaint)

        section(c, "碰撞预警 / 雷达", 422f)
        group(c, 442f, 618f)
        switchRow(c, 472f, "碰撞预警（雷达）触发 360", prefs.camera360RadarOpen) {
            prefs.camera360RadarOpen = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 502f)
        switchRow(c, 530f, "雷达消失自动关闭 360", prefs.camera360RadarAutoClose) {
            prefs.camera360RadarAutoClose = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 560f)
        chipRow(c, 586f, "关闭延时", Prefs.CAMERA360_RADAR_CLOSE_SECS.map { "${it}s" }, Prefs.CAMERA360_RADAR_CLOSE_SECS.indexOf(prefs.camera360RadarCloseSec)) { idx ->
            prefs.camera360RadarCloseSec = Prefs.CAMERA360_RADAR_CLOSE_SECS[idx]
            Camera360Link.refresh()
            invalidate()
        }

        section(c, "车速联动", 658f)
        group(c, 678f, 1028f)
        switchRow(c, 708f, "减速触发 360", prefs.camera360SpeedTrigger) {
            prefs.camera360SpeedTrigger = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 738f)
        chipRow(c, 766f, "触发速度", Prefs.CAMERA360_SPEED_OPTIONS.map { "$it km/h" }, Prefs.CAMERA360_SPEED_OPTIONS.indexOf(prefs.camera360SpeedKmh)) { idx ->
            prefs.camera360SpeedKmh = Prefs.CAMERA360_SPEED_OPTIONS[idx]
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 796f)
        switchRow(c, 824f, "减速触发后自动关闭 360", prefs.camera360SpeedAutoClose) {
            prefs.camera360SpeedAutoClose = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 854f)
        chipRow(c, 882f, "自动关闭延时", Prefs.CAMERA360_SPEED_CLOSE_SECS.map { "${it}s" }, Prefs.CAMERA360_SPEED_CLOSE_SECS.indexOf(prefs.camera360SpeedCloseSec)) { idx ->
            prefs.camera360SpeedCloseSec = Prefs.CAMERA360_SPEED_CLOSE_SECS[idx]
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 912f)
        chipRow(c, 940f, "超速提醒", Prefs.CAMERA360_OVER_SPEED_OPTIONS.map { if (it == 0) "关闭" else "$it km/h" }, Prefs.CAMERA360_OVER_SPEED_OPTIONS.indexOf(prefs.camera360OverSpeedKmh)) { idx ->
            prefs.camera360OverSpeedKmh = Prefs.CAMERA360_OVER_SPEED_OPTIONS[idx]
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 970f)
        chipRow(c, 996f, "重复提醒间隔", Prefs.CAMERA360_OVER_SPEED_REPEAT_MIN.map { "${it} 分钟" }, Prefs.CAMERA360_OVER_SPEED_REPEAT_MIN.indexOf(prefs.camera360OverSpeedRepeatMin)) { idx ->
            prefs.camera360OverSpeedRepeatMin = Prefs.CAMERA360_OVER_SPEED_REPEAT_MIN[idx]
            invalidate()
        }

        section(c, "转向灯联动", 1068f)
        group(c, 1088f, 1326f)
        switchRow(c, 1118f, "转向灯触发 360", prefs.camera360TurnTrigger) {
            prefs.camera360TurnTrigger = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 1148f)
        switchRow(c, 1176f, "双闪触发 360", prefs.camera360Hazard) {
            prefs.camera360Hazard = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 1206f)
        switchRow(c, 1234f, "转向灯消失自动关闭 360", prefs.camera360TurnAutoClose) {
            prefs.camera360TurnAutoClose = it
            Camera360Link.refresh()
            invalidate()
        }
        line(c, 1264f)
        chipRow(c, 1292f, "关闭延时", Prefs.CAMERA360_TURN_CLOSE_SECS.map { "${it}s" }, Prefs.CAMERA360_TURN_CLOSE_SECS.indexOf(prefs.camera360TurnCloseSec)) { idx ->
            prefs.camera360TurnCloseSec = Prefs.CAMERA360_TURN_CLOSE_SECS[idx]
            Camera360Link.refresh()
            invalidate()
        }

        section(c, "车门联动", 1366f)
        group(c, 1386f, 1478f)
        switchRow(c, 1416f, "车门打开显示 360", prefs.camera360DoorTrigger) {
            prefs.camera360DoorTrigger = it
            Camera360Link.refresh()
            invalidate()
        }

        section(c, "实车信号", 1518f)
        group(c, 1538f, 1736f)
        valueRow(c, 1568f, "当前信号", Camera360Link.liveStatus())
        line(c, 1598f)
        valueRow(c, 1626f, "360 开关", if (VehicleBridge.is360On) "已打开" else "已关闭")
        line(c, 1656f)
        Ui.text(c, "信号源与车速事件 / LTools 同源：CarSignalManager（车速 29535、转向 28720/28721、车门 29207…、雷达 29225）。", 460f, 1688f, 16f, p.textFaint)
        Ui.text(c, "无模拟、无 GPS 回退；模拟器会显示「未连接车控」。自动关闭只关对应触发源打开的 360。", 460f, 1716f, 16f, p.textFaint)
    }

    private fun camera360ScrollMax(): Float =
        (CAMERA360_CONTENT_END + 24f - (rightPanel.bottom - 12f)).coerceAtLeast(0f)

    private fun hvacScrollMax(): Float =
        (HVAC_CONTENT_END + 24f - (rightPanel.bottom - 12f)).coerceAtLeast(0f)

    private fun viewCycleRow(c: Canvas, y: Float, label: String, value: Int, onChange: (Int) -> Unit) {
        val index = Prefs.CAMERA360_VIEW_IDS.indexOf(value).coerceAtLeast(0)
        val text = Prefs.CAMERA360_VIEW_LABELS.getOrElse(index) { "无" }
        valueRow(c, y, label, text, clickable = true) {
            val next = (index + 1) % Prefs.CAMERA360_VIEW_IDS.size
            onChange(Prefs.CAMERA360_VIEW_IDS[next])
        }
    }

    // ---------------------------------------------------------------- 系统栏

    private fun drawSystemBars(c: Canvas) {
        val p = Skin.pal
        section(c, "底部状态栏", 166f)
        group(c, 186f, 512f)
        switchRow(c, 218f, "隐藏原车状态栏", prefs.hideStatus) {
            prefs.hideStatus = it
            val ok = applySystemPolicy()
            if (!ok) toast("当前版本无 WRITE_SECURE_SETTINGS，需 system 包")
            invalidate()
        }
        line(c, 250f)
        switchRow(c, 284f, "隐藏原车 Dock（全局）", prefs.hideDock) {
            prefs.hideDock = it
            val ok = applySystemPolicy()
            if (!ok) toast("当前版本无 WRITE_SECURE_SETTINGS，需 system 包")
            invalidate()
        }
        line(c, 316f)
        switchRow(c, 350f, "底部 Dock 常驻（悬浮于其他应用，顶替原车底栏）", prefs.persistentDock) {
            prefs.persistentDock = it
            val ok = applySystemPolicy()
            if (!ok) toast("当前版本无 WRITE_SECURE_SETTINGS，需 system 包")
            onUiPrefsChanged()
            invalidate()
        }
        line(c, 382f)
        val canWrite = SystemPolicy.canWrite(context)
        valueRow(c, 414f, "策略写入权限", if (canWrite) "可用" else "不可用（需 system 包/平台签名）")
        line(c, 438f)
        valueRow(c, 464f, "当前 policy_control", SystemPolicy.current(context))
        group(c, 512f, 580f)
        switchRow(c, 546f, "显示 Dock 返回键", prefs.showDockBack) {
            prefs.showDockBack = it
            onUiPrefsChanged()
            invalidate()
        }
        Ui.text(c, "常驻：桌面与其他应用共用底部 Dock。打开设置时，Dock 让位给设置面板。", 460f, 628f, 18f, p.textFaint)
        Ui.text(c, "顶替：Dock 展开并挂载后接管导航。Android 10 系统版在桌面抑制上划唤出，其他应用受固件限制。", 460f, 660f, 18f, p.textFaint)
        Ui.text(c, "关闭开关后只移除本应用写入的 immersive.status / immersive.navigation 两段。", 460f, 692f, 18f, p.textFaint)
    }

    // ---------------------------------------------------------------- 默认设置 / 权限自检

    private fun drawNative(c: Canvas) {
        val p = Skin.pal
        val info = profile
        section(c, "默认桌面", 166f)
        group(c, 186f, 330f)
        actionRow(
            c,
            218f,
            "系统默认桌面",
            if (info.defaultLauncher) "当前是 viniLauncher" else "当前不是 viniLauncher",
            listOf(
                "设为默认桌面" to {
                    HomeGuard.request(context)
                    onReprobe()
                    invalidate()
                },
                "系统设置" to { openSystemSettings() },
            ),
        )
        line(c, 252f)
        switchRow(c, 288f, "启动时强制设为默认桌面", prefs.forceHome) { on ->
            prefs.forceHome = on
            if (on) {
                HomeGuard.enforce(context)
                onReprobe()
            }
            invalidate()
        }

        section(c, "权限自检", 366f)
        val userRows = userPermRows()
        val pending = userRows.count { !it.ok }
        val guideRect = Ui.rect(1636f, 342f, 1856f, 390f)
        Ui.pill(
            c,
            guideRect,
            if (pending > 0 || permFlowActive) p.accent else p.surfaceSoft,
            if (pending > 0 || permFlowActive) null else p.stroke,
        )
        val guideLabel = when {
            permFlowActive -> "申请中 ${permFlowIndex.coerceAtLeast(1)}/${permFlowSteps.size.coerceAtLeast(1)}"
            pending > 0 -> "一键申请（$pending）"
            else -> "全部已授权"
        }
        Ui.text(
            c,
            guideLabel,
            guideRect.centerX(),
            guideRect.centerY(),
            20f,
            if (pending > 0 || permFlowActive) p.accentInk else p.textDim,
            bold = true,
            align = Ui.Align.CENTER,
        )
        hit(guideRect) { startPermGuide() }

        val userTop = 402f
        val userStep = 42f
        val userBottom = userTop + 10f + userRows.size * userStep + 8f
        group(c, userTop, userBottom)
        userRows.forEachIndexed { i, row ->
            val y = userTop + 10f + userStep / 2f + i * userStep
            drawPermRow(c, y, row, 20f)
            if (i < userRows.lastIndex) line(c, y + userStep / 2f)
        }
        val hintY = userBottom + 26f
        Ui.text(
            c,
            Ui.fitText("一键申请：自动开启媒体授权（失败转系统页），再按需弹出定位/存储授权与默认桌面、电池优化、悬浮窗等系统页。", 17f, 1390f),
            460f,
            hintY,
            17f,
            p.textFaint,
        )
        val sigSectionY = hintY + 32f
        section(c, "系统签名权限（安装 system 包后自动授予）", sigSectionY)
        val sigRows = signatureRows()
        val sigTop = sigSectionY + 18f
        val sigStep = 40f
        val sigBottom = sigTop + 12f + sigRows.size * sigStep + 6f
        group(c, sigTop, sigBottom)
        sigRows.forEachIndexed { i, row ->
            val y = sigTop + 12f + sigStep / 2f + i * sigStep
            drawPermRow(c, y, row, 18f)
            if (i < sigRows.lastIndex) line(c, y + sigStep / 2f)
        }
    }

    private fun drawPermRow(c: Canvas, y: Float, row: PermRow, titleSize: Float) {
        val p = Skin.pal
        var rightX = 1856f
        val action = row.action
        val actionLabel = row.actionLabel
        if (action != null && actionLabel != null) {
            val w = Ui.textWidth(actionLabel, 18f, bold = true) + 30f
            val rect = Ui.rect(rightX - w, y - 17f, rightX, y + 17f)
            Ui.fillRound(c, rect, 12f, p.accentSoft)
            Ui.text(c, actionLabel, rect.centerX(), rect.centerY(), 18f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            hit(rect, action = action)
            rightX = rect.left - 14f
        }
        val status = Ui.fitText(row.status, 18f, 520f)
        val statusW = Ui.textWidth(status, 18f)
        val titleMax = (rightX - statusW - 24f - 464f).coerceAtLeast(180f)
        Ui.text(c, Ui.fitText(row.title, titleSize, titleMax), 464f, y, titleSize, p.text)
        Ui.text(c, status, rightX, y, 18f, if (row.ok) p.accentLight else p.textDim, align = Ui.Align.RIGHT)
    }

    private fun batteryIgnored(): Boolean = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true
    }.getOrDefault(false)

    private fun storagePermissionsNeeded(): List<String> {
        val needed = ArrayList<String>()
        if (Build.VERSION.SDK_INT <= 28 && !checkPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            needed.add(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        if (Build.VERSION.SDK_INT <= 32 && !checkPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE)) {
            needed.add(android.Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        return needed
    }

    private fun userPermRows(): List<PermRow> {
        val mediaControl = checkPermission("android.permission.MEDIA_CONTENT_CONTROL")
        val notifyAccess = MediaBridge.get().notificationAccessGranted(context)
        val mediaOk = notifyAccess
        val mediaStatus = when {
            notifyAccess -> "通知使用权已授权"
            mediaControl -> "系统已授权 · 通知使用权未授权"
            else -> "未授权（音乐/歌词读不到）"
        }
        val defaultHome = HomeGuard.isDefault(context)
        val locGranted = checkPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)
        val batteryOk = batteryIgnored()
        val overlayDraw = runCatching { Settings.canDrawOverlays(context) }.getOrDefault(false)
        val overlayOk = overlayDraw || checkPermission("android.permission.INTERNAL_SYSTEM_WINDOW")
        val overlayStatus = when {
            overlayDraw -> "已允许"
            checkPermission("android.permission.INTERNAL_SYSTEM_WINDOW") -> "系统包免申请"
            else -> "未允许（常驻 Dock 需要）"
        }
        val storageOk = storagePermissionsNeeded().isEmpty()
        val storageStatus = when {
            Build.VERSION.SDK_INT >= 33 -> "免申请（Android 13+）"
            storageOk -> "已授权"
            Build.VERSION.SDK_INT <= 28 -> "未授权（Android 9 需要）"
            else -> "未授权（文件读取需要）"
        }
        return listOf(
            PermRow(
                "默认桌面", if (defaultHome) "已是默认桌面" else "未设为默认桌面", defaultHome,
                if (!defaultHome) "去申请" else null,
                {
                    HomeGuard.request(context)
                    onReprobe()
                    invalidate()
                },
                PermStep.HOME,
            ),
            PermRow(
                "媒体会话读取（通知使用权）", mediaStatus, mediaOk,
                if (!mediaOk) "去申请" else null,
                { requestMediaAccess() },
                PermStep.NOTIFY,
            ),
            PermRow(
                "定位（天气）", if (locGranted) "已授权" else "未授权（天气不可用）", locGranted,
                if (!locGranted) "去申请" else null,
                { requestRuntimePermissions() },
                PermStep.RUNTIME,
            ),
            PermRow(
                "电池优化", if (batteryOk) "已忽略（后台更稳）" else "未忽略（后台可能被清）", batteryOk,
                if (!batteryOk) "去申请" else null,
                {
                    requestIgnoreBattery()
                    invalidate()
                },
                PermStep.BATTERY,
            ),
            PermRow(
                "悬浮窗（常驻 Dock）", overlayStatus, overlayOk,
                if (!overlayOk) "去申请" else null,
                {
                    openOverlaySettings()
                    invalidate()
                },
                PermStep.OVERLAY,
            ),
            PermRow(
                "存储（壁纸/文件）", storageStatus, storageOk,
                if (!storageOk) "去申请" else null,
                { requestRuntimePermissions() },
                PermStep.RUNTIME,
            ),
        )
    }

    private fun signatureRows(): List<PermRow> {
        val splitOk = MapEmbed.canSplit(context)
        val trustedOk = Build.VERSION.SDK_INT < 31 || checkPermission("android.permission.ADD_TRUSTED_DISPLAY")
        val recentOk = checkPermission("android.permission.REMOVE_TASKS") &&
            checkPermission("android.permission.REAL_GET_TASKS")
        val writeOk = SystemPolicy.canWrite(context)
        val mediaOk = checkPermission("android.permission.MEDIA_CONTENT_CONTROL")
        val miscOk = listOf(
            "android.permission.REBOOT",
            "android.permission.TETHER_PRIVILEGED",
            "android.permission.NETWORK_SETTINGS",
            "android.permission.MANAGE_USB",
            "android.permission.READ_LOGS",
        ).all { checkPermission(it) }
        fun status(ok: Boolean) = if (ok) "已授权" else "未授权（需 system 包）"
        return listOf(
            PermRow("分屏 / 触摸注入（INTERNAL_SYSTEM_WINDOW、INJECT_EVENTS）", status(splitOk), splitOk),
            PermRow(
                "可信虚拟屏（ADD_TRUSTED_DISPLAY）",
                if (Build.VERSION.SDK_INT < 31) "系统无需" else status(trustedOk),
                trustedOk,
            ),
            PermRow("最近任务（REMOVE_TASKS、REAL_GET_TASKS）", status(recentOk), recentOk),
            PermRow(
                "状态栏 / 系统写入（WRITE_SECURE_SETTINGS）", status(writeOk), writeOk,
                actionLabel = "立即应用",
                action = {
                    val ok = applySystemPolicy()
                    toast(if (ok) "系统栏策略已应用" else "写入失败：需 system 包（WRITE_SECURE_SETTINGS）")
                    invalidate()
                },
            ),
            PermRow(
                "媒体会话控制（MEDIA_CONTENT_CONTROL）",
                if (mediaOk) "已授权" else "未授权（通知使用权可替代）",
                mediaOk,
            ),
            PermRow(
                "重启 / 热点 / ADB（REBOOT、TETHER_PRIVILEGED、NETWORK_SETTINGS、MANAGE_USB、READ_LOGS）",
                status(miscOk),
                miscOk,
            ),
            PermRow(
                "系统身份（平台签名 / 系统 UID）",
                "平台签名 ${if (profile.platformSigned) "是" else "否"} · 系统 UID ${if (profile.systemUid) "是（1000）" else "否"}",
                profile.platformSigned && profile.systemUid,
            ),
        )
    }

    private fun pendingGuideSteps(): List<PermStep> {
        val rows = userPermRows()
        val steps = ArrayList<PermStep>()
        if (rows.any { it.step == PermStep.RUNTIME && !it.ok }) steps.add(PermStep.RUNTIME)
        for (step in listOf(PermStep.HOME, PermStep.NOTIFY, PermStep.BATTERY, PermStep.OVERLAY)) {
            if (rows.any { it.step == step && !it.ok }) steps.add(step)
        }
        return steps
    }

    private fun startPermGuide() {
        if (permFlowActive) return
        val steps = pendingGuideSteps()
        if (steps.isEmpty()) {
            toast("所有可申请权限已授权")
            return
        }
        permFlowSteps = steps
        permFlowIndex = 0
        permPendingStep = null
        permHostLeft = false
        permFlowActive = true
        Logx.i(LogTags.SETTING, "一键申请权限开始", "steps" to steps.joinToString(","))
        invalidate()
        runNextPermStep()
    }

    private fun runNextPermStep() {
        if (!permFlowActive) return
        if (permFlowIndex >= permFlowSteps.size) {
            finishPermGuide()
            return
        }
        val step = permFlowSteps[permFlowIndex++]
        permPendingStep = step
        permHostLeft = false
        Logx.i(
            LogTags.SETTING, "一键申请权限步骤",
            "step" to step.name, "index" to permFlowIndex, "total" to permFlowSteps.size,
        )
        val launched = when (step) {
            PermStep.RUNTIME -> requestRuntimePermissions()
            PermStep.HOME -> {
                val opened = HomeGuard.request(context)
                onReprobe()
                if (HomeGuard.isDefault(context)) false else opened
            }
            PermStep.NOTIFY -> if (MediaBridge.get().enableNotificationAccess(context)) {
                Logx.i(LogTags.SETTING, "一键申请权限自动开启媒体授权")
                false
            } else {
                MediaBridge.get().openNotificationAccess(context)
            }
            PermStep.BATTERY -> requestIgnoreBattery()
            PermStep.OVERLAY -> openOverlaySettings()
        }
        if (!launched) completePermStepAndContinue() else invalidate()
    }

    private fun completePermStepAndContinue() {
        if (!permFlowActive || permPendingStep == null) return
        permPendingStep = null
        permHostLeft = false
        removeCallbacks(permRuntimeFallback)
        runNextPermStep()
    }

    private fun finishPermGuide() {
        permFlowActive = false
        permPendingStep = null
        permHostLeft = false
        permFlowSteps = emptyList()
        permFlowIndex = 0
        removeCallbacks(permRuntimeFallback)
        val remaining = userPermRows().count { !it.ok }
        toast(if (remaining == 0) "权限申请已完成" else "权限申请流程结束，仍有 $remaining 项未授权")
        Logx.i(LogTags.SETTING, "一键申请权限结束", "remaining" to remaining)
        invalidate()
    }

    /** 桌面回到前台（LauncherView.onResume）：权限引导步骤返回后检测并继续下一项。 */
    fun onHostResume() {
        if (!permFlowActive || permPendingStep == null) {
            invalidate()
            return
        }
        if (!permHostLeft) {
            invalidate()
            return
        }
        permHostLeft = false
        if (permPendingStep == PermStep.RUNTIME) {
            removeCallbacks(permRuntimeFallback)
            postDelayed(permRuntimeFallback, 600L)
            invalidate()
            return
        }
        completePermStepAndContinue()
    }

    /** 桌面进入后台（LauncherView.onLauncherPaused）：记录权限引导已跳离桌面。 */
    fun onHostPaused() {
        if (permFlowActive && permPendingStep != null) permHostLeft = true
    }

    /** 运行时权限结果回调（MainActivity.onRequestPermissionsResult）。 */
    fun onRuntimePermissionResult() {
        if (permFlowActive && permPendingStep == PermStep.RUNTIME) {
            permHostLeft = false
            completePermStepAndContinue()
        } else {
            invalidate()
        }
    }

    private fun checkPermission(name: String): Boolean =
        runCatching { context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    private fun openSystemSettings(): Boolean {
        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (!ok) toast("本机没有可打开的系统设置页")
        return ok
    }

    private fun openAppDetails(): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val ok = runCatching { context.startActivity(intent) }.isSuccess
        if (!ok) toast("本机没有应用详情页")
        return ok
    }

    private fun requestIgnoreBattery(): Boolean {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
        return openAppDetails()
    }

    private fun openOverlaySettings(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
        return openAppDetails()
    }

    private fun requestRuntimePermissions(): Boolean {
        val activity = context as? MainActivity ?: return openAppDetails()
        val launched = activity.requestRuntimePermissionsForGuide()
        if (!launched) invalidate()
        return launched
    }

    /** 媒体授权：system 包直接自动开启通知使用权（参考公签），失败回退系统通知使用权设置页。 */
    private fun requestMediaAccess() {
        val mb = MediaBridge.get()
        if (mb.notificationAccessGranted(context)) {
            toast("通知使用权已授权")
            invalidate()
            return
        }
        if (mb.enableNotificationAccess(context)) {
            toast("媒体授权已开启")
            invalidate()
            return
        }
        if (!mb.openNotificationAccess(context)) toast("无法打开通知使用权设置")
    }

    // ---------------------------------------------------------------- 日夜 / 关于

    private var accentDialog: AlertDialog? = null
    private val hueStrip = Ui.rect(610f, 632f, 1490f, 660f)
    private val huePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        val colors = IntArray(7) { Themes.hsvColor(it * 60f, 0.74f, 0.85f) }
        shader = android.graphics.LinearGradient(hueStrip.left, 0f, hueStrip.right, 0f, colors, null, android.graphics.Shader.TileMode.CLAMP)
    }

    private fun editAccent(current: Int) {
        val p = Skin.pal
        val style = if (p.dark) android.R.style.Theme_Material_Dialog_Alert else android.R.style.Theme_Material_Light_Dialog_Alert
        val builder = AlertDialog.Builder(context, style)
        val pad = (24 * resources.displayMetrics.density).roundToInt()
        val swatch = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setBounds(0, 0, pad, pad)
            setStroke(2, p.stroke)
            setColor(current)
        }
        val input = EditText(builder.context).apply {
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setPadding(pad, pad / 2, pad, pad / 2)
            compoundDrawablePadding = pad / 2
            setCompoundDrawablesRelative(swatch, null, null, null)
            setText(Themes.toHex(current))
            selectAll()
        }
        val dialog = builder.setTitle("输入主题色")
            .setMessage("输入六位十六进制色号，例如 #3569EC，可省略 #")
            .setView(input)
            .setNegativeButton("取消", null)
            .setPositiveButton("应用") { _, _ ->
                Themes.parseHex(input.text.toString())?.let(onAccentChange)
                invalidate()
            }.create()
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) {
                val color = Themes.parseHex(s.toString())
                swatch.setColor(color ?: 0)
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).isEnabled = color != null
            }
        })
        accentDialog = dialog
        dialog.setOnDismissListener { accentDialog = null }
        dialog.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        dialog.show()
        input.requestFocus()
    }

    private fun dayNightScrollMax(): Float =
        (DAYNIGHT_CONTENT_END + 16f - (rightPanel.bottom - 12f)).coerceAtLeast(0f)

    /** 自动同步状态说明：返回（已生效日/夜, 状态文案）。信号不可用时明确提示已回退时间。 */
    private fun autoSyncStatus(source: String, night: Boolean): String {
        val resolved = DayNightSync.resolve(
            source = source,
            minuteOfDay = Themes.minuteNow(),
            amapNight = AmapNavBridge.night,
            lightDark = LightSensorBridge.dark,
            headlightNight = VehicleBridge.carNight,
        )
        return when (source) {
            DayNightSync.SOURCE_AMAP -> if (resolved.fallback) "未收到高德日夜广播，暂时跟随时间" else "高德导航当前：${if (night) "夜间" else "日间"}"
            DayNightSync.SOURCE_LIGHT -> if (resolved.fallback) {
                if (LightSensorBridge.available) "环境光传感器暂无采样，暂时跟随时间" else "未检测到环境光传感器，暂时跟随时间"
            } else {
                val lux = LightSensorBridge.lux?.roundToInt()?.coerceAtLeast(0) ?: 0
                "环境光 $lux lux · 已判定${if (night) "夜间" else "日间"}"
            }
            DayNightSync.SOURCE_HEADLIGHT -> if (resolved.fallback) "未检测到原车车灯/日夜信号，暂时跟随时间" else "原车日夜信号：${if (night) "夜间" else "日间"}"
            else -> "06:00 日间 · 18:00 夜间"
        }
    }

    private fun drawDayNight(c: Canvas) {
        val p = Skin.pal
        val mode = prefs.themeMode
        val autoSource = prefs.themeAutoSource
        section(c, "外观主题", 166f)
        group(c, 186f, 362f)
        Ui.text(c, "主题模式", 460f, 222f, 23f, p.text)
        Ui.pill(c, Ui.rect(1366f, 206f, 1856f, 282f), p.surfaceSoft)
        listOf(Themes.MODE_DAY, Themes.MODE_NIGHT, Themes.MODE_AUTO).forEachIndexed { index, next ->
            val x = 1371f + index * 160f
            val r = Ui.rect(x, 211f, x + 160f, 277f)
            if (mode == next) Ui.pill(c, r, p.accent)
            Ui.text(c, Themes.modeLabel(next), r.centerX(), r.centerY(), 22f,
                if (mode == next) p.accentInk else p.text, bold = mode == next, align = Ui.Align.CENTER)
            hit(r) {
                if (mode != next) onThemeModeChange(next)
                invalidate()
            }
        }
        Ui.text(
            c,
            when (mode) {
                Themes.MODE_AUTO -> "按下方同步方式自动切换日夜外观"
                Themes.MODE_DAY -> "始终使用浅色外观"
                else -> "始终使用深色外观"
            },
            460f,
            262f,
            18f,
            p.textDim,
        )
        line(c, 296f)
        switchRow(c, 330f, "琉璃质感", prefs.glassTheme) {
            prefs.glassTheme = !prefs.glassTheme
            onCardStyleChanged()
            invalidate()
        }

        section(c, "自动同步方式", 404f)
        group(c, 422f, 644f)
        val cardW = 690f
        val cardH = 88f
        val syncIcons = mapOf(
            DayNightSync.SOURCE_TIME to Icons.Kind.TIMER,
            DayNightSync.SOURCE_AMAP to Icons.Kind.NAV,
            DayNightSync.SOURCE_LIGHT to Icons.Kind.LIGHT,
            DayNightSync.SOURCE_HEADLIGHT to Icons.Kind.CAR,
        )
        DayNightSync.SOURCES.forEachIndexed { index, source ->
            val col = index % 2
            val row = index / 2
            val x = 460f + col * (cardW + 16f)
            val y = 438f + row * (cardH + 14f)
            val rect = Ui.rect(x, y, x + cardW, y + cardH)
            val selected = source == autoSource
            Ui.fillRound(c, rect, 20f, if (selected) p.accentSoft else Ui.withAlpha(p.text, if (p.dark) 0x1A else 0x0D))
            Ui.strokeRound(c, rect, 20f, if (selected) p.accent else p.stroke, if (selected) 2f else 1.1f)
            val cy = rect.centerY()
            Ui.circle(c, x + 46f, cy, 24f, if (selected) p.accent else p.accentSoft)
            Icons.draw(c, syncIcons[source] ?: Icons.Kind.TIMER, x + 46f, cy, 22f, if (selected) p.accentInk else p.accentLight)
            Ui.text(c, DayNightSync.label(source), x + 84f, cy - 12f, 22f, p.text, bold = true)
            Ui.text(c, DayNightSync.description(source), x + 84f, cy + 15f, 17f, p.textDim)
            val radioX = rect.right - 34f
            if (selected) {
                Ui.circle(c, radioX, cy, 12f, p.accent)
                Icons.draw(c, Icons.Kind.CHECK, radioX, cy, 13f, p.accentInk)
            } else {
                Ui.ring(c, radioX, cy, 11f, Ui.withAlpha(p.text, 0x55), 1.6f)
            }
            hit(rect) {
                prefs.themeAutoSource = source
                onThemeModeChange(Themes.MODE_AUTO)
                invalidate()
            }
        }

        val night = prefs.nightMode
        group(c, 662f, 760f)
        Ui.circle(c, 478f, 692f, 10f, if (night) p.accentLight else 0xFFFFB340.toInt())
        Ui.text(c, "当前外观：${if (night) "夜间" else "日间"}", 500f, 692f, 20f, p.text, bold = true)
        Ui.text(c, "系统时间 ${Themes.minuteNow() / 60} 时 ${"%02d".format(Themes.minuteNow() % 60)} 分", 1856f, 692f, 17f, p.textFaint, align = Ui.Align.RIGHT)
        Ui.text(
            c,
            if (mode == Themes.MODE_AUTO) {
                "${DayNightSync.label(autoSource)} · ${autoSyncStatus(autoSource, night)}"
            } else {
                "当前为手动主题模式；点选上方任一同步方式会自动切到「自动」"
            },
            460f,
            728f,
            17f,
            p.textDim,
        )

        val oy = DAYNIGHT_THEME_OFFSET
        section(c, "主题色", 800f)
        group(c, 818f, 1086f)
        val current = prefs.accentColor
        Themes.PRESETS.forEachIndexed { i, preset ->
            val cx = 460f + (i + 0.5f) * 1396f / Themes.PRESETS.size
            val cy = 496f + oy
            val color = Themes.swatchColor(preset, night)
            val selected = current == preset.color
            if (selected) Ui.ring(c, cx, cy, 36f, p.accentLight, 3f)
            Ui.circle(c, cx, cy, 28f, color)
            Ui.ring(c, cx, cy, 28f, Ui.withAlpha(p.text, 0x33), 1.2f)
            if (selected) {
                Icons.draw(c, Icons.Kind.CHECK, cx, cy, 26f, p.accentInk)
            }
            Ui.text(c, preset.label, cx, 558f + oy, 19f, if (selected) p.text else p.textDim, bold = selected, align = Ui.Align.CENTER)
            hit(Ui.rect(cx - 82f, 448f + oy, cx + 82f, 582f + oy)) {
                onAccentChange(preset.color)
                invalidate()
            }
        }
        line(c, 590f + oy)
        Ui.text(c, "自定义", 460f, 646f + oy, 22f, p.text)
        val strip = Ui.rect(hueStrip.left, hueStrip.top + oy, hueStrip.right, hueStrip.bottom + oy)
        val preview = if (current != 0) current else p.accent
        val hue = Themes.hueOf(preview)
        c.drawRoundRect(strip, 14f, 14f, huePaint)
        val knobX = strip.left + strip.width() * (hue / 360f)
        Ui.circle(c, knobX, strip.centerY() + 1f, 21f, 0x33000000)
        Ui.circle(c, knobX, strip.centerY(), 20f, 0xFFFFFFFF.toInt())
        Ui.ring(c, knobX, strip.centerY(), 20f, Ui.withAlpha(p.text, 0x66), 1.2f)
        val editor = Ui.rect(1550f, 610f + oy, 1856f, 682f + oy)
        Ui.pill(c, editor, p.surfaceSoft, p.stroke)
        Ui.circle(c, 1592f, 646f + oy, 20f, preview)
        Ui.ring(c, 1592f, 646f + oy, 20f, p.stroke, 1.2f)
        Ui.text(c, Themes.toHex(preview), 1632f, 646f + oy, 23f, p.text, bold = true)
        Ui.text(c, "编辑", 1828f, 646f + oy, 20f, p.textDim, align = Ui.Align.RIGHT)
        hit(editor) { editAccent(preview) }
        sliders.add(SliderHit(strip, 0, 360, { v ->
            onAccentChange(Themes.hsvColor(v.toFloat(), 0.74f, 0.85f))
            invalidate()
        }))
        Ui.text(c, "拖动色带选色，或点「编辑」输入六位色号。", 460f, 742f + oy, 18f, p.textDim)
    }

    private fun drawAbout(c: Canvas) {
        val p = Skin.pal
        val info = profile
        section(c, "系统信息", 166f)
        group(c, 186f, 396f)
        val rows = listOf(
            "系统" to "Android ${PlatformRules.androidName(info.sdkInt)}（API ${info.sdkInt}） · ${info.abi.ifEmpty { "—" }}",
            "屏幕" to "${info.screenWidth}×${info.screenHeight} · ${info.densityDpi}dpi · 缩放 ${String.format(Locale.US, "%.3f", info.designScale)}",
            "平台签名" to (if (info.platformSigned) "是" else "否") + " · 系统 UID " + (if (info.systemUid) "是（1000）" else "否"),
            "版本" to "v$versionName（$versionCode） · 默认桌面 " + (if (info.defaultLauncher) "是" else "否"),
        )
        rows.forEachIndexed { i, (k, v) ->
            val y = 220f + i * 46f
            if (i > 0) line(c, y - 24f)
            Ui.text(c, k, 460f, y, 19f, p.textDim)
            Ui.text(c, Ui.fitText(v, 19f, 1230f), 590f, y, 19f, p.text)
        }
        group(c, 412f, 500f)
        button(c, 460f, 432f, "媒体授权", 150f) { requestMediaAccess() }
        val granted = MediaBridge.get().notificationAccessGranted(context)
        Ui.text(c, if (granted) "通知使用权：已授权" else "通知使用权：未授权", 636f, 456f, 19f, p.textDim)

        section(c, "数据来源", 524f)
        group(c, 544f, 704f)
        listOf(
            "媒体：${state.mediaSource}",
            "导航：${state.navSource}",
            "天气：${state.weatherSource}",
            "车辆：${state.vehicleSource}",
        ).forEachIndexed { i, lineText ->
            Ui.text(c, Ui.fitText(lineText, 19f, 1360f), 460f, 576f + i * 34f, 19f, p.textDim)
        }

        section(c, "关于作者", 728f)
        group(c, 748f, 964f)
        Ui.text(c, "作者：Suzuriel", 460f, 786f, 25f, p.text, bold = true)
        Ui.text(c, "个人爱好开发 · E03 车机桌面", 1856f, 786f, 18f, p.textDim, align = Ui.Align.RIGHT)
        line(c, 816f)
        val disclaimer = listOf(
            "本桌面为个人爱好开发，功能仅供大家测试与交流使用，完全免费，不构成任何商业承诺或担保。",
            "使用本软件产生的一切后果由使用者自行承担；涉及车辆控制的功能请在安全环境下测试，行车中请遵守交通规则。",
            "欢迎交流反馈与提出建议，转载请注明作者：Suzuriel。",
        )
        var dy = 846f
        for (para in disclaimer) {
            for (ln in wrapText(para, 18f, 1380f)) {
                Ui.text(c, ln, 460f, dy, 18f, p.textDim)
                dy += 30f
            }
        }
    }

    // ---------------------------------------------------------------- 分屏与画中画

    private fun drawSplit(c: Canvas) {
        val p = Skin.pal
        val pref = prefs.splitAppPkg
        val pkg = SplitScreen.resolvePackage(context, pref)
        val off = SplitScreen.isOff(pref)
        val missing = pref.isNotBlank() && !off && pkg == null
        val current = when {
            off -> "已关闭分屏"
            pkg != null -> SplitScreen.label(context, pkg) + if (pref.isBlank()) "（自动）" else ""
            missing -> "未安装：${SplitScreen.label(context, pref).ifEmpty { pref }}"
            else -> "未检测到可用应用（自动）"
        }
        val rightPref = prefs.rightPanelPkg.trim()
        val rightInstalled = rightPref.isNotEmpty() &&
            runCatching { context.packageManager.getPackageInfo(rightPref, 0) }.isSuccess
        val rightStatus = when {
            rightPref.isEmpty() -> "音乐卡（默认）"
            rightInstalled -> SplitScreen.label(context, rightPref)
            else -> "未安装：${SplitScreen.label(context, rightPref).ifEmpty { rightPref }}"
        }
        section(c, "桌面分屏", 166f)
        group(c, 186f, 474f)
        actionRow(c, 222f, "分屏应用（左）", current, listOf("选择应用" to onPickSplitApp))
        line(c, 258f)
        actionRow(c, 294f, "右侧应用", rightStatus, buildList {
            if (rightPref.isNotEmpty()) add("恢复音乐卡" to {
                prefs.rightPanelPkg = ""
                onRightAppChanged()
                toast("右侧已恢复音乐卡")
                invalidate()
            })
            add("选择应用" to onPickRightApp)
        })
        line(c, 330f)
        actionRow(c, 366f, "左侧自动选择", "优先使用高德地图", listOf("恢复自动" to {
            prefs.splitAppPkg = SplitScreen.AUTO
            onSplitAppChanged()
            toast("分屏应用：自动（优先高德）")
            invalidate()
        }))
        line(c, 402f)
        actionRow(
            c,
            438f,
            "分屏控制",
            if (off) "已关闭，选择应用或恢复自动即可开启" else "",
            buildList {
                if (pkg != null) add("重新加载" to {
                    onReloadSplit()
                    toast("正在重新加载分屏应用…")
                })
                if (!off) add("关闭分屏" to {
                    prefs.splitAppPkg = SplitScreen.OFF
                    onSplitAppChanged()
                    toast("已关闭分屏")
                    invalidate()
                })
            },
        )
        Ui.text(c, "在桌面第二页使用分屏，需安装 system 版。部分应用仅支持主屏，可在分屏页重试或更换应用。", 460f, 512f, 18f, p.textDim)
        Ui.text(c, "右侧默认显示音乐卡，可为 B 站等应用开启内嵌分屏；左右不可选择同一个应用。", 460f, 542f, 18f, p.textDim)

        section(c, "系统画中画", 586f)
        group(c, 606f, 678f)
        actionRow(c, 642f, "画中画权限", "由 Android 管理，与桌面分屏相互独立", listOf("打开设置" to { openPiPSettings() }))
        Ui.text(c, "若车机没有画中画设置页，将尝试打开应用详情或系统设置。", 460f, 710f, 18f, p.textDim)
    }

    private fun openPiPSettings() {
        val pip = Intent("android.settings.PICTURE_IN_PICTURE_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(pip) }.isSuccess) return
        val pkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg)
        if (pkg != null) {
            val det = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", pkg, null),
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(det) }.isSuccess) {
                toast("已打开系统应用详情")
                return
            }
        }
        if (runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure) {
            toast("本机没有可打开的系统设置页")
        }
    }

    // ---------------------------------------------------------------- 壁纸

    private val libraryItems by lazy { WallpaperLibrary.items(context).toMutableList() }
    private val wallScopes = linkedMapOf("" to "全部", "both" to "通用", "day" to "日间", "night" to "夜间")
    private var wallFilter = ""
    private var editingWallpapers = false
    private val wallSelection = linkedSetOf<String>()
    private var wallEntries = prefs.wallpaperEntries()
    private var wallDialog: AlertDialog? = null

    private fun visibleWallpapers() = if (wallFilter.isEmpty()) libraryItems
        else libraryItems.filter { wallEntries[it.id] == wallFilter }

    private fun finishWallpaperEdit() {
        editingWallpapers = false
        wallSelection.clear()
        invalidate()
    }

    private fun applyWallpaperSelection(ids: List<String>, scope: String) {
        prefs.assignWallpapers(ids, scope)
        wallEntries = prefs.wallpaperEntries()
        finishWallpaperEdit()
        onWallpaperChanged()
        if (scope != "both" && (scope == "night") != prefs.nightMode) {
            dockToast(context, "已设为${wallScopes[scope]}壁纸，切换模式后生效")
        }
    }

    private var wallHeld = false
    private val holdWallpaper = Runnable {
        val id = hits.lastOrNull { it.rect.contains(downX, downY) }?.wallpaperId ?: return@Runnable
        wallHeld = true
        rightTouchActive = false
        manageWallpapers(listOf(id))
    }

    private fun pickWallpaper(id: String) {
        if (editingWallpapers) {
            if (!wallSelection.add(id)) wallSelection.remove(id)
            invalidate()
        } else {
            val scope = wallEntries[id] ?: wallFilter.ifEmpty { "both" }
            if (scope == "both" || scope == (if (prefs.nightMode) "night" else "day")) {
                if (id in wallEntries) {
                    prefs.activateWallpaper(prefs.nightMode, id)
                    onWallpaperChanged()
                    invalidate()
                } else applyWallpaperSelection(listOf(id), scope)
            } else toast("仅${wallScopes[scope]}使用，长按可修改时段")
        }
    }

    private fun manageWallpapers(ids: List<String> = wallSelection.toList()) {
        val current = ids.singleOrNull()?.let { wallEntries[it] }
        val choices = mutableListOf("日夜通用", "仅日间", "仅夜间", "移出切换列表（保留文件）")
        val scopes = listOf("both", "day", "night")
        val checked = scopes.indexOf(current)
        if (checked >= 0) choices[checked] = "✓  " + choices[checked]
        if (ids.none { it.startsWith("preset_") }) choices.add("删除图库文件…")
        fun remove(delete: Boolean) {
            if (delete) {
                libraryItems.filter { it.id in ids }.forEach { WallpaperLibrary.delete(context, it) }
                libraryItems.removeAll { it.id in ids }
            }
            prefs.saveWallpapers(wallEntries - ids.toSet())
            wallEntries = prefs.wallpaperEntries()
            finishWallpaperEdit()
            onWallpaperChanged()
        }
        wallDialog = AlertDialog.Builder(context).setTitle("已选 ${ids.size} 张壁纸")
            .setItems(choices.toTypedArray()) { _, index ->
                when (index) {
                    3 -> remove(false)
                    4 -> wallDialog = AlertDialog.Builder(context).setTitle("删除 ${ids.size} 张图库壁纸？")
                        .setMessage("原始文件仍保留在导入目录。").setNegativeButton("取消", null)
                        .setPositiveButton("删除") { _, _ -> remove(true) }.show()
                    else -> applyWallpaperSelection(ids, scopes[index])
                }
            }.setNegativeButton("取消", null).show()
    }

    private fun wallpaperGridBottom(count: Int): Float {
        if (count <= 0) return 600f
        val rows = (count + WALL_COLS - 1) / WALL_COLS
        return WALL_GRID_TOP + rows * WALL_CARD_H + (rows - 1) * WALL_GAP + 18f
    }

    private fun wallpaperSectionY(count: Int): Float = wallpaperGridBottom(count) + 44f

    private fun wallpaperContentEnd(count: Int): Float = wallpaperSectionY(count) + 122f

    private fun wallpaperScrollMax(): Float =
        (wallpaperContentEnd(visibleWallpapers().size) + 16f - 942f).coerceAtLeast(0f)

    /** 后台生成壁纸库缩略图（每个条目最多排队一次），完成后回主线程刷新。 */
    private fun requestThumb(item: WallpaperLibrary.Item) {
        if (!thumbRequested.add(item.id)) return
        android.os.AsyncTask.SERIAL_EXECUTOR.execute {
            val thumb = runCatching { WallpaperLibrary.ensureThumb(context.applicationContext, item) }.getOrNull()
            post {
                if (thumb != null) thumbRequested.remove(item.id)
                invalidate()
            }
        }
    }

    private fun wallpaperItemsWithDate(item: WallpaperLibrary.Item): String {
        val text = java.text.SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(java.util.Date(item.addedAt))
        return "${item.kind.label} · $text"
    }

    private fun drawWallpaper(c: Canvas) {
        val p = Skin.pal
        val items = visibleWallpapers()
        val activeId = prefs.wallpaperLibraryId
        val active = libraryItems.firstOrNull { it.id == activeId }
        val spec = Wallpapers.spec(prefs.wallpaper)

        group(c, 158f, 234f)
        val current = if (active != null) wallpaperItemsWithDate(active) else "预设 · ${spec.name}"
        valueRow(c, 196f, if (p.dark) "夜间使用中" else "日间使用中", current)
        section(c, "预设风景", 264f)
        Ui.text(c, "轻点应用 · 长按设置时段或移出", 1856f, 264f, 18f, p.textDim, align = Ui.Align.RIGHT)
        presetThumbnails(c, 284f, p.dark, if (active == null) prefs.wallpaper else -1) { pickWallpaper("preset_$it") }

        val count = items.size
        section(c, "我的壁纸 · $count", 410f)
        wallScopes.entries.forEachIndexed { index, (key, label) ->
            val x = 1196f + index * 166f
            val rect = Ui.rect(x, 380f, x + 156f, 438f)
            val chosen = wallFilter == key
            Ui.pill(c, rect, if (chosen) p.accent else p.surfaceSoft)
            Ui.text(c, label, rect.centerX(), rect.centerY(), 21f, if (chosen) p.accentInk else p.text, align = Ui.Align.CENTER)
            hit(rect) { wallFilter = key; invalidate() }
        }
        group(c, 444f, wallpaperGridBottom(count))
        if (count == 0) {
            val cx = 1158f
            Ui.circle(c, cx, 492f, 26f, p.accentSoft)
            Icons.draw(c, Icons.Kind.IMAGE, cx, 492f, 24f, p.accentLight)
            Ui.text(c, "此分组暂无壁纸", cx, 546f, 22f, p.text, bold = true, align = Ui.Align.CENTER)
            Ui.text(c, "点「添加壁纸」可一次选择照片、视频和动图", cx, 578f, 17f, p.textDim, align = Ui.Align.CENTER)
        } else {
            val cardW = (1396f - WALL_GAP * (WALL_COLS - 1)) / WALL_COLS
            for ((index, item) in items.withIndex()) {
                val col = index % WALL_COLS
                val row = index / WALL_COLS
                val left = 460f + col * (cardW + WALL_GAP)
                val top = WALL_GRID_TOP + row * (WALL_CARD_H + WALL_GAP)
                val rect = Ui.rect(left, top, left + cardW, top + WALL_CARD_H)
                if (rect.bottom < rightScroll + 150f || rect.top > rightScroll + rightPanel.bottom) continue
                val selected = if (editingWallpapers) item.id in wallSelection else item.id == activeId
                c.save()
                previewClip.rewind()
                previewClip.addRoundRect(rect, 16f, 16f, Path.Direction.CW)
                c.clipPath(previewClip)
                Ui.fillRound(c, rect, 16f, p.surfaceSoft)
                val thumb = WallpaperLibrary.memThumb(item.id)
                if (thumb != null && !thumb.isRecycled) {
                    c.drawBitmap(thumb, null, rect, null)
                } else {
                    requestThumb(item)
                    Ui.text(c, item.kind.label, rect.centerX(), rect.centerY(), 19f, p.textFaint, align = Ui.Align.CENTER)
                }
                c.restore()
                if (selected) {
                    Ui.strokeRound(c, Ui.rect(rect.left + 1.5f, rect.top + 1.5f, rect.right - 1.5f, rect.bottom - 1.5f), 14.5f, p.accent, 3f)
                    val bx = rect.left + 18f
                    val by = rect.top + 18f
                    Ui.circle(c, bx, by, 13f, p.accent)
                    Icons.draw(c, Icons.Kind.CHECK, bx, by, 14f, p.accentInk)
                } else {
                    Ui.strokeRound(c, rect, 16f, Ui.withAlpha(p.text, if (p.dark) 0x33 else 0x22), 1.2f)
                }
                val scope = wallEntries[item.id]?.let { wallScopes[it] } ?: "未加入"
                val label = "${item.kind.label} · $scope"
                val badge = Ui.rect(rect.left + 12f, rect.bottom - 46f, rect.left + 40f + Ui.textWidth(label, 18f, bold = true), rect.bottom - 10f)
                Ui.pill(c, badge, 0xA6000000.toInt())
                Ui.text(c, label, badge.centerX(), badge.centerY(), 18f, 0xFFFFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
                hit(rect, item.id) { pickWallpaper(item.id) }
            }
        }

        val sectionY = wallpaperSectionY(count)
        section(c, "壁纸轮播", sectionY)
        group(c, sectionY + 18f, sectionY + 122f)
        switchRow(c, sectionY + 50f, "自动轮播静态壁纸", prefs.wallpaperCarousel) {
            prefs.wallpaperCarousel = it
            invalidate()
        }
        chipRow(
            c,
            sectionY + 94f,
            "轮播间隔",
            WallpaperCarousel.INTERVAL_SECONDS.map { if (it >= 60) "${it / 60} 分钟" else "$it 秒" },
            WallpaperCarousel.INTERVAL_SECONDS.indexOf(prefs.wallpaperCarouselIntervalSec),
        ) { idx ->
            prefs.wallpaperCarouselIntervalSec = WallpaperCarousel.INTERVAL_SECONDS[idx]
            invalidate()
        }
    }

    // ---------------------------------------------------------------- 自动任务（参考 cardesk）

    private fun drawTasks(c: Canvas, tasks: List<ScheduledTask>) {
        val p = Skin.pal
        button(c, 460f, 812f, "导入示例", 170f) {
            val list = ScheduledTasks.load(prefs)
            val ids = list.map { it.id }.toSet()
            val added = ScheduledTasks.examples().filter { it.id !in ids }
            if (added.isNotEmpty()) {
                list.addAll(added)
                ScheduledTasks.save(prefs, list)
                added.filter { it.enabled }.forEach { TaskScheduler.schedule(context, it) }
                toast("已导入 ${added.size} 条示例任务")
            } else {
                toast("示例任务已存在")
            }
            invalidate()
        }
        button(c, 646f, 812f, "+ 新建任务", 190f) { openTaskEditor() }
        section(c, "自动任务（${tasks.size}）", 896f)
        if (tasks.isEmpty()) {
            group(c, 916f, 1068f)
            Ui.text(c, "暂无自动任务，可点击「导入示例」或「+ 新建任务」创建规则", 460f, 966f, 21f, p.textDim)
            Ui.text(c, "支持：开机完成后 / 进入桌面后 → 打开应用 / 开启或关闭热点（可设 0–30 秒延迟）。", 460f, 1002f, 18f, p.textFaint)
            return
        }
        val shown = tasks.take(9)
        val groupBottom = minOf(1594f, 934f + shown.size * 68f + 6f)
        group(c, 916f, groupBottom)
        shown.forEachIndexed { i, task ->
            val rowTop = 934f + i * 68f
            if (i > 0) line(c, rowTop - 4f)
            Ui.text(c, Ui.fitText(ScheduledTasks.actionLabel(task, appLabel(task.target)), 23f, 1060f, bold = true), 460f, rowTop + 16f, 23f, p.text, bold = true)
            Ui.text(c, ScheduledTasks.conditionLabel(task) + if (task.enabled) "" else " · 已停用", 460f, rowTop + 44f, 19f, p.textDim)
            iosSwitch(c, rowTop + 30f, task.enabled, right = 1846f)
            hit(Ui.rect(1756f, rowTop + 2f, 1858f, rowTop + 60f)) {
                val list = ScheduledTasks.load(prefs)
                val idx = list.indexOfFirst { it.id == task.id }
                if (idx >= 0) {
                    val next = list[idx].copy(enabled = !task.enabled)
                    list[idx] = next
                    ScheduledTasks.save(prefs, list)
                    if (next.enabled) TaskScheduler.schedule(context, next) else TaskScheduler.cancel(context, next.id)
                }
                invalidate()
            }
            val delRect = Ui.rect(1608f, rowTop + 12f, 1730f, rowTop + 48f)
            Ui.fillRound(c, delRect, 12f, p.surfaceSoft)
            Ui.text(c, "删除", delRect.centerX(), delRect.centerY(), 18f, p.danger, bold = true, align = Ui.Align.CENTER)
            hit(delRect) {
                val list = ScheduledTasks.load(prefs).filter { it.id != task.id }.toMutableList()
                ScheduledTasks.save(prefs, list)
                TaskScheduler.cancel(context, task.id)
                toast("已删除自动任务")
                invalidate()
            }
        }
        if (tasks.size > 9) {
            Ui.text(c, "仅显示前 9 条，共 ${tasks.size} 条", 460f, 1556f, 18f, p.textFaint)
        }
        val noteY = if (tasks.size > 9) 1592f else 1558f
        Ui.text(c, "开机任务在开机广播后按延迟触发；进桌面任务在每次桌面进程启动后按延迟触发。", 460f, noteY, 18f, p.textFaint)
    }

    private fun appLabel(pkg: String): String? {
        if (pkg.isBlank()) return null
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()
    }

    private fun openTaskEditor() {
        taskTargets = runCatching { InstalledApps.query(context) }
            .getOrDefault(emptyList())
            .take(6)
            .map { it.pkg to it.label }
        draftTarget = taskTargets.firstOrNull()?.first ?: ""
        draftConditionIdx = 1
        draftActionIdx = 0
        draftDelayIdx = 2
        taskEditorOpen = true
        invalidate()
    }

    private fun drawTaskEditor(c: Canvas) {
        val p = Skin.pal
        val panel = Ui.rect(520f, 190f, 1400f, 910f)
        canvasScrim(c)
        Ui.card(c, panel, 30f, strong = true)
        Ui.text(c, "新建自动任务", panel.left + 40f, 250f, 34f, p.text, bold = true)
        Ui.text(c, "触发条件", 580f, 330f, 23f, p.textDim)
        optionChips(c, 800f, 330f, ScheduledTasks.CONDITION_LABELS, draftConditionIdx, 20f, editorHits) { draftConditionIdx = it }
        Ui.text(c, "执行动作", 580f, 414f, 23f, p.textDim)
        optionChips(c, 800f, 414f, ScheduledTasks.ACTION_LABELS, draftActionIdx, 20f, editorHits) {
            draftActionIdx = it
            if (it != 0) draftTarget = ""
        }
        var y = 498f
        if (draftActionIdx == 0) {
            Ui.text(c, "目标应用", 580f, y, 23f, p.textDim)
            if (taskTargets.isEmpty()) {
                Ui.text(c, "没有可打开的应用", 800f, y, 21f, p.textFaint)
            } else {
                val labels = taskTargets.map { Ui.fitText(it.second, 20f, 170f, bold = true) }
                val selected = taskTargets.indexOfFirst { it.first == draftTarget }
                optionChips(c, 800f, y, labels, selected, 19f, editorHits) { draftTarget = taskTargets.getOrNull(it)?.first ?: "" }
            }
            y += 82f
        }
        Ui.text(c, "延迟时间", 580f, y, 23f, p.textDim)
        val delayLabels = ScheduledTasks.DELAY_CHOICES.map { if (it == 0) "立即" else "${it} 秒" }
        optionChips(c, 800f, y, delayLabels, draftDelayIdx, 20f, editorHits) { draftDelayIdx = it }
        val saveRect = Ui.rect(780f, 806f, 1010f, 868f)
        val cancelRect = Ui.rect(1040f, 806f, 1220f, 868f)
        Ui.pill(c, saveRect, p.accent, null)
        Ui.text(c, "保存并启用", saveRect.centerX(), saveRect.centerY(), 23f, p.accentInk, bold = true, align = Ui.Align.CENTER)
        editorHits.add(Hit(saveRect) {
            if (draftActionIdx == 0 && draftTarget.isBlank()) {
                toast("请选择目标应用")
            } else {
                val task = ScheduledTask(
                    id = ScheduledTasks.newId(),
                    condition = ScheduledTasks.CONDITION_VALUES[draftConditionIdx],
                    action = ScheduledTasks.ACTION_VALUES[draftActionIdx],
                    target = if (draftActionIdx == 0) draftTarget else "",
                    delaySeconds = ScheduledTasks.DELAY_CHOICES[draftDelayIdx],
                    enabled = true,
                )
                val list = ScheduledTasks.load(prefs)
                list.add(task)
                ScheduledTasks.save(prefs, list)
                TaskScheduler.schedule(context, task)
                taskEditorOpen = false
                toast("已保存自动任务")
                invalidate()
            }
        })
        Ui.pill(c, cancelRect, p.surfaceSoft, p.stroke)
        Ui.text(c, "取消", cancelRect.centerX(), cancelRect.centerY(), 23f, p.text, bold = true, align = Ui.Align.CENTER)
        editorHits.add(Hit(cancelRect) {
            taskEditorOpen = false
            invalidate()
        })
    }

    private fun canvasScrim(c: Canvas) {
        c.drawRect(rightPanel, scrimPaint)
    }

    // ---------------------------------------------------------------- 桌面卡片（4 套固定布局 + 卡片风格）

    private fun drawCards(c: Canvas) {
        val p = Skin.pal
        val current = cardStore.load()
        section(c, "卡片布局方案", 162f)
        val presets = CardLayout.Preset.values()
        val gap = 16f
        val totalW = 1856f - 460f
        val cardW = (totalW - gap * (presets.size - 1)) / presets.size
        val top = 184f
        val cardH = 186f
        presets.forEachIndexed { i, preset ->
            val left = 460f + i * (cardW + gap)
            val card = Ui.rect(left, top, left + cardW, top + cardH)
            val selected = preset == current
            Ui.fillRound(c, card, 18f, if (selected) p.accentSoft else Ui.withAlpha(p.text, if (p.dark) 0x14 else 0x0A))
            Ui.strokeRound(c, card, 18f, if (selected) p.accent else p.stroke, if (selected) 2.4f else 1.1f)
            val preview = Ui.rect(card.left + 10f, card.top + 10f, card.right - 10f, card.top + 120f)
            c.save()
            previewClip.rewind()
            previewClip.addRoundRect(preview, 12f, 12f, Path.Direction.CW)
            c.clipPath(previewClip)
            drawPresetPreview(c, preview, preset)
            c.restore()
            Ui.strokeRound(c, preview, 12f, Ui.withAlpha(p.text, if (p.dark) 0x24 else 0x18), 1f)
            if (selected) {
                val bx = preview.right - 15f
                val by = preview.top + 15f
                Ui.circle(c, bx, by, 12f, p.accent)
                Icons.draw(c, Icons.Kind.CHECK, bx, by, 13f, p.accentInk)
            }
            Ui.text(c, preset.label, card.left + 12f, card.top + 142f, 19f, if (selected) p.accentLight else p.text, bold = true)
            Ui.text(c, Ui.fitText(preset.desc, 14f, card.width() - 24f), card.left + 12f, card.top + 166f, 14f, p.textDim)
            hit(card) {
                cardStore.save(preset)
                onCardLayoutChanged()
                Logx.i(LogTags.SETTING, "切换桌面卡片布局", "preset" to preset.id, "label" to preset.label)
                invalidate()
            }
        }

        section(c, "卡片风格", 404f)
        group(c, 424f, 636f)
        sliderRow(c, 458f, "卡片透明度", prefs.cardOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.cardOpacity = v
            onCardStyleChanged()
        }
        sliderRow(c, 508f, "卡片圆角", prefs.cardRadius, CardStyle.MIN_RADIUS, CardStyle.MAX_RADIUS, "px") { v ->
            prefs.cardRadius = v
            onCardStyleChanged()
        }
        val colorIdx = cardColors.indexOfFirst { it.second == prefs.cardColor }.takeIf { it >= 0 } ?: 0
        chipRow(c, 562f, "卡片颜色", cardColors.map { it.first }, colorIdx) { idx ->
            prefs.cardColor = cardColors[idx].second
            onCardStyleChanged()
            invalidate()
        }
        uiText13(c, "自选颜色会按日/夜主题自动派生卡片内嵌层级；透明度对卡片与内嵌块同时生效。", 610f)

        val resetRect = Ui.rect(460f, 680f, 760f, 728f)
        Ui.fillRound(c, resetRect, 14f, Ui.withAlpha(p.text, if (p.dark) 0x1F else 0x14))
        Ui.text(c, "恢复默认布局与风格", resetRect.centerX(), resetRect.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(resetRect) {
            cardStore.save(CardLayout.DEFAULT)
            prefs.cardOpacity = CardStyle.DEFAULT_OPACITY
            prefs.cardRadius = CardStyle.DEFAULT_RADIUS
            prefs.cardColor = 0
            prefs.glassTheme = true
            onCardStyleChanged()
            onCardLayoutChanged()
            Logx.i(LogTags.SETTING, "恢复默认卡片布局与风格")
            toast("已恢复默认布局与风格")
            invalidate()
        }
        if (CardLayout.hasQuick(current)) {
            val quickRect = Ui.rect(776f, 680f, 1056f, 728f)
            Ui.fillRound(c, quickRect, 14f, p.accentSoft)
            Ui.text(c, "配置快捷应用卡…", quickRect.centerX(), quickRect.centerY(), 20f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            hit(quickRect) { onOpenQuickEdit() }
        } else {
            Ui.text(c, "当前布局不含快捷应用卡，切到「经典五卡」或「右侧竖排」后可配置。", 776f, 704f, 18f, p.textDim)
        }
        uiText13(c, "4 套布局与卡片风格全部持久化；隐藏卡片仅保留壁纸、时钟歌词与底部 Dock。", 764f)
    }

    /** 卡片布局方案预览：迷你壁纸 + 时钟歌词 + 对应的底部卡片排布示意。 */
    private fun drawPresetPreview(c: Canvas, r: RectF, preset: CardLayout.Preset) {
        val p = Skin.pal
        val top = if (p.dark) 0xFF2B3A50.toInt() else 0xFFCFE0F0.toInt()
        val bottom = if (p.dark) 0xFF11161F.toInt() else 0xFFF3F7FB.toInt()
        Ui.fillGradientRound(c, r, 12f, top, bottom)
        Ui.text(c, "12:30", r.centerX(), r.top + 30f, 22f, Ui.withAlpha(p.text, 0xCC), bold = true, align = Ui.Align.CENTER)
        val lineW = r.width() * 0.30f
        Ui.fillRound(c, Ui.rect(r.centerX() - lineW / 2f, r.top + 50f, r.centerX() + lineW / 2f, r.top + 55f), 2.5f, Ui.withAlpha(p.text, 0x44))
        Ui.fillRound(c, Ui.rect(r.centerX() - lineW * 0.35f, r.top + 63f, r.centerX() + lineW * 0.35f, r.top + 68f), 2.5f, Ui.withAlpha(p.text, 0x2E))

        val rowTop = r.bottom - 36f
        val rowBottom = r.bottom - 12f
        val rowLeft = r.left + 10f
        val rowRight = r.right - 10f
        when (preset) {
            CardLayout.Preset.CLASSIC -> {
                val cards = CardLayout.widths(preset)
                val gap = 4f
                val available = (rowRight - rowLeft) - gap * (cards.size - 1)
                val totalNat = cards.sumOf { it.second.toDouble() }.toFloat()
                var x = rowLeft
                for ((_, width) in cards) {
                    val cw = available * (width / totalNat)
                    val rect = Ui.rect(x, rowTop, x + cw, rowBottom)
                    Ui.fillRound(c, rect, 4f, Ui.withAlpha(p.text, if (p.dark) 0x2E else 0x24))
                    Ui.strokeRound(c, rect, 4f, Ui.withAlpha(p.text, 0x33), 0.8f)
                    x += cw + gap
                }
            }
            CardLayout.Preset.RIGHT_STACK -> {
                val sideW = r.width() * 0.42f
                val x0 = r.right - 12f - sideW
                val gap = 5f
                val top0 = r.top + 14f
                val h = ((r.bottom - 12f - top0) - gap * 2f) / 3f
                for (j in 0..2) {
                    val rect = Ui.rect(x0, top0 + j * (h + gap), x0 + sideW, top0 + j * (h + gap) + h)
                    Ui.fillRound(c, rect, 5f, Ui.withAlpha(p.text, if (p.dark) 0x2E else 0x24))
                    Ui.strokeRound(c, rect, 5f, Ui.withAlpha(p.text, 0x33), 0.8f)
                    when (j) {
                        0 -> for (k in 0..3) {
                            Ui.circle(c, rect.left + rect.width() * (k + 0.5f) / 4f, rect.centerY(), 2.4f, Ui.withAlpha(p.text, 0x88))
                        }
                        1 -> {
                            Ui.fillRound(c, Ui.rect(rect.left + 5f, rect.top + 4f, rect.left + 8f + h * 0.4f, rect.bottom - 4f), 2f, p.accent)
                            Ui.circle(c, rect.right - 12f, rect.centerY(), 4.5f, p.accent)
                        }
                        else -> for (k in 0..2) {
                            Ui.circle(c, rect.left + rect.width() * (k + 0.5f) / 3f, rect.centerY(), 3f, Ui.withAlpha(p.accent, 0xAA))
                        }
                    }
                }
            }
            CardLayout.Preset.DUAL_FOCUS -> {
                val gap = 4f
                val w = (rowRight - rowLeft - gap) / 2f
                val music = Ui.rect(rowLeft, rowTop, rowLeft + w, rowBottom)
                val climate = Ui.rect(rowLeft + w + gap, rowTop, rowRight, rowBottom)
                for (rect in listOf(music, climate)) {
                    Ui.fillRound(c, rect, 4f, Ui.withAlpha(p.accent, 0x44))
                    Ui.strokeRound(c, rect, 4f, Ui.withAlpha(p.accent, 0x88), 0.8f)
                }
                Ui.fillRound(c, Ui.rect(music.left + 5f, music.top + 5f, music.left + 19f, music.bottom - 5f), 3f, p.accent)
                Ui.fillRound(c, Ui.rect(music.left + 24f, music.top + 7f, music.left + 70f, music.top + 10f), 1.5f, Ui.withAlpha(p.text, 0x66))
                Ui.fillRound(c, Ui.rect(music.left + 24f, music.top + 13f, music.left + 52f, music.top + 16f), 1.5f, Ui.withAlpha(p.text, 0x44))
                Ui.circle(c, music.right - 12f, music.centerY(), 6f, p.accent)
                for (j in 0..2) {
                    val cx = climate.left + climate.width() * (j + 0.5f) / 3f
                    Ui.circle(c, cx, climate.centerY(), 5f, Ui.withAlpha(p.accent, 0xAA))
                    Ui.circle(c, cx, climate.centerY(), 2f, p.accent)
                }
            }
            CardLayout.Preset.HIDDEN -> {
                val dock = Ui.rect(r.left + r.width() * 0.22f, r.bottom - 13f, r.right - r.width() * 0.22f, r.bottom - 7f)
                Ui.fillRound(c, dock, 3f, Ui.withAlpha(p.text, 0x33))
            }
        }
    }

    private fun uiText13(c: Canvas, text: String, y: Float) {
        Ui.text(c, text, 460f, y, 19f, Skin.pal.textFaint)
    }

    // ---------------------------------------------------------------- 弹窗与浮层（参考 cardesk）

    private fun drawOverlays(c: Canvas) {
        val p = Skin.pal
        section(c, "车控弹窗", 166f)
        group(c, 186f, 246f)
        sliderRow(c, 216f, "空调弹窗透明度", prefs.climateOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.climateOpacity = v
            onUiPrefsChanged()
        }
        section(c, "桌面浮层", 282f)
        group(c, 302f, 424f)
        sliderRow(c, 334f, "应用抽屉透明度", prefs.drawerOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.drawerOpacity = v
            onUiPrefsChanged()
        }
        sliderRow(c, 386f, "最近任务浮层透明度", prefs.floatOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.floatOpacity = v
            onUiPrefsChanged()
        }
        section(c, "系统弹窗", 458f)
        group(c, 478f, 618f)
        sliderRow(c, 510f, "设置与通用弹窗透明度", prefs.dialogOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.dialogOpacity = v
            onUiPrefsChanged()
        }
        val resetRect = Ui.rect(460f, 548f, 820f, 596f)
        Ui.fillRound(c, resetRect, 14f, p.accentSoft)
        Ui.text(c, "恢复全部浮层默认透明度", resetRect.centerX(), resetRect.centerY(), 20f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(resetRect) {
            prefs.climateOpacity = 100
            prefs.drawerOpacity = 100
            prefs.floatOpacity = 100
            prefs.dialogOpacity = 100
            onUiPrefsChanged()
            toast("已恢复全部浮层默认透明度")
            invalidate()
        }
        uiText13(c, "四档透明度互相独立：分别作用于空调弹窗、全部应用抽屉、最近任务与设置/通用弹窗的卡面（0–100%）。", 660f)
        uiText13(c, "透明度只影响卡面与内嵌块，1px 描边与文字保持清晰可读。", 696f)
    }

    // ---------------------------------------------------------------- U盘文件
    // 性能不变量：禁止 draw / 进页 / 定时器 / MEDIA_* 广播触发扫盘；
    // 仅「扫描 U 盘 / 刷新 / 打开目录 / 删除后重列」显式动作碰 IO；usbLoading 单飞。

    private fun usbScrollMax(): Float {
        if (usbVolumes.isEmpty()) return 0f
        val rowH = 72f
        val gap = 8f
        val listTop = 384f
        val n = max(1, usbEntries.size)
        val contentEnd = listTop + n * (rowH + gap) + 100f
        return (contentEnd - (rightPanel.bottom - 12f)).coerceAtLeast(0f)
    }

    private fun refreshUsbVolumes(resetPath: Boolean = true) {
        if (usbLoading) return
        usbLoading = true
        invalidate()
        Thread({
            val vols = runCatching { UsbStorage.volumes(context.applicationContext) }.getOrDefault(emptyList())
            post {
                usbVolumes = vols
                usbScanned = true
                if (vols.isEmpty()) {
                    usbVolumeIdx = 0
                    usbDir = null
                    usbEntries = emptyList()
                } else {
                    if (usbVolumeIdx !in vols.indices) usbVolumeIdx = 0
                    if (resetPath || usbDir == null || !UsbStorage.isUnderVolume(usbDir!!, vols[usbVolumeIdx].root)) {
                        usbDir = vols[usbVolumeIdx].root
                    }
                    usbEntries = usbDir?.let { UsbStorage.list(it) }.orEmpty()
                }
                usbScroll = 0f
                rightScroll = 0f
                usbLoading = false
                invalidate()
            }
        }, "usb-scan").apply { isDaemon = true }.start()
    }

    private fun openUsbDir(dir: File) {
        if (usbLoading) return
        val root = usbVolumes.getOrNull(usbVolumeIdx)?.root ?: return
        if (!UsbStorage.isUnderVolume(dir, root)) {
            toast("路径不在当前 U 盘内")
            return
        }
        usbLoading = true
        invalidate()
        Thread({
            val entries = UsbStorage.list(dir)
            post {
                usbDir = dir
                usbEntries = entries
                usbScroll = 0f
                rightScroll = 0f
                usbLoading = false
                invalidate()
            }
        }, "usb-list").apply { isDaemon = true }.start()
    }

    private fun drawUsbFiles(c: Canvas) {
        val p = Skin.pal
        val cx = 1158f
        if (usbVolumes.isEmpty()) {
            drawUsbIdleOrEmpty(c, cx)
            drawUsbDeleteSheet(c)
            return
        }

        // —— Finder 式工具栏：卷 + 路径 + 刷新/上级 ——
        section(c, "可移动磁盘", 166f)
        group(c, 186f, 328f)
        val labels = usbVolumes.map { it.label }
        chipRow(c, 220f, "卷", labels, usbVolumeIdx.coerceIn(0, labels.lastIndex)) { idx ->
            usbVolumeIdx = idx
            openUsbDir(usbVolumes[idx].root)
        }
        line(c, 252f)
        val root = usbVolumes.getOrNull(usbVolumeIdx)?.root
        val parent = usbDir?.parentFile
        val canUp = root != null && usbDir != null && parent != null && UsbStorage.isUnderVolume(parent, root)
        val refreshW = Ui.textWidth(if (usbLoading) "扫描中…" else "刷新", 21f, bold = true) + 40f
        val upW = if (canUp && !usbLoading) 120f else 0f
        val actionsLeft = 1856f - refreshW - if (upW > 0f) upW + 12f else 0f
        val path = usbDir?.absolutePath ?: usbVolumes[usbVolumeIdx].root.absolutePath
        val pathMax = (actionsLeft - 560f).coerceAtLeast(200f)
        Ui.text(c, "位置", 460f, 292f, 18f, p.textDim)
        Ui.text(c, Ui.fitText(path, 20f, pathMax), 540f, 292f, 20f, p.text)
        var actionX = actionsLeft
        if (canUp && !usbLoading) {
            button(c, actionX, 268f, "上级", upW) { openUsbDir(parent!!) }
            actionX += upW + 12f
        }
        if (!usbLoading) {
            button(c, actionX, 268f, "刷新", refreshW) { refreshUsbVolumes(resetPath = false) }
        } else {
            Ui.text(c, "扫描中…", actionX + refreshW / 2f, 292f, 18f, p.textDim, align = Ui.Align.CENTER)
        }
        if (usbBusy) Ui.text(c, "处理中…", 460f, 318f, 16f, p.warn)

        section(c, "文件", 360f)
        val listTop = 384f
        val rowH = 72f
        val gap = 8f
        if (usbEntries.isEmpty() && !usbLoading) {
            group(c, listTop, listTop + 120f)
            Ui.text(c, "此文件夹为空", cx, listTop + 58f, 22f, p.textDim, bold = true, align = Ui.Align.CENTER)
        } else if (usbLoading && usbEntries.isEmpty()) {
            group(c, listTop, listTop + 100f)
            Ui.text(c, "正在读取…", cx, listTop + 50f, 20f, p.textDim, align = Ui.Align.CENTER)
        } else {
            val bottom = listTop + usbEntries.size * (rowH + gap) + 12f
            group(c, listTop, bottom.coerceAtLeast(listTop + 80f))
            usbEntries.forEachIndexed { i, entry ->
                val top = listTop + 12f + i * (rowH + gap)
                val row = Ui.rect(448f, top, 1868f, top + rowH)
                Ui.fillRound(c, row, 16f, p.surfaceSoft)
                val tag = when {
                    entry.isDir -> "文件夹"
                    entry.isApk -> "APK"
                    else -> "文件"
                }
                val tagColor = when {
                    entry.isApk -> p.accent
                    entry.isDir -> 0xFF64D2FF.toInt()
                    else -> p.textDim
                }
                val box = Ui.rect(row.left + 14f, top + 14f, row.left + 86f, top + 58f)
                Ui.fillRound(c, box, 12f, Ui.withAlpha(tagColor, 0x28))
                Ui.text(c, tag, box.centerX(), box.centerY(), 13f, tagColor, bold = true, align = Ui.Align.CENTER)
                val nameMax = if (entry.isDir) 980f else if (entry.isApk) 780f else 860f
                Ui.text(c, Ui.fitText(entry.name, 20f, nameMax, bold = true), row.left + 100f, top + 28f, 20f, p.text, bold = true)
                val sub = if (entry.isDir) "轻点打开" else UsbStorage.formatSize(entry.size)
                Ui.text(c, sub, row.left + 100f, top + 52f, 15f, p.textDim)
                if (entry.isDir) {
                    // iOS disclosure chevron
                    Ui.strokePath(c, p.textFaint, 2.2f) { path ->
                        val cy = top + rowH / 2f
                        path.moveTo(row.right - 42f, cy - 7f)
                        path.lineTo(row.right - 28f, cy)
                        path.lineTo(row.right - 42f, cy + 7f)
                    }
                    hit(row) { if (!usbLoading) openUsbDir(entry.file) }
                } else {
                    if (entry.isApk && !usbBusy) {
                        val install = Ui.rect(row.right - 250f, top + 16f, row.right - 136f, top + 56f)
                        Ui.fillRound(c, install, 14f, p.accentSoft)
                        Ui.text(c, "安装", install.centerX(), install.centerY(), 18f, p.accentLight, bold = true, align = Ui.Align.CENTER)
                        hit(install) { installUsbApk(entry) }
                    }
                    val del = Ui.rect(row.right - 120f, top + 16f, row.right - 16f, top + 56f)
                    Ui.fillRound(c, del, 14f, Ui.withAlpha(0xFFFF453A.toInt(), 0x22))
                    Ui.text(c, "删除", del.centerX(), del.centerY(), 18f, 0xFFFF453A.toInt(), bold = true, align = Ui.Align.CENTER)
                    hit(del) { usbDeleteTarget = entry; invalidate() }
                }
            }
        }
        Ui.text(
            c,
            "会话内保留列表，切页不重扫。APK 安装需 system 包；删除不可恢复。",
            460f,
            listTop + max(1, usbEntries.size) * (rowH + gap) + 36f,
            16f,
            p.textFaint,
        )
        drawUsbDeleteSheet(c)
    }

    /** iOS 空状态：图标 + 标题 + 副文案 + 主按钮；不触发任何 IO。 */
    private fun drawUsbIdleOrEmpty(c: Canvas, cx: Float) {
        val p = Skin.pal
        section(c, "可移动磁盘", 166f)
        group(c, 186f, 520f)
        val iconY = 280f
        Ui.circle(c, cx, iconY, 36f, p.accentSoft)
        Icons.draw(c, Icons.Kind.FILE, cx, iconY, 32f, p.accentLight)
        when {
            usbLoading -> {
                Ui.text(c, "正在扫描…", cx, iconY + 72f, 26f, p.text, bold = true, align = Ui.Align.CENTER)
                Ui.text(c, "仅列举可移动卷，不含内部存储", cx, iconY + 112f, 18f, p.textDim, align = Ui.Align.CENTER)
            }
            !usbScanned -> {
                Ui.text(c, "没有可移动磁盘", cx, iconY + 72f, 26f, p.text, bold = true, align = Ui.Align.CENTER)
                Ui.text(c, "插入 U 盘后点下方扫描。不会后台检测或轮询。", cx, iconY + 112f, 18f, p.textDim, align = Ui.Align.CENTER)
                val btnW = 200f
                button(c, cx - btnW / 2f, iconY + 148f, "扫描 U 盘", btnW) { refreshUsbVolumes(resetPath = true) }
            }
            else -> {
                Ui.text(c, "未检测到 U 盘", cx, iconY + 72f, 26f, p.text, bold = true, align = Ui.Align.CENTER)
                Ui.text(c, "请确认已插入可移动存储，再试一次。", cx, iconY + 112f, 18f, p.textDim, align = Ui.Align.CENTER)
                val btnW = 180f
                button(c, cx - btnW / 2f, iconY + 148f, "再试一次", btnW) { refreshUsbVolumes(resetPath = true) }
            }
        }
        Ui.text(c, "仅列出可移动卷，不含内部存储。关闭设置后列表会清空。", 460f, 560f, 16f, p.textFaint)
    }

    private fun drawUsbDeleteSheet(c: Canvas) {
        val p = Skin.pal
        val target = usbDeleteTarget ?: return
        c.drawRect(0f, 0f, 1920f, 1080f, scrimPaint.apply { color = 0x99000000.toInt() })
        val panel = Ui.rect(560f, 360f, 1360f, 640f)
        Ui.card(c, panel, 28f, strong = true)
        Ui.text(c, "删除文件", panel.left + 36f, panel.top + 48f, 28f, p.text, bold = true)
        Ui.text(c, Ui.fitText(target.file.absolutePath, 18f, 720f), panel.left + 36f, panel.top + 100f, 18f, p.textDim)
        Ui.text(c, "删除后无法恢复，确认删除？", panel.left + 36f, panel.top + 148f, 20f, p.text)
        val cancel = Ui.rect(panel.left + 36f, panel.bottom - 92f, panel.left + 280f, panel.bottom - 32f)
        val ok = Ui.rect(panel.right - 280f, panel.bottom - 92f, panel.right - 36f, panel.bottom - 32f)
        Ui.fillRound(c, cancel, 16f, p.surfaceSoft)
        Ui.fillRound(c, ok, 16f, 0xFFFF453A.toInt())
        Ui.text(c, "取消", cancel.centerX(), cancel.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, "删除", ok.centerX(), ok.centerY(), 20f, 0xFFFFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        hit(Ui.rect(0f, 0f, 1920f, 1080f)) { usbDeleteTarget = null; invalidate() }
        hit(cancel) { usbDeleteTarget = null; invalidate() }
        hit(ok) {
            val f = target.file
            usbDeleteTarget = null
            usbBusy = true
            invalidate()
            Thread({
                val okDel = runCatching {
                    if (f.isDirectory) f.deleteRecursively() else f.delete()
                }.getOrDefault(false)
                post {
                    usbBusy = false
                    toast(if (okDel) "已删除 ${target.name}" else "删除失败")
                    usbDir?.let { openUsbDir(it) } ?: refreshUsbVolumes(resetPath = false)
                }
            }, "usb-del").apply { isDaemon = true }.start()
        }
    }

    private fun installUsbApk(entry: UsbStorage.Entry) {
        if (usbBusy || !entry.isApk) return
        usbBusy = true
        invalidate()
        toast("正在安装 ${entry.name}…")
        Thread({
            AppManager.installApk(context.applicationContext, entry.file, entry.name) { ok, msg ->
                post {
                    usbBusy = false
                    toast(if (ok) "安装成功：$msg" else "安装失败：$msg")
                    invalidate()
                }
            }
        }, "usb-install").apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- 启停控制（参考 cardesk）

    private fun drawAutostop(c: Canvas) {
        val p = Skin.pal
        section(c, "发动机启停（ISS）", 166f)
        group(c, 186f, 292f)
        switchRow(c, 218f, "自动保持关闭启停（含持续守护）", prefs.issKeepEnabled) { on ->
            prefs.issKeepEnabled = on
            if (on) {
                writeIss(false)
            } else {
                toast("已关闭「自动保持关闭启停」，不再改动车机启停")
            }
            invalidate()
        }
        Ui.text(c, "开启后桌面启动时写入关闭启停，并在运行期间每 6 秒检查一次，检测到被重新打开会自动关闭（实车待验证）。", 460f, 262f, 18f, p.textDim)
        section(c, "车机当前状态", 328f)
        group(c, 348f, 514f)
        if (issState == null && !issLoading) refreshIssState()
        valueRow(c, 382f, "启停", issState ?: "读取中…")
        val offRect = Ui.rect(460f, 430f, 700f, 478f)
        val onRect = Ui.rect(716f, 430f, 956f, 478f)
        val refreshRect = Ui.rect(972f, 430f, 1152f, 478f)
        Ui.fillRound(c, offRect, 14f, p.accentSoft)
        Ui.text(c, "立即关闭启停", offRect.centerX(), offRect.centerY(), 20f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(offRect) { writeIss(false) }
        Ui.fillRound(c, onRect, 14f, Ui.withAlpha(p.text, if (p.dark) 0x1F else 0x14))
        Ui.text(c, "立即开启启停", onRect.centerX(), onRect.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(onRect) { writeIss(true) }
        Ui.fillRound(c, refreshRect, 14f, Ui.withAlpha(p.text, if (p.dark) 0x1F else 0x14))
        Ui.text(c, "刷新状态", refreshRect.centerX(), refreshRect.centerY(), 20f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(refreshRect) { issState = null; refreshIssState(); invalidate() }
        Ui.text(c, "写入口径：AdaptAPI 功能号 SETTING_FUNC_ENGINE_STOP_START（0x20020100），仅 0/1 有效。", 460f, 556f, 18f, p.textFaint)
        Ui.text(c, "模拟器 / 未连接车控时如实提示不可用，不假装写入成功。", 460f, 588f, 18f, p.textFaint)
    }

    private fun refreshIssState() {
        if (issLoading) return
        issLoading = true
        Thread({
            val text = runCatching { VehicleBridge.readIssState() }.getOrDefault("启停状态读不到")
            post {
                issLoading = false
                issState = text
                if (selectedKey == "autostop") invalidate()
            }
        }, "iss-state").apply { isDaemon = true }.start()
    }

    private fun writeIss(on: Boolean) {
        toast(if (on) "正在开启启停…" else "正在关闭启停…")
        Thread({
            VehicleBridge.setIssEnabled(on) { ok, msg ->
                post {
                    toast(msg)
                    if (ok) issState = if (on) "启停开着" else "启停已关闭"
                    else {
                        issState = null
                        refreshIssState()
                    }
                    if (selectedKey == "autostop") invalidate()
                }
            }
        }, "iss-write").apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- 空调联动

    private fun drawAutoHvac(c: Canvas) {
        val p = Skin.pal
        section(c, "自动切换内外循环（实车待验证）", 166f)
        group(c, 186f, 486f)
        switchRow(c, 220f, "空调开启时自动切换内外循环", prefs.autoRecircEnabled) {
            prefs.autoRecircEnabled = it
            invalidate()
        }
        line(c, 254f)
        chipRow(c, 288f, "内循环时长", Prefs.AUTO_RECIRC_INNER_OPTIONS.map { "${it} 分钟" }, Prefs.AUTO_RECIRC_INNER_OPTIONS.indexOf(prefs.autoRecircInnerMin)) { idx ->
            prefs.autoRecircInnerMin = Prefs.AUTO_RECIRC_INNER_OPTIONS[idx]
            invalidate()
        }
        line(c, 322f)
        chipRow(c, 356f, "外循环时长", Prefs.AUTO_RECIRC_OUTER_OPTIONS.map { "${it} 分钟" }, Prefs.AUTO_RECIRC_OUTER_OPTIONS.indexOf(prefs.autoRecircOuterMin)) { idx ->
            prefs.autoRecircOuterMin = Prefs.AUTO_RECIRC_OUTER_OPTIONS[idx]
            invalidate()
        }
        line(c, 390f)
        valueRow(c, 420f, "车控状态", if (VehicleBridge.isReal) "车控已连接（实车待验证）" else "未连接车控（模拟器不写入）")
        Ui.text(c, "逻辑：空调电源为开时先内循环，达到内循环时长切外循环，达到外循环时长切回内循环；空调关闭后重置。", 460f, 534f, 18f, p.textFaint)
        Ui.text(c, "内循环达到设定时长后切换外循环，再按外循环时长切回；模拟器无车控句柄时不写入，不伪造成功。", 460f, 566f, 18f, p.textFaint)

        section(c, "开机空调场景", 616f)
        val custom = prefs.climateBootSceneId == ClimateScenes.ID_CUSTOM
        group(c, 636f, if (custom) HVAC_CONTENT_END - 24f else 860f)
        switchRow(c, 666f, "开机自动应用所选场景", prefs.climateBootSceneEnabled) {
            prefs.climateBootSceneEnabled = it
            invalidate()
        }
        line(c, 696f)
        val bootIdx = ClimateScenes.bootChipIds.indexOf(prefs.climateBootSceneId).coerceAtLeast(0)
        chipRow(c, 726f, "预设", ClimateScenes.bootChipLabels, bootIdx) { idx ->
            prefs.climateBootSceneId = ClimateScenes.bootChipIds[idx]
            if (ClimateScenes.bootChipIds[idx] == ClimateScenes.ID_NONE) prefs.climateBootSceneEnabled = false
            invalidate()
        }
        line(c, 756f)
        val preview = ClimateScenes.resolve(prefs)?.steps?.joinToString(" · ") ?: "不自动写入"
        valueRow(c, 786f, "将写入", Ui.fitText(preview, 20f, 980f))
        Ui.text(c, "与车辆状态「场景」同源；桌面就绪后写入一次。未选预设或关闭开关则不动作。", 460f, 830f, 17f, p.textFaint)
        if (custom) {
            line(c, 860f)
            val tempLabel = String.format(java.util.Locale.US, "%.1f°C", prefs.climateCustomTempC)
            stepperRow(c, 890f, "温度", tempLabel, step = ClimateState.TEMP_STEP) { delta ->
                prefs.climateCustomTempC = (prefs.climateCustomTempC + delta)
                    .coerceIn(ClimateState.TEMP_MIN, ClimateState.TEMP_MAX)
                invalidate()
            }
            line(c, 920f)
            val fanLabel = if (prefs.climateCustomFan >= ClimateState.FAN_MAX) "最大" else "${prefs.climateCustomFan} 档"
            stepperRow(c, 950f, "风量", fanLabel, step = 1f) { delta ->
                prefs.climateCustomFan = (prefs.climateCustomFan + delta.toInt())
                    .coerceIn(ClimateState.FAN_MIN, ClimateState.FAN_MAX)
                invalidate()
            }
            line(c, 980f)
            switchRow(c, 1010f, "A/C", prefs.climateCustomAc) { prefs.climateCustomAc = it; invalidate() }
            line(c, 1040f)
            switchRow(c, 1070f, "前风挡除霜", prefs.climateCustomDefrost) { prefs.climateCustomDefrost = it; invalidate() }
            line(c, 1100f)
            switchRow(c, 1130f, "内循环", prefs.climateCustomRecirc) { prefs.climateCustomRecirc = it; invalidate() }
            line(c, 1160f)
            switchRow(c, 1190f, "主驾座椅加热", prefs.climateCustomSeatHeat) {
                prefs.climateCustomSeatHeat = it
                if (it) prefs.climateCustomSeatVent = false
                invalidate()
            }
            line(c, 1220f)
            switchRow(c, 1250f, "主驾座椅通风", prefs.climateCustomSeatVent) {
                prefs.climateCustomSeatVent = it
                if (it) prefs.climateCustomSeatHeat = false
                invalidate()
            }
        }
    }

    // ---------------------------------------------------------------- 原厂设置

    private fun drawOemSettings(c: Canvas) {
        val p = Skin.pal
        SystemSettingsCatalog.warmAsync(context)
        val entries = SystemSettingsCatalog.entries()
        button(c, 1420f, 90f, "重新扫描", 160f) {
            SystemSettingsCatalog.invalidate()
            SystemSettingsCatalog.warmAsync(context)
            toast("正在重新扫描原厂设置入口…")
            postDelayed({ invalidate() }, 800L)
        }
        button(c, 1592f, 90f, "系统设置", 200f) { openSystemSettings() }
        section(c, "原厂设置入口", 178f)
        if (entries.isEmpty()) {
            val warmed = SystemSettingsCatalog.isWarmed()
            group(c, 198f, 292f)
            Ui.text(
                c,
                if (warmed) "这台车机没有解析到原厂设置入口（原厂设置包可能未安装或被禁用）" else "正在扫描原厂设置入口…",
                460f,
                240f,
                20f,
                p.textDim,
            )
            if (!warmed) postDelayed({ invalidate() }, 600L)
            return
        }
        val shown = entries.take(38)
        val rows = (shown.size + 1) / 2
        group(c, 198f, minOf(1016f, 222f + rows * 42f + 10f))
        shown.forEachIndexed { i, entry ->
            val left = 460f + (i % 2) * 700f
            val y = 222f + (i / 2) * 42f
            Ui.text(c, Ui.fitText(entry.label, 19f, 420f), left, y + 12f, 19f, p.text)
            Ui.text(c, Ui.fitText(entry.source, 17f, 240f), left + 664f, y + 12f, 17f, p.textDim, align = Ui.Align.RIGHT)
            hit(Ui.rect(left - 12f, y - 8f, left + 676f, y + 34f)) {
                if (!SystemSettingsCatalog.open(context, entry)) toast("打不开：${entry.label}")
            }
        }
        if (entries.size > shown.size) {
            Ui.text(c, "仅显示前 ${shown.size} 项，共 ${entries.size} 项", 460f, 1024f, 18f, p.textFaint)
        }
    }

    // ---------------------------------------------------------------- 局域网（传输 + 调试）

    /** 标签与值分列左对齐（值从 780 起），避免长路径贴到标签。 */
    private fun lanKv(c: Canvas, y: Float, label: String, value: String) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 22f, p.text)
        Ui.text(c, Ui.fitText(value, 20f, 1040f), 780f, y, 20f, p.textDim)
    }

    private fun lanScrollMax(): Float {
        val files = LanServer.root(context).listFiles()?.size ?: 0
        val shown = minOf(files, 10)
        val contentEnd = if (files == 0) 1020f else 960f + shown * 36f + if (files > 10) 30f else 0f
        return (contentEnd + 24f - (rightPanel.bottom - 12f)).coerceAtLeast(0f)
    }

    private fun drawLan(c: Canvas) {
        val p = Skin.pal
        val ip = LanServer.localIpv4() ?: "未连接网络"
        val base = "http://$ip:${LanServer.PORT}"
        val err = LanServer.error()

        section(c, "服务", 166f)
        val btnY = if (err != null) 468f else 418f
        val svcBottom = btnY + 64f
        group(c, 186f, svcBottom)
        Ui.text(c, "同一 Wi‑Fi / 车机热点下，浏览器可传文件，也可打开调试页查看日志与偏好（只读）。", 460f, 214f, 18f, p.textDim)
        lanKv(c, 268f, "服务状态", if (LanServer.running) "运行中 · 端口 ${LanServer.PORT}" else "已停止")
        lanKv(c, 318f, "访问地址", "$base/")
        lanKv(c, 368f, "传输目录", LanServer.root(context).absolutePath)
        if (err != null) lanKv(c, 418f, "最近错误", err)
        buttonRow(
            c,
            btnY,
            listOf(
                "启动服务" to {
                    toast(if (LanServer.start(context)) "局域网服务已启动" else "启动失败：${LanServer.error() ?: "端口被占用"}")
                    invalidate()
                },
                "停止服务" to {
                    LanServer.stop()
                    invalidate()
                },
                "刷新" to { invalidate() },
            ),
        )

        val dbgSec = svcBottom + 36f
        section(c, "调试入口", dbgSec)
        // 路径相对访问地址，避免整段 URL 挤在标签旁
        group(c, dbgSec + 20f, dbgSec + 250f)
        Ui.text(c, "在访问地址后接下列路径即可（只读）。", 460f, dbgSec + 52f, 17f, p.textFaint)
        lanKv(c, dbgSec + 96f, "调试首页", "/debug")
        lanKv(c, dbgSec + 140f, "偏好 JSON", "/debug/prefs.json")
        lanKv(c, dbgSec + 184f, "最近日志", "/debug/logs.txt")
        lanKv(c, dbgSec + 228f, "运行状态", "/debug/status.txt")

        val sigSec = dbgSec + 290f
        section(c, "实车信号", sigSec)
        group(c, sigSec + 20f, sigSec + 90f)
        lanKv(c, sigSec + 54f, "360 信号", Camera360Link.liveStatus())

        val filesTop = sigSec + 130f
        section(c, "目录内容", filesTop)
        val files = LanServer.root(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            group(c, filesTop + 20f, filesTop + 100f)
            Ui.text(c, "目录为空：启动服务后，在电脑浏览器打开访问地址即可上传。", 460f, filesTop + 58f, 19f, p.textDim)
            return
        }
        val shown = files.take(10)
        group(c, filesTop + 20f, filesTop + 40f + shown.size * 36f + if (files.size > 10) 30f else 12f)
        shown.forEachIndexed { i, f ->
            val y = filesTop + 52f + i * 36f
            Ui.text(c, Ui.fitText(f.name, 19f, 1100f), 460f, y, 19f, p.text)
            Ui.text(c, Diagnostics.humanBytes(f.length()), 1856f, y, 19f, p.textDim, align = Ui.Align.RIGHT)
        }
        if (files.size > 10) {
            Ui.text(c, "仅显示最近 10 个，共 ${files.size} 个", 460f, filesTop + 52f + 10 * 36f + 10f, 18f, p.textFaint)
        }
    }

    // ---------------------------------------------------------------- 云端应用 / 在线更新

    private val cloudAppColors = intArrayOf(
        0xFF0A84FF.toInt(), 0xFF30D158.toInt(), 0xFFFF9F0C.toInt(), 0xFF5E5CE6.toInt(),
        0xFFFF375F.toInt(), 0xFF64D2FF.toInt(), 0xFFBF5AF2.toInt(), 0xFFFFD60A.toInt(),
    )

    private fun appTint(key: String): Int = cloudAppColors[(key.hashCode() and 0x7FFFFFFF) % cloudAppColors.size]

    private fun installedVersionCode(pkg: String): Int = runCatching {
        val info = context.packageManager.getPackageInfo(pkg, 0)
        if (Build.VERSION.SDK_INT >= 28) info.longVersionCode.toInt() else {
            @Suppress("DEPRECATION")
            info.versionCode
        }
    }.getOrDefault(-1)

    private fun apkStoreScrollMax(): Float {
        val n = CloudCenter.apps?.size ?: 0
        return (272f + n * 124f - 1032f).coerceAtLeast(0f)
    }

    private fun drawApkStore(c: Canvas) {
        val p = Skin.pal
        CloudCenter.bind(this, cloudListener)
        CloudCenter.ensureApps()
        section(c, "云端应用货架", 166f)
        group(c, 186f, 252f)
        Ui.text(c, "已上架 ${CloudCenter.apps?.size ?: 0} 款应用", 460f, 208f, 20f, p.text, bold = true)
        val hint = when {
            CloudCenter.lastMessage.isNotEmpty() -> CloudCenter.lastMessage
            CloudCenter.appsError.isNotEmpty() -> "刷新失败：${CloudCenter.appsError}${if (CloudCenter.apps != null) "（显示上次缓存）" else ""}"
            else -> "下载完成自动校验大小与 SHA-256，校验通过后静默安装（需 system 包）"
        }
        val hintColor = if (CloudCenter.lastMessageIsError || CloudCenter.appsError.isNotEmpty()) p.danger else p.textFaint
        Ui.text(c, Ui.fitText(hint, 16f, 1180f), 460f, 234f, 16f, hintColor)
        val refresh = Ui.rect(1688f, 196f, 1856f, 242f)
        Ui.pill(c, refresh, p.accentSoft, null)
        Ui.text(c, if (CloudCenter.appsLoading) "刷新中…" else "刷新", refresh.centerX(), refresh.centerY(), 18f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        if (!CloudCenter.appsLoading) hit(refresh) { CloudCenter.refreshApps() }

        val apps = CloudCenter.apps
        if (apps == null) {
            group(c, 272f, 384f)
            Ui.text(c, if (CloudCenter.appsLoading) "正在获取云端应用…" else "云端应用尚未加载", 460f, 308f, 22f, p.textDim)
            if (!CloudCenter.appsLoading && CloudCenter.appsError.isNotEmpty()) {
                Ui.text(c, "原因：${Ui.fitText(CloudCenter.appsError, 18f, 1200f)}", 460f, 346f, 18f, p.danger)
            }
            return
        }
        if (apps.isEmpty()) {
            group(c, 272f, 380f)
            Ui.text(c, "云端暂无上架应用，可在管理端上架后点击刷新。", 460f, 324f, 21f, p.textDim)
            return
        }
        val busy = CloudCenter.busyKey
        apps.forEachIndexed { i, app ->
            val top = 272f + i * 124f
            val card = Ui.rect(440f, top, 1876f, top + 112f)
            Ui.fillRound(c, card, 22f, if (p.dark) Ui.withAlpha(p.text, 0x1C) else 0xE8FFFFFF.toInt())
            Ui.strokeRound(c, card, 22f, p.stroke, 1.1f)
            val icon = Ui.rect(card.left + 20f, top + 24f, card.left + 84f, top + 88f)
            Ui.fillRound(c, icon, 18f, appTint(app.packageName))
            Ui.text(c, app.name.take(1), icon.centerX(), icon.centerY(), 30f, 0xFFFFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
            val textX = card.left + 102f
            val btn = Ui.rect(card.right - 140f, top + 32f, card.right - 20f, top + 80f)
            val textMax = btn.left - 16f - textX
            Ui.text(c, Ui.fitText(app.name, 23f, textMax, bold = true), textX, top + 34f, 23f, p.text, bold = true)
            val meta = buildString {
                if (app.versionName.isNotBlank()) append("v${app.versionName} · ")
                append(CloudApi.formatBytes(app.sizeBytes))
                if (app.category.isNotBlank()) append(" · ").append(app.category)
            }
            Ui.text(c, Ui.fitText(meta, 17f, textMax), textX, top + 62f, 17f, p.textDim)
            val busyThis = busy == "app:${app.id}"
            val desc = when {
                busyThis && CloudCenter.phase.isNotEmpty() ->
                    "${CloudCenter.phase} ${CloudCenter.progress}%${if (CloudCenter.detail.isNotEmpty()) " · ${CloudCenter.detail}" else ""}"
                app.description.isNotBlank() -> app.description
                else -> "包名 ${app.packageName}"
            }
            Ui.text(c, Ui.fitText(desc, 16f, card.right - 36f - textX), textX, top + 86f, 16f, if (busyThis) p.accentLight else p.textFaint)
            val installedVc = installedVersionCode(app.packageName)
            val installed = installedVc >= 0
            val needUpdate = installed && app.versionCode > installedVc
            val canInstall = busy.isEmpty() && (!installed || needUpdate)
            val label = when {
                busyThis -> "${CloudCenter.progress}%"
                busy.isNotEmpty() -> "稍候"
                needUpdate -> "更新"
                installed -> "已安装"
                else -> "安装"
            }
            Ui.pill(c, btn, if (canInstall) p.accent else Ui.withAlpha(p.text, if (p.dark) 0x24 else 0x16), if (canInstall) null else p.stroke)
            Ui.text(c, label, btn.centerX(), btn.centerY(), 19f, if (canInstall) p.accentInk else p.textDim, bold = true, align = Ui.Align.CENTER)
            if (busyThis) {
                val track = Ui.rect(textX, top + 99f, card.right - 20f, top + 104f)
                Ui.fillRound(c, track, 2.5f, Ui.withAlpha(p.text, 0x22))
                val w = track.width() * (CloudCenter.progress.coerceIn(0, 100) / 100f)
                if (w > 0f) Ui.fillRound(c, Ui.rect(track.left, track.top, track.left + w, track.bottom), 2.5f, p.accent)
            }
            if (canInstall) hit(btn) { CloudCenter.installApp(context, app) }
        }
    }

    private fun drawUpdate(c: Canvas) {
        val p = Skin.pal
        CloudCenter.bind(this, cloudListener)
        CloudCenter.ensureUpdate(versionCode.toInt())
        section(c, "当前版本", 166f)
        group(c, 186f, 316f)
        Ui.text(c, "viniLauncher v$versionName ($versionCode)", 460f, 228f, 30f, p.text, bold = true)
        val upd = CloudCenter.update
        val stateText = when {
            CloudCenter.updateLoading -> "正在检查更新…"
            CloudCenter.updateError.isNotEmpty() -> "检查失败：${CloudCenter.updateError}"
            CloudCenter.busyKey == "update" ->
                "${CloudCenter.phase} ${CloudCenter.progress}%${if (CloudCenter.detail.isNotEmpty()) " · ${CloudCenter.detail}" else ""}"
            CloudCenter.updateMessage.isNotEmpty() -> CloudCenter.updateMessage
            upd?.hasUpdate == true -> "发现新版本 v${upd.versionName}"
            upd != null -> "已是最新版本"
            else -> "点击右侧按钮检查是否有新版本"
        }
        val stateColor = when {
            CloudCenter.updateError.isNotEmpty() || CloudCenter.updateMessageIsError -> p.danger
            CloudCenter.busyKey == "update" || upd?.hasUpdate == true -> p.accentLight
            else -> p.textDim
        }
        Ui.text(c, Ui.fitText(stateText, 19f, 1180f), 460f, 274f, 19f, stateColor)
        val checkBtn = Ui.rect(1688f, 218f, 1856f, 264f)
        Ui.pill(c, checkBtn, p.accentSoft, null)
        Ui.text(c, if (CloudCenter.updateLoading) "检查中…" else "检查更新", checkBtn.centerX(), checkBtn.centerY(), 19f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        val canCheck = !CloudCenter.updateLoading && CloudCenter.busyKey.isEmpty()
        if (canCheck) hit(checkBtn) { CloudCenter.refreshUpdate(versionCode.toInt()) }

        if (CloudCenter.updateLoading && upd == null) {
            group(c, 340f, 420f)
            Ui.text(c, "正在检查更新…", 460f, 380f, 20f, p.textDim)
            return
        }
        if (CloudCenter.updateError.isNotEmpty() && upd == null) {
            group(c, 340f, 444f)
            Ui.text(c, "无法获取版本信息", 460f, 372f, 22f, p.text, bold = true)
            Ui.text(c, "原因：${Ui.fitText(CloudCenter.updateError, 18f, 1300f)}", 460f, 406f, 18f, p.danger)
            return
        }
        if (upd == null) return
        if (!upd.hasUpdate) {
            group(c, 340f, 440f)
            Ui.circle(c, 502f, 390f, 22f, p.accentSoft)
            Icons.draw(c, Icons.Kind.CHECK, 502f, 390f, 24f, p.accentLight)
            Ui.text(c, "已是最新版本", 542f, 376f, 24f, p.text, bold = true)
            Ui.text(c, "当前已安装 v$versionName ($versionCode)，与云端发布版本一致。", 542f, 410f, 18f, p.textDim)
            return
        }
        section(c, "发现新版本", 338f)
        val lines = wrapText(upd.changelog.ifBlank { upd.title.ifBlank { "常规维护更新" } }, 19f, 1376f).take(9)
        val top = 356f
        val linesStart = top + 158f
        val bottom = linesStart + lines.size * 30f + 92f
        group(c, top, bottom)
        Ui.text(c, "v${upd.versionName} (${upd.versionCode})", 460f, top + 42f, 30f, p.text, bold = true)
        if (upd.forceUpdate) {
            val badge = Ui.rect(1740f, top + 24f, 1856f, top + 60f)
            Ui.pill(c, badge, Ui.withAlpha(p.danger, 0x24), null)
            Ui.text(c, "强制更新", badge.centerX(), badge.centerY(), 17f, p.danger, bold = true, align = Ui.Align.CENTER)
        }
        if (upd.title.isNotBlank()) {
            Ui.text(c, Ui.fitText(upd.title, 20f, 1360f), 460f, top + 80f, 20f, p.textDim)
        }
        val meta = buildString {
            append("大小 ").append(CloudApi.formatBytes(upd.sizeBytes))
            if (upd.publishedAt.isNotBlank()) append(" · 发布于 ").append(upd.publishedAt)
        }
        Ui.text(c, meta, 460f, top + 112f, 17f, p.textFaint)
        lines.forEachIndexed { idx, ln ->
            Ui.text(c, ln, 460f, linesStart + idx * 30f, 19f, p.text)
        }
        if (CloudCenter.busyKey == "update") {
            val track = Ui.rect(460f, bottom - 68f, 1856f, bottom - 60f)
            Ui.fillRound(c, track, 4f, Ui.withAlpha(p.text, 0x24))
            val w = track.width() * (CloudCenter.progress.coerceIn(0, 100) / 100f)
            if (w > 0f) Ui.fillRound(c, Ui.rect(track.left, track.top, track.left + w, track.bottom), 4f, p.accent)
            val text = if (CloudCenter.detail.isNotEmpty()) {
                "${CloudCenter.phase} ${CloudCenter.progress}% · ${CloudCenter.detail}"
            } else {
                "${CloudCenter.phase} ${CloudCenter.progress}%"
            }
            Ui.text(c, Ui.fitText(text, 18f, 1380f), 460f, bottom - 40f, 18f, p.accentLight)
        } else {
            val can = CloudCenter.busyKey.isEmpty()
            val btn = Ui.rect(1636f, bottom - 78f, 1856f, bottom - 28f)
            Ui.pill(c, btn, if (can) (if (upd.forceUpdate) p.danger else p.accent) else Ui.withAlpha(p.text, 0x24), null)
            val ink = if (can) (if (upd.forceUpdate) 0xFFFFFFFF.toInt() else p.accentInk) else p.textDim
            Ui.text(c, if (upd.forceUpdate) "立即强制更新" else "立即更新", btn.centerX(), btn.centerY(), 20f, ink, bold = true, align = Ui.Align.CENTER)
            if (can) hit(btn) { CloudCenter.installUpdate(context, upd) }
            Ui.text(c, Ui.fitText("下载后自动校验 SHA-256 并静默安装，安装完成桌面自动重启", 17f, 1140f), 460f, btn.centerY(), 17f, p.textFaint)
        }
        if (bottom + 34f < rightPanel.bottom) {
            Ui.text(c, "下载后会自动校验大小与 SHA-256，校验失败会删除残包并提示重试", 460f, bottom + 34f, 16f, p.textFaint)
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

    // ---------------------------------------------------------------- 车辆信息

    private fun drawVehicleInfo(c: Canvas) {
        val p = Skin.pal
        section(c, "车控通道", 166f)
        group(c, 186f, 406f)
        valueRow(c, 220f, "数据来源", state.vehicleSource)
        line(c, 246f)
        valueRow(c, 268f, "车辆连接", if (state.vehicleReal) "已连接实车 · 写入生效" else "未连接车辆 · 数据未接入")
        line(c, 294f)
        valueRow(c, 316f, "最近错误", VehicleBridge.lastError ?: "—")
        button(c, 460f, 342f, "重新探测", 160f) {
            VehicleBridge.start(context)
            onReprobe()
            invalidate()
        }

        section(c, "行驶数据", 432f)
        val v = state.vehicle
        val real = state.vehicleReal
        group(c, 452f, 628f)
        valueRow(c, 486f, "续航", v.rangeKm?.let { "$it km" } ?: "—")
        line(c, 510f)
        valueRow(c, 530f, "燃料", v.fuelPct?.let { "$it%" } ?: "—")
        line(c, 554f)
        valueRow(c, 574f, "总里程", v.odoKm?.let { "$it km" } ?: "—")
        line(c, 598f)
        val tireWarn = if (real && v.tireWarnings.any { it != 0 }) " · 胎压异常" else ""
        valueRow(c, 616f, "四轮胎压", if (real) v.tiresKpa.joinToString(" / ") { "$it" } + " kPa$tireWarn" else "—")

        val cl = state.climate
        section(c, "空调", 652f)
        group(c, 672f, 766f)
        valueRow(
            c,
            704f,
            "当前状态",
            if (!real) "—" else (if (cl.power) "运行中" else "已关闭") +
                String.format(Locale.US, " · 主驾 %.1f℃ · 副驾 %.1f℃ · 风量 %d 档", cl.driverTemp, cl.passengerTemp, cl.fan),
        )
        line(c, 730f)
        valueRow(c, 744f, "最近写入", state.lastVehicleWrite.ifEmpty { "还没有操作" })

        section(c, "其它", 794f)
        group(c, 814f, 900f)
        valueRow(c, 842f, "驾驶模式", state.driveModeLabel)
        valueRow(c, 878f, "360 环影", if (VehicleBridge.is360On) "开启" else "关闭")

        Ui.text(
            c,
            "续航 / 燃料 / 总里程来自 AdaptAPI SensorManager，胎压来自 TPMS 通道；未连接实车时显示「—」，不拿模拟值充数。",
            460f,
            932f,
            18f,
            p.textFaint,
        )
    }

    // ---------------------------------------------------------------- 系统诊断

    /** 后台探测系统能力，避免打开诊断页时主线程同步扫权限卡住。 */
    private fun ensureCapsLoaded() {
        if (caps != null || capsLoading) return
        capsLoading = true
        Thread({
            val report = SystemOps.capabilityReport(context.applicationContext)
            post {
                caps = report
                capsLoading = false
                if (selectedKey == "diagnostics") invalidate()
            }
        }, "sys-caps").apply { isDaemon = true }.start()
    }

    private fun drawDiagnostics(c: Canvas) {
        val p = Skin.pal
        val info = profile
        section(c, "设备与平台", 166f)
        group(c, 186f, 488f)
        valueRow(c, 220f, "系统", "Android ${PlatformRules.androidName(info.sdkInt)}（API ${info.sdkInt}） · ${info.abi.ifEmpty { "—" }}")
        line(c, 246f)
        valueRow(c, 266f, "屏幕", "${info.screenWidth}×${info.screenHeight} · ${info.densityDpi}dpi · 缩放 ${String.format(Locale.US, "%.3f", info.designScale)}")
        line(c, 292f)
        valueRow(c, 312f, "平台", "${info.platform.label}（${if (info.overridden) "手动指定" else "自动识别"}）")
        line(c, 336f)
        valueRow(c, 358f, "签名", "平台签名 ${if (info.platformSigned) "是" else "否"} · 系统 UID ${if (info.systemUid) "是（1000）" else "否"}")
        line(c, 380f)
        valueRow(c, 404f, "车控通道", VehicleBridge.source)
        button(c, 460f, 424f, "重新探测", 160f) {
            caps = null
            capsLoading = false
            ensureCapsLoaded()
            onReprobe()
            invalidate()
        }
        button(c, 650f, 424f, "导出模拟配置", 220f) {
            val data = org.json.JSONObject()
                .put("schema", 1).put("platform", "E03").put("sdk", info.sdkInt).put("abi", info.abi)
                .put("width", info.screenWidth).put("height", info.screenHeight).put("dpi", info.densityDpi)
                .put("systemUid", info.systemUid).put("platformSigned", info.platformSigned)
                .put("defaultHome", info.defaultLauncher).put("autoStart", prefs.bootAutostart)
                .put("bootStage", com.e03.launcher.BootHome.lastStage)
                .put("persistentDock", prefs.persistentDock).put("mediaTakeover", prefs.mediaKeyTakeover)
                .put("mediaKey", com.e03.launcher.core.key.OemKeyReceiver.lastRawMediaKey)
                .put("driveMode", VehicleBridge.rawMode).put("fuelPct", state.vehicle.fuelPct)
                .put("reportedTank", VehicleBridge.reportedTankLiters)
                .put("tank", prefs.effectiveTank(VehicleBridge.tankLiters))
            android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute {
                val result = Diagnostics.exportProfile(context.applicationContext, data.toString(2))
                post { toast(result) }
            }
        }
        section(c, "系统能力", 520f)
        group(c, 540f, 804f)
        ensureCapsLoaded()
        val list = caps
        if (list == null || capsLoading) {
            Ui.text(c, if (capsLoading) "正在检测系统能力…" else "点击下方重新探测", 460f, 620f, 20f, p.textDim)
        } else list.forEachIndexed { i, (capability, ok) ->
            val left = 460f + (i % 2) * 700f
            val y = 576f + (i / 2) * 40f
            Ui.text(c, capability.label, left, y, 19f, p.text)
            val pill = Ui.rect(left + 520f, y - 16f, left + 660f, y + 16f)
            Ui.fillRound(c, pill, 16f, if (ok) p.accentSoft else Ui.withAlpha(p.text, if (p.dark) 0x1F else 0x14))
            Ui.text(
                c,
                if (ok) "可用" else "不可用",
                pill.centerX(),
                pill.centerY(),
                17f,
                if (ok) p.accentLight else p.textDim,
                bold = ok,
                align = Ui.Align.CENTER,
            )
        }
        Ui.text(c, "「不可用」表示当前包没有对应权限；system 包（平台签名 + uid 1000）才会全部可用。", 460f, 838f, 18f, p.textFaint)
    }

    // ---------------------------------------------------------------- 重启车机

    private fun drawRestart(c: Canvas) {
        val p = Skin.pal
        section(c, "重启 / 关机", 166f)
        val expanded = powerArmed != 0 || powerSteps.isNotEmpty()
        group(c, 186f, if (expanded) 448f else 404f)
        Ui.text(c, "将关闭所有应用并重新启动或关闭系统，约需 40 秒。行驶中请勿操作。", 460f, 222f, 19f, p.textDim)
        Ui.text(c, "按顺序自动尝试 PowerManager（非空 reason）→ svc power → reboot → su；结果见下方记录。", 460f, 256f, 18f, p.textFaint)
        line(c, 282f)
        valueRow(
            c,
            310f,
            "重启 / 关机能力",
            if (SystemOps.isAvailable(context, SystemOps.Capability.REBOOT)) "可用（REBOOT 已授权）" else "不可用（需 system 包）",
        )
        if (powerBusy) {
            Ui.text(c, "正在下发指令，请稍候…", 460f, 366f, 20f, p.warn)
        } else {
            when (powerArmed) {
                1 -> {
                    button(c, 460f, 342f, "确认重启车机", 260f) { startPowerAction(shutdown = false) }
                    button(c, 736f, 342f, "取消", 140f) {
                        powerArmed = 0
                        invalidate()
                    }
                    Ui.text(c, "再点一次「确认重启车机」才会真正重启。", 460f, 414f, 19f, p.warn)
                }
                2 -> {
                    button(c, 460f, 342f, "确认关闭车机", 260f) { startPowerAction(shutdown = true) }
                    button(c, 736f, 342f, "取消", 140f) {
                        powerArmed = 0
                        invalidate()
                    }
                    Ui.text(c, "再点一次「确认关闭车机」才会真正关机。", 460f, 414f, 19f, p.warn)
                }
                else -> {
                    button(c, 460f, 342f, "立即重启", 220f) {
                        powerArmed = 1
                        powerSteps.clear()
                        invalidate()
                    }
                    button(c, 700f, 342f, "立即关机", 220f) {
                        powerArmed = 2
                        powerSteps.clear()
                        invalidate()
                    }
                }
            }
        }
        if (powerSteps.isNotEmpty()) {
            section(c, "尝试记录", 490f)
            val show = powerSteps.takeLast(7)
            val top = 506f
            group(c, top, top + show.size * 32f + 18f)
            show.forEachIndexed { i, step ->
                Ui.text(c, Ui.fitText(step, 19f, 1360f), 480f, top + 26f + i * 32f, 19f, p.textDim)
            }
        }
    }

    private fun startPowerAction(shutdown: Boolean) {
        powerArmed = 0
        powerBusy = true
        powerSteps.clear()
        powerSteps.add(if (shutdown) "开始关机…" else "开始重启…")
        invalidate()
        toast(if (shutdown) "正在下发关机指令…" else "正在下发重启指令…")
        val app = context.applicationContext
        Thread({
            val onStep: (String) -> Unit = { step ->
                post {
                    if (powerSteps.size < 24) powerSteps.add(step)
                    invalidate()
                }
            }
            val ok = runCatching {
                if (shutdown) SystemOps.shutdown(app, onStep) else SystemOps.reboot(app, onStep)
            }.getOrDefault(false)
            post {
                powerBusy = false
                if (!ok) {
                    powerSteps.add("未生效：设备未重启，请查看诊断日志")
                    toast(if (shutdown) "关机失败：所有方式均未生效" else "重启失败：所有方式均未生效")
                }
                invalidate()
            }
        }, "e03-power").apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- 诊断日志

    private fun drawLogs(c: Canvas) {
        val p = Skin.pal
        val levels = listOf(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO, LogLevel.DEBUG)
        section(c, "日志级别", 166f)
        group(c, 186f, 424f)
        chipRow(c, 220f, "落盘级别", listOf("仅错误", "错误+警告", "错误+警告+信息", "全部（含调试）"), levels.indexOf(Logx.level())) { idx ->
            Logx.setLevel(levels[idx])
            invalidate()
        }
        line(c, 252f)
        valueRow(c, 276f, "当前占用", Diagnostics.humanBytes(Logx.totalBytes()))
        line(c, 302f)
        valueRow(c, 324f, "导出目录", "Download/E03Launcher/")
        buttonRow(c, 348f, listOf(
            "导出诊断包" to { LogTools.export(context) { msg -> LogTools.toast(context, msg) } },
            "导出并分享" to { LogTools.exportAndShare(context) { msg -> if (msg.isNotEmpty()) LogTools.toast(context, msg) } },
            "清空日志" to {
                LogTools.clear(context) { msg ->
                    LogTools.toast(context, msg)
                    invalidate()
                }
            },
        ))
        section(c, "最近日志", 454f)
        group(c, 474f, 1016f)
        // 最近日志：18px、行高 30、每条最多两行；从最新往旧按可用高度填充，避免 16 条小字挤在一起
        val logLeft = 476f
        val logMaxW = 1876f - 36f - logLeft
        val logLineH = 30f
        val logGap = 10f
        val logAreaH = 482f
        val entries = LogTools.preview(40).split('\n').filter { it.isNotBlank() }
            .map { wrapLogLines(it, 18f, logMaxW, 2) }
        val rows = ArrayList<List<String>>()
        var used = 0f
        for (i in entries.indices.reversed()) {
            val h = entries[i].size * logLineH + if (rows.isEmpty()) 0f else logGap
            if (used + h > logAreaH) break
            rows.add(entries[i])
            used += h
        }
        rows.reverse()
        val logColor = Ui.withAlpha(p.text, if (p.dark) 0xCC else 0xAA)
        var ly = 504f + logLineH / 2f
        for (row in rows) {
            for (line in row) {
                Ui.text(c, line, logLeft, ly, 18f, logColor)
                ly += logLineH
            }
            ly += logGap
        }
    }

    /** 日志预览按宽度折行（优先在空格处断开英文），最多 [maxLines] 行，末行超长省略。 */
    private fun wrapLogLines(text: String, size: Float, maxWidth: Float, maxLines: Int): List<String> {
        if (Ui.textWidth(text, size) <= maxWidth || maxLines <= 1) return listOf(Ui.fitText(text, size, maxWidth))
        val out = ArrayList<String>(maxLines)
        var start = 0
        while (start < text.length && out.size < maxLines) {
            if (out.size == maxLines - 1) {
                out.add(Ui.fitText(text.substring(start), size, maxWidth))
                break
            }
            var end = start + 1
            while (end <= text.length && Ui.textWidth(text.substring(start, end), size) <= maxWidth) end++
            val cut = (end - 1).coerceAtLeast(start + 1).coerceAtMost(text.length)
            var breakAt = cut
            if (cut < text.length) {
                val space = text.lastIndexOf(' ', cut)
                if (space > start + (cut - start) / 2) breakAt = space
            }
            out.add(text.substring(start, breakAt).trimEnd())
            start = breakAt
            while (start < text.length && text[start] == ' ') start++
        }
        return out.ifEmpty { listOf(Ui.fitText(text, size, maxWidth)) }
    }

    // ---------------------------------------------------------------- 自动热点

    private fun drawHotspot(c: Canvas) {
        val p = Skin.pal
        section(c, "自动热点", 166f)
        group(c, 186f, 256f)
        switchRow(c, 218f, "开机 / 进桌面自动开启热点", prefs.hotspotAuto) {
            prefs.hotspotAuto = it
            invalidate()
        }
        section(c, "当前状态", 286f)
        group(c, 306f, 410f)
        val state = HotspotController.getApState(context)
        val ssid = HotspotController.readSsid(context)
        valueRow(c, 338f, "热点状态", HotspotController.stateLabel(state) + if (ssid.isNullOrEmpty()) "" else " · $ssid")
        line(c, 364f)
        valueRow(c, 386f, "最近自动执行", prefs.stringValue(HotspotController.KEY_AUTO_LAST_RESULT, "").ifEmpty { "尚未执行" })
        section(c, "手动控制", 440f)
        group(c, 460f, 536f)
        chipRow(c, 494f, "立即操作", listOf("开启热点", "关闭热点"), -1) { idx ->
            HotspotController.setEnabledAsync(context, idx == 0, "设置页手动操作") { res ->
                toast(res.message)
                invalidate()
            }
        }
        Ui.text(c, "需要 system 包与 TETHER_PRIVILEGED / NETWORK_SETTINGS 权限；普通包只能查看状态。", 460f, 574f, 18f, p.textFaint)
        Ui.text(c, "自动热点带 10 分钟冷却：手动关闭后不会立刻被自动拉起。", 460f, 606f, 18f, p.textFaint)
    }

    // ---------------------------------------------------------------- ADB 调试

    private fun drawAdb(c: Canvas) {
        val p = Skin.pal
        // 每次绘制回读系统，禁止缓存造成「开关关了、开发者选项还开着」的自欺欺人
        val state = AdbBridge.AdbRuntime.state(context).also { adbState = it }
        val support = AdbBridge.AdbRuntime.support(context).also { adbSupport = it }
        val command = AdbDiagnostics.connectCommand(state.localIp)
        section(c, "联调连接", 166f)
        group(c, 186f, 268f)
        Ui.text(
            c,
            command.ifEmpty { "adb connect <车机IP>:${AdbDebug.WIRELESS_PORT}" },
            482f, 222f, 26f,
            if (command.isEmpty()) p.textDim else p.accentLight,
            bold = true,
        )
        val copyRect = Ui.rect(1694f, 204f, 1840f, 242f)
        Ui.pill(c, copyRect, p.accentSoft, p.stroke)
        Ui.text(c, "复制", copyRect.centerX(), copyRect.centerY(), 18f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(copyRect) { copyAdbCommand() }
        val ready = state.portOpen
        Ui.text(
            c,
            if (ready) "● 5555 已监听" else "○ 5555 未监听",
            482f, 252f, 18f,
            if (ready) p.accentLight else p.textFaint,
        )

        // 精简状态：只留判定开关真假所需的行
        section(c, "状态", 300f)
        group(c, 318f, 470f)
        valueRow(c, 350f, "身份", "uid ${state.uid}" + if (state.platformSigned) " · 平台签名" else " · 非平台")
        valueRow(c, 386f, "USB 调试", AdbDiagnostics.settingLabel(state.adbSetting))
        valueRow(c, 422f, "无线 5555", if (state.portOpen) "监听中" else "未监听")
        valueRow(c, 458f, "前置检查", support.reason)

        val usbOn = state.adbSetting == "1"
        // 只认真实监听，避免 port 属性残留 5555 却未监听时开关显示「开」（假状态）
        val wirelessOn = state.portOpen
        section(c, "开关", 502f)
        group(c, 520f, 656f)
        switchRow(c, 556f, "USB 调试", usbOn) { on ->
            if (on == usbOn) return@switchRow
            if (on) runAdbAction("开启 USB 调试") { it.enableUsbSession() }
            else runAdbAction("关闭 USB 调试") { it.disableUsbSession() }
        }
        line(c, 590f)
        switchRow(c, 624f, "无线 ADB（5555）", wirelessOn) { on ->
            if (on == wirelessOn) return@switchRow
            if (on) runAdbAction("开启无线 ADB") { it.enableWirelessSession() }
            else runAdbAction("关闭无线 ADB") { it.disableWirelessSession() }
        }

        section(c, "开机自动", 688f)
        group(c, 706f, 830f)
        switchRow(c, 742f, "开机开 USB 调试", prefs.adbAuto) { on ->
            prefs.adbAuto = on
            if (on) runAdbAction("开机自动 · USB") { it.enableUsbSession() }
            invalidate()
        }
        line(c, 776f)
        switchRow(c, 808f, "开机开无线 ADB", prefs.adbWirelessAuto) { on ->
            prefs.adbWirelessAuto = on
            if (on) runAdbAction("开机自动 · 无线") { it.enableWirelessSession() }
            invalidate()
        }

        section(c, "操作", 862f)
        group(c, 880f, 968f)
        buttonRow(c, 904f, listOf(
            "恢复全部设置" to { runAdbAction("恢复全部设置") { it.restoreAll() } },
            "刷新" to { refreshAdbState() },
            "开发者选项" to {
                Thread({
                    val ok = AdbBridge.AdbRuntime.openDevSettings(context.applicationContext)
                    post {
                        adbLast = if (ok) "已打开开发者选项" else "打不开开发者选项页"
                        toast(adbLast)
                        invalidate()
                    }
                }, "adb-dev-settings").apply { isDaemon = true }.start()
            },
        ))
        // 只保留一条操作结果
        if (adbLast.isNotEmpty()) {
            Ui.text(c, Ui.fitText(adbLast, 20f, 1400f), 460f, 1000f, 20f, p.accentLight, bold = true)
        } else if (!support.ok) {
            Ui.text(c, Ui.fitText(support.reason, 18f, 1400f), 460f, 1000f, 18f, p.warn)
        }
    }

    private fun copyAdbCommand() {
        val state = adbState ?: AdbBridge.AdbRuntime.state(context).also { adbState = it }
        val cmd = AdbDiagnostics.connectCommand(state.localIp)
        if (cmd.isEmpty()) {
            toast("未获取到车机局域网 IP，请先连接 Wi-Fi 或开启热点")
            return
        }
        val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val ok = runCatching {
            manager?.setPrimaryClip(ClipData.newPlainText("adb connect", cmd))
            true
        }.getOrDefault(false)
        Logx.i(LogTags.SYS, "ADB 调试：复制连接命令", "cmd" to cmd, "ok" to ok)
        toast(if (ok) "已复制：$cmd" else "复制失败")
    }

    private fun refreshAdbState() {
        val app = context.applicationContext
        Thread({
            val nextState = runCatching { AdbBridge.AdbRuntime.state(app) }.getOrNull()
            val nextSupport = runCatching { AdbBridge.AdbRuntime.support(app) }.getOrNull()
            post {
                if (nextState != null) adbState = nextState
                if (nextSupport != null) adbSupport = nextSupport
                adbLast = "状态已刷新"
                invalidate()
            }
        }, "adb-refresh").apply { isDaemon = true }.start()
    }

    private fun runAdbAction(action: String, block: (AdbController) -> AdbOutcome) {
        val supportNow = adbSupport ?: AdbBridge.AdbRuntime.support(context).also { adbSupport = it }
        if (!supportNow.ok) {
            adbLast = "$action 被拒绝 — ${supportNow.reason}"
            toast(adbLast)
            invalidate()
            return
        }
        toast("$action…")
        Thread({
            val outcome = runCatching { block(AdbBridge.AdbRuntime.controller(context.applicationContext)) }
                .getOrElse { AdbOutcome(false, "$action 失败", AdbDiagnostics.describe(it)) }
            AdbBridge.AdbRuntime.logOutcome(action, outcome)
            val nextState = runCatching { AdbBridge.AdbRuntime.state(context.applicationContext) }.getOrNull()
            val nextSupport = runCatching { AdbBridge.AdbRuntime.support(context.applicationContext) }.getOrNull()
            post {
                adbState = nextState
                adbSupport = nextSupport
                // 结果只留标题；失败时带一句 detail，避免长文糊屏
                adbLast = if (outcome.ok || outcome.detail.isEmpty()) {
                    outcome.title
                } else {
                    "${outcome.title}（${outcome.detail.take(80)}）"
                }
                toast(outcome.title)
                invalidate()
            }
        }, "adb-action").apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- 控件 helper

    /** iOS 分组内嵌卡片：圆角 26 的半透明底 + 1px 描边（标题在各卡片上方）。 */
    private fun group(c: Canvas, top: Float, bottom: Float) {
        val p = Skin.pal
        val r = Ui.rect(440f, top, 1876f, bottom)
        if (Skin.glass) {
            Ui.fillGradientRound(c, r, 26f, if (p.dark) 0x24FFFFFF else 0xDCFFFFFF.toInt(),
                if (p.dark) 0x10FFFFFF else 0x8CFFFFFF.toInt())
        } else {
            Ui.fillRound(c, r, 26f, if (p.dark) Ui.withAlpha(p.text, 0x1C) else 0xE8FFFFFF.toInt())
        }
        Ui.strokeRound(c, r, 26f, p.stroke, 1.1f)
    }

    /** iOS 拨动开关（66×34，白色圆形滑块）。 */
    private fun iosSwitch(c: Canvas, cy: Float, value: Boolean, right: Float = 1856f) {
        val p = Skin.pal
        val track = Ui.rect(right - 66f, cy - 17f, right, cy + 17f)
        Ui.fillRound(c, track, 17f, if (value) p.accent else Ui.withAlpha(p.text, if (p.dark) 0x2B else 0x24))
        if (!value) Ui.strokeRound(c, track, 17f, p.stroke, 1f)
        val cx = if (value) right - 18f else right - 48f
        Ui.circle(c, cx, cy + 1f, 14.5f, 0x22000000)
        Ui.circle(c, cx, cy, 14f, 0xFFFFFFFF.toInt())
    }

    private fun optionChips(
        c: Canvas,
        x0: Float,
        y: Float,
        labels: List<String>,
        selected: Int,
        fontSize: Float = 19f,
        list: MutableList<Hit> = hits,
        onPick: (Int) -> Unit,
    ) {
        val p = Skin.pal
        var x = x0
        val gap = 10f
        labels.forEachIndexed { i, label ->
            val w = Ui.textWidth(label, fontSize, bold = true) + 30f
            val rect = Ui.rect(x, y - 20f, x + w, y + 20f)
            val sel = i == selected
            Ui.pill(c, rect, if (sel) p.accent else p.surfaceSoft, if (sel) null else p.stroke)
            Ui.text(c, label, rect.centerX(), rect.centerY(), fontSize, if (sel) p.accentInk else p.text, bold = sel, align = Ui.Align.CENTER)
            list.add(Hit(rect) {
                onPick(i)
                invalidate()
            })
            x += w + gap
        }
    }

    private fun sliderRow(
        c: Canvas,
        y: Float,
        label: String,
        value: Int,
        min: Int,
        max: Int,
        unit: String,
        onChange: (Int) -> Unit,
    ) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 22f, p.text)
        val track = Ui.rect(1180f, y - 4f, 1730f, y + 4f)
        Ui.fillRound(c, track, 4f, Ui.withAlpha(p.text, if (p.dark) 0x24 else 0x1A))
        val frac = if (max > min) ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f) else 0f
        if (frac > 0f) Ui.fillRound(c, Ui.rect(track.left, track.top, track.left + track.width() * frac, track.bottom), 4f, p.accent)
        Ui.circle(c, track.left + track.width() * frac, y + 1f, 14f, 0x22000000)
        Ui.circle(c, track.left + track.width() * frac, y, 13f, 0xFFFFFFFF.toInt())
        Ui.text(c, "$value$unit", 1850f, y, 21f, p.accentLight, bold = true, align = Ui.Align.RIGHT)
        sliders.add(SliderHit(track, min, max) { v -> onChange(v) })
    }

    private fun applySlider(s: SliderHit, x: Float) {
        val f = ((x - s.rect.left) / s.rect.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val v = (s.min + f * (s.max - s.min)).roundToInt().coerceIn(s.min, s.max)
        s.onChange(v)
        invalidate()
    }

    private fun section(c: Canvas, text: String, y: Float) {
        Ui.text(c, text, 460f, y, 18f, Skin.pal.textDim, bold = true)
    }

    private fun line(c: Canvas, y: Float) {
        Ui.line(c, 478f, y, 1856f, y, Ui.withAlpha(Skin.pal.text, if (Skin.pal.dark) 0x18 else 0x14), 1f)
    }

    private fun hit(rect: RectF, wallpaperId: String? = null, action: () -> Unit) {
        val r = if (!scrollHitFilter && hitOffsetY == 0f) rect else RectF(rect).apply { offset(0f, hitOffsetY) }
        if (scrollHitFilter) {
            if (!r.intersect(rightPanel.left, 150f, rightPanel.right, rightPanel.bottom)) return
        }
        hits.add(Hit(r, wallpaperId, action))
    }

    private fun switchRow(c: Canvas, y: Float, label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 23f, p.text)
        iosSwitch(c, y, value)
        hit(Ui.rect(460f, y - 24f, 1860f, y + 24f)) { onChange(!value) }
    }

    /** iOS Settings 行：标题 + 副文案 + 右侧「开/关」+ 开关（状态一眼可读）。 */
    private fun switchRowDetailed(
        c: Canvas,
        y: Float,
        title: String,
        subtitle: String,
        value: Boolean,
        onChange: (Boolean) -> Unit,
    ) {
        val p = Skin.pal
        Ui.text(c, title, 460f, y - 10f, 23f, p.text, bold = true)
        Ui.text(c, subtitle, 460f, y + 18f, 16f, p.textDim)
        val state = if (value) "开" else "关"
        Ui.text(c, state, 1768f, y, 20f, if (value) p.accentLight else p.textFaint, bold = true, align = Ui.Align.RIGHT)
        iosSwitch(c, y, value)
        hit(Ui.rect(460f, y - 36f, 1860f, y + 36f)) { onChange(!value) }
    }

    private fun valueRow(c: Canvas, y: Float, label: String, value: String, clickable: Boolean = false, onClick: (() -> Unit)? = null) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 22f, p.text)
        if (clickable) {
            val rect = Ui.rect(1490f, y - 20f, 1856f, y + 20f)
            Ui.fillRound(c, rect, 13f, p.accentSoft)
            val shown = Ui.fitText(value, 20f, 300f, bold = true)
            Ui.text(c, shown, rect.right - 34f, y, 20f, p.accentLight, bold = true, align = Ui.Align.RIGHT)
            Ui.strokePath(c, p.accentLight, 2.2f) { path ->
                path.moveTo(rect.right - 25f, y - 5f)
                path.lineTo(rect.right - 20f, y)
                path.lineTo(rect.right - 25f, y + 5f)
            }
            if (onClick != null) hit(rect, action = onClick)
        } else {
            Ui.text(c, Ui.fitText(value, 20f, 760f), 1856f, y, 20f, p.textDim, align = Ui.Align.RIGHT)
        }
    }

    private fun button(c: Canvas, x: Float, y: Float, label: String, width: Float, onClick: () -> Unit) {
        val p = Skin.pal
        val rect = Ui.rect(x, y, x + width, y + 48f)
        Ui.fillRound(c, rect, 14f, p.accentSoft)
        Ui.text(c, label, rect.centerX(), rect.centerY(), 21f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(rect, action = onClick)
    }

    /** 一行并排按钮（从左往右按文字宽度排）。 */
    private fun buttonRow(c: Canvas, y: Float, actions: List<Pair<String, () -> Unit>>) {
        var x = 460f
        for ((label, action) in actions) {
            val width = Ui.textWidth(label, 21f, bold = true) + 40f
            button(c, x, y, label, width, action)
            x += width + 12f
        }
    }

    /** 一行「标签 + 右侧状态 + 右侧若干操作按钮」。 */
    private fun actionRow(
        c: Canvas,
        y: Float,
        label: String,
        status: String,
        actions: List<Pair<String, () -> Unit>>,
    ) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 22f, p.text)
        var x = 1856f
        for ((text, action) in actions.asReversed()) {
            val width = Ui.textWidth(text, 18f, bold = true) + 28f
            val rect = Ui.rect(x - width, y - 19f, x, y + 19f)
            Ui.fillRound(c, rect, 12f, p.accentSoft)
            Ui.text(c, text, rect.centerX(), rect.centerY(), 18f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            hit(rect, action = action)
            x -= width + 10f
        }
        Ui.text(c, Ui.fitText(status, 19f, x - 640f), x - 10f, y, 19f, p.textDim, align = Ui.Align.RIGHT)
    }

    /** 标签 + 右侧「− 数值 ＋」，步进与空调页一致（温度 0.5°C、风量 1 档）。 */
    private fun stepperRow(c: Canvas, y: Float, label: String, value: String, step: Float, onDelta: (Float) -> Unit) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 22f, p.text)
        val plus = Ui.rect(1796f, y - 20f, 1856f, y + 20f)
        val minus = Ui.rect(1588f, y - 20f, 1648f, y + 20f)
        val mid = Ui.rect(1648f, y - 20f, 1796f, y + 20f)
        Ui.fillRound(c, minus, 12f, Ui.withAlpha(p.text, if (p.dark) 0x22 else 0x14))
        Ui.fillRound(c, plus, 12f, Ui.withAlpha(p.text, if (p.dark) 0x22 else 0x14))
        Ui.text(c, "−", minus.centerX(), minus.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, "＋", plus.centerX(), plus.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, value, mid.centerX(), mid.centerY(), 20f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(minus) { onDelta(-step) }
        hit(plus) { onDelta(step) }
    }

    private fun chipRow(
        c: Canvas,
        y: Float,
        label: String,
        labels: List<String>,
        selectedIndex: Int,
        onSelect: (Int) -> Unit,
    ) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 22f, p.text)
        val gap = 10f
        val widths = labels.map { Ui.textWidth(it, 18f, bold = true) + 26f }
        var x = 1856f - widths.sum() - gap * (labels.size - 1).coerceAtLeast(0)
        for (i in labels.indices) {
            val rect = Ui.rect(x, y - 19f, x + widths[i], y + 19f)
            val selected = i == selectedIndex
            Ui.fillRound(
                c, rect, 19f,
                if (selected) p.accent else Ui.withAlpha(p.text, if (p.dark) 0x22 else 0x14),
            )
            Ui.text(c, labels[i], rect.centerX(), rect.centerY(), 18f, if (selected) p.accentInk else p.text, bold = selected, align = Ui.Align.CENTER)
            hit(rect) { onSelect(i) }
            x += widths[i] + gap
        }
    }

    /** 预设风景缩略图：9 张 16:9 圆角实景图一排（不显示文字），选中用强调色描边环 + 右上角勾选徽标（iOS 壁纸库风格）。 */
    private fun presetThumbnails(c: Canvas, top: Float, night: Boolean, selectedIndex: Int, onSelect: (Int) -> Unit) {
        val p = Skin.pal
        val gap = 10f
        val count = Wallpapers.COUNT
        val cardW = ((1856f - 460f - gap * (count - 1)) / count).toInt().toFloat()
        val cardH = (cardW * 9f / 16f).toInt().toFloat()
        var x = 460f
        for (i in 0 until count) {
            val rect = Ui.rect(x, top, x + cardW, top + cardH)
            val id = "preset_$i"
            val selected = if (editingWallpapers) id in wallSelection else i == selectedIndex
            c.save()
            previewClip.rewind()
            previewClip.addRoundRect(rect, 14f, 14f, Path.Direction.CW)
            c.clipPath(previewClip)
            c.translate(rect.left, rect.top)
            WallpaperRenderer.draw(c, Wallpapers.SPECS[i], cardW, cardH, night, resources)
            c.restore()
            if (selected) {
                val ring = Ui.rect(rect.left + 1.5f, rect.top + 1.5f, rect.right - 1.5f, rect.bottom - 1.5f)
                Ui.strokeRound(c, ring, 12.5f, p.accent, 3f)
                val bx = rect.right - 16f
                val by = rect.top + 16f
                Ui.circle(c, bx, by, 13f, p.accent)
                Icons.draw(c, Icons.Kind.CHECK, bx, by, 14f, p.accentInk)
            } else {
                Ui.strokeRound(c, rect, 14f, Ui.withAlpha(p.text, if (p.dark) 0x33 else 0x26), 1.2f)
            }
            if (!prefs.defaultWallpaperSet && "preset_$i" in wallEntries) {
                val label = wallScopes[wallEntries.getValue("preset_$i")].orEmpty()
                Ui.pill(c, Ui.rect(x + 6f, rect.bottom - 34f, x + 66f, rect.bottom - 4f), 0xA6000000.toInt())
                Ui.text(c, label, x + 36f, rect.bottom - 19f, 16f, 0xFFFFFFFF.toInt(), align = Ui.Align.CENTER)
            }
            hit(rect, id) { onSelect(i) }
            x += cardW + gap
        }
    }

    private fun toast(message: String) {
        dockToast(context, message)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(refreshKeys)
        removeCallbacks(holdWallpaper)
        wallDialog?.dismiss()
        accentDialog?.dismiss()
        super.onDetachedFromWindow()
        removeCallbacks(permRuntimeFallback)
        CloudCenter.unbind(this)
    }

    override fun computeScroll() {
        if (navScroller.computeScrollOffset()) {
            navScroll = navScroller.currY.toFloat().coerceIn(0f, navMaxScroll)
            invalidate()
        }
        if (rightScroller.computeScrollOffset()) {
            rightScroll = rightScroller.currY.toFloat().coerceIn(0f, rightMaxScroll)
            invalidate()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                wallHeld = false
                if (selectedKey == "wallpaper" && !editingWallpapers &&
                    hits.lastOrNull { it.rect.contains(downX, downY) }?.wallpaperId != null) {
                    postDelayed(holdWallpaper, android.view.ViewConfiguration.getLongPressTimeout().toLong())
                }
                activeSlider = null
                if (!pickerOpen && !taskEditorOpen && leftPanel.contains(event.x, event.y) && navMaxScroll > 0f) {
                    navScroller.abortAnimation()
                    navTouchActive = true
                    navDragging = false
                    navDownY = event.y
                    navLastY = event.y
                    navLastT = event.eventTime
                    navVelocity = 0f
                    return true
                }
                if (!pickerOpen && !taskEditorOpen && rightMaxScroll > 0f && rightPanel.contains(event.x, event.y) && event.y > 150f) {
                    rightScroller.abortAnimation()
                    rightTouchActive = true
                    rightDragging = false
                    rightDownY = event.y
                    rightLastY = event.y
                    rightLastT = event.eventTime
                    rightVelocity = 0f
                    return true
                }
                if (!pickerOpen && !taskEditorOpen) {
                    val s = sliders.firstOrNull {
                        abs(event.y - it.rect.centerY()) <= 24f &&
                            event.x >= it.rect.left - 28f && event.x <= it.rect.right + 28f
                    }
                    if (s != null) {
                        activeSlider = s
                        applySlider(s, event.x)
                        return true
                    }
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(event.x - downX) > 10f || abs(event.y - downY) > 10f) removeCallbacks(holdWallpaper)
                if (navTouchActive) {
                    val dy = event.y - navLastY
                    val dt = (event.eventTime - navLastT).coerceAtLeast(1L)
                    if (!navDragging && abs(event.y - navDownY) > 10f) {
                        navDragging = true
                        navScroller.abortAnimation()
                    }
                    if (navDragging) {
                        navScroll = (navScroll - dy).coerceIn(0f, navMaxScroll)
                        val inst = -dy * 1000f / dt
                        navVelocity = (navVelocity * 0.4f + inst * 0.6f).coerceIn(-4000f, 4000f)
                        navLastY = event.y
                        navLastT = event.eventTime
                        invalidate()
                    }
                    return true
                }
                if (rightTouchActive) {
                    val dy = event.y - rightLastY
                    val dt = (event.eventTime - rightLastT).coerceAtLeast(1L)
                    if (!rightDragging && abs(event.y - rightDownY) > 10f) {
                        rightDragging = true
                        rightScroller.abortAnimation()
                    }
                    if (rightDragging) {
                        rightScroll = (rightScroll - dy).coerceIn(0f, rightMaxScroll)
                        val inst = -dy * 1000f / dt
                        rightVelocity = (rightVelocity * 0.4f + inst * 0.6f).coerceIn(-4000f, 4000f)
                        rightLastY = event.y
                        rightLastT = event.eventTime
                        invalidate()
                    }
                    return true
                }
                activeSlider?.let { applySlider(it, event.x) }
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(holdWallpaper)
                if (wallHeld) return true
                if (navTouchActive) {
                    navTouchActive = false
                    if (navDragging) {
                        navDragging = false
                        if (abs(navVelocity) > 300f) {
                            navScroller.fling(0, navScroll.roundToInt(), 0, navVelocity.roundToInt(), 0, 0, 0, navMaxScroll.roundToInt())
                            postOnAnimation(navFlingRunnable)
                        } else {
                            invalidate()
                        }
                        return true
                    }
                }
                if (rightTouchActive) {
                    rightTouchActive = false
                    if (rightDragging) {
                        rightDragging = false
                        if (abs(rightVelocity) > 300f) {
                            rightScroller.fling(0, rightScroll.roundToInt(), 0, rightVelocity.roundToInt(), 0, 0, 0, rightMaxScroll.roundToInt())
                            postOnAnimation(rightFlingRunnable)
                        } else {
                            invalidate()
                        }
                        return true
                    }
                }
                if (activeSlider != null) {
                    activeSlider = null
                    return true
                }
                if (abs(event.x - downX) < 26f && abs(event.y - downY) < 26f) handleTap(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(holdWallpaper)
                navTouchActive = false
                navDragging = false
                rightTouchActive = false
                rightDragging = false
                activeSlider = null
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
        if (taskEditorOpen) {
            for (hit in editorHits) {
                if (hit.rect.contains(x, y)) {
                    hit.action()
                    return
                }
            }
            taskEditorOpen = false
            invalidate()
            return
        }
        if (pickerOpen) {
            for (hit in pickerHits) {
                if (hit.rect.contains(x, y)) {
                    hit.action()
                    return
                }
            }
            pickerOpen = false
            invalidate()
            return
        }
        if (drawnOverlayContains(x, y)) return
        if (!leftPanel.contains(x, y) && !rightPanel.contains(x, y)) {
            onClose()
            return
        }
        if (leftPanel.contains(x, y)) {
            for ((rect, key) in navHits) {
                if (rect.contains(x, y)) {
                    selectedKey = key
                    pickerOpen = false
                    taskEditorOpen = false
                    powerArmed = 0
                    envConfirm = 0
                    rightScroll = 0f
                    rightScroller.abortAnimation()
                    adbState = null
                    adbSupport = null
                    if (key == "autostop") {
                        issState = null
                        issLoading = false
                    }
                    // U盘：进入页不自动扫，避免无盘时反复 IO；用户点「刷新」
                    if (key == "diagnostics") ensureCapsLoaded()
                    invalidate()
                    if (key == "apps") {
                        onOpenAppManager()
                        return
                    }
                    if (key == "autostart") {
                        onOpenAutoStart()
                        return
                    }
                    return
                }
            }
            return
        }
        for (i in hits.indices.reversed()) {
            val h = hits[i]
            if (h.rect.contains(x, y)) {
                h.action()
                return
            }
        }
    }

    private fun drawnOverlayContains(x: Float, y: Float): Boolean =
        pickerOpen && Ui.rect(1330f, 120f, 1860f, 760f).contains(x, y)

    private companion object {
        const val WALL_COLS = 4
        const val WALL_GAP = 14f
        const val WALL_CARD_H = 190f
        const val WALL_GRID_TOP = 460f
        const val DAYNIGHT_THEME_OFFSET = 384f
        const val DAYNIGHT_CONTENT_END = 1134f
        const val CAMERA360_CONTENT_END = 1748f
        /** 自定义场景开关末行约 1250，留底边距 */
        const val HVAC_CONTENT_END = 1310f
    }
}

/** 让设置中心直接触发按键自测，不依赖外部回调。 */
private object KeyRuntimeBridge {
    fun simulate(context: Context, press: String) {
        com.e03.launcher.core.key.KeyRuntime.simulate(context, press)
    }
}
