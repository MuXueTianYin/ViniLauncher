package com.e03.launcher.ui.widget

import android.content.Context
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
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.lang.reflect.Method

/**
 * 第二页地图卡：把高德地图车机版嵌进桌面。
 *
 * 口径对照 cardesk 的镜像路线：自己建 VirtualDisplay，输出接到 TextureView，
 * 用 `ActivityOptions.setLaunchDisplayId` 把高德启动到虚拟屏，触摸经
 * `InputManager.createInputForwarder(displayId)` 转发。
 * 需要平台签名 / uid 1000；不可用（未装高德、建屏失败）时 [available]=false，由 NavPage 保留静态占位。
 * 不依赖 `android.app.ActivityView`（Android 12 上该类不存在）。
 */
class MapEmbed(context: Context) : FrameLayout(context) {
    companion object {
        // 真车 E03 是高德诊断包（com.autonavi.amapautp.yh），模拟器/其它车型是 com.autonavi.amapauto
        private val CANDIDATES = listOf("com.autonavi.amapautp.yh", "com.autonavi.amapauto")
        private const val MAIN_ACTIVITY = "com.autonavi.amapauto.MainMapActivity"
        private const val FLAG_PUBLIC = 1
        private const val FLAG_OWN_CONTENT_ONLY = 8
        private val WM_GLOBAL_CLASSES = arrayOf(
            "android.view.WindowManagerGlobal",
            "com.android.internal.view.WindowManagerGlobal",
        )
    }

    var available: Boolean = false
        private set

    /** 建虚拟屏失败（普通签名 / ROM 限制），宿主据此隐藏嵌入、露出 NavPage 的静态占位。 */
    var failed: Boolean = false
        private set
    var onFailed: (() -> Unit)? = null

    private var amapPkg: String = ""

    private val texture: TextureView = TextureView(context).apply {
        isOpaque = false
        isClickable = true
        background = null
    }

    private var virtualDisplay: VirtualDisplay? = null
    private var textureSurface: Surface? = null
    private var displayId: Int = -1
    private var inputForwarder: Any? = null
    private var inputManager: Any? = null
    private var launched = false
    private var lastVW = 0
    private var lastVH = 0
    private val handler = Handler(Looper.getMainLooper())

    init {
        amapPkg = resolvePackage()
        if (amapPkg.isEmpty()) {
            Logx.d(LogTags.NAV_UI, "高德嵌入跳过：未安装高德车机版", "candidates" to CANDIDATES.joinToString(","))
        } else {
            clipRounded(texture, 22f)
            addView(texture, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            texture.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                    ensureDisplay(st, w, h)
                }

                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
                    resizeDisplay(w, h)
                }

                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                    // 只摘输出面，不释放虚拟屏（回来时重新接上，高德 task 一直在虚拟屏上）
                    runCatching { virtualDisplay?.surface = null }
                    textureSurface?.let { runCatching { it.release() } }
                    textureSurface = null
                    return true
                }

                override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
            }
            texture.setOnTouchListener { _, event -> forwardTouch(event) }
            available = true
            Logx.i(LogTags.NAV_UI, "高德嵌入准备就绪（镜像路线）", "pkg" to amapPkg)
        }
    }

    private fun resolvePackage(): String {
        val pm = context.packageManager
        for (pkg in CANDIDATES) {
            if (runCatching { pm.getLaunchIntentForPackage(pkg) }.getOrNull() != null) return pkg
        }
        return runCatching {
            pm.getInstalledApplications(0).map { it.packageName }
                .firstOrNull { it.startsWith("com.autonavi.") && pm.getLaunchIntentForPackage(it) != null }
        }.getOrNull().orEmpty()
    }

    private fun fail(reason: String) {
        if (failed) return
        failed = true
        Logx.w(LogTags.NAV_UI, "高德嵌入不可用", "reason" to reason)
        post { onFailed?.invoke() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) resizeDisplay(w, h)
    }

    override fun onDetachedFromWindow() {
        releaseDisplay()
        super.onDetachedFromWindow()
    }

    private fun ensureDisplay(st: SurfaceTexture, w: Int, h: Int) {
        if (w <= 0 || h <= 0) return
        val surface = Surface(st)
        textureSurface?.let { old -> if (old !== surface) runCatching { old.release() } }
        textureSurface = surface
        val existing = virtualDisplay
        if (existing != null) {
            runCatching {
                existing.surface = surface
                resizeDisplay(w, h)
            }
            Logx.i(LogTags.NAV_UI, "高德嵌入重新接上 Surface", "display" to displayId)
            return
        }
        val dm = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        if (dm == null) {
            fail("拿不到 DisplayManager")
            return
        }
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
                dm, "E03 高德地图", w, h, resources.displayMetrics.densityDpi,
                surface, FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY,
            ) as? VirtualDisplay
        }.onFailure {
            Logx.w(LogTags.NAV_UI, "高德嵌入建虚拟屏失败", "reason" to "${it.javaClass.simpleName}: ${it.message}")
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
        Logx.i(LogTags.NAV_UI, "高德嵌入虚拟屏就绪", "display" to displayId, "size" to "${w}x$h")
        dontOverrideDisplayInfo(displayId)
        createInputForwarder(displayId)
        launch(displayId)
        scheduleMigrate()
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

    private fun scheduleMigrate() {
        handler.removeCallbacks(migrateRunnable)
        migrateRound = 0
        handler.postDelayed(migrateRunnable, migrateDelays[0])
    }

    private fun migrateIfNeeded() {
        if (displayId <= 0) return
        val tasks = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            @Suppress("DEPRECATION")
            am?.getRunningTasks(80).orEmpty()
        }.getOrDefault(emptyList())
        for (t in tasks) {
            val base = runCatching { t.javaClass.getField("baseActivity").get(t) as? android.content.ComponentName }.getOrNull()
            val top = runCatching { t.javaClass.getField("topActivity").get(t) as? android.content.ComponentName }.getOrNull()
            val pkg = base?.packageName ?: top?.packageName
            if (pkg != amapPkg) continue
            val taskId = runCatching { t.javaClass.getField("taskId").getInt(t) }.getOrNull()
                ?: runCatching { t.javaClass.getField("id").getInt(t) }.getOrNull() ?: continue
            val onDisplay = runCatching { t.javaClass.getField("displayId").getInt(t) }.getOrNull()
            if (onDisplay == displayId) return
            val moved = moveTaskToDisplay(taskId)
            Logx.i(LogTags.NAV_UI, "高德嵌入迁移任务", "taskId" to taskId, "from" to (onDisplay ?: -1), "to" to displayId, "ok" to moved)
            return
        }
    }

    private fun moveTaskToDisplay(taskId: Int): Boolean {
        val services = listOfNotNull(
            runCatching { Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null) }.getOrNull(),
            runCatching { android.app.ActivityManager::class.java.getMethod("getService").invoke(null) }.getOrNull(),
        )
        for (svc in services) {
            val m = svc.javaClass.methods.firstOrNull { it.name == "moveTaskToDisplay" && it.parameterTypes.size == 3 } ?: continue
            val ok = runCatching {
                m.isAccessible = true
                m.invoke(svc, taskId, displayId, true)
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun resizeDisplay(w: Int, h: Int) {
        val vd = virtualDisplay ?: return
        if (w <= 0 || h <= 0 || (w == lastVW && h == lastVH)) return
        lastVW = w
        lastVH = h
        runCatching { vd.resize(w, h, resources.displayMetrics.densityDpi) }
        Logx.d(LogTags.NAV_UI, "高德嵌入虚拟屏改尺寸", "size" to "${w}x$h")
    }

    private fun launch(displayId: Int) {
        if (launched) return
        val pm = context.packageManager
        // 直接用 MainMapActivity：走 launcher 的 UsbFillActivity 会把 MainMapActivity 落回主屏（实测）
        val main = android.content.ComponentName(amapPkg, MAIN_ACTIVITY)
        val hasMain = runCatching { pm.getActivityInfo(main, 0) }.isSuccess
        val intent = if (hasMain) {
            android.content.Intent().setComponent(main)
        } else {
            runCatching { pm.getLaunchIntentForPackage(amapPkg) }.getOrNull() ?: return
        }
        intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val ok = runCatching {
            val cls = Class.forName("android.app.ActivityOptions")
            val opts = cls.getMethod("makeBasic").invoke(null)
            cls.getMethod("setLaunchDisplayId", Int::class.javaPrimitiveType).invoke(opts, displayId)
            val bundle = cls.getMethod("toBundle").invoke(opts) as Bundle
            context.startActivity(intent, bundle)
            true
        }.onFailure {
            Logx.w(LogTags.NAV_UI, "高德嵌入启动失败", "reason" to "${it.javaClass.simpleName}: ${it.message}")
        }.getOrDefault(false)
        launched = ok
        if (ok) Logx.i(LogTags.NAV_UI, "高德嵌入已启动", "display" to displayId)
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
        Logx.i(
            LogTags.NAV_UI,
            "高德嵌入触摸通道",
            "display" to id,
            "forwarder" to (forwarder != null),
            "inject" to (inputManager != null),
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
        // Android 10+ 没有 createInputForwarder：复制事件 → setDisplayId(虚拟屏) → injectInputEvent
        val im = inputManager ?: return false
        val copy = MotionEvent.obtain(event)
        val displayOk = runCatching {
            val setDisplay = copy.javaClass.getMethod("setDisplayId", Int::class.javaPrimitiveType)
            setDisplay.isAccessible = true
            setDisplay.invoke(copy, displayId)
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
            val inject = im.javaClass.methods.firstOrNull {
                it.name == "injectInputEvent" && it.parameterTypes.size == 2
            } ?: return@runCatching false
            inject.isAccessible = true
            inject.invoke(im, copy, 0)
            true
        }.getOrDefault(false)
        copy.recycle()
        if (event.actionMasked == MotionEvent.ACTION_DOWN && !ok) {
            Logx.d(LogTags.NAV_UI, "高德嵌入 injectInputEvent 失败")
        }
        // 注入到虚拟屏后系统焦点会切到虚拟屏上的高德，把焦点抢回主屏桌面，否则 HOME/翻页/按键会失效
        handler.removeCallbacks(focusRunnable)
        handler.postDelayed(focusRunnable, 40L)
        return true
    }

    private val focusRunnable = Runnable { restoreLauncherFocus() }

    /** 把系统输入焦点切回主屏的桌面任务（setFocusedTask / setFocusedRootTask）。 */
    private fun restoreLauncherFocus() {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
        val tasks = runCatching {
            @Suppress("DEPRECATION")
            am.getRunningTasks(80)
        }.getOrNull() ?: return
        val own = tasks.firstOrNull { t ->
            val base = runCatching { t.javaClass.getField("baseActivity").get(t) as? android.content.ComponentName }.getOrNull()
            val top = runCatching { t.javaClass.getField("topActivity").get(t) as? android.content.ComponentName }.getOrNull()
            (base?.packageName == context.packageName || top?.packageName == context.packageName)
        } ?: return
        val taskId = runCatching { own.javaClass.getField("taskId").getInt(own) }.getOrNull()
            ?: runCatching { own.javaClass.getField("id").getInt(own) }.getOrNull() ?: return
        val svc = runCatching {
            Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null)
        }.getOrNull() ?: return
        val candidates = svc.javaClass.methods.filter {
            it.name == "setFocusedTask" || it.name == "setFocusedRootTask"
        }
        for (m in candidates) {
            val ok = runCatching {
                m.isAccessible = true
                when (m.parameterTypes.size) {
                    1 -> m.invoke(svc, taskId)
                    2 -> m.invoke(svc, taskId, 0)
                    else -> return@runCatching false
                }
                true
            }.getOrDefault(false)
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
        inputForwarder = null
        runCatching { virtualDisplay?.release() }
        virtualDisplay = null
        textureSurface?.let { runCatching { it.release() } }
        textureSurface = null
        displayId = -1
        launched = false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        // 清掉上次进程/虚拟屏残留的焦点显示，保证 HOME/返回键先落在主屏桌面
        handler.postDelayed(focusRunnable, 300L)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) post { updateTapExcludeRegion() }
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (isShown) {
            post {
                updateTapExcludeRegion()
                ensureAlive()
            }
            handler.postDelayed(focusRunnable, 120L)
        }
    }

    /** 高德任务被最近任务关闭/清空后重新拉起，避免画面停在被杀前的最后一帧（浮层收起/切回导航页时调用）。 */
    fun ensureAlive() {
        if (displayId <= 0) return
        val tasks = runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            @Suppress("DEPRECATION")
            am?.getRunningTasks(80).orEmpty()
        }.getOrDefault(emptyList())
        val alive = tasks.any { t ->
            val base = runCatching { t.javaClass.getField("baseActivity").get(t) as? android.content.ComponentName }.getOrNull()
            val top = runCatching { t.javaClass.getField("topActivity").get(t) as? android.content.ComponentName }.getOrNull()
            base?.packageName == amapPkg || top?.packageName == amapPkg
        }
        if (alive) return
        launched = false
        launch(displayId)
        scheduleMigrate()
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
        val m = session?.javaClass?.methods?.firstOrNull { it.name == "updateTapExcludeRegion" }
        if (window == null || session == null || m == null) return
        val loc = IntArray(2)
        view.getLocationOnScreen(loc)
        val dm = resources.displayMetrics
        val scale = minOf(dm.widthPixels / 1920f, dm.heightPixels / 1080f).takeIf { it > 0f } ?: 1f
        val w = (view.width * scale).toInt()
        val h = (view.height * scale).toInt()
        runCatching {
            m.isAccessible = true
            if (m.parameterTypes.size == 2) {
                // Android 11+：updateTapExcludeRegion(IWindow, Region)
                val iWindow = runCatching { window.javaClass.getMethod("getIWindow").invoke(window) }.getOrNull()
                if (iWindow != null) {
                    val region = android.graphics.Region(loc[0], loc[1], loc[0] + w, loc[1] + h)
                    m.invoke(session, iWindow, region)
                }
            } else {
                // Android 9/10：updateTapExcludeRegion(Window|IBinder, hashCode, x, y, w, h)
                val first: Any? = when {
                    m.parameterTypes[0].isAssignableFrom(android.view.Window::class.java) -> window
                    m.parameterTypes[0].isAssignableFrom(android.os.IBinder::class.java) ->
                        runCatching { window.javaClass.getMethod("getWindowToken").invoke(window) }.getOrNull()
                    else -> null
                }
                m.invoke(session, first, view.hashCode(), loc[0], loc[1], w, h)
            }
            Unit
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
