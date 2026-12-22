package com.e03.launcher.core

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

data class TripRecord(
    val id: Long,
    val startAt: Long,
    val endAt: Long,
    val km: Double,
    val minutes: Int,
    val avgSpeedKmh: Double,
    val fuelLiters: Double,
    val avgFuelL100: Double,
    val costYuan: Double,
)

data class FuelRecord(
    val id: Long,
    val at: Long,
    val odometerKm: Int?,
    val liters: Double,
    val price: Double,
    val totalYuan: Double,
    val grade: String = "95",
    val note: String = "",
)

data class MonthSummary(
    val monthKey: String,
    val count: Int,
    val km: Double,
    val minutes: Int,
    val fuelLiters: Double,
    val costYuan: Double,
) {
    val avgFuelL100: Double get() = if (km > 0.1) fuelLiters / km * 100.0 else 0.0
    val avgCostPerKm: Double get() = if (km > 0.1) costYuan / km else 0.0
    val avgSpeedKmh: Double get() = if (minutes > 0) km / (minutes / 60.0) else 0.0
}

/** 账本输入信号：由上层把车机信号映射进来，缺失项为 null（纯 Kotlin，便于 JVM 单测）。 */
data class TripSignals(
    val odometerKm: Int? = null,
    val speedKmh: Int? = null,
    val ready: Boolean? = null,
    val tripKm: Double? = null,
    val tripFuelConsumption: Double? = null,
    val tripDurationMs: Double? = null,
    val fuelLiters: Float? = null,
    val avgFuelConsumption: Double? = null,
)

/**
 * 行程/加油账本（v0.26.0）：自动入账算法按参考 App（LynkDesk 1.0.1432）字节码逐条核对后的口径移植——
 * READY 且移动（总里程增长 / 小计里程增长 >= 1m / 车速 > 3）开始行程；
 * 连续 10 分钟没动或熄火 30 秒后自动入账；90 秒冷却；里程两来源差 > 1.5km 取较大者；
 * 仪表小计时长与墙上时钟差 > 3 分钟时以仪表为准；油量优先小计油耗，其次油位差，再次怠速，最后按平均油耗估算。
 * 纯 Kotlin（无 Android 依赖），持久化交给 [toJson] / [fromJson]。
 */
class TripLedger {
    val trips = mutableListOf<TripRecord>()
    val fuels = mutableListOf<FuelRecord>()
    var lastOdo = -1; private set
    var lastTripKm = -1.0; private set
    var lastFinishAt = 0L; private set
    var lastSaveAt = 0L; private set
    var activeStartAt = 0L; private set
    var activeLastMoveAt = 0L; private set
    var activeUnreadyAt = 0L; private set
    var activeStartOdo = -1; private set
    var activeStartFuel: Float? = null; private set
    var activeStartTripKm = -1.0; private set
    var activeMaxTripKm = -1.0; private set
    var activeStartTripFuel = -1.0; private set
    var activeMaxTripFuel = -1.0; private set
    var activeStartTripDurMs = -1.0; private set
    var activeMaxTripDurMs = -1.0; private set
    var activePrice95 = DEFAULT_PRICE; private set
    private var pending = false

    /** 喂入一帧车辆信号；返回 true 表示活动行程有变化需持久化。 */
    fun onSnapshot(info: TripSignals, now: Long): Boolean {
        val odo = info.odometerKm?.takeIf { it > 0 }
        val speed = info.speedKmh ?: 0
        val ready = info.ready !== false
        val tripKm = finiteOrNull(info.tripKm)
        val tripFuel = finiteOrNull(info.tripFuelConsumption)
        val tripDurMs = finiteOrNull(info.tripDurationMs)
        val odoGrew = odo != null && lastOdo > 0 && odo > lastOdo
        val tripGrew = tripKm != null && lastTripKm >= 0.0 && tripKm - lastTripKm >= MOVE_KM_STEP
        val moved = odoGrew || tripGrew || speed > 3
        val cooledDown = lastFinishAt <= 0L || now - lastFinishAt >= FINISH_COOLDOWN_MS
        if (activeStartAt <= 0L) {
            if (ready && moved && cooledDown) {
                activeStartAt = now
                activeStartOdo = odo ?: -1
                activeStartFuel = info.fuelLiters
                activeStartTripKm = tripKm ?: -1.0
                activeMaxTripKm = activeStartTripKm
                activeStartTripFuel = tripFuel ?: -1.0
                activeMaxTripFuel = activeStartTripFuel
                activeStartTripDurMs = tripDurMs ?: -1.0
                activeMaxTripDurMs = activeStartTripDurMs
                activeLastMoveAt = now
                activeUnreadyAt = 0L
                // 油价优先用最近一次实车加油记录，否则默认 95# 标价（估算，非伪造油量）
                activePrice95 = fuels.maxByOrNull { it.at }?.price?.takeIf { it > 0.0 } ?: DEFAULT_PRICE
                saveActive(now)
            }
        } else {
            if (tripKm != null) {
                if (activeMaxTripKm < 0.0) activeMaxTripKm = tripKm
                if (tripKm > activeMaxTripKm) activeMaxTripKm = tripKm
                if (activeStartTripKm < 0.0) activeStartTripKm = tripKm
            }
            if (tripFuel != null) {
                if (activeMaxTripFuel < 0.0) activeMaxTripFuel = tripFuel
                if (tripFuel > activeMaxTripFuel) activeMaxTripFuel = tripFuel
                if (activeStartTripFuel < 0.0) activeStartTripFuel = tripFuel
            }
            if (tripDurMs != null) {
                if (activeMaxTripDurMs < 0.0) activeMaxTripDurMs = tripDurMs
                if (tripDurMs > activeMaxTripDurMs) activeMaxTripDurMs = tripDurMs
                if (activeStartTripDurMs < 0.0) activeStartTripDurMs = tripDurMs
            }
            if (moved) activeLastMoveAt = now
            if (ready) {
                activeUnreadyAt = 0L
            } else if (activeUnreadyAt <= 0L) {
                activeUnreadyAt = now
                saveActive(now)
            }
            val standMs = now - activeLastMoveAt
            val unreadyMs = if (activeUnreadyAt > 0L) now - activeUnreadyAt else 0L
            val unready = unreadyMs >= UNREADY_FINISH_MS
            val idle = standMs >= IDLE_FINISH_MS
            if (!unready && !idle) {
                if (now - lastSaveAt >= SAVE_INTERVAL_MS) saveActive(now)
                lastOdo = odo ?: lastOdo
                lastTripKm = tripKm ?: lastTripKm
                return consumePending()
            }
            finishActive(now, info, if (unready) REASON_UNREADY else REASON_IDLE)
        }
        lastOdo = odo ?: lastOdo
        lastTripKm = tripKm ?: lastTripKm
        return consumePending()
    }

    private fun consumePending(): Boolean {
        val out = pending
        pending = false
        return out
    }

    private fun saveActive(now: Long) {
        lastSaveAt = now
        pending = true
    }

    private fun finiteOrNull(v: Double?): Double? =
        v?.takeIf { it >= 0.0 && !it.isInfinite() && !it.isNaN() }

    /** 活动行程实时里程：优先仪表小计里程，其次总里程差（里程未刷新时不重复计）。 */
    fun activeDistanceKm(odoNow: Int?): Double {
        val kmTrip = if (activeStartTripKm >= 0.0 && activeMaxTripKm >= activeStartTripKm) {
            activeMaxTripKm - activeStartTripKm
        } else {
            -1.0
        }
        val liveOdo = odoNow?.takeIf { it > 0 }
        val endOdo = liveOdo ?: lastOdo.takeIf { it > 0 }
        val odoStale = liveOdo == null && endOdo != null && endOdo == activeStartOdo
        val kmOdo = if (endOdo != null && activeStartOdo > 0 && !odoStale) {
            max(endOdo - activeStartOdo, 0).toDouble()
        } else {
            -1.0
        }
        return when {
            kmTrip >= TRIP_KM_STEP -> kmTrip
            kmOdo > 0 -> kmOdo
            else -> 0.0
        }
    }

    /**
     * 进行中行程快照。费用按与 [finishActive] 相同优先级估算（小计油耗 → 平均油耗×里程），
     * UI 须标注「约」；无活动行程返回 null。
     */
    fun currentTrip(now: Long = System.currentTimeMillis()): TripRecord? {
        if (activeStartAt <= 0L) return null
        val km = activeDistanceKm(lastOdo)
        val fuel = estimateActiveFuelLiters(km)
        val minutes = max(((now - activeStartAt) / 60000L).toInt(), 0)
        return TripRecord(
            id = activeStartAt,
            startAt = activeStartAt,
            endAt = now,
            km = km,
            minutes = minutes,
            avgSpeedKmh = if (minutes > 0) km / (minutes / 60.0) else 0.0,
            fuelLiters = fuel,
            avgFuelL100 = if (km > 0.1) fuel / km * 100.0 else 0.0,
            costYuan = activePrice95 * fuel,
        )
    }

    /** 进行中油耗估算：有仪表小计油耗差则用其，否则按 [DEFAULT_AVG_FUEL]×里程（与入账兜底一致）。 */
    private fun estimateActiveFuelLiters(km: Double): Double {
        val fuelTrip = if (activeStartTripFuel >= 0.0 && activeMaxTripFuel >= activeStartTripFuel) {
            activeMaxTripFuel - activeStartTripFuel
        } else {
            -1.0
        }
        return when {
            fuelTrip >= TRIP_KM_STEP -> fuelTrip
            km >= MIN_TRIP_KM -> km * DEFAULT_AVG_FUEL / 100.0
            else -> 0.0
        }
    }

    fun finishActive(now: Long, info: TripSignals, reason: String) {
        if (activeStartAt <= 0L) return
        val kmTrip = if (activeStartTripKm >= 0.0 && activeMaxTripKm >= activeStartTripKm) {
            activeMaxTripKm - activeStartTripKm
        } else {
            -1.0
        }
        val liveOdo = info.odometerKm?.takeIf { it > 0 }
        val endOdo = liveOdo ?: lastOdo.takeIf { it > 0 }
        val odoStale = liveOdo == null && endOdo != null && endOdo == activeStartOdo
        val kmOdo = if (endOdo != null && activeStartOdo > 0 && !odoStale) {
            max(endOdo - activeStartOdo, 0).toDouble()
        } else {
            -1.0
        }
        val km = when {
            kmTrip < TRIP_KM_STEP -> if (kmOdo > 0) kmOdo else 0.0
            kmOdo < 0 -> kmTrip
            abs(kmTrip - kmOdo) > DISCREPANCY_KM -> max(kmTrip, kmOdo)
            else -> kmTrip
        }
        val candidate = when (reason) {
            REASON_IDLE -> activeLastMoveAt
            REASON_UNREADY -> activeUnreadyAt
            else -> now
        }
        val endAt = if ((reason == REASON_IDLE || reason == REASON_UNREADY) && candidate in (activeStartAt + 1)..now) {
            candidate
        } else {
            now
        }
        val wallMinutes = max(((endAt - activeStartAt) / 60000L).toInt(), 0)
        val carMinutes = if (activeStartTripDurMs >= 0.0 && activeMaxTripDurMs >= activeStartTripDurMs) {
            ((activeMaxTripDurMs - activeStartTripDurMs) / 60000.0).toInt()
        } else {
            -1
        }
        var minutes = wallMinutes
        var settledEndAt = endAt
        if (carMinutes in 1..MAX_TRIP_MINUTES && abs(wallMinutes - carMinutes) > TIME_DISCREPANCY_MIN) {
            minutes = carMinutes
            settledEndAt = (activeStartAt + carMinutes * 60000L).coerceIn(activeStartAt, now)
        }
        val fuelTrip = if (activeStartTripFuel >= 0.0 && activeMaxTripFuel >= activeStartTripFuel) {
            activeMaxTripFuel - activeStartTripFuel
        } else {
            -1.0
        }
        val fuelLevel = if (activeStartFuel != null && info.fuelLiters != null) {
            max(activeStartFuel!! - info.fuelLiters, 0f).toDouble()
        } else {
            -1.0
        }
        val avg = info.avgFuelConsumption?.takeIf { it > 0.0 } ?: DEFAULT_AVG_FUEL
        val idleMinutes = if (reason == REASON_IDLE && km < IDLE_FUEL_MAX_KM) minutes else 0
        val idleFuel = idleMinutes / 60.0 * IDLE_LPH
        val fuel = when {
            fuelTrip >= TRIP_KM_STEP && idleFuel > fuelTrip -> idleFuel
            fuelTrip >= TRIP_KM_STEP -> fuelTrip
            fuelLevel >= 0.8 && km >= 10.0 -> fuelLevel
            idleFuel > TRIP_KM_STEP -> idleFuel
            else -> km * avg / 100.0
        }
        val cost = activePrice95 * fuel
        if (km >= MIN_TRIP_KM && minutes >= 1) {
            val avgSpeed = if (minutes > 0) km / (minutes / 60.0) else 0.0
            val avgFuelL100 = if (km > 0.1) fuel / km * 100.0 else 0.0
            trips.add(
                TripRecord(
                    id = activeStartAt,
                    startAt = activeStartAt,
                    endAt = settledEndAt,
                    km = km,
                    minutes = minutes,
                    avgSpeedKmh = avgSpeed,
                    fuelLiters = fuel,
                    avgFuelL100 = avgFuelL100,
                    costYuan = cost,
                ),
            )
            while (trips.size > MAX_TRIPS) trips.removeAt(0)
        }
        clearActiveLocked(now)
        saveActive(now)
    }

    private fun clearActiveLocked(now: Long) {
        activeStartAt = 0L
        activeStartOdo = -1
        activeStartFuel = null
        activeLastMoveAt = 0L
        activeStartTripKm = -1.0
        activeMaxTripKm = -1.0
        activeStartTripFuel = -1.0
        activeMaxTripFuel = -1.0
        activeStartTripDurMs = -1.0
        activeMaxTripDurMs = -1.0
        activeUnreadyAt = 0L
        lastFinishAt = now
    }

    fun addFuel(record: FuelRecord) {
        fuels.add(record)
        while (fuels.size > MAX_FUELS) fuels.removeAt(0)
    }

    fun deleteTrip(id: Long): Boolean = trips.removeAll { it.id == id }

    fun deleteFuel(id: Long): Boolean = fuels.removeAll { it.id == id }

    fun allTrips(): List<TripRecord> = trips.sortedByDescending { it.endAt }

    fun recentTrips(limit: Int = 4): List<TripRecord> = trips.sortedByDescending { it.endAt }.take(limit)

    fun allFuels(): List<FuelRecord> = fuels.sortedByDescending { it.at }

    fun monthSummary(monthKey: String): MonthSummary {
        var count = 0
        var km = 0.0
        var minutes = 0
        var fuel = 0.0
        var cost = 0.0
        for (t in trips) {
            if (monthKeyOf(t.startAt) != monthKey) continue
            count++
            km += t.km
            minutes += t.minutes
            fuel += t.fuelLiters
            cost += t.costYuan
        }
        return MonthSummary(monthKey, count, km, minutes, fuel, cost)
    }

    /** 返回 (加油次数, 总升数, 总金额)。 */
    fun monthFuelSummary(monthKey: String): Triple<Int, Double, Double> {
        var count = 0
        var liters = 0.0
        var yuan = 0.0
        for (f in fuels) {
            if (monthKeyOf(f.at) != monthKey) continue
            count++
            liters += f.liters
            yuan += f.totalYuan
        }
        return Triple(count, liters, yuan)
    }

    /** 进行中的行程是否属于该清空范围（monthKey = null 表示全部）。 */
    fun activeInScope(monthKey: String?): Boolean =
        activeStartAt > 0L && (monthKey == null || monthKeyOf(activeStartAt) == monthKey)

    /** 清空行程（monthKey = null 清全部）；范围内有进行中行程时一并放弃。返回删除条数。 */
    fun clearTrips(monthKey: String?, now: Long = System.currentTimeMillis()): Int {
        val before = trips.size
        if (monthKey == null) {
            trips.clear()
        } else {
            trips.removeAll { monthKeyOf(it.startAt) == monthKey }
        }
        if (activeInScope(monthKey)) {
            clearActiveLocked(now)
            saveActive(now)
        }
        pending = false
        return before - trips.size
    }

    /** 清空加油记录（monthKey = null 清全部）。返回删除条数。 */
    fun clearFuels(monthKey: String?): Int {
        val before = fuels.size
        if (monthKey == null) {
            fuels.clear()
        } else {
            fuels.removeAll { monthKeyOf(it.at) == monthKey }
        }
        return before - fuels.size
    }

    // ------------------------------------------------------------------ 持久化

    fun toJson(): String {
        val root = linkedMapOf<String, Any?>()
        root["trips"] = trips.map {
            linkedMapOf<String, Any?>(
                "id" to it.id, "startAt" to it.startAt, "endAt" to it.endAt, "km" to it.km,
                "minutes" to it.minutes, "avgSpeed" to it.avgSpeedKmh, "fuel" to it.fuelLiters,
                "avgFuel" to it.avgFuelL100, "cost" to it.costYuan,
            )
        }
        root["fuels"] = fuels.map {
            linkedMapOf<String, Any?>(
                "id" to it.id, "at" to it.at, "odo" to (it.odometerKm ?: -1), "liters" to it.liters,
                "price" to it.price, "total" to it.totalYuan, "grade" to it.grade, "note" to it.note,
            )
        }
        if (activeStartAt > 0L) {
            root["active"] = linkedMapOf<String, Any?>(
                "start" to activeStartAt, "move" to activeLastMoveAt, "unready" to activeUnreadyAt,
                "odo" to activeStartOdo, "fuel" to (activeStartFuel ?: -1f), "price" to activePrice95,
                "tripKm" to activeStartTripKm, "maxTripKm" to activeMaxTripKm,
                "tripFuel" to activeStartTripFuel, "maxTripFuel" to activeMaxTripFuel,
                "tripDur" to activeStartTripDurMs, "maxTripDur" to activeMaxTripDurMs,
            )
        }
        root["lastFinish"] = lastFinishAt
        root["lastOdo"] = lastOdo
        root["lastTripKm"] = lastTripKm
        root["lastSave"] = lastSaveAt
        return JsonLite.write(root)
    }

    companion object {
        const val DEFAULT_PRICE = 8.52
        const val DEFAULT_AVG_FUEL = 7.5
        const val DISCREPANCY_KM = 1.5
        const val FINISH_COOLDOWN_MS = 90000L
        const val IDLE_FINISH_MS = 600000L
        const val IDLE_FUEL_MAX_KM = 5.0
        const val IDLE_LPH = 0.7
        const val MAX_FUELS = 200
        const val MAX_TRIPS = 300
        const val MAX_TRIP_MINUTES = 1440
        const val MIN_TRIP_KM = 0.1
        const val MOVE_KM_STEP = 0.001
        const val SAVE_INTERVAL_MS = 5000L
        const val TIME_DISCREPANCY_MIN = 3
        const val TRIP_KM_STEP = 0.02
        const val UNREADY_FINISH_MS = 30000L
        const val REASON_IDLE = "长时间没动"
        const val REASON_UNREADY = "熄火"

        fun monthKeyOf(at: Long): String = SimpleDateFormat("yyyy-MM", Locale.CHINA).format(Date(at))

        fun currentMonthKey(now: Long = System.currentTimeMillis()): String = monthKeyOf(now)

        fun fromJson(text: String?): TripLedger {
            val ledger = TripLedger()
            if (text.isNullOrBlank()) return ledger
            @Suppress("UNCHECKED_CAST")
            val root = JsonLite.parseObject(text) ?: return ledger
            for (m in maps(root["trips"])) {
                ledger.trips.add(
                    TripRecord(
                        id = JsonLite.long(m, "id"),
                        startAt = JsonLite.long(m, "startAt"),
                        endAt = JsonLite.long(m, "endAt"),
                        km = JsonLite.double(m, "km"),
                        minutes = JsonLite.int(m, "minutes"),
                        avgSpeedKmh = JsonLite.double(m, "avgSpeed"),
                        fuelLiters = JsonLite.double(m, "fuel"),
                        avgFuelL100 = JsonLite.double(m, "avgFuel"),
                        costYuan = JsonLite.double(m, "cost"),
                    ),
                )
            }
            for (m in maps(root["fuels"])) {
                val odo = JsonLite.int(m, "odo", -1)
                ledger.fuels.add(
                    FuelRecord(
                        id = JsonLite.long(m, "id"),
                        at = JsonLite.long(m, "at"),
                        odometerKm = if (odo > 0) odo else null,
                        liters = JsonLite.double(m, "liters"),
                        price = JsonLite.double(m, "price"),
                        totalYuan = JsonLite.double(m, "total"),
                        grade = JsonLite.str(m, "grade", "95"),
                        note = JsonLite.str(m, "note"),
                    ),
                )
            }
            val active = root["active"] as? Map<String, Any?>
            if (active != null) {
                ledger.activeStartAt = JsonLite.long(active, "start")
                ledger.activeLastMoveAt = JsonLite.long(active, "move")
                ledger.activeUnreadyAt = JsonLite.long(active, "unready")
                ledger.activeStartOdo = JsonLite.int(active, "odo", -1)
                val startFuel = JsonLite.double(active, "fuel", -1.0).toFloat()
                ledger.activeStartFuel = if (startFuel >= 0f) startFuel else null
                ledger.activePrice95 = JsonLite.double(active, "price", DEFAULT_PRICE)
                ledger.activeStartTripKm = JsonLite.double(active, "tripKm", -1.0)
                ledger.activeMaxTripKm = JsonLite.double(active, "maxTripKm", -1.0)
                ledger.activeStartTripFuel = JsonLite.double(active, "tripFuel", -1.0)
                ledger.activeMaxTripFuel = JsonLite.double(active, "maxTripFuel", -1.0)
                ledger.activeStartTripDurMs = JsonLite.double(active, "tripDur", -1.0)
                ledger.activeMaxTripDurMs = JsonLite.double(active, "maxTripDur", -1.0)
            }
            ledger.lastFinishAt = JsonLite.long(root, "lastFinish")
            ledger.lastOdo = JsonLite.int(root, "lastOdo", -1)
            ledger.lastTripKm = JsonLite.double(root, "lastTripKm", -1.0)
            ledger.lastSaveAt = JsonLite.long(root, "lastSave")
            return ledger
        }

        @Suppress("UNCHECKED_CAST")
        private fun maps(value: Any?): List<Map<String, Any?>> =
            (value as? List<*>)?.mapNotNull { it as? Map<String, Any?> } ?: emptyList()
    }
}
