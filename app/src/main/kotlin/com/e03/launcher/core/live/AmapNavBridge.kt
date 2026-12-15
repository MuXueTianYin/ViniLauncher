package com.e03.launcher.core.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.e03.launcher.core.NavState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

/** 高德车机标准广播桥接：只取引导帧与日夜帧，收不到广播时保留本地模拟导航。 */
object AmapNavBridge {
    private const val ACTION_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND"
    private const val KEY_TYPE = "KEY_TYPE"
    private const val EXTRA_STATE = "EXTRA_STATE"
    private const val EXTRA_ICON = "ICON"
    private const val EXTRA_SEG = "SEG_REMAIN_DIS"
    private const val EXTRA_CUR = "CUR_ROAD_NAME"
    private const val EXTRA_NEXT = "NEXT_ROAD_NAME"
    private const val EXTRA_REMAIN_TIME = "ROUTE_REMAIN_TIME"
    private const val EXTRA_REMAIN_DIS = "ROUTE_REMAIN_DIS"

    @Volatile
    var current: NavState? = null
        private set

    @Volatile
    var night: Boolean? = null
        private set

    @Volatile
    private var lastAt = 0L

    private var registered = false
    private val timeFormat = SimpleDateFormat("HH:mm", Locale.getDefault())

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.getIntExtra(KEY_TYPE, -1)) {
                10019 -> when (intent.getIntExtra(EXTRA_STATE, -1)) {
                    37 -> night = false
                    38 -> night = true
                }
                10001, 10003, 12205 -> parseGuide(intent)
            }
        }
    }

    fun start(context: Context) {
        if (registered) return
        runCatching { context.registerReceiver(receiver, IntentFilter(ACTION_SEND)) }
        registered = true
    }

    fun stop(context: Context) {
        if (!registered) return
        runCatching { context.unregisterReceiver(receiver) }
        registered = false
    }

    /** 15 秒内没有新的高德广播就认为导航已结束，交还给本地模拟数据。 */
    fun consume(): NavState? {
        val value = current ?: return null
        return if (System.currentTimeMillis() - lastAt <= 15_000L) value else null
    }

    private fun parseGuide(intent: Intent) {
        val icon = intent.getIntExtra(EXTRA_ICON, -1)
        val currentRoad = intent.getStringExtra(EXTRA_CUR).orEmpty()
        val nextRoad = intent.getStringExtra(EXTRA_NEXT).orEmpty()
        if (icon <= 0 || (currentRoad.isEmpty() && nextRoad.isEmpty())) return
        val segment = intent.getIntExtra(EXTRA_SEG, -1)
        val distanceText = when {
            segment >= 1000 -> String.format(Locale.CHINA, "%.1f km", segment / 1000f)
            segment >= 0 -> "$segment 米"
            else -> "—"
        }
        val remainSeconds = intent.getIntExtra(EXTRA_REMAIN_TIME, 0).coerceAtLeast(0)
        val remainMeters = intent.getIntExtra(EXTRA_REMAIN_DIS, 0).coerceAtLeast(0)
        val remainText = if (remainMeters >= 1000) String.format(Locale.CHINA, "%.1f km", remainMeters / 1000f)
        else if (remainMeters > 0) "$remainMeters m" else "—"
        val eta = timeFormat.format(Date(System.currentTimeMillis() + remainSeconds * 1000L))
        current = NavState(
            instruction = instruction(icon, nextRoad.ifEmpty { currentRoad }),
            distanceText = distanceText,
            remainText = remainText,
            remainMin = if (remainSeconds <= 0) 0 else ceil(remainSeconds / 60f).toInt(),
            eta = eta,
            destination = currentRoad,
            avgSpeed = "",
        )
        lastAt = System.currentTimeMillis()
    }

    internal fun instruction(icon: Int, road: String): String {
        val direction = when (icon) {
            8 -> "掉头"
            in setOf(2, 4, 6, 65) -> "向左"
            in setOf(3, 5, 7, 66) -> "向右"
            else -> "直行"
        }
        return if (road.isEmpty()) direction else "${direction}进入$road"
    }
}
