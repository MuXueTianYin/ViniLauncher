package com.e03.launcher.core

import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/** 自动任务模型（v0.9.0 参考 cardesk ScheduledTasks 精简版：开机后/进桌面后触发，打开应用/开关热点）。 */
data class ScheduledTask(
    val id: String,
    val condition: String = ScheduledTasks.COND_LAUNCH,
    val action: String = ScheduledTasks.ACTION_APP,
    val target: String = "",
    val delaySeconds: Int = ScheduledTasks.DELAY_DEFAULT,
    val enabled: Boolean = true,
) {
    fun toJson(): Map<String, Any?> = linkedMapOf(
        "id" to id,
        "condition" to condition,
        "action" to action,
        "target" to target,
        "delaySeconds" to delaySeconds.coerceIn(0, ScheduledTasks.DELAY_MAX),
        "enabled" to enabled,
    )
}

object ScheduledTasks {
    const val COND_BOOT = "BOOT_COMPLETE"
    const val COND_LAUNCH = "LAUNCH_OPEN"
    const val ACTION_APP = "OPEN_APP"
    const val ACTION_HOTSPOT_ON = "HOTSPOT_ON"
    const val ACTION_HOTSPOT_OFF = "HOTSPOT_OFF"
    const val DELAY_MAX = 30
    const val DELAY_DEFAULT = 5
    const val KEY = "scheduled_tasks_json"

    val CONDITION_LABELS = listOf("开机完成后", "进入桌面后")
    val CONDITION_VALUES = listOf(COND_BOOT, COND_LAUNCH)
    val ACTION_LABELS = listOf("打开应用", "开启热点", "关闭热点")
    val ACTION_VALUES = listOf(ACTION_APP, ACTION_HOTSPOT_ON, ACTION_HOTSPOT_OFF)
    val DELAY_CHOICES = listOf(0, 3, 5, 10, 30)

    fun label(condition: String): String = when (condition) {
        COND_BOOT -> "开机完成后"
        else -> "进入桌面后"
    }

    fun conditionLabel(task: ScheduledTask): String =
        if (task.delaySeconds > 0) "${label(task.condition)} ${task.delaySeconds} 秒" else "${label(task.condition)}立即"

    fun actionLabel(task: ScheduledTask, appLabel: String? = null): String = when (task.action) {
        ACTION_HOTSPOT_ON -> "开启热点"
        ACTION_HOTSPOT_OFF -> "关闭热点"
        else -> if (task.target.isBlank()) "打开应用" else "打开 ${appLabel ?: task.target}"
    }

    fun examples(): List<ScheduledTask> = listOf(
        ScheduledTask(
            id = "preset-launch-amap",
            condition = COND_LAUNCH,
            action = ACTION_APP,
            target = "com.autonavi.amapauto",
            delaySeconds = 5,
            enabled = true,
        ),
        ScheduledTask(
            id = "preset-boot-hotspot",
            condition = COND_BOOT,
            action = ACTION_HOTSPOT_ON,
            target = "",
            delaySeconds = 3,
            enabled = false,
        ),
    )

    fun encode(list: List<ScheduledTask>): String = JsonLite.write(list.map { it.toJson() })

    fun decode(raw: String): List<ScheduledTask> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            JsonLite.parseArray(raw).mapNotNull { m ->
                val id = JsonLite.str(m, "id", "")
                if (id.isBlank()) return@mapNotNull null
                val condition = JsonLite.str(m, "condition", COND_LAUNCH)
                    .takeIf { it in CONDITION_VALUES } ?: COND_LAUNCH
                val action = JsonLite.str(m, "action", ACTION_APP)
                    .takeIf { it in ACTION_VALUES } ?: ACTION_APP
                ScheduledTask(
                    id = id,
                    condition = condition,
                    action = action,
                    target = JsonLite.str(m, "target", ""),
                    delaySeconds = JsonLite.int(m, "delaySeconds", DELAY_DEFAULT).coerceIn(0, DELAY_MAX),
                    enabled = JsonLite.bool(m, "enabled", true),
                )
            }
        }.getOrElse {
            Logx.w(LogTags.TASK, "自动任务 JSON 解析失败", "rawLen" to raw.length)
            emptyList()
        }
    }

    fun load(prefs: Prefs): MutableList<ScheduledTask> = decode(prefs.stringValue(KEY, "")).toMutableList()

    fun save(prefs: Prefs, tasks: List<ScheduledTask>) {
        prefs.setStringValue(KEY, encode(tasks))
        Logx.i(LogTags.TASK, "自动任务已保存", "count" to tasks.size)
    }

    fun newId(now: Long = System.currentTimeMillis()): String = "t$now"
}
