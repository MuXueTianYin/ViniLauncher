package com.e03.launcher.core

/**
 * 桌面首页卡片布局（4 套固定方案，持久化在 [KEY]）。
 *
 * - [Preset.CLASSIC]：经典五卡，保持 v0.12.0 之前的默认排布；
 * - [Preset.RIGHT_STACK]：右侧竖排，快捷应用 / 音乐 / 车控靠右竖向堆叠，留出中央歌词与壁纸；
 * - [Preset.DUAL_FOCUS]：双卡大组件，音乐与车控左右对半大卡（参考 iPadOS/CarPlay 双大组件）；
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
    const val CARD_HEIGHT = 144f

    /** 右侧竖排卡片宽度（右缘对齐 rowRight=1872，左缘 1472）与双卡大组件单卡宽度（904×2 + 16 = 1824）。 */
    const val SIDE_WIDTH = 400f
    const val DUAL_WIDTH = 904f

    enum class Preset(val id: String, val label: String, val desc: String) {
        CLASSIC("classic", "经典五卡", "快捷应用 / 音乐 / 车控 / 胎压 / 续航"),
        RIGHT_STACK("right_stack", "右侧竖排", "快捷 / 音乐 / 车控靠右竖排，留出歌词与壁纸"),
        DUAL_FOCUS("dual_focus", "双卡大组件", "音乐与车控左右对半大卡，大封面大触控"),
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

    private val RIGHT_STACK_WIDTHS: List<Pair<String, Float>> = listOf(
        QUICK to SIDE_WIDTH,
        MUSIC to SIDE_WIDTH,
        CLIMATE to SIDE_WIDTH,
    )

    private val DUAL_FOCUS_WIDTHS: List<Pair<String, Float>> = listOf(
        MUSIC to DUAL_WIDTH,
        CLIMATE to DUAL_WIDTH,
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

    /** 右侧竖排：卡片不是横向一行，而是右缘对齐、自上而下堆叠。 */
    fun isVertical(preset: Preset): Boolean = preset == Preset.RIGHT_STACK

    /** 布局是否包含快捷应用卡（决定「配置快捷应用卡」入口是否可用）。 */
    fun hasQuick(preset: Preset): Boolean = widths(preset).any { it.first == QUICK }

    /** 当前布局方案的卡片顺序与宽度（隐藏布局返回空列表）。 */
    fun widths(preset: Preset): List<Pair<String, Float>> = when (preset) {
        Preset.CLASSIC -> CLASSIC_WIDTHS
        Preset.RIGHT_STACK -> RIGHT_STACK_WIDTHS
        Preset.DUAL_FOCUS -> DUAL_FOCUS_WIDTHS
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
