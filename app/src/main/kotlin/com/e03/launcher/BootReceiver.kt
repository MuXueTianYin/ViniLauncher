package com.e03.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.e03.launcher.core.AdbAutoStart
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.Prefs
import com.e03.launcher.service.LauncherBackendService

/** 开机自启：服务保活无条件启动；桌面 Activity 按“桌面开机启动”开关决定是否拉起。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        runCatching {
            context.startForegroundService(Intent(context, LauncherBackendService::class.java))
        }
        val app = context.applicationContext
        runCatching { com.e03.launcher.core.BootApps.schedule(app, "开机广播") }
        // 音乐自启动补充触发点：开机广播后延迟 2 秒尝试（状态机内部幂等，桌面前台/通知监听连接也会触发）。
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching { com.e03.launcher.core.media.MediaBridge.get().launchDefaultIfNeeded(app) }
        }, 2000L)
        AdbAutoStart.apply(app, AdbAutoStart.TRIGGER_BOOT)
        HotspotController.applyAutoStart(app, "开机广播")
        runCatching { com.e03.launcher.core.TaskScheduler.scheduleBootTasks(context.applicationContext, Prefs(context)) }
        if (Prefs(context).bootAutostart) {
            runCatching {
                context.startActivity(
                    Intent(context, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }
        }
    }
}
