package com.e03.launcher.core

import android.content.Context

/** SharedPreferences `launcher_prefs`：外观、平台、媒体源、启动、系统栏、按键与车控设置。 */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)

    var nightMode: Boolean
        get() = sp.getBoolean(KEY_NIGHT, true)
        set(value) { sp.edit().putBoolean(KEY_NIGHT, value).apply() }

    var platformOverride: Int
        get() = sp.getInt(KEY_OVERRIDE, PlatformRules.OVERRIDE_AUTO).coerceIn(0, 2)
        set(value) { sp.edit().putInt(KEY_OVERRIDE, value.coerceIn(0, 2)).apply() }

    var recentLocked: Set<String>
        get() = sp.getStringSet(KEY_RECENT_LOCKED, emptySet())?.toSet() ?: emptySet()
        set(value) { sp.edit().putStringSet(KEY_RECENT_LOCKED, value.toSet()).apply() }

    var bootAutostart: Boolean
        get() = sp.getBoolean("desktop_boot_autostart", true)
        set(value) { sp.edit().putBoolean("desktop_boot_autostart", value).apply() }

    var startSwitchEnabled: Boolean
        get() = sp.getBoolean("start_switch_enabled", false)
        set(value) { sp.edit().putBoolean("start_switch_enabled", value).apply() }

    var startSwitchMode: Int
        get() = sp.getInt("start_switch_mode", 570491138)
        set(value) { sp.edit().putInt("start_switch_mode", value).apply() }

    var defaultMusicSource: String
        get() = sp.getString("default_music_source_v1", "generic") ?: "generic"
        set(value) { sp.edit().putString("default_music_source_v1", value).apply() }

    var musicSource: String
        get() = sp.getString("design_music_source_v1", "generic") ?: "generic"
        set(value) { sp.edit().putString("design_music_source_v1", value).apply() }

    var autoLaunchMediaApp: Boolean
        get() = sp.getBoolean("auto_launch_media_app", false)
        set(value) { sp.edit().putBoolean("auto_launch_media_app", value).apply() }

    var hideStatus: Boolean
        get() = sp.getBoolean("dockbar_hide_status", false)
        set(value) { sp.edit().putBoolean("dockbar_hide_status", value).apply() }

    var hideDock: Boolean
        get() = sp.getBoolean("dockbar_hide_dock", false)
        set(value) { sp.edit().putBoolean("dockbar_hide_dock", value).apply() }

    var keysEnhanced: Boolean
        get() = sp.getBoolean("custom_keys_enabled", false)
        set(value) { sp.edit().putBoolean("custom_keys_enabled", value).apply() }

    var voiceClickAction: Int
        get() = sp.getInt("voice_click_action", ACTION_NONE)
        set(value) { sp.edit().putInt("voice_click_action", value).apply() }

    var voiceClickMode: Int
        get() = sp.getInt("voice_click_mode", 570491138)
        set(value) { sp.edit().putInt("voice_click_mode", value).apply() }

    var voiceDoubleAction: Int
        get() = sp.getInt("voice_double_action", ACTION_NONE)
        set(value) { sp.edit().putInt("voice_double_action", value).apply() }

    var voiceDoubleMode: Int
        get() = sp.getInt("voice_double_mode", 570491138)
        set(value) { sp.edit().putInt("voice_double_mode", value).apply() }

    var voiceLongAction: Int
        get() = sp.getInt("voice_long_action", ACTION_NONE)
        set(value) { sp.edit().putInt("voice_long_action", value).apply() }

    var voiceLongMode: Int
        get() = sp.getInt("voice_long_mode", 570491138)
        set(value) { sp.edit().putInt("voice_long_mode", value).apply() }

    var homeDoubleRecents: Boolean
        get() = sp.getBoolean("home_double_recents", true)
        set(value) { sp.edit().putBoolean("home_double_recents", value).apply() }

    var sceneLyricEnabled: Boolean
        get() = sp.getBoolean("scene_lyric_enabled", true)
        set(value) { sp.edit().putBoolean("scene_lyric_enabled", value).apply() }

    var sceneLyricScalePct: Int
        get() = sp.getInt("scene_lyric_scale_pct", 100).coerceIn(70, 140)
        set(value) { sp.edit().putInt("scene_lyric_scale_pct", value.coerceIn(70, 140)).apply() }

    var onlineLyricEnabled: Boolean
        get() = sp.getBoolean("online_lyric_enabled", true)
        set(value) { sp.edit().putBoolean("online_lyric_enabled", value).apply() }

    var sessionBridgeEnabled: Boolean
        get() = sp.getBoolean("session_bridge_enabled", false)
        set(value) { sp.edit().putBoolean("session_bridge_enabled", value).apply() }

    var camera360Enabled: Boolean
        get() = sp.getBoolean("camera360_enabled_v2", false)
        set(value) { sp.edit().putBoolean("camera360_enabled_v2", value).apply() }

    var camera360DelayMs: Int
        get() = sp.getInt("camera360_view_delay_ms", 300).let { if (it in CAMERA360_DELAYS) it else 300 }
        set(value) { sp.edit().putInt("camera360_view_delay_ms", if (value in CAMERA360_DELAYS) value else 300).apply() }

    var camera360KeyView: Int
        get() = sp.getInt("camera360_key_view_v2", -1).coerceIn(-1, 9)
        set(value) { sp.edit().putInt("camera360_key_view_v2", value.coerceIn(-1, 9)).apply() }

    var camera360ReverseView: Int
        get() = sp.getInt("camera360_reverse_view_v2", -1).coerceIn(-1, 9)
        set(value) { sp.edit().putInt("camera360_reverse_view_v2", value.coerceIn(-1, 9)).apply() }

    var camera360RdView: Int
        get() = sp.getInt("camera360_rd_view_v2", -1).coerceIn(-1, 9)
        set(value) { sp.edit().putInt("camera360_rd_view_v2", value.coerceIn(-1, 9)).apply() }

    var camera360DView: Int
        get() = sp.getInt("camera360_d_view_v2", -1).coerceIn(-1, 9)
        set(value) { sp.edit().putInt("camera360_d_view_v2", value.coerceIn(-1, 9)).apply() }

    var camera360NpClose: Boolean
        get() = sp.getBoolean("camera360_np_close_v2", false)
        set(value) { sp.edit().putBoolean("camera360_np_close_v2", value).apply() }

    var camera360RadarOpen: Boolean
        get() = sp.getBoolean("camera360_radar_open", true)
        set(value) { sp.edit().putBoolean("camera360_radar_open", value).apply() }

    var camera360SimGear: String
        get() = sp.getString("camera360_sim_gear", "P") ?: "P"
        set(value) { sp.edit().putString("camera360_sim_gear", value).apply() }

    var camera360SimRadar: Boolean
        get() = sp.getBoolean("camera360_sim_radar", false)
        set(value) { sp.edit().putBoolean("camera360_sim_radar", value).apply() }

    var lastKeyDiag: String
        get() = sp.getString("key_diag_last", "") ?: ""
        set(value) { sp.edit().putString("key_diag_last", value).apply() }

    var lastHomeDiag: String
        get() = sp.getString("home_diag_last", "") ?: ""
        set(value) { sp.edit().putString("home_diag_last", value).apply() }

    var oemRecentsSuppressed: Boolean
        get() = sp.getBoolean("oem_recents_suppressed", false)
        set(value) { sp.edit().putBoolean("oem_recents_suppressed", value).apply() }

    companion object {
        const val KEY_NIGHT = "night_mode"
        const val KEY_OVERRIDE = "platform_override"
        const val KEY_RECENT_LOCKED = "recent_locked"
        const val ACTION_DRIVE_MODE = 0
        const val ACTION_360_TOGGLE = 1
        const val ACTION_VOICE_ASSIST = 2
        const val ACTION_NONE = 3
        val KEY_ACTION_LABELS = arrayOf("无", "切换驾驶模式", "360环影(开关)", "唤起语音助手")
        val KEY_ACTION_VALUES = intArrayOf(ACTION_NONE, ACTION_DRIVE_MODE, ACTION_360_TOGGLE, ACTION_VOICE_ASSIST)
        val CAMERA360_DELAYS = intArrayOf(100, 300, 800)
        val CAMERA360_VIEW_LABELS = arrayOf("无", "关闭", "前视", "广角前视", "前视+顶部", "顶视", "后视", "广角后视", "后视放大", "后视+顶部", "两侧")
        val CAMERA360_VIEW_IDS = intArrayOf(-1, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
        val DRIVE_MODES = intArrayOf(570491137, 570491138, 570491139)
        val DRIVE_MODE_LABELS = arrayOf("经济", "舒适", "运动")
    }
}
