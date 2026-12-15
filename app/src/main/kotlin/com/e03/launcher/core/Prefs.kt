package com.e03.launcher.core

import android.content.Context

/** SharedPreferences `launcher_prefs`：夜间模式、平台覆盖与最近任务锁定列表。 */
class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)

    var nightMode: Boolean
        get() = sp.getBoolean(KEY_NIGHT, true)
        set(value) {
            sp.edit().putBoolean(KEY_NIGHT, value).apply()
        }

    var platformOverride: Int
        get() = sp.getInt(KEY_OVERRIDE, PlatformRules.OVERRIDE_AUTO).coerceIn(0, 2)
        set(value) {
            sp.edit().putInt(KEY_OVERRIDE, value.coerceIn(0, 2)).apply()
        }

    var recentLocked: Set<String>
        get() = sp.getStringSet(KEY_RECENT_LOCKED, emptySet())?.toSet() ?: emptySet()
        set(value) {
            sp.edit().putStringSet(KEY_RECENT_LOCKED, value.toSet()).apply()
        }

    companion object {
        const val KEY_NIGHT = "night_mode"
        const val KEY_OVERRIDE = "platform_override"
        const val KEY_RECENT_LOCKED = "recent_locked"
    }
}
