package com.e03.launcher.core

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import com.e03.launcher.MainActivity
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/**
 * 默认桌面强制守卫（口径对照 uni-launcher `DefaultHomeGuard`）：
 * 1) 隐藏 API `IPackageManager.setHomeActivity`（平台签名 / uid 1000 时可用）；
 * 2) `PackageManager.replacePreferredActivity` 兜底；
 * 3) 都失败时（普通 debug 包）走系统默认桌面设置页，不假装已切换。
 */
object HomeGuard {
    private const val PREFERRED_ACTION = "android.intent.action.MAIN"
    private const val PREFERRED_CATEGORY = "android.intent.category.HOME"

    fun component(context: Context): ComponentName =
        ComponentName(context.applicationContext, MainActivity::class.java)

    fun isDefault(context: Context): Boolean = Platforms.isDefaultLauncher(context)

    /** 静默强制设为默认桌面；返回最终是否生效。 */
    fun enforce(context: Context): Boolean {
        val app = context.applicationContext
        if (isDefault(app)) return true
        val target = component(app)
        val userId = runCatching {
            Class.forName("android.os.UserHandle").getMethod("myUserId").invoke(null) as Int
        }.getOrDefault(0)

        // 1) ActivityThread 持有的 IPackageManager
        val viaThread = runCatching {
            val ipm = Class.forName("android.app.ActivityThread").getMethod("getPackageManager").invoke(null)
            invokeSetHome(ipm, target, userId)
        }.getOrDefault(false)

        // 2) ServiceManager 取 package 服务
        val viaService = if (viaThread) false else runCatching {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java).invoke(null, "package") as? IBinder
                ?: return@runCatching false
            val ipm = Class.forName("android.content.pm.IPackageManager\$Stub")
                .getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            invokeSetHome(ipm, target, userId)
        }.getOrDefault(false)

        // 3) 已生效就不再动 PackageManager
        if (!isDefault(app)) replacePreferred(app, target)

        val ok = isDefault(app)
        Logx.i(
            LogTags.SYS,
            if (ok) "已强制设为默认桌面" else "强制默认桌面失败（需 system 包或手动授权）",
            "target" to target.flattenToShortString(),
            "viaThread" to viaThread,
            "viaService" to viaService,
            "ok" to ok,
        )
        return ok
    }

    /** 用户可见的申请入口：先静默尝试，失败再打开系统默认桌面设置 / 角色申请；返回是否已生效或已打开申请页。 */
    fun request(context: Context): Boolean {
        if (enforce(context)) return true
        val app = context.applicationContext
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val rm = app.getSystemService(Context.ROLE_SERVICE) as? RoleManager
            val intent = runCatching { rm?.createRequestRoleIntent(RoleManager.ROLE_HOME) }.getOrNull()
            if (intent != null && runCatching {
                    app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }.isSuccess
            ) return true
        }
        val intents = listOf(
            Intent(Settings.ACTION_HOME_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS),
        )
        for (intent in intents) {
            if (runCatching { app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
        }
        return false
    }

    private fun invokeSetHome(ipm: Any?, target: ComponentName, userId: Int): Boolean = runCatching {
        val method = ipm?.javaClass?.methods?.firstOrNull {
            it.name == "setHomeActivity" && it.parameterTypes.size == 2
        } ?: return@runCatching false
        method.isAccessible = true
        method.invoke(ipm, target, userId)
        true
    }.getOrDefault(false)

    private fun replacePreferred(context: Context, target: ComponentName) {
        runCatching {
            val pm = context.packageManager
            val home = Intent(PREFERRED_ACTION).addCategory(PREFERRED_CATEGORY)
            val candidates = pm.queryIntentActivities(home, PackageManager.MATCH_DEFAULT_ONLY)
                .ifEmpty { pm.queryIntentActivities(home, 0) }
            val components = ArrayList<ComponentName>()
            var bestMatch = 0
            for (candidate in candidates) {
                val info = candidate.activityInfo ?: continue
                components.add(ComponentName(info.packageName, info.name))
                if (candidate.match > bestMatch) bestMatch = candidate.match
            }
            if (!components.contains(target)) components.add(target)
            if (bestMatch <= 0) bestMatch = IntentFilter.MATCH_CATEGORY_EMPTY
            val filter = IntentFilter(PREFERRED_ACTION).apply {
                addCategory(PREFERRED_CATEGORY)
                addCategory(Intent.CATEGORY_DEFAULT)
            }
            val method = pm.javaClass.methods.firstOrNull {
                it.name == "replacePreferredActivity" && it.parameterTypes.size == 4
            } ?: return@runCatching
            method.isAccessible = true
            method.invoke(pm, filter, bestMatch, components.toTypedArray(), target)
        }.onFailure {
            Logx.d(LogTags.SYS, "replacePreferredActivity 失败", "reason" to "${it.javaClass.simpleName}: ${it.message}")
        }
    }
}
