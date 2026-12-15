package com.e03.launcher.core

import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/**
 * 系统能力层（裁剪移植自 cardesk core/SystemOps.kt）：能力清单与重启车机。
 * 能力不足时返回 false 由调用方降级；不复制静默安装/按键注入等未接入功能。
 */
object SystemOps {

    enum class Capability(val label: String, val permission: String?) {
        SECURE_SETTINGS("系统设置写入", "android.permission.WRITE_SECURE_SETTINGS"),
        WRITE_SETTINGS("设置写入(WRITE_SETTINGS)", "android.permission.WRITE_SETTINGS"),
        CHANGE_COMPONENT("组件启停", "android.permission.CHANGE_COMPONENT_ENABLED_STATE"),
        REBOOT("重启", "android.permission.REBOOT"),
        RECENT_TASKS("最近任务", "android.permission.REAL_GET_TASKS"),
        MEDIA_CONTROL("媒体会话控制", "android.permission.MEDIA_CONTENT_CONTROL"),
        WIFI_STATE("WiFi/热点状态", "android.permission.ACCESS_WIFI_STATE"),
        WIFI_CHANGE("WiFi/热点切换", "android.permission.CHANGE_WIFI_STATE"),
        TETHER("热点共享(TETHER_PRIVILEGED)", "android.permission.TETHER_PRIVILEGED"),
        NETWORK_SETTINGS("网络设置(NETWORK_SETTINGS)", "android.permission.NETWORK_SETTINGS"),
        INSTALL_PACKAGES("静默安装", "android.permission.INSTALL_PACKAGES"),
        SYSTEM_UID("系统 uid", null),
    }

    private val SIGNATURE_OR_PRIVILEGED = setOf(
        Capability.SECURE_SETTINGS,
        Capability.WRITE_SETTINGS,
        Capability.CHANGE_COMPONENT,
        Capability.REBOOT,
        Capability.RECENT_TASKS,
        Capability.MEDIA_CONTROL,
        Capability.TETHER,
        Capability.NETWORK_SETTINGS,
        Capability.INSTALL_PACKAGES,
    )

    fun isPlatformSigned(context: Context): Boolean = runCatching {
        val pm = context.packageManager
        pm.checkSignatures(context.packageName, "android") == PackageManager.SIGNATURE_MATCH
    }.getOrDefault(false)

    fun isSystemUid(context: Context): Boolean = runCatching {
        context.packageManager.getApplicationInfo(context.packageName, 0).uid == 1000
    }.getOrDefault(false)

    fun hasPermission(context: Context, permission: String?): Boolean {
        if (permission == null) return true
        return runCatching {
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isAvailable(context: Context, capability: Capability): Boolean {
        val granted = hasPermission(context, capability.permission)
        val ok = when (capability) {
            Capability.SYSTEM_UID -> isSystemUid(context)
            in SIGNATURE_OR_PRIVILEGED -> granted || (isPlatformSigned(context) && isSystemUid(context))
            else -> granted
        }
        Logx.d(
            LogTags.SYS,
            "系统能力检测",
            "capability" to capability.name,
            "permission" to capability.permission,
            "available" to ok,
        )
        return ok
    }

    fun capabilityReport(context: Context): List<Pair<Capability, Boolean>> =
        Capability.values().map { it to isAvailable(context, it) }

    /** 重启车机：PowerManager.reboot(null)（REBOOT 权限），失败回退 `su -c reboot`。 */
    fun reboot(context: Context): Boolean {
        val direct = runCatching {
            val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            pm.reboot(null)
            true
        }.getOrDefault(false)
        if (direct) {
            Logx.i(LogTags.SYS, "重启车机：PowerManager.reboot 已下发")
            return true
        }
        val su = runCatching {
            val process = Runtime.getRuntime().exec(arrayOf("su", "-c", "reboot"))
            process.waitFor() == 0
        }.getOrDefault(false)
        if (su) {
            Logx.i(LogTags.SYS, "重启车机：su -c reboot 已下发")
        } else {
            Logx.w(LogTags.SYS, "重启车机失败：无系统权限且 su 不可用")
        }
        return su
    }
}
