package com.e03.launcher

import android.app.ActivityManager
import android.app.Application
import android.content.Intent
import android.os.Handler
import android.os.Looper
import com.e03.launcher.core.HomeGuard
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/** 进程入口：初始化文件日志（Logcat + 私有目录落盘，供「诊断日志」页导出/分享）。 */
class LauncherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Logx.init(this)
        Logx.i(LogTags.APP, "应用启动", "pkg" to packageName)
        restoreAfterUpdateIfNeeded()
    }

    /** ECARX 会拦截 MY_PACKAGE_REPLACED 的后台拉起，改由系统重新拉起进程后按 lastUpdateTime 恢复桌面。 */
    @Suppress("DEPRECATION")
    private fun restoreAfterUpdateIfNeeded() {
        val prefs = Prefs(this)
        val updated = runCatching {
            packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        }.getOrDefault(0L)
        if (updated <= 0L) return
        val last = prefs.longValue(KEY_UPDATE_SEEN, 0L)
        if (last == 0L) {
            prefs.setLongValue(KEY_UPDATE_SEEN, updated)
            return
        }
        if (updated <= last) return
        val wasHome = prefs.flag("last_default_home")
        val resolved = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            .resolveActivity(packageManager)?.packageName
        if (!wasHome && resolved != packageName) {
            prefs.setLongValue(KEY_UPDATE_SEEN, updated)
            return
        }
        Handler(Looper.getMainLooper()).postDelayed({
            prefs.setLongValue(KEY_UPDATE_SEEN, updated)
            val am = getSystemService(ActivityManager::class.java)
            val top = runCatching { am.getRunningTasks(1).firstOrNull()?.topActivity }.getOrNull()
            if (top?.packageName == packageName) return@postDelayed
            if (resolved == "android") runCatching { HomeGuard.enforce(this) }
            prefs.setFlag("skip_media_autostart_once", true)
            val ok = runCatching { startActivity(MainActivity.homeIntent(this)) }.isSuccess
            if (!ok) prefs.setFlag("skip_media_autostart_once", false)
            Logx.i(
                LogTags.APP,
                "更新后恢复桌面",
                "wasHome" to wasHome,
                "defaultHome" to (resolved == packageName),
                "top" to top?.packageName,
                "ok" to ok,
            )
        }, UPDATE_RESTORE_DELAY_MS)
    }

    companion object {
        private const val KEY_UPDATE_SEEN = "last_update_seen"
        private const val UPDATE_RESTORE_DELAY_MS = 1500L
    }
}
