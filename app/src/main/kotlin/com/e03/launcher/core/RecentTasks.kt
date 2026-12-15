package com.e03.launcher.core

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

/**
 * 最近任务（后台管理）：读取系统最近任务、切回前台、单条关闭、锁定与清空。
 * 逻辑对照 cardesk `RecentTasks` 与手机最近任务语义：平台签名 + uid 1000（system 变体）时拥有完整能力；
 * 普通调试签名读不到其他应用任务时降级为空列表或提示，不会崩溃。
 */
class RecentTasks(
    private val context: Context,
    private val system: System = ActivityManagerSystem(context),
) {
    data class App(val pkg: String, val taskId: Int, val label: String, val icon: Drawable?)

    enum class State { READY, NO_PERMISSION, UNSUPPORTED }

    /** 系统侧接口：生产用 [ActivityManagerSystem]，测试可注入假实现。 */
    interface System {
        fun list(max: Int): List<Raw>
        fun moveToFront(taskId: Int): Boolean
        fun remove(taskId: Int): Boolean
    }

    data class Raw(val taskId: Int, val pkg: String, val activity: String?)

    private val prefs = Prefs(context.applicationContext)

    val state: State by lazy { detect() }
    val available: Boolean get() = state == State.READY

    fun list(max: Int = MAX_APPS): List<App> {
        if (!available) return emptyList()
        val raw = runCatching { system.list(max * 3 + 8) }.getOrElse { return emptyList() }
        val pm = context.packageManager
        return dedupe(raw, context.packageName, max).map { task ->
            App(task.pkg, task.taskId, appLabel(pm, task.pkg), appIcon(pm, task.pkg))
        }
    }

    /** 打开：先把任务挪到前台（保留原页面状态），失败再按启动 Intent 拉起。 */
    fun open(app: App): Boolean {
        val moved = runCatching { system.moveToFront(app.taskId) }.getOrDefault(false)
        if (moved) return true
        val intent = context.packageManager.getLaunchIntentForPackage(app.pkg) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun close(app: App): Boolean = runCatching { system.remove(app.taskId) }.getOrDefault(false)

    /** 清空：锁定的应用与自身保留，返回真正移除的条数。 */
    fun clear(): Int {
        if (!available) return 0
        val locked = prefs.recentLocked
        val self = context.packageName
        val raw = runCatching { system.list(MAX_CLEAR) }.getOrDefault(emptyList())
        return raw.count { task ->
            task.pkg.isNotBlank() && task.pkg != self && task.pkg !in locked &&
                runCatching { system.remove(task.taskId) }.getOrDefault(false)
        }
    }

    fun toggleLock(pkg: String): Boolean {
        val locked = prefs.recentLocked.toMutableSet()
        val now = if (!locked.add(pkg)) {
            locked.remove(pkg)
            false
        } else {
            true
        }
        prefs.recentLocked = locked
        return now
    }

    fun isLocked(pkg: String): Boolean = prefs.recentLocked.contains(pkg)

    private fun detect(): State = try {
        system.list(1)
        State.READY
    } catch (e: SecurityException) {
        State.NO_PERMISSION
    } catch (e: Throwable) {
        State.UNSUPPORTED
    }

    private fun appLabel(pm: PackageManager, pkg: String): String = runCatching {
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrDefault(pkg)

    private fun appIcon(pm: PackageManager, pkg: String): Drawable? =
        runCatching { pm.getApplicationIcon(pkg) }.getOrNull()

    private class ActivityManagerSystem(private val context: Context) : System {
        private fun am(): ActivityManager? =
            context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager

        override fun list(max: Int): List<Raw> {
            val manager = am() ?: return emptyList()
            @Suppress("DEPRECATION")
            val tasks = manager.getRecentTasks(max, ActivityManager.RECENT_IGNORE_UNAVAILABLE) ?: return emptyList()
            return tasks.mapNotNull { info ->
                val intent: Intent? = info.baseIntent
                val component: ComponentName? = intent?.component
                val pkg = component?.packageName
                    ?: info.topActivity?.packageName
                    ?: info.origActivity?.packageName
                    ?: return@mapNotNull null
                Raw(info.persistentId, pkg, component?.className)
            }
        }

        override fun moveToFront(taskId: Int): Boolean {
            val manager = am() ?: return false
            manager.moveTaskToFront(taskId, ActivityManager.MOVE_TASK_NO_USER_ACTION)
            return true
        }

        override fun remove(taskId: Int): Boolean {
            // Android 8+ 上 removeTask(int) 位于 IActivityManager（隐藏 API），不在 ActivityManager 实例上
            val svc = runCatching {
                val service = ActivityManager::class.java.getMethod("getService").invoke(null)
                service?.javaClass?.getMethod("removeTask", Int::class.javaPrimitiveType)
                    ?.invoke(service, taskId) as? Boolean
            }.getOrNull()
            if (svc == true) return true
            val manager = am() ?: return false
            return runCatching {
                ActivityManager::class.java.getMethod("removeTask", Int::class.javaPrimitiveType)
                    .invoke(manager, taskId) as? Boolean
            }.getOrNull() ?: false
        }
    }

    companion object {
        /** 页面最多显示几条。 */
        const val MAX_APPS = 12

        /** 清空时扫描的上限。 */
        const val MAX_CLEAR = 60

        /** 过滤自身与空包、按包去重（保留最近一条）、截断到 max。纯函数，供 JVM 单测。 */
        fun dedupe(raw: List<Raw>, selfPkg: String, max: Int): List<Raw> =
            raw.asSequence()
                .filter { it.pkg.isNotBlank() && it.pkg != selfPkg }
                .distinctBy { it.pkg }
                .take(max)
                .toList()
    }
}
