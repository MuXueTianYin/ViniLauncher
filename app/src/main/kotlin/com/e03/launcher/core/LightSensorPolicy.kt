package com.e03.launcher.core

/**
 * 环境光传感器明暗判定（带迟滞，避免隧道/树荫下日夜反复抖动）：
 * 日→夜需低于 [DARK_ON_LUX]，夜→日需高于 [DARK_OFF_LUX]；非法采样保持原状态。
 */
object LightSensorPolicy {
    const val DARK_ON_LUX = 12f
    const val DARK_OFF_LUX = 40f

    fun next(prev: Boolean?, lux: Float): Boolean? {
        if (lux.isNaN() || lux < 0f) return prev
        return when {
            prev == null -> lux < DARK_ON_LUX
            prev -> lux <= DARK_OFF_LUX
            else -> lux < DARK_ON_LUX
        }
    }
}
