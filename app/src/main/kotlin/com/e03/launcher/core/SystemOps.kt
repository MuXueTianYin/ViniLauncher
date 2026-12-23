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

    @Volatile private var cachedPlatformSigned: Boolean? = null
    @Volatile private var cachedSystemUid: Boolean? = null

    fun isPlatformSigned(context: Context): Boolean {
        cachedPlatformSigned?.let { return it }
        val ok = runCatching {
            val pm = context.packageManager
            pm.checkSignatures(context.packageName, "android") == PackageManager.SIGNATURE_MATCH
        }.getOrDefault(false)
        cachedPlatformSigned = ok
        return ok
    }

    fun isSystemUid(context: Context): Boolean {
        cachedSystemUid?.let { return it }
        val ok = runCatching {
            context.packageManager.getApplicationInfo(context.packageName, 0).uid == 1000
        }.getOrDefault(false)
        cachedSystemUid = ok
        return ok
    }

    fun hasPermission(context: Context, permission: String?): Boolean {
        if (permission == null) return true
        return runCatching {
            context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
    }

    fun isAvailable(context: Context, capability: Capability, log: Boolean = true): Boolean {
        val granted = hasPermission(context, capability.permission)
        val ok = when (capability) {
            Capability.SYSTEM_UID -> isSystemUid(context)
            in SIGNATURE_OR_PRIVILEGED -> granted || (isPlatformSigned(context) && isSystemUid(context))
            else -> granted
        }
        if (log) {
            Logx.d(
                LogTags.SYS,
                "系统能力检测",
                "capability" to capability.name,
                "permission" to capability.permission,
                "available" to ok,
            )
        }
        return ok
    }

    /** 诊断页批量探测：不逐项打日志，签名/UID 结果进程内缓存。 */
    fun capabilityReport(context: Context): List<Pair<Capability, Boolean>> =
        Capability.values().map { it to isAvailable(context, it, log = false) }

    /**
     * 重启 / 关机：按顺序尝试多条路径（参考应用管家公签版重启列表，去掉 recovery/bootloader 等高风险项）：
     * 1) PowerManager.reboot/shutdown 传非空合法 reason（Android 12 MuMu 拒绝 null，只能用 "TriggeredByNemu"；
     *    标准 AOSP 9/10 接受 "userrequested"）；
     * 2) `svc power reboot/shutdown`；
     * 3) `/system/bin/reboot [-p]`；
     * 4) `su -c reboot [-p]`。
     * 若某方式成功，系统会结束进程不会返回；全部未生效返回 false 由 UI 提示。
     */
    fun reboot(context: Context, onStep: ((String) -> Unit)? = null): Boolean =
        powerAction(context, shutdown = false, onStep = onStep)

    fun shutdown(context: Context, onStep: ((String) -> Unit)? = null): Boolean =
        powerAction(context, shutdown = true, onStep = onStep)

    private fun powerAction(context: Context, shutdown: Boolean, onStep: ((String) -> Unit)?): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val attempts = ArrayList<Pair<String, () -> Boolean>>()
        val reasons = arrayOf("userrequested", MUMU_SHUTDOWN_REASON)
        if (pm != null) {
            if (shutdown) {
                reasons.forEach { r -> attempts.add("PowerManager.shutdown($r)" to { attemptPowerManager(pm, true, r) }) }
            } else {
                reasons.forEach { r -> attempts.add("PowerManager.reboot($r)" to { attemptPowerManager(pm, false, r) }) }
            }
        }
        if (shutdown) {
            attempts.add("svc power shutdown" to { exec("svc", "power", "shutdown") })
            attempts.add("reboot -p" to { exec("/system/bin/reboot", "-p") })
            attempts.add("su -c reboot -p" to { exec("su", "-c", "reboot -p") })
        } else {
            attempts.add("svc power reboot" to { exec("svc", "power", "reboot") })
            attempts.add("reboot" to { exec("/system/bin/reboot") })
            attempts.add("su -c reboot" to { exec("su", "-c", "reboot") })
        }
        val tag = if (shutdown) "关机" else "重启"
        for ((method, run) in attempts) {
            val ok = runCatching { run() }.getOrElse { e ->
                Logx.w(LogTags.SYS, "${tag}尝试异常", "method" to method, "err" to "${e.javaClass.simpleName}: ${e.message}")
                false
            }
            Logx.i(LogTags.SYS, "${tag}尝试", "method" to method, "ok" to ok)
            onStep?.invoke("$method：${if (ok) "已调用" else "失败"}")
            if (!ok) continue
            // PowerManager 在部分 ROM（MuMu）会静默拒绝且不抛异常；等待后仍存活则继续尝试下一种。
            Thread.sleep(if (method.startsWith("PowerManager")) 800L else 500L)
        }
        Logx.w(LogTags.SYS, "${tag}车机失败：所有方式均未生效", "attempts" to attempts.size)
        return false
    }

    /**
     * PowerManager 调用放在独立线程并等待最多 1.2 秒：
     * MuMu 对非法 reason 会在 ShutdownThread 拒绝后让 binder 调用迟迟不返回，超时后继续下一方案；
     * 真机正常重启时系统会直接结束进程，不会走到后续方案。
     */
    private fun attemptPowerManager(pm: PowerManager, shutdown: Boolean, reason: String): Boolean {
        val done = java.util.concurrent.CountDownLatch(1)
        var failure: Throwable? = null
        Thread({
            try {
                if (shutdown) invokeShutdown(pm, reason) else invokeReboot(pm, reason)
            } catch (t: Throwable) {
                failure = t
            } finally {
                done.countDown()
            }
        }, "e03-pm").apply { isDaemon = true }.start()
        if (!done.await(1200L, java.util.concurrent.TimeUnit.MILLISECONDS)) {
            Logx.w(LogTags.SYS, "PowerManager 调用未返回，继续下一方案", "reason" to reason, "shutdown" to shutdown)
            return false
        }
        failure?.let { throw it }
        return true
    }

    private fun invokeReboot(pm: PowerManager, reason: String) {
        pm.reboot(reason)
    }

    private fun invokeShutdown(pm: PowerManager, reason: String) {
        val method = PowerManager::class.java.getMethod(
            "shutdown",
            Boolean::class.javaPrimitiveType,
            String::class.java,
            Boolean::class.javaPrimitiveType,
        )
        method.invoke(pm, false, reason, false)
    }

    private fun exec(vararg cmd: String): Boolean {
        val process = runCatching { Runtime.getRuntime().exec(cmd) }.getOrNull() ?: return false
        val finished = runCatching { process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS) }.getOrDefault(false)
        if (!finished) {
            runCatching { process.destroy() }
            return false
        }
        return process.exitValue() == 0
    }

    /** MuMu Android 12 的 ShutdownThread 只接受该 reason（AOSP 9/10 传任意非空字符串均可）。 */
    private const val MUMU_SHUTDOWN_REASON = "TriggeredByNemu"
}
