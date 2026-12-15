package com.e03.launcher.ui.pages

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.RectF
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import com.e03.launcher.core.AdbBridge
import com.e03.launcher.core.AdbController
import com.e03.launcher.core.AdbDiagnostics
import com.e03.launcher.core.AdbOutcome
import com.e03.launcher.core.AdbState
import com.e03.launcher.core.AdbSupport
import com.e03.launcher.core.CardLayout
import com.e03.launcher.core.CardStyle
import com.e03.launcher.core.CustomWallpaper
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.HomeGuard
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.InstalledApps
import com.e03.launcher.core.PlatformInfo
import com.e03.launcher.core.PlatformRules
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.ScheduledTask
import com.e03.launcher.core.ScheduledTasks
import com.e03.launcher.core.Skin
import com.e03.launcher.core.SystemOps
import com.e03.launcher.core.SystemPolicy
import com.e03.launcher.core.SystemSettingsCatalog
import com.e03.launcher.core.TaskScheduler
import com.e03.launcher.core.VideoSpec
import com.e03.launcher.core.VideoWallpaper
import com.e03.launcher.core.WallpaperCarousel
import com.e03.launcher.core.Wallpapers
import com.e03.launcher.core.key.HomeKeyRuntime
import com.e03.launcher.core.key.RecentsSuppressor
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.log.Diagnostics
import com.e03.launcher.core.log.LogLevel
import com.e03.launcher.core.log.LogTools
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.media.InstrumentBridge
import com.e03.launcher.core.media.MediaBridge
import com.e03.launcher.core.media.MediaSources
import com.e03.launcher.core.net.LanServer
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import com.e03.launcher.ui.withOverlayOpacity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** 双栏 Canvas 设置中心：左分组导航、右内容页；未接入入口显示占位页。 */
class SettingsCenter(
    context: Context,
    private val prefs: Prefs,
    private val state: DeskState,
    initialProfile: PlatformInfo,
    private val versionName: String,
    private val versionCode: Long,
    private val onNightChange: (Boolean) -> Unit,
    private val onOverrideChange: (Int) -> Unit,
    private val onSourceChanged: (String) -> Unit,
    private val onSessionBridgeChanged: (Boolean) -> Unit,
    private val onUiPrefsChanged: () -> Unit,
    private val onWallpaperChanged: () -> Unit,
    private val onPickImage: (Boolean) -> Unit,
    private val onPickVideo: (Boolean) -> Unit,
    private val onReprobe: () -> Unit,
    private val onClose: () -> Unit,
    private val onCardLayoutChanged: () -> Unit = {},
    private val onCardStyleChanged: () -> Unit = {},
    private val onOpenQuickEdit: () -> Unit = {},
    initialKey: String = "boot",
) : View(context) {
    var profile: PlatformInfo = initialProfile
        set(value) { field = value; invalidate() }

    private data class NavItem(val key: String, val label: String, val group: String)
    private data class Hit(val rect: RectF, val action: () -> Unit)
    private data class SliderHit(val rect: RectF, val min: Int, val max: Int, val onChange: (Int) -> Unit)

    private val leftPanel = Ui.rect(24f, 64f, 396f, 1056f)
    private val rightPanel = Ui.rect(420f, 64f, 1896f, 1056f)
    private val closeRect = Ui.rect(1816f, 86f, 1868f, 138f)
    private val hits = ArrayList<Hit>()
    private val pickerHits = ArrayList<Hit>()
    private val editorHits = ArrayList<Hit>()
    private val sliders = ArrayList<SliderHit>()
    private val cardStore = CardLayout.PrefsStore(prefs)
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
    private var restartArmed = false
    private val cardColors = listOf(
        "跟随主题" to 0,
        "墨蓝" to 0xFF16202E.toInt(),
        "暮紫" to 0xFF2A2038.toInt(),
        "暖棕" to 0xFF332820.toInt(),
        "石墨" to 0xFF1E2228.toInt(),
        "奶白" to 0xFFF4F1EA.toInt(),
    )
    private val ambientColors = listOf(
        "青" to 0xFF16C2B2.toInt(),
        "白" to 0xFFEAF0F5.toInt(),
        "红" to 0xFFFF4D4F.toInt(),
        "橙" to 0xFFFF9F1C.toInt(),
        "绿" to 0xFF34D399.toInt(),
        "蓝" to 0xFF3B82F6.toInt(),
    )
    private var adbLast = ""
    private var adbState: AdbState? = null
    private var adbSupport: AdbSupport? = null
    private var caps: List<Pair<SystemOps.Capability, Boolean>>? = null
    private var selectedKey = initialKey
    private var downX = 0f
    private var downY = 0f

    private val navGroups = listOf(
        "智能功能" to listOf(
            NavItem("boot", "启动与开机", "智能功能"),
            NavItem("keys", "按键增强", "智能功能"),
            NavItem("cluster", "方控仪表", "智能功能"),
            NavItem("tasks", "自动任务", "智能功能"),
            NavItem("media", "媒体源", "智能功能"),
        ),
        "布局与显示" to listOf(
            NavItem("daynight", "日夜模式", "布局与显示"),
            NavItem("wallpaper", "壁纸", "布局与显示"),
            NavItem("cards", "桌面卡片", "布局与显示"),
            NavItem("lyrics", "歌词", "布局与显示"),
            NavItem("dualpip", "双画中画", "布局与显示"),
            NavItem("dock", "Dock 与导航栏", "布局与显示"),
            NavItem("overlays", "弹窗与浮层", "布局与显示"),
        ),
        "网络与升级" to listOf(
            NavItem("lan", "局域网传输", "网络与升级"),
            NavItem("apkstore", "云端应用", "网络与升级"),
            NavItem("update", "在线更新", "网络与升级"),
        ),
        "车控" to listOf(
            NavItem("ambient", "氛围灯", "车控"),
            NavItem("p360", "360 环影", "车控"),
            NavItem("autostop", "启停控制", "车控"),
            NavItem("carinfo", "车辆信息", "车控"),
            NavItem("hotspot", "自动热点", "车控"),
            NavItem("adb", "ADB 调试", "车控"),
        ),
        "系统" to listOf(
            NavItem("oemsettings", "原厂设置", "系统"),
            NavItem("native", "默认设置", "系统"),
            NavItem("diagnostics", "系统诊断", "系统"),
            NavItem("restart", "重启车机", "系统"),
            NavItem("logs", "诊断日志", "系统"),
            NavItem("about", "关于", "系统"),
        ),
    )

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
        canvas.drawRect(0f, 64f, 1920f, 1080f, bgPaint(p.scrim))
        Ui.card(canvas, leftPanel, 28f, strong = true)
        Ui.card(canvas, rightPanel, 28f, strong = true)

        drawNav(canvas)
        drawPage(canvas)
        drawClose(canvas)
        if (pickerOpen) drawSourcePicker(canvas)
        if (taskEditorOpen) drawTaskEditor(canvas)
    }

    private fun bgPaint(color: Int) = android.graphics.Paint().apply {
        this.color = color
        style = android.graphics.Paint.Style.FILL
    }

    private fun drawNav(c: Canvas) {
        val p = Skin.pal
        var y = 100f
        for ((group, items) in navGroups) {
            Ui.text(c, group, 56f, y, 19f, p.accentLight, bold = true)
            y += 26f
            for (item in items) {
                val selected = item.key == selectedKey
                val row = Ui.rect(38f, y - 15f, 382f, y + 15f)
                if (selected) Ui.fillRound(c, row, 20f, p.accentSoft)
                Ui.text(c, item.label, 62f, y, 20f, if (selected) p.accentLight else p.text, bold = selected)
                navHits.add(row to item.key)
                y += 28f
            }
            y += 6f
        }
    }

    private fun drawClose(c: Canvas) {
        val p = Skin.pal
        Ui.pill(c, closeRect, p.surfaceSoft, p.stroke)
        Ui.text(c, "×", closeRect.centerX(), closeRect.centerY() - 2f, 28f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(closeRect) { onClose() }
    }

    private fun drawPage(c: Canvas) {
        val item = navGroups.flatMap { it.second }.firstOrNull { it.key == selectedKey }
        val title = item?.label ?: "设置"
        Ui.text(c, title, 460f, 116f, 44f, Skin.pal.text, bold = true)
        when (selectedKey) {
            "boot" -> drawBoot(c)
            "keys" -> drawKeys(c)
            "cluster" -> drawCluster(c)
            "tasks" -> drawTasks(c)
            "media" -> drawMedia(c)
            "lyrics" -> drawLyrics(c)
            "p360" -> drawCamera360(c)
            "dock" -> drawSystemBars(c)
            "native" -> drawNative(c)
            "about" -> drawAbout(c)
            "daynight" -> drawDayNight(c)
            "wallpaper" -> drawWallpaper(c)
            "cards" -> drawCards(c)
            "overlays" -> drawOverlays(c)
            "ambient" -> drawAmbient(c)
            "autostop" -> drawAutostop(c)
            "oemsettings" -> drawOemSettings(c)
            "carinfo" -> drawVehicleInfo(c)
            "lan" -> drawLan(c)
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

    // ---------------------------------------------------------------- 启动与开机

    private fun drawBoot(c: Canvas) {
        val p = Skin.pal
        section(c, "开机自启", 170f)
        switchRow(c, 218f, "桌面开机启动", prefs.bootAutostart) {
            prefs.bootAutostart = it
            invalidate()
        }
        line(c, 260f)
        switchRow(c, 314f, "自动切换驾驶模式", prefs.startSwitchEnabled) {
            prefs.startSwitchEnabled = it
            invalidate()
        }
        chipRow(c, 384f, "目标驾驶模式", Prefs.DRIVE_MODE_LABELS.asList(), Prefs.DRIVE_MODES.indexOf(prefs.startSwitchMode)) { idx ->
            prefs.startSwitchMode = Prefs.DRIVE_MODES[idx]
            invalidate()
        }
        Ui.text(c, "关闭「桌面开机启动」后，开机停在系统桌面，需要手动打开 E03桌面。", 460f, 462f, 20f, p.textDim)
        Ui.text(c, "说明：真实车机不一定向普通应用派发 BOOT_COMPLETED，开机自启需实车验证。", 460f, 496f, 19f, p.textFaint)
    }

    // ---------------------------------------------------------------- 按键增强

    private fun drawKeys(c: Canvas) {
        section(c, "语音助手 / * 键", 168f)
        switchRow(c, 212f, "启用按键增强", prefs.keysEnhanced) {
            prefs.keysEnhanced = it
            invalidate()
        }
        if (!prefs.keysEnhanced) return
        keySlot(c, 280f, "单击", prefs.voiceClickAction, { prefs.voiceClickAction = it }, prefs.voiceClickMode, { prefs.voiceClickMode = it })
        keySlot(c, 370f, "双击", prefs.voiceDoubleAction, { prefs.voiceDoubleAction = it }, prefs.voiceDoubleMode, { prefs.voiceDoubleMode = it })
        keySlot(c, 460f, "长按", prefs.voiceLongAction, { prefs.voiceLongAction = it }, prefs.voiceLongMode, { prefs.voiceLongMode = it })

        section(c, "按键通路（车机广播）", 566f)
        val lastKey = prefs.lastKeyDiag.ifEmpty { "还没收到（在车上按一下语音键）" }
        valueRow(c, 602f, "最近按键", lastKey)
        chipRow(c, 646f, "自测", listOf("单击", "长按"), -1) { idx ->
            KeyRuntimeBridge.simulate(context, if (idx == 0) "CLICK" else "LONG")
            invalidate()
        }

        section(c, "Home 键", 706f)
        switchRow(c, 748f, "双击 Home 打开最近任务", prefs.homeDoubleRecents) {
            prefs.homeDoubleRecents = it
            HomeKeyRuntime.reset()
            if (!it) RecentsSuppressor.release(context, prefs) else RecentsSuppressor.sync(context, prefs)
            invalidate()
        }
        valueRow(c, 798f, "Home 键接管", HomeKeyRuntime.interceptorStatus)
        valueRow(c, 838f, "原车最近任务", RecentsSuppressor.status(context, prefs))
        valueRow(c, 878f, "最近 Home", prefs.lastHomeDiag.ifEmpty { "还没收到（在车上按一下 Home 键）" })
        chipRow(c, 924f, "自测", listOf("单击", "双击"), -1) { idx ->
            repeat(if (idx == 0) 1 else 2) { i ->
                HomeKeyRuntime.simulate(prefs, dispatch = (idx == 0) || i == 1)
            }
            invalidate()
        }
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
    }

    // ---------------------------------------------------------------- 方控仪表

    private fun drawCluster(c: Canvas) {
        val p = Skin.pal
        switchRow(c, 218f, "桥接开关", prefs.sessionBridgeEnabled) {
            prefs.sessionBridgeEnabled = it
            onSessionBridgeChanged(it)
            invalidate()
        }
        valueRow(c, 290f, "桥接状态", InstrumentBridge.status)
        Ui.text(c, "关闭后 E03桌面 不再接收方控按键，全部交还车机原厂逻辑。", 460f, 360f, 20f, p.textDim)
        Ui.text(c, "原车 MediaCenter 桥需要平台签名、权限与实车 SDK；模拟器显示不可用。", 460f, 396f, 19f, p.textFaint)
    }

    // ---------------------------------------------------------------- 媒体源

    private fun drawMedia(c: Canvas) {
        val p = Skin.pal
        val current = MediaSources.byId(prefs.defaultMusicSource)
        valueRow(c, 184f, "默认媒体源", current.label, clickable = true) {
            pickerOpen = true
            invalidate()
        }
        switchRow(c, 250f, "启动后自动启动并播放", prefs.autoLaunchMediaApp) {
            prefs.autoLaunchMediaApp = it
            invalidate()
        }
        Ui.text(c, "通用音乐 / 蓝牙 / USB 为兜底来源，不锁定具体播放器包。", 460f, 300f, 19f, p.textFaint)
        section(c, "媒体来源（固定 9 个）", 356f)
        val left = MediaSources.LIST.take(5)
        val right = MediaSources.LIST.drop(5)
        drawSourceColumn(c, left, 460f, 408f)
        drawSourceColumn(c, right, 1160f, 408f)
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
        switchRow(c, 218f, "显示桌面歌词", prefs.sceneLyricEnabled) {
            prefs.sceneLyricEnabled = it
            onUiPrefsChanged()
            invalidate()
        }
        switchRow(c, 278f, "播放器无歌词时联网查询", prefs.onlineLyricEnabled) {
            prefs.onlineLyricEnabled = it
            invalidate()
        }
        chipRow(c, 354f, "歌词字号（${prefs.sceneLyricScalePct}%）", listOf("缩小", "默认", "放大"), -1) { idx ->
            prefs.sceneLyricScalePct = when (idx) {
                0 -> prefs.sceneLyricScalePct - 10
                1 -> 100
                else -> prefs.sceneLyricScalePct + 10
            }
            onUiPrefsChanged()
            invalidate()
        }
        Ui.text(c, "歌词优先使用播放器自带内容；联网兜底会按歌名/歌手查询公开歌词接口。", 460f, 420f, 19f, p.textFaint)
    }

    // ---------------------------------------------------------------- 360 环影

    private fun drawCamera360(c: Canvas) {
        val p = Skin.pal
        switchRow(c, 210f, "启用 360 环影增强", prefs.camera360Enabled) {
            prefs.camera360Enabled = it
            Camera360Link.refresh()
            invalidate()
        }
        chipRow(c, 274f, "视角延迟", listOf("100ms", "300ms", "800ms"), Prefs.CAMERA360_DELAYS.indexOf(prefs.camera360DelayMs)) { idx ->
            prefs.camera360DelayMs = Prefs.CAMERA360_DELAYS[idx]
            Camera360Link.refresh()
            invalidate()
        }
        viewCycleRow(c, 326f, "按键视角", prefs.camera360KeyView) { prefs.camera360KeyView = it; Camera360Link.refresh(); invalidate() }
        viewCycleRow(c, 372f, "倒车视角", prefs.camera360ReverseView) { prefs.camera360ReverseView = it; Camera360Link.refresh(); invalidate() }
        viewCycleRow(c, 418f, "R→D 视角", prefs.camera360RdView) { prefs.camera360RdView = it; Camera360Link.refresh(); invalidate() }
        viewCycleRow(c, 464f, "D 挡视角", prefs.camera360DView) { prefs.camera360DView = it; Camera360Link.refresh(); invalidate() }
        switchRow(c, 518f, "N/P 挡关闭环影", prefs.camera360NpClose) {
            prefs.camera360NpClose = it
            Camera360Link.refresh()
            invalidate()
        }
        switchRow(c, 570f, "雷达图形触发", prefs.camera360RadarOpen) {
            prefs.camera360RadarOpen = it
            Camera360Link.refresh()
            invalidate()
        }
        section(c, "调试", 626f)
        chipRow(c, 668f, "模拟挡位", listOf("P", "R", "N", "D"), listOf("P", "R", "N", "D").indexOf(prefs.camera360SimGear)) { idx ->
            val gear = listOf("P", "R", "N", "D")[idx]
            prefs.camera360SimGear = gear
            Camera360Link.simulateGear(gear)
            invalidate()
        }
        switchRow(c, 720f, "模拟雷达触发", prefs.camera360SimRadar) {
            prefs.camera360SimRadar = it
            Camera360Link.simulateRadar(it)
            invalidate()
        }
        valueRow(c, 780f, "360 开关", if (VehicleBridge.is360On) "已打开" else "已关闭")
        Ui.text(c, "真实 360 画面由原车 AVM/PAC 窗口显示；未检测到原车车控时 Dock 仅提示，不显示模拟页。", 460f, 842f, 19f, p.textFaint)
    }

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
        switchRow(c, 218f, "隐藏原车状态栏", prefs.hideStatus) {
            prefs.hideStatus = it
            val ok = SystemPolicy.apply(context, prefs.hideStatus, prefs.hideDock)
            if (!ok) toast("当前版本无 WRITE_SECURE_SETTINGS，需 system 包")
            invalidate()
        }
        switchRow(c, 278f, "隐藏原车 Dock（全局）", prefs.hideDock) {
            prefs.hideDock = it
            val ok = SystemPolicy.apply(context, prefs.hideStatus, prefs.hideDock)
            if (!ok) toast("当前版本无 WRITE_SECURE_SETTINGS，需 system 包")
            invalidate()
        }
        val canWrite = SystemPolicy.canWrite(context)
        valueRow(c, 344f, "策略写入权限", if (canWrite) "可用" else "不可用（需 system 包/平台签名）")
        valueRow(c, 390f, "当前 policy_control", SystemPolicy.current(context))
        Ui.text(c, "隐藏原车 Dock 为全局生效，其它应用底部可能失去原车导航栏；默认关闭。", 460f, 450f, 19f, p.textFaint)
        Ui.text(c, "关闭开关后只移除本应用写入的 immersive.status / immersive.navigation 两段。", 460f, 482f, 19f, p.textFaint)
    }

    // ---------------------------------------------------------------- 默认设置 / 权限自检

    private fun drawNative(c: Canvas) {
        val p = Skin.pal
        val info = profile
        section(c, "默认桌面", 170f)
        actionRow(
            c,
            218f,
            "系统默认桌面",
            if (info.defaultLauncher) "当前是 E03桌面" else "当前不是 E03桌面",
            listOf(
                "设为默认桌面" to {
                    HomeGuard.request(context)
                    onReprobe()
                    invalidate()
                },
                "系统设置" to { openSystemSettings() },
            ),
        )
        switchRow(c, 282f, "启动时强制设为默认桌面", prefs.forceHome) { on ->
            prefs.forceHome = on
            if (on) {
                HomeGuard.enforce(context)
                onReprobe()
            }
            invalidate()
        }
        line(c, 318f)

        section(c, "权限自检", 356f)
        val notificationGranted = MediaBridge.get().notificationAccessGranted(context)
        val mediaControlGranted = checkPermission("android.permission.MEDIA_CONTENT_CONTROL")
        actionRow(
            c,
            404f,
            "媒体会话读取",
            when {
                mediaControlGranted -> "MEDIA_CONTENT_CONTROL 已授权"
                notificationGranted -> "通知使用权已授权"
                else -> "未授权（音乐可能读不到）"
            },
            listOf("通知使用权" to { MediaBridge.get().openNotificationAccess(context) }),
        )
        actionRow(
            c,
            456f,
            "最近任务控制",
            if (checkPermission("android.permission.REMOVE_TASKS")) "REMOVE_TASKS 已授权" else "未授权（需 system 包）",
            listOf("应用详情" to { openAppDetails() }),
        )
        actionRow(
            c,
            508f,
            "状态栏 / 系统设置写入",
            when {
                !SystemPolicy.canWrite(context) -> "未授权（需 system 包）"
                prefs.hideStatus -> "已授权 · 隐藏状态栏已开启"
                else -> "已授权 · 隐藏状态栏已关闭"
            },
            listOf("立即应用" to {
                val ok = SystemPolicy.apply(context, prefs.hideStatus, prefs.hideDock)
                toast(if (ok) "系统栏策略已应用" else "写入失败：需 system 包（WRITE_SECURE_SETTINGS）")
                invalidate()
            }),
        )
        actionRow(
            c,
            560f,
            "定位（天气）",
            if (checkPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION)) "已授权" else "未授权",
            listOf("去授权" to { openAppDetails() }),
        )
        val ignoringBattery = runCatching {
            (context.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)
                ?.isIgnoringBatteryOptimizations(context.packageName) == true
        }.getOrDefault(false)
        actionRow(
            c,
            612f,
            "电池优化",
            if (ignoringBattery) "已忽略（后台更稳）" else "未忽略（后台可能被清）",
            listOf("申请忽略" to { requestIgnoreBattery() }),
        )
        val storageLabel = if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            if (checkPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) "已授权" else "未授权（Android 9 需要）"
        } else {
            "Android 10+ 免存储权限"
        }
        actionRow(c, 664f, "存储", storageLabel, listOf("应用详情" to { openAppDetails() }))
        actionRow(
            c,
            716f,
            "系统身份",
            "平台签名 ${if (info.platformSigned) "是" else "否"} · 系统 UID ${if (info.systemUid) "是（1000）" else "否"}",
            emptyList(),
        )
        Ui.text(c, "权限缺失时点对应按钮申请；system 包（平台签名 + uid 1000）安装后签名级权限自动授予。", 460f, 790f, 19f, p.textFaint)
    }

    private fun checkPermission(name: String): Boolean =
        runCatching { context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED }.getOrDefault(false)

    private fun openSystemSettings() {
        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) toast("本机没有可打开的系统设置页")
    }

    private fun openAppDetails() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) toast("本机没有应用详情页")
    }

    private fun requestIgnoreBattery() {
        val intent = Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) openAppDetails()
    }

    // ---------------------------------------------------------------- 日夜 / 关于

    private fun drawDayNight(c: Canvas) {
        val p = Skin.pal
        Ui.text(c, "外观", 460f, 170f, 22f, p.textDim)
        chipRow(c, 220f, "主题", listOf("日间", "夜间"), if (prefs.nightMode) 1 else 0) { idx ->
            val dark = idx == 1
            if (dark != prefs.nightMode) onNightChange(dark)
            invalidate()
        }
        Ui.text(c, "夜间 / 日间主题会同步切换桌面、浮层与设置中心配色。", 460f, 290f, 20f, p.textDim)
    }

    private fun drawAbout(c: Canvas) {
        val p = Skin.pal
        Ui.text(c, "外观", 460f, 170f, 20f, p.textDim)
        chipRow(c, 206f, "主题", listOf("日间", "夜间"), if (prefs.nightMode) 1 else 0) { idx ->
            val dark = idx == 1
            if (dark != prefs.nightMode) onNightChange(dark)
            invalidate()
        }
        Ui.text(c, "平台", 460f, 262f, 20f, p.textDim)
        val override = prefs.platformOverride
        chipRow(c, 298f, "平台覆盖", listOf("自动", "E03", "820A"), when (override) {
            PlatformRules.OVERRIDE_E03 -> 1
            PlatformRules.OVERRIDE_E820A -> 2
            else -> 0
        }) { idx ->
            val value = when (idx) { 1 -> PlatformRules.OVERRIDE_E03; 2 -> PlatformRules.OVERRIDE_E820A; else -> PlatformRules.OVERRIDE_AUTO }
            if (value != prefs.platformOverride) onOverrideChange(value)
            invalidate()
        }
        val info = profile
        val mode = if (info.overridden) "手动指定" else "自动识别"
        Ui.text(c, "当前：${info.platform.label}（$mode） · 网关顺序 ${info.gatewayOrder}", 460f, 352f, 20f, p.textDim)
        line(c, 386f)
        val rows = listOf(
            "系统" to "Android ${PlatformRules.androidName(info.sdkInt)}（API ${info.sdkInt}） · ${info.abi.ifEmpty { "—" }}",
            "屏幕" to "${info.screenWidth}×${info.screenHeight} · ${info.densityDpi}dpi · 缩放 ${String.format(Locale.US, "%.3f", info.designScale)}",
            "平台签名" to (if (info.platformSigned) "是" else "否") + " · 系统 UID " + (if (info.systemUid) "是（1000）" else "否"),
            "版本" to "v$versionName（$versionCode） · 默认桌面 " + (if (info.defaultLauncher) "是" else "否"),
        )
        rows.forEachIndexed { i, (k, v) ->
            val y = 430f + i * 42f
            Ui.text(c, k, 460f, y, 19f, p.textDim)
            Ui.text(c, v, 580f, y, 20f, p.text)
        }
        button(c, 460f, 612f, "媒体授权", 150f) { MediaBridge.get().openNotificationAccess(context) }
        val granted = MediaBridge.get().notificationAccessGranted(context)
        Ui.text(c, if (granted) "通知使用权：已授权" else "通知使用权：未授权", 640f, 642f, 20f, p.textDim)
        Ui.text(c, "数据来源", 460f, 710f, 20f, p.textDim)
        listOf(
            "媒体：${state.mediaSource}",
            "导航：${state.navSource}",
            "天气：${state.weatherSource}",
            "车辆：${state.vehicleSource}",
        ).forEachIndexed { i, lineText ->
            Ui.text(c, lineText, 460f, 746f + i * 32f, 20f, p.textDim)
        }
    }

    // ---------------------------------------------------------------- 壁纸

    private fun drawWallpaper(c: Canvas) {
        val p = Skin.pal
        val hasDayCustom = CustomWallpaper.hasDay(context)
        val hasNightCustom = CustomWallpaper.hasNight(context)
        val hasCustom = hasDayCustom || hasNightCustom
        val hasDayVideo = VideoWallpaper.hasDay(context)
        val hasNightVideo = VideoWallpaper.hasNight(context)
        val hasVideo = hasDayVideo || hasNightVideo
        val usingVideo = prefs.videoWallpaperEnabled && hasVideo
        val usingCustom = !usingVideo && prefs.wallpaperCustom && hasCustom
        val usingDefault = !usingVideo && !usingCustom && prefs.wallpaperDefaultDayNight
        val spec = Wallpapers.spec(prefs.wallpaper)

        section(c, "当前壁纸", 170f)
        valueRow(c, 212f, "当前生效", when {
            usingVideo -> "动态视频壁纸" + when {
                hasDayVideo && hasNightVideo -> "（日夜双片）"
                hasNightVideo -> "（夜间版）"
                else -> "（日间版）"
            }
            usingCustom -> "自定义静态壁纸（" + when {
                hasDayCustom && hasNightCustom -> "日夜双图"
                hasNightCustom -> "夜间图"
                else -> "日间图"
            } + "）"
            usingDefault -> "默认日夜壁纸 · ${spec.name}"
            else -> "${spec.name} · ${spec.desc}"
        })
        switchRow(c, 258f, "默认日夜壁纸（随日夜模式自动切换）", prefs.wallpaperDefaultDayNight) { on ->
            prefs.wallpaperDefaultDayNight = on
            if (on) usePresetWallpaper(keepDefaultDayNight = true)
            onWallpaperChanged()
            invalidate()
        }

        section(c, "预设风景（9 张）", 306f)
        chipRow(
            c,
            350f,
            "点选切换",
            Wallpapers.NAMES,
            if (usingVideo || usingCustom || usingDefault) -1 else prefs.wallpaper,
        ) { idx ->
            prefs.wallpaper = idx
            usePresetWallpaper(keepDefaultDayNight = false)
            onWallpaperChanged()
            invalidate()
        }

        section(c, "自定义静态壁纸", 402f)
        if (hasCustom && !usingCustom && !usingVideo) {
            button(c, 1636f, 374f, "使用自定义壁纸", 220f) {
                prefs.wallpaperCustom = true
                prefs.wallpaperDefaultDayNight = false
                prefs.videoWallpaperEnabled = false
                prefs.videoWallpaper = false
                onWallpaperChanged()
                invalidate()
            }
        }
        actionRow(c, 446f, "日间静态图", if (hasDayCustom) "已导入" else "未导入", buildList {
            add("导入" to { onPickImage(false) })
            if (hasDayCustom) {
                add("删除" to {
                    CustomWallpaper.resetDay(context)
                    if (!CustomWallpaper.has(context)) prefs.wallpaperCustom = false
                    onWallpaperChanged()
                    invalidate()
                })
            }
        })
        actionRow(c, 492f, "夜间静态图", if (hasNightCustom) "已导入" else "未导入（夜间沿用日间）", buildList {
            add("导入" to { onPickImage(true) })
            if (hasNightCustom) {
                add("删除" to {
                    CustomWallpaper.resetNight(context)
                    if (!CustomWallpaper.has(context)) prefs.wallpaperCustom = false
                    onWallpaperChanged()
                    invalidate()
                })
            }
        })

        section(c, "动态视频壁纸", 544f)
        switchRow(c, 586f, "启用视频壁纸", usingVideo) { on ->
            if (on && !hasVideo) {
                toast("请先导入视频壁纸")
                return@switchRow
            }
            prefs.videoWallpaperEnabled = on
            prefs.videoWallpaper = on
            if (on) {
                prefs.wallpaperCustom = false
                prefs.wallpaperDefaultDayNight = false
            }
            onWallpaperChanged()
            invalidate()
        }
        actionRow(
            c,
            632f,
            "日间视频",
            if (hasDayVideo) "已导入 · ${VideoSpec.formatBytes(VideoWallpaper.sizeBytes(context))}" else "未导入",
            buildList {
                add("导入" to { onPickVideo(false) })
                if (hasDayVideo) {
                    add("删除" to {
                        VideoWallpaper.delete(context)
                        if (!VideoWallpaper.has(context)) {
                            prefs.videoWallpaperEnabled = false
                            prefs.videoWallpaper = false
                        }
                        onWallpaperChanged()
                        invalidate()
                    })
                }
            },
        )
        actionRow(
            c,
            678f,
            "夜间视频",
            if (hasNightVideo) "已导入 · ${VideoSpec.formatBytes(VideoWallpaper.nightSizeBytes(context))}" else "未导入（夜间沿用日间）",
            buildList {
                add("导入" to { onPickVideo(true) })
                if (hasNightVideo) {
                    add("删除" to {
                        VideoWallpaper.deleteNight(context)
                        if (!VideoWallpaper.has(context)) {
                            prefs.videoWallpaperEnabled = false
                            prefs.videoWallpaper = false
                        }
                        onWallpaperChanged()
                        invalidate()
                    })
                }
            },
        )

        section(c, "壁纸轮播", 730f)
        switchRow(c, 772f, "自动轮播预设壁纸", prefs.wallpaperCarousel) {
            prefs.wallpaperCarousel = it
            invalidate()
        }
        chipRow(
            c,
            818f,
            "轮播间隔",
            WallpaperCarousel.INTERVAL_SECONDS.map { if (it >= 60) "${it / 60} 分钟" else "$it 秒" },
            WallpaperCarousel.INTERVAL_SECONDS.indexOf(prefs.wallpaperCarouselIntervalSec),
        ) { idx ->
            prefs.wallpaperCarouselIntervalSec = WallpaperCarousel.INTERVAL_SECONDS[idx]
            invalidate()
        }
    }

    /** 切回预设风景壁纸：关掉自定义静态与视频壁纸（[keepDefaultDayNight] 时保留「默认日夜壁纸」标记）。 */
    private fun usePresetWallpaper(keepDefaultDayNight: Boolean) {
        prefs.wallpaperCustom = false
        prefs.videoWallpaperEnabled = false
        prefs.videoWallpaper = false
        prefs.wallpaperDefaultDayNight = keepDefaultDayNight
    }

    // ---------------------------------------------------------------- 自动任务（参考 cardesk）

    private fun drawTasks(c: Canvas) {
        val p = Skin.pal
        val tasks = ScheduledTasks.load(prefs)
        button(c, 460f, 152f, "导入示例", 170f) {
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
        button(c, 650f, 152f, "+ 新建任务", 190f) { openTaskEditor() }
        section(c, "任务列表（${tasks.size}）", 238f)
        if (tasks.isEmpty()) {
            Ui.text(c, "暂无自动任务，可点击「导入示例」或「+ 新建任务」创建规则", 460f, 290f, 22f, p.textDim)
            Ui.text(c, "支持：开机完成后 / 进入桌面后 → 打开应用 / 开启或关闭热点（可设 0–30 秒延迟）。", 460f, 334f, 19f, p.textFaint)
            return
        }
        tasks.take(9).forEachIndexed { i, task ->
            val y = 284f + i * 64f
            Ui.text(c, Ui.fitText(ScheduledTasks.actionLabel(task, appLabel(task.target)), 24f, 1080f, bold = true), 460f, y + 4f, 24f, p.text, bold = true)
            Ui.text(c, ScheduledTasks.conditionLabel(task) + if (task.enabled) "" else " · 已停用", 460f, y + 32f, 20f, p.textDim)
            val swTrack = Ui.rect(1780f, y + 2f, 1848f, y + 32f)
            Ui.pill(c, swTrack, if (task.enabled) p.accent else p.surfaceSoft, if (task.enabled) null else p.stroke)
            Ui.circle(c, if (task.enabled) 1833f else 1795f, y + 17f, 11f, if (task.enabled) p.accentInk else p.textDim)
            hit(Ui.rect(1760f, y - 8f, 1860f, y + 42f)) {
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
            val delRect = Ui.rect(1636f, y - 2f, 1736f, y + 36f)
            Ui.pill(c, delRect, p.surfaceSoft, p.stroke)
            Ui.text(c, "删除", delRect.centerX(), delRect.centerY(), 19f, p.danger, bold = true, align = Ui.Align.CENTER)
            hit(delRect) {
                val list = ScheduledTasks.load(prefs).filter { it.id != task.id }.toMutableList()
                ScheduledTasks.save(prefs, list)
                TaskScheduler.cancel(context, task.id)
                toast("已删除自动任务")
                invalidate()
            }
        }
        if (tasks.size > 9) {
            Ui.text(c, "仅显示前 9 条，共 ${tasks.size} 条", 460f, 900f, 19f, p.textFaint)
        }
        Ui.text(c, "开机任务在开机广播后按延迟触发；进桌面任务在每次桌面进程启动后按延迟触发。", 460f, 936f, 19f, p.textFaint)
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
        c.drawRect(rightPanel.left, rightPanel.top, rightPanel.right, rightPanel.bottom, android.graphics.Paint().apply { color = Skin.pal.scrim })
    }

    // ---------------------------------------------------------------- 桌面卡片（参考 cardesk）

    private fun drawCards(c: Canvas) {
        val p = Skin.pal
        section(c, "卡片风格", 170f)
        sliderRow(c, 216f, "卡片透明度", prefs.cardOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.cardOpacity = v
            onCardStyleChanged()
        }
        sliderRow(c, 264f, "卡片圆角", prefs.cardRadius, CardStyle.MIN_RADIUS, CardStyle.MAX_RADIUS, "px") { v ->
            prefs.cardRadius = v
            onCardStyleChanged()
        }
        val colorIdx = cardColors.indexOfFirst { it.second == prefs.cardColor }.takeIf { it >= 0 } ?: 0
        chipRow(c, 322f, "卡片颜色", cardColors.map { it.first }, colorIdx) { idx ->
            prefs.cardColor = cardColors[idx].second
            onCardStyleChanged()
            invalidate()
        }
        uiText13(c, "自选颜色会按日/夜主题自动派生卡片内嵌层级；透明度对卡片与内嵌块同时生效。", 366f)

        section(c, "桌面卡片（首页底部卡片行）", 420f)
        val layout = CardLayout.normalize(cardStore.load() ?: CardLayout.DEFAULT)
        val sizeLabels = CardLayout.Size.values().map { it.label }
        layout.forEachIndexed { i, slot ->
            val y = 462f + i * 58f
            Ui.text(c, "${CardLayout.title(slot.id)}卡", 460f, y, 24f, p.text, bold = true)
            val widths = sizeLabels.map { Ui.textWidth(it, 19f, bold = true) + 30f }
            val gap = 10f
            val total = widths.sum() + gap * (widths.size - 1)
            optionChips(c, 1780f - total - 140f, y, sizeLabels, slot.size.ordinal, 19f, hits) { idx ->
                val next = CardLayout.withSize(layout, slot.id, CardLayout.Size.values()[idx])
                cardStore.save(next)
                onCardLayoutChanged()
                invalidate()
            }
            val track = Ui.rect(1780f, y - 13f, 1848f, y + 17f)
            Ui.text(c, "显示", 1740f, y + 2f, 19f, p.textDim, align = Ui.Align.RIGHT)
            Ui.pill(c, track, if (slot.visible) p.accent else p.surfaceSoft, if (slot.visible) null else p.stroke)
            Ui.circle(c, if (slot.visible) 1833f else 1795f, y + 2f, 11f, if (slot.visible) p.accentInk else p.textDim)
            hit(Ui.rect(1750f, y - 22f, 1860f, y + 26f)) {
                val next = CardLayout.withVisible(layout, slot.id, !slot.visible)
                if (next == layout) {
                    toast("至少保留一张可见卡片")
                } else {
                    cardStore.save(next)
                    onCardLayoutChanged()
                }
                invalidate()
            }
        }
        val resetRect = Ui.rect(460f, 758f, 760f, 808f)
        val quickRect = Ui.rect(780f, 758f, 1060f, 808f)
        Ui.pill(c, resetRect, p.surfaceSoft, p.stroke)
        Ui.text(c, "恢复默认布局与风格", resetRect.centerX(), resetRect.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(resetRect) {
            cardStore.save(CardLayout.DEFAULT)
            prefs.cardOpacity = CardStyle.DEFAULT_OPACITY
            prefs.cardRadius = CardStyle.DEFAULT_RADIUS
            prefs.cardColor = 0
            onCardStyleChanged()
            onCardLayoutChanged()
            toast("已恢复默认卡片布局与风格")
            invalidate()
        }
        Ui.pill(c, quickRect, p.accentSoft, p.accent)
        Ui.text(c, "配置快捷应用卡…", quickRect.centerX(), quickRect.centerY(), 21f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(quickRect) { onOpenQuickEdit() }
        uiText13(c, "尺寸档位：自适应 / 小 / 中 / 大；隐藏最后一张会被拒绝。", 846f)
    }

    private fun uiText13(c: Canvas, text: String, y: Float) {
        Ui.text(c, text, 460f, y, 19f, Skin.pal.textFaint)
    }

    // ---------------------------------------------------------------- 弹窗与浮层（参考 cardesk）

    private fun drawOverlays(c: Canvas) {
        val p = Skin.pal
        section(c, "车控弹窗", 170f)
        sliderRow(c, 216f, "空调弹窗透明度", prefs.climateOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.climateOpacity = v
            onUiPrefsChanged()
        }
        section(c, "桌面浮层", 286f)
        sliderRow(c, 332f, "应用抽屉透明度", prefs.drawerOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.drawerOpacity = v
            onUiPrefsChanged()
        }
        sliderRow(c, 382f, "最近任务浮层透明度", prefs.floatOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.floatOpacity = v
            onUiPrefsChanged()
        }
        section(c, "系统弹窗", 446f)
        sliderRow(c, 492f, "设置与通用弹窗透明度", prefs.dialogOpacity, CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY, "%") { v ->
            prefs.dialogOpacity = v
            onUiPrefsChanged()
        }
        val resetRect = Ui.rect(460f, 560f, 820f, 612f)
        Ui.pill(c, resetRect, p.accentSoft, p.accent)
        Ui.text(c, "恢复全部浮层默认透明度", resetRect.centerX(), resetRect.centerY(), 21f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(resetRect) {
            prefs.climateOpacity = 100
            prefs.drawerOpacity = 100
            prefs.floatOpacity = 100
            prefs.dialogOpacity = 100
            onUiPrefsChanged()
            toast("已恢复全部浮层默认透明度")
            invalidate()
        }
        uiText13(c, "四档透明度互相独立：分别作用于空调弹窗、全部应用抽屉、最近任务与设置/通用弹窗的卡面（0–100%）。", 664f)
        uiText13(c, "透明度只影响卡面与内嵌块，1px 描边与文字保持清晰可读。", 700f)
    }

    // ---------------------------------------------------------------- 氛围灯（参考 cardesk，如实降级）

    private fun drawAmbient(c: Canvas) {
        val p = Skin.pal
        section(c, "音乐律动氛围灯", 170f)
        switchRow(c, 216f, "启用氛围灯", prefs.ambientEnabled) {
            prefs.ambientEnabled = it
            invalidate()
        }
        switchRow(c, 272f, "仅夜间模式启用", prefs.ambientNightOnly) {
            prefs.ambientNightOnly = it
            invalidate()
        }
        val active = prefs.ambientEnabled && (!prefs.ambientNightOnly || prefs.nightMode)
        valueRow(c, 332f, "当前状态", if (active) "已启用（偏好已保存）" else "未启用 / 当前模式不生效")
        Ui.text(c, "车控通道：${VehicleBridge.source} · 实车氛围灯适配层尚未接入，本页仅保存偏好并在下方预览。", 460f, 378f, 20f, p.textFaint)
        section(c, "颜色与亮度", 448f)
        chipRow(c, 494f, "颜色模式", listOf("随音乐律动", "固定色"), prefs.ambientMode) { idx ->
            prefs.ambientMode = idx
            invalidate()
        }
        if (prefs.ambientMode == 1) {
            chipRow(c, 546f, "固定颜色", ambientColors.map { it.first }, prefs.ambientFixedColor) { idx ->
                prefs.ambientFixedColor = idx
                invalidate()
            }
        }
        val brightY = if (prefs.ambientMode == 1) 606f else 560f
        sliderRow(c, brightY, "亮度", prefs.ambientBrightness, 10, 100, "%") { v ->
            prefs.ambientBrightness = v
            invalidate()
        }
        section(c, "颜色预览", 680f)
        val rect = Ui.rect(460f, 706f, 1856f, 812f)
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        val a = (prefs.ambientBrightness / 100f).coerceIn(0.1f, 1f)
        if (prefs.ambientMode == 0) {
            val colors = intArrayOf(
                0xFFFF4D4F.toInt(), 0xFFFF9F1C.toInt(), 0xFFFFE066.toInt(),
                0xFF34D399.toInt(), 0xFF16C2B2.toInt(), 0xFF3B82F6.toInt(), 0xFF9B6DFF.toInt(),
            ).map { Ui.withAlpha(it, (((it ushr 24) and 0xFF) * a).toInt().coerceIn(0, 255)) }.toIntArray()
            paint.shader = android.graphics.LinearGradient(rect.left, 0f, rect.right, 0f, colors, null, android.graphics.Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, 26f, 26f, paint)
        } else {
            val color = ambientColors[prefs.ambientFixedColor].second
            Ui.fillRound(c, rect, 26f, Ui.withAlpha(color, (((color ushr 24) and 0xFF) * a).toInt().coerceIn(0, 255)))
        }
        Ui.strokeRound(c, rect, 26f, p.stroke, 1.2f)
        Ui.text(c, "以上仅为界面预览；接入原车氛围灯 SDK 后可同步下发颜色与亮度。", 460f, 852f, 20f, p.textFaint)
    }

    // ---------------------------------------------------------------- 启停控制（参考 cardesk）

    private fun drawAutostop(c: Canvas) {
        val p = Skin.pal
        section(c, "发动机启停（ISS）", 170f)
        switchRow(c, 216f, "开机后自动关闭启停", prefs.issKeepEnabled) { on ->
            prefs.issKeepEnabled = on
            if (on) {
                writeIss(false)
            } else {
                toast("已关闭「开机后自动关闭启停」，不再改动车机启停")
            }
            invalidate()
        }
        Ui.text(c, "开启后会在桌面启动时尝试向车控写入关闭启停；关闭则不改动车机逻辑。", 460f, 264f, 20f, p.textDim)
        section(c, "车机当前状态", 330f)
        if (issState == null && !issLoading) refreshIssState()
        valueRow(c, 374f, "启停", issState ?: "读取中…")
        val offRect = Ui.rect(460f, 424f, 700f, 478f)
        val onRect = Ui.rect(724f, 424f, 964f, 478f)
        val refreshRect = Ui.rect(988f, 424f, 1168f, 478f)
        Ui.pill(c, offRect, p.accentSoft, p.accent)
        Ui.text(c, "立即关闭启停", offRect.centerX(), offRect.centerY(), 21f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(offRect) { writeIss(false) }
        Ui.pill(c, onRect, p.surfaceSoft, p.stroke)
        Ui.text(c, "立即开启启停", onRect.centerX(), onRect.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(onRect) { writeIss(true) }
        Ui.pill(c, refreshRect, p.surfaceSoft, p.stroke)
        Ui.text(c, "刷新状态", refreshRect.centerX(), refreshRect.centerY(), 21f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(refreshRect) { issState = null; refreshIssState(); invalidate() }
        Ui.text(c, "写入口径：AdaptAPI 功能号 SETTING_FUNC_ENGINE_STOP_START（0x20020100），仅 0/1 有效。", 460f, 540f, 20f, p.textFaint)
        Ui.text(c, "模拟器 / 未连接车控时如实提示不可用，不假装写入成功。", 460f, 576f, 20f, p.textFaint)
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

    // ---------------------------------------------------------------- 原厂设置

    private fun drawOemSettings(c: Canvas) {
        val p = Skin.pal
        SystemSettingsCatalog.warmAsync(context)
        val entries = SystemSettingsCatalog.entries()
        button(c, 1420f, 92f, "重新扫描", 160f) {
            SystemSettingsCatalog.invalidate()
            SystemSettingsCatalog.warmAsync(context)
            toast("正在重新扫描原厂设置入口…")
            postDelayed({ invalidate() }, 800L)
        }
        button(c, 1596f, 92f, "系统设置", 200f) { openSystemSettings() }
        section(c, "原厂设置入口", 178f)
        if (entries.isEmpty()) {
            val warmed = SystemSettingsCatalog.isWarmed()
            Ui.text(
                c,
                if (warmed) "这台车机没有解析到原厂设置入口（原厂设置包可能未安装或被禁用）" else "正在扫描原厂设置入口…",
                460f,
                222f,
                20f,
                p.textDim,
            )
            if (!warmed) postDelayed({ invalidate() }, 600L)
            return
        }
        val shown = entries.take(38)
        shown.forEachIndexed { i, entry ->
            val left = 460f + (i % 2) * 700f
            val y = 222f + (i / 2) * 42f
            Ui.text(c, Ui.fitText(entry.label, 20f, 400f), left, y, 20f, p.text)
            Ui.text(c, Ui.fitText(entry.source, 18f, 240f), left + 660f, y, 18f, p.textDim, align = Ui.Align.RIGHT)
            hit(Ui.rect(left - 12f, y - 20f, left + 672f, y + 20f)) {
                if (!SystemSettingsCatalog.open(context, entry)) toast("打不开：${entry.label}")
            }
        }
        if (entries.size > shown.size) {
            Ui.text(c, "仅显示前 ${shown.size} 项，共 ${entries.size} 项", 460f, 1024f, 20f, p.textFaint)
        }
    }

    // ---------------------------------------------------------------- 局域网传输

    private fun drawLan(c: Canvas) {
        val p = Skin.pal
        section(c, "局域网传输", 170f)
        Ui.text(c, "车机开一个 HTTP 服务：同一局域网 / 车机热点下的电脑用浏览器即可浏览、上传、下载车机文件。", 460f, 214f, 19f, p.textDim)
        val ip = LanServer.localIpv4() ?: "未连接网络"
        valueRow(c, 262f, "服务状态", if (LanServer.running) "运行中 · 端口 ${LanServer.PORT}" else "已停止")
        valueRow(c, 304f, "访问地址", "http://$ip:${LanServer.PORT}/")
        valueRow(c, 346f, "传输目录", LanServer.root(context).absolutePath)
        LanServer.error()?.let { valueRow(c, 388f, "最近错误", it) }
        buttonRow(
            c,
            430f,
            listOf(
                "启动服务" to {
                    toast(if (LanServer.start(context)) "局域网传输已启动" else "启动失败：${LanServer.error() ?: "端口被占用"}")
                    invalidate()
                },
                "停止服务" to {
                    LanServer.stop()
                    invalidate()
                },
                "刷新" to { invalidate() },
            ),
        )
        Ui.text(c, "目录在应用外部私有目录（免存储权限），adb 或电脑浏览器都能直接读写。", 460f, 510f, 19f, p.textFaint)

        section(c, "目录内容", 560f)
        val files = LanServer.root(context).listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        if (files.isEmpty()) {
            Ui.text(c, "目录为空：在电脑浏览器打开上面的地址上传文件。", 460f, 602f, 20f, p.textDim)
            return
        }
        files.take(10).forEachIndexed { i, f ->
            val y = 602f + i * 34f
            Ui.text(c, Ui.fitText(f.name, 19f, 900f), 460f, y, 19f, p.text)
            Ui.text(c, Diagnostics.humanBytes(f.length()), 1856f, y, 20f, p.textDim, align = Ui.Align.RIGHT)
        }
        if (files.size > 10) {
            Ui.text(c, "仅显示最近 10 个，共 ${files.size} 个", 460f, 602f + 10 * 34f, 20f, p.textFaint)
        }
    }

    // ---------------------------------------------------------------- 车辆信息

    private fun drawVehicleInfo(c: Canvas) {
        val p = Skin.pal
        section(c, "车控通道", 170f)
        valueRow(c, 212f, "数据来源", state.vehicleSource)
        valueRow(c, 254f, "车辆连接", if (state.vehicleReal) "已连接实车 · 写入生效" else "未连接车辆 · 数据未接入")
        valueRow(c, 296f, "最近错误", VehicleBridge.lastError ?: "—")
        button(c, 460f, 330f, "重新探测", 160f) {
            VehicleBridge.start(context)
            onReprobe()
            invalidate()
        }

        section(c, "行驶数据", 400f)
        val v = state.vehicle
        val real = state.vehicleReal
        valueRow(c, 442f, "续航", if (real) "${v.rangeKm} km" else "—")
        valueRow(c, 484f, "燃料", if (real) String.format(Locale.US, "%.1f L · %d%%", v.fuelL, v.fuelPct) else "—")
        valueRow(c, 526f, "总里程", if (real) "${v.odoKm} km" else "—")
        valueRow(c, 568f, "四轮胎压", if (real) v.tiresKpa.joinToString(" / ") { "$it" } + " kPa" else "—")

        val cl = state.climate
        section(c, "空调", 620f)
        valueRow(
            c,
            662f,
            "当前状态",
            if (!real) "—" else (if (cl.power) "运行中" else "已关闭") +
                String.format(Locale.US, " · 主驾 %.1f℃ · 副驾 %.1f℃ · 风量 %d 档", cl.driverTemp, cl.passengerTemp, cl.fan),
        )
        valueRow(c, 704f, "最近写入", state.lastVehicleWrite.ifEmpty { "还没有操作" })

        section(c, "其它", 756f)
        val modeIndex = Prefs.DRIVE_MODES.indexOf(state.driveMode).coerceAtLeast(0)
        valueRow(c, 798f, "驾驶模式", Prefs.DRIVE_MODE_LABELS.getOrElse(modeIndex) { "—" })
        valueRow(c, 840f, "360 环影", if (VehicleBridge.is360On) "开启" else "关闭")

        Ui.text(
            c,
            "续航 / 燃料 / 总里程来自 AdaptAPI SensorManager，胎压来自 TPMS 通道；未连接实车时显示「—」，不拿模拟值充数。",
            460f,
            900f,
            19f,
            p.textFaint,
        )
    }

    // ---------------------------------------------------------------- 系统诊断

    private fun drawDiagnostics(c: Canvas) {
        val p = Skin.pal
        val info = profile
        section(c, "设备与平台", 170f)
        valueRow(c, 212f, "系统", "Android ${PlatformRules.androidName(info.sdkInt)}（API ${info.sdkInt}） · ${info.abi.ifEmpty { "—" }}")
        valueRow(c, 254f, "屏幕", "${info.screenWidth}×${info.screenHeight} · ${info.densityDpi}dpi · 缩放 ${String.format(Locale.US, "%.3f", info.designScale)}")
        valueRow(c, 296f, "平台", "${info.platform.label}（${if (info.overridden) "手动指定" else "自动识别"}）")
        valueRow(c, 338f, "签名", "平台签名 ${if (info.platformSigned) "是" else "否"} · 系统 UID ${if (info.systemUid) "是（1000）" else "否"}")
        valueRow(c, 380f, "车控通道", VehicleBridge.source)
        button(c, 460f, 410f, "重新探测", 160f) {
            caps = null
            onReprobe()
        }
        section(c, "系统能力", 486f)
        val list = caps ?: SystemOps.capabilityReport(context).also { caps = it }
        list.forEachIndexed { i, (capability, ok) ->
            val left = 460f + (i % 2) * 700f
            val y = 528f + (i / 2) * 40f
            Ui.text(c, capability.label, left, y, 19f, p.text)
            val pill = Ui.rect(left + 520f, y - 16f, left + 660f, y + 16f)
            Ui.pill(c, pill, if (ok) p.accentSoft else p.surfaceSoft, if (ok) null else p.stroke)
            Ui.text(
                c,
                if (ok) "可用" else "不可用",
                pill.centerX(),
                pill.centerY(),
                18f,
                if (ok) p.accentLight else p.textDim,
                bold = ok,
                align = Ui.Align.CENTER,
            )
        }
        Ui.text(c, "「不可用」表示当前包没有对应权限；system 包（平台签名 + uid 1000）才会全部可用。", 460f, 800f, 19f, p.textFaint)
    }

    // ---------------------------------------------------------------- 重启车机

    private fun drawRestart(c: Canvas) {
        val p = Skin.pal
        section(c, "重启车机", 170f)
        Ui.text(c, "将关闭所有应用并重新启动系统，约需 40 秒。行驶中请勿操作。", 460f, 222f, 20f, p.textDim)
        Ui.text(c, "需要 REBOOT 权限（system 包）或 root；无权限时会如实提示失败。", 460f, 258f, 19f, p.textFaint)
        valueRow(
            c,
            306f,
            "重启能力",
            if (SystemOps.isAvailable(context, SystemOps.Capability.REBOOT)) "可用" else "不可用（需 system 包）",
        )
        if (!restartArmed) {
            button(c, 460f, 350f, "立即重启", 220f) {
                restartArmed = true
                invalidate()
            }
        } else {
            button(c, 460f, 350f, "确认重启车机", 260f) { reboot() }
            button(c, 740f, 350f, "取消", 140f) {
                restartArmed = false
                invalidate()
            }
            Ui.text(c, "再点一次「确认重启车机」才会真正重启。", 460f, 432f, 20f, p.warn)
        }
    }

    private fun reboot() {
        restartArmed = false
        invalidate()
        toast("正在下发重启指令…")
        Thread({
            val ok = runCatching { SystemOps.reboot(context.applicationContext) }.getOrDefault(false)
            post { toast(if (ok) "重启指令已下发" else "重启失败：没有 REBOOT 权限且 su 不可用") }
        }, "e03-reboot").apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- 诊断日志

    private fun drawLogs(c: Canvas) {
        val p = Skin.pal
        val levels = listOf(LogLevel.ERROR, LogLevel.WARN, LogLevel.INFO, LogLevel.DEBUG)
        section(c, "日志级别", 170f)
        chipRow(c, 214f, "落盘级别", listOf("仅错误", "错误+警告", "错误+警告+信息", "全部（含调试）"), levels.indexOf(Logx.level())) { idx ->
            Logx.setLevel(levels[idx])
            invalidate()
        }
        valueRow(c, 262f, "当前占用", Diagnostics.humanBytes(Logx.totalBytes()))
        valueRow(c, 304f, "导出目录", "Download/E03Launcher/")
        buttonRow(c, 336f, listOf(
            "导出诊断包" to { LogTools.export(context) { msg -> LogTools.toast(context, msg) } },
            "导出并分享" to { LogTools.exportAndShare(context) { msg -> if (msg.isNotEmpty()) LogTools.toast(context, msg) } },
            "清空日志" to {
                LogTools.clear(context) { msg ->
                    LogTools.toast(context, msg)
                    invalidate()
                }
            },
        ))
        section(c, "最近日志", 426f)
        LogTools.preview(16).split('\n').filter { it.isNotBlank() }.forEachIndexed { i, text ->
            Ui.text(c, Ui.fitText(text, 18f, 1370f), 460f, 468f + i * 30f, 18f, p.textDim)
        }
    }

    // ---------------------------------------------------------------- 自动热点

    private fun drawHotspot(c: Canvas) {
        val p = Skin.pal
        section(c, "自动热点", 170f)
        switchRow(c, 214f, "开机 / 进桌面自动开启热点", prefs.hotspotAuto) {
            prefs.hotspotAuto = it
            invalidate()
        }
        section(c, "当前状态", 268f)
        val state = HotspotController.getApState(context)
        val ssid = HotspotController.readSsid(context)
        valueRow(c, 310f, "热点状态", HotspotController.stateLabel(state) + if (ssid.isNullOrEmpty()) "" else " · $ssid")
        valueRow(c, 352f, "最近自动执行", prefs.stringValue(HotspotController.KEY_AUTO_LAST_RESULT, "").ifEmpty { "尚未执行" })
        section(c, "手动控制", 406f)
        chipRow(c, 450f, "立即操作", listOf("开启热点", "关闭热点"), -1) { idx ->
            HotspotController.setEnabledAsync(context, idx == 0, "设置页手动操作") { res ->
                toast(res.message)
                invalidate()
            }
        }
        Ui.text(c, "需要 system 包与 TETHER_PRIVILEGED / NETWORK_SETTINGS 权限；普通包只能查看状态。", 460f, 520f, 19f, p.textFaint)
        Ui.text(c, "自动热点带 10 分钟冷却：手动关闭后不会立刻被自动拉起。", 460f, 552f, 19f, p.textFaint)
    }

    // ---------------------------------------------------------------- ADB 调试

    private fun drawAdb(c: Canvas) {
        val p = Skin.pal
        val state = adbState ?: AdbBridge.AdbRuntime.state(context).also { adbState = it }
        val support = adbSupport ?: AdbBridge.AdbRuntime.support(context).also { adbSupport = it }
        section(c, "当前状态", 170f)
        valueRow(c, 212f, "身份", "uid ${state.uid}" + if (state.platformSigned) " · 平台签名" else " · 非平台签名")
        valueRow(c, 254f, "开发者选项", AdbDiagnostics.settingLabel(state.devSetting))
        valueRow(c, 296f, "USB 调试", AdbDiagnostics.settingLabel(state.adbSetting))
        valueRow(c, 338f, "ADB 服务", state.adbdService.ifEmpty { "<空>" })
        valueRow(c, 380f, "无线端口", state.wirelessPort.ifEmpty { "未配置" })
        valueRow(c, 422f, "本机 5555", if (state.portOpen) "接受连接" else "未接受连接")
        valueRow(c, 464f, "本机 IPv4", state.localIp)
        valueRow(c, 506f, "恢复记录", state.restoreSummary)
        valueRow(c, 548f, "前置检查", support.reason)
        section(c, "自动开关", 598f)
        switchRow(c, 640f, "开机自动开启 USB 调试", prefs.adbAuto) { on ->
            prefs.adbAuto = on
            if (on) runAdbAction("自动 ADB") { it.enableDebug() }
            invalidate()
        }
        switchRow(c, 686f, "开机自动开启无线 ADB（5555）", prefs.adbWirelessAuto) { on ->
            prefs.adbWirelessAuto = on
            if (on) runAdbAction("无线 ADB 自启") { it.enableWirelessSession() }
            invalidate()
        }
        section(c, "操作", 736f)
        buttonRow(c, 764f, listOf(
            "开启 USB 调试" to { runAdbAction("开启 USB 调试") { it.enableUsbSession() } },
            "开启无线 ADB" to { runAdbAction("开启无线 ADB") { it.enableWirelessSession() } },
            "恢复全部设置" to { runAdbAction("恢复全部设置") { it.restoreAll() } },
            "开发者选项" to {
                if (!AdbBridge.AdbRuntime.openDevSettings(context)) toast("打不开原生开发者选项页")
            },
        ))
        if (adbLast.isNotEmpty()) {
            Ui.text(c, Ui.fitText(adbLast, 19f, 1370f), 460f, 846f, 19f, p.accentLight)
        }
        Ui.text(c, "无线 ADB 开启期间，同网段任何设备都能连上车机；不用时请「恢复全部设置」。", 460f, 880f, 19f, p.textFaint)
        Ui.text(c, "需要 system 包（平台签名 + uid 1000）；普通包只能查看状态。", 460f, 912f, 19f, p.textFaint)
    }

    private fun runAdbAction(action: String, block: (AdbController) -> AdbOutcome) {
        toast("$action…")
        Thread({
            val outcome = runCatching { block(AdbBridge.AdbRuntime.controller(context.applicationContext)) }
                .getOrElse { AdbOutcome(false, "$action 失败", AdbDiagnostics.describe(it)) }
            AdbBridge.AdbRuntime.logOutcome(action, outcome)
            post {
                adbState = null
                adbSupport = null
                adbLast = if (outcome.detail.isEmpty()) outcome.title else "${outcome.title} — ${outcome.detail}"
                toast(outcome.title)
                invalidate()
            }
        }, "adb-action").apply { isDaemon = true }.start()
    }

    // ---------------------------------------------------------------- 控件 helper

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
        Ui.text(c, label, 460f, y, 23f, p.text)
        val track = Ui.rect(1180f, y - 4f, 1750f, y + 4f)
        Ui.fillRound(c, track, 4f, p.surfaceSoft)
        val frac = if (max > min) ((value - min).toFloat() / (max - min)).coerceIn(0f, 1f) else 0f
        if (frac > 0f) Ui.fillRound(c, Ui.rect(track.left, track.top, track.left + track.width() * frac, track.bottom), 4f, p.accent)
        Ui.circle(c, track.left + track.width() * frac, y, 13f, p.accentLight)
        Ui.text(c, "$value$unit", 1846f, y, 22f, p.accentLight, bold = true, align = Ui.Align.RIGHT)
        sliders.add(SliderHit(track, min, max) { v -> onChange(v) })
    }

    private fun applySlider(s: SliderHit, x: Float) {
        val f = ((x - s.rect.left) / s.rect.width().coerceAtLeast(1f)).coerceIn(0f, 1f)
        val v = (s.min + f * (s.max - s.min)).roundToInt().coerceIn(s.min, s.max)
        s.onChange(v)
        invalidate()
    }

    private fun section(c: Canvas, text: String, y: Float) {
        Ui.text(c, text, 460f, y, 21f, Skin.pal.accentLight, bold = true)
    }

    private fun line(c: Canvas, y: Float) {
        Ui.line(c, 460f, y, 1856f, y, Skin.pal.stroke, 1.2f)
    }

    private fun hit(rect: RectF, action: () -> Unit) {
        hits.add(Hit(rect, action))
    }

    private fun switchRow(c: Canvas, y: Float, label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 25f, p.text)
        val track = Ui.rect(1780f, y - 15f, 1848f, y + 15f)
        Ui.pill(c, track, if (value) p.accent else p.surfaceSoft, if (value) null else p.stroke)
        Ui.circle(c, if (value) 1833f else 1795f, y, 11f, if (value) p.accentInk else p.textDim)
        hit(Ui.rect(460f, y - 24f, 1860f, y + 24f)) { onChange(!value) }
        hit(track) { onChange(!value) }
    }

    private fun valueRow(c: Canvas, y: Float, label: String, value: String, clickable: Boolean = false, onClick: (() -> Unit)? = null) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 24f, p.text)
        if (clickable) {
            val rect = Ui.rect(1500f, y - 22f, 1856f, y + 22f)
            Ui.pill(c, rect, p.surfaceSoft, p.stroke)
            Ui.text(c, Ui.fitText(value, 22f, 320f), rect.centerX(), rect.centerY(), 22f, p.accentLight, align = Ui.Align.CENTER)
            if (onClick != null) hit(rect, onClick)
        } else {
            Ui.text(c, Ui.fitText(value, 22f, 760f), 1856f, y, 22f, p.textDim, align = Ui.Align.RIGHT)
        }
    }

    private fun button(c: Canvas, x: Float, y: Float, label: String, width: Float, onClick: () -> Unit) {
        val p = Skin.pal
        val rect = Ui.rect(x, y, x + width, y + 48f)
        Ui.pill(c, rect, p.accentSoft, p.accent)
        Ui.text(c, label, rect.centerX(), rect.centerY(), 22f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(rect, onClick)
    }

    /** 一行并排按钮（从左往右按文字宽度排）。 */
    private fun buttonRow(c: Canvas, y: Float, actions: List<Pair<String, () -> Unit>>) {
        var x = 460f
        for ((label, action) in actions) {
            val width = Ui.textWidth(label, 22f, bold = true) + 44f
            button(c, x, y, label, width, action)
            x += width + 14f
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
        Ui.text(c, label, 460f, y, 23f, p.text)
        var x = 1856f
        for ((text, action) in actions.asReversed()) {
            val width = Ui.textWidth(text, 19f, bold = true) + 32f
            val rect = Ui.rect(x - width, y - 22f, x, y + 22f)
            Ui.pill(c, rect, p.accentSoft, p.accent)
            Ui.text(c, text, rect.centerX(), rect.centerY(), 19f, p.accentLight, bold = true, align = Ui.Align.CENTER)
            hit(rect, action)
            x -= width + 12f
        }
        Ui.text(c, Ui.fitText(status, 20f, x - 640f), x - 12f, y, 20f, p.textDim, align = Ui.Align.RIGHT)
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
        Ui.text(c, label, 460f, y, 23f, p.text)
        val gap = 12f
        val widths = labels.map { Ui.textWidth(it, 19f, bold = true) + 30f }
        var x = 1856f - widths.sum() - gap * (labels.size - 1).coerceAtLeast(0)
        for (i in labels.indices) {
            val rect = Ui.rect(x, y - 21f, x + widths[i], y + 21f)
            val selected = i == selectedIndex
            Ui.pill(c, rect, if (selected) p.accent else p.surfaceSoft, if (selected) null else p.stroke)
            Ui.text(c, labels[i], rect.centerX(), rect.centerY(), 19f, if (selected) p.accentInk else p.text, bold = selected, align = Ui.Align.CENTER)
            hit(rect) { onSelect(i) }
            x += widths[i] + gap
        }
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                activeSlider = null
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
                activeSlider?.let { applySlider(it, event.x) }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (activeSlider != null) {
                    activeSlider = null
                    return true
                }
                if (abs(event.x - downX) < 26f && abs(event.y - downY) < 26f) handleTap(event.x, event.y)
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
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
                    restartArmed = false
                    caps = null
                    adbState = null
                    adbSupport = null
                    if (key == "autostop") {
                        issState = null
                        issLoading = false
                    }
                    invalidate()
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
}

/** 让设置中心直接触发按键自测，不依赖外部回调。 */
private object KeyRuntimeBridge {
    fun simulate(context: Context, press: String) {
        com.e03.launcher.core.key.KeyRuntime.simulate(context, press)
    }
}
