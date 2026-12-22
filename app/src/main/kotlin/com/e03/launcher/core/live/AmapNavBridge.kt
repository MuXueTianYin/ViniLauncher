package com.e03.launcher.core.live

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import com.e03.launcher.core.NavState
import com.e03.launcher.core.SplitScreen
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil

/**
 * 高德车机标准广播桥接：引导帧 / 日夜帧接收，以及「回家 / 公司」一键导航触发。
 * 地址只使用高德内已保存的家/公司，桌面不另存坐标。
 */
object AmapNavBridge {
    const val ACTION_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND"
    const val ACTION_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV"
    private const val KEY_TYPE = "KEY_TYPE"
    private const val EXTRA_STATE = "EXTRA_STATE"
    private const val EXTRA_ICON = "ICON"
    private const val EXTRA_SEG = "SEG_REMAIN_DIS"
    private const val EXTRA_CUR = "CUR_ROAD_NAME"
    private const val EXTRA_NEXT = "NEXT_ROAD_NAME"
    private const val EXTRA_REMAIN_TIME = "ROUTE_REMAIN_TIME"
    private const val EXTRA_REMAIN_DIS = "ROUTE_REMAIN_DIS"
    private const val EXTRA_SOURCE = "SOURCE_APP"
    private const val SOURCE_APP = "E03Launcher"

    /** 高德标准协议：导航到家 / 公司（协议 PDF 与社区常用值）。 */
    const val KEY_GO_HOME = 10040
    const val KEY_GO_COMPANY = 10042

    /** 高德桌面小部件动作（SuperLingFans 等实测可用）。 */
    const val ACTION_WIDGET_HOME = "AUTO_WIDGET_GO_HOME"
    const val ACTION_WIDGET_COMPANY = "AUTO_WIDGET_GO_COMPANY"

    /** E03 原车导航小部件动作（实车 logcat：`ecarx.navi.GO_HOME/GO_COMPANY`）。 */
    const val ACTION_ECARX_HOME = "ecarx.navi.GO_HOME"
    const val ACTION_ECARX_COMPANY = "ecarx.navi.GO_COMPANY"

    enum class Favorite { HOME, COMPANY }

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

    /** 15 秒内没有新的高德广播就认为导航已结束，交还给本地空态。 */
    fun consume(): NavState? {
        val value = current ?: return null
        return if (System.currentTimeMillis() - lastAt <= 15_000L) value else null
    }

    /** 一键导航回家（高德内已设家地址）。 */
    fun navigateHome(context: Context): Boolean = navigateFavorite(context, Favorite.HOME)

    /** 一键导航去公司（高德内已设公司地址）。 */
    fun navigateCompany(context: Context): Boolean = navigateFavorite(context, Favorite.COMPANY)

    fun navigateFavorite(context: Context, favorite: Favorite): Boolean {
        val pkg = resolveAmapPackage(context)
        val keyType = if (favorite == Favorite.HOME) KEY_GO_HOME else KEY_GO_COMPANY
        val widget = if (favorite == Favorite.HOME) ACTION_WIDGET_HOME else ACTION_WIDGET_COMPANY
        val ecarx = if (favorite == Favorite.HOME) ACTION_ECARX_HOME else ACTION_ECARX_COMPANY
        val label = if (favorite == Favorite.HOME) "家" else "公司"

        sendStandard(context, pkg, keyType)
        sendNamed(context, pkg, widget)
        sendNamed(context, pkg, ecarx)
        // OEM 小部件有时不绑包名，补一次隐式广播
        sendNamed(context, null, ecarx)

        val launched = launchAmap(context, pkg)
        Logx.i(
            LogTags.NAV_UI,
            "一键导航到$label",
            "pkg" to (pkg ?: "none"),
            "keyType" to keyType,
            "launched" to launched,
        )
        return pkg != null || launched
    }

    internal fun resolveAmapPackage(context: Context): String? {
        val pm = context.packageManager
        SplitScreen.AMAP_PACKAGES.firstOrNull {
            pm.getLaunchIntentForPackage(it) != null
        }?.let { return it }
        return pm.getInstalledPackages(0)
            .asSequence()
            .map { it.packageName }
            .firstOrNull { it.startsWith("com.autonavi.") && pm.getLaunchIntentForPackage(it) != null }
    }

    internal fun glanceText(icon: Int, distanceText: String, nextRoad: String, currentRoad: String): String {
        val road = nextRoad.ifEmpty { currentRoad }
        val arrow = turnArrow(icon)
        return when {
            road.isNotEmpty() && distanceText.isNotEmpty() && distanceText != "—" ->
                "$arrow $distanceText · $road"
            road.isNotEmpty() -> "$arrow $road"
            distanceText.isNotEmpty() && distanceText != "—" -> "$arrow $distanceText"
            else -> arrow
        }
    }

    internal fun turnArrow(icon: Int): String = when (icon) {
        8 -> "↩"
        in setOf(2, 4, 6, 65) -> "←"
        in setOf(3, 5, 7, 66) -> "→"
        else -> "↑"
    }

    private fun sendStandard(context: Context, pkg: String?, keyType: Int) {
        val intent = Intent(ACTION_RECV)
            .putExtra(KEY_TYPE, keyType)
            .putExtra(EXTRA_SOURCE, SOURCE_APP)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        if (!pkg.isNullOrBlank()) intent.setPackage(pkg)
        runCatching { context.sendBroadcast(intent) }
    }

    private fun sendNamed(context: Context, pkg: String?, action: String) {
        val intent = Intent(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
        if (!pkg.isNullOrBlank()) intent.setPackage(pkg)
        runCatching { context.sendBroadcast(intent) }
    }

    private fun launchAmap(context: Context, pkg: String?): Boolean {
        val target = pkg ?: return false
        val launch = context.packageManager.getLaunchIntentForPackage(target) ?: return false
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        return runCatching {
            context.startActivity(launch)
            true
        }.getOrDefault(false)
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
        val road = nextRoad.ifEmpty { currentRoad }
        current = NavState(
            instruction = instruction(icon, road),
            distanceText = distanceText,
            remainText = remainText,
            remainMin = if (remainSeconds <= 0) 0 else ceil(remainSeconds / 60f).toInt(),
            eta = eta,
            destination = road,
            avgSpeed = "",
            glanceText = glanceText(icon, distanceText, nextRoad, currentRoad),
            turnIcon = icon,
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
