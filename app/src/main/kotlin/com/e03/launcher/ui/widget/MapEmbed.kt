package com.e03.launcher.ui.widget

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.PixelFormat
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.Design
import com.e03.launcher.core.SplitLaunchPolicy
import com.e03.launcher.core.SplitScreen
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.lang.reflect.Field
import java.lang.reflect.Method
import kotlin.math.roundToInt

/**
 * 第二页分屏卡：把选定应用（默认高德车机版，可在设置中选择任意已安装应用）嵌进桌面。
 *
 * 口径对照 cardesk 的镜像路线：自己建 VirtualDisplay，输出接到 TextureView，
 * 用 `ActivityOptions.setLaunchDisplayId` 把应用启动到虚拟屏，触摸经
 * `InputManager.createInputForwarder(displayId)` / 注入转发。
 * 需要平台签名 / uid 1000；不可用（未选应用、未安装、建屏失败、应用拒绝多屏/超时无画面）时
 * [failed] / [available] 通知宿主显示占位，绝不留下黑屏。
 * 不依赖 `android.app.ActivityView`（Android 12 上该类不存在）。
 *
 * 任务隔离：
 * - 绝不自动把其它屏任务迁移进虚拟屏（高德 MainMapActivity 是 singleTask，跨屏搬运会触发
 *   配置重建/焦点错乱导致桌面冻结）；
 * - 仅主动进入或点「重启到分屏」时允许回收唯一、归属明确的主屏任务。自动进入不回收，
 *   单任务应用已占用时显示提示，多实例应用可在虚拟屏独立启动；
 * - 高德按需启动。其它应用支持桌面就绪 10 秒后后台预热（离屏 ImageReader Surface），切到分屏页时
 *   直接重绑 TextureView Surface。
 */
class MapEmbed(context: Context, private val rightPane: Boolean = false) : FrameLayout(context) {
    companion object {
        private const val FLAG_PUBLIC = 1
        private val tabSender by lazy {
            runCatching {
                val cls = Class.forName("com.mumu.nemuinit.NemuInitManager")
                val manager = cls.getMethod("getInstance").invoke(null)
                manager to cls.getMethod("sendMessageToHost", String::class.java, String::class.java)
            }.getOrNull()
        }
        private const val FLAG_OWN_CONTENT_ONLY = 8
        // DisplayManager.VIRTUAL_DISPLAY_FLAG_TRUSTED（API 31+ 隐藏常量 1<<10，需要 ADD_TRUSTED_DISPLAY）。
        // 仅右侧内嵌实例启用（应用内跳转 Activity 需要受信显示），左侧高德保持非 trusted 原样。
        private const val FLAG_TRUSTED = 1 shl 10
        private const val BLACK_TIMEOUT_MS = 6000L
        private const val WATCHDOG_EXTEND_MS = 5000L
        private const val WATCHDOG_MAX_EXTENDS = 3
        private const val HEALTH_INTERVAL_MS = 2000L
        private const val MAX_RELAUNCH = 3
        private const val RELAUNCH_COOLDOWN_MS = 4000L
        private const val PREWARM_CHECK_MS = 5000L
        private const val PREWARM_CHECK_STEP_MS = 3000L
        private const val PREWARM_CHECK_MAX = 3

        /** 后台预热反射缓存（Binder 代理方法表首次生成耗时数十毫秒，放到桌面启动空档执行，别堵分屏启动主线程）。 */
        fun warmup() {
            runCatching { PipApi.warmup() }
        }

        /**
         * 分屏内嵌依赖 platform 签名权限：启动到虚拟屏需要 INTERNAL_SYSTEM_WINDOW，
         * 触摸转发需要 INJECT_EVENTS（见 src/system/AndroidManifest.xml）。
         * 普通 debug/release 包没有这些权限，提前判定并把应用入口退回全屏打开，避免每次触发 SecurityException。
         */
        fun canSplit(context: Context): Boolean =
            context.checkSelfPermission("android.permission.INTERNAL_SYSTEM_WINDOW") ==
                android.content.pm.PackageManager.PERMISSION_GRANTED &&
                context.checkSelfPermission("android.permission.INJECT_EVENTS") ==
                android.content.pm.PackageManager.PERMISSION_GRANTED

        /** 右侧内嵌额外需要 API 31+ trusted 虚拟屏的 ADD_TRUSTED_DISPLAY（system 清单已声明）。 */
        fun canSplitRight(context: Context): Boolean {
            if (!canSplit(context)) return false
            if (Build.VERSION.SDK_INT >= 31 &&
                context.checkSelfPermission("android.permission.ADD_TRUSTED_DISPLAY") !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
            ) return false
            return true
        }
    }

    var available: Boolean = false
        private set

    /** 建屏失败 / 启动失败 / 超时无画面 / 应用拒绝多屏：宿主据此隐藏嵌入、露出占位。 */
    var failed: Boolean = false
        private set
    var occupied: Boolean = false
        private set
    var failReason: String = ""
        private set
    var onFailed: ((String) -> Unit)? = null
    /** 首次真正出帧（用于把占位切换为真实分屏画面）。 */
    var onReady: (() -> Unit)? = null
    /** 承载应用被回收/任务消失后重新拉起前触发：宿主回到「正在加载」占位，避免停在最后一帧。 */
    var onLoading: (() -> Unit)? = null

    private var configured = false
    private var appPkg: String = ""
    private var appLabel: String = ""
    private var surfaceTexture: SurfaceTexture? = null
    private var framesSeen = false
    private var readyNotified = false
    private var hostForeground = false

    private fun showingMap() = hostForeground && isShown

    private val texture: TextureView = TextureView(context).apply {
        isOpaque = true
        background = null
    }

    private var virtualDisplay: VirtualDisplay? = null
    private var textureSurface: Surface? = null
    private var displayId: Int = -1
    private var inputForwarder: Any? = null
    private var forwardMethod: Method? = null
    private var properties = emptyArray<MotionEvent.PointerProperties>()
    private var coords = emptyArray<MotionEvent.PointerCoords>()
    private var inputManager: Any? = null
    private var injectMethod: Method? = null
    private var setDisplayIdMethod: Method? = null
    private var launched = false
    private var lastVW = 0
    private var lastVH = 0
    private var vdW = 0
    private var vdH = 0
    private var resizePreview = false
    private var pendingViewW = 0
    private var pendingViewH = 0
    private var launcherTaskId = -1
    private var launcherRootTaskId = -1
    private val handler = Handler(Looper.getMainLooper())
    private var watchdogExtends = 0
    private var healthMisses = 0
    private var healthRelaunchStreak = 0
    private var lastHealthRelaunchAt = 0L
    private var lastHealthTickAt = 0L
    private var lastWakeAt = 0L
    private var needsWake = false
    private var embeddedStartAt = 0L
    private var surfaceAttachAt = 0L
    private var lockPending = false
    private var lockWaits = 0
    private var rotationRetried = false

    // 后台预热（离屏 ImageReader Surface）
    private var prewarmMode = false
    private var prewarmReader: ImageReader? = null
    private var prewarmSurface: Surface? = null
    private var prewarmFrames = 0
    private var prewarmChecks = 0
    private var allowReclaim = false
    private var singleTaskCached: Boolean? = null
    private var mainDisplayListener: DisplayManager.DisplayListener? = null
        private val prewarmCheck = Runnable { checkPrewarm() }
        private val restoreFocus = Runnable { restoreLauncherFocus() }
        private val startupFocus = Runnable { restoreLauncherFocus(force = true, trigger = "分屏启动焦点") }
        private val muMuTabClean = Runnable { closeNemuTabsOnRight() }

    /** 设计坐标 → 实际屏幕像素的缩放（与 LauncherView 的 content 缩放一致）。 */
    private fun screenScale(): Float {
        val dm = resources.displayMetrics
        return Design.scaleFor(dm.widthPixels, dm.heightPixels).takeIf { it > 0f } ?: 1f
    }

    private fun densityForScreen(): Int =
        (resources.displayMetrics.densityDpi * screenScale()).roundToInt().coerceAtLeast(120)

    private fun physicalSize(viewW: Int, viewH: Int): Pair<Int, Int> {
        val scale = screenScale()
        return (viewW * scale).roundToInt().coerceAtLeast(1) to (viewH * scale).roundToInt().coerceAtLeast(1)
    }

    // ------------------------------------------------------------------ 诊断快照

    fun debugState(): String =
        "pkg=$appPkg display=$displayId launched=$launched failed=$failed prewarm=$prewarmMode prewarmFrames=$prewarmFrames framesShown=$framesSeen ready=$readyNotified"

    fun diagnosticSummary(): String = "${debugState()} vd=${virtualDisplaySnapshot()} main=${mainDisplaySnapshot()}"

    /** 宿主延迟加载占位用：输出面已重新挂上（此时才应开始等待新首帧）。 */
    fun hasOutputSurface(): Boolean = textureSurface?.isValid == true

    private fun displaySnapshot(display: Display?): String {
        if (display == null) return "none"
        val dm = android.util.DisplayMetrics()
        @Suppress("DEPRECATION")
        runCatching { display.getRealMetrics(dm) }
        return "rot=${display.rotation},real=${dm.widthPixels}x${dm.heightPixels},density=${dm.densityDpi}"
    }

    private fun mainDisplaySnapshot(): String = runCatching {
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        displaySnapshot(dm?.getDisplay(Display.DEFAULT_DISPLAY))
    }.getOrDefault("err")

    private fun virtualDisplaySnapshot(): String = runCatching {
        if (displayId <= 0) "none" else "id=$displayId," + displaySnapshot(virtualDisplay?.display)
    }.getOrDefault("none")

    private fun taskSnapshot(tasks: List<AppTask>): String =
        if (tasks.isEmpty()) {
            "none"
        } else {
            tasks.take(6).joinToString(";") {
                "id=${it.taskId},d=${it.displayId},s=${it.stackId},${it.widthDp}x${it.heightDp}"
            }
        }

    // ------------------------------------------------------------------ 初始化 / 生命周期

    init {
        clipRounded(texture, 22f)
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                surfaceTexture = st
                Logx.i(
                    LogTags.NAV_UI, "分屏嵌入 Texture 可用",
                    "pkg" to appPkg, "view" to "${w}x$h", "available" to available,
                    "failed" to failed, "embed" to diagnosticSummary(),
                )
                ensureAlive()
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                Logx.d(LogTags.NAV_UI, "分屏嵌入 Texture 尺寸变化", "display" to displayId, "view" to "${w}x$h")
                resizeDisplay(w, h)
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                // 只摘输出面，不释放虚拟屏（回来时重新接上，分屏应用 task 一直在虚拟屏上）
                Logx.i(
                    LogTags.NAV_UI, "分屏嵌入 Texture 销毁，摘除输出面",
                    "pkg" to appPkg, "display" to displayId, "view" to "${texture.width}x${texture.height}",
                    "embed" to diagnosticSummary(),
                )
                if (surfaceTexture !== st) return true
                detachOutput()
                surfaceTexture = null
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                if (framesSeen || !launched || displayId <= 0 || failed || !showingMap() ||
                    st !== surfaceTexture || textureSurface == null || prewarmMode) return
                val tasks = runningAppTasks()
                if (tasks.none { isOnOurDisplay(it) == true }) {
                    if (tasks.isNotEmpty() && isSingleTaskApp() && tasks.all { isOnOurDisplay(it) == false }) {
                        occupiedElsewhere(tasks, "firstFrame")
                    }
                    return
                }
                framesSeen = true
                healthMisses = 0
                healthRelaunchStreak = 0
                lastHealthRelaunchAt = 0L
                handler.removeCallbacks(watchdog)
                handler.removeCallbacks(prewarmCheck)
                if (!readyNotified) {
                    readyNotified = true
                    val now = SystemClock.uptimeMillis()
                    val elapsed = if (embeddedStartAt > 0) now - embeddedStartAt else -1L
                    val attachMs = if (surfaceAttachAt > 0) now - surfaceAttachAt else -1L
                    Logx.i(
                        LogTags.NAV_UI, "分屏嵌入已出画面",
                        "pkg" to appPkg, "display" to displayId, "elapsedMs" to elapsed, "attachMs" to attachMs,
                        "view" to "${texture.width}x${texture.height}", "vd" to virtualDisplaySnapshot(),
                        "mainDisplay" to mainDisplaySnapshot(), "tasks" to taskSnapshot(tasks),
                    )
                    val output = textureSurface
                    post { if (output === textureSurface && framesSeen && showingMap()) onReady?.invoke() }
                    // 出画面后系统输入焦点可能切到虚拟屏，拉回主屏桌面
                    handler.postDelayed(restoreFocus, 200L)
                    if (rightPane) {
                        // 右侧内嵌应用（如 B 站）首帧后才启动首页并抢焦点，且会触发 MuMu 宿主开标签：
                        // 仅右侧实例补多次焦点回收与宿主标签关闭，左侧高德保持原逻辑不动
                        handler.postDelayed(restoreFocus, 900L)
                        handler.postDelayed(restoreFocus, 1800L)
                        handler.postDelayed(restoreFocus, 2800L)
                        handler.postDelayed(muMuTabClean, 450L)
                    }
                }
            }
        }
        texture.setOnTouchListener { _, event -> forwardTouch(event) }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startMainDisplayWatcher()
        Logx.i(
            LogTags.NAV_UI, "分屏嵌入视图挂载",
            "mainDisplay" to mainDisplaySnapshot(), "embed" to diagnosticSummary(),
        )
    }

    override fun onDetachedFromWindow() {
        Logx.i(LogTags.NAV_UI, "分屏嵌入视图卸载", "embed" to diagnosticSummary())
        stopMainDisplayWatcher()
        releaseDisplay()
        super.onDetachedFromWindow()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        Logx.i(
            LogTags.NAV_UI, "分屏视图配置变化",
            "orientation" to newConfig.orientation,
            "screenDp" to "${newConfig.screenWidthDp}x${newConfig.screenHeightDp}",
            "densityDpi" to newConfig.densityDpi,
            "uiMode" to newConfig.uiMode,
            "mainDisplay" to mainDisplaySnapshot(),
            "vd" to virtualDisplaySnapshot(),
            "embed" to debugState(),
        )
    }

    private fun startMainDisplayWatcher() {
        if (mainDisplayListener != null) return
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != Display.DEFAULT_DISPLAY) return
                Logx.i(
                    LogTags.NAV_UI, "主屏显示变化",
                    "mainDisplay" to mainDisplaySnapshot(),
                    "vd" to virtualDisplaySnapshot(),
                    "embed" to debugState(),
                )
            }
        }
        runCatching { dm.registerDisplayListener(listener, handler) }
        mainDisplayListener = listener
    }

    private fun stopMainDisplayWatcher() {
        val dm = runCatching { context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager }.getOrNull()
        mainDisplayListener?.let { l -> runCatching { dm?.unregisterDisplayListener(l) } }
        mainDisplayListener = null
    }

    /** [restart] 优先重接已有画面，只有明确同意 [reclaim] 才可回收主屏任务。 */
    fun setTarget(pkg: String?, restart: Boolean = false, reclaim: Boolean = false) {
        val target = pkg?.trim().orEmpty()
        if (!restart && configured && target == appPkg) return
        if (restart && isEmbeddedRunning(target)) {
            detachOutput()
            ensureAlive()
            return
        }
        configured = true
        releaseDisplay()
        framesSeen = false
        readyNotified = false
        lastLaunchAt = 0L
        embeddedStartAt = 0L
        surfaceAttachAt = 0L
        healthMisses = 0
        healthRelaunchStreak = 0
        lastHealthRelaunchAt = 0L
        needsWake = false
        singleTaskCached = null
        appPkg = target
        appLabel = if (target.isEmpty()) "" else SplitScreen.label(context, target)
        failed = false
        occupied = false
        failReason = ""
        allowReclaim = restart && reclaim && target.isNotEmpty()
        available = target.isNotEmpty() && runCatching {
            val pm = context.packageManager
            pm.getLaunchIntentForPackage(target) != null || SplitScreen.isAmap(target)
        }.getOrDefault(false)
        if (target.isNotEmpty() && !available) {
            fail("未安装或无法启动「$appLabel」")
            return
        }
        val permitted = if (rightPane) canSplitRight(context) else canSplit(context)
        if (available && !permitted) {
            fail("缺少分屏权限，请检查 system 版与车机平台证书")
            return
        }
        Logx.i(
            LogTags.NAV_UI, "分屏嵌入设置应用",
            "pkg" to target, "label" to appLabel, "available" to available,
            "restart" to restart, "reclaim" to allowReclaim,
            "singleTask" to (if (available) isSingleTaskApp() else false),
            "mainDisplay" to mainDisplaySnapshot(),
        )
        if (available && showingMap() && texture.isAvailable) {
            surfaceTexture?.let { ensureDisplay(it, texture.width, texture.height) }
        }
    }

    private fun fail(reason: String) {
        if (failed) return
        failed = true
        failReason = reason
        Logx.w(
            LogTags.NAV_UI, "分屏嵌入不可用",
            "pkg" to appPkg, "reason" to reason, "display" to displayId, "prewarm" to prewarmMode,
            "tasks" to taskSnapshot(runningAppTasks()), "mainDisplay" to mainDisplaySnapshot(),
        )
        releaseDisplay()
        post { if (failed && failReason == reason) onFailed?.invoke(reason) }
    }

    /** 预热失败静默回退：不改 [failed]、不回调宿主，仅日志并释放预热资源。 */
    private fun quietPrewarmFail(reason: String) {
        Logx.w(
            LogTags.NAV_UI, "分屏预热失败（静默回退，不影响正常打开）",
            "pkg" to appPkg, "reason" to reason, "display" to displayId,
            "tasks" to taskSnapshot(runningAppTasks()), "mainDisplay" to mainDisplaySnapshot(),
        )
        prewarmMode = false
        handler.removeCallbacks(prewarmCheck)
        releaseDisplay()
    }

    private fun removeTaskById(id: Int, label: String): Boolean {
        val pair = PipApi.removeTask
        if (pair == null) {
            Logx.w(LogTags.NAV_UI, "分屏嵌入移除任务不可用", "label" to label, "taskId" to id)
            return false
        }
        val res = runCatching {
            pair.second.isAccessible = true
            val ret = pair.second.invoke(pair.first, id)
            (ret as? Boolean) ?: true
        }.onFailure {
            Logx.w(
                LogTags.NAV_UI, "分屏嵌入移除任务异常",
                "label" to label, "taskId" to id, "reason" to "${it.javaClass.simpleName}: ${it.message}",
            )
        }.getOrDefault(false)
        if (!res) Logx.w(LogTags.NAV_UI, "分屏嵌入移除任务失败", "label" to label, "taskId" to id)
        return res
    }

    private data class AppTask(
        val taskId: Int,
        val stackId: Int,
        val displayId: Int,
        val owned: Boolean,
        val widthDp: Int,
        val heightDp: Int,
    )

    private fun runningAppTasks(): List<AppTask> = queryAppTasks().orEmpty()

    private fun queryAppTasks(): List<AppTask>? = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return null
        @Suppress("DEPRECATION")
        val raw = am.getRunningTasks(80)
        raw.mapNotNull { t ->
            val base = PipApi.taskBase?.let { runCatching { it.get(t) as? ComponentName }.getOrNull() }
            val top = PipApi.taskTop?.let { runCatching { it.get(t) as? ComponentName }.getOrNull() }
            if (base?.packageName != appPkg && top?.packageName != appPkg) return@mapNotNull null
            val owned = base?.packageName == appPkg && top?.packageName == appPkg && appPkg != context.packageName
            val id = PipApi.taskId?.let { runCatching { it.getInt(t) }.getOrNull() }
                ?: PipApi.taskPublicId?.let { runCatching { it.getInt(t) }.getOrNull() }
                ?: -1
            val stack = PipApi.taskStack?.let { runCatching { it.getInt(t) }.getOrNull() } ?: -1
            val disp = PipApi.taskDisplay?.let { runCatching { it.getInt(t) }.getOrNull() }?.takeIf { it >= 0 }
                ?: stackDisplayFor(id)
            val num = PipApi.taskNumActivities?.let { runCatching { it.getInt(t) }.getOrNull() } ?: -1
            if (num == 0) return@mapNotNull null
            val cfg = PipApi.taskConfig?.let { runCatching { it.get(t) as? Configuration }.getOrNull() }
            AppTask(id, stack, disp, owned, cfg?.screenWidthDp ?: 0, cfg?.screenHeightDp ?: 0)
        }
    }.getOrNull()

    // API 28 的 RunningTaskInfo 缺 displayId。按 taskId 找所在栈，不凭近似尺寸回收任务。
    private fun stackDisplayFor(id: Int): Int = runCatching {
        val stacks = PipApi.allStackInfos?.invoke(PipApi.ams) as? List<*> ?: return -1
        val stack = stacks.firstOrNull {
            (PipApi.stackTasks?.get(it) as? IntArray)?.contains(id) == true
        } ?: return -1
        PipApi.stackDisplay?.getInt(stack) ?: -1
    }.getOrDefault(-1)

    private fun ourWidthDp(): Int = if (vdW > 0) vdW * 160 / densityForScreen().coerceAtLeast(1) else 0
    private fun ourHeightDp(): Int = if (vdH > 0) vdH * 160 / densityForScreen().coerceAtLeast(1) else 0

    /**
     * true = 确认在本虚拟屏；false = 确认不在；null = 判据不可用。
     * Android 9（API 28）的 RunningTaskInfo 没有 displayId 字段，用任务显示配置的 dp 尺寸与虚拟屏/主屏对比兜底。
     */
    private fun isOnOurDisplay(t: AppTask): Boolean? {
        if (t.displayId >= 0) return t.displayId == displayId
        val ow = ourWidthDp()
        val oh = ourHeightDp()
        if (ow <= 0 || t.widthDp <= 0) return null
        val dm = resources.displayMetrics
        val dpi = dm.densityDpi.coerceAtLeast(1)
        val mw = dm.widthPixels * 160 / dpi
        val mh = dm.heightPixels * 160 / dpi
        val matchOurs = kotlin.math.abs(t.widthDp - ow) <= 6 && kotlin.math.abs(t.heightDp - oh) <= 6
        val matchMain = kotlin.math.abs(t.widthDp - mw) <= 6 && kotlin.math.abs(t.heightDp - mh) <= 6
        return when {
            matchOurs && !matchMain -> true
            matchMain && !matchOurs -> false
            else -> null
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) resizeDisplay(w, h)
    }

    /** 虚拟屏上是否已有本应用存活任务（供桌面判断抽屉点击应用时是否直接切分屏页）。 */
    fun isEmbeddedRunning(pkg: String): Boolean {
        if (failed || !available || displayId <= 0 || !launched || appPkg != pkg) return false
        return runningAppTasks().any { isOnOurDisplay(it) == true }
    }

    private fun isSingleTaskApp(): Boolean {
        val cached = singleTaskCached
        if (cached != null) return cached
        val pm = context.packageManager
        val comp = if (SplitScreen.isAmap(appPkg)) {
            ComponentName(appPkg, SplitScreen.AMAP_MAIN_ACTIVITY)
        } else {
            runCatching { pm.getLaunchIntentForPackage(appPkg) }.getOrNull()?.component
        }
        val info = comp?.let { runCatching { pm.getActivityInfo(it, 0) }.getOrNull() }
        val single = info?.launchMode == ActivityInfo.LAUNCH_SINGLE_TASK ||
            info?.launchMode == ActivityInfo.LAUNCH_SINGLE_INSTANCE || (info == null && SplitScreen.isAmap(appPkg))
        singleTaskCached = single
        return single
    }

    // ------------------------------------------------------------------ 后台预热

    /**
     * 开机预热：用离屏 ImageReader Surface 先建虚拟屏并把分屏应用拉到虚拟屏后台运行。
     * 失败一律静默（不置 [failed] / 不回调宿主），后续切到分屏页时仍走正常建屏流程。
     *
     * @param viewW 设计坐标下的分屏视图宽（与 LauncherView 中 MapEmbed 布局参数一致）
     * @param viewH 设计坐标下的分屏视图高
     */
    fun prewarm(viewW: Int, viewH: Int) {
        if (!hostForeground || isShown) return
        if (!configured || !available || failed || appPkg.isEmpty()) {
            Logx.i(LogTags.NAV_UI, "分屏预热跳过", "reason" to "未配置/不可用/已失败", "embed" to diagnosticSummary())
            return
        }
        if (virtualDisplay != null || prewarmMode) {
            Logx.i(LogTags.NAV_UI, "分屏预热跳过", "reason" to "已有虚拟屏", "embed" to diagnosticSummary())
            return
        }
        if (viewW <= 0 || viewH <= 0) {
            Logx.w(LogTags.NAV_UI, "分屏预热跳过：尺寸非法", "view" to "${viewW}x$viewH")
            return
        }
        val start = SystemClock.uptimeMillis()
        val (pw, ph) = physicalSize(viewW, viewH)
        val reader = runCatching {
            ImageReader.newInstance(pw, ph, PixelFormat.RGBA_8888, 2)
        }.onFailure {
            Logx.w(LogTags.NAV_UI, "分屏预热创建离屏 Surface 失败", "size" to "${pw}x$ph", "reason" to "${it.javaClass.simpleName}: ${it.message}")
        }.getOrNull()
        if (reader == null) return
        prewarmFrames = 0
        reader.setOnImageAvailableListener({ r ->
            runCatching { r.acquireLatestImage()?.close() }
            // 虚拟屏刚建好时会先输出空白帧，只有启动应用后的帧才算预热首帧
            if (prewarmReader === r && prewarmMode && launched) {
                if (prewarmFrames == 0) {
                    val now = SystemClock.uptimeMillis()
                    Logx.i(
                        LogTags.NAV_UI, "分屏预热已出首帧",
                        "pkg" to appPkg, "display" to displayId,
                        "sinceLaunchMs" to (if (lastLaunchAt > 0) now - lastLaunchAt else now - start),
                        "size" to "${pw}x$ph",
                    )
                }
                prewarmFrames++
            }
        }, handler)
        val surface = runCatching { reader.surface }.getOrNull()
        if (surface == null) {
            runCatching { reader.close() }
            Logx.w(LogTags.NAV_UI, "分屏预热获取离屏 Surface 失败", "size" to "${pw}x$ph")
            return
        }
        prewarmReader = reader
        prewarmSurface = surface
        prewarmMode = true
        embeddedStartAt = start
        Logx.i(
            LogTags.NAV_UI, "分屏预热开始",
            "pkg" to appPkg, "view" to "${viewW}x$viewH", "size" to "${pw}x$ph",
            "density" to densityForScreen(), "singleTask" to isSingleTaskApp(),
            "tasks" to taskSnapshot(runningAppTasks()), "mainDisplay" to mainDisplaySnapshot(),
        )
        createVirtualDisplay(surface, viewW, viewH, offscreen = true)
    }

    private fun releasePrewarmSurface() {
        prewarmReader?.let { r ->
            runCatching { r.setOnImageAvailableListener(null, null) }
            runCatching { r.close() }
        }
        prewarmReader = null
        prewarmSurface?.let { runCatching { it.release() } }
        prewarmSurface = null
    }

    private fun schedulePrewarmCheck() {
        handler.removeCallbacks(prewarmCheck)
        prewarmChecks = 0
        handler.postDelayed(prewarmCheck, PREWARM_CHECK_MS)
    }

    private fun checkPrewarm() {
        if (!prewarmMode || displayId <= 0 || failed) return
        val tasks = runningAppTasks()
        val onOurs = tasks.any { isOnOurDisplay(it) == true }
        if (onOurs && prewarmFrames > 0) {
            Logx.i(
                LogTags.NAV_UI, "分屏预热就绪",
                "pkg" to appPkg, "display" to displayId, "prewarmFrames" to prewarmFrames,
                "elapsedMs" to (SystemClock.uptimeMillis() - embeddedStartAt),
                "tasks" to taskSnapshot(tasks), "vd" to virtualDisplaySnapshot(),
            )
            return
        }
        if (tasks.isNotEmpty() && !onOurs) {
            quietPrewarmFail("预热后任务未落到虚拟屏")
            return
        }
        prewarmChecks++
        if (prewarmChecks < PREWARM_CHECK_MAX) {
            Logx.d(LogTags.NAV_UI, "分屏预热等待应用任务", "attempt" to prewarmChecks, "display" to displayId)
            handler.postDelayed(prewarmCheck, PREWARM_CHECK_STEP_MS)
            return
        }
        quietPrewarmFail("预热超时未检测到虚拟屏任务")
    }

    // ------------------------------------------------------------------ 虚拟屏与输出面

    /** 离开分屏时暂停输出。保留虚拟屏上的任务，重新接入后必须等新首帧。 */
    private fun detachOutput() {
        handler.removeCallbacks(restoreFocus)
        handler.removeCallbacks(watchdog)
        if (prewarmMode) return
        if (launchPendingId > 0) {
            releaseDisplay()
            return
        }
        val surface = textureSurface ?: return
        runCatching { virtualDisplay?.surface = null }
        surface.release()
        textureSurface = null
        framesSeen = false
        readyNotified = false
        needsWake = true
        onLoading?.invoke()
    }

    private fun ensureDisplay(st: SurfaceTexture, w: Int, h: Int) {
        if (w <= 0 || h <= 0 || appPkg.isEmpty() || failed || !showingMap()) return
        val surface = Surface(st)
        textureSurface?.let { old -> if (old !== surface) runCatching { old.release() } }
        textureSurface = surface
        val existing = virtualDisplay
        if (existing != null) {
            val wasPrewarm = prewarmMode
            prewarmMode = false
            handler.removeCallbacks(prewarmCheck)
            val (pw, ph) = physicalSize(w, h)
            val changedSize = w != lastVW || h != lastVH
            lastVW = w
            lastVH = h
            vdW = pw
            vdH = ph
            surfaceAttachAt = SystemClock.uptimeMillis()
            framesSeen = false
            readyNotified = false
            needsWake = true
            onLoading?.invoke()
            runCatching {
                existing.surface = surface
                if (wasPrewarm || changedSize) existing.resize(pw, ph, densityForScreen())
            }.onFailure {
                Logx.w(
                    LogTags.NAV_UI, "分屏嵌入重接 Surface 失败",
                    "display" to displayId, "view" to "${w}x$h",
                    "reason" to "${it.javaClass.simpleName}: ${it.message}",
                )
                fail("分屏画面重连失败，请重试")
                return
            }
            applyTextureTransform()
            if (wasPrewarm) {
                Logx.i(
                    LogTags.NAV_UI, "分屏预热切入前台 Surface",
                    "display" to displayId, "pkg" to appPkg, "view" to "${w}x$h", "size" to "${pw}x$ph",
                    "prewarmFrames" to prewarmFrames, "vd" to virtualDisplaySnapshot(),
                    "tasks" to taskSnapshot(runningAppTasks()), "mainDisplay" to mainDisplaySnapshot(),
                )
                prewarmFrames = 0
                releasePrewarmSurface()
            } else {
                Logx.i(
                    LogTags.NAV_UI, "分屏嵌入重新接上 Surface",
                    "display" to displayId, "pkg" to appPkg, "view" to "${w}x$h",
                    "vd" to virtualDisplaySnapshot(), "tasks" to taskSnapshot(runningAppTasks()),
                )
            }
            if (launched) scheduleWatchdog()
            return
        }
        createVirtualDisplay(surface, w, h, offscreen = false)
    }

    private fun failCreate(reason: String, offscreen: Boolean) {
        if (offscreen) quietPrewarmFail(reason) else fail(reason)
    }

    private fun createVirtualDisplay(surface: Surface, viewW: Int, viewH: Int, offscreen: Boolean) {
        if (viewW <= 0 || viewH <= 0 || appPkg.isEmpty() || failed) return
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        if (dm == null) {
            failCreate("拿不到 DisplayManager", offscreen)
            return
        }
        // 虚拟屏按实际屏幕像素建屏（不再是设计像素），密度同比缩放以保持 dp 布局一致
        val (pw, ph) = physicalSize(viewW, viewH)
        val dpi = densityForScreen()
        val createStart = SystemClock.uptimeMillis()
        if (!offscreen) {
            embeddedStartAt = createStart
            surfaceAttachAt = createStart
        }
        // 左侧高德始终用原来的非 trusted 标志；仅右侧内嵌在 API 31+ 加 trusted（应用内跳转 Activity 需要）
        val displayFlags = if (rightPane && Build.VERSION.SDK_INT >= 31) {
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY or FLAG_TRUSTED
        } else {
            FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY
        }
        val vd = runCatching {
            dm.createVirtualDisplay(
                "E03 分屏", pw, ph, dpi,
                surface, displayFlags,
            )
        }.onFailure {
            Logx.w(
                LogTags.NAV_UI, "分屏嵌入建虚拟屏失败",
                "pkg" to appPkg, "size" to "${pw}x$ph", "density" to dpi, "offscreen" to offscreen,
                "reason" to "${it.javaClass.simpleName}: ${it.message}",
            )
        }.getOrNull()
        if (vd == null) {
            failCreate("createVirtualDisplay 失败（需 system 包）", offscreen)
            return
        }
        val setupStart = SystemClock.uptimeMillis()
        val createMs = setupStart - createStart
        virtualDisplay = vd
        displayId = runCatching { vd.display?.displayId ?: -1 }.getOrDefault(-1)
        if (displayId <= 0) {
            failCreate("拿不到虚拟屏 id", offscreen)
            return
        }
        lastVW = viewW
        lastVH = viewH
        vdW = pw
        vdH = ph
        if (!offscreen) applyTextureTransform()
        Logx.i(
            LogTags.NAV_UI,
            if (offscreen) "分屏预热虚拟屏就绪" else if (rightPane) "右侧嵌入虚拟屏就绪" else "高德嵌入虚拟屏就绪",
            "pkg" to appPkg, "display" to displayId, "size" to "${pw}x$ph", "density" to dpi,
            "view" to "${viewW}x$viewH", "createMs" to createMs, "offscreen" to offscreen,
            "vd" to virtualDisplaySnapshot(), "mainDisplay" to mainDisplaySnapshot(),
        )
        // 高德声明 screenOrientation=user，先锁定虚拟屏方向，避免启动时转为竖屏。
        // 保留 WM 的显示信息更新，否则旋转监听仍读到建屏时的横屏尺寸。
        val id = displayId
        lockPending = true
        Thread({
            runCatching {
                if (this@MapEmbed.displayId != id) return@runCatching
                lockDisplayOrientation(id)
                if (this@MapEmbed.displayId != id) return@runCatching
                lockDisplayRotation(id)
            }
            handler.post {
                if (this@MapEmbed.displayId == id) {
                    lockPending = false
                    Logx.i(LogTags.NAV_UI, "分屏嵌入显示锁定完成", "display" to id, "vd" to virtualDisplaySnapshot())
                }
            }
        }, "e03-pip-lock").apply { isDaemon = true }.start()
        createInputForwarder(displayId)
        startRotationWatcher()
        // 虚拟屏刚创建时 WMS 会先按主屏方向给一帧竖屏配置（670x1118），异步切回横屏后再启动应用，
        // 否则 MuMu 的标签页/任务监听会拿到竖屏配置把窗口转 90°（冷启动首次打开必现）
        waitLandscapeThenLaunch(displayId)
        Logx.d(LogTags.NAV_UI, "分屏嵌入建屏准备完成", "setupMs" to (SystemClock.uptimeMillis() - setupStart), "offscreen" to offscreen)
    }

    private var launchPendingId = -1
    private var launchWaits = 0
    private var lastLaunchAt = 0L
    private var launchFailureDetail = ""
    private val launchPoll = Runnable { pollLaunch() }
    private var rotationListener: DisplayManager.DisplayListener? = null

    private fun waitLandscapeThenLaunch(id: Int) {
        launchPendingId = id
        launchWaits = 0
        lockWaits = 0
        // 给 WMS 约 180ms 把虚拟屏方向配置从创建初的竖屏翻转处理成横屏，再启动应用
        handler.postDelayed(launchPoll, 180L)
    }

    private fun pollLaunch() {
        val id = launchPendingId
        if (id <= 0 || id != displayId || virtualDisplay == null) return
        if (!hostForeground || (!prewarmMode && (!showingMap() || textureSurface == null))) {
            releaseDisplay()
            return
        }
        if (lockPending) {
            // 等后台的锁方向/冻结旋转完成（与 180ms 横屏等待重叠，通常此时已完成）
            if (lockWaits++ < 250) {
                handler.postDelayed(launchPoll, 20L)
                return
            }
            failCreate("分屏方向锁定超时，请重试", prewarmMode)
            return
        }
        val dm = android.util.DisplayMetrics()
        val rotation = runCatching { virtualDisplay!!.display.rotation }.getOrDefault(-1)
        val orientationOk = runCatching {
            val d = virtualDisplay!!.display
            @Suppress("DEPRECATION")
            d.getRealMetrics(dm)
            d.isValid && if (rightPane) {
                if (vdW < vdH) SplitLaunchPolicy.portraitReady(dm.widthPixels, dm.heightPixels, rotation)
                else rotation == 0 && dm.widthPixels == vdW && dm.heightPixels == vdH
            } else {
                SplitLaunchPolicy.landscapeReady(dm.widthPixels, dm.heightPixels, rotation)
            }
        }.getOrDefault(false)
        // 方向没归零时持续补救（忽略方向请求 + 冻结虚拟屏旋转到 0°），最多多等约 1.2s
        if (!orientationOk && launchWaits == 5) {
            lockDisplayOrientation(id)
            lockDisplayRotation(id)
        }
        val maxWaits = if (rotation == android.view.Surface.ROTATION_0) 25 else 60
        if (orientationOk || launchWaits >= maxWaits) {
            launchPendingId = -1
            Logx.i(
                LogTags.NAV_UI,
                "分屏嵌入启动时机",
                "waits" to launchWaits,
                (if (rightPane) "rightOrientation" else "landscape") to orientationOk,
                "rotation" to rotation,
                "real" to "${dm.widthPixels}x${dm.heightPixels}",
                "vd" to virtualDisplaySnapshot(),
                "mainDisplay" to mainDisplaySnapshot(),
                "offscreen" to prewarmMode,
            )
            if (orientationOk) {
                launch(id)
            } else {
                failCreate(if (rightPane) "分屏方向未就绪，请重试" else "分屏未能切换到横屏，请重试", prewarmMode)
            }
            return
        }
        launchWaits++
        handler.postDelayed(launchPoll, 20L)
    }

    /** 虚拟屏忽略 Activity 方向请求：避免高德启动瞬间把虚拟屏转成竖屏/触发外层窗口旋转。 */
    private fun lockDisplayOrientation(id: Int) {
        for ((svc, m) in PipApi.ignoreOrientation) {
            if (m.parameterTypes.size != 2) continue
            val ok = runCatching {
                m.isAccessible = true
                if (m.parameterTypes[0] == Int::class.javaPrimitiveType) m.invoke(svc, id, true) else m.invoke(svc, true, id)
                true
            }.getOrDefault(false)
            if (ok) {
                Logx.i(LogTags.NAV_UI, "分屏嵌入锁定虚拟屏方向", "display" to id, "params" to m.parameterTypes.size)
                return
            }
        }
        Logx.w(LogTags.NAV_UI, "分屏嵌入锁定虚拟屏方向失败", "display" to id)
    }

    /**
     * 冻结虚拟屏旋转到 0°（WMS.freezeDisplayRotation(displayId, rotation)）。
     * 与 setIgnoreOrientationRequest 互补：部分设备/模拟器（如 MuMu 冷启动）创建虚拟屏时已带着
     * 主屏的 90° 旋转，仅忽略方向请求不会把已旋转的配置转回 0°，高德内容就会横躺着显示。
     */
    private fun lockDisplayRotation(id: Int) {
        val pair = PipApi.freezeRotation ?: return
        val ok = runCatching {
            pair.second.isAccessible = true
            pair.second.invoke(pair.first, id, Surface.ROTATION_0)
            true
        }.onFailure {
            Logx.d(LogTags.NAV_UI, "分屏嵌入冻结虚拟屏旋转失败", "display" to id, "reason" to it.message)
        }.getOrDefault(false)
        if (ok) Logx.i(LogTags.NAV_UI, "分屏嵌入冻结虚拟屏旋转", "display" to id, "rotation" to 0)
    }

    private fun unfreezeDisplayRotation(id: Int) {
        val pair = PipApi.thawRotation ?: return
        runCatching {
            pair.second.isAccessible = true
            pair.second.invoke(pair.first, id)
        }
    }

    /** 启动后监听虚拟屏旋转：若仍有应用把虚拟屏转成 90°/270°，立刻重新锁方向 + 冻结回 0°。 */
    private fun startRotationWatcher() {
        val dm = runCatching { context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager }.getOrNull() ?: return
        val listener = object : DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) {
                if (displayId == this@MapEmbed.displayId && !failed) {
                    failCreate("分屏显示已断开，请重试", prewarmMode)
                }
            }
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != this@MapEmbed.displayId || failed) return
                val rot = runCatching { virtualDisplay?.display?.rotation }.getOrDefault(Surface.ROTATION_0)
                if (rot != Surface.ROTATION_0) {
                    Logx.w(
                        LogTags.NAV_UI, "分屏嵌入检测到虚拟屏旋转异常",
                        "display" to displayId, "rotation" to rot,
                        "vd" to virtualDisplaySnapshot(), "mainDisplay" to mainDisplaySnapshot(),
                    )
                    lockDisplayOrientation(displayId)
                    lockDisplayRotation(displayId)
                }
            }
        }
        runCatching { dm.registerDisplayListener(listener, handler) }
        rotationListener = listener
    }

    private fun stopRotationWatcher() {
        val dm = runCatching { context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager }.getOrNull()
        rotationListener?.let { l -> runCatching { dm?.unregisterDisplayListener(l) } }
        rotationListener = null
    }

    /** 拖动分屏时分隔条时暂停虚拟屏 resize，松手再一次性 resize。 */
    fun beginPreviewResize() {
        resizePreview = true
        pendingViewW = 0
        pendingViewH = 0
    }

    /** 结束拖动预览：按最新视图尺寸做一次虚拟屏 resize。 */
    fun endPreviewResize() {
        if (!resizePreview) return
        resizePreview = false
        val w = pendingViewW
        val h = pendingViewH
        pendingViewW = 0
        pendingViewH = 0
        if (w > 0 && h > 0) resizeDisplay(w, h)
        post { updateTapExcludeRegion() }
    }

    /**
     * 首帧看门狗：Android 冷启动高德可能需要数秒（实车更慢），旧版 4s/6s 就释放虚拟屏会把
     * 正在启动的任务踢回主屏，轻则占位/黑屏，重则连同系统窗口状态一起卡死。
     * 现在只要虚拟屏上已有任务或还没看到任务，就按 5s 逐次延长（最多 3 次，约 21s）再判失败。
     */
    private val watchdog: Runnable = object : Runnable {
        override fun run() {
            if (!showingMap() || displayId <= 0 || !launched || framesSeen || failed || prewarmMode) return
            val tasks = runningAppTasks()
            val states = tasks.map { isOnOurDisplay(it) }
            val hasOrUnknown = states.any { it != false }
            // 右侧任务已落到本屏但没有首帧时只重接一次。重接后 surfaceAttachAt 晚于 lastLaunchAt。
            if (rightPane && watchdogExtends == WATCHDOG_MAX_EXTENDS && surfaceAttachAt <= lastLaunchAt &&
                states.contains(true) && texture.isAvailable) {
                val st = surfaceTexture
                if (st != null) {
                    detachOutput()
                    ensureDisplay(st, texture.width, texture.height)
                    return
                }
            }
            if (surfaceAttachAt <= lastLaunchAt && watchdogExtends < WATCHDOG_MAX_EXTENDS && (hasOrUnknown || states.isEmpty())) {
                watchdogExtends++
                Logx.i(
                    LogTags.NAV_UI, "分屏嵌入等待首帧延长",
                    "pkg" to appPkg, "display" to displayId, "extend" to watchdogExtends,
                    "onDisplay" to hasOrUnknown, "tasks" to taskSnapshot(tasks),
                    "mainDisplay" to mainDisplaySnapshot(),
                )
                handler.postDelayed(this, WATCHDOG_EXTEND_MS)
                return
            }
            fail("「${appLabel.ifEmpty { "分屏应用" }}」未能在分屏中显示，可能不支持多屏")
        }
    }

    private fun scheduleWatchdog() {
        handler.removeCallbacks(watchdog)
        handler.removeCallbacks(prewarmCheck)
        watchdogExtends = 0
        handler.postDelayed(watchdog, BLACK_TIMEOUT_MS)
    }

    private fun resizeDisplay(w: Int, h: Int) {
        val vd = virtualDisplay ?: return
        if (w <= 0 || h <= 0) return
        if (resizePreview) {
            pendingViewW = w
            pendingViewH = h
            applyTextureTransform()
            return
        }
        if (w == lastVW && h == lastVH) {
            applyTextureTransform()
            return
        }
        lastVW = w
        lastVH = h
        val (pw, ph) = physicalSize(w, h)
        vdW = pw
        vdH = ph
        applyTextureTransform()
        runCatching { vd.resize(pw, ph, densityForScreen()) }
        Logx.d(LogTags.NAV_UI, "分屏嵌入虚拟屏改尺寸", "size" to "${pw}x$ph", "view" to "${w}x$h")
    }

    /**
     * 虚拟屏按实际屏幕像素建屏（比设计像素小），TextureView 的缓冲按 1:1 视图像素绘制，
     * 需要用 setTransform 把低分辨率纹理放大回视图尺寸，才能铺满且物理像素 1:1。
     */
    private fun applyTextureTransform() {
        val vw = texture.width
        val vh = texture.height
        if (vw <= 0 || vh <= 0 || vdW <= 0 || vdH <= 0) {
            texture.setTransform(null)
            return
        }
        val sx = vw.toFloat() / vdW
        val sy = vh.toFloat() / vdH
        if (kotlin.math.abs(sx - 1f) < 0.002f && kotlin.math.abs(sy - 1f) < 0.002f) {
            texture.setTransform(null)
        } else {
            texture.setTransform(Matrix().apply { setScale(sx, sy) })
        }
    }

    private fun buildLaunchIntent(multipleTask: Boolean = false): android.content.Intent? {
        val pm = context.packageManager
        // 高德直接用 MainMapActivity：走 launcher 的 UsbFillActivity 会把 MainMapActivity 落回主屏（实测）；
        // 其它应用一律用各自 launcher intent。
        val intent = if (SplitScreen.isAmap(appPkg)) {
            val main = ComponentName(appPkg, SplitScreen.AMAP_MAIN_ACTIVITY)
            val hasMain = runCatching { pm.getActivityInfo(main, 0) }.isSuccess
            if (hasMain) {
                android.content.Intent().setComponent(main)
            } else {
                runCatching { pm.getLaunchIntentForPackage(appPkg) }.getOrNull()
            }
        } else {
            runCatching { pm.getLaunchIntentForPackage(appPkg) }.getOrNull()
        } ?: return null
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        if (multipleTask) intent.addFlags(android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
        return intent
    }

    private fun startOnDisplay(intent: android.content.Intent, displayId: Int): Boolean = runCatching {
        val cls = Class.forName("android.app.ActivityOptions")
        val opts = cls.getMethod("makeBasic").invoke(null)
        cls.getMethod("setLaunchDisplayId", Int::class.javaPrimitiveType).invoke(opts, displayId)
        val bundle = cls.getMethod("toBundle").invoke(opts) as Bundle
        // 用 Application context 启动（无 resultTo/来源 Activity）：不带来源任务，
        // 避开 MuMu 标签页监听按「新任务」给虚拟屏应用开标签并切走窗口（首启旋转 90° 根因）
        context.applicationContext.startActivity(intent, bundle)
        true
    }.onFailure {
        val msg = it.message.orEmpty()
        if (it is SecurityException || msg.contains("Permission Denial") || msg.contains("launchDisplayId")) {
            launchFailureDetail = "缺少分屏权限，请检查 system 版与车机平台证书"
        }
        Logx.w(
            LogTags.NAV_UI, "分屏嵌入启动失败",
            "pkg" to appPkg, "display" to displayId, "prewarm" to prewarmMode,
            "reason" to "${it.javaClass.simpleName}: $msg",
        )
    }.getOrDefault(false)

    private fun restartExternalApp(task: AppTask?): Boolean {
        val pm = context.packageManager
        val uid = runCatching { pm.getApplicationInfo(appPkg, 0).uid }.getOrNull() ?: return false
        // 保护桌面、关键应用、系统 UID 和共享进程。无任务时只处理仍存活的目标进程。
        if (AppManager.isProtected(context, appPkg) || uid < 10000 ||
            pm.getPackagesForUid(uid)?.singleOrNull() != appPkg) return task == null
        if (task == null) {
            val am = context.getSystemService(ActivityManager::class.java)
            if (am.runningAppProcesses?.none { it.uid == uid && appPkg in it.pkgList } != false) return true
        }
        val current = queryAppTasks() ?: return false
        if (task == null) {
            if (current.isNotEmpty()) return false
        } else if (!canReclaim(current) || current.single().taskId != task.taskId ||
            current.single().displayId != task.displayId) return false
        if (!AppManager.forceStop(context, appPkg)) return false
        Logx.i(LogTags.NAV_UI, "主动分屏停止外部应用", "pkg" to appPkg, "task" to task?.taskId)
        return queryAppTasks()?.isEmpty() == true
    }

    private fun canReclaim(tasks: List<AppTask>): Boolean {
        val task = tasks.singleOrNull() ?: return false
        // MuMu 的独立全屏标签也可能位于外接物理屏。真实车机只认主屏。
        val tab = task.displayId > 0 && tabSender != null && runCatching {
            val d = context.getSystemService(DisplayManager::class.java).getDisplay(task.displayId)
            Display::class.java.getMethod("getType").invoke(d) == 2 && d.flags and Display.FLAG_PRIVATE == 0
        }.getOrDefault(false)
        return SplitLaunchPolicy.canReclaim(task.taskId, task.displayId, task.owned, tab)
    }

    private fun occupiedElsewhere(tasks: List<AppTask>, trigger: String) {
        if (prewarmMode) {
            quietPrewarmFail("任务隔离：应用已在其它屏运行($trigger)")
            return
        }
        occupied = canReclaim(tasks)
        val reason = if (occupied) "「${appLabel.ifEmpty { appPkg }}」正在主屏运行" else "无法确认唯一主屏任务，已保留原任务，请手动关闭后重试"
        Logx.w(
            LogTags.NAV_UI, "分屏嵌入任务在其它屏，保持任务隔离不自动迁移",
            "pkg" to appPkg, "display" to displayId, "trigger" to trigger,
            "others" to taskSnapshot(tasks), "mainDisplay" to mainDisplaySnapshot(),
        )
        fail(reason)
    }

    private fun launch(displayId: Int) {
        if (launched || appPkg.isEmpty()) return
        lastLaunchAt = SystemClock.uptimeMillis()
        framesSeen = false
        watchdogExtends = 0
        launchFailureDetail = ""
        if (Build.VERSION.SDK_INT <= 28) needsWake = true
        val existing = queryAppTasks() ?: return failCreate("无法确认分屏任务所在屏幕，请重试", prewarmMode)
        val reclaim = allowReclaim && showingMap() && !prewarmMode
        allowReclaim = false
        val pairs = existing.map { it to isOnOurDisplay(it) }
        val ours = pairs.filter { it.second == true }.map { it.first }
        val others = pairs.filter { it.second != true }.map { it.first }
        if (ours.isNotEmpty()) {
            launched = true
            Logx.i(
                LogTags.NAV_UI, "分屏嵌入复用虚拟屏既有任务",
                "pkg" to appPkg, "display" to displayId, "taskId" to ours.first().taskId,
                "tasks" to taskSnapshot(existing),
            )
            if (prewarmMode) schedulePrewarmCheck() else scheduleWatchdog()
            return
        }
        // 网易云车机版允许多实例，但双开 RN 播放页实测会耗尽同一进程的堆。
        val singleTask = isSingleTaskApp() ||
            (rightPane && appPkg == com.e03.launcher.core.media.MediaSources.NETEASE_PACKAGE)
        val action = SplitLaunchPolicy.decide(
            hasOwnTask = false,
            otherTaskCount = others.size,
            singleTaskApp = singleTask,
            explicitReclaim = reclaim,
            offscreenPrewarm = prewarmMode,
        )
        Logx.i(
            LogTags.NAV_UI, "分屏嵌入启动决策",
            "pkg" to appPkg, "display" to displayId, "action" to action.name,
            "singleTask" to singleTask, "otherTasks" to others.size,
            "reclaim" to reclaim, "prewarm" to prewarmMode,
            "tasks" to taskSnapshot(existing), "mainDisplay" to mainDisplaySnapshot(),
        )
        when (action) {
            SplitLaunchPolicy.Action.REUSE_OWN -> return
            SplitLaunchPolicy.Action.OCCUPIED -> {
                occupiedElsewhere(others, "launch")
                return
            }
            SplitLaunchPolicy.Action.ABORT_PREWARM -> {
                quietPrewarmFail("任务隔离：应用已在其它屏运行")
                return
            }
            SplitLaunchPolicy.Action.RECLAIM_AND_START -> {
                if (!canReclaim(others)) {
                    occupiedElsewhere(others, "reclaim")
                    return
                }
            }
            SplitLaunchPolicy.Action.START_NEW -> Unit
        }
        val intent = buildLaunchIntent(multipleTask = !singleTask) ?: run {
            if (prewarmMode) quietPrewarmFail("无法构建启动 Intent") else fail("无法启动「${appLabel.ifEmpty { appPkg }}」")
            return
        }
        if (reclaim && !restartExternalApp(others.singleOrNull())) {
            fail("无法安全重启「${appLabel.ifEmpty { appPkg }}」，请手动关闭后重试")
            return
        }
        val ok = startOnDisplay(intent, displayId)
        launched = ok
        if (ok) {
            if (rightPane) handler.postDelayed(muMuTabClean, 120L)
            if (rightPane && Build.VERSION.SDK_INT >= 29) {
                for (delay in longArrayOf(0L, 60L, 140L, 260L, 450L)) handler.postDelayed(startupFocus, delay)
            }
            Logx.i(
                LogTags.NAV_UI, "分屏嵌入已启动",
                "pkg" to appPkg, "display" to displayId, "multipleTask" to !singleTask,
                "mode" to if (prewarmMode) "prewarm" else "normal",
                "tasksBefore" to taskSnapshot(existing), "mainDisplay" to mainDisplaySnapshot(),
            )
            if (prewarmMode) schedulePrewarmCheck() else scheduleWatchdog()
        } else {
            val reason = launchFailureDetail.ifEmpty { "启动「${appLabel.ifEmpty { appPkg }}」失败" }
            if (prewarmMode) quietPrewarmFail(reason) else fail(reason)
        }
    }

    private fun createInputForwarder(id: Int) {
        val im = PipApi.inputManager
        inputManager = im
        inputForwarder = runCatching {
            im?.javaClass?.getMethod("createInputForwarder", Int::class.javaPrimitiveType)?.invoke(im, id)
        }.getOrNull()
        forwardMethod = inputForwarder?.javaClass?.methods?.firstOrNull {
            it.name == "forwardEvent" && it.parameterTypes.size == 1 &&
                it.parameterTypes[0].isAssignableFrom(MotionEvent::class.java)
        }?.apply { isAccessible = true }
        injectMethod = PipApi.injectInputEvent?.also { it.isAccessible = true }
        setDisplayIdMethod = PipApi.setDisplayId?.also { it.isAccessible = true }
        Logx.i(
            LogTags.NAV_UI, "高德嵌入触摸通道", "display" to id,
            "forwarder" to (forwardMethod != null), "inject" to (injectMethod != null && setDisplayIdMethod != null),
            "vd" to "${vdW}x$vdH",
        )
    }

    private fun forwardTouch(event: MotionEvent): Boolean {
        if (!framesSeen || alpha <= 0f || !showingMap() || displayId <= 0 || texture.width <= 0 || texture.height <= 0) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            handler.removeCallbacks(restoreFocus)
            (parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
        }
        val copy = scaledTouch(event)
        val forward = forwardMethod
        val result = runCatching {
            if (forward != null) {
                forward.invoke(inputForwarder, copy) == true
            } else {
                val setId = setDisplayIdMethod ?: return@runCatching false
                setId.invoke(copy, displayId)
                injectMethod?.invoke(inputManager, copy, 0) == true
            }
        }
        val ok = result.getOrDefault(false)
        if (!ok && event.actionMasked == MotionEvent.ACTION_DOWN) {
            Logx.w(
                LogTags.NAV_UI, "高德嵌入触摸失败",
                "channel" to (forward?.name ?: "injectInputEvent"), "display" to displayId,
                "x" to event.x, "y" to event.y, "scaledX" to copy.x, "scaledY" to copy.y,
                "view" to "${texture.width}x${texture.height}", "vd" to "${vdW}x$vdH",
                "reason" to (result.exceptionOrNull()?.toString() ?: "无可用通道或系统拒绝转发"),
            )
            fail("无法转发分屏触摸，请检查系统权限后重试")
        }
        copy.recycle()
        // 手势结束前不抢焦点，避免拖动或缩放途中被切走。
        if (event.actionMasked == MotionEvent.ACTION_UP || event.actionMasked == MotionEvent.ACTION_CANCEL) {
            handler.postDelayed(restoreFocus, 180L)
            if (rightPane) {
                handler.postDelayed(restoreFocus, 650L)
                handler.postDelayed(restoreFocus, 1500L)
                handler.postDelayed(muMuTabClean, 350L)
            }
        }
        return true
    }

    private fun scaledTouch(event: MotionEvent): MotionEvent {
        val sx = vdW.toFloat() / texture.width
        val sy = vdH.toFloat() / texture.height
        val count = event.pointerCount
        if (count > coords.size) {
            properties = Array(count) { MotionEvent.PointerProperties() }
            coords = Array(count) { MotionEvent.PointerCoords() }
        }
        for (i in 0 until count) {
            event.getPointerProperties(i, properties[i])
            event.getPointerCoords(i, coords[i])
            coords[i].x *= sx
            coords[i].y *= sy
        }
        return MotionEvent.obtain(
            event.downTime, event.eventTime, event.action, count, properties, coords,
            event.metaState, event.buttonState, event.xPrecision * sx, event.yPrecision * sy,
            event.deviceId, event.edgeFlags, event.source, SplitLaunchPolicy.touchFlags(Build.VERSION.SDK_INT, event.flags),
        )
    }

    /**
     * 把系统输入焦点切回主屏的桌面任务（setFocusedTask / setFocusedRootTask）。
     * 仅 Android 10+ 多屏多 resume 可用：Android 9 全局同时只有一个 Activity 能 RESUMED，
     * 把焦点抢回主屏会暂停虚拟屏里的承载应用（高德停画/销毁渲染面 → 分屏冻结）。
     */
    private fun restoreLauncherFocus(force: Boolean = false, trigger: String = "分屏交互结束") {
        if (Build.VERSION.SDK_INT < 29 || !showingMap() || displayId <= 0) return
        if (!force && (!framesSeen || hasWindowFocus())) return
        if (!force && runningAppTasks().none { isOnOurDisplay(it) == true }) return
        val methods = PipApi.focus
        if (methods.isEmpty()) {
            Logx.w(LogTags.NAV_UI, "焦点回收跳过", "trigger" to trigger, "reason" to "无焦点方法", "display" to displayId)
            return
        }
        var taskId = launcherTaskId
        var rootId = launcherRootTaskId
        if (taskId <= 0) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            if (am == null) {
                Logx.w(LogTags.NAV_UI, "焦点回收跳过", "trigger" to trigger, "reason" to "无 ActivityManager")
                return
            }
            @Suppress("DEPRECATION")
            val tasks = runCatching { am.getRunningTasks(80) }.getOrNull()
            if (tasks == null) {
                Logx.w(LogTags.NAV_UI, "焦点回收跳过", "trigger" to trigger, "reason" to "取任务列表失败")
                return
            }
            val own = tasks.firstOrNull { t ->
                val base = PipApi.taskBase?.let { runCatching { it.get(t) as? ComponentName }.getOrNull() }
                val top = PipApi.taskTop?.let { runCatching { it.get(t) as? ComponentName }.getOrNull() }
                base?.packageName == context.packageName || top?.packageName == context.packageName
            } ?: run {
                Logx.w(LogTags.NAV_UI, "焦点回收跳过", "trigger" to trigger, "reason" to "未找到本桌面任务", "tasks" to tasks.size)
                return
            }
            taskId = PipApi.taskId?.let { runCatching { it.getInt(own) }.getOrNull() }
                ?: PipApi.taskPublicId?.let { runCatching { it.getInt(own) }.getOrNull() } ?: return
            rootId = PipApi.taskParent?.let { runCatching { it.getInt(own) }.getOrNull() }?.takeIf { it > 0 } ?: taskId
            launcherTaskId = taskId
            launcherRootTaskId = rootId
        }
        var lastError: String? = null
        for ((svc, m) in methods.sortedBy { if (it.second.name == "setFocusedTask") 0 else 1 }) {
            val id = if (m.name == "setFocusedRootTask") rootId else taskId
            val result = runCatching {
                m.isAccessible = true
                when (m.parameterTypes.size) {
                    1 -> m.invoke(svc, id)
                    2 -> {
                        val second: Any = if (m.parameterTypes[1] == Boolean::class.javaPrimitiveType) true else 0
                        m.invoke(svc, id, second)
                    }
                    else -> return@runCatching false
                }
                true
            }
            if (result.getOrDefault(false)) {
                Logx.i(
                    LogTags.NAV_UI, "已请求恢复桌面焦点",
                    "trigger" to trigger, "method" to m.name, "taskId" to taskId, "rootId" to rootId,
                    "display" to displayId, "targetDisplay" to display?.displayId,
                )
                return
            }
            val err = result.exceptionOrNull()
            lastError = if (err != null) {
                "${err.javaClass.simpleName}: ${err.message}"
            } else {
                "method=${m.name} returns false"
            }
        }
        Logx.w(
            LogTags.NAV_UI, "焦点回收失败",
            "trigger" to trigger, "taskId" to taskId, "rootId" to rootId, "display" to displayId,
            "methods" to methods.joinToString("+") { it.second.name }, "reason" to (lastError ?: "all failed"),
        )
    }

    /** 仅右侧内嵌：释放虚拟屏前先清理落在本虚拟屏上的该应用任务，避免系统把任务搬回主屏整页弹出。 */
    private fun removeTasksOnOwnDisplay() {
        if (!rightPane || displayId <= 0) return
        val id = displayId
        for (t in runningAppTasks()) {
            if (!t.owned || t.displayId != id || t.taskId <= 0) continue
            val removed = removeTaskById(t.taskId, "释放虚拟屏清理任务")
            Logx.i(
                LogTags.NAV_UI, "释放虚拟屏前清理任务",
                "pkg" to appPkg, "display" to id, "taskId" to t.taskId, "removed" to removed,
            )
        }
    }

    /**
     * 仅右侧内嵌 + 仅 MuMu 模拟器：trusted 虚拟屏任务获得焦点会让 MuMu 宿主把它当标签页打开，
     * 只通知宿主隐藏本屏标签，保留 Android 任务。
     */
    private fun closeNemuTabsOnRight() {
        if (!rightPane || displayId <= 0) return
        val (manager, send) = tabSender ?: return
        for (t in runningAppTasks()) {
            if (!t.owned || t.displayId != displayId || t.taskId <= 0) continue
            val json = "{\"uri\":\"player/tab\",\"need_response\":false,\"params\":{\"id\":\"task:${t.taskId}\",\"action\":\"close\"}}"
            runCatching { send.invoke(manager, "rom_to_shell", json) }
        }
    }

    private fun releaseDisplay() {
        if (displayId > 0 || prewarmMode) {
            Logx.d(LogTags.NAV_UI, "分屏嵌入释放虚拟屏", "pkg" to appPkg, "display" to displayId, "prewarm" to prewarmMode)
        }
        if (rightPane) removeTasksOnOwnDisplay()
        handler.removeCallbacks(restoreFocus)
        handler.removeCallbacks(startupFocus)
        handler.removeCallbacks(muMuTabClean)
        stopRotationWatcher()
        if (displayId > 0) unfreezeDisplayRotation(displayId)
        handler.removeCallbacks(launchPoll)
        handler.removeCallbacks(watchdog)
        handler.removeCallbacks(prewarmCheck)
        launchPendingId = -1
        lockPending = false
        lockWaits = 0
        rotationRetried = false
        inputForwarder = null
        forwardMethod = null
        inputManager = null
        injectMethod = null
        setDisplayIdMethod = null
        runCatching { virtualDisplay?.surface = null }
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        releasePrewarmSurface()
        textureSurface?.let { runCatching { it.release() } }
        textureSurface = null
        displayId = -1
        launched = false
        framesSeen = false
        readyNotified = false
        vdW = 0
        vdH = 0
        lastVW = 0
        lastVH = 0
        launcherTaskId = -1
        launcherRootTaskId = -1
        watchdogExtends = 0
        healthMisses = 0
        healthRelaunchStreak = 0
        lastHealthRelaunchAt = 0L
        lastHealthTickAt = 0L
        lastWakeAt = 0L
        needsWake = false
        embeddedStartAt = 0L
        surfaceAttachAt = 0L
        prewarmMode = false
        prewarmFrames = 0
        prewarmChecks = 0
        allowReclaim = false
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed && !resizePreview) post { updateTapExcludeRegion() }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) allowReclaim = false
        if (changedView === this) {
            Logx.i(
                LogTags.NAV_UI, "分屏嵌入可见性变化",
                "visibility" to visibility, "isShown" to isShown,
                "textureAvail" to texture.isAvailable, "embed" to diagnosticSummary(),
            )
        }
        if (showingMap()) {
            post {
                if (!showingMap()) return@post
                updateTapExcludeRegion()
                ensureAlive()
            }
        } else {
            detachOutput()
        }
    }

    /** 桌面退到后台（Activity onStop）：Android 9 单 resumed 下回桌面需要补一次唤醒。 */
    fun onHostStopped() {
        allowReclaim = false
        hostForeground = false
        Logx.i(
            LogTags.NAV_UI, "分屏宿主退到后台",
            "embed" to diagnosticSummary(), "tasks" to taskSnapshot(runningAppTasks()),
        )
        if (prewarmMode && !launched) releaseDisplay() else detachOutput()
    }

    /** 桌面回到前台（Activity onResume 且当前在分屏页）：立即体检输出面 / 任务归属，避免停在旧帧。 */
    fun onHostResumed() {
        hostForeground = true
        if (!isShown) return
        Logx.i(
            LogTags.NAV_UI, "分屏宿主回到前台",
            "embed" to diagnosticSummary(), "textureAvail" to texture.isAvailable,
            "view" to "${texture.width}x${texture.height}",
            "tasks" to taskSnapshot(runningAppTasks()),
        )
        if (Build.VERSION.SDK_INT <= 28) needsWake = true
        ensureAlive()
    }

    /**
     * 分屏应用任务被关闭/清空/挪到别的屏后：
     * - 任务还在其它屏 → 任务隔离，不自动迁移，转占位提示；
     * - 任务完全消失 → 自动重新拉起（虚拟屏独立实例）；
     * 同时承担 Android 9 的补唤醒（不抢主屏焦点）。
     */
    fun ensureAlive() {
        if (!showingMap() || !available || failed || appPkg.isEmpty() || !texture.isAvailable) return
        if (displayId <= 0 || prewarmMode || textureSurface?.isValid != true) {
            surfaceTexture?.let { ensureDisplay(it, texture.width, texture.height) }
        } else {
            healSurfaceIfNeeded()
        }
        if (prewarmMode || displayId <= 0 || launchPendingId > 0) return
        checkRunningTask(periodic = false)
    }

    /**
     * 分屏页可见时的周期体检（由宿主 1s ticker 调用，内部节流到 2s）：
     * 1) VirtualDisplay 输出面丢失则重绑（不重启应用）；
     * 2) 承载任务不在虚拟屏：若在其它屏则任务隔离提示；完全消失连续 2 次则重新拉起；
     * 3) 连续失败达到上限则回退失败占位，交给用户重试，避免无限重启。
     */
    fun healthTick() {
        if (!showingMap() || !available || failed || appPkg.isEmpty()) return
        val now = SystemClock.uptimeMillis()
        if (now - lastHealthTickAt < HEALTH_INTERVAL_MS) return
        lastHealthTickAt = now
        if (rightPane) {
            // 右侧内嵌应用启动首页/详情页可能把焦点拉回虚拟屏，仅右侧实例做周期兜底
            restoreLauncherFocus(force = true, trigger = "周期焦点回收")
        }
        if (displayId <= 0 || prewarmMode || textureSurface?.isValid != true) {
            ensureAlive()
            return
        }
        if (launchPendingId > 0) return
        if (virtualDisplay?.display?.rotation != Surface.ROTATION_0) {
            // 体检可能早于旋转回调，给 WM 一轮时间完成回正。
            if (rotationRetried) fail("分屏方向异常，请重试") else {
                rotationRetried = true
                lockDisplayRotation(displayId)
            }
            return
        }
        rotationRetried = false
        healSurfaceIfNeeded()
        if (!failed) checkRunningTask(periodic = true)
    }

    private fun checkRunningTask(periodic: Boolean) {
        val tasks = queryAppTasks() ?: return
        if (tasks.any { isOnOurDisplay(it) == true }) {
            healthMisses = 0
            wakeEmbeddedTaskIfNeeded()
            return
        }
        // 刚启动时任务列表可能滞后；体检连续两次未命中再处理。
        if (periodic && ++healthMisses < 2) return
        healthMisses = 0
        if (SystemClock.uptimeMillis() - lastLaunchAt < 3000L) return
        if (tasks.isNotEmpty()) {
            occupiedElsewhere(tasks, if (periodic) "healthTick" else "ensureAlive")
        } else if (healthRelaunchStreak >= MAX_RELAUNCH) {
            fail("分屏应用多次恢复失败，请点击重试")
        } else {
            relaunchForMissing("任务已消失")
        }
    }

    private fun relaunchForMissing(reason: String) {
        val now = SystemClock.uptimeMillis()
        if (now - lastHealthRelaunchAt < RELAUNCH_COOLDOWN_MS) return
        lastHealthRelaunchAt = now
        healthRelaunchStreak++
        launched = false
        framesSeen = false
        readyNotified = false
        lastLaunchAt = 0L
        embeddedStartAt = now
        surfaceAttachAt = now
        allowReclaim = false
        handler.removeCallbacks(watchdog)
        Logx.i(
            LogTags.NAV_UI, "分屏嵌入任务不在虚拟屏，重新拉起",
            "pkg" to appPkg, "display" to displayId, "reason" to reason, "attempt" to healthRelaunchStreak,
            "tasks" to taskSnapshot(runningAppTasks()), "mainDisplay" to mainDisplaySnapshot(),
        )
        onLoading?.invoke()
        waitLandscapeThenLaunch(displayId)
    }

    /** VirtualDisplay 输出面丢失/绑的是旧 Surface → 重新绑定（不重启应用）。 */
    private fun healSurfaceIfNeeded() {
        val vd = virtualDisplay ?: return
        val live = textureSurface ?: return
        if (!live.isValid) return
        val getter = PipApi.vdSurface ?: return
        val current = runCatching { getter.invoke(vd) as? Surface }.getOrElse { return }
        if (current !== live) {
            Logx.w(
                LogTags.NAV_UI, "分屏嵌入输出面丢失，重新绑定",
                "display" to displayId, "wasNull" to (current == null || !current.isValid),
                "tasks" to taskSnapshot(runningAppTasks()), "vd" to virtualDisplaySnapshot(),
            )
            surfaceTexture?.let { ensureDisplay(it, texture.width, texture.height) }
        }
    }

    /** Android 9（API 28）单 resumed：把焦点限定在自己的虚拟屏栈上补一次 onResume，不碰主屏任务、不重发 Intent。 */
    private fun wakeEmbeddedTaskIfNeeded() {
        if (Build.VERSION.SDK_INT > 28 || !needsWake) return
        val svc = PipApi.ams ?: return
        val method = PipApi.allStackInfos ?: return
        val now = SystemClock.uptimeMillis()
        if (now - lastWakeAt < 1200L) return
        val raw = runCatching { method.invoke(svc) as? List<*> }.getOrNull() ?: return
        var stackId = -1
        var taskId = -1
        for (info in raw) {
            if (info == null) continue
            val disp = PipApi.stackDisplay?.let { runCatching { it.getInt(info) }.getOrNull() } ?: -1
            if (disp != displayId) continue
            val top = PipApi.stackTop?.let { runCatching { it.get(info) as? ComponentName }.getOrNull() }
            val names = PipApi.stackNames?.let { runCatching { it.get(info) as? Array<*> }.getOrNull() }
                ?.mapNotNull { it as? String }.orEmpty()
            val matched = top?.packageName == appPkg || names.any { it == appPkg || it.startsWith("$appPkg/") }
            if (matched) {
                stackId = PipApi.stackId?.let { runCatching { it.getInt(info) }.getOrNull() } ?: -1
                taskId = PipApi.stackTasks?.let { runCatching { it.get(info) as? IntArray }.getOrNull() }?.lastOrNull() ?: -1
                break
            }
        }
        if (stackId <= 0 && taskId <= 0) return
        lastWakeAt = now
        var woke = false
        if (stackId > 0) {
            val pair = PipApi.amsFocusedStack
            if (pair != null) {
                woke = runCatching {
                    pair.second.isAccessible = true
                    pair.second.invoke(pair.first, stackId)
                    true
                }.getOrDefault(false)
            }
        }
        if (!woke && taskId > 0) {
            val pair = PipApi.amsFocusedTask
            if (pair != null) {
                woke = runCatching {
                    pair.second.isAccessible = true
                    pair.second.invoke(pair.first, taskId)
                    true
                }.getOrDefault(false)
            }
        }
        if (woke) {
            needsWake = false
            Logx.i(
                LogTags.NAV_UI, "分屏嵌入唤醒承载任务",
                "pkg" to appPkg, "display" to displayId, "stack" to stackId, "task" to taskId,
            )
        }
    }

    /**
     * 告诉 WindowManager「这块矩形里的触摸别用来切换焦点」（AOSP ActivityView.updateLocation 同款）。
     * 不设的话点一下内嵌地图，系统焦点会切到虚拟屏上的高德，桌面的按键/翻页都会受影响。
     */
    private fun updateTapExcludeRegion() {
        val m = PipApi.tapExcludeMethod ?: return
        val session = PipApi.windowSession ?: return
        val view = texture
        if (view.width <= 0 || view.height <= 0) return
        val window = runCatching { view.javaClass.getMethod("getWindow").invoke(view) }.getOrNull()
            ?: (context as? android.app.Activity)?.window
        if (window == null) return
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val dm = resources.displayMetrics
        val scale = minOf(dm.widthPixels / 1920f, dm.heightPixels / 1080f).takeIf { it > 0f } ?: 1f
        val w = (view.width * scale).toInt()
        val h = (view.height * scale).toInt()
        runCatching {
            m.isAccessible = true
            val first: Any? = when {
                m.parameterTypes[0].isAssignableFrom(android.view.Window::class.java) -> window
                m.parameterTypes[0].isAssignableFrom(android.os.IBinder::class.java) ->
                    runCatching { window.javaClass.getMethod("getWindowToken").invoke(window) }.getOrNull()
                else -> null
            }
            m.invoke(session, first, view.hashCode(), loc[0], loc[1], w, h)
        }
    }

    private fun clipRounded(view: View, radius: Float) {
        view.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(v: View, outline: Outline) {
                if (v.width <= 0 || v.height <= 0) {
                    outline.setEmpty()
                    return
                }
                outline.setRoundRect(0, 0, v.width, v.height, radius)
            }
        }
        view.clipToOutline = true
    }
}

/**
 * MapEmbed 反射缓存：服务句柄、代理方法表与隐藏字段只解析一次。
 * Binder 代理类首次枚举 methods 会生成整张方法表（实测单次 50~100ms，冷启动分屏时全堵在主线程），
 * 解析后缓存并在桌面启动空档由后台线程调用 [MapEmbed.warmup] 预热。
 */
private object PipApi {
    private val wmGlobalClasses = arrayOf(
        "android.view.WindowManagerGlobal",
        "com.android.internal.view.WindowManagerGlobal",
    )

    val atms: Any? by lazy {
        runCatching { Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null) }.getOrNull()
    }
    val ams: Any? by lazy {
        runCatching { ActivityManager::class.java.getMethod("getService").invoke(null) }.getOrNull()
    }
    val wms: Any? by lazy {
        wmGlobalClasses.firstNotNullOfOrNull { name ->
            runCatching { Class.forName(name).getMethod("getWindowManagerService").invoke(null) }.getOrNull()
        }
    }
    private val services: List<Any> by lazy { listOfNotNull(atms, ams) }

    val ignoreOrientation: List<Pair<Any, Method>> by lazy {
        listOfNotNull(atms, wms).flatMap { svc ->
            runCatching {
                svc.javaClass.methods.filter { it.name == "setIgnoreOrientationRequest" }.map { svc to it }
            }.getOrDefault(emptyList())
        }
    }
    val freezeRotation: Pair<Any, Method>? by lazy {
        wms?.let { svc ->
            runCatching { svc.javaClass.methods.firstOrNull { it.name == "freezeDisplayRotation" && it.parameterTypes.size == 2 } }
                .getOrNull()?.let { svc to it }
        }
    }
    val thawRotation: Pair<Any, Method>? by lazy {
        wms?.let { svc ->
            runCatching { svc.javaClass.methods.firstOrNull { it.name == "thawDisplayRotation" && it.parameterTypes.size == 1 } }
                .getOrNull()?.let { svc to it }
        }
    }
    val focus: List<Pair<Any, Method>> by lazy {
        services.flatMap { svc ->
            runCatching {
                svc.javaClass.methods.filter { it.name == "setFocusedTask" || it.name == "setFocusedRootTask" }
                    .map { svc to it }
            }.getOrDefault(emptyList())
        }
    }
    val removeTask: Pair<Any, Method>? by lazy {
        ams?.let { svc ->
            runCatching { svc.javaClass.methods.firstOrNull { it.name == "removeTask" && it.parameterTypes.size == 1 } }
                .getOrNull()?.let { svc to it }
        }
    }
    val allStackInfos: Method? by lazy {
        ams?.let { svc ->
            runCatching { svc.javaClass.methods.firstOrNull { it.name == "getAllStackInfos" && it.parameterTypes.isEmpty() } }.getOrNull()
        }
    }
    val amsFocusedStack: Pair<Any, Method>? by lazy {
        ams?.let { svc ->
            runCatching { svc.javaClass.methods.firstOrNull { it.name == "setFocusedStack" && it.parameterTypes.size == 1 } }
                .getOrNull()?.let { svc to it }
        }
    }
    val amsFocusedTask: Pair<Any, Method>? by lazy {
        ams?.let { svc ->
            runCatching { svc.javaClass.methods.firstOrNull { it.name == "setFocusedTask" && it.parameterTypes.size == 1 } }
                .getOrNull()?.let { svc to it }
        }
    }
    val inputManager: Any? by lazy {
        runCatching { Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null) }.getOrNull()
    }
    val injectInputEvent: Method? by lazy {
        inputManager?.let { im ->
            runCatching { im.javaClass.methods.firstOrNull { it.name == "injectInputEvent" && it.parameterTypes.size == 2 } }.getOrNull()
        }
    }
    val setDisplayId: Method? by lazy {
        runCatching { MotionEvent::class.java.getDeclaredMethod("setDisplayId", Int::class.javaPrimitiveType) }.getOrNull()
    }
    val windowSession: Any? by lazy {
        wmGlobalClasses.firstNotNullOfOrNull { name ->
            runCatching { Class.forName(name).getMethod("getWindowSession").invoke(null) }.getOrNull()
        }
    }

    // Android 11+ 签名变成 (IWindow, Region)：实测调用后主屏该矩形变成「无触摸窗口」导致点地图被丢弃，
    // 所以只在 6 参旧签名（Android 9/10）上登记，Android 12 靠 restoreLauncherFocus 回收焦点。
    val tapExcludeMethod: Method? by lazy {
        windowSession?.let { s ->
            runCatching { s.javaClass.methods.firstOrNull { it.name == "updateTapExcludeRegion" && it.parameterTypes.size == 6 } }.getOrNull()
        }
    }
    val vdSurface: Method? by lazy {
        runCatching { VirtualDisplay::class.java.getMethod("getSurface") }.getOrNull()
    }

    private val taskClass: Class<*>? by lazy {
        runCatching { Class.forName("android.app.ActivityManager\$RunningTaskInfo") }.getOrNull()
    }
    private fun taskField(name: String): Field? = runCatching { taskClass?.getField(name) }.getOrNull()
    val taskBase: Field? by lazy { taskField("baseActivity") }
    val taskTop: Field? by lazy { taskField("topActivity") }
    val taskId: Field? by lazy { taskField("taskId") }
    val taskPublicId: Field? by lazy { taskField("id") }
    val taskStack: Field? by lazy { taskField("stackId") }
    val taskDisplay: Field? by lazy { taskField("displayId") }
    val taskParent: Field? by lazy { taskField("parentTaskId") }
    val taskConfig: Field? by lazy { taskField("configuration") }
    val taskNumActivities: Field? by lazy { taskField("numActivities") }

    private val stackClass: Class<*>? by lazy {
        runCatching { Class.forName("android.app.ActivityManager\$StackInfo") }.getOrNull()
    }
    private fun stackField(name: String): Field? = runCatching { stackClass?.getField(name) }.getOrNull()
    val stackId: Field? by lazy { stackField("stackId") }
    val stackDisplay: Field? by lazy { stackField("displayId") }
    val stackTop: Field? by lazy { stackField("topActivity") }
    val stackTasks: Field? by lazy { stackField("taskIds") }
    val stackNames: Field? by lazy { stackField("taskNames") }

    fun warmup() {
        // 强制 Binder 代理方法表生成与字段解析一次（调用线程：桌面启动空档的后台线程）
        atms; ams; wms; inputManager; windowSession
        ignoreOrientation; freezeRotation; thawRotation
        focus; removeTask; allStackInfos; amsFocusedStack; amsFocusedTask
        injectInputEvent; setDisplayId; tapExcludeMethod; vdSurface
        taskBase; taskTop; taskId; taskPublicId; taskStack; taskDisplay; taskParent; taskConfig; taskNumActivities
        stackId; stackDisplay; stackTop; stackTasks; stackNames
    }
}
