package com.e03.launcher.core.live

import com.e03.launcher.core.dockToast
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/**
 * 原车 360 环影决策（v0.23.0 功能独立开关）：
 * 雷达(碰撞预警) / 减速阈值 / 转向灯(左·右合并) / 双闪 / 车门打开；
 * 纯 Kotlin，可单测。每个触发是否生效由独立布尔控制，不再有总开关一票控制。
 * 挡位联动由原车自行处理，本桌面不接管挂挡/换挡，避免与原车 360 冲突。
 */
object Camera360Policy {
    data class Input(
        val dView: Int = -1,
        val delayMs: Int = 300,
        val alreadyOpen: Boolean = false,
        val radarActive: Boolean = false,
        val radarOpen: Boolean = false,
        val speedKmh: Int = 0,
        val prevSpeedKmh: Int = 0,
        val speedTrigger: Boolean = false,
        val speedTriggerKmh: Int = 15,
        val turnLamp: String = "off",
        val prevTurnLamp: String = "off",
        val turnTrigger: Boolean = false,
        val hazard: Boolean = false,
        val doorActive: Boolean = false,
        val prevDoor: Boolean = false,
        val doorTrigger: Boolean = false,
    )

    sealed class Action {
        data class OpenAndView(val view: Int, val delayMs: Int, val reason: String) : Action()
        data class OpenOnly(val reason: String) : Action()
        data class View(val view: Int, val delayMs: Int) : Action()
    }

    fun decide(input: Input): List<Action> {
        if (input.alreadyOpen) return emptyList()
        // 车速事件：从阈值以上减速至阈值及以下时打开 360
        if (input.speedTrigger && input.prevSpeedKmh > input.speedTriggerKmh &&
            input.speedKmh in 1..input.speedTriggerKmh
        ) {
            return listOf(openWithDefaultView(input, "减速至阈值"))
        }
        // 转向灯事件：左/右转向灯共用一个开关，双闪单独开关
        if (input.turnLamp != "off" && input.turnLamp != input.prevTurnLamp) {
            val enabled = when (input.turnLamp) {
                "left", "right" -> input.turnTrigger
                "hazard" -> input.hazard
                else -> false
            }
            if (enabled) return listOf(openWithDefaultView(input, if (input.turnLamp == "hazard") "双闪" else "转向灯"))
        }
        // 碰撞预警 / 雷达触发
        if (input.radarActive && input.radarOpen) return listOf(Action.OpenOnly("雷达"))
        // 车门联动显示
        if (input.doorTrigger && input.doorActive && !input.prevDoor) return listOf(openWithDefaultView(input, "车门打开"))
        return emptyList()
    }

    private fun openWithDefaultView(input: Input, reason: String): Action =
        if (input.dView >= 0) Action.OpenAndView(input.dView, input.delayMs, reason) else Action.OpenOnly(reason)

    class Deduper {
        private var lastKey: String? = null
        fun accept(input: Input): Boolean {
            val key = "${input.radarActive}|${input.speedKmh}|${input.turnLamp}|${input.doorActive}"
            if (key == lastKey) return false
            lastKey = key
            return true
        }
        fun reset() { lastKey = null }
    }
}

/**
 * 360 联动执行端：仅读 [VehicleSignals] 实车信号（仪表车速/转向灯/车门/泊车辅助），
 * 不再提供模拟输入与 GPS 回退。
 */
object Camera360Link {
    private var started = false
    private var prefs: Prefs? = null
    private var app: Context? = null
    private var lastRadar = false
    private var lastSpeed = 0
    private var lastTurnLamp = "off"
    private var lastDoor = false
    private var lastOverSpeedAlertAt = 0L
    private var suppressUntil = 0L
    private var openedBy: String? = null
    private var radarCloseRunnable: Runnable? = null
    private var speedCloseRunnable: Runnable? = null
    private var turnCloseRunnable: Runnable? = null
    private val deduper = Camera360Policy.Deduper()
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val poll = object : Runnable {
        override fun run() {
            if (!started) return
            var prevSpeed = lastSpeed
            var prevTurn = lastTurnLamp
            var prevDoor = lastDoor
            var prevRadar = lastRadar
            var changed = false
            val snap = VehicleSignals.snapshot()
            if (snap.speedKmh != lastSpeed) {
                prevSpeed = lastSpeed
                lastSpeed = snap.speedKmh
                changed = true
            }
            if (snap.turnLamp != lastTurnLamp) {
                prevTurn = lastTurnLamp
                lastTurnLamp = snap.turnLamp
                changed = true
            }
            if (snap.doorOpen != lastDoor) {
                prevDoor = lastDoor
                lastDoor = snap.doorOpen
                changed = true
            }
            if (snap.parkAssist != lastRadar) {
                prevRadar = lastRadar
                lastRadar = snap.parkAssist
                changed = true
            }
            if (!VehicleBridge.is360On && openedBy != null) {
                openedBy = null
                cancelCloseTimers()
            }
            if (changed) evaluate(prevSpeed, prevTurn, prevRadar = prevRadar, prevDoor = prevDoor)
            checkOverSpeed()
            main.postDelayed(this, 1000L)
        }
    }

    fun start(context: Context, prefs: Prefs) {
        app = context.applicationContext
        this.prefs = prefs
        if (started) return
        prefs.migrateCamera360Legacy()
        started = true
        val snap = VehicleSignals.snapshot()
        lastRadar = snap.parkAssist
        lastTurnLamp = snap.turnLamp
        lastDoor = snap.doorOpen
        lastSpeed = snap.speedKmh
        openedBy = if (VehicleBridge.is360On) "已打开" else null
        evaluate()
        main.postDelayed(poll, 1000L)
        Logx.i(
            LogTags.CAM360,
            "360 联动已启动（仅实车信号）",
            "signal" to snap.available,
            "speed" to lastSpeed,
            "turn" to lastTurnLamp,
            "door" to lastDoor,
            "radar" to lastRadar,
        )
    }

    fun stop() {
        started = false
        main.removeCallbacks(poll)
        cancelCloseTimers()
        deduper.reset()
    }

    fun refresh() {
        deduper.reset()
        evaluate()
    }

    /** 语音键/方控动作：忽略 360 事件触发 N 分钟。 */
    fun ignoreTriggersMinutes(minutes: Int) {
        suppressUntil = SystemClock.elapsedRealtime() + minutes.coerceAtLeast(1) * 60_000L
        Logx.i(LogTags.CAM360, "360 增强：忽略触发", "minutes" to minutes)
    }

    /** 当前实车信号快照（设置页状态行）。 */
    fun liveStatus(): String {
        val snap = VehicleSignals.snapshot()
        if (!snap.available) {
            return if (VehicleBridge.isReal) "车控已连 · 信号读不到" else "模拟器 · 未连接车控"
        }
        return "车速 ${snap.speedKmh} · 转向 ${turnLabel(snap.turnLamp)} · 车门 ${if (snap.doorOpen) "开" else "关"} · 雷达 ${if (snap.parkAssist) "有" else "无"}"
    }

    private fun turnLabel(v: String): String = when (v) {
        "left" -> "左"
        "right" -> "右"
        "hazard" -> "双闪"
        else -> "关"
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
            LogTags.CAM360,
            "车速事件：超速提醒",
            "speed" to lastSpeed,
            "limit" to limit,
            "repeatMin" to p.camera360OverSpeedRepeatMin,
        )
        main.post { runCatching { dockToast(ctx, "超速提醒：当前 ${lastSpeed} km/h（限速 $limit）", Toast.LENGTH_LONG) } }
    }

    private fun open360(reason: String) {
        val ok = VehicleBridge.set360(true)
        if (ok) openedBy = reason
        Logx.i(LogTags.CAM360, "360 环影打开", "reason" to reason, "ok" to ok)
    }

    private fun scheduleRadarClose(sec: Int) {
        cancelRadarClose()
        val r = Runnable {
            radarCloseRunnable = null
            val p = prefs ?: return@Runnable
            closeIfCause(setOf("雷达"), "360 环影雷达消失自动关闭", sec) {
                p.camera360RadarAutoClose && p.camera360RadarOpen
            }
        }
        radarCloseRunnable = r
        Logx.i(LogTags.CAM360, "360 环影雷达消失，安排延时关闭", "delaySec" to sec)
        main.postDelayed(r, sec.coerceIn(1, 30) * 1000L)
    }

    private fun scheduleSpeedClose(sec: Int) {
        cancelSpeedClose()
        val r = Runnable {
            speedCloseRunnable = null
            val p = prefs ?: return@Runnable
            closeIfCause(setOf("减速至阈值"), "360 环影减速触发自动关闭", sec) { p.camera360SpeedAutoClose }
        }
        speedCloseRunnable = r
        Logx.i(LogTags.CAM360, "360 环影减速触发，安排延时关闭", "delaySec" to sec)
        main.postDelayed(r, sec.coerceIn(1, 60) * 1000L)
    }

    private fun scheduleTurnClose(sec: Int) {
        cancelTurnClose()
        val r = Runnable {
            turnCloseRunnable = null
            val p = prefs ?: return@Runnable
            closeIfCause(setOf("转向灯", "双闪"), "360 环影转向灯自动关闭", sec) { p.camera360TurnAutoClose }
        }
        turnCloseRunnable = r
        Logx.i(LogTags.CAM360, "360 环影转向灯消失，安排延时关闭", "delaySec" to sec)
        main.postDelayed(r, sec.coerceIn(1, 30) * 1000L)
    }

    private fun closeIfCause(causes: Set<String>, logTag: String, sec: Int, enabled: () -> Boolean) {
        if (!started || !VehicleBridge.is360On || openedBy !in causes || !enabled()) return
        val ok = VehicleBridge.set360(false)
        if (ok) {
            openedBy = null
            cancelCloseTimers()
        }
        Logx.i(LogTags.CAM360, logTag, "delaySec" to sec, "ok" to ok)
    }

    private fun cancelRadarClose() {
        radarCloseRunnable?.let { main.removeCallbacks(it) }
        radarCloseRunnable = null
    }

    private fun cancelSpeedClose() {
        speedCloseRunnable?.let { main.removeCallbacks(it) }
        speedCloseRunnable = null
    }

    private fun cancelTurnClose() {
        turnCloseRunnable?.let { main.removeCallbacks(it) }
        turnCloseRunnable = null
    }

    private fun cancelCloseTimers() {
        cancelRadarClose()
        cancelSpeedClose()
        cancelTurnClose()
    }

    private fun evaluate(
        prevSpeed: Int = lastSpeed,
        prevTurnLamp: String = lastTurnLamp,
        prevRadar: Boolean = lastRadar,
        prevDoor: Boolean = lastDoor,
    ) {
        val p = prefs ?: return
        if (!started) return
        val input = Camera360Policy.Input(
            dView = p.camera360DView,
            delayMs = p.camera360DelayMs,
            alreadyOpen = VehicleBridge.is360On,
            radarActive = lastRadar,
            radarOpen = p.camera360RadarOpen,
            speedKmh = lastSpeed,
            prevSpeedKmh = prevSpeed,
            speedTrigger = p.camera360SpeedTrigger,
            speedTriggerKmh = p.camera360SpeedKmh,
            turnLamp = lastTurnLamp,
            prevTurnLamp = prevTurnLamp,
            turnTrigger = p.camera360TurnTrigger,
            hazard = p.camera360Hazard,
            doorActive = lastDoor,
            prevDoor = prevDoor,
            doorTrigger = p.camera360DoorTrigger,
        )
        if (lastRadar || !p.camera360RadarAutoClose || !p.camera360RadarOpen) cancelRadarClose()
        else if (prevRadar && openedBy == "雷达") scheduleRadarClose(p.camera360RadarCloseSec)
        if (lastTurnLamp != "off" || !p.camera360TurnAutoClose) cancelTurnClose()
        else if (prevTurnLamp != "off" && (openedBy == "转向灯" || openedBy == "双闪")) scheduleTurnClose(p.camera360TurnCloseSec)

        if (SystemClock.elapsedRealtime() < suppressUntil) {
            deduper.accept(input)
            return
        }
        if (!deduper.accept(input)) return
        for (action in Camera360Policy.decide(input)) {
            val reason = when (action) {
                is Camera360Policy.Action.OpenAndView -> action.reason
                is Camera360Policy.Action.OpenOnly -> action.reason
                else -> "-"
            }
            Logx.i(
                LogTags.CAM360,
                "360 环影联动",
                "action" to action.javaClass.simpleName,
                "reason" to reason,
                "speed" to lastSpeed,
                "turnLamp" to lastTurnLamp,
                "radar" to lastRadar,
                "door" to lastDoor,
                "openedBy" to openedBy,
            )
            when (action) {
                is Camera360Policy.Action.OpenAndView -> {
                    open360(action.reason)
                    VehicleBridge.schedule360View(action.view, action.delayMs)
                    if (action.reason == "减速至阈值" && p.camera360SpeedAutoClose) scheduleSpeedClose(p.camera360SpeedCloseSec)
                }
                is Camera360Policy.Action.OpenOnly -> {
                    open360(action.reason)
                    if (action.reason == "减速至阈值" && p.camera360SpeedAutoClose) scheduleSpeedClose(p.camera360SpeedCloseSec)
                }
                is Camera360Policy.Action.View -> VehicleBridge.schedule360View(action.view, action.delayMs)
            }
        }
    }
}
