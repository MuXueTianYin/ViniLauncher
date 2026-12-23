package com.e03.launcher.ui

import com.e03.launcher.core.dockToast
import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.ImageDecoder
import android.graphics.PixelFormat
import android.graphics.drawable.AnimatedImageDrawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.VideoView
import com.e03.launcher.MainActivity
import com.e03.launcher.core.AdbAutoStart
import com.e03.launcher.core.CardLayout
import com.e03.launcher.core.CardStyle
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Design
import com.e03.launcher.core.extrapolatePositionMs
import com.e03.launcher.core.HomeGuard
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.InstalledApp
import com.e03.launcher.core.InstalledApps
import com.e03.launcher.core.MediaState
import com.e03.launcher.core.MediaTrack
import com.e03.launcher.core.Palettes
import com.e03.launcher.core.PlatformInfo
import com.e03.launcher.core.Platforms
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.RecentTasks
import com.e03.launcher.core.Skin
import com.e03.launcher.core.SplitScreen
import com.e03.launcher.core.SystemPolicy
import com.e03.launcher.core.Themes
import com.e03.launcher.core.ServiceLedgerStore
import com.e03.launcher.core.TripLedgerStore
import com.e03.launcher.core.TripSignals
import com.e03.launcher.core.VideoProbe
import com.e03.launcher.core.VideoSpec
import com.e03.launcher.core.WallpaperCarousel
import com.e03.launcher.core.WallpaperLibrary
import com.e03.launcher.core.Wallpapers
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.key.KeyRuntime
import com.e03.launcher.core.live.AmapNavBridge
import com.e03.launcher.core.live.LightSensorBridge
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.live.VehicleSignals
import com.e03.launcher.core.live.WeatherBridge
import com.e03.launcher.core.media.MediaBridge
import com.e03.launcher.core.media.MediaSources
import com.e03.launcher.ui.pages.AppManagerPage
import com.e03.launcher.ui.pages.AutoStartPage
import com.e03.launcher.ui.pages.BootAppsPage
import com.e03.launcher.ui.pages.ClimatePage
import com.e03.launcher.ui.pages.DrawerPage
import com.e03.launcher.ui.pages.FuelEntryPage
import com.e03.launcher.ui.pages.FuelPage
import com.e03.launcher.ui.pages.MusicSourcePickerPage
import com.e03.launcher.ui.pages.NavPage
import com.e03.launcher.ui.pages.RecentsPage
import com.e03.launcher.ui.pages.ScenePage
import com.e03.launcher.ui.pages.ServiceEntryPage
import com.e03.launcher.ui.pages.SettingsCenter
import com.e03.launcher.ui.pages.VehicleStatusPage
import com.e03.launcher.ui.pages.WallpaperPickerPage
import com.e03.launcher.ui.shell.DockBarView
import com.e03.launcher.ui.shell.PageDotsView
import com.e03.launcher.ui.shell.ShellStatusBar
import com.e03.launcher.ui.widget.BackgroundView
import com.e03.launcher.ui.widget.GlassBackdrop
import com.e03.launcher.ui.widget.MapEmbed
import java.io.File
import java.util.Locale
import kotlin.math.abs

/**
 * 桌面根容器：背景铺满实际屏幕，内容层固定 1920×1080 设计坐标并按 Design.scaleFor 整层缩放居中。
 * 负责页面切换（2 页：场景 / 导航，左右滑或顶部胶囊）、浮层开合（抽屉 / 后台管理 / 空调 / 设置）、返回键与 HOME 意图。
 */
class LauncherView(context: Context) : FrameLayout(context) {

    companion object {
        // 完全透明时硬件渲染可能跳过 TextureView 更新，保留一个 alpha 量级等待首帧。
        private const val LOADING_ALPHA = 1f / 255f
        /** 切回分屏先保留上一帧；超过该时长仍无新首帧才显示加载占位，避免几帧闪烁。 */
        private const val SPLIT_LOADING_GRACE_MS = 500L
        /** 播放中歌词高亮/进度刷新间隔（约 20fps），仅在有歌词且桌面可见时运行。 */
        private const val MEDIA_TICK_MS = 50L
        const val PAGE_SCENE = 0
        const val PAGE_NAV = 1
        const val PAGE_COUNT = 2
        private const val SWIPE_INTERCEPT_DESIGN = 24f
        private const val SWIPE_COMMIT_DESIGN = 80f
        /** 非高德分屏应用的后台预热延迟。 */
        private const val PREWARM_DELAY_MS = 10_000L
        /** 空调本地写入后暂不回读，避免车控生效延迟导致按钮状态回跳。 */
        private const val CLIMATE_SYNC_GRACE_MS = 3000L
        // 同一进程仅由最近恢复的桌面管理悬浮窗，旧实例销毁时只清理自己的窗口。
        private var dockOwner: LauncherView? = null
    }

    val state = DeskState()
    private val prefs = Prefs(context)
    private val handler = Handler(Looper.getMainLooper())
    private val recentTasks by lazy { RecentTasks(context) }
    private val mediaBridge = MediaBridge.get()
    private var mediaLaunchTried = false
    private var packageReceiverRegistered = false
    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart
            if (pkg == context.packageName) return
            Logx.i(LogTags.APP, "应用包变化", "action" to intent.action, "pkg" to pkg)
            handler.post { onPackagesChanged() }
        }
    }

    private val background = BackgroundView(context)
    private val content = FrameLayout(context)
    private lateinit var videoView: VideoView
    private lateinit var gifView: ImageView
    private var currentVideoPath: String? = null
    private var currentGifPath: String? = null
    private var videoFailedFor: String? = null
    private var carouselSwitchedAt = SystemClock.uptimeMillis()
    private var autoTriggersDone = false
    private var taskLaunchScheduled = false
    private val cardStore = CardLayout.PrefsStore(prefs)
    private var cardPreset: CardLayout.Preset = CardLayout.DEFAULT
    private lateinit var scene: ScenePage
    private lateinit var nav: NavPage
    private lateinit var mapEmbed: MapEmbed
    private lateinit var rightEmbed: MapEmbed
    /** 右侧内嵌应用是否处于激活状态（仅第二页且配置了右侧应用时为 true，首页/开机始终 false）。 */
    private var rightPanelActive = false
    private val status = ShellStatusBar(context, state)
    private val dots: PageDotsView
    private lateinit var dock: DockBarView

    private var overlay: View? = null
    private var settingsLayer: View? = null
    private var page = PAGE_SCENE
    private var profile: PlatformInfo? = null
    private val packageVersion: Pair<String, Long> by lazy { readVersion() }
    private var appliedNight = prefs.nightMode
    private val dockWindows = mutableMapOf<Int, DockBarView>()
    private val dockRetryAt = mutableMapOf<Int, Long>()
    private var pendingTab = false
    private var overlayDockWarned = false
    private var pendingAfterLauncherFront: (() -> Unit)? = null
    private var hostForeground = false
    private var hostResumed = false
    private var prewarmScheduled = false
    private var prewarmDone = false
    private val prewarmRunnable = Runnable { runPrewarm() }
    private var mediaAnchorPos = 0L
    private var mediaAnchorAt = 0L
    private var mediaAnchorSpeed = 1f
    private var mediaTickerScheduled = false
    private val mediaTicker = object : Runnable {
        override fun run() {
            mediaTickerScheduled = false
            if (!smoothLyricActive()) return
            tickMediaPosition()
            if (page == PAGE_SCENE) scene.invalidate() else nav.invalidate()
            scheduleMediaTicker()
        }
    }

    // 分屏加载占位延迟：已出过画面的实例在重接期间保留上一帧，500ms 无新首帧才回退占位。
    private var leftFrameReady = false
    private var rightFrameReady = false
    private val splitLoadingRunnable = Runnable {
        if (!mapEmbed.failed && mapEmbed.available && nav.mapEmbedded) {
            nav.mapEmbedded = false
            leftFrameReady = false
            mapEmbed.alpha = LOADING_ALPHA
            nav.invalidate()
            Logx.i(LogTags.NAV_UI, "分屏加载占位显示（等待首帧超时）", "side" to "left")
        }
    }
    private val rightLoadingRunnable = Runnable {
        if (!rightEmbed.failed && rightPanelActive && nav.rightEmbedded) {
            nav.rightEmbedded = false
            rightFrameReady = false
            rightEmbed.alpha = LOADING_ALPHA
            nav.invalidate()
            Logx.i(LogTags.NAV_UI, "分屏加载占位显示（等待首帧超时）", "side" to "right")
        }
    }

    private fun scheduleSplitLoading(right: Boolean) {
        val runnable = if (right) rightLoadingRunnable else splitLoadingRunnable
        handler.removeCallbacks(runnable)
        handler.postDelayed(runnable, SPLIT_LOADING_GRACE_MS)
    }

    private fun cancelSplitLoading(right: Boolean) {
        handler.removeCallbacks(if (right) rightLoadingRunnable else splitLoadingRunnable)
    }
    private val displays = context.getSystemService(DisplayManager::class.java)
    private val nemuTabs by lazy {
        android.os.Build.VERSION.SDK_INT >= 31 && runCatching {
            Class.forName("android.os.ServiceManager").getMethod("getService", String::class.java)
                .invoke(null, "nemuinit") != null
        }.getOrDefault(false)
    }

    private var downX = 0f
    private var downY = 0f
    private var trackingSwipe = false
    private var swiping = false

    private val ticker = object : Runnable {
        override fun run() {
            val previousMedia = state.media
            syncLiveState()
            syncTripLedger()
            checkAutoTheme()
            checkWallpaperCarousel()
            if (hostForeground) {
                if (overlay is FuelPage || overlay is VehicleStatusPage) overlay?.invalidate()
                status.invalidate()
                if (overlay == null) {
                    if (page == PAGE_SCENE) scene.invalidate() else nav.invalidate()
                }
                if (page == PAGE_NAV && overlay == null) {
                    mapEmbed.healthTick()
                    if (rightPanelActive) rightEmbed.healthTick()
                }
            }
            if (dockRetryAt.isNotEmpty() || dockWindows.values.any { it.parent == null || !it.isAttachedToWindow }) syncPersistentDock()
            if (state.media.playing || state.media != previousMedia) {
                if (dock.isShown && !dock.collapsed) dock.invalidate()
                dockWindows.values.forEach { if (it.isShown && !it.collapsed) it.invalidate() }
            }
            handler.postDelayed(this, 1000L)
        }
    }

    init {
        WallpaperLibrary.migrateLegacy(context, prefs)
        prefs.initializeWallpapers(context)
        applyCardStyle(refreshGlass = false)
        cardPreset = cardStore.load()
        mediaBridge.onSessionStateChanged = {
            handler.post {
                syncMediaState()
                invalidateMedia()
            }
        }
        mediaBridge.start(context)
        WeatherBridge.start(context)
        if (!VehicleBridge.isReal) VehicleBridge.start(context)
        Camera360Link.start(context, prefs)
        KeyRuntime.onToggle360 = { toggleCam360() }

        addView(background, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        videoView = VideoView(context).apply {
            setBackgroundColor(0xFF000000.toInt())
            visibility = View.GONE
        }
        addView(videoView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        gifView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setBackgroundColor(0xFF000000.toInt())
            visibility = View.GONE
        }
        addView(gifView, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(content, LayoutParams(Design.W, Design.H))

        scene = ScenePage(context, state).apply {
            setCardLayout(cardPreset)
            onPlayPause = { togglePlay() }
            onClimateChanged = { invalidateClimate() }
            onOpenPlayer = { openPlayer() }
            onPickSource = { showMusicSourcePicker() }
            onRange = { openVehicleStatus() }
            onQuickApp = { app ->
                if (!openInSplit(app.pkg, userEntry = true) && !InstalledApps.launch(context, app)) {
                    toast("无法打开「${app.label}」")
                }
            }
            onQuickToggleEdit = {
                scene.quickEditing = !scene.quickEditing
                if (scene.quickEditing) toast("拖动图标可交换位置，点格子可更换应用")
                scene.invalidate()
            }
            onQuickPick = { slot -> openQuickPicker(slot) }
            onQuickSwap = { from, to ->
                ensureQuickAppsSaved()
                prefs.swapSceneQuickSlots(from, to)
                refreshSceneQuickApps()
            }
        }
        nav = NavPage(context, state).apply {
            splitRatio = prefs.navSplitRatio
            onPlayPause = { togglePlay() }
            onPrev = { prevTrack() }
            onNext = { nextTrack() }
            onOpenPlayer = { openPlayer() }
            onPickSource = { showMusicSourcePicker() }
            onPickSplitApp = { openSplitAppPicker(fromSettings = false) }
            onPickRightApp = { openRightAppPicker(fromSettings = false) }
            onExitRightApp = { clearRightPanel() }
            onRetryRight = { retryRightPanel() }
            onRetrySplit = {
                if (!MapEmbed.canSplit(context)) {
                    val pkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg)
                    val launch = pkg?.let { runCatching { context.packageManager.getLaunchIntentForPackage(it) }.getOrNull() }
                    if (launch != null) {
                        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                        runCatching { context.startActivity(launch) }
                        Logx.i(LogTags.NAV_UI, "普通签名包分屏不可用，改为全屏打开", "pkg" to pkg)
                    } else {
                        toast("分屏需安装 system 版（平台签名）")
                    }
                } else {
                    refreshSplitTarget(restart = true, reclaim = splitOccupied)
                }
            }
            onSeek = { ms -> seekMedia(ms) }
            onSplitChange = { ratio, final -> onNavSplitChanged(ratio, final) }
        }
        applyUiPrefs()
        addChild(scene, 0, 0, Design.W, Design.H)
        addChild(nav, 0, 0, Design.W, Design.H)
        nav.visibility = View.INVISIBLE
        mapEmbed = MapEmbed(context).also { embed ->
            val inner = nav.mapInnerRect()
            addChild(embed, inner.left.toInt(), inner.top.toInt(), inner.width().toInt(), inner.height().toInt())
            embed.visibility = View.GONE
            embed.onReady = {
                cancelSplitLoading(false)
                leftFrameReady = true
                nav.mapEmbedded = true
                nav.splitFailed = false
                nav.splitFailReason = ""
                nav.invalidate()
                embed.alpha = 1f
            }
            embed.onLoading = {
                nav.splitFailed = false
                nav.splitFailReason = ""
                when {
                    leftFrameReady && embed.hasOutputSurface() -> scheduleSplitLoading(false)
                    leftFrameReady -> Unit // 输出面尚未重挂：保持上一帧，等真正开始等首帧再计时
                    else -> {
                        nav.mapEmbedded = false
                        embed.alpha = LOADING_ALPHA
                        nav.invalidate()
                    }
                }
            }
            embed.onFailed = { reason ->
                cancelSplitLoading(false)
                leftFrameReady = false
                nav.mapEmbedded = false
                nav.splitFailed = true
                nav.splitOccupied = embed.occupied
                nav.splitFailReason = reason
                if (page == PAGE_NAV) embed.visibility = View.GONE
                embed.alpha = 1f
                nav.invalidate()
            }
        }
        rightEmbed = MapEmbed(context, rightPane = true).also { embed ->
            val r = nav.mediaEmbedRect()
            addChild(embed, r.left.toInt(), r.top.toInt(), r.width().toInt(), r.height().toInt())
            embed.visibility = View.GONE
            embed.onReady = {
                cancelSplitLoading(true)
                rightFrameReady = true
                nav.rightEmbedded = true
                nav.rightFailed = false
                nav.rightFailReason = ""
                nav.invalidate()
                embed.alpha = 1f
            }
            embed.onLoading = {
                nav.rightFailed = false
                nav.rightFailReason = ""
                when {
                    rightFrameReady && embed.hasOutputSurface() -> scheduleSplitLoading(true)
                    rightFrameReady -> Unit // 输出面尚未重挂：保持上一帧，等真正开始等首帧再计时
                    else -> {
                        nav.rightEmbedded = false
                        embed.alpha = LOADING_ALPHA
                        nav.invalidate()
                    }
                }
            }
            embed.onFailed = { reason ->
                cancelSplitLoading(true)
                rightFrameReady = false
                nav.rightEmbedded = false
                nav.rightFailed = true
                nav.rightOccupied = embed.occupied
                nav.rightFailReason = reason
                if (page == PAGE_NAV) embed.visibility = View.GONE
                embed.alpha = 1f
                nav.invalidate()
            }
        }
        refreshSplitTarget()
        refreshRightPanelTarget()

        status.apply {
            onSettings = { openSettings() }
            onMode = { cycleDriveMode() }
            onNavGlance = {
                closeOverlay(immediate = true)
                openSplit(userEntry = true)
            }
        }
        addChild(status, 0, 0, Design.W, Design.STATUS_BAR_H.toInt())

        dots = PageDotsView(context).apply {
            count = PAGE_COUNT
            index = PAGE_SCENE
            onSelect = { showPage(it, userEntry = true) }
        }
        addChild(dots, 886, ((Design.STATUS_BAR_H - 36f) / 2f).toInt(), 148, 36)

        dock = DockBarView(context, state).apply {
            collapsed = prefs.dockCollapsed
            onCollapseToggle = { toggleDockCollapsed() }
            onBack = { handleBack() }
            onHome = {
                closeOverlay(immediate = true)
                showPage(PAGE_SCENE)
            }
            onDrawer = { openDrawer() }
            onRecents = { openRecents() }
            on360 = { toggleCam360() }
            onMediaTap = {
                closeOverlay(immediate = true)
                showPage(PAGE_NAV)
            }
            onPrev = { prevTrack() }
            onPlayPause = { togglePlay() }
            onNext = { nextTrack() }
            onPower = {
                state.climate = state.climate.togglePower()
                invalidateClimate()
            }
            onTemp = { driver, delta ->
                state.climate = state.climate.adjustTemp(driver, delta)
                invalidateClimate()
            }
            onClimate = { openClimate() }
            onDefrost = {
                state.climate = state.climate.toggleDefrostFront()
                invalidateClimate()
            }
            onSplitToggle = { togglePage() }
        }
        addChild(dock, 0, 984, Design.W, 96)

        refreshSceneQuickApps()
        applyWallpaper()
        refreshPlatform()
        // 后台预热分屏反射缓存（Binder 代理方法表首次生成较慢，避开首次点分屏的主线程）
        Thread({ MapEmbed.warmup() }, "e03-pip-warm").apply { isDaemon = true }.start()
    }

    private fun addChild(view: View, x: Int, y: Int, w: Int, h: Int) {
        val lp = LayoutParams(w, h)
        lp.leftMargin = x
        lp.topMargin = y
        lp.gravity = Gravity.TOP or Gravity.START
        content.addView(view, lp)
    }

    private fun readVersion(): Pair<String, Long> = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        (info.versionName ?: "0.2.0") to info.longVersionCode
    }.getOrDefault("0.2.0" to 0L)

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val scale = Design.scaleFor(w, h)
        content.pivotX = 0f
        content.pivotY = 0f
        content.scaleX = scale
        content.scaleY = scale
        content.translationX = (w - Design.W * scale) / 2f
        content.translationY = (h - Design.H * scale) / 2f
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        AmapNavBridge.start(context)
        LightSensorBridge.start(context)
        registerPackageWatcher()
        displays.registerDisplayListener(dockDisplays, handler)
        if (hostForeground) claimDock()
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000L)
    }

    private val syncTabDock = Runnable { syncPersistentDock() }

    // 新标签的任务有时晚于显示屏出现。仅在事件后补查一次，不轮询空闲 HDMI。
    private fun discoverTabs() {
        handler.removeCallbacks(syncTabDock)
        syncPersistentDock()
        if (pendingTab) handler.postDelayed(syncTabDock, 250L)
    }

    private val dockDisplays = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(id: Int) {
            if (nemuTabs && prefs.persistentDock) discoverTabs()
        }

        override fun onDisplayRemoved(id: Int) {
            removeDock(id)
            syncLocalDockVisibility()
        }

        override fun onDisplayChanged(id: Int) {
            if (id in dockWindows) {
                displays.getDisplay(id)?.let { syncDockWindow(it) }
            } else if (pendingTab && id != display?.displayId) {
                discoverTabs()
            }
        }
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus) scheduleMediaTicker()
        else if (nemuTabs) {
            stopMediaTicker()
            if (pendingTab) discoverTabs()
        }
    }

    override fun onDetachedFromWindow() {
        displays.unregisterDisplayListener(dockDisplays)
        releaseDock()
        handler.removeCallbacks(ticker)
        stopMediaTicker()
        handler.removeCallbacks(prewarmRunnable)
        unregisterPackageWatcher()
        AmapNavBridge.stop(context)
        LightSensorBridge.stop()
        super.onDetachedFromWindow()
    }

    private fun registerPackageWatcher() {
        if (packageReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_FULLY_REMOVED)
            addDataScheme("package")
        }
        runCatching { context.registerReceiver(packageReceiver, filter) }
            .onSuccess { packageReceiverRegistered = true }
            .onFailure { Logx.w(LogTags.APP, "注册应用包监听失败", "reason" to it.message) }
    }

    private fun unregisterPackageWatcher() {
        if (!packageReceiverRegistered) return
        packageReceiverRegistered = false
        runCatching { context.unregisterReceiver(packageReceiver) }
    }

    /** 应用安装/卸载/更新后立即刷新：已打开的抽屉原地更新列表，首页快捷卡同步重排。 */
    private fun onPackagesChanged() {
        val all = installedApps()
        (overlay as? DrawerPage)?.updateApps(all)
        (overlay as? AppManagerPage)?.onPackagesChanged()
        (overlay as? AutoStartPage)?.onPackagesChanged()
        refreshSceneQuickApps(all)
        if (prefs.rightPanelPkg.isNotBlank()) refreshRightPanelTarget()
    }

    // ---------------------------------------------------------------- 生命周期入口

    /** Activity.onResume 调用：重新采集平台 / 默认桌面 / 签名等系统事实。 */
    fun onResume() {
        hostForeground = true
        hostResumed = true
        Logx.i(
            LogTags.APP,
            "桌面回到前台",
            "page" to page,
            "overlay" to (overlay != null),
            "embed" to if (::mapEmbed.isInitialized) mapEmbed.diagnosticSummary() else "init",
            "rightEmbed" to if (::rightEmbed.isInitialized) rightEmbed.diagnosticSummary() else "init",
        )
        if (isAttachedToWindow) claimDock()
        if (prefs.forceHome) android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute {
            val app = context.applicationContext
            if (prefs.forceHome) runCatching { HomeGuard.enforce(app) }
        }
        refreshPlatform()
        WeatherBridge.refresh(context)
        applyUiPrefs()
        applySystemPolicy()
        if (prefs.nightMode != appliedNight) {
            appliedNight = prefs.nightMode
            applyCardStyle(refreshGlass = false)
            refreshAll()
        }
        applyWallpaper()
        if (!autoTriggersDone) {
            autoTriggersDone = true
            AdbAutoStart.apply(context.applicationContext, AdbAutoStart.TRIGGER_DESKTOP)
            HotspotController.applyAutoStart(context.applicationContext, "桌面启动")
            runCatching { com.e03.launcher.core.BootApps.schedule(context.applicationContext, "桌面就绪") }
        }
        if (!taskLaunchScheduled) {
            taskLaunchScheduled = true
            runCatching { com.e03.launcher.core.TaskScheduler.scheduleLaunchTasks(context.applicationContext, prefs) }
            if (prefs.issKeepEnabled) {
                Thread({
                    runCatching { VehicleBridge.setIssEnabled(false) { _, _ -> } }
                }, "iss-autostart").apply { isDaemon = true }.start()
            }
            if (prefs.climateBootSceneEnabled) {
                val scene = com.e03.launcher.core.ClimateScenes.resolve(prefs)
                if (scene != null) {
                    state.climate = scene.apply(state.climate)
                    invalidateClimate()
                    Logx.i(LogTags.HVAC, "开机空调场景", "id" to scene.id, "title" to scene.title)
                }
            }
        }
        if (!mediaLaunchTried) {
            mediaLaunchTried = true
            mediaBridge.applyDefaultSource(context)
            if (prefs.flag("skip_media_autostart_once")) {
                prefs.setFlag("skip_media_autostart_once", false)
            } else {
                mediaBridge.launchDefaultIfNeeded(context)
            }
            // 普通包没有 MEDIA_CONTENT_CONTROL 时必须开通知使用权，否则读不到任何歌曲（只提示一次）
            if (!mediaBridge.canEnumerate(context) && !prefs.flag("asked_notification_access")) {
                prefs.setFlag("asked_notification_access", true)
                handler.postDelayed({
                    if (!mediaBridge.canEnumerate(context)) {
                        toast("请开启通知使用权，桌面才能显示音乐与歌词")
                        mediaBridge.openNotificationAccess(context)
                    }
                }, 1200L)
            }
        }
        val pending = pendingAfterLauncherFront
        pendingAfterLauncherFront = null
        pending?.invoke()
        mapEmbed.onHostResumed()
        rightEmbed.onHostResumed()
        schedulePrewarm()
        (overlay as? SettingsCenter)?.onHostResume()
        syncMediaState()
    }

    /** Activity.onPause：权限引导打开系统授权页时记录离开状态，返回后由 onHostResume 续接下一步。 */
    fun onLauncherPaused() {
        hostResumed = false
        syncLocalDockVisibility()
        (overlay as? SettingsCenter)?.onHostPaused()
    }

    /** 运行时权限回调：交给设置中心权限引导续接下一步。 */
    fun onPermissionGuideResult() {
        (overlay as? SettingsCenter)?.onRuntimePermissionResult()
    }

    /** 高德仅进入分屏时启动，其它分屏应用保留延时预热。 */
    private fun schedulePrewarm() {
        if (prewarmScheduled || prewarmDone) return
        val pkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg) ?: return
        if (SplitScreen.onDemand(pkg)) return
        prewarmScheduled = true
        Logx.i(LogTags.NAV_UI, "分屏预热已排程（桌面就绪后 10 秒）", "delayMs" to PREWARM_DELAY_MS)
        handler.postDelayed(prewarmRunnable, PREWARM_DELAY_MS)
    }

    private fun runPrewarm() {
        if (!hostForeground) {
            // 不在前台（如开机后短暂被其他应用盖住）：不标记完成，回到桌面后重新排程 10 秒
            prewarmScheduled = false
            Logx.i(LogTags.NAV_UI, "分屏预热延后", "reason" to "hostNotForeground")
            return
        }
        if (page != PAGE_SCENE) {
            prewarmDone = true
            Logx.i(LogTags.NAV_UI, "分屏预热跳过", "reason" to "page=$page")
            return
        }
        val pkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg)
        if (pkg == null || SplitScreen.onDemand(pkg) || !mapEmbed.available || mapEmbed.failed) {
            prewarmDone = true
            val reason = when {
                pkg == null -> "无分屏应用"
                SplitScreen.onDemand(pkg) -> "高德按需启动"
                !mapEmbed.available -> "分屏应用不可用"
                else -> "分屏已失败"
            }
            Logx.i(LogTags.NAV_UI, "分屏预热跳过", "reason" to reason, "pkg" to (pkg ?: "none"), "embed" to mapEmbed.diagnosticSummary())
            return
        }
        prewarmDone = true
        val inner = nav.mapInnerRect()
        val dm = resources.displayMetrics
        val scale = Design.scaleFor(dm.widthPixels, dm.heightPixels)
        val viewW = inner.width().toInt()
        val viewH = inner.height().toInt()
        Logx.i(
            LogTags.NAV_UI,
            "分屏预热触发（桌面就绪后 10 秒）",
            "pkg" to pkg,
            "view" to "${viewW}x$viewH",
            "scale" to scale,
            "embed" to mapEmbed.diagnosticSummary(),
        )
        mapEmbed.prewarm(viewW, viewH)
    }

    /** Activity.onStop：离开桌面（其他应用前台）时挂出常驻 Dock 悬浮窗。 */
    fun onLauncherStopped() {
        hostForeground = false
        stopMediaTicker()
        Logx.i(
            LogTags.APP, "桌面退到后台",
            "page" to page,
            "embed" to mapEmbed.diagnosticSummary(),
            "rightEmbed" to rightEmbed.diagnosticSummary(),
        )
        mapEmbed.onHostStopped()
        rightEmbed.onHostStopped()
        syncLocalDockVisibility()
    }

    /** Activity.onDestroy：清理悬浮窗，避免窗口泄漏。 */
    fun onLauncherDestroyed() {
        hostForeground = false
        stopMediaTicker()
        releaseDock()
    }

    private fun checkAutoTheme() {
        if (prefs.themeMode != Themes.MODE_AUTO) return
        val now = prefs.nightMode
        if (now == appliedNight) {
            (overlay as? SettingsCenter)?.invalidate()
            return
        }
        appliedNight = now
        applyCardStyle(refreshGlass = false)
        applyWallpaper()
        refreshAll()
        (overlay as? SettingsCenter)?.invalidate()
        Logx.i(LogTags.SYS, "自动主题切换", "night" to now, "source" to prefs.themeAutoSource, "minute" to Themes.minuteNow())
    }

    // ---------------------------------------------------------------- 底部 Dock 常驻悬浮窗（参考嘟嘟会员底座）

    private fun createOverlayDock(screen: Context, id: Int): DockBarView = DockBarView(screen, state).apply {
        fun onDesktop() = hostResumed && id == this@LauncherView.display?.displayId &&
            (!nemuTabs || this@LauncherView.hasWindowFocus() || page == PAGE_NAV)
        fun onFront(action: () -> Unit) {
            if (onDesktop()) action() else {
                pendingAfterLauncherFront = action
                bringLauncherFront()
            }
        }

        collapsed = prefs.dockCollapsed
        onCollapseToggle = { toggleDockCollapsed() }
        onSplitToggle = {
            if (onDesktop()) togglePage()
            else onFront { openSplit(userEntry = true) }
        }
        onBack = { if (onDesktop()) handleBack() else injectGlobalBack() }
        onHome = {
            if (onDesktop()) {
                closeOverlay(immediate = true)
                showPage(PAGE_SCENE)
            } else bringLauncherFront()
        }
        onDrawer = { onFront { openDrawer() } }
        onRecents = { onFront { openRecents() } }
        on360 = { toggleCam360() }
        onMediaTap = { onFront { dock.onMediaTap?.invoke() } }
        onPrev = { prevTrack() }
        onPlayPause = { togglePlay() }
        onNext = { nextTrack() }
        onPower = {
            state.climate = state.climate.togglePower()
            invalidateClimate()
        }
        onTemp = { driver, delta ->
            state.climate = state.climate.adjustTemp(driver, delta)
            invalidateClimate()
        }
        onClimate = { onFront { openClimate() } }
        onDefrost = {
            state.climate = state.climate.toggleDefrostFront()
            invalidateClimate()
        }
    }

    private fun claimDock() {
        if (dockOwner !== this) {
            dockOwner?.releaseDock()
            dockOwner = this
        }
        syncPersistentDock()
    }

    private fun releaseDock() {
        if (dockOwner === this) {
            setDockReady(false)
            dockOwner = null
        }
        handler.removeCallbacks(syncTabDock)
        dockWindows.keys.toList().forEach { removeDock(it) }
        dockRetryAt.clear()
        pendingTab = false
    }

    private fun removeDock(id: Int) {
        dockRetryAt.remove(id)
        val view = dockWindows.remove(id) ?: return
        if (view.parent != null) runCatching {
            view.context.getSystemService(WindowManager::class.java).removeViewImmediate(view)
        }
        Logx.i(LogTags.SYS, "底部 Dock 移除", "display" to id)
    }

    private fun syncLocalDockVisibility() {
        val window = dockWindows[display?.displayId]
        val covered = hostResumed && settingsLayer != null
        if (dockOwner === this) setDockReady(window?.parent != null && !prefs.dockCollapsed && !covered)
        window?.visibility = if (covered) View.INVISIBLE else View.VISIBLE
        dock.visibility = if (covered || window?.parent == null) View.VISIBLE else View.INVISIBLE
    }

    // 仅 MuMu 查询独立应用屏。空闲 HDMI、私有屏和分屏 VirtualDisplay 不新建窗口。
    @Suppress("DEPRECATION")
    private fun tabScreens(): Set<Int> = runCatching {
        val tasks = context.getSystemService(android.app.ActivityManager::class.java).getRunningTasks(32)
        val field = android.app.ActivityManager.RunningTaskInfo::class.java.getField("displayId")
        tasks.mapNotNullTo(mutableSetOf()) { task ->
            val top = task.topActivity ?: return@mapNotNullTo null
            if (top.packageName == context.packageName) null else field.getInt(task)
        }
    }.getOrDefault(emptySet())

    private fun syncPersistentDock() {
        if (dockOwner !== this) return
        val home = display ?: return
        val enabled = prefs.persistentDock
        val tabs = if (nemuTabs && enabled) runCatching {
            val type = Display::class.java.getMethod("getType")
            displays.displays.filter { it.displayId != home.displayId &&
                it.flags and Display.FLAG_PRIVATE == 0 && type.invoke(it) == 2 }
                .mapTo(mutableSetOf()) { it.displayId }
        }.getOrDefault(emptySet()) else emptySet()
        val targets = dockTargets(enabled, home.displayId, tabs, dockWindows.keys, ::tabScreens)
        pendingTab = !targets.containsAll(tabs)
        (dockWindows.keys + dockRetryAt.keys).filterNot { it in targets }.forEach { removeDock(it) }
        for (id in targets) displays.getDisplay(id)?.let { syncDockWindow(it) }
        syncLocalDockVisibility()
    }

    private fun syncDockWindow(screen: Display) {
        val id = screen.displayId
        if (id in dockWindows && dockWindows[id]?.parent == null) removeDock(id)
        if (SystemClock.uptimeMillis() < (dockRetryAt[id] ?: 0L)) return
        val dm = android.util.DisplayMetrics()
        screen.getRealMetrics(dm)
        val scale = Design.scaleFor(dm.widthPixels, dm.heightPixels)
        val collapsed = prefs.dockCollapsed
        if (dockWindows[id]?.isAttachedToWindow == false && dockWindows[id]?.parent == null) removeDock(id)
        val existing = dockWindows[id]
        if (existing == null && !canShowDock()) return
        val view = existing ?: createOverlayDock(context.applicationContext.createDisplayContext(screen), id)
        val wm = view.context.getSystemService(WindowManager::class.java)
        val lp = view.layoutParams as? WindowManager.LayoutParams
        if (lp != null && view.designScale == scale && view.collapsed == collapsed &&
            (!collapsed || lp.x == (dm.widthPixels - lp.width).coerceAtLeast(0))) return
        view.designScale = scale
        view.splitActive = page == PAGE_NAV
        view.collapsed = collapsed
        view.windowOffsetX = if (collapsed) DockBarView.COLLAPSED_SLICE_LEFT else 0f
        if (lp != null) {
            runCatching {
                wm.updateViewLayout(view, overlayDockParams(dm.widthPixels, scale, lp.type, collapsed))
            }.onFailure {
                removeDock(id)
                syncLocalDockVisibility()
                dockRetryAt[id] = SystemClock.uptimeMillis() + 200L
                handler.postDelayed(syncTabDock, 220L)
            }
            return
        }
        var lastError: Throwable? = null
        for (type in overlayWindowTypes()) {
            try {
                wm.addView(view, overlayDockParams(dm.widthPixels, scale, type, collapsed))
            } catch (e: RuntimeException) {
                lastError = e
                continue
            }
            dockWindows[id] = view
            dockRetryAt.remove(id)
            Logx.i(LogTags.SYS, "底部 Dock 悬浮窗已显示", "display" to id, "type" to type, "scale" to scale)
            return
        }
        val firstFailure = id !in dockRetryAt
        dockRetryAt[id] = SystemClock.uptimeMillis() + if (firstFailure) 200L else 5000L
        if (firstFailure) handler.postDelayed(syncTabDock, 220L)
        if (!overlayDockWarned) {
            overlayDockWarned = true
            Logx.w(LogTags.SYS, "底部 Dock 悬浮窗显示失败", "display" to id, "reason" to lastError?.message)
        }
    }

    private fun overlayDockParams(screenW: Int, scale: Float, type: Int, collapsed: Boolean): WindowManager.LayoutParams {
        val height = (DockBarView.HEIGHT * scale).toInt().coerceAtLeast(1)
        val width = if (collapsed) {
            (DockBarView.COLLAPSED_SLICE_W * scale).toInt().coerceAtLeast(1)
        } else {
            WindowManager.LayoutParams.MATCH_PARENT
        }
        return WindowManager.LayoutParams(
            width,
            height,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            x = if (collapsed) (screenW - width).coerceAtLeast(0) else 0
            y = 0
            windowAnimations = 0
            title = "E03 底部状态栏"
        }
    }

    /** 最右侧收起按钮：完整 Dock ↔ 右下角小胶囊把手，桌面内与常驻悬浮窗同步并持久化。 */
    private fun toggleDockCollapsed() {
        val next = !prefs.dockCollapsed
        prefs.dockCollapsed = next
        dock.collapsed = next
        dock.invalidate()
        syncPersistentDock()
        Logx.i(LogTags.SYS, "底部状态栏收起状态切换", "collapsed" to next)
    }

    private fun canShowDock() = context.checkSelfPermission("android.permission.INTERNAL_SYSTEM_WINDOW") ==
        android.content.pm.PackageManager.PERMISSION_GRANTED || android.provider.Settings.canDrawOverlays(context)

    /**
     * 悬浮窗类型：system 包优先 TYPE_SYSTEM_ERROR(2010) + INTERNAL_SYSTEM_WINDOW（高于普通应用与导航栏，层级最高且可交互）；
     * 普通包/未授权回退 TYPE_APPLICATION_OVERLAY(2038)。TYPE_SYSTEM_OVERLAY(2006) 会被系统强制 NOT_TOUCHABLE，不用于可点击 Dock。
     */
    private fun overlayWindowTypes(): List<Int> {
        val internal = runCatching {
            context.checkSelfPermission("android.permission.INTERNAL_SYSTEM_WINDOW") == android.content.pm.PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return if (internal) {
            listOf(2010 /* TYPE_SYSTEM_ERROR */, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        } else {
            listOf(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY)
        }
    }

    private fun bringLauncherFront() {
        val intent = MainActivity.homeIntent(context).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        if (runCatching { context.startActivity(intent) }.isFailure) {
            runCatching {
                val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(home)
            }
        }
    }

    /** 悬浮 Dock 的返回键：对当前前台应用注入全局 KEYCODE_BACK。 */
    private fun injectGlobalBack() {
        val ok = runCatching {
            val im = Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)
            val m = im.javaClass.methods.firstOrNull { it.name == "injectInputEvent" && it.parameterTypes.size == 2 } ?: return@runCatching false
            val now = SystemClock.uptimeMillis()
            val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0)
            val up = KeyEvent(now, now + 30, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0)
            m.isAccessible = true
            m.invoke(im, down, 0)
            m.invoke(im, up, 0)
            true
        }.getOrDefault(false)
        if (!ok) runCatching { Runtime.getRuntime().exec(arrayOf("input", "keyevent", "4")) }
    }

    /** Activity.onNewIntent（HOME 键拉起）调用：关浮层、回场景页。 */
    fun onHomeIntent() {
        closeOverlay()
        showPage(PAGE_SCENE)
    }

    private fun applyUiPrefs() {
        if (state.showDockBack != prefs.showDockBack) {
            state.showDockBack = prefs.showDockBack
            if (::dock.isInitialized) dock.invalidate()
            dockWindows.values.forEach { it.invalidate() }
        }
        scene.lyricEnabled = prefs.sceneLyricEnabled
        scene.lyricScale = prefs.sceneLyricScalePct / 100f
    }

    private var dockReady = false

    private fun setDockReady(ready: Boolean) {
        if (dockReady == ready) return
        dockReady = ready
        (context as? MainActivity)?.setDockReady(ready)
        applySystemPolicy()
    }

    private fun applySystemPolicy(): Boolean {
        return SystemPolicy.apply(context, prefs.hideStatus, prefs.hideDock || (prefs.persistentDock && dockReady))
    }

    private fun applyCardStyle(refreshGlass: Boolean = true) {
        appliedNight = prefs.nightMode
        val base = Themes.withAccent(Palettes.of(appliedNight), prefs.accentColor)
        Skin.pal = CardStyle.apply(base, prefs.cardColor, prefs.cardOpacity, prefs.cardRadius)
        CardStyle.applyRadius(prefs.cardRadius)
        Skin.glass = prefs.glassTheme
        dockWindows.values.forEach { it.invalidate() }
        if (refreshGlass) GlassBackdrop.update(context, prefs, appliedNight, Skin.glass, background.videoActive)
    }

    /** 按壁纸库生效条目切换：动图 / 视频 / 照片（[WallpaperLibrary.active]），未选中或文件丢失回退预设风景。 */
    private fun applyWallpaper() {
        val night = prefs.nightMode
        prefs.activateWallpaper(night)
        var active = WallpaperLibrary.active(context, prefs)
        if (prefs.wallpaperLibraryId.isNotEmpty() && active == null) {
            val available = WallpaperLibrary.items(context).mapTo(hashSetOf()) { it.id }
            prefs.saveWallpapers(prefs.wallpaperEntries().filterKeys { it.startsWith("preset_") || it in available })
            prefs.activateWallpaper(night)
            active = WallpaperLibrary.active(context, prefs)
        }
        val gifFile = active?.takeIf { it.kind == WallpaperLibrary.Kind.GIF }?.file
        val videoFile = active?.takeIf { it.kind == WallpaperLibrary.Kind.VIDEO }?.file
        if (gifFile != null) {
            stopVideoWallpaper()
            background.videoActive = false
            background.invalidate()
            showGifWallpaper(gifFile)
        } else {
            stopGifWallpaper()
            if (videoFile != null && videoFile.absolutePath != videoFailedFor) {
                background.videoActive = true
                background.invalidate()
                playVideoWallpaper(videoFile)
            } else {
                background.videoActive = false
                stopVideoWallpaper()
                background.invalidate()
            }
        }
        GlassBackdrop.update(context, prefs, night, prefs.glassTheme, background.videoActive)
        scene.invalidate()
        nav.invalidate()
        (overlay as? SettingsCenter)?.invalidate()
    }

    private fun showGifWallpaper(file: File) {
        val path = file.absolutePath
        if (currentGifPath == path && gifView.visibility == View.VISIBLE) return
        val drawable = runCatching { ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) }.getOrNull()
        if (drawable == null) {
            Logx.w(LogTags.SETTING, "GIF 壁纸解码失败", "path" to path)
            stopGifWallpaper()
            return
        }
        currentGifPath = path
        gifView.setImageDrawable(drawable)
        gifView.visibility = View.VISIBLE
        if (drawable is AnimatedImageDrawable) {
            runCatching {
                drawable.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
                drawable.start()
            }
        }
    }

    private fun stopGifWallpaper() {
        val drawable = gifView.drawable
        if (drawable is AnimatedImageDrawable) runCatching { drawable.stop() }
        if (currentGifPath != null || gifView.visibility == View.VISIBLE) {
            gifView.setImageDrawable(null)
            gifView.visibility = View.GONE
            currentGifPath = null
        }
    }

    private fun playVideoWallpaper(file: File) {
        val path = file.absolutePath
        if (currentVideoPath == path && videoView.isPlaying) return
        currentVideoPath = path
        videoView.visibility = View.VISIBLE
        videoView.setOnPreparedListener { mp ->
            mp.isLooping = true
            mp.setVolume(0f, 0f)
            mp.start()
        }
        videoView.setOnCompletionListener { mp ->
            runCatching { mp.seekTo(0); mp.start() }
        }
        videoView.setOnErrorListener { _, what, extra ->
            Logx.w(LogTags.SETTING, "视频壁纸播放失败", "path" to path, "what" to what, "extra" to extra)
            videoFailedFor = path
            currentVideoPath = null
            videoView.visibility = View.GONE
            background.videoActive = false
            background.invalidate()
            GlassBackdrop.update(context, prefs, appliedNight, prefs.glassTheme, black = false)
            true
        }
        runCatching { videoView.setVideoPath(path) }
    }

    private fun stopVideoWallpaper() {
        if (currentVideoPath != null || videoView.visibility == View.VISIBLE) {
            runCatching { videoView.stopPlayback() }
            videoView.visibility = View.GONE
            currentVideoPath = null
        }
    }

    private fun checkWallpaperCarousel() {
        val enabled = prefs.wallpaperCarousel
        val video = background.videoActive || currentGifPath != null
        val now = SystemClock.uptimeMillis()
        if (!enabled || video || !hostForeground || (nemuTabs && !hasWindowFocus())) {
            carouselSwitchedAt = now
            return
        }
        val elapsed = now - carouselSwitchedAt
        if (!WallpaperCarousel.shouldSwitch(true, elapsed, prefs.wallpaperCarouselIntervalSec, false)) return
        carouselSwitchedAt = now
        moveWallpaper(1, staticOnly = true)
    }

    private fun switchWallpaperBySwipe(step: Int) = moveWallpaper(step, staticOnly = false)

    private fun moveWallpaper(step: Int, staticOnly: Boolean) {
        val night = prefs.nightMode
        val choices = prefs.wallpaperChoices(night).filter {
            !staticOnly || it.startsWith("preset_") || WallpaperLibrary.kindOfName(it) == WallpaperLibrary.Kind.IMAGE
        }
        if (choices.size < 2) return
        val current = choices.indexOf(prefs.currentWallpaperKey())
        val next = if (current < 0) 0 else (current + step + choices.size) % choices.size
        prefs.activateWallpaper(night, choices[next])
        carouselSwitchedAt = SystemClock.uptimeMillis()
        applyWallpaper()
        refreshAll()
    }

    private fun toggleCam360() {
        if (!VehicleBridge.isReal) {
            toast("未检测到原车 360 环影")
            return
        }
        val willOpen = !VehicleBridge.is360On
        if (!willOpen && !VehicleBridge.dockOpened360) return toast("环影由其他入口开启")
        if (!VehicleBridge.set360(willOpen, fromDock = true)) {
            toast("原车 360 切换失败")
            return
        }
        if (willOpen && prefs.camera360KeyView >= 0) {
            VehicleBridge.schedule360View(prefs.camera360KeyView, prefs.camera360DelayMs)
        }
    }

    /** Activity.onBackPressed 或 Dock 返回键调用：先关浮层，再回场景页；已在场景页则不做任何事（不退出桌面）。 */
    fun onBack() = handleBack()

    private fun handleBack() {
        val current = overlay
        if (current != null) {
            when (current) {
                is FuelPage -> current.close()
                is FuelEntryPage -> current.close()
                is AppManagerPage -> {
                    closeOverlay(immediate = true)
                    openSettings(initialKey = "apps")
                }
                is AutoStartPage -> {
                    closeOverlay(immediate = true)
                    openSettings(initialKey = "autostart")
                }
                is BootAppsPage -> {
                    closeOverlay(immediate = true)
                    openSettings(initialKey = "boot")
                }
                else -> closeOverlay()
            }
        } else if (page != PAGE_SCENE) {
            showPage(PAGE_SCENE)
        }
    }

    // ---------------------------------------------------------------- 页面与浮层

    private fun pageView(index: Int): View = when (index) {
        PAGE_NAV -> nav
        else -> scene
    }

    private fun showPage(target: Int, userEntry: Boolean = false) {
        val next = ((target % PAGE_COUNT) + PAGE_COUNT) % PAGE_COUNT
        if (next == page) {
            // 悬浮 Dock 从全屏应用返回时，桌面可能仍停在分屏页。
            if (next == PAGE_NAV) prepareSplit(userEntry)
            return
        }
        Logx.i(
            LogTags.APP,
            "页面切换",
            "from" to page,
            "to" to next,
            "hostForeground" to hostForeground,
            "overlay" to (overlay != null),
            "embed" to mapEmbed.diagnosticSummary(),
            "rightEmbed" to rightEmbed.diagnosticSummary(),
        )
        val outgoing = pageView(page)
        val incoming = pageView(next)
        val step = if (next > page) 1 else -1

        outgoing.animate().cancel()
        outgoing.alpha = 1f
        outgoing.translationX = 0f
        outgoing.visibility = View.INVISIBLE

        page = next
        if (next != PAGE_SCENE && scene.quickEditing) scene.quickEditing = false
        // 右侧分屏隔离：仅进入第二页才按配置启动；离开第二页只断开输出，保留任务
        if (next == PAGE_NAV) prepareSplit(userEntry) else deactivateRightPane()
        syncMapEmbedVisibility()
        dock.splitActive = next == PAGE_NAV
        dock.invalidate()
        dockWindows.values.forEach {
            it.splitActive = next == PAGE_NAV
            it.invalidate()
        }
        incoming.animate().cancel()
        incoming.visibility = View.VISIBLE
        incoming.alpha = 0f
        incoming.translationX = 56f * step
        incoming.animate().alpha(1f).translationX(0f).setDuration(180L).start()

        dots.index = next
        scheduleMediaTicker()
    }

    private fun togglePage() {
        showPage(if (page == PAGE_NAV) PAGE_SCENE else PAGE_NAV, userEntry = true)
    }

    private fun showOverlay(view: View, settings: Boolean = false) {
        closeOverlay(immediate = true)
        overlay = view
        settingsLayer = if (settings || view is SettingsCenter || view is WallpaperPickerPage ||
            view is AppManagerPage || view is AutoStartPage || view is BootAppsPage) view else null
        syncLocalDockVisibility()
        Logx.i(LogTags.APP, "打开浮层", "view" to view.javaClass.simpleName, "page" to page)
        addChild(view, 0, 0, Design.W, Design.H)
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(160L).start()
        stopMediaTicker()
    }

    private fun closeOverlay(immediate: Boolean = false) {
        val view = overlay ?: return
        overlay = null
        scheduleMediaTicker()
        Logx.i(LogTags.APP, "关闭浮层", "view" to view.javaClass.simpleName, "page" to page, "immediate" to immediate)
        view.animate().cancel()
        fun removeLayer() {
            content.removeView(view)
            if (settingsLayer === view) {
                settingsLayer = null
                syncLocalDockVisibility()
            }
            if (page == PAGE_NAV) {
                mapEmbed.post { mapEmbed.ensureAlive() }
                if (rightPanelActive) rightEmbed.post { rightEmbed.ensureAlive() }
            }
        }
        if (immediate) removeLayer()
        else view.animate().alpha(0f).setDuration(120L).withEndAction { removeLayer() }.start()
    }

    /** 每次都重新查询 PackageManager：新下载安装的应用无需重启桌面即可出现在抽屉/选择器/快捷卡。 */
    private fun installedApps(): List<InstalledApp> = InstalledApps.query(context)

    /** 首页左下快捷应用卡：读取持久化配置（未配置过时用已安装应用前 4 个兜底）。 */
    private fun refreshSceneQuickApps(all: List<InstalledApp> = installedApps()) {
        val pkgs = if (prefs.sceneQuickAppsConfigured) {
            prefs.sceneQuickApps
        } else {
            List(4) { all.getOrNull(it)?.pkg ?: "" }
        }
        scene.quickApps = pkgs.map { pkg -> if (pkg.isBlank()) null else all.firstOrNull { it.pkg == pkg } }
        scene.invalidate()
    }

    /** 首次编辑前把当前显示的默认 4 格写入偏好，避免只保存其中一格导致其它格变空。 */
    private fun ensureQuickAppsSaved() {
        if (prefs.sceneQuickAppsConfigured) return
        val all = installedApps()
        prefs.sceneQuickApps = List(4) { all.getOrNull(it)?.pkg ?: "" }
    }

    // ---------------------------------------------------------------- 分屏应用 & 音乐来源选择

    /** 按偏好解析分屏应用并配置内嵌视图；失败/未选应用时由 NavPage 显示占位，不黑屏。 */
    private fun refreshSplitTarget(restart: Boolean = false, reclaim: Boolean = false) {
        val pref = prefs.splitAppPkg
        val pkg = SplitScreen.resolvePackage(context, pref)
        // 左右不可同时内嵌同一个应用：左侧优先，右侧自动回到音乐卡
        if (pkg != null && prefs.rightPanelPkg.trim() == pkg) {
            prefs.rightPanelPkg = ""
            toast("「${SplitScreen.label(context, pkg)}」已用于左侧分屏，右侧恢复音乐卡")
            Logx.i(LogTags.NAV_UI, "左右分屏应用冲突，右侧恢复音乐卡", "pkg" to pkg)
            refreshRightPanelTarget()
        }
        val explicitMissing = pref.isNotBlank() && !SplitScreen.isOff(pref) && pkg == null
        val label = when {
            pkg != null -> SplitScreen.label(context, pkg)
            explicitMissing -> SplitScreen.label(context, pref).ifEmpty { pref }
            else -> ""
        }
        nav.splitConfigured = pkg != null || explicitMissing
        nav.splitAppLabel = label
        cancelSplitLoading(false)
        // 热重接不在这里计时：输出面重挂后 MapEmbed 的 onLoading 才开始等待新首帧。
        if (!restart || !leftFrameReady || pkg == null) {
            nav.mapEmbedded = false
            leftFrameReady = false
        }
        nav.splitFailed = explicitMissing
        nav.splitOccupied = false
        nav.splitFailReason = if (explicitMissing) "未找到所选分屏应用：$label" else ""
        nav.invalidate()
        if (!leftFrameReady) mapEmbed.alpha = LOADING_ALPHA
        if (pkg != null) {
            mapEmbed.setTarget(pkg, restart, reclaim)
            if (mapEmbed.failed) {
                nav.splitFailed = true
                nav.splitFailReason = mapEmbed.failReason
            }
            mapEmbed.visibility = if (page == PAGE_NAV && mapEmbed.available && !mapEmbed.failed) View.VISIBLE else View.GONE
            if (!leftFrameReady) mapEmbed.alpha = LOADING_ALPHA
        } else {
            mapEmbed.setTarget(null, true)
            mapEmbed.visibility = View.GONE
        }
        Logx.i(
            LogTags.NAV_UI,
            "分屏应用配置",
            "pref" to pref.ifEmpty { "auto" },
            "pkg" to (pkg ?: "none"),
            "label" to label,
            "missing" to explicitMissing,
            "rightPkg" to prefs.rightPanelPkg.ifEmpty { "none" },
        )
    }

    /**
     * 右侧面板：空偏好 = 默认音乐卡；非空 = 第二个内嵌应用（如哔哩哔哩），与左侧同包时自动退回音乐卡。
     * 隔离约束：仅第二页才启动右侧虚拟屏，首页/开机只同步卡片状态、绝不建屏拉起应用。
     */
    private fun refreshRightPanelTarget(restart: Boolean = false, reclaim: Boolean = false) {
        var pref = prefs.rightPanelPkg.trim()
        val leftPkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg)
        if (pref.isNotEmpty() && pref == leftPkg) {
            prefs.rightPanelPkg = ""
            pref = ""
            toast("「${SplitScreen.label(context, leftPkg)}」已用于左侧分屏，右侧恢复音乐卡")
            Logx.i(LogTags.NAV_UI, "右侧应用与左侧分屏冲突，恢复音乐卡", "pkg" to leftPkg)
        }
        if (pref.isEmpty()) {
            nav.rightAppPkg = ""
            nav.rightAppLabel = ""
            nav.rightAppIcon = null
            cancelSplitLoading(true)
            nav.rightEmbedded = false
            rightFrameReady = false
            nav.rightFailed = false
            nav.rightOccupied = false
            nav.rightFailReason = ""
            nav.invalidate()
            rightPanelActive = false
            rightEmbed.alpha = LOADING_ALPHA
            if (rightEmbed.available || rightEmbed.failed) rightEmbed.setTarget(null, true)
            rightEmbed.visibility = View.GONE
            Logx.i(LogTags.NAV_UI, "右侧面板配置", "mode" to "music", "pkg" to "none")
            return
        }
        val installed = runCatching { context.packageManager.getPackageInfo(pref, 0) }.isSuccess
        if (installed && !restart && nav.rightAppPkg == pref && rightEmbed.available && !rightEmbed.failed) {
            rightPanelActive = page == PAGE_NAV
            syncMapEmbedVisibility()
            return
        }
        val label = SplitScreen.label(context, pref)
        nav.rightAppPkg = pref
        nav.rightAppLabel = label
        nav.rightAppIcon = if (installed) runCatching { context.packageManager.getApplicationIcon(pref) }.getOrNull() else null
        cancelSplitLoading(true)
        // 热重接不在这里计时：输出面重挂后 MapEmbed 的 onLoading 才开始等待新首帧。
        if (!restart || !rightFrameReady || !installed) {
            nav.rightEmbedded = false
            rightFrameReady = false
        }
        nav.rightOccupied = false
        nav.rightFailReason = ""
        if (!installed) {
            nav.rightFailed = true
            rightPanelActive = false
            rightEmbed.alpha = LOADING_ALPHA
            if (rightEmbed.available || rightEmbed.failed) rightEmbed.setTarget(null, true)
            rightEmbed.visibility = View.GONE
            nav.invalidate()
            Logx.i(LogTags.NAV_UI, "右侧面板配置", "mode" to "app", "pkg" to pref, "label" to label, "missing" to true)
            return
        }
        nav.rightFailed = false
        nav.invalidate()
        if (page != PAGE_NAV) {
            // 不在第二页：仅登记卡片状态，不创建虚拟屏（避免开机/首页拉起右侧应用）
            rightPanelActive = false
            if (!rightFrameReady) rightEmbed.alpha = LOADING_ALPHA
            if (rightEmbed.available || rightEmbed.failed) rightEmbed.setTarget(null, true)
            rightEmbed.visibility = View.GONE
            Logx.i(LogTags.NAV_UI, "右侧面板配置", "mode" to "app", "pkg" to pref, "label" to label, "deferred" to true)
            return
        }
        rightPanelActive = true
        if (!rightFrameReady) rightEmbed.alpha = LOADING_ALPHA
        rightEmbed.setTarget(pref, restart, reclaim)
        if (rightEmbed.failed) {
            nav.rightFailed = true
            nav.rightOccupied = rightEmbed.occupied
            nav.rightFailReason = rightEmbed.failReason
        }
        val show = page == PAGE_NAV && rightEmbed.available && !rightEmbed.failed
        rightEmbed.visibility = if (show) View.VISIBLE else View.GONE
        if (!rightFrameReady) rightEmbed.alpha = LOADING_ALPHA
        Logx.i(
            LogTags.NAV_UI,
            "右侧面板配置",
            "mode" to "app",
            "pkg" to pref,
            "label" to label,
            "available" to rightEmbed.available,
            "failed" to rightEmbed.failed,
            "embed" to rightEmbed.diagnosticSummary(),
        )
    }

    /** 离开第二页时由 MapEmbed 断开输出，下次进入复用同一任务。 */
    private fun deactivateRightPane() {
        if (!rightPanelActive && !rightEmbed.available && !rightEmbed.failed) return
        rightPanelActive = false
        cancelSplitLoading(true)
        if (!rightFrameReady) {
            nav.rightEmbedded = false
            rightFrameReady = false
        }
        nav.rightFailed = false
        nav.rightFailReason = ""
        if (!rightFrameReady) rightEmbed.alpha = LOADING_ALPHA
        rightEmbed.visibility = View.GONE
        nav.invalidate()
        Logx.i(LogTags.NAV_UI, "离开第二页暂停右侧输出", "pkg" to prefs.rightPanelPkg.ifEmpty { "none" })
    }

    /** 只切换内嵌分屏视图可见性：加载中保持透明（露出占位），出帧后 [MapEmbed.onReady] 把 alpha 置 1。 */
    private fun syncMapEmbedVisibility() {
        val show = page == PAGE_NAV && mapEmbed.available && !mapEmbed.failed
        mapEmbed.visibility = if (show) View.VISIBLE else View.GONE
        mapEmbed.alpha = if (show && nav.mapEmbedded) 1f else LOADING_ALPHA
        val showRight = page == PAGE_NAV && rightEmbed.available && !rightEmbed.failed
        rightEmbed.visibility = if (showRight) View.VISIBLE else View.GONE
        rightEmbed.alpha = if (showRight && nav.rightEmbedded) 1f else LOADING_ALPHA
    }

    private fun reloadSplitApp() {
        refreshSplitTarget(restart = true)
        refreshRightPanelTarget(restart = true)
    }

    /** 选择分屏应用（复用全部应用选择器）；[fromSettings] 为 true 时选完后回到设置页。 */
    private fun openSplitAppPicker(fromSettings: Boolean) {
        val apps = installedApps().filter { it.pkg != context.packageName }
        showOverlay(
            DrawerPage(
                context,
                apps,
                onOpenApp = {},
                onClose = {
                    closeOverlay(immediate = true)
                    if (fromSettings) openSettings(initialKey = "dualpip")
                },
                pickTitle = "选择分屏应用",
                showClear = true,
                clearLabel = "自动（高德）",
                onPick = { app ->
                    closeOverlay(immediate = true)
                    prefs.splitAppPkg = app?.pkg ?: SplitScreen.AUTO
                    refreshSplitTarget(restart = true, reclaim = !fromSettings && page == PAGE_NAV && app != null)
                    toast(if (app == null) "分屏应用：自动（优先高德）" else "分屏应用已设为：${app.label}")
                    if (fromSettings) openSettings(initialKey = "dualpip")
                },
            ),
            settings = fromSettings,
        )
    }

    /** 选择右侧内嵌应用（排除本桌面与当前左侧分屏应用）；选「音乐卡（默认）」恢复音乐卡。 */
    private fun openRightAppPicker(fromSettings: Boolean) {
        val leftPkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg)
        val apps = installedApps().filter { it.pkg != context.packageName && it.pkg != leftPkg }
        showOverlay(
            DrawerPage(
                context,
                apps,
                onOpenApp = {},
                onClose = {
                    closeOverlay(immediate = true)
                    if (fromSettings) openSettings(initialKey = "dualpip")
                },
                pickTitle = "选择右侧应用",
                showClear = true,
                clearLabel = "音乐卡（默认）",
                onPick = { app ->
                    closeOverlay(immediate = true)
                    if (app == null) {
                        prefs.rightPanelPkg = ""
                        refreshRightPanelTarget()
                        toast("右侧已恢复音乐卡")
                    } else {
                        prefs.rightPanelPkg = app.pkg
                        refreshRightPanelTarget(restart = true, reclaim = !fromSettings && page == PAGE_NAV)
                        toast("右侧应用已设为：${app.label}")
                    }
                    if (fromSettings) openSettings(initialKey = "dualpip")
                },
            ),
            settings = fromSettings,
        )
    }

    /** 右侧应用模式头栏「音乐」：关闭右侧内嵌应用，恢复默认音乐卡。 */
    private fun clearRightPanel() {
        if (prefs.rightPanelPkg.isBlank()) return
        prefs.rightPanelPkg = ""
        refreshRightPanelTarget()
        toast("右侧已恢复音乐卡")
    }

    /** 右侧应用失败占位主按钮：未安装 → 重新选择；普通签名包 → 全屏打开；占用 → 回收重试；其它 → 重试。 */
    private fun retryRightPanel() {
        val pkg = prefs.rightPanelPkg.trim()
        if (pkg.isEmpty()) return
        val missing = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isFailure
        if (missing) {
            openRightAppPicker(fromSettings = false)
            return
        }
        if (!MapEmbed.canSplitRight(context)) {
            if (!launchFullScreen(pkg, "右侧应用")) toast("无法全屏打开「${SplitScreen.label(context, pkg)}」")
            return
        }
        refreshRightPanelTarget(restart = true, reclaim = nav.rightOccupied)
    }

    /** 普通签名包无法启动虚拟屏时，把应用退回主屏全屏打开。 */
    private fun launchFullScreen(pkg: String, source: String): Boolean {
        val launch = runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull() ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val ok = runCatching { context.startActivity(launch) }.isSuccess
        if (ok) Logx.i(LogTags.NAV_UI, "分屏不可用，改为全屏打开", "source" to source, "pkg" to pkg)
        return ok
    }

    /** 首页 / 分屏页音乐卡的「来源 ⌄」：直接弹出来源/播放器选择器，选中即切换并拉起已安装播放器。 */
    private fun showMusicSourcePicker() {
        if (overlay != null) return
        showOverlay(
            MusicSourcePickerPage(
                context = context,
                currentId = if (state.media.real && state.media.hasTrack) state.media.sourceId else prefs.musicSource,
                opacity = prefs.dialogOpacity,
                onPick = { source ->
                    val launch = MediaSources.launchIntent(context, source)
                    val canLaunch = launch != null
                    prefs.musicSource = source.id
                    prefs.defaultMusicSource = source.id
                    mediaBridge.selectSource(context, source.id, launch = canLaunch && !openInSplit(launch?.component?.packageName.orEmpty()))
                    toast(
                        when {
                            canLaunch -> "已切换音乐来源：${source.label}"
                            source.packages.isNotEmpty() -> "已切换来源：${source.label}（未安装）"
                            else -> "已切换来源：${source.label}"
                        },
                    )
                    closeOverlay(immediate = true)
                    invalidateMedia()
                    refreshAll()
                },
                onClose = { closeOverlay() },
            ),
        )
    }

    /** 高德冷启动、建屏中和已有任务都走同一入口，避免主屏与分屏争用。 */
    private fun openInSplit(pkg: String, userEntry: Boolean = false): Boolean {
        // 普通 debug/release 包没有平台签名权限，无法把应用启动到虚拟屏；应用入口退回普通全屏启动
        if (!MapEmbed.canSplit(context)) return false
        if (pkg.isNotBlank() && pkg == prefs.rightPanelPkg && MapEmbed.canSplitRight(context)) {
            openSplit(userEntry)
            return true
        }
        val splitPkg = SplitScreen.resolvePackage(context, prefs.splitAppPkg) ?: return false
        val running = pkg == splitPkg && !SplitScreen.onDemand(pkg) && mapEmbed.isEmbeddedRunning(pkg)
        if (!SplitScreen.openInSplit(pkg, splitPkg, running)) return false
        Logx.i(
            LogTags.NAV_UI,
            "桌面入口打开分屏",
            "pkg" to pkg,
            "embed" to mapEmbed.diagnosticSummary(),
        )
        openSplit(userEntry)
        return true
    }

    /** 自动任务和媒体入口不取得主屏任务回收权限。 */
    fun openSplit(userEntry: Boolean = false) {
        closeOverlay(immediate = true)
        showPage(PAGE_NAV, userEntry)
    }

    private fun prepareSplit(userEntry: Boolean) {
        if (userEntry || mapEmbed.failed || !mapEmbed.available) {
            refreshSplitTarget(restart = true, reclaim = userEntry)
        }
        refreshRightPanelTarget(restart = userEntry || rightEmbed.failed, reclaim = userEntry)
    }

    private fun openDrawer() {
        if (overlay is DrawerPage) { closeOverlay(); return }
        if (overlay != null) return
        val apps = installedApps()
        showOverlay(
            DrawerPage(
                context,
                apps,
                onOpenApp = { app ->
                    if (!openInSplit(app.pkg, userEntry = true)) {
                        closeOverlay(immediate = true)
                        if (!InstalledApps.launch(context, app)) toast("无法打开「${app.label}」")
                    }
                },
                onClose = { closeOverlay() },
                onMutated = { onPackagesChanged() },
            ),
        )
    }

    /** 点击首页快捷应用格：打开全部应用选择器替换该格（允许清空）。 */
    private fun openQuickPicker(slot: Int) {
        if (overlay != null) return
        showOverlay(
            DrawerPage(
                context,
                installedApps(),
                onOpenApp = {},
                onClose = { closeOverlay() },
                pickTitle = "选择快捷应用（第 ${slot + 1} 格）",
                showClear = true,
                onPick = { app ->
                    closeOverlay(immediate = true)
                    ensureQuickAppsSaved()
                    if (app == null) {
                        prefs.setSceneQuickSlot(slot, "")
                        toast("已清空第 ${slot + 1} 格")
                    } else {
                        prefs.setSceneQuickSlot(slot, app.pkg)
                        toast("已设为第 ${slot + 1} 格：${app.label}")
                    }
                    refreshSceneQuickApps()
                },
            ),
        )
    }

    /** 第二页拖动分隔条：实时调整左侧地图卡与右侧卡内嵌视图尺寸，松手保存比例并一次性 resize 虚拟屏。 */
    private fun onNavSplitChanged(ratio: Float, final: Boolean) {
        layoutEmbedTo(mapEmbed, nav.mapInnerRect())
        layoutEmbedTo(rightEmbed, nav.mediaEmbedRect())
        val mapRect = nav.mapInnerRect()
        val rightRect = nav.mediaEmbedRect()
        if (final) {
            prefs.navSplitRatio = ratio
            mapEmbed.endPreviewResize()
            rightEmbed.endPreviewResize()
            Logx.i(
                LogTags.NAV_UI, "第二页分屏比例",
                "ratio" to ratio,
                "map" to "${mapRect.width().toInt()}x${mapRect.height().toInt()}",
                "right" to "${rightRect.width().toInt()}x${rightRect.height().toInt()}",
            )
        } else {
            mapEmbed.beginPreviewResize()
            rightEmbed.beginPreviewResize()
        }
    }

    /** 把内嵌视图贴到指定设计坐标矩形（与 [addChild] 一致：top|start + margin）。 */
    private fun layoutEmbedTo(embed: MapEmbed, inner: android.graphics.RectF) {
        val lp = embed.layoutParams as? LayoutParams ?: return
        val l = inner.left.toInt()
        val t = inner.top.toInt()
        val w = inner.width().toInt()
        val h = inner.height().toInt()
        if (lp.leftMargin == l && lp.topMargin == t && lp.width == w && lp.height == h) return
        lp.leftMargin = l
        lp.topMargin = t
        lp.width = w
        lp.height = h
        embed.layoutParams = lp
    }

    private fun seekMedia(positionMs: Long) {
        mediaBridge.seekTo(positionMs)
        val m = state.media
        val tl = m.lyrics
        state.media = if (tl != null) {
            val idx = tl.indexAt(positionMs)
            m.copy(
                positionMs = positionMs,
                lyricIndex = idx,
                lyricWipe = if (idx >= 0) tl.wipeFraction(positionMs, idx, m.track.durationMs) else 0f,
            )
        } else {
            m.copy(positionMs = positionMs)
        }
        mediaAnchorPos = positionMs
        mediaAnchorAt = SystemClock.elapsedRealtime()
        invalidateMedia()
    }

    private fun openRecents() {
        if (overlay is RecentsPage) { closeOverlay(); return }
        if (overlay != null) return
        showOverlay(
            RecentsPage(
                context = context,
                tasks = recentTasks,
                onOpenApp = { app ->
                    if (!openInSplit(app.pkg, userEntry = true)) {
                        closeOverlay(immediate = true)
                        if (!recentTasks.open(app)) toast("无法打开「${app.label}」")
                    }
                },
                onClose = { closeOverlay() },
            ),
        )
    }

    private fun openClimate() {
        // Dock 吹风键二次点击：已打开则收回
        if (overlay is ClimatePage) {
            closeOverlay()
            return
        }
        if (overlay != null) return
        showOverlay(
            ClimatePage(
                context,
                state,
                onChanged = { invalidateClimate() },
                onClose = { closeOverlay() },
            ),
        )
    }

    /** 打开应用管理模块页（从设置中心导航进入，返回时回到设置对应项）。 */
    private fun openAppManager() {
        closeOverlay(immediate = true)
        showOverlay(
            AppManagerPage(context, prefs, onBack = {
                closeOverlay(immediate = true)
                openSettings(initialKey = "apps")
            }),
        )
    }

    /** 打开自启动管理模块页（按 BOOT_COMPLETED 接收器禁止/允许开机自启）。 */
    private fun openAutoStart() {
        closeOverlay(immediate = true)
        showOverlay(
            AutoStartPage(context, prefs, onBack = {
                closeOverlay(immediate = true)
                openSettings(initialKey = "autostart")
            }),
        )
    }

    /** 打开开机启动应用选择页（任意应用，桌面就绪后按顺序拉起）。 */
    private fun openBootApps() {
        closeOverlay(immediate = true)
        showOverlay(
            BootAppsPage(context, prefs, onBack = {
                closeOverlay(immediate = true)
                openSettings(initialKey = "boot")
            }),
        )
    }

    /** 选择语音键动作「打开指定应用」的目标应用（复用全部应用选择器）。 */
    private fun openKeyAppPicker(fromSettings: Boolean) {
        val apps = installedApps().filter { it.pkg != context.packageName }
        showOverlay(
            DrawerPage(
                context,
                apps,
                onOpenApp = {},
                onClose = {
                    closeOverlay(immediate = true)
                    if (fromSettings) openSettings(initialKey = "keys")
                },
                pickTitle = "选择语音键打开的应用",
                showClear = true,
                clearLabel = "不指定",
                onPick = { app ->
                    closeOverlay(immediate = true)
                    prefs.voiceOpenAppPkg = app?.pkg ?: ""
                    toast(if (app == null) "语音键打开应用：未指定" else "语音键将打开：${app.label}")
                    if (fromSettings) openSettings(initialKey = "keys")
                },
            ),
            settings = fromSettings,
        )
    }

    private fun openSettings(initialKey: String = "boot") {
        if (overlay != null) return
        val (versionName, versionCode) = packageVersion
        val panel = SettingsCenter(
            context = context,
            prefs = prefs,
            state = state,
            initialProfile = profile ?: Platforms.probe(context, com.e03.launcher.core.PlatformRules.OVERRIDE_E03),
            initialKey = initialKey,
            versionName = versionName,
            versionCode = versionCode,
            onThemeModeChange = { mode ->
                prefs.themeMode = mode
                applyCardStyle(refreshGlass = false)
                applyWallpaper()
                refreshAll()
                (overlay as? SettingsCenter)?.invalidate()
            },
            onAccentChange = { color ->
                prefs.accentColor = color
                applyCardStyle(refreshGlass = false)
                refreshAll()
                invalidate()
            },
            applySystemPolicy = ::applySystemPolicy,
            onSourceChanged = { id ->
                mediaBridge.selectSource(context, id, launch = false)
                refreshAll()
            },
            onUiPrefsChanged = { applyUiPrefs(); applySystemPolicy(); syncPersistentDock() },
            onWallpaperChanged = {
                carouselSwitchedAt = SystemClock.uptimeMillis()
                videoFailedFor = null
                applyWallpaper()
                refreshAll()
            },
            onAddWallpapers = { openWallpaperFilePicker(it) },
            onPickSplitApp = { openSplitAppPicker(fromSettings = true) },
            onSplitAppChanged = { refreshSplitTarget(restart = true) },
            onPickRightApp = { openRightAppPicker(fromSettings = true) },
            onRightAppChanged = { refreshRightPanelTarget(restart = true) },
            onReloadSplit = { reloadSplitApp() },
            onReprobe = { refreshPlatform() },
            onClose = { closeOverlay() },
            onCardLayoutChanged = {
                cardPreset = cardStore.load()
                scene.setCardLayout(cardPreset)
                refreshAll()
            },
            onCardStyleChanged = {
                applyCardStyle()
                refreshAll()
            },
            onOpenQuickEdit = {
                closeOverlay(immediate = true)
                showPage(PAGE_SCENE)
                scene.quickEditing = true
                scene.invalidate()
                toast("拖动图标可交换位置，点格子可更换应用")
            },
            onOpenAppManager = {
                closeOverlay(immediate = true)
                openAppManager()
            },
            onOpenAutoStart = {
                closeOverlay(immediate = true)
                openAutoStart()
            },
            onOpenBootApps = {
                closeOverlay(immediate = true)
                openBootApps()
            },
            onPickKeyApp = { openKeyAppPicker(fromSettings = true) },
        )
        showOverlay(panel)
    }

    // ---------------------------------------------------------------- 车辆状态 / 行程账本（v0.26.0）

    private fun openVehicleStatus(tab: Int = VehicleStatusPage.TAB_STATUS, subTab: Int = VehicleStatusPage.SUB_TRIPS) {
        lateinit var statusPage: VehicleStatusPage
        statusPage = VehicleStatusPage(
            context = context,
            prefs = prefs,
            state = state,
            ledger = TripLedgerStore.get(context),
            services = ServiceLedgerStore.get(context),
            initialTab = tab,
            initialSubTab = subTab,
            onLedgerChanged = { TripLedgerStore.save(context) },
            onServicesChanged = { ServiceLedgerStore.save(context) },
            onClimateChanged = { invalidateClimate() },
            onOpenFuelEstimate = { showOverlay(FuelPage(context, prefs, state, statusPage) { showOverlay(statusPage) }) },
            onOpenFuelEntry = { liters -> openFuelEntry(statusPage, liters) },
            onOpenServiceEntry = { openServiceEntry(statusPage) },
            onToast = { toast(it) },
            close = { closeOverlay() },
        )
        showOverlay(statusPage)
    }

    private fun openFuelEntry(statusPage: VehicleStatusPage, liters: String?) {
        showOverlay(
            FuelEntryPage(
                context = context,
                prefs = prefs,
                state = state,
                estimateLiters = liters,
                lastFuel = statusPage.lastFuel,
                onSaved = { record ->
                    val ledger = TripLedgerStore.get(context)
                    ledger.addFuel(record)
                    TripLedgerStore.save(context)
                    Logx.i(LogTags.APP, "记录加油", "liters" to record.liters, "price" to record.price, "total" to record.totalYuan, "grade" to record.grade)
                    toast("已记录加油 · ¥%.2f".format(Locale.US, record.totalYuan))
                    openVehicleStatus(VehicleStatusPage.TAB_LEDGER, VehicleStatusPage.SUB_FUELS)
                },
                close = { showOverlay(statusPage) },
            ),
        )
    }

    private fun openServiceEntry(statusPage: VehicleStatusPage) {
        showOverlay(
            ServiceEntryPage(
                context = context,
                state = state,
                onSaved = { record ->
                    val ledger = ServiceLedgerStore.get(context)
                    ledger.add(record)
                    ServiceLedgerStore.save(context)
                    Logx.i(
                        LogTags.APP, "记录保养",
                        "odo" to (record.odometerKm ?: -1),
                        "items" to record.itemsLabel(),
                        "cost" to record.costYuan,
                    )
                    val odo = record.odometerKm?.let { " · $it km" }.orEmpty()
                    toast("已记录保养$odo")
                    openVehicleStatus(VehicleStatusPage.TAB_SERVICE)
                },
                close = { showOverlay(statusPage) },
            ),
        )
    }

    /**
     * 行程自动入账：仅 [VehicleBridge.isReal] 时喂信号。
     * 里程/油量来自 AdaptAPI；车速来自 [VehicleSignals]（CarSignal 29535），读不到则不传（不伪造）。
     */
    private fun syncTripLedger() {
        if (!VehicleBridge.isReal) return
        val vehicle = state.vehicle
        val tank = prefs.effectiveTank(VehicleBridge.tankLiters).toFloatOrNull() ?: 50f
        val speed = VehicleSignals.snapshot().takeIf { it.available }?.speedKmh?.takeIf { it >= 0 }
        val signals = TripSignals(
            odometerKm = vehicle.odoKm?.takeIf { it > 0 },
            speedKmh = speed,
            fuelLiters = vehicle.fuelPct?.let { it * tank / 100f },
        )
        val ledger = TripLedgerStore.get(context)
        if (ledger.onSnapshot(signals, System.currentTimeMillis())) TripLedgerStore.save(context)
    }

    // ---------------------------------------------------------------- 壁纸导入（系统选择器 / 应用内库）

    /** 系统相册选图回调（旧入口兼容）：导入到壁纸库并自动设为当前生效。 */
    fun onWallpaperPicked(uri: Uri?) {
        if (uri == null) {
            toast("已取消导入壁纸")
            return
        }
        toast("正在导入静态壁纸…")
        Thread {
            val app = context.applicationContext
            val item = WallpaperLibrary.importFromUri(app, uri, WallpaperLibrary.Kind.IMAGE)
            handler.post {
                if (item != null) {
                    prefs.assignWallpapers(listOf(item.id), "both")
                    applyWallpaper()
                    toast("照片壁纸已导入")
                } else {
                    toast("导入失败：${WallpaperLibrary.lastError ?: "这张图片解不出来"}")
                }
            }
        }.start()
    }

    /** 按勾选顺序在后台逐个导入，仅将成功的条目加入所选时段。 */
    private fun openWallpaperFilePicker(scope: String) {
        closeOverlay(immediate = true)
        fun backToLibrary() {
            closeOverlay(immediate = true)
            openSettings(initialKey = "wallpaper")
        }
        showOverlay(WallpaperPickerPage(context, onPick = { files, target ->
            val picker = overlay
            val app = context.applicationContext
            Thread({
                var warning: String? = null
                val imported = files.mapNotNull { file ->
                    runCatching {
                        val kind = when (file.extension.lowercase()) {
                            "gif" -> WallpaperLibrary.Kind.GIF
                            "mp4" -> WallpaperLibrary.Kind.VIDEO
                            else -> WallpaperLibrary.Kind.IMAGE
                        }
                        if (kind == WallpaperLibrary.Kind.VIDEO) {
                            if (file.length() > VideoSpec.MAX_BYTES) return@runCatching null
                            when (val verdict = VideoProbe.validate(file)) {
                                is VideoSpec.Verdict.Reject -> return@runCatching null
                                is VideoSpec.Verdict.Warn -> warning = verdict.reason
                                VideoSpec.Verdict.Ok -> Unit
                            }
                        }
                        WallpaperLibrary.importFromFile(app, file, kind)?.id
                    }.getOrNull()
                }
                handler.post {
                    if (imported.isNotEmpty()) {
                        prefs.assignWallpapers(imported, target)
                        if (isAttachedToWindow) {
                            carouselSwitchedAt = SystemClock.uptimeMillis()
                            videoFailedFor = null
                            applyWallpaper()
                            refreshAll()
                        }
                    }
                    if (isAttachedToWindow && overlay === picker) {
                        backToLibrary()
                        val failed = files.size - imported.size
                        val scopeName = when (target) {
                            "day" -> "仅日间"
                            "night" -> "仅夜间"
                            else -> "日夜通用"
                        }
                        val result = "已添加 ${imported.size} 张 · $scopeName"
                        toast(if (failed > 0) "$result，$failed 张导入失败" else result + (warning?.let { " · $it" } ?: ""))
                    }
                }
            }, "wallpaper-import").start()
        }, onClose = { backToLibrary() }, initialScope = scope))
    }

    fun refreshPlatform() {
        val info = Platforms.probe(context, com.e03.launcher.core.PlatformRules.OVERRIDE_E03)
        if (prefs.flag("last_default_home") != info.defaultLauncher) prefs.setFlag("last_default_home", info.defaultLauncher)
        profile = info
        (overlay as? SettingsCenter)?.profile = info
        refreshAll()
    }

    private fun refreshAll() {
        background.invalidate()
        for (i in 0 until content.childCount) content.getChildAt(i).invalidate()
    }

    // ---------------------------------------------------------------- 媒体与空调

    private fun togglePlay() {
        mediaBridge.playPause()
        invalidateMedia()
    }

    private fun prevTrack() {
        mediaBridge.prev()
        invalidateMedia()
    }

    private fun nextTrack() {
        mediaBridge.next()
        invalidateMedia()
    }

    /** 媒体卡空态 / 点击卡片：拉起真实播放器。 */
    private fun openPlayer() {
        if (!mediaBridge.openPlayer(context) { openInSplit(it) }) toast("没有可用的播放器应用")
    }

    /** 顶栏驾驶模式胶囊：经济 → 舒适 → 运动 循环，并真实下发到车控通道。 */
    private fun cycleDriveMode() {
        val modes = Prefs.DRIVE_MODES
        val next = modes[(modes.indexOf(state.driveMode).coerceAtLeast(0) + 1) % modes.size]
        if (state.driveMode !in modes) return toast("驾驶模式未识别")
        val ok = VehicleBridge.applyDriveMode(next)
        val label = Prefs.DRIVE_MODE_LABELS[modes.indexOf(next).coerceAtLeast(0)]
        state.lastVehicleWrite = if (ok) "驾驶模式 → $label（已请求切换）" else "驾驶模式 → $label（未连接车辆）"
        toast(if (ok) "驾驶模式：$label" else "驾驶模式：$label（未连接车辆）")
        status.invalidate()
    }

    private var mediaPollTick = 0

    private fun syncMediaState() {
        val snapshot = mediaBridge.snapshot()
        if (snapshot != null) {
            mediaAnchorPos = snapshot.positionMs
            mediaAnchorAt = SystemClock.elapsedRealtime()
            mediaAnchorSpeed = snapshot.playbackSpeed
            val previous = state.media
            val sameTrack = previous.real && previous.track.title == snapshot.title &&
                previous.track.artist == snapshot.artist && previous.track.durationMs == snapshot.durationMs
            state.media = if (sameTrack) {
                previous.copy(
                    playing = snapshot.playing,
                    positionMs = snapshot.positionMs,
                    source = snapshot.source,
                    sourceId = snapshot.sourceId,
                    artwork = snapshot.artwork,
                    lyrics = snapshot.lyrics,
                    lyricIndex = snapshot.lyricIndex,
                    lyricWipe = snapshot.lyricWipe,
                    lyricPending = snapshot.lyricPending,
                )
            } else {
                MediaState(
                    tracks = listOf(MediaTrack(snapshot.title, snapshot.artist, snapshot.durationMs)),
                    playing = snapshot.playing,
                    positionMs = snapshot.positionMs,
                    source = snapshot.source,
                    real = true,
                    artwork = snapshot.artwork,
                    sourceId = snapshot.sourceId,
                    lyrics = snapshot.lyrics,
                    lyricIndex = snapshot.lyricIndex,
                    lyricWipe = snapshot.lyricWipe,
                    lyricPending = snapshot.lyricPending,
                )
            }
            state.mediaSource = "系统媒体会话 · ${snapshot.pkg}"
        } else {
            // 没有真实会话 → 空态（不再用本地模拟曲目假装在播）
            if (state.media !== MediaState.IDLE) state.media = MediaState.IDLE
            state.mediaSource = "未连接播放器"
        }
        scheduleMediaTicker()
    }

    private fun syncLiveState() {
        // 没有通知使用权时系统不会回调，靠周期重扫发现新起的播放器（cardesk 同为 2.5s 轮询）
        mediaPollTick = (mediaPollTick + 1) % 2
        if (mediaPollTick == 0) mediaBridge.invalidate()
        syncMediaState()

        val nav = AmapNavBridge.consume()
        state.navActive = nav != null
        if (nav != null) {
            state.nav = nav
            state.navSource = "高德车机广播"
        } else {
            state.navSource = "未在导航"
        }

        WeatherBridge.current?.let {
            state.weather = it
            state.weatherSource = "定位 + 网络天气"
        }

        if (readingVehicle) return
        readingVehicle = true
        val readClimate = VehicleBridge.isReal && climatePollTick == 0
        climatePollTick = (climatePollTick + 1) % 2
        android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute {
            val result = runCatching { VehicleBridge.snapshot() to VehicleBridge.readDriveMode() }
            val powerRaw = if (readClimate) runCatching { VehicleBridge.readAcPowerRaw() }.getOrNull() else null
            post {
                readingVehicle = false
                if (readClimate) syncClimatePowerFromVehicle(powerRaw)
                val (vehicle, mode) = result.getOrNull() ?: return@post
                state.driveMode = mode ?: -1
                updateVehicle(vehicle)
            }
        }
    }

    private var readingVehicle = false
    private var climatePollTick = 0
    private var climateWriteAt = 0L
    private var climateProbeLogged = false

    private fun syncClimatePowerFromVehicle(raw: Int?) {
        if (!climateProbeLogged) {
            climateProbeLogged = true
            Logx.i(LogTags.HVAC, "空调开关回读", "raw" to raw)
        }
        val on = when (raw) {
            0 -> false
            1 -> true
            else -> return
        }
        if (SystemClock.elapsedRealtime() - climateWriteAt < CLIMATE_SYNC_GRACE_MS) return
        if (state.climate.power == on) return
        state.climate = state.climate.copy(power = on)
        Logx.i(LogTags.HVAC, "空调开关状态同步", "power" to on)
        invalidateClimateViews()
    }

    private fun updateVehicle(vehicle: com.e03.launcher.core.live.VehicleSnapshot) {
        state.vehicleReal = VehicleBridge.isReal
        state.vehicle = state.vehicle.copy(
            tiresKpa = vehicle.tiresKpa.orEmpty(),
            tireWarnings = vehicle.tireWarnings.orEmpty(),
            odoKm = vehicle.odoKm.takeIf { state.vehicleReal },
            rangeKm = vehicle.rangeKm.takeIf { state.vehicleReal },
            fuelPct = vehicle.fuelPct.takeIf { state.vehicleReal },
        )
        if (VehicleBridge.isReal) {
            state.vehicleSource = "AdaptAPI · ${VehicleBridge.source}"
        } else {
            state.vehicleSource = VehicleBridge.source
        }
    }

    private fun smoothLyricActive(): Boolean {
        if (!hostForeground || overlay != null || (nemuTabs && !hasWindowFocus())) return false
        val m = state.media
        if (!m.real || !m.playing || m.lyrics == null) return false
        return if (page == PAGE_NAV) !rightPanelActive else scene.lyricEnabled
    }

    private fun scheduleMediaTicker() {
        if (mediaTickerScheduled || !smoothLyricActive()) return
        mediaTickerScheduled = true
        handler.postDelayed(mediaTicker, MEDIA_TICK_MS)
    }

    private fun stopMediaTicker() {
        handler.removeCallbacks(mediaTicker)
        mediaTickerScheduled = false
    }

    /** 用快照锚点+倍速推算当前位置并重算歌词高亮/擦除进度（不重复拉取封面等元数据）。 */
    private fun tickMediaPosition() {
        val m = state.media
        val tl = m.lyrics ?: return
        if (!m.playing) return
        val now = SystemClock.elapsedRealtime()
        val pos = extrapolatePositionMs(mediaAnchorPos, mediaAnchorAt, now, mediaAnchorSpeed, m.track.durationMs)
        val idx = tl.indexAt(pos)
        val wipe = if (idx >= 0) tl.wipeFraction(pos, idx, m.track.durationMs) else 0f
        state.media = m.copy(positionMs = pos, lyricIndex = idx, lyricWipe = wipe)
    }

    private fun invalidateMedia() {
        scheduleMediaTicker()
        scene.invalidate()
        nav.invalidate()
        dock.invalidate()
        dockWindows.values.forEach { it.invalidate() }
    }

    private fun invalidateClimate() {
        climateWriteAt = SystemClock.elapsedRealtime()
        VehicleBridge.apply(state.climate)
        state.lastVehicleWrite = when {
            !VehicleBridge.isReal -> "未连接车辆 · 仅本地状态（未下发）"
            VehicleBridge.lastWriteOk -> "已写入车控"
            else -> "车控写入失败：${VehicleBridge.lastWriteError ?: "未知原因"}"
        }
        invalidateClimateViews()
    }

    private fun invalidateClimateViews() {
        scene.invalidate()
        dock.invalidate()
        dockWindows.values.forEach { it.invalidate() }
        (overlay as? ClimatePage)?.invalidate()
    }

    private fun toast(message: String) {
        dockToast(context, message)
    }

    // ---------------------------------------------------------------- 手势

    private fun pageBandContains(yPx: Float): Boolean {
        val scale = Design.scaleFor(width, height)
        if (scale <= 0f) return false
        val topOffset = (height - Design.H * scale) / 2f
        val yDesign = (yPx - topOffset) / scale
        return yDesign in Design.STATUS_BAR_H..984f
    }

    /**
     * 横滑只用于首页切换壁纸（v0.9.0 取消横滑进分屏页）：
     * 第二页不响应横滑（内嵌地图/分隔条/进度条都交还给第二页自己），首页快捷卡编辑态也不滑。
     */
    private fun blocksPageSwipe(xPx: Float, yPx: Float): Boolean {
        if (page != PAGE_SCENE) return true
        val sx = content.scaleX.takeIf { it > 0f } ?: 1f
        val sy = content.scaleY.takeIf { it > 0f } ?: 1f
        val dx = (xPx - content.translationX) / sx
        val dy = (yPx - content.translationY) / sy
        if (scene.quickEditing) {
            val q = scene.quickCardRect()
            if (q != null && q.contains(dx, dy)) return true
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (overlay != null) return false
        val scale = Design.scaleFor(width, height)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                trackingSwipe = pageBandContains(ev.y) && !blocksPageSwipe(ev.x, ev.y)
                swiping = false
                return false
            }
            MotionEvent.ACTION_MOVE -> {
                if (!trackingSwipe) return false
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (abs(dx) > SWIPE_INTERCEPT_DESIGN * scale && abs(dx) > abs(dy) * 1.5f) {
                    swiping = true
                    return true
                }
                return false
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                trackingSwipe = false
                return false
            }
        }
        return false
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        val scale = Design.scaleFor(width, height)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                swiping = false
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (swiping) {
                    val dx = ev.x - downX
                    if (abs(dx) >= SWIPE_COMMIT_DESIGN * scale) {
                        // 首页横滑切换预设壁纸：左滑下一张、右滑上一张（9 张循环）
                        if (dx < 0f) switchWallpaperBySwipe(1) else switchWallpaperBySwipe(-1)
                    }
                }
                swiping = false
                trackingSwipe = false
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                swiping = false
                trackingSwipe = false
                return true
            }
        }
        return true
    }
}

// 任务顺序和短暂的空快照不改变已有窗口归属。只为首次出现的物理标签查询任务。
internal fun dockTargets(
    enabled: Boolean, home: Int, tabs: Set<Int>, mounted: Set<Int>, taskScreens: () -> Set<Int>,
): Set<Int> {
    if (!enabled) return emptySet()
    if (tabs.isEmpty()) return setOf(home)
    val tasks = if (mounted.containsAll(tabs)) emptySet() else taskScreens()
    return tabs.filterTo(linkedSetOf(home)) { it in mounted || it in tasks }
}
