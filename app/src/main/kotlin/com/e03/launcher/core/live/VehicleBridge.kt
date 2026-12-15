package com.e03.launcher.core.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.VehicleState

data class VehicleSnapshot(
    val rangeKm: Int? = null,
    val fuelPct: Int? = null,
    val odoKm: Int? = null,
)

/** ECARX AdaptAPI 车控桥：空调/360/驾驶模式；探测失败保持“模拟”来源，不伪造实车数据。 */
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

    @Volatile
    var is360On: Boolean = false
        private set

    private var car: Any? = null
    private var function: Any? = null
    private var sensor: Any? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }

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
        setInt(f, FAN_SPEED, ZONE_GLOBAL, if (climate.fanAuto) FAN_SPEED_AUTO else fanRaw(climate.fan))
        setInt(f, CIRCULATION, ZONE_GLOBAL, if (climate.recirc) CIRC_INNER else CIRC_OUTSIDE)
        setInt(f, BLOWING, ZONE_GLOBAL, BLOWING + climate.blowingMask.coerceIn(1, 7))
        setFloat(f, TEMP, ZONE_DRIVER, climate.driverTemp)
        setFloat(f, TEMP, ZONE_PASSENGER, climate.passengerTemp)
        setInt(f, TEMP_DUAL, ZONE_GLOBAL, if (climate.sync) 1 else 0)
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

    fun set360(on: Boolean): Boolean {
        val f = function
        if (f == null) {
            is360On = on
            return true
        }
        val v = if (on) 1 else 0
        val ok = setTwoArg(f, FUNC_360, v) || callBool(findMethod(f, "setFunctionValue", 3), f, FUNC_360, ZONE_GLOBAL, v)
        if (ok) is360On = on
        return ok
    }

    fun toggle360(): Boolean = set360(!is360On)

    fun select360View(view: Int): Boolean {
        if (view < 0) return false
        val f = function ?: return true
        return setTwoArg(f, FUNC_360_VIEW, view) || callBool(findMethod(f, "setFunctionValue", 3), f, FUNC_360_VIEW, ZONE_GLOBAL, view)
    }

    fun schedule360View(view: Int, delayMs: Int) {
        if (view < 0) return
        if (delayMs <= 0) {
            select360View(view)
        } else {
            main.postDelayed({ select360View(view) }, delayMs.toLong())
        }
    }

    fun applyDriveMode(mode: Int): Boolean {
        val f = function ?: return false
        if (setTwoArg(f, DRIVE_MODE_FUNC, mode)) return true
        for (zone in intArrayOf(2, 1)) {
            if (callBool(findMethod(f, "setFunctionValue", 3), f, DRIVE_MODE_FUNC, zone, mode)) return true
        }
        return false
    }

    private fun fanRaw(level: Int): Int = if (level <= 0) 0 else FAN_SPEED + level.coerceIn(1, 7)

    private fun setInt(target: Any, func: Int, zone: Int, value: Int) {
        if (callBool(findMethod(target, "setFunctionValue", 3), target, func, zone, value)) return
        callBool(findMethod(target, "setFunctionValue", 2), target, func, value)
    }

    private fun setFloat(target: Any, func: Int, zone: Int, value: Float) {
        callBool(findMethod(target, "setCustomizeFunctionValue", 3), target, func, zone, value)
    }

    private fun setDefrost(target: Any, func: Int, on: Boolean) {
        val value = if (on) 1 else 0
        if (setTwoArg(target, func, value)) return
        for (zone in intArrayOf(2, 1, 0)) {
            if (callBool(findMethod(target, "setFunctionValue", 3), target, func, zone, value)) return
        }
    }

    private fun setTwoArg(target: Any, func: Int, value: Int): Boolean =
        callBool(findMethod(target, "setFunctionValue", 2), target, func, value)

    private fun findMethod(target: Any?, name: String, paramCount: Int): java.lang.reflect.Method? =
        target?.javaClass?.methods?.firstOrNull { it.name == name && it.parameterTypes.size == paramCount }

    private fun callBool(method: java.lang.reflect.Method?, target: Any, vararg args: Any?): Boolean =
        if (method == null) false else runCatching { method.invoke(target, *args) as? Boolean ?: false }.getOrDefault(false)

    private fun invoke(target: Any, name: String, vararg args: Any?): Any? =
        findMethod(target, name, args.size)?.let { runCatching { it.invoke(target, *args) }.getOrNull() }

    private const val POWER = 0x10010100
    private const val AUTO = 0x10010200
    private const val AC = 0x10010300
    private const val FAN_SPEED = 0x10020100
    private const val FAN_SPEED_AUTO = 0x1002010A
    private const val CIRCULATION = 0x10030100
    private const val CIRC_INNER = 0x10030101
    private const val CIRC_OUTSIDE = 0x10030102
    private const val DEFROST_FRONT_MAX = 0x10040200
    private const val DEFROST_REAR = 0x10040300
    private const val SEAT_VENT = 0x10050100
    private const val SEAT_HEAT = 0x10050200
    private const val TEMP = 0x10060100
    private const val TEMP_DUAL = 0x10060500
    private const val BLOWING = 0x10070100
    private const val FUNC_360 = 0x23030100
    private const val FUNC_360_VIEW = 0x23031100
    private const val DRIVE_MODE_FUNC = 570491136
    private const val ZONE_DRIVER = 1
    private const val ZONE_PASSENGER = 4
    private const val ZONE_GLOBAL = 1
}
