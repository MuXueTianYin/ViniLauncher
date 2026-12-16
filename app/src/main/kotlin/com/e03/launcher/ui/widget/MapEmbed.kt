package com.e03.launcher.ui.widget

import android.content.Context
import android.graphics.Matrix
import android.graphics.Outline
import android.graphics.SurfaceTexture
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import com.e03.launcher.core.Design
import com.e03.launcher.core.SplitScreen
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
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
 */
class MapEmbed(context: Context) : FrameLayout(context) {
    companion object {
        private const val FLAG_PUBLIC = 1
        private const val FLAG_OWN_CONTENT_ONLY = 8
        private const val BLACK_TIMEOUT_MS = 6000L
        private val WM_GLOBAL_CLASSES = arrayOf(
            "android.view.WindowManagerGlobal",
            "com.android.internal.view.WindowManagerGlobal",
        )
    }

    var available: Boolean = false
        private set

    /** 建屏失败 / 启动失败 / 超时无画面 / 应用拒绝多屏：宿主据此隐藏嵌入、露出占位。 */
    var failed: Boolean = false
        private set
    var failReason: String = ""
        private set
    var onFailed: ((String) -> Unit)? = null
    /** 首次真正出帧（用于把占位切换为真实分屏画面）。 */
    var onReady: (() -> Unit)? = null

    private var configured = false
    private var appPkg: String = ""
    private var appLabel: String = ""
    private var surfaceTexture: SurfaceTexture? = null
    private var framesSeen = false
    private var readyNotified = false

    private val texture: TextureView = TextureView(context).apply {
        isOpaque = true
        isClickable = true
        background = null
    }

    private var virtualDisplay: VirtualDisplay? = null
    private var textureSurface: Surface? = null
    private var displayId: Int = -1
    private var inputForwarder: Any? = null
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
    private var focusMethods: List<Method>? = null
    private val handler = Handler(Looper.getMainLooper())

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

    init {
        clipRounded(texture, 22f)
        addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                surfaceTexture = st
                if (available && !failed) ensureDisplay(st, w, h)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                resizeDisplay(w, h)
            }

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                // 只摘输出面，不释放虚拟屏（回来时重新接上，分屏应用 task 一直在虚拟屏上）
                runCatching { virtualDisplay?.surface = null }
                textureSurface?.let { runCatching { it.release() } }
                textureSurface = null
                surfaceTexture = null
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                if (!launched || displayId <= 0 || failed || framesSeen) return
                framesSeen = true
                handler.removeCallbacks(watchdog)
                if (!readyNotified) {
                    readyNotified = true
                    Logx.i(LogTags.NAV_UI, "分屏嵌入已出画面", "pkg" to appPkg, "display" to displayId)
                    post { onReady?.invoke() }
                    // 任务被移到虚拟屏后系统输入焦点会切到虚拟屏，出画面后拉回主屏桌面
                    handler.postDelayed({ restoreLauncherFocus() }, 200L)
                }
            }
        }
        texture.setOnTouchListener { _, event -> forwardTouch(event) }
    }

    /** 设置要内嵌的分屏应用包名（空串 = 不启用）；[restart] 为 true 时同包名也重建重试。 */
    fun setTarget(pkg: String?, restart: Boolean = false) {
        val target = pkg?.trim().orEmpty()
        if (!restart && configured && target == appPkg) return
        configured = true
        releaseDisplay()
        framesSeen = false
        readyNotified = false
        lastLaunchAt = 0L
        appPkg = target
        appLabel = if (target.isEmpty()) "" else SplitScreen.label(context, target)
        failed = false
        failReason = ""
        available = target.isNotEmpty() && runCatching {
            val pm = context.packageManager
            pm.getLaunchIntentForPackage(target) != null || SplitScreen.isAmap(target)
        }.getOrDefault(false)
        if (target.isNotEmpty() && !available) {
            fail("未安装或无法启动「$appLabel」")
            return
        }
        Logx.i(LogTags.NAV_UI, "分屏嵌入设置应用", "pkg" to target, "label" to appLabel, "available" to available)
        if (available && isShown && texture.isAvailable) {
            surfaceTexture?.let { ensureDisplay(it, texture.width, texture.height) }
        }
    }

    private fun fail(reason: String) {
        if (failed) return
        failed = true
        failReason = reason
        Logx.w(LogTags.NAV_UI, "分屏嵌入不可用", "pkg" to appPkg, "reason" to reason)
        removeStrayTask()
        releaseDisplay()
        post { onFailed?.invoke(reason) }
    }

    /** 某应用拒绝虚拟屏（任务落到主屏）且迁移失败时，仅清理本次启动产生的新任务，避免抢占桌面。 */
    private fun removeStrayTask() {
        val id = strayTaskId
        strayTaskId = -1
        if (id <= 0 || id in baselineTaskIds) return
        val ok = runCatching {
            val svc = Class.forName("android.app.ActivityManager").getMethod("getService").invoke(null)
            svc.javaClass.getMethod("removeTask", Int::class.javaPrimitiveType).invoke(svc, id)
            true
        }.getOrDefault(false)
        Logx.i(LogTags.NAV_UI, "分屏嵌入清理误落主屏任务", "taskId" to id, "ok" to ok)
    }

    private data class AppTask(val taskId: Int, val displayId: Int)

    private fun runningAppTasks(): List<AppTask> = runCatching {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        @Suppress("DEPRECATION")
        am?.getRunningTasks(80).orEmpty().mapNotNull { t ->
            val base = runCatching { t.javaClass.getField("baseActivity").get(t) as? android.content.ComponentName }.getOrNull()
            val top = runCatching { t.javaClass.getField("topActivity").get(t) as? android.content.ComponentName }.getOrNull()
            val pkg = base?.packageName ?: top?.packageName
            if (pkg != appPkg) return@mapNotNull null
            val id = runCatching { t.javaClass.getField("taskId").getInt(t) }.getOrNull()
                ?: runCatching { t.javaClass.getField("id").getInt(t) }.getOrNull() ?: return@mapNotNull null
            val disp = runCatching { t.javaClass.getField("displayId").getInt(t) }.getOrNull() ?: 0
            AppTask(id, disp)
        }
    }.getOrDefault(emptyList())

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) resizeDisplay(w, h)
    }

    override fun onDetachedFromWindow() {
        releaseDisplay()
        super.onDetachedFromWindow()
    }

    private fun ensureDisplay(st: SurfaceTexture, w: Int, h: Int) {
        if (w <= 0 || h <= 0 || appPkg.isEmpty() || failed) return
        val surface = Surface(st)
        textureSurface?.let { old -> if (old !== surface) runCatching { old.release() } }
        textureSurface = surface
        val existing = virtualDisplay
        if (existing != null) {
            runCatching {
                existing.surface = surface
                resizeDisplay(w, h)
            }
            Logx.i(LogTags.NAV_UI, "分屏嵌入重新接上 Surface", "display" to displayId, "pkg" to appPkg)
            ensureAlive()
            return
        }
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        if (dm == null) {
            fail("拿不到 DisplayManager")
            return
        }
        // 虚拟屏按实际屏幕像素建屏（不再是设计像素），密度同比缩放以保持 dp 布局一致
        val (pw, ph) = physicalSize(w, h)
        val dpi = densityForScreen()
        val vd = runCatching {
            val method = dm.javaClass.getMethod(
                "createVirtualDisplay",
                String::class.java,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Surface::class.java,
                Int::class.javaPrimitiveType,
            )
            method.invoke(
                dm, "E03 分屏", pw, ph, dpi,
                surface, FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY,
            ) as? VirtualDisplay
        }.onFailure {
            Logx.w(LogTags.NAV_UI, "分屏嵌入建虚拟屏失败", "reason" to "${it.javaClass.simpleName}: ${it.message}")
        }.getOrNull()
        if (vd == null) {
            fail("createVirtualDisplay 失败（需 system 包）")
            return
        }
        virtualDisplay = vd
        displayId = runCatching { vd.display?.displayId ?: -1 }.getOrDefault(-1)
        if (displayId <= 0) {
            fail("拿不到虚拟屏 id")
            return
        }
        lastVW = w
        lastVH = h
        vdW = pw
        vdH = ph
        applyTextureTransform()
        Logx.i(LogTags.NAV_UI, "高德嵌入虚拟屏就绪", "display" to displayId, "size" to "${pw}x$ph", "density" to dpi, "view" to "${w}x$h")
        // 先把虚拟屏锁成忽略方向请求（高德声明 screenOrientation=user，启动瞬间会把整块屏转成竖屏，
        // MuMu 会跟着把窗口转 90°）；再告诉 WM 不要覆盖虚拟屏显示信息
        lockDisplayOrientation(displayId)
        lockDisplayRotation(displayId)
        dontOverrideDisplayInfo(displayId)
        createInputForwarder(displayId)
        startRotationWatcher(displayId)
        // 虚拟屏刚创建时 WMS 会先按主屏方向给一帧竖屏配置（670x1118），异步切回横屏后再启动高德，
        // 否则 MuMu 的标签页/任务监听会拿到竖屏配置把窗口转 90°（冷启动首次打开必现）
        waitLandscapeThenLaunch(displayId)
    }

    private var baselineTaskIds: Set<Int> = emptySet()
    private var strayTaskId: Int = -1
    private var reusedExistingTaskId: Int = -1
    private var relaunchAttempted = false
    private var launchPendingId = -1
    private var launchWaits = 0
    private var lastLaunchAt = 0L
    private val launchPoll = Runnable { pollLaunch() }
    private var rotationListener: android.hardware.display.DisplayManager.DisplayListener? = null

    private fun waitLandscapeThenLaunch(id: Int) {
        launchPendingId = id
        launchWaits = 0
        // 给 WMS 约 180ms 把虚拟屏方向配置从创建初的竖屏翻转处理成横屏，再启动高德
        handler.postDelayed(launchPoll, 180L)
    }

    private fun pollLaunch() {
        val id = launchPendingId
        if (id <= 0 || id != displayId || virtualDisplay == null) return
        val dm = android.util.DisplayMetrics()
        val rotation = runCatching { virtualDisplay!!.display.rotation }.getOrDefault(android.view.Surface.ROTATION_0)
        val landscape = runCatching {
            val d = virtualDisplay!!.display
            @Suppress("DEPRECATION")
            d.getRealMetrics(dm)
            dm.widthPixels >= dm.heightPixels && rotation == android.view.Surface.ROTATION_0
        }.getOrDefault(false)
        // 方向没归零时持续补救（忽略方向请求 + 冻结虚拟屏旋转到 0°），最多多等约 1.2s
        if (!landscape && launchWaits == 5) {
            lockDisplayOrientation(id)
            lockDisplayRotation(id)
        }
        val maxWaits = if (rotation == android.view.Surface.ROTATION_0) 25 else 60
        if (landscape || launchWaits >= maxWaits) {
            launchPendingId = -1
            Logx.i(
                LogTags.NAV_UI,
                "分屏嵌入启动时机",
                "waits" to launchWaits,
                "landscape" to landscape,
                "rotation" to rotation,
                "real" to "${dm.widthPixels}x${dm.heightPixels}",
            )
            launch(id)
            return
        }
        launchWaits++
        handler.postDelayed(launchPoll, 20L)
    }

    /** 虚拟屏忽略 Activity 方向请求：避免高德启动瞬间把虚拟屏转成竖屏/触发外层窗口旋转。 */
    private fun lockDisplayOrientation(id: Int) {
        val services = listOfNotNull(
            runCatching { Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null) }.getOrNull(),
            wmService(),
        )
        for (svc in services) {
            val methods = runCatching { svc.javaClass.methods.filter { it.name == "setIgnoreOrientationRequest" } }.getOrDefault(emptyList())
            for (m in methods) {
                val ok = runCatching {
                    m.isAccessible = true
                    when (m.parameterTypes.size) {
                        2 -> if (m.parameterTypes[0] == Int::class.javaPrimitiveType) m.invoke(svc, id, true) else m.invoke(svc, true, id)
                        1 -> m.invoke(svc, true)
                        else -> false
                    }
                    true
                }.getOrDefault(false)
                if (ok) {
                    Logx.i(LogTags.NAV_UI, "分屏嵌入锁定虚拟屏方向", "display" to id, "params" to m.parameterTypes.size)
                    return
                }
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
        val wm = wmService() ?: return
        val m = runCatching {
            wm.javaClass.methods.firstOrNull { it.name == "freezeDisplayRotation" && it.parameterTypes.size == 2 }
        }.getOrNull() ?: return
        val ok = runCatching {
            m.isAccessible = true
            m.invoke(wm, id, android.view.Surface.ROTATION_0)
            true
        }.onFailure {
            Logx.d(LogTags.NAV_UI, "分屏嵌入冻结虚拟屏旋转失败", "display" to id, "reason" to it.message)
        }.getOrDefault(false)
        if (ok) Logx.i(LogTags.NAV_UI, "分屏嵌入冻结虚拟屏旋转", "display" to id, "rotation" to 0)
    }

    private fun unfreezeDisplayRotation(id: Int) {
        val wm = wmService() ?: return
        val m = runCatching {
            wm.javaClass.methods.firstOrNull { it.name == "thawDisplayRotation" && it.parameterTypes.size == 1 }
        }.getOrNull() ?: return
        runCatching {
            m.isAccessible = true
            m.invoke(wm, id)
        }
    }

    /** 启动后监听虚拟屏旋转：若仍有应用把虚拟屏转成 90°/270°，立刻重新锁方向 + 冻结回 0°。 */
    private fun startRotationWatcher(id: Int) {
        val dm = runCatching { context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager }.getOrNull() ?: return
        val listener = object : android.hardware.display.DisplayManager.DisplayListener {
            override fun onDisplayAdded(displayId: Int) = Unit
            override fun onDisplayRemoved(displayId: Int) = Unit
            override fun onDisplayChanged(displayId: Int) {
                if (displayId != this@MapEmbed.displayId || failed) return
                val rot = runCatching { virtualDisplay?.display?.rotation }.getOrDefault(android.view.Surface.ROTATION_0)
                if (rot != android.view.Surface.ROTATION_0) {
                    Logx.w(LogTags.NAV_UI, "分屏嵌入检测到虚拟屏旋转异常", "display" to displayId, "rotation" to rot)
                    lockDisplayOrientation(displayId)
                    lockDisplayRotation(displayId)
                }
            }
        }
        runCatching { dm.registerDisplayListener(listener, handler) }
        rotationListener = listener
    }

    private fun stopRotationWatcher() {
        val dm = runCatching { context.getSystemService(Context.DISPLAY_SERVICE) as? android.hardware.display.DisplayManager }.getOrNull()
        rotationListener?.let { l -> runCatching { dm?.unregisterDisplayListener(l) } }
        rotationListener = null
    }

    private fun wmService(): Any? {
        for (name in WM_GLOBAL_CLASSES) {
            val wm = runCatching {
                Class.forName(name).getMethod("getWindowManagerService").invoke(null)
            }.getOrNull()
            if (wm != null) return wm
        }
        return null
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

    private val migrateDelays = longArrayOf(350, 800, 1500, 2500, 4000)
    private var migrateRound = 0
    private val migrateRunnable = object : Runnable {
        override fun run() {
            migrateIfNeeded()
            migrateRound++
            if (migrateRound < migrateDelays.size) {
                handler.postDelayed(this, migrateDelays[migrateRound] - migrateDelays[migrateRound - 1])
            }
        }
    }

    private var migrateFound = false
    private val watchdog = Runnable {
        if (displayId <= 0 || !launched || framesSeen || failed) return@Runnable
        fail("「${appLabel.ifEmpty { "分屏应用" }}」未能在分屏中显示，可能不支持多屏")
    }

    private fun scheduleMigrate() {
        handler.removeCallbacks(migrateRunnable)
        handler.removeCallbacks(watchdog)
        migrateRound = 0
        migrateFound = false
        handler.postDelayed(migrateRunnable, migrateDelays[0])
        handler.postDelayed(watchdog, BLACK_TIMEOUT_MS)
    }

    private fun migrateIfNeeded() {
        if (displayId <= 0 || appPkg.isEmpty()) return
        val tasks = runningAppTasks()
        val onOurs = tasks.firstOrNull { it.displayId == displayId }
        if (onOurs != null) {
            migrateFound = true
            return
        }
        val other = tasks.firstOrNull()
        if (other != null) {
            // 迁移已打开任务未生效：改为多任务在虚拟屏新开实例，至少保证分屏有画面
            if (reusedExistingTaskId > 0 && !relaunchAttempted) {
                relaunchAttempted = true
                reusedExistingTaskId = -1
                launched = false
                val intent = buildLaunchIntent(multipleTask = true)
                if (intent != null && startOnDisplay(intent, displayId)) {
                    launched = true
                    baselineTaskIds = baselineTaskIds + runningAppTasks().map { it.taskId }
                    Logx.i(LogTags.NAV_UI, "分屏嵌入迁移未生效，改为新实例启动", "pkg" to appPkg, "display" to displayId)
                } else {
                    fail("启动「${appLabel.ifEmpty { appPkg }}」失败")
                }
                return
            }
            if (other.taskId !in baselineTaskIds) strayTaskId = other.taskId
            val moved = moveTaskToDisplay(other.taskId)
            Logx.i(LogTags.NAV_UI, "分屏嵌入迁移任务", "pkg" to appPkg, "taskId" to other.taskId, "from" to other.displayId, "to" to displayId, "ok" to moved)
            return
        }
        if (migrateRound >= migrateDelays.size - 1 && !migrateFound && !framesSeen) {
            fail("「${appLabel.ifEmpty { "分屏应用" }}」未能进入分屏显示，可能不支持多屏")
        }
    }

    private fun moveTaskToDisplay(taskId: Int): Boolean {
        val services = listOfNotNull(
            runCatching { Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null) }.getOrNull(),
            runCatching { android.app.ActivityManager::class.java.getMethod("getService").invoke(null) }.getOrNull(),
        )
        for (svc in services) {
            val methods = runCatching {
                svc.javaClass.methods.filter {
                    it.name == "moveTaskToDisplay" || it.name == "moveRootTaskToDisplay" || it.name == "moveStackToDisplay"
                }
            }.getOrDefault(emptyList())
            if (methods.isEmpty()) {
                Logx.d(LogTags.NAV_UI, "分屏嵌入无任务迁移方法", "svc" to svc.javaClass.name)
                continue
            }
            for (m in methods) {
                val pt = m.parameterTypes
                if (pt.size < 2 || pt[0] != Int::class.javaPrimitiveType || pt[1] != Int::class.javaPrimitiveType) continue
                val args = arrayOfNulls<Any>(pt.size)
                args[0] = taskId
                args[1] = displayId
                for (i in 2 until pt.size) {
                    args[i] = when (pt[i]) {
                        Boolean::class.javaPrimitiveType -> true
                        Int::class.javaPrimitiveType -> 0
                        else -> null
                    }
                }
                val result = runCatching {
                    m.isAccessible = true
                    m.invoke(svc, *args)
                }
                result.onSuccess { ret ->
                    Logx.i(LogTags.NAV_UI, "分屏嵌入迁移结果", "method" to m.name, "sig" to m.parameterTypes.joinToString(",") { it.simpleName }, "ret" to ret)
                    if (ret != false) return true
                }.onFailure { err ->
                    Logx.w(
                        LogTags.NAV_UI,
                        "分屏嵌入迁移失败",
                        "method" to m.name,
                        "sig" to m.parameterTypes.joinToString(",") { it.simpleName },
                        "err" to "${err.cause?.javaClass?.simpleName}: ${err.cause?.message ?: err.message}",
                    )
                }
            }
        }
        return false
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
            val main = android.content.ComponentName(appPkg, SplitScreen.AMAP_MAIN_ACTIVITY)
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
        Logx.w(LogTags.NAV_UI, "分屏嵌入启动失败", "pkg" to appPkg, "reason" to "${it.javaClass.simpleName}: ${it.message}")
    }.getOrDefault(false)

    private fun launch(displayId: Int) {
        if (launched || appPkg.isEmpty()) return
        lastLaunchAt = android.os.SystemClock.uptimeMillis()
        relaunchAttempted = false
        reusedExistingTaskId = -1
        val existing = runningAppTasks()
        baselineTaskIds = existing.map { it.taskId }.toSet()
        strayTaskId = -1
        // 高德已正常打开在其它屏：优先把已有任务移入分屏（保留导航状态），不重复拉起
        val others = existing.filter { it.displayId != displayId }
        if (others.isNotEmpty()) {
            for (t in others) {
                if (moveTaskToDisplay(t.taskId)) {
                    launched = true
                    reusedExistingTaskId = t.taskId
                    Logx.i(LogTags.NAV_UI, "分屏嵌入复用已打开任务", "pkg" to appPkg, "taskId" to t.taskId, "from" to t.displayId, "display" to displayId)
                    scheduleMigrate()
                    handler.postDelayed({ restoreLauncherFocus() }, 300L)
                    return
                }
            }
            Logx.i(LogTags.NAV_UI, "分屏嵌入已有任务未能迁移，改多任务启动", "pkg" to appPkg, "existing" to others.size)
        }
        val intent = buildLaunchIntent(multipleTask = others.isNotEmpty()) ?: run {
            fail("无法启动「${appLabel.ifEmpty { appPkg }}」")
            return
        }
        val ok = startOnDisplay(intent, displayId)
        launched = ok
        if (ok) {
            Logx.i(LogTags.NAV_UI, "分屏嵌入已启动", "pkg" to appPkg, "display" to displayId, "multipleTask" to others.isNotEmpty())
            scheduleMigrate()
            handler.postDelayed({ restoreLauncherFocus() }, 300L)
        } else {
            fail("启动「${appLabel.ifEmpty { appPkg }}」失败")
        }
    }

    private fun createInputForwarder(id: Int) {
        val forwarder = runCatching {
            val im = Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)
            im.javaClass.getMethod("createInputForwarder", Int::class.javaPrimitiveType).invoke(im, id)
        }.onFailure {
            // Android 10+ 已无 createInputForwarder，改走 injectInputEvent；真失败在触摸时再记日志
            Logx.d(LogTags.NAV_UI, "高德嵌入无 inputForwarder，改走 injectInputEvent", "reason" to it.javaClass.simpleName)
        }.getOrNull()
        inputForwarder = forwarder
        inputManager = runCatching {
            Class.forName("android.hardware.input.InputManager").getMethod("getInstance").invoke(null)
        }.getOrNull()
        // 反射方法只解析一次：之前每个 MOVE 事件都会 getMethods() 分配整个方法表，是拖动卡顿的来源之一
        injectMethod = inputManager?.javaClass?.methods?.firstOrNull {
            it.name == "injectInputEvent" && it.parameterTypes.size == 2
        }?.also { it.isAccessible = true }
        setDisplayIdMethod = runCatching {
            MotionEvent::class.java.getDeclaredMethod("setDisplayId", Int::class.javaPrimitiveType).also { it.isAccessible = true }
        }.getOrNull()
        Logx.i(
            LogTags.NAV_UI,
            "高德嵌入触摸通道",
            "display" to id,
            "forwarder" to (forwarder != null),
            "inject" to (injectMethod != null),
        )
    }

    private fun forwardTouch(event: MotionEvent): Boolean {
        if (displayId <= 0) return false
        (parent as? ViewGroup)?.requestDisallowInterceptTouchEvent(true)
        val forwarder = inputForwarder
        if (forwarder != null) {
            val method: Method = forwarder.javaClass.methods.firstOrNull {
                it.name == "forwardEvent" && it.parameterTypes.size == 1 &&
                    it.parameterTypes[0].isAssignableFrom(MotionEvent::class.java)
            } ?: return false
            val ok = runCatching {
                method.isAccessible = true
                method.invoke(forwarder, event)
                true
            }.getOrDefault(false)
            if (event.actionMasked == MotionEvent.ACTION_DOWN && !ok) {
                Logx.d(LogTags.NAV_UI, "高德嵌入触摸转发失败")
            }
            return true
        }
        // Android 10+ 没有 createInputForwarder：按虚拟屏/视图尺寸比例换算事件 → setDisplayId → injectInputEvent
        val im = inputManager ?: return false
        val inject = injectMethod ?: return false
        val copy = scaledCopy(event)
        val displayOk = runCatching {
            setDisplayIdMethod?.invoke(copy, displayId) ?: runCatching {
                val m = MotionEvent::class.java.getDeclaredMethod("setDisplayId", Int::class.javaPrimitiveType)
                m.isAccessible = true
                m.invoke(copy, displayId)
            }.getOrThrow()
            true
        }.getOrElse {
            if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                Logx.d(LogTags.NAV_UI, "高德嵌入 setDisplayId 不可用", "reason" to it.message)
            }
            false
        }
        if (!displayOk) {
            copy.recycle()
            return true
        }
        val ok = runCatching {
            inject.invoke(im, copy, 0)
            true
        }.getOrDefault(false)
        copy.recycle()
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !ok) {
            Logx.d(LogTags.NAV_UI, "高德嵌入 injectInputEvent 失败")
        }
        // 注入到虚拟屏后系统焦点可能切到虚拟屏上的高德：按下/抬起后抢回主屏桌面焦点
        if (event.actionMasked == MotionEvent.ACTION_DOWN || event.actionMasked == MotionEvent.ACTION_UP) {
            handler.removeCallbacks(focusRunnable)
            handler.removeCallbacks(focusRunnable2)
            handler.postDelayed(focusRunnable, 40L)
            handler.postDelayed(focusRunnable2, 180L)
        }
        return true
    }

    /** 视图坐标（设计像素）→ 虚拟屏物理像素的 MotionEvent 副本（支持多指缩放地图）。 */
    private fun scaledCopy(event: MotionEvent): MotionEvent {
        val vw = texture.width
        val vh = texture.height
        if (vw <= 0 || vh <= 0 || vdW <= 0 || vdH <= 0) return MotionEvent.obtain(event)
        val sx = vdW.toFloat() / vw
        val sy = vdH.toFloat() / vh
        if (sx == 1f && sy == 1f) return MotionEvent.obtain(event)
        val n = event.pointerCount
        val props = Array(n) { MotionEvent.PointerProperties() }
        val coords = Array(n) { MotionEvent.PointerCoords() }
        for (i in 0 until n) {
            event.getPointerProperties(i, props[i])
            event.getPointerCoords(i, coords[i])
            coords[i].x *= sx
            coords[i].y *= sy
        }
        return MotionEvent.obtain(
            event.downTime, event.eventTime, event.action, n, props, coords,
            event.metaState, event.buttonState, event.xPrecision * sx, event.yPrecision * sy,
            event.deviceId, event.edgeFlags, event.source, event.flags,
        )
    }

    private val focusRunnable = Runnable { restoreLauncherFocus() }
    private val focusRunnable2 = Runnable { restoreLauncherFocus() }

    /** 把系统输入焦点切回主屏的桌面任务（setFocusedTask / setFocusedRootTask）；任务 id 与方法列表缓存复用。 */
    private fun restoreLauncherFocus() {
        val svc = runCatching {
            Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        }.getOrNull() ?: run {
            Logx.d(LogTags.NAV_UI, "焦点回收跳过", "reason" to "ATMS 不可用")
            return
        }
        val methods = focusMethods ?: runCatching {
            svc.javaClass.methods.filter { it.name == "setFocusedTask" || it.name == "setFocusedRootTask" }
        }.getOrDefault(emptyList()).also { focusMethods = it }
        if (methods.isEmpty()) {
            Logx.d(LogTags.NAV_UI, "焦点回收跳过", "reason" to "无焦点方法")
            return
        }
        var taskId = launcherTaskId
        var rootId = launcherRootTaskId
        if (taskId <= 0) {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
            val tasks = runCatching {
                @Suppress("DEPRECATION")
                am.getRunningTasks(80)
            }.getOrNull() ?: return
            val own = tasks.firstOrNull { t ->
                val base = runCatching { t.javaClass.getField("baseActivity").get(t) as? android.content.ComponentName }.getOrNull()
                val top = runCatching { t.javaClass.getField("topActivity").get(t) as? android.content.ComponentName }.getOrNull()
                (base?.packageName == context.packageName || top?.packageName == context.packageName)
            } ?: run {
                Logx.d(LogTags.NAV_UI, "焦点回收跳过", "reason" to "未找到本桌面任务")
                return
            }
            taskId = runCatching { own.javaClass.getField("taskId").getInt(own) }.getOrNull()
                ?: runCatching { own.javaClass.getField("id").getInt(own) }.getOrNull() ?: return
            rootId = runCatching { own.javaClass.getField("parentTaskId").getInt(own) }.getOrNull()?.takeIf { it > 0 } ?: taskId
            launcherTaskId = taskId
            launcherRootTaskId = rootId
        }
        for (m in methods.sortedBy { if (it.name == "setFocusedTask") 0 else 1 }) {
            val id = if (m.name == "setFocusedRootTask") rootId else taskId
            val ok = runCatching {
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
            }.getOrElse {
                Logx.d(LogTags.NAV_UI, "焦点回收异常", "method" to m.name, "params" to m.parameterTypes.size, "reason" to "${it.javaClass.simpleName}: ${it.message}")
                false
            }
            if (ok) return
        }
    }

    private fun dontOverrideDisplayInfo(id: Int) {
        for (name in WM_GLOBAL_CLASSES) {
            val wm = runCatching {
                Class.forName(name).getMethod("getWindowManagerService").invoke(null)
            }.getOrNull() ?: continue
            val m = wm.javaClass.methods.firstOrNull {
                it.name == "dontOverrideDisplayInfo" && it.parameterTypes.size == 1
            } ?: continue
            val ok = runCatching {
                m.isAccessible = true
                m.invoke(wm, id)
                true
            }.getOrDefault(false)
            Logx.d(LogTags.NAV_UI, "高德嵌入 dontOverrideDisplayInfo", "ok" to ok, "via" to name)
            return
        }
    }

    private fun releaseDisplay() {
        removeStrayTask()
        stopRotationWatcher()
        if (displayId > 0) unfreezeDisplayRotation(displayId)
        handler.removeCallbacks(launchPoll)
        handler.removeCallbacks(migrateRunnable)
        handler.removeCallbacks(watchdog)
        launchPendingId = -1
        baselineTaskIds = emptySet()
        reusedExistingTaskId = -1
        relaunchAttempted = false
        migrateFound = false
        inputForwarder = null
        inputManager = null
        injectMethod = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        textureSurface?.let { runCatching { it.release() } }
        textureSurface = null
        displayId = -1
        launched = false
        vdW = 0
        vdH = 0
        lastVW = 0
        lastVH = 0
        launcherTaskId = -1
        launcherRootTaskId = -1
        focusMethods = null
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 清掉上次进程/虚拟屏残留的焦点显示，保证 HOME/返回键先落在主屏桌面
        handler.postDelayed(focusRunnable, 300L)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed && !resizePreview) post { updateTapExcludeRegion() }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) {
            post {
                updateTapExcludeRegion()
                if (virtualDisplay == null && available && !failed && texture.isAvailable) {
                    surfaceTexture?.let { ensureDisplay(it, texture.width, texture.height) }
                } else {
                    ensureAlive()
                }
            }
            handler.postDelayed(focusRunnable, 120L)
        }
    }

    /** 分屏应用任务被最近任务关闭/清空后重新拉起，避免画面停在被杀前的最后一帧（浮层收起/切回导航页时调用）。 */
    fun ensureAlive() {
        if (!available || failed || appPkg.isEmpty()) return
        if (displayId <= 0) {
            if (isShown && texture.isAvailable) {
                surfaceTexture?.let { ensureDisplay(it, texture.width, texture.height) }
            }
            return
        }
        // 只认本虚拟屏上的任务：应用被正常全屏打开时（singleTask 会把任务挪回主屏）虚拟屏只剩最后一帧，
        // 必须重新拉回/启动，否则切回分屏页画面停住且触摸无窗口可收。
        if (runningAppTasks().any { it.displayId == displayId }) return
        // 首次建屏后还没到延迟启动时机 / 刚发起启动任务尚未出现：不要在这里抢先拉起（会绕过横屏等待）
        if (launchPendingId > 0 || android.os.SystemClock.uptimeMillis() - lastLaunchAt < 2500L) return
        launched = false
        Logx.i(LogTags.NAV_UI, "分屏嵌入任务不在虚拟屏，重新拉起", "pkg" to appPkg, "display" to displayId)
        launch(displayId)
    }

    /**
     * 告诉 WindowManager「这块矩形里的触摸别用来切换焦点」（AOSP ActivityView.updateLocation 同款）。
     * 不设的话点一下内嵌地图，系统焦点会切到虚拟屏上的高德，桌面的按键/翻页都会受影响。
     */
    private fun updateTapExcludeRegion() {
        val view = texture
        if (view.width <= 0 || view.height <= 0) return
        val window = runCatching { view.javaClass.getMethod("getWindow").invoke(view) }.getOrNull()
            ?: (context as? android.app.Activity)?.window
        var session: Any? = null
        for (name in WM_GLOBAL_CLASSES) {
            session = runCatching { Class.forName(name).getMethod("getWindowSession").invoke(null) }.getOrNull()
            if (session != null) break
        }
        // Android 11+ 签名变成 (IWindow, Region)：实测调用后主屏该矩形变成「无触摸窗口」导致点地图被丢弃，
        // 所以只在 6 参旧签名（Android 9/10）上登记，Android 12 靠 restoreLauncherFocus 回收焦点。
        val m = session?.javaClass?.methods?.firstOrNull {
            it.name == "updateTapExcludeRegion" && it.parameterTypes.size == 6
        } ?: return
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
