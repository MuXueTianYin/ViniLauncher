package com.e03.launcher.ui

import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.Toast
import com.e03.launcher.core.AppItem
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.Design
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
import com.e03.launcher.core.SystemPolicy
import com.e03.launcher.core.key.HomeKeyRuntime
import com.e03.launcher.core.key.KeyRuntime
import com.e03.launcher.core.live.AmapNavBridge
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.live.WeatherBridge
import com.e03.launcher.core.media.InstrumentBridge
import com.e03.launcher.core.media.MediaBridge
import com.e03.launcher.ui.pages.ClimatePage
import com.e03.launcher.ui.pages.DrawerPage
import com.e03.launcher.ui.pages.NavPage
import com.e03.launcher.ui.pages.PanoPage
import com.e03.launcher.ui.pages.RecentsPage
import com.e03.launcher.ui.pages.ScenePage
import com.e03.launcher.ui.pages.SettingsCenter
import com.e03.launcher.ui.shell.DockBarView
import com.e03.launcher.ui.shell.PageDotsView
import com.e03.launcher.ui.shell.ShellStatusBar
import com.e03.launcher.ui.widget.BackgroundView
import kotlin.math.abs

/**
 * 桌面根容器：背景铺满实际屏幕，内容层固定 1920×1080 设计坐标并按 Design.scaleFor 整层缩放居中。
 * 负责页面切换（3 页：场景 / 导航 / 360，左右滑或顶部胶囊）、浮层开合（抽屉 / 后台管理 / 空调 / 设置）、返回键与 HOME 意图。
 */
class LauncherView(context: Context) : FrameLayout(context) {

    companion object {
        const val PAGE_SCENE = 0
        const val PAGE_NAV = 1
        const val PAGE_PANO = 2
        const val PAGE_COUNT = 3
        private const val SWIPE_INTERCEPT_DESIGN = 24f
        private const val SWIPE_COMMIT_DESIGN = 80f
    }

    val state = DeskState()
    private val prefs = Prefs(context)
    private val handler = Handler(Looper.getMainLooper())
    private val recentTasks by lazy { RecentTasks(context) }
    private val mediaBridge = MediaBridge.get()
    private var installedApps: List<InstalledApp> = emptyList()
    private var mediaLaunchTried = false

    private val background = BackgroundView(context)
    private val content = FrameLayout(context)
    private lateinit var scene: ScenePage
    private lateinit var nav: NavPage
    private lateinit var pano: PanoPage
    private val status = ShellStatusBar(context, state)
    private val dots: PageDotsView
    private lateinit var dock: DockBarView

    private var overlay: View? = null
    private var page = PAGE_SCENE
    private var profile: PlatformInfo? = null
    private val packageVersion: Pair<String, Long> by lazy { readVersion() }

    private var downX = 0f
    private var downY = 0f
    private var trackingSwipe = false
    private var swiping = false

    private val ticker = object : Runnable {
        override fun run() {
            syncLiveState()
            status.invalidate()
            scene.invalidate()
            nav.invalidate()
            pano.invalidate()
            dock.invalidate()
            handler.postDelayed(this, 1000L)
        }
    }

    init {
        Skin.pal = Palettes.of(prefs.nightMode)
        mediaBridge.start(context)
        WeatherBridge.start(context)
        VehicleBridge.start(context)
        Camera360Link.start(context, prefs)
        HomeKeyRuntime.onGoHome = { onHomeIntent() }
        HomeKeyRuntime.onShowRecents = { showRecentsFromHome() }
        KeyRuntime.onToggle360 = { toggleCam360() }

        addView(background, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(content, LayoutParams(Design.W, Design.H))

        scene = ScenePage(context, state).apply {
            onPlayPause = { togglePlay() }
            onClimateChanged = { invalidateClimate() }
            onQuickApp = { app ->
                val target = installedApps.firstOrNull { it.label == app.name }
                if (target == null || !InstalledApps.launch(context, target)) toast("无法打开「${app.name}」")
            }
        }
        nav = NavPage(context, state).apply {
            onPlayPause = { togglePlay() }
            onPrev = { prevTrack() }
            onNext = { nextTrack() }
        }
        pano = PanoPage(context, state)
        applyUiPrefs()
        addChild(scene, 0, 0, Design.W, Design.H)
        addChild(nav, 0, 0, Design.W, Design.H)
        addChild(pano, 0, 0, Design.W, Design.H)
        nav.visibility = View.INVISIBLE
        pano.visibility = View.INVISIBLE

        status.apply {
            onSettings = { openSettings() }
            onMode = { toast("驾驶模式：待命（模拟）") }
        }
        addChild(status, 0, 0, Design.W, 84)

        dots = PageDotsView(context).apply {
            count = PAGE_COUNT
            index = PAGE_SCENE
            onSelect = { showPage(it) }
        }
        addChild(dots, 886, 14, 148, 52)

        dock = DockBarView(context, state).apply {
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
            onQuickSlot = { index -> toast("快捷槽 ${index + 1}：演示占位") }
        }
        addChild(dock, 0, 972, Design.W, 108)

        refreshPlatform()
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
        HomeKeyRuntime.start(context, prefs)
        handler.removeCallbacks(ticker)
        handler.postDelayed(ticker, 1000L)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        AmapNavBridge.stop(context)
        super.onDetachedFromWindow()
    }

    // ---------------------------------------------------------------- 生命周期入口

    /** Activity.onResume 调用：重新采集平台 / 默认桌面 / 签名等系统事实。 */
    fun onResume() {
        refreshPlatform()
        WeatherBridge.refresh(context)
        applyUiPrefs()
        applySystemPolicy()
        if (!mediaLaunchTried) {
            mediaLaunchTried = true
            mediaBridge.applyDefaultSource(context)
            mediaBridge.launchDefaultIfNeeded(context)
        }
    }

    /** Activity.onNewIntent（HOME 键拉起）调用：关浮层、回场景页。 */
    fun onHomeIntent() {
        closeOverlay()
        showPage(PAGE_SCENE)
    }

    fun showRecentsFromHome() {
        closeOverlay(immediate = true)
        showPage(PAGE_SCENE)
        openRecents()
    }

    private fun applyUiPrefs() {
        scene.lyricEnabled = prefs.sceneLyricEnabled
        scene.lyricScale = prefs.sceneLyricScalePct / 100f
    }

    private fun applySystemPolicy() {
        SystemPolicy.apply(context, prefs.hideStatus, prefs.hideDock)
    }

    private fun toggleCam360() {
        if (VehicleBridge.isReal) {
            val on = !VehicleBridge.is360On
            if (VehicleBridge.set360(on) && on && prefs.camera360Enabled && prefs.camera360KeyView >= 0) {
                VehicleBridge.schedule360View(prefs.camera360KeyView, prefs.camera360DelayMs)
            }
        } else {
            closeOverlay(immediate = true)
            showPage(PAGE_PANO)
        }
    }

    /** Activity.onBackPressed 或 Dock 返回键调用：先关浮层，再回场景页；已在场景页则不做任何事（不退出桌面）。 */
    fun onBack() = handleBack()

    private fun handleBack() {
        if (overlay != null) {
            closeOverlay()
        } else if (page != PAGE_SCENE) {
            showPage(PAGE_SCENE)
        }
    }

    // ---------------------------------------------------------------- 页面与浮层

    private fun pageView(index: Int): View = when (index) {
        PAGE_NAV -> nav
        PAGE_PANO -> pano
        else -> scene
    }

    fun showPage(target: Int) {
        val next = ((target % PAGE_COUNT) + PAGE_COUNT) % PAGE_COUNT
        if (next == page) return
        val outgoing = pageView(page)
        val incoming = pageView(next)
        val step = if (next > page) 1 else -1

        outgoing.animate().cancel()
        outgoing.alpha = 1f
        outgoing.translationX = 0f
        outgoing.visibility = View.INVISIBLE

        page = next
        incoming.animate().cancel()
        incoming.visibility = View.VISIBLE
        incoming.alpha = 0f
        incoming.translationX = 56f * step
        incoming.animate().alpha(1f).translationX(0f).setDuration(180L).start()

        dots.index = next
    }

    private fun showOverlay(view: View) {
        closeOverlay(immediate = true)
        overlay = view
        addChild(view, 0, 0, Design.W, Design.H)
        view.alpha = 0f
        view.animate().alpha(1f).setDuration(160L).start()
    }

    private fun closeOverlay(immediate: Boolean = false) {
        val view = overlay ?: return
        overlay = null
        view.animate().cancel()
        if (immediate) {
            content.removeView(view)
        } else {
            view.animate().alpha(0f).setDuration(120L).withEndAction { content.removeView(view) }.start()
        }
    }

    private fun installedApps(): List<InstalledApp> {
        if (installedApps.isEmpty()) installedApps = InstalledApps.query(context)
        state.apps = installedApps.take(4).map { AppItem(it.label, it.pkg.hashCode()) }
        return installedApps
    }

    private fun openDrawer() {
        if (overlay != null) return
        val apps = installedApps()
        showOverlay(
            DrawerPage(
                context,
                apps,
                onOpenApp = { app ->
                    closeOverlay(immediate = true)
                    if (!InstalledApps.launch(context, app)) toast("无法打开「${app.label}」")
                },
                onClose = { closeOverlay() },
            ),
        )
    }

    private fun openRecents() {
        if (overlay != null) return
        showOverlay(
            RecentsPage(
                context = context,
                tasks = recentTasks,
                onOpenApp = { app ->
                    closeOverlay(immediate = true)
                    if (!recentTasks.open(app)) toast("无法打开「${app.label}」")
                },
                onClose = { closeOverlay() },
            ),
        )
    }

    private fun openClimate() {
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

    private fun openSettings() {
        if (overlay != null) return
        val (versionName, versionCode) = packageVersion
        val panel = SettingsCenter(
            context = context,
            prefs = prefs,
            state = state,
            initialProfile = profile ?: Platforms.probe(context, prefs.platformOverride),
            versionName = versionName,
            versionCode = versionCode,
            onNightChange = { dark ->
                prefs.nightMode = dark
                Skin.pal = Palettes.of(dark)
                refreshAll()
            },
            onOverrideChange = { value ->
                prefs.platformOverride = value
                refreshPlatform()
            },
            onSourceChanged = { id ->
                mediaBridge.selectSource(context, id, launch = false)
                refreshAll()
            },
            onSessionBridgeChanged = { enabled ->
                if (enabled) {
                    InstrumentBridge.setEnabled(context, true) { action -> mediaBridge.controlAction(action) }
                } else {
                    InstrumentBridge.stop()
                }
            },
            onUiPrefsChanged = { applyUiPrefs() },
            onClose = { closeOverlay() },
        )
        showOverlay(panel)
    }

    private fun refreshPlatform() {
        val info = Platforms.probe(context, prefs.platformOverride)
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
        if (state.media.real) mediaBridge.playPause() else state.togglePlay()
        invalidateMedia()
    }

    private fun prevTrack() {
        if (state.media.real) mediaBridge.prev() else state.prevTrack()
        invalidateMedia()
    }

    private fun nextTrack() {
        if (state.media.real) mediaBridge.next() else state.nextTrack()
        invalidateMedia()
    }

    private fun syncLiveState() {
        val snapshot = mediaBridge.snapshot()
        if (snapshot != null) {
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
            InstrumentBridge.update(
                title = snapshot.title,
                artist = snapshot.artist,
                album = "",
                duration = snapshot.durationMs,
                position = snapshot.positionMs,
                playing = snapshot.playing,
                available = true,
            )
        } else {
            state.tick(1000L)
            state.mediaSource = "本地模拟媒体"
            InstrumentBridge.update("", "", "", 0L, 0L, false, false)
        }

        val nav = AmapNavBridge.consume()
        if (nav != null) {
            state.nav = nav
            state.navSource = "高德车机广播"
        } else {
            state.navSource = "本地模拟导航"
        }

        WeatherBridge.current?.let {
            state.weather = it
            state.weatherSource = "定位 + 网络天气"
        }

        if (VehicleBridge.isReal) {
            val vehicle = VehicleBridge.snapshot()
            state.vehicle = state.vehicle.copy(
                rangeKm = vehicle.rangeKm ?: state.vehicle.rangeKm,
                fuelPct = vehicle.fuelPct ?: state.vehicle.fuelPct,
                odoKm = vehicle.odoKm ?: state.vehicle.odoKm,
            )
            state.vehicleSource = "AdaptAPI · ${VehicleBridge.source}"
        } else {
            state.vehicleSource = VehicleBridge.source
        }
    }

    private fun invalidateMedia() {
        scene.invalidate()
        nav.invalidate()
        dock.invalidate()
    }

    private fun invalidateClimate() {
        VehicleBridge.apply(state.climate)
        scene.invalidate()
        pano.invalidate()
        dock.invalidate()
        (overlay as? ClimatePage)?.invalidate()
    }

    private fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // ---------------------------------------------------------------- 手势

    private fun pageBandContains(yPx: Float): Boolean {
        val scale = Design.scaleFor(width, height)
        if (scale <= 0f) return false
        val topOffset = (height - Design.H * scale) / 2f
        val yDesign = (yPx - topOffset) / scale
        return yDesign in 84f..972f
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (overlay != null) return false
        val scale = Design.scaleFor(width, height)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                trackingSwipe = pageBandContains(ev.y)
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
                        if (dx < 0f) showPage(page + 1) else showPage(page - 1)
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
