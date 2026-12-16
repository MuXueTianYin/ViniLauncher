package com.e03.launcher.core.live

import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.lang.reflect.Method

/** 原车 360 环影决策：挂 R / R→D / D / N/P / 雷达边沿 / 车速触发 / 转向灯触发；纯 Kotlin，可单测。 */
object Camera360Policy {
    data class Input(
        val masterEnabled: Boolean,
        val gear: Char?,
        val prevGear: Char?,
        val radarActive: Boolean,
        val reverseView: Int,
        val rdView: Int,
        val dView: Int,
        val npClose: Boolean,
        val radarOpen: Boolean,
        val delayMs: Int,
        val alreadyOpen: Boolean = false,
        val speedKmh: Int = 0,
        val prevSpeedKmh: Int = 0,
        val speedTrigger: Boolean = false,
        val speedTriggerKmh: Int = 15,
        val turnLamp: String = "off",
        val prevTurnLamp: String = "off",
        val turnLampTrigger: Boolean = false,
    )

    sealed class Action {
        data class OpenAndView(val view: Int, val delayMs: Int, val reason: String) : Action()
        object OpenOnly : Action()
        object Close : Action()
        data class View(val view: Int, val delayMs: Int) : Action()
    }

    fun decide(input: Input): List<Action> {
        if (!input.masterEnabled) return emptyList()
        val gear = input.gear ?: return emptyList()
        val prev = input.prevGear
        val gearAction: Action? = when {
            gear == 'R' && prev != 'R' && input.reverseView >= 0 ->
                Action.OpenAndView(input.reverseView, input.delayMs, "挂入倒挡")
            gear == 'D' && prev == 'R' && input.rdView >= 0 ->
                Action.OpenAndView(input.rdView, input.delayMs, "倒挡切前进挡")
            gear == 'D' && prev in listOf('P', 'N', null) && input.dView >= 0 ->
                Action.OpenAndView(input.dView, input.delayMs, "进入前进挡")
            gear in listOf('N', 'P') && input.npClose && prev != gear -> Action.Close
            else -> null
        }
        if (gearAction != null) return listOf(gearAction)
        if (!input.alreadyOpen) {
            // 车速事件（参考车速事件 1.5）：从阈值以上减速至阈值及以下时打开 360
            if (input.speedTrigger && input.prevSpeedKmh > input.speedTriggerKmh &&
                input.speedKmh in 1..input.speedTriggerKmh
            ) {
                return listOf(openWithDefaultView(input, "减速至阈值"))
            }
            // 转向灯事件：拨下左/右转向灯（边沿）时打开 360
            if (input.turnLampTrigger && input.turnLamp != "off" && input.turnLamp != input.prevTurnLamp) {
                return listOf(openWithDefaultView(input, "转向灯"))
            }
        }
        return if (input.radarActive && input.radarOpen && !input.alreadyOpen) listOf(Action.OpenOnly) else emptyList()
    }

    private fun openWithDefaultView(input: Input, reason: String): Action =
        if (input.dView >= 0) Action.OpenAndView(input.dView, input.delayMs, reason) else Action.OpenOnly

    fun gearFromSignal(raw: Int?): Char? = when (raw) {
        1 -> 'D'
        2 -> 'R'
        3 -> 'N'
        0, 4 -> 'P'
        else -> null
    }

    fun gearFromText(text: String?): Char? = text?.trim()?.firstOrNull()?.uppercaseChar()?.takeIf { it in "DRNP" }

    class Deduper {
        private var lastKey: String? = null
        fun accept(input: Input): Boolean {
            val key = "${input.masterEnabled}|${input.gear}|${input.radarActive}|${input.speedKmh}|${input.turnLamp}"
            if (key == lastKey) return false
            lastKey = key
            return true
        }
        fun reset() { lastKey = null }
    }
}

/** 360 联动执行端：设置变化/模拟挡位/模拟雷达/车速/转向灯均走同一策略与去重。 */
object Camera360Link {
    private var started = false
    private var prefs: Prefs? = null
    private var app: Context? = null
    private var lastGear: Char? = null
    private var lastRadar = false
    private var lastSpeed = 0
    private var lastTurnLamp = "off"
    private var simSpeed: Int? = null
    private var simTurnLamp = "off"
    private var lastOverSpeedAlertAt = 0L
    private var radarCloseRunnable: Runnable? = null
    private var locationManager: LocationManager? = null
    private var signalManager: Any? = null
    private val deduper = Camera360Policy.Deduper()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val poll = object : Runnable {
        override fun run() {
            if (!started) return
            var prevGear = lastGear
            var prevSpeed = lastSpeed
            var prevTurn = lastTurnLamp
            var changed = false
            val gear = readRealGear()
            if (gear != null && gear != lastGear) {
                prevGear = lastGear
                lastGear = gear
                deduper.reset()
                changed = true
            }
            val speed = readCurrentSpeed()
            if (speed != lastSpeed) {
                prevSpeed = lastSpeed
                lastSpeed = speed
                changed = true
            }
            if (simTurnLamp != lastTurnLamp) {
                prevTurn = lastTurnLamp
                lastTurnLamp = simTurnLamp
                changed = true
            }
            if (changed) evaluate(prevGear, prevSpeed, prevTurn)
            checkOverSpeed()
            main.postDelayed(this, 1000L)
        }
    }

    fun start(context: Context, prefs: Prefs) {
        app = context.applicationContext
        this.prefs = prefs
        if (started) return
        started = true
        resolveSignalManager()
        val gear = readRealGear() ?: Camera360Policy.gearFromText(prefs.camera360SimGear) ?: 'P'
        lastGear = gear
        lastRadar = prefs.camera360SimRadar
        lastTurnLamp = prefs.camera360SimTurnLamp
        simTurnLamp = lastTurnLamp
        simSpeed = prefs.camera360SimSpeedKmh.takeIf { it >= 0 }
        lastSpeed = readCurrentSpeed()
        evaluate()
        main.postDelayed(poll, 1000L)
    }

    fun stop() {
        started = false
        main.removeCallbacks(poll)
        cancelRadarClose()
        deduper.reset()
    }

    fun refresh() {
        deduper.reset()
        evaluate()
    }

    fun simulateGear(gear: String) {
        if (signalManager != null) return
        val g = Camera360Policy.gearFromText(gear) ?: return
        if (g == lastGear) return
        val prev = lastGear
        lastGear = g
        deduper.reset()
        evaluate(prevGear = prev)
    }

    private fun resolveSignalManager() {
        if (signalManager != null) return
        val ctx = app ?: return
        val factories = listOf("getInstance", "create", "getCarSignalManager", "createSignalManager", "get", "newInstance")
        for (name in listOf("ecarx.car.hardware.signal.CarSignalManager", "com.ecarx.car.hardware.signal.CarSignalManager")) {
            val cls = runCatching { Class.forName(name, false, ctx.classLoader) }.getOrNull() ?: continue
            for (factory in factories) {
                val noArg = runCatching { cls.getMethod(factory).invoke(null) }.getOrNull()
                if (noArg != null) { signalManager = noArg; return }
                val withCtx = runCatching { cls.getMethod(factory, Context::class.java).invoke(null, ctx) }.getOrNull()
                if (withCtx != null) { signalManager = withCtx; return }
            }
            val ctor = runCatching { cls.getConstructor(Context::class.java).newInstance(ctx) }.getOrNull()
            if (ctor != null) { signalManager = ctor; return }
        }
    }

    private fun readRealGear(): Char? {
        val sm = signalManager ?: return null
        val raw = readSignalInt(sm, 29693) ?: return null
        return Camera360Policy.gearFromSignal(raw)
    }

    private fun readSignalInt(manager: Any, signalId: Int): Int? {
        val names = arrayOf("getSignalValue", "getSignalIntValue", "getIntSignalValue", "getValue", "getSignal", "getSignalValueByKey")
        for (name in names) {
            val method: Method = runCatching {
                manager.javaClass.methods.firstOrNull {
                    it.name == name && it.parameterTypes.size == 1 && it.parameterTypes[0] == Integer.TYPE
                }
            }.getOrNull() ?: continue
            val value = runCatching { method.invoke(manager, signalId) }.getOrNull() ?: continue
            return when (value) {
                is Int -> value
                is Float -> value.toInt()
                is Double -> value.toInt()
                is Boolean -> if (value) 1 else 0
                else -> null
            }
        }
        return null
    }

    fun simulateRadar(active: Boolean) {
        if (active == lastRadar) return
        val prev = lastRadar
        lastRadar = active
        evaluate(prevRadar = prev)
    }

    /** 调试模拟车速（km/h）：-1 关闭模拟并回退 GPS 速度；实车仪表信号待真机接入。 */
    fun simulateSpeed(kmh: Int) {
        simSpeed = if (kmh < 0) null else kmh
        val speed = readCurrentSpeed()
        if (speed != lastSpeed) {
            val prev = lastSpeed
            lastSpeed = speed
            evaluate(prevSpeed = prev)
        }
        checkOverSpeed()
    }

    /** 调试模拟转向灯：off / left / right（实车转向灯信号待真机接入）。 */
    fun simulateTurnLamp(state: String) {
        simTurnLamp = state.takeIf { it in Prefs.CAMERA360_TURN_LAMP_VALUES } ?: "off"
        if (simTurnLamp != lastTurnLamp) {
            val prev = lastTurnLamp
            lastTurnLamp = simTurnLamp
            evaluate(prevTurnLamp = prev)
        }
    }

    private fun readCurrentSpeed(): Int = simSpeed ?: readGpsSpeedKmh()

    private fun readGpsSpeedKmh(): Int {
        val ctx = app ?: return 0
        val granted = runCatching {
            ctx.checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ctx.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) return 0
        val lm = locationManager ?: runCatching {
            ctx.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
        }.getOrNull()?.also { locationManager = it } ?: return 0
        val loc = runCatching {
            lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        }.getOrNull() ?: return 0
        return (loc.speed * 3.6f).coerceAtLeast(0f).toInt()
    }

    private fun checkOverSpeed() {
        val p = prefs ?: return
        val limit = p.camera360OverSpeedKmh
        if (limit <= 0 || lastSpeed < limit) {
            lastOverSpeedAlertAt = 0L
            return
        }
        val now = SystemClock.elapsedRealtime()
        val repeatMs = p.camera360OverSpeedRepeatMin.coerceAtLeast(1) * 60_000L
        if (lastOverSpeedAlertAt != 0L && now - lastOverSpeedAlertAt < repeatMs) return
        lastOverSpeedAlertAt = now
        val ctx = app ?: return
        Logx.i(
            LogTags.SYS,
            "车速事件：超速提醒",
            "speed" to lastSpeed,
            "limit" to limit,
            "repeatMin" to p.camera360OverSpeedRepeatMin,
        )
        main.post { runCatching { Toast.makeText(ctx, "超速提醒：当前 ${lastSpeed} km/h（限速 $limit）", Toast.LENGTH_LONG).show() } }
    }

    private fun scheduleRadarClose(sec: Int) {
        cancelRadarClose()
        val delay = sec.coerceIn(1, 30) * 1000L
        val r = Runnable {
            radarCloseRunnable = null
            val p = prefs ?: return@Runnable
            if (!started || lastRadar) return@Runnable
            if (!p.camera360Enabled || !p.camera360RadarOpen || !p.camera360RadarAutoClose) return@Runnable
            val ok = VehicleBridge.set360(false)
            Logx.i(LogTags.SYS, "360 环影雷达消失自动关闭", "delaySec" to sec, "ok" to ok)
        }
        radarCloseRunnable = r
        main.postDelayed(r, delay)
    }

    private fun cancelRadarClose() {
        radarCloseRunnable?.let { main.removeCallbacks(it) }
        radarCloseRunnable = null
    }

    private fun evaluate(
        prevGear: Char? = lastGear,
        prevSpeed: Int = lastSpeed,
        prevTurnLamp: String = lastTurnLamp,
        prevRadar: Boolean = lastRadar,
    ) {
        val p = prefs ?: return
        if (!started) return
        val input = Camera360Policy.Input(
            masterEnabled = p.camera360Enabled,
            gear = lastGear,
            prevGear = prevGear,
            radarActive = lastRadar,
            reverseView = p.camera360ReverseView,
            rdView = p.camera360RdView,
            dView = p.camera360DView,
            npClose = p.camera360NpClose,
            radarOpen = p.camera360RadarOpen,
            delayMs = p.camera360DelayMs,
            alreadyOpen = VehicleBridge.is360On,
            speedKmh = lastSpeed,
            prevSpeedKmh = prevSpeed,
            speedTrigger = p.camera360SpeedTrigger,
            speedTriggerKmh = p.camera360SpeedKmh,
            turnLamp = lastTurnLamp,
            prevTurnLamp = prevTurnLamp,
            turnLampTrigger = p.camera360TurnLampTrigger,
        )
        val autoClose = p.camera360Enabled && p.camera360RadarOpen && p.camera360RadarAutoClose
        if (lastRadar || !autoClose) {
            cancelRadarClose()
        } else if (prevRadar && autoClose) {
            Logx.i(LogTags.SYS, "360 环影雷达消失，安排延时关闭", "delaySec" to p.camera360RadarCloseSec)
            scheduleRadarClose(p.camera360RadarCloseSec)
        }
        if (!deduper.accept(input)) return
        for (action in Camera360Policy.decide(input)) {
            val reason = (action as? Camera360Policy.Action.OpenAndView)?.reason ?: "-"
            Logx.i(
                LogTags.SYS,
                "360 环影联动",
                "action" to action.javaClass.simpleName,
                "reason" to reason,
                "gear" to lastGear,
                "speed" to lastSpeed,
                "turnLamp" to lastTurnLamp,
                "radar" to lastRadar,
            )
            when (action) {
                is Camera360Policy.Action.OpenAndView -> {
                    VehicleBridge.set360(true)
                    VehicleBridge.schedule360View(action.view, action.delayMs)
                }
                Camera360Policy.Action.OpenOnly -> VehicleBridge.set360(true)
                Camera360Policy.Action.Close -> VehicleBridge.set360(false)
                is Camera360Policy.Action.View -> VehicleBridge.schedule360View(action.view, action.delayMs)
            }
        }
    }
}
