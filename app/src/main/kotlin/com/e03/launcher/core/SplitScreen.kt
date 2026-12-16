package com.e03.launcher.core

import android.content.Context

/**
 * 第二页分屏应用解析（参考嘟嘟桌面「画中画默认应用 / 选择画中画应用」）：
 * - 偏好空串 = 自动：优先高德车机版（真车诊断包 → 正式包 → 其它 com.autonavi.*）；
 * - 偏好 [OFF] = 关闭分屏；
 * - 其它值 = 用户明确选择的已安装应用包名。
 */
object SplitScreen {
    const val AUTO = ""
    const val OFF = "__none__"
    val AMAP_PACKAGES = listOf("com.autonavi.amapautp.yh", "com.autonavi.amapauto")
    const val AMAP_MAIN_ACTIVITY = "com.autonavi.amapauto.MainMapActivity"

    fun isOff(pref: String): Boolean = pref == OFF

    fun isAuto(pref: String): Boolean = pref == AUTO

    fun isAmap(pkg: String): Boolean = AMAP_PACKAGES.any { it == pkg }

    /** 解析实际要内嵌的包名；未安装/关闭返回 null。 */
    fun resolvePackage(context: Context, pref: String): String? {
        if (isOff(pref)) return null
        val pm = context.packageManager
        if (pref.isNotBlank()) {
            val installed = runCatching { pm.getPackageInfo(pref, 0) }.isSuccess
            return if (installed) pref else null
        }
        for (pkg in AMAP_PACKAGES) {
            if (runCatching { pm.getApplicationInfo(pkg, 0) }.isSuccess) return pkg
        }
        return runCatching {
            pm.getInstalledApplications(0).map { it.packageName }
                .firstOrNull { it.startsWith("com.autonavi.") && pm.getLaunchIntentForPackage(it) != null }
        }.getOrNull()
    }

    fun label(context: Context, pkg: String?): String {
        if (pkg.isNullOrBlank()) return ""
        return runCatching {
            val pm = context.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: pkg
    }
}
