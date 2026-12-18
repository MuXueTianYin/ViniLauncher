package com.e03.launcher.core.log

import android.content.Context
import android.os.Build
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.live.VehicleBridge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 运行状态速览（只读，移植自 cardesk core/log/StatusSnapshot.kt 并适配 E03）。
 * 用于诊断日志页与诊断包 summary.txt 的状态段；绝不触发任何写入车机的动作。
 */
object StatusSnapshot {

    fun text(context: Context): String {
        val app = context.applicationContext
        val sb = StringBuilder()
        sb.append("viniLauncher ").append(versionName(app)).append('\n')
        sb.append("车控通道：").append(channelLine(app)).append('\n')
        sb.append("热点：").append(runCatching {
            val st = com.e03.launcher.core.HotspotController.getApState(app)
            com.e03.launcher.core.HotspotController.stateLabel(st) +
                (com.e03.launcher.core.HotspotController.readSsid(app)?.let { " · $it" } ?: "")
        }.getOrDefault("读取失败")).append('\n')
        sb.append("通知使用权：").append(runCatching {
            if (com.e03.launcher.core.media.MediaBridge.get().notificationAccessGranted(app)) "已授权" else "未授权"
        }.getOrDefault("读取失败")).append('\n')
        sb.append("日志：级别 ").append(Logx.level().label)
            .append("，文件 ").append(Logx.logDirectory()?.listFiles()?.size ?: 0).append(" 份")
            .append("，占用 ").append(Logx.totalBytes() / 1024).append(" KB")
            .append("（上限 ").append(FileLogSink.MAX_TOTAL_BYTES / 1024).append(" KB）")
            .append("，已写 ").append(Logx.writtenLines()).append(" 行")
            .append('\n')
        if (Logx.degraded()) {
            sb.append("⚠ 日志落盘已降级：磁盘剩余空间不足，只写 Logcat\n")
        }
        sb.append("时间：").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date()))
        return sb.toString()
    }

    fun channelLine(context: Context): String = runCatching {
        val prefs = Prefs(context)
        buildString {
            append(VehicleBridge.source)
            if (!VehicleBridge.isReal) append("（未取得原车车控句柄）")
            VehicleBridge.lastError?.let { append("；最近错误：").append(it) }
            append("；360=").append(if (VehicleBridge.is360On) "已打开" else "已关闭")
            append("；默认媒体源=").append(prefs.defaultMusicSource)
        }
    }.getOrDefault("未初始化")

    private fun versionName(context: Context): String = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        val code = if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else {
            @Suppress("DEPRECATION")
            pi.versionCode.toLong()
        }
        "${pi.versionName ?: "?"} ($code)"
    }.getOrDefault("?")
}
