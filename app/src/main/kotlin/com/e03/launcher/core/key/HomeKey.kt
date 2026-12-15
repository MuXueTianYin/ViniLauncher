package com.e03.launcher.core.key

import android.content.Context
import android.os.SystemClock
import com.e03.launcher.core.Prefs

/** Home 双击打开本项目最近任务：Input 拦截优先 + HOME intent 兜底；与 cardesk 同口径。 */
object HomeKeyRuntime {
    enum class Action { NONE, GO_HOME, SHOW_RECENTS }
    private const val DOUBLE_WINDOW_MS = 350L

    @Volatile var onGoHome: (() -> Unit)? = null
    @Volatile var onShowRecents: (() -> Unit)? = null
    @Volatile var interceptorActive: Boolean = false
        private set
    @Volatile var interceptorStatus: String = "未启动"
        private set

    private var lastPressAt = 0L
    private var lastInterceptAt = 0L
    private var listener: InputHub.Listener? = null
    private var statusSync: (() -> Unit)? = null

    fun start(context: Context, prefs: Prefs) {
        if (listener != null) return
        val app = context.applicationContext ?: context
        val l = object : InputHub.Listener {
            override fun onKeyPressed(keyCode: Int): Boolean {
                onInterceptPress(prefs)
                return prefs.homeDoubleRecents
            }
            override fun onKeyReleased(keyCode: Int): Boolean = prefs.homeDoubleRecents
        }
        listener = l
        val sync = {
            interceptorActive = InputHub.isKeyAccepted(3)
            interceptorStatus = InputHub.statusText
            RecentsSuppressor.sync(app, prefs)
        }
        statusSync = sync
        InputHub.addStatusListener(sync)
        InputHub.register(app, intArrayOf(3), l)
        sync()
    }

    fun stop(context: Context, prefs: Prefs) {
        val l = listener ?: return
        listener = null
        statusSync?.let { InputHub.removeStatusListener(it) }
        statusSync = null
        InputHub.unregister(l)
        interceptorActive = false
        interceptorStatus = "已停止"
        RecentsSuppressor.release(context.applicationContext ?: context, prefs)
    }

    fun reset() {
        lastPressAt = 0L
        lastInterceptAt = 0L
    }

    fun onInterceptPress(prefs: Prefs) {
        lastInterceptAt = SystemClock.uptimeMillis()
        press(prefs, "车机 Input 拦截", dispatch = true)
    }

    fun onHomeIntent(prefs: Prefs): Action {
        if (interceptorActive) {
            prefs.lastHomeDiag = "回声忽略（Input 接管中）"
            return Action.NONE
        }
        return press(prefs, "HOME intent", dispatch = true)
    }

    fun simulate(prefs: Prefs, dispatch: Boolean = true): Action =
        press(prefs, "设置页自测", dispatch)

    fun diag(prefs: Prefs): String = prefs.lastHomeDiag

    private fun press(prefs: Prefs, source: String, dispatch: Boolean): Action {
        if (!prefs.homeDoubleRecents) {
            lastPressAt = 0L
            return Action.NONE
        }
        val now = SystemClock.uptimeMillis()
        val action = if (lastPressAt > 0L && now - lastPressAt <= DOUBLE_WINDOW_MS) {
            lastPressAt = 0L
            Action.SHOW_RECENTS
        } else {
            lastPressAt = now
            Action.GO_HOME
        }
        val text = when (action) {
            Action.GO_HOME -> "回桌面"
            Action.SHOW_RECENTS -> "双击 · 最近任务"
            Action.NONE -> "无动作"
        }
        prefs.lastHomeDiag = "$source · $text"
        if (dispatch) {
            when (action) {
                Action.GO_HOME -> onGoHome?.invoke()
                Action.SHOW_RECENTS -> onShowRecents?.invoke()
                Action.NONE -> Unit
            }
        }
        return action
    }
}

/** 可选增强：接管 Home 时压制原车最近任务，避免双弹；需系统权限与实车组件。 */
object RecentsSuppressor {
    private const val TARGET = "com.ecarx.recents"

    fun sync(context: Context, prefs: Prefs) {
        if (prefs.homeDoubleRecents && HomeKeyRuntime.interceptorActive) {
            if (installed(context)) {
                runCatching {
                    context.packageManager.setApplicationEnabledSetting(
                        TARGET,
                        android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER,
                        android.content.pm.PackageManager.DONT_KILL_APP,
                    )
                    prefs.oemRecentsSuppressed = true
                }
            }
        } else {
            release(context, prefs)
        }
    }

    fun release(context: Context, prefs: Prefs) {
        if (!prefs.oemRecentsSuppressed) return
        runCatching {
            context.packageManager.setApplicationEnabledSetting(
                TARGET,
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DEFAULT,
                android.content.pm.PackageManager.DONT_KILL_APP,
            )
            prefs.oemRecentsSuppressed = false
        }
    }

    fun status(context: Context, prefs: Prefs): String = when {
        !installed(context) -> "未安装（模拟器/非 E03）"
        prefs.oemRecentsSuppressed -> "已压制"
        else -> "未压制"
    }

    private fun installed(context: Context): Boolean =
        runCatching { context.packageManager.getApplicationInfo(TARGET, 0) }.isSuccess
}
