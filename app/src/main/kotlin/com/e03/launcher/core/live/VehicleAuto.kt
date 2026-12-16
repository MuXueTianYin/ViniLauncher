package com.e03.launcher.core.live

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

/**
 * 低风险车控联动（参考车速事件 E03 2.40，均标注实车待验证）：
 * 1) 禁用自动启停守护：issKeepEnabled 开启时，每 6 秒检查一次，若启停被重新打开则自动关闭；
 * 2) 自动切换内外循环：空调开启时先内循环 autoRecircInnerMin 分钟，再外循环 autoRecircOuterMin 分钟，循环往复。
 * 模拟器 / 无车控句柄时不做任何写入，不伪造状态。
 */
object VehicleAuto {
    /** 纯决策：0 保持，1 切外循环，2 切内循环（便于 JVM 单测）。 */
    internal fun nextRecircPhase(inner: Boolean, elapsedMs: Long, innerMin: Int, outerMin: Int): Int {
        if (inner && elapsedMs >= innerMin.coerceAtLeast(1) * 60_000L) return 1
        if (!inner && elapsedMs >= outerMin.coerceAtLeast(1) * 60_000L) return 2
        return 0
    }

    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var prefs: Prefs? = null
    private var issTicks = 0
    private var recircInner = true
    private var phaseAt = 0L
    private var acWasOn: Boolean? = null
    private val poll = object : Runnable {
        override fun run() {
            if (!started) return
            runCatching { tick() }
            main.postDelayed(this, 2000L)
        }
    }

    fun start(context: Context, prefs: Prefs) {
        this.prefs = prefs
        if (started) return
        started = true
        main.postDelayed(poll, 2000L)
    }

    fun stop() {
        started = false
        main.removeCallbacks(poll)
    }

    private fun tick() {
        val p = prefs ?: return
        if (!VehicleBridge.isReal) return
        if (p.issKeepEnabled) {
            issTicks++
            if (issTicks == 1 || issTicks % 3 == 0) {
                val raw = VehicleBridge.readIssRaw()
                if (raw == 1) {
                    VehicleBridge.setIssEnabled(false) { ok, msg ->
                        Logx.i(LogTags.VEHICLE, "启停守护：检测到启停开启，自动关闭", "ok" to ok, "msg" to msg)
                    }
                }
            }
        }
        if (!p.autoRecircEnabled) {
            phaseAt = 0L
            acWasOn = null
            recircInner = true
            return
        }
        val ac = VehicleBridge.readAcPowerRaw()
        val on = ac != null && ac != 0
        if (!on) {
            phaseAt = 0L
            acWasOn = false
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (acWasOn != true) {
            acWasOn = true
            phaseAt = now
            recircInner = true
            val ok = VehicleBridge.setRecirculation(true)
            Logx.i(LogTags.HVAC, "自动内外循环：内循环开始", "innerMin" to p.autoRecircInnerMin, "ok" to ok)
            return
        }
        val elapsed = now - phaseAt
        when (nextRecircPhase(recircInner, elapsed, p.autoRecircInnerMin, p.autoRecircOuterMin)) {
            1 -> {
                recircInner = false
                phaseAt = now
                val ok = VehicleBridge.setRecirculation(false)
                Logx.i(LogTags.HVAC, "自动内外循环：切换外循环", "outerMin" to p.autoRecircOuterMin, "ok" to ok)
            }
            2 -> {
                recircInner = true
                phaseAt = now
                val ok = VehicleBridge.setRecirculation(true)
                Logx.i(LogTags.HVAC, "自动内外循环：切换内循环", "innerMin" to p.autoRecircInnerMin, "ok" to ok)
            }
        }
    }
}
