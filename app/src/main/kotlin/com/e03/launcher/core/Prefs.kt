package com.e03.launcher.core

import android.content.Context

/** SharedPreferences `launcher_prefs`：外观、平台、媒体源、启动、系统栏、按键与车控设置。 */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)

    /** 油箱容量默认 50 L（v0.26.0）；用户保存过则用保存值。 */
    val tankLiters get() = sp.getString("tank_liters", DEFAULT_TANK_LITERS).orEmpty().ifBlank { DEFAULT_TANK_LITERS }
    fun effectiveTank(live: String?) = if (hasSavedTank) tankLiters else live ?: tankLiters
    val hasSavedTank get() = sp.contains("tank_liters")
    val fuelPrice get() = sp.getString("fuel_price", "").orEmpty()

    fun saveFuel(tank: String?, price: String) {
        sp.edit().apply {
            if (tank != null) putString("tank_liters", tank)
            putString("fuel_price", price)
        }.apply()
    }

    /** 主题模式：日间 / 夜间 / 自动（06:00–18:00 日间），持久化。 */
    var themeMode: String
        get() {
            val stored = sp.getString(KEY_THEME_MODE, null)
            if (stored != null) return Themes.normalizeMode(stored)
            return if (sp.getBoolean(KEY_NIGHT, false)) Themes.MODE_NIGHT else Themes.MODE_DAY
        }
        set(value) {
            val mode = Themes.normalizeMode(value)
            sp.edit().putString(KEY_THEME_MODE, mode).putBoolean(KEY_NIGHT, mode == Themes.MODE_NIGHT).apply()
        }

    /** 自动模式下的日夜同步方式：time / amap / light / headlight（v0.26.10）。 */
    var themeAutoSource: String
        get() = DayNightSync.normalize(sp.getString(KEY_THEME_AUTO_SOURCE, DayNightSync.SOURCE_TIME))
        set(value) { sp.edit().putString(KEY_THEME_AUTO_SOURCE, DayNightSync.normalize(value)).apply() }

    /** 当前实际生效的日/夜（自动模式按同步方式实时计算，信号缺失回退时间）。 */
    var nightMode: Boolean
        get() {
            val mode = themeMode
            if (mode != Themes.MODE_AUTO) return Themes.resolveNight(mode, 0, false)
            return DayNightSync.resolve(
                source = themeAutoSource,
                minuteOfDay = Themes.minuteNow(),
                amapNight = com.e03.launcher.core.live.AmapNavBridge.night,
                lightDark = com.e03.launcher.core.live.LightSensorBridge.dark,
                headlightNight = com.e03.launcher.core.live.VehicleBridge.carNight,
            ).night
        }
        set(value) { themeMode = if (value) Themes.MODE_NIGHT else Themes.MODE_DAY }

    /** 未设置时使用云蓝，旧值 0 保持日夜青碧。 */
    var accentColor: Int
        get() = sp.getInt("theme_accent_color", Themes.DEFAULT_ACCENT)
        set(value) { sp.edit().putInt("theme_accent_color", value).apply() }

    /** 底部 Dock 常驻悬浮于其他应用（并隐藏原车底部导航栏顶替）。 */
    var persistentDock: Boolean
        get() = sp.getBoolean("dock_persistent_overlay", true)
        set(value) { sp.edit().putBoolean("dock_persistent_overlay", value).apply() }

    /** 底部状态栏（Dock）收起为右下角小胶囊把手；桌面内与常驻悬浮窗共享并持久化。 */
    var dockCollapsed: Boolean
        get() = sp.getBoolean("dock_collapsed", false)
        set(value) { sp.edit().putBoolean("dock_collapsed", value).apply() }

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
        get() = sp.getBoolean("auto_launch_media_app", true)
        set(value) { sp.edit().putBoolean("auto_launch_media_app", value).apply() }

    var hideStatus: Boolean
        get() = sp.getBoolean("dockbar_hide_status", true)
        set(value) { sp.edit().putBoolean("dockbar_hide_status", value).apply() }

    /** 启动时自动把本桌面强制设为默认 HOME。 */
    var forceHome: Boolean
        get() = sp.getBoolean("force_default_home", true)
        set(value) { sp.edit().putBoolean("force_default_home", value).apply() }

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

    var showDockBack: Boolean
        get() = sp.getBoolean("show_dock_back", true)
        set(value) { sp.edit().putBoolean("show_dock_back", value).apply() }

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

    /** v0.23.0：360 每个增强功能独立开关（不再由总开关一票控制；挡位联动已移除，避免与原车 360 冲突）。 */
    var camera360DelayMs: Int
        get() = sp.getInt("camera360_view_delay_ms", 300).let { if (it in CAMERA360_DELAYS) it else 300 }
        set(value) { sp.edit().putInt("camera360_view_delay_ms", if (value in CAMERA360_DELAYS) value else 300).apply() }

    var camera360KeyView: Int
        get() = sp.getInt("camera360_key_view_v2", -1).coerceIn(-1, 9)
        set(value) { sp.edit().putInt("camera360_key_view_v2", value.coerceIn(-1, 9)).apply() }

    var camera360DView: Int
        get() = sp.getInt("camera360_d_view_v2", -1).coerceIn(-1, 9)
        set(value) { sp.edit().putInt("camera360_d_view_v2", value.coerceIn(-1, 9)).apply() }

    var camera360RadarOpen: Boolean
        get() = sp.getBoolean("camera360_radar_open", false)
        set(value) { sp.edit().putBoolean("camera360_radar_open", value).apply() }

    /** 车速事件：减速至指定速度触发 360（参考车速事件 1.5 / E03 2.40）。 */
    var camera360SpeedTrigger: Boolean
        get() = sp.getBoolean("camera360_speed_trigger", false)
        set(value) { sp.edit().putBoolean("camera360_speed_trigger", value).apply() }

    var camera360SpeedKmh: Int
        get() = sp.getInt("camera360_speed_kmh", 15).let { if (it in CAMERA360_SPEED_OPTIONS) it else 15 }
        set(value) { sp.edit().putInt("camera360_speed_kmh", value).apply() }

    var camera360SpeedAutoClose: Boolean
        get() = sp.getBoolean("camera360_speed_auto_close", false)
        set(value) { sp.edit().putBoolean("camera360_speed_auto_close", value).apply() }

    var camera360SpeedCloseSec: Int
        get() = sp.getInt("camera360_speed_close_sec", 5).let { if (it in CAMERA360_SPEED_CLOSE_SECS) it else 5 }
        set(value) { sp.edit().putInt("camera360_speed_close_sec", value).apply() }

    /** 转向灯（左/右）触发 360；双闪使用单独开关。 */
    var camera360TurnTrigger: Boolean
        get() = sp.getBoolean("camera360_turn_trigger", false)
        set(value) { sp.edit().putBoolean("camera360_turn_trigger", value).apply() }

    var camera360Hazard: Boolean
        get() = sp.getBoolean("camera360_hazard", false)
        set(value) { sp.edit().putBoolean("camera360_hazard", value).apply() }

    var camera360TurnAutoClose: Boolean
        get() = sp.getBoolean("camera360_turn_auto_close", false)
        set(value) { sp.edit().putBoolean("camera360_turn_auto_close", value).apply() }

    var camera360TurnCloseSec: Int
        get() = sp.getInt("camera360_turn_close_sec", 3).let { if (it in CAMERA360_TURN_CLOSE_SECS) it else 3 }
        set(value) { sp.edit().putInt("camera360_turn_close_sec", value).apply() }

    /** 车门联动显示 360（实车 CarSignal 四门状态）。 */
    var camera360DoorTrigger: Boolean
        get() = sp.getBoolean("camera360_door_trigger", false)
        set(value) { sp.edit().putBoolean("camera360_door_trigger", value).apply() }

    var camera360RadarAutoClose: Boolean
        get() = sp.getBoolean("camera360_radar_auto_close", false)
        set(value) { sp.edit().putBoolean("camera360_radar_auto_close", value).apply() }

    var camera360RadarCloseSec: Int
        get() = sp.getInt("camera360_radar_close_sec", 3).let { if (it in CAMERA360_RADAR_CLOSE_SECS) it else 3 }
        set(value) { sp.edit().putInt("camera360_radar_close_sec", value).apply() }

    /** 超速提醒阈值（km/h）：0=关闭，默认 120。 */
    var camera360OverSpeedKmh: Int
        get() = sp.getInt("camera360_over_speed_kmh", 0).let { if (it in CAMERA360_OVER_SPEED_OPTIONS) it else 0 }
        set(value) { sp.edit().putInt("camera360_over_speed_kmh", value).apply() }

    var camera360OverSpeedRepeatMin: Int
        get() = sp.getInt("camera360_over_speed_repeat_min", 5).let { if (it in CAMERA360_OVER_SPEED_REPEAT_MIN) it else 5 }
        set(value) { sp.edit().putInt("camera360_over_speed_repeat_min", value).apply() }

    /** 旧配置迁移：旧总开关 → 雷达触发；旧转向灯（单开关 / v0.23 左·右独立）→ 转向灯触发。 */
    fun migrateCamera360Legacy() {
        val edit = sp.edit()
        var dirty = false
        if (!sp.getBoolean("camera360_independent_v2", false)) {
            if (sp.getBoolean("camera360_enabled_v2", false) && !sp.contains("camera360_radar_open")) {
                edit.putBoolean("camera360_radar_open", true)
                dirty = true
            }
            edit.putBoolean("camera360_independent_v2", true)
            dirty = true
        }
        if (!sp.contains("camera360_turn_trigger") &&
            (sp.getBoolean("camera360_turnlamp_trigger", false) ||
                sp.getBoolean("camera360_turn_left", false) ||
                sp.getBoolean("camera360_turn_right", false))
        ) {
            edit.putBoolean("camera360_turn_trigger", true)
            dirty = true
        }
        if (dirty) edit.apply()
    }

    // ---------------------------------------------------------------- 按键接管 / 应用启动 / 仪表投屏 / 空调联动

    /** 方控多媒体键接管（反射 car_signal 订阅方向键，经 MediaBridge 控制当前播放器）。 */
    var mediaKeyTakeover: Boolean
        get() = sp.getBoolean("media_key_takeover", true)
        set(value) { sp.edit().putBoolean("media_key_takeover", value).apply() }

    /** 语音键动作「打开指定应用」目标包名。 */
    var voiceOpenAppPkg: String
        get() = sp.getString("voice_open_app_pkg", "") ?: ""
        set(value) { sp.edit().putString("voice_open_app_pkg", value.trim()).apply() }

    /** 开机启动指定应用（参考 E03Tools BootLaunch / 车速事件 START_APP）。 */
    var bootAppsEnabled: Boolean
        get() = sp.getBoolean("boot_apps_enabled", false)
        set(value) { sp.edit().putBoolean("boot_apps_enabled", value).apply() }

    var bootAppsDelaySec: Int
        get() = sp.getInt("boot_apps_delay_sec", 10).coerceIn(1, 120)
        set(value) { sp.edit().putInt("boot_apps_delay_sec", value.coerceIn(1, 120)).apply() }

    var bootAppsList: List<String>
        get() = (sp.getString("boot_apps_list", "") ?: "")
            .split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        set(value) { sp.edit().putString("boot_apps_list", value.distinct().joinToString(",")).apply() }

    /** 上次执行开机启动应用时的开机时刻（wallNow - elapsedRealtime，用于每次开机只执行一次）。 */
    var bootAppsLastBootAt: Long
        get() = longValue("boot_apps_last_boot_at", 0L)
        set(value) = setLongValue("boot_apps_last_boot_at", value)

    /** 仪表盘投屏（DIM）：导航/媒体各自独立开关。 */
    var dimNavCast: Boolean
        get() = sp.getBoolean("dim_nav_cast", false)
        set(value) { sp.edit().putBoolean("dim_nav_cast", value).apply() }

    var dimMediaCast: Boolean
        get() = sp.getBoolean("dim_media_cast", false)
        set(value) { sp.edit().putBoolean("dim_media_cast", value).apply() }

    /** 空调自动内外循环（车速事件 AUTO_RECIRC，实车待验证）。 */
    var autoRecircEnabled: Boolean
        get() = sp.getBoolean("auto_recirc_enabled", false)
        set(value) { sp.edit().putBoolean("auto_recirc_enabled", value).apply() }

    var autoRecircInnerMin: Int
        get() = sp.getInt("auto_recirc_inner_min", 30).coerceIn(5, 120)
        set(value) { sp.edit().putInt("auto_recirc_inner_min", value.coerceIn(5, 120)).apply() }

    var autoRecircOuterMin: Int
        get() = sp.getInt("auto_recirc_outer_min", 5).coerceIn(1, 30)
        set(value) { sp.edit().putInt("auto_recirc_outer_min", value.coerceIn(1, 30)).apply() }

    /** 开机自动应用空调场景（与车辆状态「场景」同源；空=关闭）。 */
    var climateBootSceneEnabled: Boolean
        get() = sp.getBoolean("climate_boot_scene_enabled", false)
        set(value) { sp.edit().putBoolean("climate_boot_scene_enabled", value).apply() }

    var climateBootSceneId: String
        get() = (sp.getString("climate_boot_scene_id", ClimateScenes.ID_NONE) ?: ClimateScenes.ID_NONE)
            .let { if (it in ClimateScenes.bootChipIds) it else ClimateScenes.ID_NONE }
        set(value) {
            val id = if (value in ClimateScenes.bootChipIds) value else ClimateScenes.ID_NONE
            sp.edit().putString("climate_boot_scene_id", id).apply()
        }

    var climateCustomTempC: Float
        get() {
            val raw = sp.getFloat("climate_custom_temp_c", 24f).coerceIn(ClimateState.TEMP_MIN, ClimateState.TEMP_MAX)
            // 对齐空调页 0.5°C 步进
            return (kotlin.math.round(raw / ClimateState.TEMP_STEP) * ClimateState.TEMP_STEP)
                .coerceIn(ClimateState.TEMP_MIN, ClimateState.TEMP_MAX)
        }
        set(value) {
            val snapped = (kotlin.math.round(value / ClimateState.TEMP_STEP) * ClimateState.TEMP_STEP)
                .coerceIn(ClimateState.TEMP_MIN, ClimateState.TEMP_MAX)
            sp.edit().putFloat("climate_custom_temp_c", snapped).apply()
        }

    var climateCustomFan: Int
        get() = sp.getInt("climate_custom_fan", ClimateState.FAN_DEFAULT).coerceIn(ClimateState.FAN_MIN, ClimateState.FAN_MAX)
        set(value) { sp.edit().putInt("climate_custom_fan", value.coerceIn(ClimateState.FAN_MIN, ClimateState.FAN_MAX)).apply() }

    var climateCustomAc: Boolean
        get() = sp.getBoolean("climate_custom_ac", true)
        set(value) { sp.edit().putBoolean("climate_custom_ac", value).apply() }

    var climateCustomDefrost: Boolean
        get() = sp.getBoolean("climate_custom_defrost", false)
        set(value) { sp.edit().putBoolean("climate_custom_defrost", value).apply() }

    var climateCustomRecirc: Boolean
        get() = sp.getBoolean("climate_custom_recirc", false)
        set(value) { sp.edit().putBoolean("climate_custom_recirc", value).apply() }

    var climateCustomSeatHeat: Boolean
        get() = sp.getBoolean("climate_custom_seat_heat", false)
        set(value) { sp.edit().putBoolean("climate_custom_seat_heat", value).apply() }

    var climateCustomSeatVent: Boolean
        get() = sp.getBoolean("climate_custom_seat_vent", false)
        set(value) { sp.edit().putBoolean("climate_custom_seat_vent", value).apply() }

    var lastKeyDiag: String
        get() = sp.getString("key_diag_last", "") ?: ""
        set(value) { sp.edit().putString("key_diag_last", value).apply() }

    var lastHomeDiag: String
        get() = sp.getString("home_diag_last", "") ?: ""
        set(value) { sp.edit().putString("home_diag_last", value).apply() }

    var oemRecentsSuppressed: Boolean
        get() = sp.getBoolean("oem_recents_suppressed", false)
        set(value) { sp.edit().putBoolean("oem_recents_suppressed", value).apply() }

    // ---------------------------------------------------------------- 壁纸（解移植自 cardesk）

    var wallpaper: Int
        get() = sp.getInt("design_wallpaper_index", Wallpapers.DEFAULT_INDEX)
            .let { if (it in Wallpapers.SPECS.indices) it else Wallpapers.DEFAULT_INDEX }
        set(v) = sp.edit().putInt("design_wallpaper_index", v).apply()

    /** 壁纸库当前生效条目 id（空 = 使用预设风景 [wallpaper]）；旧版 6 个开关仅用于 [WallpaperLibrary.migrateLegacy]。 */
    var wallpaperLibraryId: String
        get() = sp.getString("design_wallpaper_library_id", "").orEmpty()
        set(v) = sp.edit().putString("design_wallpaper_library_id", v).apply()

    // 顺序与用户勾选顺序一致。库文件名和预设键均不含分隔符。
    val defaultWallpaperSet get() = !sp.contains("wallpaper_entries")

    fun wallpaperEntries(): Map<String, String> {
        val saved = sp.getString("wallpaper_entries", null)
            ?: return Wallpapers.SPECS.indices.associate { "preset_$it" to "both" }
        return saved.split(',').filter { it.isNotEmpty() }.associate {
            it.substringBefore(':') to it.substringAfter(':')
        }
    }

    fun initializeWallpapers(context: Context) {
        if (!defaultWallpaperSet || wallpaperLibraryId.isEmpty()) return
        val ids = WallpaperLibrary.items(context).map { it.id }
        saveWallpapers(ids.associateWith { "both" }, currentWallpaperKey())
    }

    fun currentWallpaperKey() = wallpaperLibraryId.ifEmpty { "preset_$wallpaper" }

    fun assignWallpapers(ids: List<String>, scope: String) {
        val entries = if (defaultWallpaperSet) linkedMapOf<String, String>() else wallpaperEntries().toMutableMap()
        for (id in ids) entries[id] = scope
        saveWallpapers(entries, ids.firstOrNull())
    }

    fun saveWallpapers(entries: Map<String, String>, preferred: String? = null) {
        val editor = sp.edit().putString("wallpaper_entries", entries.entries.joinToString(",") { "${it.key}:${it.value}" })
        for (mode in listOf("day", "night")) {
            val key = "wallpaper_current_$mode"
            val chosen = chooseWallpaper(entries, mode, preferred, sp.getString(key, null))
            editor.putString(key, chosen)
        }
        editor.apply()
    }

    fun wallpaperChoices(night: Boolean): List<String> {
        val mode = if (night) "night" else "day"
        return wallpaperEntries().filterValues { it == "both" || it == mode }.keys.toList()
    }

    fun activateWallpaper(night: Boolean, id: String? = null) {
        val key = if (night) "wallpaper_current_night" else "wallpaper_current_day"
        val target = id ?: sp.getString(key, null)
            ?: "preset_${if (defaultWallpaperSet) wallpaper else Wallpapers.DEFAULT_INDEX}"
        if (target == currentWallpaperKey() && id == null) return
        val index = target.removePrefix("preset_").toIntOrNull()
        val editor = sp.edit()
        if (id != null) editor.putString(key, id)
        if (index != null) editor.putInt("design_wallpaper_index", index)
        editor.putString("design_wallpaper_library_id", if (index == null) target else "")
            .putBoolean("design_wallpaper_default_daynight", index != null).apply()
    }

    var wallpaperDefaultDayNight: Boolean
        get() = sp.getBoolean("design_wallpaper_default_daynight", true)
        set(v) = sp.edit().putBoolean("design_wallpaper_default_daynight", v).apply()

    var wallpaperCustom: Boolean
        get() = sp.getBoolean("design_wallpaper_custom", false)
        set(v) = sp.edit().putBoolean("design_wallpaper_custom", v).apply()

    var wallpaperCarousel: Boolean
        get() = sp.getBoolean("design_wallpaper_carousel", false)
        set(v) = sp.edit().putBoolean("design_wallpaper_carousel", v).apply()

    var wallpaperCarouselIntervalSec: Int
        get() = sp.getInt("design_wallpaper_carousel_interval", WallpaperCarousel.DEFAULT_INTERVAL_SEC)
            .let { WallpaperCarousel.normalizeInterval(it) }
        set(v) = sp.edit()
            .putInt("design_wallpaper_carousel_interval", WallpaperCarousel.normalizeInterval(v)).apply()

    var videoWallpaper: Boolean
        get() = sp.getBoolean("design_video_wallpaper", false)
        set(v) = sp.edit().putBoolean("design_video_wallpaper", v).apply()

    var videoWallpaperEnabled: Boolean
        get() = sp.getBoolean("design_video_wallpaper_enabled", false)
        set(v) = sp.edit().putBoolean("design_video_wallpaper_enabled", v).apply()

    var gifWallpaper: Boolean
        get() = sp.getBoolean("design_gif_wallpaper", false)
        set(v) = sp.edit().putBoolean("design_gif_wallpaper", v).apply()

    var gifWallpaperEnabled: Boolean
        get() = sp.getBoolean("design_gif_wallpaper_enabled", false)
        set(v) = sp.edit().putBoolean("design_gif_wallpaper_enabled", v).apply()

    // ---------------------------------------------------------------- 卡片风格 / 布局

    var cardOpacity: Int
        get() = intValue("card_opacity", CardStyle.DEFAULT_OPACITY).coerceIn(CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY)
        set(v) = setIntValue("card_opacity", v.coerceIn(CardStyle.MIN_OPACITY, CardStyle.MAX_OPACITY))

    var cardColor: Int
        get() = intValue("card_color", 0)
        set(v) = setIntValue("card_color", v)

    var cardRadius: Int
        get() = intValue("card_radius", CardStyle.DEFAULT_RADIUS).coerceIn(CardStyle.MIN_RADIUS, CardStyle.MAX_RADIUS)
        set(v) = setIntValue("card_radius", v.coerceIn(CardStyle.MIN_RADIUS, CardStyle.MAX_RADIUS))

    /** 玻璃琉璃质感（默认开）：背景模糊底 + 半透明磨砂卡片 + 高光描边。 */
    var glassTheme: Boolean
        get() = flag("glass_theme", true)
        set(v) = setFlag("glass_theme", v)

    // ---------------------------------------------------------------- 弹窗与浮层透明度（参考 cardesk，独立于桌面卡片）

    var climateOpacity: Int
        get() = intValue("climate_opacity", 100).coerceIn(0, 100)
        set(v) = setIntValue("climate_opacity", v.coerceIn(0, 100))

    var drawerOpacity: Int
        get() = intValue("drawer_opacity", 100).coerceIn(0, 100)
        set(v) = setIntValue("drawer_opacity", v.coerceIn(0, 100))

    var floatOpacity: Int
        get() = intValue("float_opacity", 100).coerceIn(0, 100)
        set(v) = setIntValue("float_opacity", v.coerceIn(0, 100))

    var dialogOpacity: Int
        get() = intValue("dialog_opacity", 100).coerceIn(0, 100)
        set(v) = setIntValue("dialog_opacity", v.coerceIn(0, 100))

    // ---------------------------------------------------------------- 启停控制 / 氛围灯偏好（E03 无实车通道，设置入口已下线）

    var issKeepEnabled: Boolean
        get() = flag("iss_keep_enabled")
        set(v) = setFlag("iss_keep_enabled", v)

    var ambientEnabled: Boolean
        get() = flag("ambient_enabled")
        set(v) = setFlag("ambient_enabled", v)

    var ambientNightOnly: Boolean
        get() = flag("ambient_night_only")
        set(v) = setFlag("ambient_night_only", v)

    var ambientMode: Int
        get() = intValue("ambient_color_mode", 0).coerceIn(0, 1)
        set(v) = setIntValue("ambient_color_mode", v.coerceIn(0, 1))

    var ambientFixedColor: Int
        get() = intValue("ambient_fixed_color", 0).coerceIn(0, 5)
        set(v) = setIntValue("ambient_fixed_color", v.coerceIn(0, 5))

    var ambientBrightness: Int
        get() = intValue("ambient_brightness", 80).coerceIn(10, 100)
        set(v) = setIntValue("ambient_brightness", v.coerceIn(10, 100))

    // ---------------------------------------------------------------- 自动热点 / ADB 调试

    var hotspotAuto: Boolean
        get() = flag("hotspot_boot_auto")
        set(v) = setFlag("hotspot_boot_auto", v)

    var adbAuto: Boolean
        get() = flag("adb_boot_auto")
        set(v) = setFlag("adb_boot_auto", v)

    var adbWirelessAuto: Boolean
        get() = flag("adb_wireless_boot_auto")
        set(v) = setFlag("adb_wireless_boot_auto", v)

    // ---------------------------------------------------------------- 第二页分屏 / 首页快捷应用

    /** 第二页地图卡占左右卡总宽度的比例（0.5..0.85，默认 0.74）。 */
    var navSplitRatio: Float
        get() = sp.getFloat("nav_split_ratio", 0.74f).coerceIn(0.5f, 0.85f)
        set(value) { sp.edit().putFloat("nav_split_ratio", value.coerceIn(0.5f, 0.85f)).apply() }

    /** 第二页分屏应用包名：空串 = 自动（优先高德），[com.e03.launcher.core.SplitScreen.OFF] = 关闭分屏。 */
    var splitAppPkg: String
        get() = sp.getString("split_app_pkg", SplitScreen.AUTO) ?: SplitScreen.AUTO
        set(value) { sp.edit().putString("split_app_pkg", value.trim()).apply() }

    /** 第二页右侧面板内嵌应用包名：空串 = 默认音乐卡，非空 = 右侧内嵌该应用（如 B 站）。 */
    var rightPanelPkg: String
        get() = sp.getString("right_panel_pkg", "") ?: ""
        set(value) { sp.edit().putString("right_panel_pkg", value.trim()).apply() }

    /** 首页左下快捷应用卡 4 格的包名（空串 = 空槽）；未配置过时由已安装应用前 4 个兜底。 */
    var sceneQuickApps: List<String>
        get() = (sp.getString("scene_quick_apps", "") ?: "")
            .split(',')
            .map { it.trim() }
            .let { list -> List(4) { list.getOrElse(it) { "" } } }
        set(v) = sp.edit().putString("scene_quick_apps", v.take(4).joinToString(",")).apply()

    /** 是否保存过首页快捷应用配置（区分「从未配置」与「用户清空」）。 */
    val sceneQuickAppsConfigured: Boolean
        get() = sp.contains("scene_quick_apps")

    /** 把应用放进指定格；若该应用已在其它格，则两格交换位置；空包名清空该格。 */
    fun setSceneQuickSlot(index: Int, pkg: String) {
        if (index !in 0..3) return
        val slots = sceneQuickApps.toMutableList()
        if (pkg.isBlank()) {
            slots[index] = ""
        } else {
            val other = slots.indexOfFirst { it == pkg }
            if (other in 0..3 && other != index) slots[other] = slots[index]
            slots[index] = pkg
        }
        sceneQuickApps = slots
    }

    /** 交换首页快捷应用卡两格位置。 */
    fun swapSceneQuickSlots(a: Int, b: Int) {
        if (a !in 0..3 || b !in 0..3 || a == b) return
        val slots = sceneQuickApps.toMutableList()
        val tmp = slots[a]
        slots[a] = slots[b]
        slots[b] = tmp
        sceneQuickApps = slots
    }

    // ---------------------------------------------------------------- 通用键值（cardesk 兼容口径）

    fun flag(name: String, def: Boolean = false): Boolean = sp.getBoolean(name, def)

    fun setFlag(name: String, value: Boolean) {
        sp.edit().putBoolean(name, value).apply()
    }

    fun intValue(name: String, def: Int): Int = sp.getInt(name, def)

    fun setIntValue(name: String, value: Int) {
        sp.edit().putInt(name, value).apply()
    }

    fun longValue(name: String, def: Long): Long = sp.getLong(name, def)

    fun setLongValue(name: String, value: Long) {
        sp.edit().putLong(name, value).apply()
    }

    fun stringValue(name: String, def: String): String = sp.getString(name, def) ?: def

    fun setStringValue(name: String, value: String?) {
        sp.edit().putString(name, value).apply()
    }

    companion object {
        const val DEFAULT_TANK_LITERS = "50"
        const val KEY_NIGHT = "night_mode"
        const val KEY_THEME_MODE = "theme_mode"
        const val KEY_THEME_AUTO_SOURCE = "theme_auto_source"
        const val KEY_OVERRIDE = "platform_override"
        const val KEY_RECENT_LOCKED = "recent_locked"
        const val ACTION_DRIVE_MODE = 0
        const val ACTION_360_TOGGLE = 1
        const val ACTION_VOICE_ASSIST = 2
        const val ACTION_NONE = 3
        const val ACTION_IGNORE_360 = 4
        const val ACTION_ISS_TOGGLE = 5
        const val ACTION_OPEN_APP = 6
        /** 语音键：触发高德导航到家（地址在高德内设置）。 */
        const val ACTION_NAVI_HOME = 7
        /** 语音键：触发高德导航到公司（地址在高德内设置）。 */
        const val ACTION_NAVI_COMPANY = 8
        val KEY_ACTION_LABELS = arrayOf(
            "无", "切换驾驶模式", "360环影(开关)", "唤起语音助手",
            "忽略360 5分钟", "启停开关", "打开指定应用", "回家", "公司",
        )
        val KEY_ACTION_VALUES = intArrayOf(
            ACTION_NONE, ACTION_DRIVE_MODE, ACTION_360_TOGGLE, ACTION_VOICE_ASSIST,
            ACTION_IGNORE_360, ACTION_ISS_TOGGLE, ACTION_OPEN_APP, ACTION_NAVI_HOME, ACTION_NAVI_COMPANY,
        )
        val CAMERA360_DELAYS = intArrayOf(100, 300, 800)
        val CAMERA360_VIEW_LABELS = arrayOf("无", "关闭", "前视", "广角前视", "前视+顶部", "顶视", "后视", "广角后视", "后视放大", "后视+顶部", "两侧")
        val CAMERA360_VIEW_IDS = intArrayOf(-1, 0, 1, 2, 3, 4, 5, 6, 7, 8, 9)
        val CAMERA360_SPEED_OPTIONS = intArrayOf(10, 15, 20, 30)
        val CAMERA360_SPEED_CLOSE_SECS = intArrayOf(3, 5, 8, 10)
        val CAMERA360_RADAR_CLOSE_SECS = intArrayOf(1, 3, 5)
        val CAMERA360_TURN_CLOSE_SECS = intArrayOf(1, 3, 5)
        val CAMERA360_OVER_SPEED_OPTIONS = intArrayOf(0, 100, 120, 140)
        val CAMERA360_OVER_SPEED_REPEAT_MIN = intArrayOf(1, 3, 5, 10)
        val AUTO_RECIRC_INNER_OPTIONS = intArrayOf(15, 30, 45, 60)
        val AUTO_RECIRC_OUTER_OPTIONS = intArrayOf(3, 5, 10, 15)
        val BOOT_APPS_DELAY_OPTIONS = intArrayOf(5, 10, 15, 30)
        val DRIVE_MODES = intArrayOf(570491137, 570491138, 570491139)
        val DRIVE_MODE_LABELS = arrayOf("经济", "舒适", "运动")
    }
}

internal fun chooseWallpaper(entries: Map<String, String>, mode: String, preferred: String?, previous: String?): String? {
    val candidates = entries.filterValues { it == "both" || it == mode }
    return preferred?.takeIf { it in candidates } ?: previous?.takeIf { it in candidates }
        ?: candidates.keys.firstOrNull()
}
