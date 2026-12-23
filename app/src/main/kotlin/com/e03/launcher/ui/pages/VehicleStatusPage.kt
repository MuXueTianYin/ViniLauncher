package com.e03.launcher.ui.pages

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import com.e03.launcher.core.ClimateScenes
import com.e03.launcher.core.ClimateState
import com.e03.launcher.core.DeskState
import com.e03.launcher.core.FuelRecord
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.Refuel
import com.e03.launcher.core.ServiceLedger
import com.e03.launcher.core.ServiceRecord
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
 * 车辆状态浮层：首页续航卡进入。
 * Tab：车况 / 行程账本 / 保养 / 场景。胎压只在首页胎压卡展示，本页不再重复。
 * 保养数据来自 [ServiceLedger]；行程来自 [TripLedger]。1920×1080 Canvas 自绘。
 */
class VehicleStatusPage(
    context: Context,
    private val prefs: Prefs,
    private val state: DeskState,
    private val ledger: TripLedger,
    private val services: ServiceLedger,
    initialTab: Int = TAB_STATUS,
    initialSubTab: Int = SUB_TRIPS,
    private val onLedgerChanged: () -> Unit,
    private val onServicesChanged: () -> Unit,
    private val onClimateChanged: () -> Unit,
    private val onOpenFuelEstimate: () -> Unit,
    private val onOpenFuelEntry: (String?) -> Unit,
    private val onOpenServiceEntry: () -> Unit,
    private val onToast: (String) -> Unit,
    private val close: () -> Unit,
) : View(context) {

    companion object {
        const val TAB_STATUS = 0
        const val TAB_LEDGER = 1
        const val TAB_SERVICE = 2
        const val TAB_SCENES = 3
        const val SUB_TRIPS = 0
        const val SUB_FUELS = 1

        private const val CONTENT_L = 280f
        private const val CONTENT_R = 1640f
        private const val LIST_TOP = 574f
        private const val LIST_BOTTOM = 910f
        private const val ROW_H = 76f
        private const val ROW_GAP = 8f
        /** 相对 v0.26 原面板整体上移，给顶栏更多呼吸感。 */
        private const val DY = 24f
    }

    private val scenes = ClimateScenes.presets

    private var tab = initialTab.coerceIn(0, 3)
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
        val panel = Ui.rect(220f, 72f - DY, 1700f, 1008f - DY)
        Ui.card(canvas, panel, 40f, strong = true)
        Ui.text(canvas, "车辆状态", CONTENT_L, 134f - DY, 40f, p.text, bold = true)
        val subtitle = when (tab) {
            TAB_LEDGER -> "本地记录 · 费用按油价估算"
            TAB_SERVICE -> "保养后记一笔 · 里程默认带入车机"
            TAB_SCENES -> "一键空调场景 · 通过 AdaptAPI 写入"
            else -> if (state.vehicleReal) state.vehicleSource else "车辆未连接 · 可手动估算加油"
        }
        Ui.text(canvas, Ui.fitText(subtitle, 20f, 980f), CONTENT_L, 176f - DY, 20f, p.textDim)
        pillButton(canvas, Ui.rect(1536f, 100f - DY, 1640f, 156f - DY), "关闭", active = false) { close() }
        val tabLabels = listOf("车况", "行程账本", "保养", "场景")
        val tabRects = listOf(
            Ui.rect(280f, 212f - DY, 420f, 270f - DY),
            Ui.rect(430f, 212f - DY, 630f, 270f - DY),
            Ui.rect(640f, 212f - DY, 780f, 270f - DY),
            Ui.rect(790f, 212f - DY, 930f, 270f - DY),
        )
        for (i in tabLabels.indices) {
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
            TAB_SERVICE -> drawService(canvas)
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
        val top = 296f - DY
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
            if (v.odoKm != null) "行程入账与保养默认里程" else "暂无里程读数",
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
        // 加满估算区：标题/金额/油量 chips 分行，避免标签与百分比胶囊重叠、超出卡片底边
        val fuelTop = 458f - DY
        val fuelBottom = 708f - DY
        Ui.fillRound(c, Ui.rect(CONTENT_L, fuelTop, CONTENT_R, fuelBottom), 30f, p.surfaceSoft)
        Ui.text(c, "加满估算", 310f, fuelTop + 36f, 26f, p.text, bold = true)
        val grade = lastFuel?.let { "${it.grade}#   " }.orEmpty()
        Ui.text(c, "$source $tank L   ·   $grade$oil", 470f, fuelTop + 36f, 21f, p.textDim)
        Ui.text(c, "预计费用", 310f, fuelTop + 88f, 20f, p.textDim)
        Ui.text(c, "需加油量", 660f, fuelTop + 88f, 20f, p.textDim)
        Ui.text(c, "¥ ${result?.cost ?: "—"}", 310f, fuelTop + 138f, 44f, p.accent, bold = true)
        Ui.text(c, "${liters ?: "—"} L", 660f, fuelTop + 138f, 40f, p.text, bold = true)
        val label = when {
            left.isBlank() -> "选择剩余油量"
            auto -> "车辆剩余 $left%"
            else -> "手动剩余 $left${if (pct) "%" else " L"}"
        }
        val chipTop = fuelTop + 178f
        val chipBottom = fuelTop + 236f
        Ui.text(c, label, 310f, chipTop + 29f, 20f, p.text, bold = true)
        listOf(10, 25, 50, 75).forEachIndexed { i, level ->
            val x = 560f + i * 118f
            pillButton(c, Ui.rect(x, chipTop, x + 106f, chipBottom), "$level%", !auto && pct && left == level.toString()) {
                remaining = level.toString()
                percent = true
            }
        }
        if (live != null) pillButton(c, Ui.rect(1040f, chipTop, 1156f, chipBottom), "车辆", auto) { remaining = "" }
        val edit = if (rate.isBlank()) "设置油价" else "调整油价与油量"
        pillButton(c, Ui.rect(1250f, fuelTop + 22f, 1610f, fuelTop + 86f), edit, result == null, onOpenFuelEstimate)
        val carry = liters?.takeIf { it.toDouble() > 0 && result != null }
        pillButton(c, Ui.rect(1250f, fuelTop + 98f, 1610f, fuelTop + 162f), if (carry != null) "带入加油记录" else "＋ 记录加油", carry != null) {
            onOpenFuelEntry(carry)
        }
        Ui.text(c, "以加油机实际读数为准", 1430f, chipTop + 29f, 17f, p.textDim, align = Ui.Align.CENTER)

        // 底部：最近保养（入口）+ 座舱空调；胎压仅首页胎压卡展示，避免与续航链路重复
        val bottomTop = 728f - DY
        val bottomBottom = 934f - DY
        val mid = (CONTENT_L + CONTENT_R) / 2f
        val svc = Ui.rect(CONTENT_L, bottomTop, mid - 10f, bottomBottom)
        Ui.fillRound(c, svc, 26f, p.surfaceSoft)
        Ui.text(c, "最近保养", svc.left + 24f, svc.top + 32f, 18f, p.textDim, bold = true)
        val latest = services.latest()
        if (latest == null) {
            Ui.text(c, "还没有保养记录", svc.left + 24f, svc.top + 78f, 26f, p.text, bold = true)
            Ui.text(c, "保养后点此记录 · 里程自动带入", svc.left + 24f, svc.top + 118f, 17f, p.textDim)
        } else {
            val odo = latest.odometerKm?.let { "$it km" } ?: "里程未填"
            Ui.text(c, odo, svc.left + 24f, svc.top + 78f, 28f, p.text, bold = true)
            Ui.text(
                c,
                Ui.fitText(latest.itemsLabel(), 18f, svc.width() - 48f),
                svc.left + 24f, svc.top + 118f, 18f, p.textDim,
            )
            val since = services.kmSinceLatest(v.odoKm)
            val sub = buildString {
                append(dayFmt.format(Date(latest.at)))
                if (since != null) append(" · 已行驶 $since km")
                if (latest.costYuan > 0) append(" · ¥%.0f".format(Locale.US, latest.costYuan))
            }
            Ui.text(c, Ui.fitText(sub, 16f, svc.width() - 48f), svc.left + 24f, svc.top + 152f, 16f, p.textDim)
        }
        hit(svc) { tab = TAB_SERVICE; scrollY = 0f }

        val info = Ui.rect(mid + 10f, bottomTop, CONTENT_R, bottomBottom)
        Ui.fillRound(c, info, 26f, p.surfaceSoft)
        Ui.text(c, "座舱空调", info.left + 24f, info.top + 32f, 18f, p.textDim, bold = true)
        val cl = state.climate
        val summary = if (cl.power) {
            "%.1f°C · %s · 风量 %d 档%s".format(Locale.US, cl.driverTemp, if (cl.ac) "A/C 开" else "A/C 关", cl.fan, if (cl.recirc) " · 内循环" else "")
        } else {
            "空调已关闭"
        }
        Ui.text(c, summary, info.left + 24f, info.top + 78f, 26f, p.text, bold = true)
        val driveLabel = state.driveModeLabel
        Ui.text(
            c,
            Ui.fitText(
                "主驾加热 ${cl.driverHeat} · 通风 ${cl.driverVent} · ${if (cl.auto) "AUTO" else "手动"} · $driveLabel",
                16f, info.width() - 48f,
            ),
            info.left + 24f, info.top + 122f, 16f, p.textDim,
        )
        Ui.text(
            c,
            Ui.fitText("胎压见首页胎压卡 · 车控：${state.lastVehicleWrite.ifBlank { "—" }}", 15f, info.width() - 48f),
            info.left + 24f, info.top + 156f, 15f, p.textDim,
        )
    }

    // ---------------------------------------------------------------- tab 1：行程账本

    private fun drawLedger(c: Canvas) {
        val y0 = 300f - DY
        pillButton(c, Ui.rect(CONTENT_L, y0, CONTENT_L + 140f, y0 + 58f), "行程", active = subTab == SUB_TRIPS) { switchSub(SUB_TRIPS) }
        pillButton(c, Ui.rect(CONTENT_L + 148f, y0, CONTENT_L + 288f, y0 + 58f), "加油", active = subTab == SUB_FUELS) { switchSub(SUB_FUELS) }
        pillButton(c, Ui.rect(760f, y0, 990f, y0 + 58f), "＋ 记录加油", active = true) { onOpenFuelEntry(null) }
        pillButton(c, Ui.rect(1192f, y0, 1348f, y0 + 58f), "最近记录", active = !showAll) { if (showAll) { showAll = false; scrollY = 0f } }
        pillButton(c, Ui.rect(1356f, y0, 1512f, y0 + 58f), "全部记录", active = showAll) { if (!showAll) { showAll = true; scrollY = 0f } }
        pillButton(c, Ui.rect(1520f, y0, 1640f, y0 + 58f), "清空", active = false) { clearMenuOpen = true }
        if (subTab == SUB_TRIPS) drawTripLedger(c) else drawFuelLedger(c)
        val p = Skin.pal
        val footerY = 958f - DY
        val footerLeft = if (subTab == SUB_TRIPS) "停车 10 分钟或熄火 30 秒后自动入账 · 费用为估算油费" else "手动录入 · 总价自动算 · 只存本地"
        Ui.text(c, footerLeft, CONTENT_L, footerY, 16f, p.textDim)
        val count = if (subTab == SUB_TRIPS) {
            if (showAll) ledger.trips.size else ledger.recentTrips(4).size
        } else {
            if (showAll) ledger.fuels.size else ledger.allFuels().take(4).size
        }
        val footerRight = if (showAll) "共 $count 条 · 可上下滑动" else "$count 条 · 最近 4 条"
        Ui.text(c, footerRight, CONTENT_R, footerY, 16f, p.textDim, align = Ui.Align.RIGHT)
    }

    // ---------------------------------------------------------------- tab 2：保养

    private fun drawService(c: Canvas) {
        val p = Skin.pal
        val y0 = 300f - DY
        pillButton(c, Ui.rect(CONTENT_L, y0, CONTENT_L + 200f, y0 + 58f), "＋ 记录保养", active = true, onOpenServiceEntry)
        pillButton(c, Ui.rect(1192f, y0, 1348f, y0 + 58f), "最近记录", active = !showAll) { if (showAll) { showAll = false; scrollY = 0f } }
        pillButton(c, Ui.rect(1356f, y0, 1512f, y0 + 58f), "全部记录", active = showAll) { if (!showAll) { showAll = true; scrollY = 0f } }
        pillButton(c, Ui.rect(1520f, y0, 1640f, y0 + 58f), "清空", active = false) { clearMenuOpen = true }

        val latest = services.latest()
        val since = services.kmSinceLatest(state.vehicle.odoKm)
        val gap = 16f
        val w = (CONTENT_R - CONTENT_L - gap * 2f) / 3f
        val top = 376f - DY
        val h = 140f
        statTile(
            c, Ui.rect(CONTENT_L, top, CONTENT_L + w, top + h), "最近里程",
            latest?.odometerKm?.toString() ?: "—", "km",
            latest?.let { dayFmt.format(Date(it.at)) } ?: "保养后记一笔",
        )
        statTile(
            c, Ui.rect(CONTENT_L + w + gap, top, CONTENT_L + w * 2 + gap, top + h), "已行驶",
            since?.toString() ?: "—", "km",
            if (since != null) "距上次保养" else "需车机里程与上次记录",
        )
        statTile(
            c, Ui.rect(CONTENT_R - w, top, CONTENT_R, top + h), "保养次数",
            services.records.size.toString(), "次",
            "最多保留 ${ServiceLedger.MAX_RECORDS} 条",
        )

        val list = Ui.rect(CONTENT_L, LIST_TOP, CONTENT_R, LIST_BOTTOM)
        val rows = if (showAll) services.all() else services.recent(4)
        if (rows.isEmpty()) {
            drawEmpty(c, list, "还没有保养记录", "点上方「＋ 记录保养」，选预设项目或手填；里程默认带入车机总里程。")
        } else {
            drawScrollList(c, list, rows.size) { i, row ->
                serviceRow(c, row, rows[i]) { askDeleteService(rows[i]) }
            }
        }
        val footerY = 958f - DY
        Ui.text(c, "胎压请看首页胎压卡 · 保养只存本地", CONTENT_L, footerY, 16f, p.textDim)
        val footerRight = if (showAll) "共 ${rows.size} 条 · 可上下滑动" else "${rows.size} 条 · 最近 4 条"
        Ui.text(c, footerRight, CONTENT_R, footerY, 16f, p.textDim, align = Ui.Align.RIGHT)
    }

    private fun serviceRow(c: Canvas, r: RectF, s: ServiceRecord, onDelete: () -> Unit) {
        val p = Skin.pal
        Ui.fillRound(c, r, 22f, p.surfaceSoft)
        val odo = s.odometerKm?.let { "$it km" } ?: "里程未填"
        Ui.text(c, dayFmt.format(Date(s.at)), r.left + 22f, r.top + 26f, 23f, p.text, bold = true)
        Ui.text(c, odo, r.right - 112f, r.top + 26f, 22f, p.accent, bold = true, align = Ui.Align.RIGHT)
        val cost = if (s.costYuan > 0) " · ¥%.0f".format(Locale.US, s.costYuan) else ""
        val note = if (s.note.isNotBlank()) " · ${s.note}" else ""
        val detail = s.itemsLabel() + cost + note
        Ui.text(c, Ui.fitText(detail, 17f, r.width() - 250f), r.left + 22f, r.top + 56f, 17f, p.textDim)
        deleteButton(c, r, onDelete)
    }

    private fun askDeleteService(s: ServiceRecord) {
        val odo = s.odometerKm?.let { "$it km · " }.orEmpty()
        showConfirm(
            "删除这条保养？",
            "${dayFmt.format(Date(s.at))} · $odo${s.itemsLabel()}\n删除后无法恢复。",
            "删除",
        ) {
            services.delete(s.id)
            onServicesChanged()
            onToast("已删除保养记录")
            invalidate()
        }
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
        val top = 376f - DY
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
            "¥%.0f".format(Locale.US, sum.costYuan), "", "按油价估算",
        )
        val (durValue, durUnit) = durationStat(sum.minutes)
        statTile(
            c, Ui.rect(CONTENT_R - w, top, CONTENT_R, top + h), "本月时长",
            durValue, durUnit, "停车/熄火后自动入账",
        )

        val active = ledger.currentTrip()
        if (active != null) {
            val br = Ui.rect(CONTENT_L, 528f - DY, CONTENT_R, 582f - DY)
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
        val top = 376f - DY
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
        if (tab == TAB_SERVICE) {
            Ui.text(c, "清空保养记录", card.left + 40f, card.top + 48f, 30f, p.text, bold = true)
            Ui.text(c, "删除后无法恢复。", card.left + 40f, card.top + 92f, 17f, p.textDim)
            val allCount = services.records.size
            val clearAll = Ui.rect(card.left + 40f, card.top + 140f, card.right - 40f, card.top + 200f)
            Ui.fillRound(c, clearAll, 20f, p.surfaceSoft)
            Ui.text(c, "清空全部保养 · $allCount 条", clearAll.left + 24f, clearAll.centerY(), 22f, if (allCount > 0) p.text else p.textFaint, bold = true)
            if (allCount > 0) {
                hit(clearAll) {
                    showConfirm("清空全部保养？", "将删除全部保养记录 $allCount 条，且无法恢复。", "确认清空") {
                        services.clear()
                        onServicesChanged()
                        onToast("已清空保养记录")
                        invalidate()
                    }
                }
            }
            val cancel = Ui.rect(card.left + 40f, card.top + 230f, card.right - 40f, card.top + 290f)
            Ui.fillRound(c, cancel, 20f, p.surfaceSoft)
            Ui.text(c, "取消", cancel.centerX(), cancel.centerY(), 22f, p.text, bold = true, align = Ui.Align.CENTER)
            hit(cancel) { clearMenuOpen = false; invalidate() }
            return
        }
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
        section(c, "一键场景", 316f - DY)
        val gap = 24f
        val w = (CONTENT_R - CONTENT_L - gap * 2f) / 3f
        val top = 344f - DY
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
            val mr = Ui.rect(CONTENT_L, 764f - DY, CONTENT_R, 818f - DY)
            Ui.fillRound(c, mr, 18f, p.accentSoft)
            Ui.text(c, Ui.fitText(sceneMessage, 19f, mr.width() - 44f), mr.left + 22f, mr.centerY(), 19f, p.accent, bold = true)
        }
        Ui.text(c, "场景通过 AdaptAPI 写入空调；未连接车辆时仅本地状态生效。", CONTENT_L, 852f - DY, 16f, p.textDim)
    }

    private fun applyScene(s: ClimateScenes.Scene) {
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
        Ui.text(c, label, r.left + 22f, r.top + 28f, 17f, p.textDim, bold = true)
        // 大数字与单位同一基线；副文案单独一行，避免长说明压住数值
        val valueMax = (r.width() - 44f - if (unit.isEmpty()) 0f else Ui.textWidth(unit, 16f) + 12f).coerceAtLeast(80f)
        val v = Ui.fitText(value, 40f, valueMax, bold = true)
        val vw = Ui.text(c, v, r.left + 22f, r.top + 72f, 40f, p.text, bold = true)
        if (unit.isNotEmpty()) {
            val ux = r.left + 22f + vw + 8f
            Ui.text(c, unit, ux, r.top + 78f, 16f, p.textDim)
        }
        Ui.text(c, Ui.fitText(sub, 14f, r.width() - 44f), r.left + 22f, r.top + 116f, 14f, p.textDim)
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
                downInScroll = (tab == TAB_LEDGER || tab == TAB_SERVICE) && confirmAction == null && !clearMenuOpen && maxScroll > 0f &&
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
