package com.e03.launcher.core.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.e03.launcher.core.Prefs
import java.lang.reflect.Method

/** 原车 360 环影决策：挂 R / R→D / D / N/P / 雷达边沿；纯 Kotlin，可单测。 */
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
        return if (input.radarActive && input.radarOpen && !input.alreadyOpen) listOf(Action.OpenOnly) else emptyList()
    }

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
            val key = "${input.masterEnabled}|${input.gear}|${input.radarActive}"
            if (key == lastKey) return false
            lastKey = key
            return true
        }
        fun reset() { lastKey = null }
    }
}

/** 360 联动执行端：设置变化/模拟挡位/模拟雷达均走同一策略与去重。 */
object Camera360Link {
    private var started = false
    private var prefs: Prefs? = null
    private var app: Context? = null
    private var lastGear: Char? = null
    private var lastRadar = false
    private var signalManager: Any? = null
    private val deduper = Camera360Policy.Deduper()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val poll = object : Runnable {
        override fun run() {
            if (!started) return
            val gear = readRealGear()
            if (gear != null && gear != lastGear) {
                val prev = lastGear
                lastGear = gear
                deduper.reset()
                evaluate(prev)
            }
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
        evaluate()
        main.postDelayed(poll, 1000L)
    }

    fun stop() {
        started = false
        main.removeCallbacks(poll)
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
        evaluate(prev)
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
        lastRadar = active
        evaluate()
    }

    private fun evaluate(prevGear: Char? = lastGear) {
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
        )
        if (!deduper.accept(input)) return
        for (action in Camera360Policy.decide(input)) {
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
