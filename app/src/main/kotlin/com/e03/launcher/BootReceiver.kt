package com.e03.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.e03.launcher.service.LauncherBackendService

/** 开机自启：拉起后台服务；Activity 启动在新 Android 上可能被后台限制，失败即忽略。 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_LOCKED_BOOT_COMPLETED) return
        runCatching {
            context.startForegroundService(Intent(context, LauncherBackendService::class.java))
        }
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
    }
}
