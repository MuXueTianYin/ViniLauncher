package com.e03.launcher.core

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.e03.launcher.MainActivity
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.util.LinkedHashMap

/** 自动任务调度（v0.9.0 精简版）：BOOT 走 AlarmManager + [TaskAlarmReceiver]，LAUNCH 走进程内延迟。 */
object TaskScheduler {
    const val EXTRA_TASK_ID = "scheduled_task_id"
    const val ACTION_RUN_TASK = "com.e03.launcher.action.RUN_TASK"
    const val ACTION_OPEN_SPLIT = "com.e03.launcher.action.OPEN_SPLIT"

    private val mainHandler = Handler(Looper.getMainLooper())
    private val pendingLaunch = LinkedHashMap<String, Runnable>()
    private var launchScheduledInProcess = false

    fun scheduleBootTasks(context: Context, prefs: Prefs) {
        val app = context.applicationContext
        val selected = ScheduledTasks.load(prefs).filter { it.enabled && it.condition == ScheduledTasks.COND_BOOT }
        selected.forEach { scheduleBoot(app, it) }
        Logx.i(LogTags.TASK, "注册开机自动任务", "count" to selected.size)
    }

    fun scheduleLaunchTasks(context: Context, prefs: Prefs) {
        if (launchScheduledInProcess) return
        launchScheduledInProcess = true
        val app = context.applicationContext
        val selected = ScheduledTasks.load(prefs).filter { it.enabled && it.condition == ScheduledTasks.COND_LAUNCH }
        selected.forEach { scheduleLaunch(app, it) }
        Logx.i(LogTags.TASK, "注册进桌面自动任务", "count" to selected.size)
    }

    fun schedule(context: Context, task: ScheduledTask) {
        val app = context.applicationContext
        cancel(app, task.id)
        if (!task.enabled) return
        when (task.condition) {
            ScheduledTasks.COND_BOOT -> scheduleBoot(app, task)
            ScheduledTasks.COND_LAUNCH -> scheduleLaunch(app, task)
        }
    }

    fun cancel(context: Context, taskId: String) {
        val app = context.applicationContext
        synchronized(pendingLaunch) { pendingLaunch.remove(taskId) }
        runCatching {
            val am = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            am?.cancel(pendingIntent(app, taskId))
        }
    }

    fun executeTask(context: Context, task: ScheduledTask) {
        val app = context.applicationContext
        Logx.i(LogTags.TASK, "执行自动任务", "id" to task.id, "action" to task.action, "target" to task.target)
        when (task.action) {
            ScheduledTasks.ACTION_APP -> {
                if (task.target.isBlank()) return
                if (SplitScreen.onDemand(task.target) && task.target == SplitScreen.resolvePackage(app, Prefs(app).splitAppPkg)) {
                    val split = Intent(app, MainActivity::class.java).setAction(ACTION_OPEN_SPLIT)
                    runCatching { app.startActivity(split.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    return
                }
                val intent = runCatching { app.packageManager.getLaunchIntentForPackage(task.target) }.getOrNull() ?: run {
                    Logx.w(LogTags.TASK, "自动任务目标应用未安装", "target" to task.target)
                    return
                }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { app.startActivity(intent) }
            }
            ScheduledTasks.ACTION_HOTSPOT_ON -> HotspotController.setEnabledAsync(app, true, "自动任务") {}
            ScheduledTasks.ACTION_HOTSPOT_OFF -> HotspotController.setEnabledAsync(app, false, "自动任务") {}
        }
    }

    private fun scheduleBoot(context: Context, task: ScheduledTask) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val trigger = SystemClock.elapsedRealtime() + task.delaySeconds.coerceAtLeast(0) * 1000L
        val pi = pendingIntent(context, task.id)
        runCatching { am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, trigger, pi) }
            .onFailure { Logx.w(LogTags.TASK, "注册开机任务闹钟失败", "id" to task.id) }
    }

    private fun pendingIntent(context: Context, taskId: String): PendingIntent {
        val intent = Intent(context, TaskAlarmReceiver::class.java)
            .setAction(ACTION_RUN_TASK)
            .putExtra(EXTRA_TASK_ID, taskId)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return PendingIntent.getBroadcast(context, taskId.hashCode(), intent, flags)
    }

    private fun scheduleLaunch(context: Context, task: ScheduledTask) {
        if (task.target.isNotBlank() && task.target == context.packageName) return
        cancel(context, task.id)
        val delayMs = task.delaySeconds.coerceAtLeast(0) * 1000L
        if (delayMs <= 0L) {
            executeTask(context, task)
            return
        }
        val app = context.applicationContext
        val runnable = Runnable {
            synchronized(pendingLaunch) { pendingLaunch.remove(task.id) }
            val current = ScheduledTasks.load(Prefs(app)).firstOrNull { it.id == task.id } ?: return@Runnable
            if (!current.enabled || current.condition != ScheduledTasks.COND_LAUNCH) return@Runnable
            executeTask(app, current)
        }
        synchronized(pendingLaunch) { pendingLaunch[task.id] = runnable }
        mainHandler.postDelayed(runnable, delayMs)
    }
}
