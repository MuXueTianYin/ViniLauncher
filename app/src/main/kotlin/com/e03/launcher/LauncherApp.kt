package com.e03.launcher

import android.app.Application
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/** 进程入口：初始化文件日志（Logcat + 私有目录落盘，供「诊断日志」页导出/分享）。 */
class LauncherApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Logx.init(this)
        Logx.i(LogTags.APP, "应用启动", "pkg" to packageName)
    }
}
