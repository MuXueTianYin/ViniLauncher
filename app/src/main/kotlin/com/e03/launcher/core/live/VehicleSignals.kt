package com.e03.launcher.core.live

import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/**
 * 实车车控信号读取（与君君/车速事件同源：`CarSignalManager` via AdaptAPI `SensorImpl.mCarSignalManager`）。
 *
 * | 用途 | getter | SignalId |
 * |------|--------|----------|
 * | 仪表车速 | getVehSpdIndcdVal | 29535 |
 * | 左/右转向指示 | getCtraIndcnLe / getCtraIndcnRi | 28720 / 28721 |
 * | 转向综合状态 | getIndcrTurnSts1WdSts | 29228（0/1/2/3 → 关/左/右/双闪） |
 * | 车门 | getDoorDrvrSts 等 | 29207/29211/29206/29210 |
 * | 泊车辅助/雷达 | getIndcnOfParkAssiSts | 29225 |
 *
 * 读不到时返回空态（车速 0、转向 off、车门关、雷达关），不伪造、不回退 GPS/模拟。
 */
object VehicleSignals {
    data class Snapshot(
        val speedKmh: Int = 0,
        val turnLamp: String = "off",
        val doorOpen: Boolean = false,
        val parkAssist: Boolean = false,
        val available: Boolean = false,
    )

    @Volatile
    private var probed = false

    fun snapshot(): Snapshot {
        val mgr = carSignalManager() ?: return Snapshot()
        if (!probed) {
            probed = true
            Logx.i(
                LogTags.CAM360,
                "360 实车信号探测",
                "VehSpdIndcdVal" to signalInt(mgr, "getVehSpdIndcdVal"),
                "CtraIndcnLe" to signalInt(mgr, "getCtraIndcnLe"),
                "CtraIndcnRi" to signalInt(mgr, "getCtraIndcnRi"),
                "IndcrTurnSts" to signalInt(mgr, "getIndcrTurnSts1WdSts"),
                "DoorDrvr" to signalInt(mgr, "getDoorDrvrSts"),
                "DoorPass" to signalInt(mgr, "getDoorPassSts"),
                "ParkAssi" to signalInt(mgr, "getIndcnOfParkAssiSts"),
            )
        }
        return Snapshot(
            speedKmh = readSpeed(mgr),
            turnLamp = readTurnLamp(mgr),
            doorOpen = readDoorOpen(mgr),
            parkAssist = (signalInt(mgr, "getIndcnOfParkAssiSts") ?: 0) != 0,
            available = true,
        )
    }

    private fun readSpeed(mgr: Any): Int {
        val raw = signalInt(mgr, "getVehSpdIndcdVal") ?: return 0
        // 仪表指示车速一般为整型 km/h；异常大值按 0.1 分辨率兜底
        return when {
            raw in 0..400 -> raw
            raw in 401..4000 -> raw / 10
            else -> 0
        }
    }

    private fun readTurnLamp(mgr: Any): String {
        val left = (signalInt(mgr, "getCtraIndcnLe") ?: 0) != 0
        val right = (signalInt(mgr, "getCtraIndcnRi") ?: 0) != 0
        when {
            left && right -> return "hazard"
            left -> return "left"
            right -> return "right"
        }
        // 综合状态字：常见 0=关 1=左 2=右 3=双闪（车速事件/原车枚举口径）
        return when (signalInt(mgr, "getIndcrTurnSts1WdSts") ?: 0) {
            1 -> "left"
            2 -> "right"
            3 -> "hazard"
            else -> "off"
        }
    }

    private fun readDoorOpen(mgr: Any): Boolean {
        val doors = arrayOf(
            "getDoorDrvrSts",
            "getDoorPassSts",
            "getDoorDrvrReSts",
            "getDoorPassReSts",
        )
        return doors.any { (signalInt(mgr, it) ?: 0) != 0 }
    }

    private fun carSignalManager(): Any? = runCatching {
        val impl = Class.forName("com.ecarx.xui.adaptapi.car.sensor.SensorImpl")
        val field = impl.getDeclaredField("mCarSignalManager").apply { isAccessible = true }
        field.get(null)
    }.getOrNull()

    private fun signalInt(manager: Any, method: String): Int? = runCatching {
        (manager.javaClass.methods.firstOrNull { it.name == method && it.parameterCount == 0 }
            ?.invoke(manager) as? Number)?.toInt()
    }.getOrNull()
}
