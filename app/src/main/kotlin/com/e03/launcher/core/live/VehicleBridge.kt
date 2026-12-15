package com.e03.launcher.core.live

import android.content.Context
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.VehicleState

data class VehicleSnapshot(
    val rangeKm: Int? = null,
    val fuelPct: Int? = null,
    val odoKm: Int? = null,
)

/** ECARX AdaptAPI 字符串反射桥：探测失败保持“模拟”来源，不把模拟值伪装成实车值。 */
object VehicleBridge {
    private const val CLS_CAR = "com.ecarx.xui.adaptapi.car.Car"
    private const val SENSOR_RANGE = 1050624
    private const val SENSOR_FUEL = 1050112
    private const val SENSOR_ODO = 1050368

    @Volatile
    var source: String = "模拟"
        private set

    @Volatile
    var isReal: Boolean = false
        private set

    @Volatile
    var lastError: String? = null
        private set

    private var car: Any? = null
    private var function: Any? = null
    private var sensor: Any? = null

    fun start(context: Context) {
        try {
            val carClass = Class.forName(CLS_CAR)
            val instance = carClass.getMethod("create", Context::class.java).invoke(null, context.applicationContext)
                ?: error("Car.create() 返回 null")
            car = instance
            runCatching { invoke(instance, "connect") }
            function = runCatching { invoke(instance, "getICarFunction") }.getOrNull()
                ?: runCatching {
                    val iCar = invoke(instance, "getICar") ?: return@runCatching null
                    invoke(iCar, "getICarFunction")
                }.getOrNull()
            sensor = runCatching { invoke(instance, "getSensorManager") }.getOrNull()
            isReal = function != null
            source = if (isReal) "AdaptAPI" else "模拟（未取得车控句柄）"
            if (!isReal) lastError = "getICarFunction() 返回 null"
        } catch (t: Throwable) {
            isReal = false
            source = "模拟"
            lastError = "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    fun apply(climate: ClimateState) {
        val f = function ?: return
        setInt(f, POWER, ZONE_GLOBAL, if (climate.power) 1 else 0)
        setInt(f, AC, ZONE_GLOBAL, if (climate.ac) 1 else 0)
        setInt(f, AUTO, ZONE_GLOBAL, if (climate.auto) 1 else 0)
        setInt(f, FAN_SPEED, ZONE_GLOBAL, climate.fan)
        setInt(f, if (climate.recirc) CIRC_INNER else CIRC_OUTSIDE, ZONE_GLOBAL, 1)
        setFloat(f, TEMP, ZONE_DRIVER, climate.driverTemp)
        setFloat(f, TEMP, ZONE_PASSENGER, climate.passengerTemp)
        setDefrost(f, DEFROST_FRONT_MAX, climate.defrostFront)
        setDefrost(f, DEFROST_REAR, climate.defrostRear)
        setInt(f, SEAT_HEAT, ZONE_DRIVER, climate.driverHeat)
        setInt(f, SEAT_VENT, ZONE_DRIVER, climate.driverVent)
        setInt(f, SEAT_HEAT, ZONE_PASSENGER, climate.passengerHeat)
    }

    fun snapshot(): VehicleSnapshot {
        val s = sensor ?: return VehicleSnapshot()
        fun read(id: Int): Float? = runCatching { invoke(s, "getSensorLatestValue", id) as? Float }.getOrNull()
        val rangeRaw = read(SENSOR_RANGE)
        val range = when {
            rangeRaw == null || rangeRaw <= 0f -> null
            rangeRaw <= 3000f -> rangeRaw.toInt()
            else -> (rangeRaw / 1000f).toInt()
        }?.coerceIn(1, 2999)
        val fuelRaw = read(SENSOR_FUEL)
        val fuel = when {
            fuelRaw == null || fuelRaw <= 0f -> null
            fuelRaw <= 100f -> fuelRaw.toInt()
            else -> (fuelRaw / 1000f).toInt()
        }?.coerceIn(0, 100)
        val odoRaw = read(SENSOR_ODO)
        val odo = if (odoRaw != null && odoRaw > 0f) odoRaw.toInt() else null
        return VehicleSnapshot(range, fuel, odo)
    }

    private fun setInt(target: Any, func: Int, zone: Int, value: Int) {
        val m3 = findMethod(target, "setFunctionValue", 3)
        if (m3 != null && callBool(m3, target, func, zone, value)) return
        val m2 = findMethod(target, "setFunctionValue", 2)
        if (m2 != null) callBool(m2, target, func, value)
    }

    private fun setFloat(target: Any, func: Int, zone: Int, value: Float) {
        val m = findMethod(target, "setCustomizeFunctionValue", 3) ?: return
        callBool(m, target, func, zone, value)
    }

    private fun setDefrost(target: Any, func: Int, on: Boolean) {
        val value = if (on) 1 else 0
        for (zone in intArrayOf(2, 1, 0)) {
            val m3 = findMethod(target, "setFunctionValue", 3)
            if (m3 != null && callBool(m3, target, func, zone, value)) return
            val m2 = findMethod(target, "setFunctionValue", 2)
            if (m2 != null && callBool(m2, target, func, value)) return
        }
    }

    private fun findMethod(target: Any, name: String, paramCount: Int) =
        target.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.size == paramCount }

    private fun callBool(method: java.lang.reflect.Method, target: Any, vararg args: Any?): Boolean =
        runCatching { method.invoke(target, *args) as? Boolean ?: false }.getOrDefault(false)

    private fun invoke(target: Any, name: String, vararg args: Any?): Any? =
        findMethod(target, name, args.size)?.let { runCatching { it.invoke(target, *args) }.getOrNull() }

    private const val POWER = 0x10010100
    private const val AUTO = 0x10010200
    private const val AC = 0x10010300
    private const val FAN_SPEED = 0x10020100
    private const val CIRC_INNER = 0x10030101
    private const val CIRC_OUTSIDE = 0x10030102
    private const val DEFROST_FRONT_MAX = 0x10040200
    private const val DEFROST_REAR = 0x10040300
    private const val SEAT_VENT = 0x10050100
    private const val SEAT_HEAT = 0x10050200
    private const val TEMP = 0x10060100
    private const val ZONE_DRIVER = 1
    private const val ZONE_PASSENGER = 4
    private const val ZONE_GLOBAL = 1
}
