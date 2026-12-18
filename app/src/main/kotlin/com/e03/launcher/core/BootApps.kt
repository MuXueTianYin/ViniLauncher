package com.e03.launcher.core

import android.app.ActivityManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.media.MediaSources

/**
 * 开机启动应用列表（参考 E03Tools BootLaunch 与车速事件 START_APP）：
 * - 桌面就绪 / 开机广播两条触发路径，按配置延时后按顺序依次拉起；
 * - 已在前台跳过；默认音乐源播放器交给音乐自启动状态机，避免重复拉起；
 * - 每次开机只执行一次（用开机墙钟时刻判定跨开机），失败重试最多 3 次。
 */
object BootApps {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var scheduled = false
    @Volatile private var running = false

    fun schedule(context: Context, trigger: String) {
        val ctx = context.applicationContext
        val prefs = Prefs(ctx)
        if (!prefs.bootAppsEnabled) return
        val list = prefs.bootAppsList
        if (list.isEmpty()) return
        if (scheduled || running) return
        val bootAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val last = prefs.bootAppsLastBootAt
        if (last > 0L && kotlin.math.abs(bootAt - last) < 120_000L) {
            Logx.d(LogTags.APP, "开机自启应用跳过", "reason" to "本次开机已执行", "trigger" to trigger)
            return
        }
        scheduled = true
        val delaySec = prefs.bootAppsDelaySec.coerceIn(1, 120)
        Logx.i(LogTags.APP, "开机自启应用排程", "count" to list.size, "delaySec" to delaySec, "trigger" to trigger)
        main.postDelayed({
            if (!prefs.bootAppsEnabled) {
                scheduled = false
                return@postDelayed
            }
            prefs.bootAppsLastBootAt = bootAt
            launchAll(ctx, prefs.bootAppsList)
        }, delaySec * 1000L)
    }

    private fun launchAll(ctx: Context, packages: List<String>) {
        scheduled = false
        running = true
        val queue = ArrayDeque<Pair<String, Int>>()
        packages.forEach { queue.add(it to 0) }
        val launched = ArrayList<String>()
        val skipped = ArrayList<String>()
        val failed = ArrayList<String>()
        fun step() {
            if (queue.isEmpty()) {
                running = false
                Logx.i(
                    LogTags.APP,
                    "开机自启应用完成",
                    "launched" to launched.joinToString(","),
                    "skipped" to skipped.joinToString(","),
                    "failed" to failed.joinToString(","),
                )
                return
            }
            val (pkg, attempt) = queue.removeFirst()
            val prefs = Prefs(ctx)
            if (pkg == ctx.packageName) {
                skipped.add(pkg)
                step()
                return
            }
            val defaultMedia = if (prefs.autoLaunchMediaApp) {
                MediaSources.installedPackage(ctx, MediaSources.byId(prefs.defaultMusicSource))
            } else null
            if (pkg == defaultMedia) {
                skipped.add(pkg)
                Logx.i(LogTags.APP, "开机自启应用跳过", "pkg" to pkg, "reason" to "由音乐自启动接管")
                main.postDelayed({ step() }, 300L)
                return
            }
            if (isForeground(ctx, pkg)) {
                skipped.add(pkg)
                Logx.i(LogTags.APP, "开机自启应用跳过", "pkg" to pkg, "reason" to "已在前台")
                main.postDelayed({ step() }, 300L)
                return
            }
            val ok = AppManager.launch(ctx, pkg)
            if (ok) {
                launched.add(pkg)
                Logx.i(LogTags.APP, "开机自启应用拉起", "pkg" to pkg, "attempt" to (attempt + 1), "ok" to true)
                main.postDelayed({ step() }, 2000L)
            } else if (attempt < 2) {
                Logx.w(LogTags.APP, "开机自启应用拉起失败，重试", "pkg" to pkg, "attempt" to (attempt + 1))
                queue.addFirst(pkg to (attempt + 1))
                main.postDelayed({ step() }, 1500L)
            } else {
                failed.add(pkg)
                Logx.w(LogTags.APP, "开机自启应用失败", "pkg" to pkg, "attempt" to (attempt + 1))
                main.postDelayed({ step() }, 500L)
            }
        }
        step()
    }

    private fun isForeground(ctx: Context, pkg: String): Boolean = runCatching {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return@runCatching false
        @Suppress("DEPRECATION")
        val top = am.getRunningTasks(1).firstOrNull()?.topActivity?.packageName
        top == pkg
    }.getOrDefault(false)
}
