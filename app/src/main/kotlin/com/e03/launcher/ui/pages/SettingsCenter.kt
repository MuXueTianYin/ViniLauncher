package com.e03.launcher.ui.pages

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.RectF
import android.provider.Settings
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.PlatformInfo
import com.e03.launcher.core.PlatformRules
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Skin
import com.e03.launcher.core.SystemPolicy
import com.e03.launcher.core.key.HomeKeyRuntime
import com.e03.launcher.core.key.RecentsSuppressor
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.media.InstrumentBridge
import com.e03.launcher.core.media.MediaBridge
import com.e03.launcher.core.media.MediaSources
import com.e03.launcher.ui.Icons
import com.e03.launcher.ui.Ui
import java.util.Locale
import kotlin.math.abs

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
    private val onClose: () -> Unit,
) : View(context) {
    var profile: PlatformInfo = initialProfile
        set(value) { field = value; invalidate() }

    private data class NavItem(val key: String, val label: String, val group: String)
    private data class Hit(val rect: RectF, val action: () -> Unit)

    private val leftPanel = Ui.rect(24f, 64f, 396f, 1056f)
    private val rightPanel = Ui.rect(420f, 64f, 1896f, 1056f)
    private val closeRect = Ui.rect(1816f, 86f, 1868f, 138f)
    private val hits = ArrayList<Hit>()
    private val pickerHits = ArrayList<Hit>()
    private var pickerOpen = false
    private var selectedKey = "boot"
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
        val p = Skin.pal
        hits.clear()
        pickerHits.clear()
        navHits.clear()
        canvas.drawRect(0f, 64f, 1920f, 1080f, bgPaint(p.scrim))
        Ui.card(canvas, leftPanel, 28f, strong = true)
        Ui.card(canvas, rightPanel, 28f, strong = true)

        drawNav(canvas)
        drawPage(canvas)
        drawClose(canvas)
        if (pickerOpen) drawSourcePicker(canvas)
    }

    private fun bgPaint(color: Int) = android.graphics.Paint().apply {
        this.color = color
        style = android.graphics.Paint.Style.FILL
    }

    private fun drawNav(c: Canvas) {
        val p = Skin.pal
        var y = 104f
        for ((group, items) in navGroups) {
            Ui.text(c, group, 56f, y, 15f, p.accentLight, bold = true)
            y += 26f
            for (item in items) {
                val selected = item.key == selectedKey
                val row = Ui.rect(38f, y - 15f, 382f, y + 15f)
                if (selected) Ui.fillRound(c, row, 15f, p.accentSoft)
                Ui.text(c, item.label, 62f, y, 18f, if (selected) p.accentLight else p.text, bold = selected)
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
        Ui.text(c, title, 460f, 116f, 38f, Skin.pal.text, bold = true)
        when (selectedKey) {
            "boot" -> drawBoot(c)
            "keys" -> drawKeys(c)
            "cluster" -> drawCluster(c)
            "media" -> drawMedia(c)
            "lyrics" -> drawLyrics(c)
            "p360" -> drawCamera360(c)
            "dock" -> drawSystemBars(c)
            "native" -> drawNative(c)
            "about" -> drawAbout(c)
            "daynight" -> drawDayNight(c)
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
        Ui.text(c, "关闭「桌面开机启动」后，开机停在系统桌面，需要手动打开 E03桌面。", 460f, 462f, 18f, p.textDim)
        Ui.text(c, "说明：真实车机不一定向普通应用派发 BOOT_COMPLETED，开机自启需实车验证。", 460f, 496f, 17f, p.textFaint)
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
        Ui.text(c, "关闭后 E03桌面 不再接收方控按键，全部交还车机原厂逻辑。", 460f, 360f, 18f, p.textDim)
        Ui.text(c, "原车 MediaCenter 桥需要平台签名、权限与实车 SDK；模拟器显示不可用。", 460f, 396f, 17f, p.textFaint)
    }

    // ---------------------------------------------------------------- 媒体源

    private fun drawMedia(c: Canvas) {
        val p = Skin.pal
        val current = MediaSources.byId(prefs.defaultMusicSource)
        valueRow(c, 184f, "默认媒体源", current.label, clickable = true) {
            pickerOpen = true
            invalidate()
        }
        switchRow(c, 250f, "启动后自动播放", prefs.autoLaunchMediaApp) {
            prefs.autoLaunchMediaApp = it
            invalidate()
        }
        Ui.text(c, "通用音乐 / 蓝牙 / USB 为兜底来源，不锁定具体播放器包。", 460f, 300f, 17f, p.textFaint)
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
            Ui.text(c, source.label, x, y, 19f, p.text)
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
                15f,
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
        Ui.text(c, "切换音乐来源", panel.left + 28f, 156f, 24f, p.text, bold = true)
        MediaSources.LIST.forEachIndexed { i, source ->
            val y = 206f + i * 54f
            val row = Ui.rect(panel.left + 16f, y - 22f, panel.right - 16f, y + 22f)
            if (source.id == prefs.defaultMusicSource) Ui.fillRound(c, row, 16f, p.accentSoft)
            Ui.circle(c, panel.left + 46f, y, 8f, source.color)
            Ui.text(c, source.label, panel.left + 68f, y, 20f, p.text, bold = source.id == prefs.defaultMusicSource)
            Ui.text(
                c,
                if (source.id == prefs.defaultMusicSource) "当前" else MediaSources.status(context, source),
                panel.right - 34f,
                y,
                16f,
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
        Ui.text(c, "歌词优先使用播放器自带内容；联网兜底会按歌名/歌手查询公开歌词接口。", 460f, 420f, 17f, p.textFaint)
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
        Ui.text(c, "真实 360 画面由原车 AVM/PAC 窗口显示；未检测到原车车控时 Dock 仅提示，不显示模拟页。", 460f, 842f, 17f, p.textFaint)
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
        Ui.text(c, "隐藏原车 Dock 为全局生效，其它应用底部可能失去原车导航栏；默认关闭。", 460f, 450f, 17f, p.textFaint)
        Ui.text(c, "关闭开关后只移除本应用写入的 immersive.status / immersive.navigation 两段。", 460f, 482f, 17f, p.textFaint)
    }

    // ---------------------------------------------------------------- 默认设置

    private fun drawNative(c: Canvas) {
        val p = Skin.pal
        valueRow(c, 218f, "系统默认桌面", if (profile.defaultLauncher) "当前是 E03桌面" else "当前不是 E03桌面")
        button(c, 760f, 192f, "打开系统默认桌面", 260f) { openHomeSettings() }
        button(c, 760f, 276f, "打开系统设置", 200f) { openSystemSettings() }
        Ui.text(c, "默认桌面切换由系统设置页完成，本应用不静默修改默认桌面。", 460f, 370f, 18f, p.textDim)
    }

    private fun openHomeSettings() {
        val intents = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(intent) }.isSuccess) return
        }
        toast("本机没有可打开的系统设置页")
    }

    private fun openSystemSettings() {
        val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(intent) }.isFailure) toast("本机没有可打开的系统设置页")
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
        Ui.text(c, "夜间 / 日间主题会同步切换桌面、浮层与设置中心配色。", 460f, 290f, 18f, p.textDim)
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
        Ui.text(c, "当前：${info.platform.label}（$mode） · 网关顺序 ${info.gatewayOrder}", 460f, 352f, 18f, p.textDim)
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
        Ui.text(c, if (granted) "通知使用权：已授权" else "通知使用权：未授权", 640f, 642f, 18f, p.textDim)
        Ui.text(c, "数据来源", 460f, 710f, 20f, p.textDim)
        listOf(
            "媒体：${state.mediaSource}",
            "导航：${state.navSource}",
            "天气：${state.weatherSource}",
            "车辆：${state.vehicleSource}",
        ).forEachIndexed { i, lineText ->
            Ui.text(c, lineText, 460f, 746f + i * 32f, 18f, p.textDim)
        }
    }

    // ---------------------------------------------------------------- 控件 helper

    private fun section(c: Canvas, text: String, y: Float) {
        Ui.text(c, text, 460f, y, 17f, Skin.pal.accentLight, bold = true)
    }

    private fun line(c: Canvas, y: Float) {
        Ui.line(c, 460f, y, 1856f, y, Skin.pal.stroke, 1.2f)
    }

    private fun hit(rect: RectF, action: () -> Unit) {
        hits.add(Hit(rect, action))
    }

    private fun switchRow(c: Canvas, y: Float, label: String, value: Boolean, onChange: (Boolean) -> Unit) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 21f, p.text)
        val track = Ui.rect(1780f, y - 15f, 1848f, y + 15f)
        Ui.pill(c, track, if (value) p.accent else p.surfaceSoft, if (value) null else p.stroke)
        Ui.circle(c, if (value) 1833f else 1795f, y, 11f, if (value) p.accentInk else p.textDim)
        hit(Ui.rect(460f, y - 24f, 1860f, y + 24f)) { onChange(!value) }
        hit(track) { onChange(!value) }
    }

    private fun valueRow(c: Canvas, y: Float, label: String, value: String, clickable: Boolean = false, onClick: (() -> Unit)? = null) {
        val p = Skin.pal
        Ui.text(c, label, 460f, y, 20f, p.text)
        if (clickable) {
            val rect = Ui.rect(1500f, y - 22f, 1856f, y + 22f)
            Ui.pill(c, rect, p.surfaceSoft, p.stroke)
            Ui.text(c, Ui.fitText(value, 19f, 320f), rect.centerX(), rect.centerY(), 19f, p.accentLight, align = Ui.Align.CENTER)
            if (onClick != null) hit(rect, onClick)
        } else {
            Ui.text(c, Ui.fitText(value, 19f, 720f), 1856f, y, 19f, p.textDim, align = Ui.Align.RIGHT)
        }
    }

    private fun button(c: Canvas, x: Float, y: Float, label: String, width: Float, onClick: () -> Unit) {
        val p = Skin.pal
        val rect = Ui.rect(x, y, x + width, y + 48f)
        Ui.pill(c, rect, p.accentSoft, p.accent)
        Ui.text(c, label, rect.centerX(), rect.centerY(), 19f, p.accentLight, bold = true, align = Ui.Align.CENTER)
        hit(rect, onClick)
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
        Ui.text(c, label, 460f, y, 20f, p.text)
        val gap = 12f
        val widths = labels.map { Ui.textWidth(it, 17f, bold = true) + 34f }
        var x = 1856f - widths.sum() - gap * (labels.size - 1).coerceAtLeast(0)
        for (i in labels.indices) {
            val rect = Ui.rect(x, y - 21f, x + widths[i], y + 21f)
            val selected = i == selectedIndex
            Ui.pill(c, rect, if (selected) p.accent else p.surfaceSoft, if (selected) null else p.stroke)
            Ui.text(c, labels[i], rect.centerX(), rect.centerY(), 17f, if (selected) p.accentInk else p.text, bold = selected, align = Ui.Align.CENTER)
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
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (abs(event.x - downX) < 26f && abs(event.y - downY) < 26f) handleTap(event.x, event.y)
                return true
            }
        }
        return true
    }

    private fun handleTap(x: Float, y: Float) {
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
