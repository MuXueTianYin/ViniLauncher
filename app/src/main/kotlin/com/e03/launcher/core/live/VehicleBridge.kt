package com.e03.launcher.core.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DayNightSync
import com.e03.launcher.core.Refuel
import com.e03.launcher.core.VehicleState

data class VehicleSnapshot(
    val rangeKm: Int? = null,
    val fuelPct: Int? = null,
    val odoKm: Int? = null,
    val tiresKpa: List<Int>? = null,
)

/** ECARX AdaptAPI 车控桥：空调/360/驾驶模式；探测失败保持“模拟”来源，不伪造实车数据。 */
object VehicleBridge {
    private const val CLS_CAR = "com.ecarx.xui.adaptapi.car.Car"
    private const val SENSOR_RANGE = 1050624
    private const val SENSOR_FUEL = 1050112
    private const val INFO_FUEL_CAPACITY = 2097408
    private const val SENSOR_ODO = 1050368

    /** 原车日夜信号（LynkDesk `AdaptapiSensors.SENSOR_DAY_NIGHT`）：2101249 日间 / 2101250 夜间。 */
    private const val SENSOR_DAY_NIGHT = 2101248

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
    var carNight: Boolean? = null
        private set

    @Volatile
    var is360On: Boolean = false
        private set

    @Volatile
    var lastWriteAt: Long = 0L
        private set

    @Volatile
    var lastWriteOk: Boolean = true
        private set

    @Volatile
    var lastWriteError: String? = null
        private set

    private fun recordWrite(ok: Boolean, error: String? = null) {
        lastWriteAt = System.currentTimeMillis()
        lastWriteOk = ok
        if (!ok) lastWriteError = error
    }

    private var car: Any? = null
    private var function: Any? = null
    private var fuelCapacity: Float? = null
    private var sensor: Any? = null
    private var tpms: Any? = null
    val tankLiters get() = Refuel.e03Capacity(reportedTankLiters)
    val reportedTankLiters get() = if (isReal) Refuel.capacityLiters(fuelCapacity) else null
    private val main by lazy { Handler(Looper.getMainLooper()) }

    /** TPMS 通道：领克 E03 胎压走独立接口，不在属性通道上。 */
    private fun connectTpms(context: Context) {
        runCatching {
            val instance = Class.forName("com.ecarx.xui.adaptapi.tpms.TPMS")
                .getMethod("create", Context::class.java)
                .invoke(null, context) ?: return
            runCatching { instance.javaClass.getMethod("connect").invoke(instance) }
            tpms = instance
        }.onFailure { lastError = "TPMS: ${it.javaClass.simpleName}: ${it.message}" }
    }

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
            val iCar = invoke(instance, "getICar") ?: instance
            sensor = invoke(iCar, "getSensorManager") ?: invoke(instance, "getSensorManager")
            fuelCapacity = invoke(iCar, "getCarInfoManager")?.let { info ->
                val raw = invoke(info, "getCarInfoFloat", INFO_FUEL_CAPACITY) as? Number
                    ?: invoke(info, "getCarInfoInt", INFO_FUEL_CAPACITY) as? Number
                raw?.toFloat()
            }
            isReal = function != null
            source = if (isReal) "AdaptAPI" else "模拟（未取得车控句柄）"
            if (!isReal) lastError = "getICarFunction() 返回 null"
            connectTpms(context.applicationContext)
        } catch (t: Throwable) {
            isReal = false
            carNight = null
            source = "模拟"
            lastError = "${t.javaClass.simpleName}: ${t.message}"
        }
    }

    fun apply(climate: ClimateState) {
        val f = function ?: return
        var allOk = true
        // 其他空调信号在电源关闭后写入会把空调重新唤醒，关闭时 POWER 最后写。
        if (climate.power) allOk = setInt(f, POWER, ZONE_GLOBAL, 1) && allOk
        allOk = setInt(f, AC, ZONE_GLOBAL, if (climate.ac) 1 else 0) && allOk
        allOk = setInt(f, AUTO, ZONE_GLOBAL, if (climate.auto) 1 else 0) && allOk
        allOk = setInt(f, FAN_SPEED, ZONE_GLOBAL, if (climate.fanAuto) FAN_SPEED_AUTO else fanRaw(climate.fan)) && allOk
        allOk = setInt(f, CIRCULATION, ZONE_GLOBAL, if (climate.recirc) CIRC_INNER else CIRC_OUTSIDE) && allOk
        allOk = setInt(f, BLOWING, ZONE_GLOBAL, BLOWING + climate.blowingMask.coerceIn(1, 7)) && allOk
        allOk = setFloat(f, TEMP, ZONE_DRIVER, climate.driverTemp) && allOk
        allOk = setFloat(f, TEMP, ZONE_PASSENGER, climate.passengerTemp) && allOk
        allOk = setInt(f, TEMP_DUAL, ZONE_GLOBAL, if (climate.sync) 1 else 0) && allOk
        allOk = setDefrost(f, DEFROST_FRONT_MAX, climate.defrostFront) && allOk
        allOk = setDefrost(f, DEFROST_REAR, climate.defrostRear) && allOk
        allOk = setInt(f, SEAT_HEAT, ZONE_DRIVER, climate.driverHeat) && allOk
        allOk = setInt(f, SEAT_VENT, ZONE_DRIVER, climate.driverVent) && allOk
        allOk = setInt(f, SEAT_HEAT, ZONE_PASSENGER, climate.passengerHeat) && allOk
        if (!climate.power) allOk = setInt(f, POWER, ZONE_GLOBAL, 0) && allOk
        recordWrite(allOk, if (allOk) null else "部分空调功能号写入失败")
    }

    @Volatile var rawMode: Int? = null
        private set

    fun readDriveMode(): Int? {
        val f = function ?: return null
        val modes = com.e03.launcher.core.Prefs.DRIVE_MODES
        var value = (invoke(f, "getFunctionValue", DRIVE_MODE_FUNC) as? Number)?.toInt()
        for (zone in intArrayOf(2, ZONE_GLOBAL, 0)) {
            if (value != null && value in modes) break
            value = (invoke(f, "getFunctionValue", DRIVE_MODE_FUNC, zone) as? Number)?.toInt() ?: value
        }
        rawMode = value
        return value?.takeIf { it in modes }
    }

    fun snapshot(): VehicleSnapshot {
        val s = sensor
        val tires = tirePressures()
        if (s == null) {
            carNight = null
            return VehicleSnapshot(tiresKpa = tires)
        }
        fun read(id: Int): Float? = runCatching { invoke(s, "getSensorLatestValue", id) as? Float }.getOrNull()
        val rangeRaw = read(SENSOR_RANGE)
        val range = when {
            rangeRaw == null || rangeRaw <= 0f -> null
            rangeRaw <= 3000f -> rangeRaw.toInt()
            else -> (rangeRaw / 1000f).toInt()
        }?.coerceIn(1, 2999)
        val fuel = Refuel.sensorPercent(read(SENSOR_FUEL), fuelCapacity)
        val odoRaw = read(SENSOR_ODO)
        val odo = if (odoRaw != null && odoRaw > 0f) odoRaw.toInt() else null
        carNight = DayNightSync.headlightFromSensor(read(SENSOR_DAY_NIGHT))
        return VehicleSnapshot(range, fuel, odo, tires)
    }

    // ------------------------------------------------------------------ 胎压（TPMS）

    /**
     * 四轮胎压（kPa，顺序 左前/右前/左后/右后）；读不到返回 null。
     *
     * 领克 E03 的胎压**不在**属性通道（`ISensor`）上，而是独立的
     * `com.ecarx.xui.adaptapi.tpms.TPMS`：`getTireState(pos).getPressure()`，
     * pos 1/3/2/4 = 左前/右前/左后/右后（口径同 cardesk `AdaptapiTpms`）。
     */
    private fun tirePressures(): List<Int>? {
        val t = tpms ?: return null
        val getState = findMethod(t, "getTireState", 1) ?: return null
        val out = IntArray(4)
        var any = false
        for ((pos, index) in TPMS_POS) {
            val state = runCatching { getState.invoke(t, pos) }.getOrNull() ?: continue
            val raw = runCatching {
                state.javaClass.methods.firstOrNull { it.name == "getPressure" && it.parameterCount == 0 }
                    ?.invoke(state) as? Float
            }.getOrNull() ?: continue
            // 厂商无效值：Float.MIN_VALUE / 0 / 超物理上限（637.5 kPa）
            if (raw.isNaN() || raw <= 1e-4f || raw >= 637.5f) continue
            out[index] = raw.toInt()
            any = true
        }
        return if (any) out.toList() else null
    }

    var dockOpened360 = false
        private set

    fun set360(on: Boolean, fromDock: Boolean = false): Boolean {
        val f = function
        if (f == null) {
            is360On = on
            return true
        }
        val v = if (on) 1 else 0
        val ok = setTwoArg(f, FUNC_360, v) || callBool(findMethod(f, "setFunctionValue", 3), f, FUNC_360, ZONE_GLOBAL, v)
        if (ok) {
            is360On = on
            dockOpened360 = on && fromDock
        }
        recordWrite(ok, if (ok) null else "FUNC_360(${String.format("0x%08X", FUNC_360)}) 写入失败")
        return ok
    }

    fun toggle360(): Boolean = set360(!is360On)

    fun select360View(view: Int): Boolean {
        if (view < 0) return false
        val f = function ?: return true
        val ok = setTwoArg(f, FUNC_360_VIEW, view) || callBool(findMethod(f, "setFunctionValue", 3), f, FUNC_360_VIEW, ZONE_GLOBAL, view)
        recordWrite(ok, if (ok) null else "FUNC_360_VIEW 写入失败")
        return ok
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
        if (setTwoArg(f, DRIVE_MODE_FUNC, mode)) {
            recordWrite(true)
            return true
        }
        for (zone in intArrayOf(2, 1)) {
            if (callBool(findMethod(f, "setFunctionValue", 3), f, DRIVE_MODE_FUNC, zone, mode)) {
                recordWrite(true)
                return true
            }
        }
        recordWrite(false, "驾驶模式写入失败")
        return false
    }

    // ------------------------------------------------------------------ 发动机启停（ISS）

    /** 读一次启停原始值（0/1），车控不可用返回 null。 */
    fun readIssRaw(): Int? {
        if (!isReal) return null
        val f = function ?: return null
        return runCatching {
            findMethod(f, "getFunctionValue", 1)?.invoke(f, FUNC_ISS) as? Number
        }.getOrNull()?.toInt() ?: runCatching {
            findMethod(f, "getFunctionValue", 2)?.invoke(f, FUNC_ISS, 0) as? Number
        }.getOrNull()?.toInt()
    }

    /** 读一次启停状态（车控通道未就绪时如实返回，不伪造）。 */
    fun readIssState(): String = when (readIssRaw()) {
        0 -> "启停已关闭"
        1 -> "启停开着（或信号缺失默认值）"
        null -> if (!isReal) "车控通道未就绪（模拟器）" else "启停状态读不到"
        else -> "启停状态读不到"
    }

    /** 读取空调电源原始值（1=开；读不到返回 null），供自动内外循环联动使用（实车待验证）。 */
    fun readAcPowerRaw(): Int? {
        if (!isReal) return null
        val f = function ?: return null
        return runCatching {
            findMethod(f, "getFunctionValue", 1)?.invoke(f, POWER) as? Number
        }.getOrNull()?.toInt() ?: runCatching {
            findMethod(f, "getFunctionValue", 2)?.invoke(f, POWER, ZONE_GLOBAL) as? Number
        }.getOrNull()?.toInt()
    }

    /** 写入内外循环（true=内循环，false=外循环），供自动内外循环联动使用（实车待验证）。 */
    fun setRecirculation(inner: Boolean): Boolean {
        val f = function ?: return false
        val value = if (inner) CIRC_INNER else CIRC_OUTSIDE
        val ok = setInt(f, CIRCULATION, ZONE_GLOBAL, value)
        recordWrite(ok, if (ok) null else "自动内外循环写入失败")
        return ok
    }

    /** 语音键启停开关：读取当前状态后取反写入。 */
    fun toggleIss(onResult: (Boolean, String) -> Unit) {
        if (!isReal || function == null) {
            onResult(false, "车控通道未就绪（模拟器无法切换启停）")
            return
        }
        val raw = readIssRaw()
        if (raw == null) {
            onResult(false, "启停状态读不到")
            return
        }
        setIssEnabled(raw == 0, onResult)
    }

    /** 写一次启停（两参 setFunctionValue(func, 0/1)，文档口径）；结果回调在调用线程返回。 */
    fun setIssEnabled(on: Boolean, onResult: (Boolean, String) -> Unit) {
        val f = function
        if (f == null) {
            recordWrite(false, "车控通道未就绪")
            onResult(false, "车控通道未就绪（模拟器无法写入启停）")
            return
        }
        val value = if (on) 1 else 0
        val ok = setTwoArg(f, FUNC_ISS, value) || callBool(findMethod(f, "setFunctionValue", 3), f, FUNC_ISS, 0, value)
        recordWrite(ok, if (ok) null else "启停写入失败")
        if (ok) onResult(true, if (on) "已开启启停" else "已关闭启停") else onResult(false, "启停写入失败（车控拒绝或固件不支持）")
    }

    private fun fanRaw(level: Int): Int = if (level <= 0) 0 else FAN_SPEED + level.coerceIn(1, 7)

    private fun setInt(target: Any, func: Int, zone: Int, value: Int): Boolean {
        if (callBool(findMethod(target, "setFunctionValue", 3), target, func, zone, value)) return true
        return callBool(findMethod(target, "setFunctionValue", 2), target, func, value)
    }

    private fun setFloat(target: Any, func: Int, zone: Int, value: Float): Boolean =
        callBool(findMethod(target, "setCustomizeFunctionValue", 3), target, func, zone, value)

    private fun setDefrost(target: Any, func: Int, on: Boolean): Boolean {
        val value = if (on) 1 else 0
        if (setTwoArg(target, func, value)) return true
        for (zone in intArrayOf(2, 1, 0)) {
            if (callBool(findMethod(target, "setFunctionValue", 3), target, func, zone, value)) return true
        }
        return false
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
    private const val FUNC_ISS = 537002240 // IVehicle.SETTING_FUNC_ENGINE_STOP_START = 0x20020100
    private const val DRIVE_MODE_FUNC = 570491136
    private const val ZONE_DRIVER = 1
    private const val ZONE_PASSENGER = 4
    private const val ZONE_GLOBAL = 1

    /** TPMS 位置 → 卡片刻度顺序（左前 / 右前 / 左后 / 右后）。 */
    private val TPMS_POS = mapOf(1 to 0, 3 to 1, 2 to 2, 4 to 3)
}
