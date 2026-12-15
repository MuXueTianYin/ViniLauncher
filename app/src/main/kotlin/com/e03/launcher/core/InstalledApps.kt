package com.e03.launcher.core

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable

data class InstalledApp(
    val pkg: String,
    val label: String,
    val activity: String,
    val icon: Drawable?,
)

/** 真实已安装应用：查询 / 排序 / 启动，全部使用 PackageManager 公开 API。 */
object InstalledApps {
    fun query(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .asSequence()
            .filter { it.activityInfo.packageName != context.packageName }
            .distinctBy { it.activityInfo.packageName }
            .map { info ->
                val label = info.loadLabel(pm).toString().ifEmpty { info.activityInfo.packageName }
                InstalledApp(
                    pkg = info.activityInfo.packageName,
                    label = label,
                    activity = info.activityInfo.name,
                    icon = runCatching { info.loadIcon(pm) }.getOrNull(),
                )
            }
            .sortedBy { it.label }
            .toList()
    }

    fun launch(context: Context, app: InstalledApp): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(ComponentName(app.pkg, app.activity))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        context.startActivity(intent)
        true
    }.getOrDefault(false)
}
