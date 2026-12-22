package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.FuelRecord
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Refuel
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.Skin
import com.e03.launcher.core.TripLedger
import com.e03.launcher.core.TripRecord
import com.e03.launcher.ui.Ui
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max

/**
 * 车辆状态浮层（v0.26.0）：首页续航卡进入，三个 tab —— 车况（只读概览）/ 行程账本（行程 · 加油）/ 场景（一键空调）。
 * 行程账本界面与文案对照参考 App（LynkDesk 行程账本弹窗），数据来自 [TripLedger]，全部在 1920×1080 设计坐标内 Canvas 自绘。
 */
class VehicleStatusPage(
    context: Context,
    private val prefs: Prefs,
    private val state: DeskState,
    private val ledger: TripLedger,
    initialTab: Int = TAB_STATUS,
    initialSubTab: Int = SUB_TRIPS,
    private val onLedgerChanged: () -> Unit,
    private val onClimateChanged: () -> Unit,
    private val onOpenFuelEstimate: () -> Unit,
    private val onOpenFuelEntry: (String?) -> Unit,
    private val onToast: (String) -> Unit,
    private val close: () -> Unit,
) : View(context) {

    companion object {
        const val TAB_STATUS = 0
        const val TAB_LEDGER = 1
        const val TAB_SCENES = 2
        const val SUB_TRIPS = 0
        const val SUB_FUELS = 1

        private const val CONTENT_L = 280f
        private const val CONTENT_R = 1640f
        private const val LIST_TOP = 598f
        private const val LIST_BOTTOM = 934f
        private const val ROW_H = 76f
        private const val ROW_GAP = 8f
    }

    private class Scene(
        val title: String,
        val desc: String,
        val steps: List<String>,
        val apply: (ClimateState) -> ClimateState,
    )

    private val scenes = listOf(
        Scene("冬季上车", "上车前 5 分钟，快速暖舱", listOf("空调 26°C", "主驾座椅加热", "前风挡除霜")) { cl ->
            cl.copy(power = true, driverTemp = 26f, passengerTemp = 26f, sync = true, driverHeat = 3, driverVent = 0, defrostFront = true)
        },
        Scene("雨天除雾", "快速除霜，保持视野清晰", listOf("A/C 开启", "前风挡除霜", "后风挡除霜", "切到内循环")) { cl ->
            cl.copy(power = true, ac = true, defrostFront = true, defrostRear = true, recirc = true)
        },
        Scene("夏天降温", "暴晒后上车，快速降温", listOf("空调 16°C", "A/C 开启", "最大风量", "主驾座椅通风")) { cl ->
            cl.copy(power = true, driverTemp = 16f, passengerTemp = 16f, sync = true, ac = true, fan = ClimateState.FAN_MAX, fanAuto = false, driverVent = 3, driverHeat = 0)
        },
    )

    private var tab = initialTab.coerceIn(0, 2)
    private var subTab = initialSubTab.coerceIn(0, 1)
    private var showAll = false
    private var scrollY = 0f
    private var maxScroll = 0f
    private var downY = 0f
    private var dragStartScroll = 0f
    private var dragging = false
    private var downInScroll = false
    private var downHit: (() -> Unit)? = null
    private var downRect: RectF? = null
    private var clearMenuOpen = false
    private var confirmTitle = ""
    private var confirmBody = ""
    private var confirmLabel = "删除"
    private var confirmAction: (() -> Unit)? = null
    private var sceneMessage = ""
    private val hits = mutableListOf<Pair<RectF, () -> Unit>>()
    private var clipHitsTo: RectF? = null
    private val dayTimeFmt = SimpleDateFormat("M月d日 HH:mm", Locale.CHINA)
    private val dayFmt = SimpleDateFormat("M月d日", Locale.CHINA)

    override fun onDraw(canvas: Canvas) {
        val p = Skin.pal
        hits.clear()
        clipHitsTo = null
        canvas.drawColor(p.scrim)
        val panel = Ui.rect(220f, 72f, 1700f, 1008f)
        Ui.card(canvas, panel, 40f, strong = true)
        Ui.text(canvas, "车辆状态", CONTENT_L, 134f, 40f, p.text, bold = true)
        val subtitle = when (tab) {
            TAB_LEDGER -> "本地记录 · 费用按油价估算"
            TAB_SCENES -> "一键空调场景 · 通过 AdaptAPI 写入"
            else -> if (state.vehicleReal) state.vehicleSource else "车辆未连接 · 可手动估算加油"
        }
        Ui.text(canvas, Ui.fitText(subtitle, 20f, 1040f), CONTENT_L, 176f, 20f, p.textDim)
        pillButton(canvas, Ui.rect(1536f, 100f, 1640f, 156f), "关闭", active = false) { close() }
        val tabLabels = listOf("车况", "行程账本", "场景")
        val tabRects = listOf(
            Ui.rect(280f, 212f, 440f, 270f),
            Ui.rect(450f, 212f, 670f, 270f),
            Ui.rect(680f, 212f, 840f, 270f),
        )
        for (i in 0..2) {
            val r = tabRects[i]
            Ui.fillRound(canvas, r, r.height() / 2f, if (tab == i) p.accent else p.surfaceSoft)
            Ui.text(canvas, tabLabels[i], r.centerX(), r.centerY(), 22f, if (tab == i) p.accentInk else p.text, bold = true, align = Ui.Align.CENTER)
            hit(r) {
                if (tab != i) {
                    tab = i
                    scrollY = 0f
                    clearMenuOpen = false
                    confirmAction = null
                }
            }
        }
        when (tab) {
            TAB_STATUS -> drawStatus(canvas)
            TAB_LEDGER -> drawLedger(canvas)
            else -> drawScenes(canvas)
        }
        if (confirmAction != null) drawConfirm(canvas) else if (clearMenuOpen) drawClearMenu(canvas)
    }

    // ---------------------------------------------------------------- tab 0：车况

    val lastFuel get() = ledger.fuels.lastOrNull()
    val price get() = prefs.fuelPrice.ifBlank { lastFuel?.price?.toString().orEmpty() }
    var remaining = ""
    var percent = true

    private fun drawStatus(c: Canvas) {
        val p = Skin.pal
        val v = state.vehicle
        val real = state.vehicleReal
        val gap = 20f
        val w = (CONTENT_R - CONTENT_L - gap * 2f) / 3f
        val top = 296f
        val h = 142f
        val tank = prefs.effectiveTank(VehicleBridge.tankLiters)
        statTile(
            c, Ui.rect(CONTENT_L, top, CONTENT_L + w, top + h), "续航里程",
            if (real) v.rangeKm?.toString() ?: "—" else "—", "km",
            if (v.rangeKm == null) "暂无续航读数" else "车辆预计可行驶距离",
        )
        statTile(
            c, Ui.rect(CONTENT_L + w + gap, top, CONTENT_L + w * 2 + gap, top + h), "油量",
            if (real && v.fuelPct != null) v.fuelPct.toString() else "—", "%",
            if (v.fuelPct != null) "约 %.1f L".format(Locale.US, tank.toFloat() * v.fuelPct / 100f) else "暂无油量读数",
        )
        statTile(
            c, Ui.rect(CONTENT_L + (w + gap) * 2, top, CONTENT_R, top + h), "总里程",
            v.odoKm?.toString() ?: "—", "km",
            if (v.odoKm != null) "用于行程自动入账" else "暂无里程读数",
        )

        val live = v.fuelPct
        val auto = remaining.isBlank() && live != null
        val left = if (auto) live.toString() else remaining
        val pct = auto || percent
        val rate = price
        val need = Refuel.needed(tank, left, pct)
        val result = Refuel.estimate(tank, rate, left, pct)
        val liters = result?.liters ?: need?.setScale(2, java.math.RoundingMode.HALF_UP)?.toPlainString()
        val source = when {
            prefs.hasSavedTank -> "已设油箱"
            VehicleBridge.reportedTankLiters == "55" -> "E03 校正"
            VehicleBridge.tankLiters != null -> "车辆油箱"
            else -> "参考油箱"
        }
        val oil = if (rate.isBlank()) "待设油价" else "¥$rate / L"
        Ui.fillRound(c, Ui.rect(CONTENT_L, 458f, CONTENT_R, 764f), 30f, p.surfaceSoft)
        Ui.text(c, "加满估算", 310f, 504f, 26f, p.text, bold = true)
        val grade = lastFuel?.let { "${it.grade}#   " }.orEmpty()
        Ui.text(c, "$source $tank L   ·   $grade$oil", 470f, 504f, 21f, p.textDim)
        Ui.text(c, "预计费用", 310f, 568f, 20f, p.textDim)
        Ui.text(c, "需加油量", 660f, 568f, 20f, p.textDim)
        Ui.text(c, "¥ ${result?.cost ?: "—"}", 310f, 626f, 48f, p.accent, bold = true)
        Ui.text(c, "${liters ?: "—"} L", 660f, 626f, 42f, p.text, bold = true)
        val label = when {
            left.isBlank() -> "选择剩余油量"
            auto -> "车辆剩余 $left%"
            else -> "手动剩余 $left${if (pct) "%" else " L"}"
        }
        Ui.text(c, label, 310f, 706f, 22f, p.text, bold = true)
        listOf(10, 25, 50, 75).forEachIndexed { i, level ->
            val x = 550f + i * 122f
            pillButton(c, Ui.rect(x, 670f, x + 110f, 742f), "$level%", !auto && pct && left == level.toString()) {
                remaining = level.toString()
                percent = true
            }
        }
        if (live != null) pillButton(c, Ui.rect(1040f, 670f, 1170f, 742f), "车辆", auto) { remaining = "" }
        val edit = if (rate.isBlank()) "设置油价" else "调整油价与油量"
        pillButton(c, Ui.rect(1250f, 486f, 1610f, 562f), edit, result == null, onOpenFuelEstimate)
        val carry = liters?.takeIf { it.toDouble() > 0 && result != null }
        pillButton(c, Ui.rect(1250f, 578f, 1610f, 654f), if (carry != null) "带入加油记录" else "＋ 记录加油", carry != null) {
            onOpenFuelEntry(carry)
        }
        Ui.text(c, "以加油机实际读数为准", 1430f, 706f, 18f, p.textDim, align = Ui.Align.CENTER)

        val tireTop = 788f
        val tw = 172f
        val names = listOf("左前", "右前", "左后", "右后")
        for (i in 0 until 4) {
            val l = CONTENT_L + i * (tw + 14f)
            Ui.fillRound(c, Ui.rect(l, tireTop, l + tw, 958f), 24f, p.surfaceSoft)
            Ui.text(c, names[i] + "胎压", l + 22f, 828f, 19f, p.textDim)
            val kpa = v.tiresKpa.getOrNull(i)?.takeIf { real && it > 0 }
            val warn = if (real) v.tireWarnings.getOrNull(i) ?: 0 else 0
            val status = when {
                !real -> ""
                kpa == null -> "未读出"
                warn == 3 -> "故障"
                warn == 2 -> "报警"
                warn == 1 -> "提醒"
                else -> "正常"
            }
            val statusColor = when {
                warn in 2..3 -> p.danger
                warn == 1 -> p.warn
                kpa == null -> p.textDim
                real -> p.ok
                else -> p.textDim
            }
            if (status.isNotEmpty()) {
                Ui.text(c, status, l + tw - 22f, 828f, 17f, statusColor, bold = true, align = Ui.Align.RIGHT)
            }
            val valueColor = when {
                warn in 2..3 -> p.danger
                warn == 1 -> p.warn
                else -> p.text
            }
            Ui.text(c, kpa?.toString() ?: "—", l + 22f, 890f, 38f, valueColor, bold = true)
            Ui.text(c, "kPa", l + 22f, 932f, 17f, p.textDim)
        }

        val info = Ui.rect(1030f, 788f, CONTENT_R, 958f)
        Ui.fillRound(c, info, 26f, p.surfaceSoft)
        Ui.text(c, "座舱空调", info.left + 24f, info.top + 32f, 18f, p.textDim, bold = true)
        val cl = state.climate
        val summary = if (cl.power) {
            "%.1f°C · %s · 风量 %d 档%s".format(Locale.US, cl.driverTemp, if (cl.ac) "A/C 开" else "A/C 关", cl.fan, if (cl.recirc) " · 内循环" else "")
        } else {
            "空调已关闭"
        }
        Ui.text(c, summary, info.left + 24f, info.top + 74f, 28f, p.text, bold = true)
        val driveLabel = state.driveModeLabel
        Ui.text(
            c,
            "主驾座椅加热 ${cl.driverHeat} 档 · 通风 ${cl.driverVent} 档 · ${if (cl.auto) "AUTO" else "手动"} · 驾驶模式 $driveLabel",
            info.left + 24f, info.top + 114f, 17f, p.textDim,
        )
        Ui.text(c, Ui.fitText("车控写入：${state.lastVehicleWrite.ifBlank { "—" }}", 16f, 555f), info.left + 24f, info.top + 150f, 16f, p.textDim)
    }

    // ---------------------------------------------------------------- tab 1：行程账本

    private fun drawLedger(c: Canvas) {
        pillButton(c, Ui.rect(CONTENT_L, 300f, CONTENT_L + 140f, 358f), "行程", active = subTab == SUB_TRIPS) { switchSub(SUB_TRIPS) }
        pillButton(c, Ui.rect(CONTENT_L + 148f, 300f, CONTENT_L + 288f, 358f), "加油", active = subTab == SUB_FUELS) { switchSub(SUB_FUELS) }
        pillButton(c, Ui.rect(760f, 300f, 990f, 358f), "＋ 记录加油", active = true) { onOpenFuelEntry(null) }
        pillButton(c, Ui.rect(1192f, 300f, 1348f, 358f), "最近记录", active = !showAll) { if (showAll) { showAll = false; scrollY = 0f } }
        pillButton(c, Ui.rect(1356f, 300f, 1512f, 358f), "全部记录", active = showAll) { if (!showAll) { showAll = true; scrollY = 0f } }
        pillButton(c, Ui.rect(1520f, 300f, 1640f, 358f), "清空", active = false) { clearMenuOpen = true }
        if (subTab == SUB_TRIPS) drawTripLedger(c) else drawFuelLedger(c)
        val p = Skin.pal
        val footerLeft = if (subTab == SUB_TRIPS) "停车 10 分钟或熄火 30 秒后自动入账 · 费用为估算油费" else "手动录入 · 总价自动算 · 只存本地"
        Ui.text(c, footerLeft, CONTENT_L, 958f, 16f, p.textDim)
        val count = if (subTab == SUB_TRIPS) {
            if (showAll) ledger.trips.size else ledger.recentTrips(4).size
        } else {
            if (showAll) ledger.fuels.size else ledger.allFuels().take(4).size
        }
        val footerRight = if (showAll) "共 $count 条 · 可上下滑动" else "$count 条 · 最近 4 条"
        Ui.text(c, footerRight, CONTENT_R, 958f, 16f, p.textDim, align = Ui.Align.RIGHT)
    }

    private fun switchSub(sub: Int) {
        if (subTab == sub) return
        subTab = sub
        scrollY = 0f
        clearMenuOpen = false
        confirmAction = null
    }

    private fun drawTripLedger(c: Canvas) {
        val p = Skin.pal
        val month = TripLedger.currentMonthKey()
        val sum = ledger.monthSummary(month)
        val gap = 16f
        val w = (CONTENT_R - CONTENT_L - gap * 3f) / 4f
        val top = 376f
        val h = 140f
        statTile(
            c, Ui.rect(CONTENT_L, top, CONTENT_L + w, top + h), "本月里程",
            "%.0f".format(Locale.US, sum.km), "km", "${sum.count} 次行程",
        )
        val hasTrips = sum.count > 0 && sum.km > 0.1
        statTile(
            c, Ui.rect(CONTENT_L + w + gap, top, CONTENT_L + w * 2 + gap, top + h), "平均油耗",
            if (hasTrips) "%.1f".format(Locale.US, sum.avgFuelL100) else "--", "L/100km", "按本月行程估算",
        )
        statTile(
            c, Ui.rect(CONTENT_L + (w + gap) * 2, top, CONTENT_L + (w + gap) * 3, top + h), "估算油费",
            "¥%.0f".format(Locale.US, sum.costYuan), "", "按 95# ¥%.2f/L 估算".format(Locale.US, TripLedger.DEFAULT_PRICE),
        )
        val (durValue, durUnit) = durationStat(sum.minutes)
        statTile(
            c, Ui.rect(CONTENT_R - w, top, CONTENT_R, top + h), "本月时长",
            durValue, durUnit, "停车 10 分钟或熄火 30 秒自动入账",
        )

        val active = ledger.currentTrip()
        if (active != null) {
            val br = Ui.rect(CONTENT_L, 528f, CONTENT_R, 582f)
            Ui.fillRound(c, br, 20f, p.accentSoft)
            val cost = if (active.costYuan > 0.05) " · 约 ¥%.0f".format(Locale.US, active.costYuan) else ""
            Ui.text(
                c,
                "本次行程进行中：%.1f km · %s%s".format(Locale.US, active.km, tripDurationText(active.minutes), cost),
                br.left + 22f, br.centerY(), 20f, p.accent, bold = true,
            )
        }

        val list = Ui.rect(CONTENT_L, LIST_TOP, CONTENT_R, LIST_BOTTOM)
        val trips = if (showAll) ledger.allTrips() else ledger.recentTrips(4)
        if (trips.isEmpty()) {
            if (active == null) {
                drawEmpty(c, list, "还没有行程记录", "车辆 READY 后开始记录；连续 10 分钟没移动或熄火 30 秒后自动入账。")
            }
        } else {
            drawScrollList(c, list, trips.size) { i, row ->
                tripRow(c, row, trips[i]) { askDeleteTrip(trips[i]) }
            }
        }
    }

    private fun drawFuelLedger(c: Canvas) {
        val month = TripLedger.currentMonthKey()
        val (count, liters, yuan) = ledger.monthFuelSummary(month)
        val gap = 16f
        val w = (CONTENT_R - CONTENT_L - gap * 2f) / 3f
        val top = 376f
        val h = 140f
        statTile(c, Ui.rect(CONTENT_L, top, CONTENT_L + w, top + h), "本月加油", "$count", "次", "本月记录")
        statTile(c, Ui.rect(CONTENT_L + w + gap, top, CONTENT_L + w * 2 + gap, top + h), "加油量", "%.2f".format(Locale.US, liters), "L", "本月累计")
        statTile(c, Ui.rect(CONTENT_R - w, top, CONTENT_R, top + h), "本月油费", "¥%.2f".format(Locale.US, yuan), "", "按录入总价累计")

        val list = Ui.rect(CONTENT_L, LIST_TOP, CONTENT_R, LIST_BOTTOM)
        val fuels = if (showAll) ledger.allFuels() else ledger.allFuels().take(4)
        if (fuels.isEmpty()) {
            drawEmpty(c, list, "还没有加油记录", "点上方「＋ 记录加油」录入一次，之后就能算实际油费。")
        } else {
            drawScrollList(c, list, fuels.size) { i, row ->
                fuelRow(c, row, fuels[i]) { askDeleteFuel(fuels[i]) }
            }
        }
    }

    private fun drawScrollList(c: Canvas, list: RectF, count: Int, drawRow: (Int, RectF) -> Unit) {
        val contentH = count * ROW_H + (count - 1).coerceAtLeast(0) * ROW_GAP
        maxScroll = max(contentH - list.height(), 0f)
        scrollY = scrollY.coerceIn(0f, maxScroll)
        c.save()
        c.clipRect(list)
        clipHitsTo = list
        var y = list.top - scrollY
        for (i in 0 until count) {
            val r = Ui.rect(list.left, y, list.right - 14f, y + ROW_H)
            if (r.bottom > list.top && r.top < list.bottom) drawRow(i, r)
            y += ROW_H + ROW_GAP
        }
        clipHitsTo = null
        c.restore()
        if (maxScroll > 0f) {
            val p = Skin.pal
            val trackX = list.right - 5f
            Ui.fillRound(c, Ui.rect(trackX, list.top, trackX + 4f, list.bottom), 2f, Ui.withAlpha(p.text, 0x1F))
            val thumbH = (list.height() * (list.height() / contentH)).coerceAtLeast(24f)
            val thumbTop = list.top + (list.height() - thumbH) * (scrollY / maxScroll)
            Ui.fillRound(c, Ui.rect(trackX, thumbTop, trackX + 4f, thumbTop + thumbH), 2f, Ui.withAlpha(p.text, 0x66))
        }
    }

    private fun tripRow(c: Canvas, r: RectF, t: TripRecord, onDelete: () -> Unit) {
        val p = Skin.pal
        Ui.fillRound(c, r, 22f, p.surfaceSoft)
        Ui.text(c, dayTimeFmt.format(Date(t.startAt)), r.left + 22f, r.top + 26f, 23f, p.text, bold = true)
        Ui.text(c, "%.1f km".format(Locale.US, t.km), r.right - 112f, r.top + 26f, 24f, p.accent, bold = true, align = Ui.Align.RIGHT)
        val detail = "时长 %s · 均速 %.0f km/h · %.1f L/100km · ¥%.0f".format(
            Locale.US, tripDurationText(t.minutes), t.avgSpeedKmh, t.avgFuelL100, t.costYuan,
        )
        Ui.text(c, detail, r.left + 22f, r.top + 56f, 17f, p.textDim)
        deleteButton(c, r, onDelete)
    }

    private fun fuelRow(c: Canvas, r: RectF, f: FuelRecord, onDelete: () -> Unit) {
        val p = Skin.pal
        Ui.fillRound(c, r, 22f, p.surfaceSoft)
        Ui.text(c, dayFmt.format(Date(f.at)), r.left + 22f, r.top + 26f, 23f, p.text, bold = true)
        Ui.text(c, "¥%.2f".format(Locale.US, f.totalYuan), r.right - 112f, r.top + 26f, 24f, p.accent, bold = true, align = Ui.Align.RIGHT)
        val grade = if (f.grade.isBlank()) "" else " · ${f.grade}#"
        val note = if (f.note.isBlank()) "" else " · ${f.note}"
        val detail = "%.2f L · %.2f 元/L%s%s".format(Locale.US, f.liters, f.price, grade, note)
        Ui.text(c, Ui.fitText(detail, 17f, r.width() - 250f), r.left + 22f, r.top + 56f, 17f, p.textDim)
        deleteButton(c, r, onDelete)
    }

    private fun deleteButton(c: Canvas, row: RectF, onDelete: () -> Unit) {
        val p = Skin.pal
        val d = Ui.rect(row.right - 96f, row.top + 20f, row.right - 16f, row.top + 56f)
        Ui.fillRound(c, d, 18f, Ui.withAlpha(p.danger, if (p.dark) 0x26 else 0x1A))
        Ui.text(c, "删除", d.centerX(), d.centerY(), 18f, p.danger, bold = true, align = Ui.Align.CENTER)
        hit(d, onDelete)
    }

    private fun drawEmpty(c: Canvas, list: RectF, title: String, hint: String) {
        val p = Skin.pal
        Ui.text(c, title, list.centerX(), list.centerY() - 18f, 26f, p.text, bold = true, align = Ui.Align.CENTER)
        Ui.text(c, Ui.fitText(hint, 18f, list.width() - 80f), list.centerX(), list.centerY() + 26f, 18f, p.textDim, align = Ui.Align.CENTER)
    }

    // ---------------------------------------------------------------- 删除 / 清空

    private fun askDeleteTrip(t: TripRecord) {
        showConfirm("删除这条行程？", "${dayTimeFmt.format(Date(t.startAt))} · %.1f km · %s\n删除后本月汇总会立即重新计算，且无法恢复。".format(Locale.US, t.km, tripDurationText(t.minutes)), "删除") {
            ledger.deleteTrip(t.id)
            commit("已删除行程")
        }
    }

    private fun askDeleteFuel(f: FuelRecord) {
        showConfirm("删除这条加油记录？", "${dayFmt.format(Date(f.at))} · %.2f L · ¥%.2f\n删除后本月加油汇总会立即重新计算，且无法恢复。".format(Locale.US, f.liters, f.totalYuan), "删除") {
            ledger.deleteFuel(f.id)
            commit("已删除加油记录")
        }
    }

    private fun commit(message: String) {
        onLedgerChanged()
        onToast(message)
        invalidate()
    }

    private fun showConfirm(title: String, body: String, label: String, action: () -> Unit) {
        confirmTitle = title
        confirmBody = body
        confirmLabel = label
        confirmAction = action
        clearMenuOpen = false
        invalidate()
    }

    private fun drawClearMenu(c: Canvas) {
        val p = Skin.pal
        hits.clear()
        c.drawColor(0x66000000)
        val card = Ui.rect(600f, 300f, 1320f, 680f)
        Ui.card(c, card, 34f, strong = true)
        val month = TripLedger.currentMonthKey()
        val tripsMode = subTab == SUB_TRIPS
        Ui.text(c, if (tripsMode) "清空行程记录" else "清空加油记录", card.left + 40f, card.top + 48f, 30f, p.text, bold = true)
        Ui.text(c, "选择清空范围；删除后本月汇总会立即重新计算，无法恢复。", card.left + 40f, card.top + 92f, 17f, p.textDim)

        val items = mutableListOf<Triple<String, Boolean, () -> Unit>>()
        if (tripsMode) {
            val monthCount = ledger.monthSummary(month).count
            val allCount = ledger.trips.size
            val activeMonth = ledger.activeInScope(month)
            val activeAll = ledger.activeInScope(null)
            val mEnabled = monthCount > 0 || activeMonth
            val aEnabled = allCount > 0 || activeAll
            items.add(Triple("清空本月行程 · $monthCount 条" + (if (activeMonth) " + 进行中" else ""), mEnabled) {
                showConfirm(
                    "清空本月行程？",
                    "将删除本月已结算行程 $monthCount 条" + (if (activeMonth) "，并放弃当前进行中的行程" else "") +
                        "。删除后本月汇总会立即重新计算，且无法恢复。",
                    "确认清空",
                ) { ledger.clearTrips(month, System.currentTimeMillis()); commit("已清空本月行程") }
            })
            items.add(Triple("清空全部行程 · $allCount 条" + (if (activeAll) " + 进行中" else ""), aEnabled) {
                showConfirm(
                    "清空全部行程？",
                    "将删除全部已结算行程 $allCount 条" + (if (activeAll) "，并放弃当前进行中的行程" else "") +
                        "。删除后本月汇总会立即重新计算，且无法恢复。",
                    "确认清空",
                ) { ledger.clearTrips(null, System.currentTimeMillis()); commit("已清空全部行程") }
            })
        } else {
            val monthCount = ledger.monthFuelSummary(month).first
            val allCount = ledger.fuels.size
            items.add(Triple("清空本月加油 · $monthCount 条", monthCount > 0) {
                showConfirm("清空本月加油？", "将删除本月加油记录 $monthCount 条。删除后本月加油汇总会立即重新计算，且无法恢复。", "确认清空") {
                    ledger.clearFuels(month)
                    commit("已清空本月加油")
                }
            })
            items.add(Triple("清空全部加油 · $allCount 条", allCount > 0) {
                showConfirm("清空全部加油？", "将删除全部加油记录 $allCount 条。删除后本月加油汇总会立即重新计算，且无法恢复。", "确认清空") {
                    ledger.clearFuels(null)
                    commit("已清空全部加油")
                }
            })
        }

        var y = card.top + 130f
        for ((label, enabled, action) in items) {
            val r = Ui.rect(card.left + 40f, y, card.right - 40f, y + 60f)
            Ui.fillRound(c, r, 20f, p.surfaceSoft)
            Ui.text(c, label, r.left + 24f, r.centerY(), 22f, if (enabled) p.text else p.textFaint, bold = true)
            if (enabled) hit(r, action)
            y += 72f
        }
        y += 12f
        val cancel = Ui.rect(card.left + 40f, y, card.right - 40f, y + 60f)
        Ui.fillRound(c, cancel, 20f, p.surfaceSoft)
        Ui.text(c, "取消", cancel.centerX(), cancel.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(cancel) { clearMenuOpen = false; invalidate() }
    }

    private fun drawConfirm(c: Canvas) {
        val p = Skin.pal
        val action = confirmAction ?: return
        hits.clear()
        c.drawColor(0x66000000)
        val lines = wrapText(confirmBody, 20f, 800f)
        val h = 56f + 50f + lines.size * 32f + 36f + 60f + 40f
        val top = 520f - h / 2f
        val card = Ui.rect(500f, top, 1420f, top + h)
        Ui.card(c, card, 34f, strong = true)
        Ui.text(c, confirmTitle, card.left + 48f, top + 54f, 30f, p.text, bold = true)
        lines.forEachIndexed { i, line ->
            Ui.text(c, line, card.left + 48f, top + 106f + i * 32f, 20f, p.textDim)
        }
        val by = card.bottom - 40f - 60f
        val cancel = Ui.rect(card.left + 48f, by, card.left + 408f, by + 60f)
        Ui.fillRound(c, cancel, 20f, p.surfaceSoft)
        Ui.text(c, "取消", cancel.centerX(), cancel.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
        hit(cancel) { confirmAction = null; invalidate() }
        val ok = Ui.rect(card.left + 432f, by, card.right - 48f, by + 60f)
        Ui.fillRound(c, ok, 20f, p.danger)
        Ui.text(c, confirmLabel, ok.centerX(), ok.centerY(), 22f, 0xFFFFFFFF.toInt(), bold = true, align = Ui.Align.CENTER)
        hit(ok) {
            confirmAction = null
            action()
        }
    }

    // ---------------------------------------------------------------- tab 2：场景

    private fun drawScenes(c: Canvas) {
        val p = Skin.pal
        section(c, "一键场景", 316f)
        val gap = 24f
        val w = (CONTENT_R - CONTENT_L - gap * 2f) / 3f
        val top = 344f
        val h = 396f
        scenes.forEachIndexed { i, s ->
            val l = CONTENT_L + i * (w + gap)
            val r = Ui.rect(l, top, l + w, top + h)
            Ui.card(c, r, 28f)
            Ui.text(c, s.title, l + 28f, top + 48f, 30f, p.text, bold = true)
            Ui.text(c, s.desc, l + 28f, top + 90f, 18f, p.textDim)
            s.steps.forEachIndexed { idx, step ->
                val sy = top + 142f + idx * 36f
                Ui.circle(c, l + 34f, sy, 4f, p.accent)
                Ui.text(c, step, l + 50f, sy, 20f, p.text)
            }
            val btn = Ui.rect(l + 28f, top + h - 76f, r.right - 28f, top + h - 20f)
            Ui.fillRound(c, btn, 20f, p.accent)
            Ui.text(c, "一键应用", btn.centerX(), btn.centerY(), 22f, p.accentInk, bold = true, align = Ui.Align.CENTER)
            hit(r) { applyScene(s) }
        }
        if (sceneMessage.isNotEmpty()) {
            val mr = Ui.rect(CONTENT_L, 764f, CONTENT_R, 818f)
            Ui.fillRound(c, mr, 18f, p.accentSoft)
            Ui.text(c, Ui.fitText(sceneMessage, 19f, mr.width() - 44f), mr.left + 22f, mr.centerY(), 19f, p.accent, bold = true)
        }
        Ui.text(c, "场景通过 AdaptAPI 写入空调；未连接车辆时仅本地状态生效。", CONTENT_L, 852f, 16f, p.textDim)
    }

    private fun applyScene(s: Scene) {
        state.climate = s.apply(state.climate)
        onClimateChanged()
        sceneMessage = "已应用「${s.title}」 · ${state.lastVehicleWrite.ifBlank { "已更新空调本地状态" }}"
        invalidate()
    }

    // ---------------------------------------------------------------- 绘制辅助

    private fun section(c: Canvas, text: String, y: Float) {
        Ui.text(c, text, CONTENT_L, y, 18f, Skin.pal.textDim, bold = true)
    }

    private fun pillButton(c: Canvas, r: RectF, label: String, active: Boolean, action: () -> Unit) {
        val p = Skin.pal
        Ui.fillRound(c, r, r.height() / 2f, if (active) p.accent else p.surfaceSoft)
        Ui.text(c, label, r.centerX(), r.centerY(), 20f, if (active) p.accentInk else p.text, bold = active, align = Ui.Align.CENTER)
        hit(r, action)
    }

    private fun statTile(c: Canvas, r: RectF, label: String, value: String, unit: String, sub: String) {
        val p = Skin.pal
        Ui.fillRound(c, r, 24f, p.surfaceSoft)
        Ui.text(c, label, r.left + 22f, r.top + 30f, 17f, p.textDim, bold = true)
        val v = Ui.fitText(value, 44f, r.width() - 44f, bold = true)
        val vw = Ui.text(c, v, r.left + 22f, r.top + 78f, 44f, p.text, bold = true)
        if (unit.isNotEmpty()) {
            val ux = (r.left + 22f + vw + 8f).coerceAtMost(r.right - 22f - Ui.textWidth(unit, 16f))
            Ui.text(c, unit, ux, r.top + 88f, 16f, p.textDim)
        }
        Ui.text(c, Ui.fitText(sub, 14f, r.width() - 44f), r.left + 22f, r.top + 118f, 14f, p.textDim)
    }

    private fun hit(r: RectF, action: () -> Unit) {
        val clip = clipHitsTo
        if (clip != null) {
            val rr = RectF(r)
            if (!rr.intersect(clip)) return
            hits.add(rr to action)
        } else {
            hits.add(RectF(r) to action)
        }
    }

    private fun wrapText(text: String, size: Float, maxWidth: Float): List<String> {
        val out = mutableListOf<String>()
        for (para in text.split('\n')) {
            if (para.isEmpty()) {
                out.add("")
                continue
            }
            var line = ""
            for (ch in para) {
                val next = line + ch
                if (line.isNotEmpty() && Ui.textWidth(next, size) > maxWidth) {
                    out.add(line)
                    line = ch.toString()
                } else {
                    line = next
                }
            }
            if (line.isNotEmpty()) out.add(line)
        }
        return out
    }

    private fun tripDurationText(minutes: Int): String = when {
        minutes <= 0 -> "不到 1 分钟"
        minutes < 60 -> "$minutes 分钟"
        else -> "${minutes / 60} 小时 ${minutes % 60} 分"
    }

    private fun durationStat(minutes: Int): Pair<String, String> =
        if (minutes < 60) minutes.toString() to "分钟" else "%.1f".format(Locale.US, minutes / 60.0) to "小时"

    // ---------------------------------------------------------------- 触摸

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downY = event.y
                dragStartScroll = scrollY
                dragging = false
                val h = hits.lastOrNull { it.first.contains(event.x, event.y) }
                downHit = h?.second
                downRect = h?.first
                downInScroll = tab == TAB_LEDGER && confirmAction == null && !clearMenuOpen && maxScroll > 0f &&
                    event.x in CONTENT_L..CONTENT_R && event.y in LIST_TOP..LIST_BOTTOM
            }
            MotionEvent.ACTION_MOVE -> {
                if (downInScroll && !dragging && abs(event.y - downY) > 16f) dragging = true
                if (dragging) {
                    scrollY = (dragStartScroll - (event.y - downY)).coerceIn(0f, maxScroll)
                    invalidate()
                }
            }
            MotionEvent.ACTION_CANCEL -> resetTouch()
            MotionEvent.ACTION_UP -> {
                val action = downHit
                val rect = downRect
                val wasDragging = dragging
                resetTouch()
                if (!wasDragging && action != null && rect != null && rect.contains(event.x, event.y)) action()
                invalidate()
            }
        }
        return true
    }

    private fun resetTouch() {
        downHit = null
        downRect = null
        downInScroll = false
        dragging = false
    }
}
