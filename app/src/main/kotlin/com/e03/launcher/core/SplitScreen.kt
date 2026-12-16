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

    // 自动解析也可能选到其它高德渠道包，均按需启动，避免离屏预热抢占唯一任务。
    fun onDemand(pkg: String): Boolean = pkg.startsWith("com.autonavi.")

    fun openInSplit(pkg: String, target: String?, running: Boolean): Boolean =
        pkg == target && (onDemand(pkg) || running)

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

/**
 * 分屏任务隔离决策（纯逻辑，可 JVM 单测）。
 *
 * 背景：高德车机版 MainMapActivity 是 singleTask，Android 跨屏启动会直接搬走已有任务
 * （v0.12 在返回桌面时自动 moveTaskToDisplay 把主屏任务搬回虚拟屏 → 跨屏配置重建/焦点错乱冻结）。
 * 任务隔离规则：
 * - 虚拟屏已有承载任务 → 复用；
 * - 其它屏有任务 + 应用支持多实例 → 用 MULTIPLE_TASK 在虚拟屏开独立实例；
 * - 其它屏有任务 + singleTask/singleInstance → 绝不自动迁移：前台显示占位提示；
 *   只有用户显式点「重启到分屏」才可回收唯一且确认在主屏的任务；
 * - 开机后台预热命中其它屏任务 → 静默放弃，不影响后续手动打开。
 */
object SplitLaunchPolicy {
    enum class Action { REUSE_OWN, START_NEW, OCCUPIED, RECLAIM_AND_START, ABORT_PREWARM }

    /** 按容器方向判断虚拟屏方向是否就绪（rotation 必须为 0）；左卡横屏、右侧竖卡均适用。 */
    fun orientationReady(width: Int, height: Int, rotation: Int, wantLandscape: Boolean): Boolean {
        if (width <= 0 || height <= 0 || rotation != 0) return false
        return if (wantLandscape) width > height else height > width
    }

    fun landscapeReady(width: Int, height: Int, rotation: Int) =
        orientationReady(width, height, rotation, wantLandscape = true)

    fun canReclaim(taskId: Int, displayId: Int) = taskId > 0 && displayId == 0

    // Android 12 起 InputDispatcher 可将触摸交给未聚焦窗口，保持主屏焦点。
    private const val FLAG_NO_FOCUS_CHANGE = 0x40
    fun touchFlags(sdk: Int, flags: Int) = if (sdk >= 31) flags or FLAG_NO_FOCUS_CHANGE else flags

    fun decide(
        hasOwnTask: Boolean,
        otherTaskCount: Int,
        singleTaskApp: Boolean,
        explicitReclaim: Boolean,
        offscreenPrewarm: Boolean,
    ): Action = when {
        hasOwnTask -> Action.REUSE_OWN
        otherTaskCount == 0 -> Action.START_NEW
        !singleTaskApp -> Action.START_NEW
        explicitReclaim -> if (offscreenPrewarm) Action.ABORT_PREWARM else Action.RECLAIM_AND_START
        offscreenPrewarm -> Action.ABORT_PREWARM
        else -> Action.OCCUPIED
    }
}
