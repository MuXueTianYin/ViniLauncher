package com.e03.launcher.core

data class AppItem(val name: String, val color: Int)

data class MediaTrack(
    val title: String,
    val artist: String,
    val durationMs: Long,
    val prevLine: String = "",
    val mainLine: String = "",
)

/** 媒体状态：真实 MediaSession 快照；无会话时用 [IDLE] 表示空态，不伪造曲目。 */
data class MediaState(
    val tracks: List<MediaTrack>,
    val index: Int = 0,
    val playing: Boolean = true,
    val positionMs: Long = 0L,
    val source: String = "网易云音乐",
    val real: Boolean = false,
    var artwork: Any? = null,
    var sourceId: String = "generic",
    var lyrics: LyricTimeline? = null,
    var lyricIndex: Int = -1,
    var lyricWipe: Float = 0f,
    var lyricPending: Boolean = false,
) {
    val track: MediaTrack get() = tracks[index.coerceIn(0, tracks.lastIndex)]

    /** 是否真的有一首在播/暂停的歌（空态时 false）。 */
    val hasTrack: Boolean get() = track.title.isNotEmpty()

    fun togglePlay(): MediaState = copy(playing = !playing)

    fun next(): MediaState = copy(index = (index + 1) % tracks.size, positionMs = 0L)

    fun prev(): MediaState = copy(index = (index - 1 + tracks.size) % tracks.size, positionMs = 0L)

    fun advance(deltaMs: Long): MediaState {
        if (!playing || deltaMs <= 0L) return this
        val nextPos = positionMs + deltaMs
        if (nextPos >= track.durationMs) {
            return copy(index = (index + 1) % tracks.size, positionMs = 0L)
        }
        return copy(positionMs = nextPos)
    }

    companion object {
        /** 未连接播放器（或会话消失）时的空态：曲目为空、不推进进度。 */
        val IDLE: MediaState = MediaState(
            tracks = listOf(MediaTrack("", "", 0L)),
            playing = false,
            positionMs = 0L,
            source = "未连接播放器",
            real = false,
        )
    }
}

data class NavState(
    val instruction: String = "右转进入滨江大道",
    val distanceText: String = "300 米后",
    val remainText: String = "4.2 km",
    val remainMin: Int = 12,
    val eta: String = "10:05",
    val destination: String = "公司 · 科技园",
    val avgSpeed: String = "32 km/h",
    /** 顶部状态栏短文案，如「← 320 米 · 人民路」；空表示无可用瞥视。 */
    val glanceText: String = "",
    val turnIcon: Int = 0,
)

data class WeatherState(
    val city: String = "广州市",
    val tempC: Int = 19,
    val condition: String = "晴",
    val airQuality: String = "空气良",
    val altitudeM: Int = 800,
)

data class VehicleState(
    val rangeKm: Int? = null,
    val fuelPct: Int? = null,
    /** 四轮胎压 kPa；空列表表示未读到，禁止填演示数。 */
    val tiresKpa: List<Int> = emptyList(),
    val tireWarnings: List<Int> = emptyList(),
    val odoKm: Int? = null,
)

/** 模拟空调状态：温度 16.0–30.0 步进 0.5；主驾加热 / 通风互斥；SYNC 同步主副驾。 */
data class ClimateState(
    val power: Boolean = true,
    val driverTemp: Float = 23.5f,
    val passengerTemp: Float = 23.5f,
    val fan: Int = 3,
    val ac: Boolean = true,
    val auto: Boolean = false,
    val recirc: Boolean = false,
    val sync: Boolean = false,
    val defrostFront: Boolean = false,
    val defrostRear: Boolean = false,
    val driverHeat: Int = 0,
    val passengerHeat: Int = 0,
    val driverVent: Int = 0,
    val blowingMask: Int = 3,
    val fanAuto: Boolean = false,
) {
    fun adjustTemp(driver: Boolean, delta: Float): ClimateState {
        if (!power) return this
        if (sync) {
            val both = clampTemp(driverTemp + delta)
            return copy(driverTemp = both, passengerTemp = both)
        }
        return if (driver) copy(driverTemp = clampTemp(driverTemp + delta))
        else copy(passengerTemp = clampTemp(passengerTemp + delta))
    }

    fun setFan(level: Int): ClimateState = if (!power) this else copy(fan = level.coerceIn(FAN_MIN, FAN_MAX), fanAuto = false)

    fun setBlowingMask(mask: Int): ClimateState =
        if (!power || mask <= 0) this else copy(blowingMask = mask.coerceIn(1, 7))

    fun toggleMaxFan(): ClimateState {
        if (!power) return this
        val target = if (fan >= FAN_MAX) FAN_DEFAULT else FAN_MAX
        return copy(fan = target, fanAuto = false)
    }

    fun togglePower(): ClimateState = copy(power = !power)

    fun toggleAc(): ClimateState = if (!power) this else copy(ac = !ac)

    fun toggleAuto(): ClimateState = if (!power) this else copy(auto = !auto)

    fun toggleRecirc(): ClimateState = if (!power) this else copy(recirc = !recirc)

    fun toggleSync(): ClimateState = when {
        !power -> this
        // 开启 SYNC 时副驾立即对齐主驾温度
        !sync -> copy(sync = true, passengerTemp = driverTemp)
        else -> copy(sync = false)
    }

    fun toggleDefrostFront(): ClimateState = if (!power) this else copy(defrostFront = !defrostFront)

    fun toggleDefrostRear(): ClimateState = if (!power) this else copy(defrostRear = !defrostRear)

    fun cycleDriverHeat(): ClimateState {
        if (!power) return this
        val level = (driverHeat + 1) % 4
        return copy(driverHeat = level, driverVent = if (level > 0) 0 else driverVent)
    }

    fun cyclePassengerHeat(): ClimateState =
        if (!power) this else copy(passengerHeat = (passengerHeat + 1) % 4)

    fun cycleDriverVent(): ClimateState {
        if (!power) return this
        val level = (driverVent + 1) % 4
        return copy(driverVent = level, driverHeat = if (level > 0) 0 else driverHeat)
    }

    private fun clampTemp(value: Float): Float = value.coerceIn(TEMP_MIN, TEMP_MAX)

    companion object {
        const val TEMP_MIN = 16f
        const val TEMP_MAX = 31f
        const val TEMP_STEP = 0.5f
        const val FAN_MIN = 1
        const val FAN_MAX = 7
        const val FAN_DEFAULT = 3
    }
}

object MockData {
    val apps: List<AppItem> = listOf(
        AppItem("Lawnchair", 0xFF20A76B.toInt()),
        AppItem("相机", 0xFF2E7BF6.toInt()),
        AppItem("浏览器", 0xFF2F80ED.toInt()),
        AppItem("图库", 0xFF8B5CF6.toInt()),
        AppItem("导航", 0xFF3E9BFF.toInt()),
        AppItem("音乐", 0xFFE05B7A.toInt()),
        AppItem("播客", 0xFFF29F4B.toInt()),
        AppItem("电话", 0xFF43C28B.toInt()),
        AppItem("蓝牙", 0xFF5B8DEF.toInt()),
        AppItem("收音机", 0xFF9B7BEA.toInt()),
        AppItem("天气", 0xFF37B6D6.toInt()),
        AppItem("系统设置", 0xFF7A8791.toInt()),
    )

    val tracks: List<MediaTrack> = listOf(
        MediaTrack(
            "同花顺", "林倛玉", 236_000L,
            prevLine = "要是你心里真没我",
            mainLine = "飘泊天涯 苦苦挣扎 心已麻",
        ),
        MediaTrack("星河漫游", "模拟歌手", 214_000L, "夜色慢慢铺满整条街", "灯火一盏一盏亮起来"),
        MediaTrack("城市夜行", "演示乐队", 188_000L, "风从高架桥下穿过", "城市在身后悄悄退后"),
    )

    val media: MediaState = MediaState(tracks = tracks, positionMs = 58_000L)
}

/** 桌面数据总状态；媒体无会话时为空态，车控探测失败时数值显式标注「参考值」。 */
data class DeskState(
    var media: MediaState = MediaState.IDLE,
    var nav: NavState = NavState(),
    var weather: WeatherState = WeatherState(),
    var vehicle: VehicleState = VehicleState(),
    var climate: ClimateState = ClimateState(),
    var apps: List<AppItem> = emptyList(),
    var mediaSource: String = "未连接播放器",
    var navSource: String = "未在导航",
    var weatherSource: String = "本地模拟天气",
    var vehicleSource: String = "未连接车辆",
) {
    /** 是否正在用高德真实导航广播（false = 没有导航，界面不得显示路线与转向指令）。 */
    var navActive: Boolean = false

    /** 车控是否已连上实车（false = 卡片数值只是参考值，界面必须标注）。 */
    var vehicleReal: Boolean = false

    /** 当前驾驶模式（[Prefs.DRIVE_MODES] 中的编码）。 */
    var showDockBack = true
    var driveMode: Int = -1
    val driveModeLabel get() = Prefs.DRIVE_MODE_LABELS.getOrNull(Prefs.DRIVE_MODES.indexOf(driveMode)) ?: "未识别"

    /** 最近一次车控写入结果（给空调页 / 车辆信息页显示，不伪造成功）。 */
    var lastVehicleWrite: String = ""

    fun tick(deltaMs: Long) {
        media = media.advance(deltaMs)
    }

    fun togglePlay() {
        media = media.togglePlay()
    }

    fun nextTrack() {
        media = media.next()
    }

    fun prevTrack() {
        media = media.prev()
    }
}
