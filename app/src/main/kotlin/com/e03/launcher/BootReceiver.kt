package com.e03.launcher

import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import com.e03.launcher.core.HomeGuard
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import android.content.Context
import android.content.Intent
import com.e03.launcher.core.AdbAutoStart
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.SystemPolicy
import com.e03.launcher.service.LauncherBackendService

/** 开机自启：服务保活无条件启动；桌面 Activity 按“桌面开机启动”开关决定是否拉起。 */
class BootReceiver : BroadcastReceiver() {
    @Suppress("DEPRECATION")
    private fun restoreAfterUpdate(app: Context, prefs: Prefs, wasHome: Boolean) {
        val am = app.getSystemService(ActivityManager::class.java)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolved = home.resolveActivity(app.packageManager)?.packageName
        val top = runCatching { am.getRunningTasks(1).firstOrNull()?.topActivity }.getOrNull()
        val chooser = top?.className == "com.android.internal.app.ResolverActivity"
        val restore = BootHome.restoreAfterUpdate(wasHome, resolved == app.packageName,
            resolved == "android", top == null || chooser, top?.packageName == app.packageName)
        Logx.i(LogTags.APP, "更新后恢复导航", "wasHome" to wasHome, "restore" to restore)
        if (!prefs.persistentDock) return
        if (restore) {
            if (prefs.forceHome && wasHome && resolved == "android") runCatching { HomeGuard.enforce(app) }
            runCatching { app.startActivity(MainActivity.homeIntent(app)) }
        } else {
            SystemPolicy.apply(app, prefs.hideStatus, prefs.hideDock)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            val prefs = Prefs(context)
            if (prefs.persistentDock) {
                val app = context.applicationContext
                val wasHome = prefs.flag("last_default_home")
                val pending = goAsync()
                android.os.AsyncTask.THREAD_POOL_EXECUTOR.execute {
                    try {
                        restoreAfterUpdate(app, prefs, wasHome)
                    } finally {
                        pending.finish()
                    }
                }
            }
            return
        }
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        if (!context.getSystemService(android.os.UserManager::class.java).isUserUnlocked) return
        val prefs = Prefs(context)
        val count = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
        if (count >= 0 && prefs.longValue("desktop_boot_count", -1L) == count.toLong()) return
        runCatching {
            context.startForegroundService(Intent(context, LauncherBackendService::class.java))
        }.onFailure { Logx.w(LogTags.APP, "开机服务启动失败", it) }
        val app = context.applicationContext
        if (count >= 0) prefs.setLongValue("desktop_boot_count", count.toLong())
        Logx.i(LogTags.APP, "开机广播", "boot" to count, "autostart" to prefs.bootAutostart)
        if (prefs.bootAutostart) BootHome.schedule(app, prefs)
        runCatching { com.e03.launcher.core.BootApps.schedule(app, "开机广播") }
        // 音乐自启动补充触发点：开机广播后延迟 2 秒尝试（状态机内部幂等，桌面前台/通知监听连接也会触发）。
        Handler(Looper.getMainLooper()).postDelayed({
            runCatching { com.e03.launcher.core.media.MediaBridge.get().launchDefaultIfNeeded(app) }
        }, 2000L)
        AdbAutoStart.apply(app, AdbAutoStart.TRIGGER_BOOT)
        HotspotController.applyAutoStart(app, "开机广播")
        runCatching { com.e03.launcher.core.TaskScheduler.scheduleBootTasks(context.applicationContext, Prefs(context)) }
    }
}

/** 只处理冷启动竞争。用户已操作桌面、打开其他应用或进入倒车时不抢前台。 */
internal object BootHome {
    @Volatile var interacted = false
    @Volatile var lastStage = "未收到开机事件"
        private set

    fun restoreAfterUpdate(wasHome: Boolean, defaultHome: Boolean, unresolved: Boolean,
                           idle: Boolean, ownTop: Boolean) =
        ownTop || (idle && (defaultHome || (wasHome && unresolved)))

    fun shouldRestore(top: String?, home: Boolean, configured: Boolean, touched: Boolean): Boolean =
        !touched && !configured && !top.isNullOrBlank() &&
            (home || top == "com.estrongs.android.pop" || top == "com.ecarx.launcher3")

    @Suppress("DEPRECATION")
    fun schedule(app: Context, prefs: Prefs) {
        val deadline = SystemClock.elapsedRealtime() + 16_000L
        val main = Handler(Looper.getMainLooper())
        Thread({
            val pm = app.packageManager
            val homes = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0)
                    .map { android.content.ComponentName(it.activityInfo.packageName, it.activityInfo.name) }.toSet()
            }.getOrDefault(emptySet())
            if (prefs.forceHome) runCatching { HomeGuard.enforce(app) }
            val am = app.getSystemService(ActivityManager::class.java)
            for (delay in longArrayOf(0L, 3000L, 6500L)) {
                if (delay > 0) Thread.sleep(delay)
                if (interacted || !prefs.bootAutostart || SystemClock.elapsedRealtime() > deadline) {
                    lastStage = if (interacted) "已操作桌面" else "已结束补启动"
                    Logx.i(LogTags.APP, "冷启动检查结束", "stage" to lastStage)
                    break
                }
                val activity = runCatching { am.getRunningTasks(1).firstOrNull()?.topActivity }.getOrNull()
                val top = activity?.packageName
                val configured = prefs.bootAppsEnabled && top in prefs.bootAppsList
                val restore = top != app.packageName && shouldRestore(top, activity in homes, configured, interacted)
                lastStage = when {
                    top == null -> "前台不可见"
                    top == app.packageName -> "桌面已在前台"
                    restore -> "补启动桌面"
                    else -> "保留其他前台"
                }
                Logx.i(LogTags.APP, "冷启动检查", "stage" to lastStage, "top" to top, "inBootList" to configured)
                if (restore) main.post {
                    if (!interacted && prefs.bootAutostart && SystemClock.elapsedRealtime() <= deadline &&
                        runCatching { am.getRunningTasks(1).firstOrNull()?.topActivity }.getOrNull() == activity) {
                        runCatching { app.startActivity(MainActivity.homeIntent(app)) }
                            .onFailure { Logx.w(LogTags.APP, "桌面补启动失败", it) }
                    }
                } else if (top != null && top != app.packageName) break
            }
        }, "e03-boot-home").start()
    }
}
