package com.e03.launcher.core

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ColorSpace
import android.hardware.HardwareBuffer
import android.os.Build
import android.graphics.drawable.Drawable
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/**
 * 最近任务（后台管理）：读取系统最近任务、切回前台、单条关闭、锁定与清空。
 *
 * 口径对照 uni-launcher `RecentTasksRepository`（Android 9 平台签名版）：
 * - **保护包**（自身 / android / systemui / 原车桌面 / 原车最近任务 / 当前 HOME）永不关闭；
 * - 关闭走 `IActivityManager.removeTask(int)`，需要 `REMOVE_TASKS` 或 `MANAGE_ACTIVITY_STACKS`；
 * - 卡片缩略图走 `IActivityManager.getTaskSnapshot`，拿不到就退回应用图标；
 * - 无权限时如实返回 0 / 空列表，不伪造「已清理」。
 *
 * 平台签名 + uid 1000（system 变体）时全能力可用；普通调试包读不到其他应用任务时降级。
 */
class RecentTasks(
    private val context: Context,
    private val system: System = ActivityManagerSystem(context),
) {
    data class App(
        val pkg: String,
        val taskId: Int,
        val label: String,
        val icon: Drawable?,
        val thumbnail: Bitmap? = null,
    )

    enum class State { READY, NO_PERMISSION, UNSUPPORTED }

    /** 系统侧接口：生产用 [ActivityManagerSystem]，测试可注入假实现。 */
    interface System {
        fun list(max: Int): List<Raw>
        fun moveToFront(taskId: Int): Boolean
        fun remove(taskId: Int): Boolean
        fun thumbnail(taskId: Int): Bitmap? = null
        fun canRemove(): Boolean = true
    }

    data class Raw(val taskId: Int, val pkg: String, val activity: String?)

    private val prefs = Prefs(context.applicationContext)

    val state: State by lazy { detect() }
    val available: Boolean get() = state == State.READY

    /** 当前应用有没有关闭任务的权限（决定「清空 / 关闭任务」是否真的能生效）。 */
    val canRemove: Boolean get() = runCatching { system.canRemove() }.getOrDefault(false)

    fun list(max: Int = MAX_APPS): List<App> {
        if (!available) return emptyList()
        val raw = runCatching { system.list(max * 3 + 8) }.getOrElse { return emptyList() }
        val pm = context.packageManager
        val skip = protectedPackages()
        return dedupe(raw, context.packageName, max)
            .filterNot { skip.contains(it.pkg) }
            .map { task ->
                App(
                    pkg = task.pkg,
                    taskId = task.taskId,
                    label = appLabel(pm, task.pkg),
                    icon = appIcon(pm, task.pkg),
                    thumbnail = runCatching { system.thumbnail(task.taskId) }.getOrNull(),
                )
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

    /** 一张卡片按包合并多个任务，只移除本次快照中属于该卡片的任务。 */
    fun close(app: App): Boolean {
        if (!canRemove || isLocked(app.pkg) || app.pkg == context.packageName || app.pkg in protectedPackages()) return false
        val ids = runCatching { system.list(MAX_CLEAR) }.getOrNull()
            ?.filter { it.pkg == app.pkg && it.taskId >= 0 }?.map { it.taskId }?.distinct() ?: return false
        if (app.taskId !in ids) return false
        return ids.count { runCatching { system.remove(it) }.getOrDefault(false) } == ids.size
    }

    /** 清空：锁定的应用、保护包与自身保留；返回真正移除的条数（无权限返回 0）。 */
    fun clear(): Int {
        if (!available || !canRemove) return 0
        val locked = prefs.recentLocked
        val self = context.packageName
        val skip = protectedPackages()
        val raw = runCatching { system.list(MAX_CLEAR) }.getOrDefault(emptyList())
        return raw.count { task ->
            task.pkg.isNotBlank() && task.pkg != self &&
                task.pkg !in locked && task.pkg !in skip &&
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

    /** 受保护包：自身、系统壳、原车桌面 / 最近任务 / 泊车、当前 HOME。 */
    private fun protectedPackages(): Set<String> {
        val set = HashSet(BASE_PROTECTED)
        set.add(context.packageName)
        runCatching {
            val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            home.resolveActivity(context.packageManager)?.packageName?.let { set.add(it) }
        }
        return set
    }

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
            val tasks = manager.getRecentTasks(max, ActivityManager.RECENT_IGNORE_UNAVAILABLE)
                ?: return emptyList()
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

        override fun canRemove(): Boolean =
            context.checkSelfPermission(REMOVE_TASKS) == PackageManager.PERMISSION_GRANTED ||
                context.checkSelfPermission(MANAGE_ACTIVITY_STACKS) == PackageManager.PERMISSION_GRANTED

        /** 任务快照缩略图（uni-launcher 同款隐藏 API；拿不到返回 null）。 */
        override fun thumbnail(taskId: Int): Bitmap? {
            return try {
                // Android 10+ getTaskSnapshot 在 IActivityTaskManager；Android 9 在 IActivityManager
                val services = listOfNotNull(
                    runCatching { Class.forName("android.app.ActivityTaskManager").getMethod("getService").invoke(null) }.getOrNull(),
                    runCatching { ActivityManager::class.java.getMethod("getService").invoke(null) }.getOrNull(),
                )
                var snapshot: Any? = null
                for (service in services) {
                    val method3 = service.javaClass.methods.firstOrNull {
                        it.name == "getTaskSnapshot" && it.parameterTypes.size == 3
                    }
                    val method2 = service.javaClass.methods.firstOrNull {
                        it.name == "getTaskSnapshot" && it.parameterTypes.size == 2
                    }
                    snapshot = runCatching {
                        when {
                            method3 != null -> method3.invoke(service, taskId, true, true)
                            method2 != null -> method2.invoke(service, taskId, true)
                            else -> null
                        }
                    }.getOrNull()
                    if (snapshot != null) break
                }
                if (snapshot == null) return null
                bitmapOfSnapshot(snapshot)
            } catch (t: Throwable) {
                // 有的 ROM 没有快照或隐藏 API 被拦：退回应用图标即可，但要能在日志里看到原因
                Logx.d(LogTags.RECENT, "任务缩略图不可用", "taskId" to taskId, "reason" to "${t.javaClass.simpleName}: ${t.message}")
                null
            }
        }

        /**
         * TaskSnapshot → Bitmap。两条真实路径（拿不到就返回 null，不画假截图）：
         * - Android 10+：GraphicBuffer → HardwareBuffer.createFromGraphicBuffer → 公开 API
         *   `Bitmap.wrapHardwareBuffer`；
         * - Android 9-：隐藏 API `Bitmap.createHardwareBitmap(GraphicBuffer)`。
         */
        private fun bitmapOfSnapshot(snapshot: Any): Bitmap? {
            val buffer = snapshot.javaClass.getMethod("getSnapshot").invoke(snapshot) ?: return null
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val hardware = runCatching {
                    if (buffer is HardwareBuffer) buffer
                    else HardwareBuffer::class.java.getMethod("createFromGraphicBuffer", buffer.javaClass)
                        .invoke(null, buffer) as HardwareBuffer
                }.getOrNull()
                if (hardware != null) {
                    runCatching {
                        Bitmap.wrapHardwareBuffer(hardware, ColorSpace.get(ColorSpace.Named.SRGB))
                    }.getOrNull()?.let { return it.copy(Bitmap.Config.ARGB_8888, false) }
                }
            }
            return runCatching {
                val create = Bitmap::class.java.getDeclaredMethod(
                    "createHardwareBitmap",
                    Class.forName("android.graphics.GraphicBuffer"),
                )
                create.isAccessible = true
                (create.invoke(null, buffer) as? Bitmap)?.copy(Bitmap.Config.ARGB_8888, false)
            }.getOrElse {
                Logx.d(
                    LogTags.RECENT,
                    "快照转位图失败",
                    "type" to buffer.javaClass.name,
                    "reason" to "${it.javaClass.simpleName}: ${it.message}",
                )
                null
            }
        }
    }

    companion object {
        /** 页面最多显示几条。 */
        const val MAX_APPS = 12

        /** 清空时扫描的上限。 */
        const val MAX_CLEAR = 60

        private const val MANAGE_ACTIVITY_STACKS = "android.permission.MANAGE_ACTIVITY_STACKS"

        /** `REMOVE_TASKS` 在公开 SDK 里是 @hide，只能按字符串查。 */
        private const val REMOVE_TASKS = "android.permission.REMOVE_TASKS"

        /** 永不关闭的包（原车桌面 / 最近任务 / 泊车 / 系统壳）。 */
        private val BASE_PROTECTED = setOf(
            "android",
            "com.android.systemui",
            "com.android.launcher3",
            "com.android.launcher",
            "com.ecarx.launcher3",
            "com.ecarx.recents",
            "com.ecarx.parking",
        )

        /** 过滤自身与空包、按包去重（保留最近一条）、截断到 max。纯函数，供 JVM 单测。 */
        fun dedupe(raw: List<Raw>, selfPkg: String, max: Int): List<Raw> =
            raw.asSequence()
                .filter { it.pkg.isNotBlank() && it.pkg != selfPkg }
                .distinctBy { it.pkg }
                .take(max)
                .toList()
    }
}
