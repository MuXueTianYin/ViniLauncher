package com.e03.launcher.core.log

/**
 * 日志 tag 规范。
 *
 * 全部 tag 统一带 `E03/` 前缀，方便在真车上用一条命令筛出本 App 的日志：
 *
 * `bash
 * adb logcat | grep E03/
 * `
 *
 * 分域规则（一位主责方一个 tag，方便按功能收集）：
 *
 * | tag | 负责的功能域 |
 * |---|---|
 * | `E03/App` | 启动 / 生命周期 / 全局 |
 * | `E03/Vehicle` | 车控通道（AdaptAPI / AOSP / 模拟）连接与读写 |
 * | `E03/Hvac` | 空调：写入、回读、失败回滚 |
 * | `E03/Cam360` | 360 环影 |
 * | `E03/Window` | 车窗 |
 * | `E03/Signal` | 车辆信号：胎压 / 续航 / 车门 / 油量 / 驾驶模式 |
 * | `E03/Media` | 媒体会话、切歌、歌词、封面、来源 |
 * | `E03/Ambient` | 氛围灯：频谱解析、颜色映射、灯珠下发 |
 * | `E03/MusicUI` | 音乐页交互 |
 * | `E03/NavUI` | 导航页 / 画中画 |
 * | `E03/Scene` | 场景页卡片交互 |
 * | `E03/Dock` | 底部 Dock |
 * | `E03/Drawer` | 应用抽屉 |
 * | `E03/Setting` | 设置页变更 |
 * | `E03/Task` | 计划任务 |
 * | `E03/Lan` | 局域网传输 |
 * | `E03/ApkStore` | 云端应用库（R2 上的 APK 列表 / 下载 / 安装） |
 * | `E03/Weather` | 天气 |
 * | `E03/Keys` | 按键增强 / 按键拦截 |
 * | `E03/Sys` | 系统能力：policy_control / overscan / 状态栏 / 导航栏 |
 * | `E03/Theme` | 日夜模式 / 主题 |
 * | `E03/Float` | 浮窗 |
 * | `E03/Cluster` | 仪表歌词投射：选屏、加窗、喂数、失败退避 |
 * | `E03/Log` | 日志系统自身（导出、滚动、失败） |
 */
object LogTags {

    const val APP = "E03/App"
    const val VEHICLE = "E03/Vehicle"
    const val HVAC = "E03/Hvac"
    const val CAM360 = "E03/Cam360"
    const val WINDOW = "E03/Window"
    const val SIGNAL = "E03/Signal"
    const val MEDIA = "E03/Media"
    const val AMBIENT = "E03/Ambient"
    const val MUSIC_UI = "E03/MusicUI"
    const val NAV_UI = "E03/NavUI"
    const val SCENE = "E03/Scene"
    const val DOCK = "E03/Dock"
    const val DRAWER = "E03/Drawer"
    const val RECENT = "E03/Recent"
    const val SETTING = "E03/Setting"
    const val TASK = "E03/Task"
    const val LAN = "E03/Lan"
    const val APK_STORE = "E03/ApkStore"
    const val UPDATE = "E03/Update"
    const val WEATHER = "E03/Weather"
    const val KEYS = "E03/Keys"
    const val SYS = "E03/Sys"
    const val THEME = "E03/Theme"
    const val FLOAT = "E03/Float"
    const val CLUSTER = "E03/Cluster"
    const val CAR3D = "E03/Car3d"
    const val ALT = "E03/Alt"
    const val HOME = "E03/Home"
    const val LOG = "E03/Log"

    /** 全部 tag（导出诊断包时列出，方便排查「哪个域没日志」）。 */
    val ALL: List<String> = listOf(
        APP, VEHICLE, HVAC, CAM360, WINDOW, SIGNAL, MEDIA, AMBIENT, MUSIC_UI, NAV_UI,
        SCENE, DOCK, DRAWER, SETTING, TASK, LAN, APK_STORE, UPDATE, WEATHER, KEYS, SYS, THEME, FLOAT,
        CLUSTER, CAR3D, ALT, HOME, LOG,
    )
}
