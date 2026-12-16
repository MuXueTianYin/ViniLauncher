package com.e03.launcher.core

/**
 * 桌面首页底部卡片布局（v0.13.0 起为 4 套固定方案，持久化在 [KEY]）。
 *
 * - [Preset.CLASSIC]：经典五卡，保持 v0.12.0 之前的默认排布；
 * - [Preset.MUSIC_LARGE]：音乐大卡（音乐卡横向铺满整行）；
 * - [Preset.CLIMATE_LARGE]：车控大卡（座舱舒适卡横向铺满整行，三键大尺寸）；
 * - [Preset.HIDDEN]：隐藏卡片（仅保留壁纸、时钟歌词与底部 Dock）。
 *
 * 纯 Kotlin 数据与规则，可直接 JVM 单测。
 */
object CardLayout {

    const val QUICK = "quick"
    const val MUSIC = "music"
    const val CLIMATE = "climate"
    const val TIRE = "tire"

    /** 续航卡（持久化 id 沿用 cardesk 的 "car"）。 */
    const val RANGE = "car"

    const val KEY = "scene_card_layout_v2"

    /** 整行可用宽度（设计坐标：rowLeft=48, rowRight=1872）与卡间距。 */
    const val ROW_WIDTH = 1824f
    const val ROW_GAP = 16f

    enum class Preset(val id: String, val label: String, val desc: String) {
        CLASSIC("classic", "经典五卡", "快捷应用 / 音乐 / 车控 / 胎压 / 续航"),
        MUSIC_LARGE("music_large", "音乐大卡", "音乐卡横向铺满，突出封面、歌名与进度"),
        CLIMATE_LARGE("climate_large", "车控大卡", "座舱舒适卡横向铺满，三键大尺寸触控"),
        HIDDEN("hidden", "隐藏卡片", "仅保留壁纸、时钟歌词与底部 Dock"),
    }

    val DEFAULT: Preset = Preset.CLASSIC

    /** 经典五卡的自然宽度（合计 1760 + 4×16 = 1824，严格铺满）。 */
    private val CLASSIC_WIDTHS: List<Pair<String, Float>> = listOf(
        QUICK to 374f,
        MUSIC to 392f,
        CLIMATE to 364f,
        TIRE to 328f,
        RANGE to 302f,
    )

    fun title(id: String): String = when (id) {
        QUICK -> "快捷应用"
        MUSIC -> "音乐"
        CLIMATE -> "空调"
        TIRE -> "胎压"
        RANGE -> "续航"
        else -> id
    }

    fun normalize(raw: String?): Preset =
        Preset.values().firstOrNull { it.id == raw?.trim() } ?: DEFAULT

    fun decode(raw: String?): Preset? =
        Preset.values().firstOrNull { it.id == raw?.trim() }

    fun encode(preset: Preset): String = preset.id

    /** 当前布局方案的卡片顺序与宽度（隐藏布局返回空列表）。 */
    fun widths(preset: Preset): List<Pair<String, Float>> = when (preset) {
        Preset.CLASSIC -> CLASSIC_WIDTHS
        Preset.MUSIC_LARGE -> listOf(MUSIC to ROW_WIDTH)
        Preset.CLIMATE_LARGE -> listOf(CLIMATE to ROW_WIDTH)
        Preset.HIDDEN -> emptyList()
    }

    class PrefsStore(private val prefs: Prefs) {
        fun load(): Preset {
            val parsed = decode(prefs.stringValue(KEY, ""))
            if (parsed == null) {
                save(DEFAULT)
                return DEFAULT
            }
            return parsed
        }

        fun save(preset: Preset) {
            prefs.setStringValue(KEY, encode(preset))
        }
    }
}
