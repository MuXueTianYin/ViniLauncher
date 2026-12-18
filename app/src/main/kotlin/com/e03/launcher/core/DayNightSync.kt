package com.e03.launcher.core

/**
 * 自动日夜同步方式（v0.26.10，口径参考 LynkDesk 自动日夜同步）：
 * 跟随时间 / 跟随高德 / 跟随光感 / 跟随车灯；外部信号缺失时回退「跟随时间」，不伪造状态。
 */
object DayNightSync {
    const val SOURCE_TIME = "time"
    const val SOURCE_AMAP = "amap"
    const val SOURCE_LIGHT = "light"
    const val SOURCE_HEADLIGHT = "headlight"
    val SOURCES = listOf(SOURCE_TIME, SOURCE_AMAP, SOURCE_LIGHT, SOURCE_HEADLIGHT)

    fun normalize(source: String?): String = if (source in SOURCES) source!! else SOURCE_TIME

    fun label(source: String): String = when (normalize(source)) {
        SOURCE_AMAP -> "跟随高德"
        SOURCE_LIGHT -> "跟随光感"
        SOURCE_HEADLIGHT -> "跟随车灯"
        else -> "跟随时间"
    }

    fun description(source: String): String = when (normalize(source)) {
        SOURCE_AMAP -> "随高德导航日夜切换"
        SOURCE_LIGHT -> "依据环境光传感器"
        SOURCE_HEADLIGHT -> "大灯开启即夜间"
        else -> "06:00 日间 · 18:00 夜间"
    }

    data class Resolved(val night: Boolean, val used: String, val fallback: Boolean)

    fun resolve(
        source: String,
        minuteOfDay: Int,
        amapNight: Boolean?,
        lightDark: Boolean?,
        headlightNight: Boolean?,
    ): Resolved {
        val s = normalize(source)
        if (s == SOURCE_TIME) return Resolved(Themes.isNightAt(minuteOfDay), SOURCE_TIME, false)
        val signal = when (s) {
            SOURCE_AMAP -> amapNight
            SOURCE_LIGHT -> lightDark
            SOURCE_HEADLIGHT -> headlightNight
            else -> null
        }
        return if (signal != null) {
            Resolved(signal, s, false)
        } else {
            Resolved(Themes.isNightAt(minuteOfDay), SOURCE_TIME, true)
        }
    }

    /** 原车日夜传感器（`SENSOR_DAY_NIGHT = 2101248`）：2101249 日间、2101250 夜间，其余/空为不可用。 */
    fun headlightFromSensor(raw: Float?): Boolean? = when (raw?.toInt()) {
        2101249 -> false
        2101250 -> true
        else -> null
    }
}
