package com.e03.launcher.core

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** 自动任务闹钟接收器：只执行 BOOT 条件且仍启用的任务。 */
class TaskAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TaskScheduler.ACTION_RUN_TASK) return
        val id = intent.getStringExtra(TaskScheduler.EXTRA_TASK_ID) ?: return
        val app = context.applicationContext
        val task = ScheduledTasks.load(Prefs(app)).firstOrNull { it.id == id } ?: return
        if (!task.enabled || task.condition != ScheduledTasks.COND_BOOT) return
        TaskScheduler.executeTask(app, task)
    }
}
