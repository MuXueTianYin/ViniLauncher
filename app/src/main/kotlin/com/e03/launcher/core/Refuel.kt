package com.e03.launcher.core

import java.math.BigDecimal
import java.math.RoundingMode

data class Refuel(val liters: String, val cost: String) {
    companion object {
        fun capacityLiters(raw: Float?): String? {
            if (raw == null || !raw.isFinite() || raw <= Float.MIN_VALUE) return null
            val liters = if (raw > 200f) raw / 1000f else raw
            return liters.takeIf { it in 1f..200f }?.toBigDecimal()?.setScale(2, RoundingMode.HALF_UP)
                ?.stripTrailingZeros()?.toPlainString()
        }

        fun e03Capacity(reported: String?) = if (reported == "55") "50" else reported

        fun estimate(tank: String, price: String, remaining: String, percent: Boolean): Refuel? {
            val rate = price.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return null
            val need = needed(tank, remaining, percent) ?: return null
            fun format(n: BigDecimal) = n.setScale(2, RoundingMode.HALF_UP).toPlainString()
            return Refuel(format(need), format(need * rate))
        }

        fun needed(tank: String, remaining: String, percent: Boolean): BigDecimal? {
            val capacity = tank.toBigDecimalOrNull()?.takeIf { it.signum() > 0 } ?: return null
            val value = remaining.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 } ?: return null
            val left = if (percent) (capacity * value).movePointLeft(2) else value
            if (left > capacity) return null
            return capacity - left
        }

        // AdaptAPI 未上报时可能返回 0 或 Float.MIN_VALUE。容量为毫升时按同单位换算。
        fun sensorPercent(raw: Float?, capacity: Float?): Int? {
            if (raw == null || !raw.isFinite() || raw <= Float.MIN_VALUE) return null
            val pct = if (capacity != null && capacity.isFinite() && capacity > 200f) {
                val ml = if (raw <= 200f) raw * 1000f else raw
                ml / capacity * 100f
            } else raw
            return pct.takeIf { it in 0f..100f }?.let { Math.round(it) }
        }
    }
}
