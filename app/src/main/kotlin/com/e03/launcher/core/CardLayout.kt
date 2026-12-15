package com.e03.launcher.core

/**
 * 桌面底部卡片的布局模型（移植自 cardesk core/CardLayout.kt，按 E03 五卡口径裁剪）。
 *
 * - [Slot.size] 决定这张卡的宽度档位（自适应 / 小 / 中 / 大）；
 * - [Slot.visible] 决定是否参与排布与绘制；
 * - 布局整体按 [encode] 落到偏好键 [KEY]（一行文本，便于诊断包排查）。
 */
object CardLayout {

    const val QUICK = "quick"
    const val MUSIC = "music"
    const val CLIMATE = "climate"
    const val TIRE = "tire"

    /** 续航卡（持久化 id 沿用 cardesk 的 "car"）。 */
    const val RANGE = "car"

    /** 全部可布局卡片，顺序即默认顺序。 */
    val ALL: List<String> = listOf(QUICK, MUSIC, CLIMATE, TIRE, RANGE)

    const val KEY = "scene_card_layout_v2"

    fun title(id: String): String = when (id) {
        QUICK -> "快捷应用"
        MUSIC -> "音乐"
        CLIMATE -> "空调"
        TIRE -> "胎压"
        RANGE -> "续航"
        else -> id
    }

    enum class Size(val label: String, val scale: Float) {
        AUTO("自适应", 1f),
        SMALL("小", 0.82f),
        MEDIUM("中", 1f),
        LARGE("大", 1.25f),
    }

    data class Slot(val id: String, val size: Size = Size.AUTO, val visible: Boolean = true)

    fun defaultSlot(id: String): Slot = Slot(id, Size.AUTO, visible = true)

    val DEFAULT: List<Slot> = ALL.map { defaultSlot(it) }

    /** 编码成一行：`quick:AUTO:1,music:MEDIUM:1,...`。 */
    fun encode(layout: List<Slot>): String =
        layout.joinToString(",") { "${it.id}:${it.size.name}:${if (it.visible) 1 else 0}" }

    /** 解析；任何非法/重复/缺项都返回 null（调用方回退默认布局）。 */
    fun decode(raw: String?): List<Slot>? {
        if (raw.isNullOrBlank()) return null
        val parsed = ArrayList<Slot>()
        for (part in raw.split(',')) {
            if (part.isBlank()) continue
            val fields = part.split(':')
            if (fields.size != 3) return null
            val id = fields[0]
            if (id !in ALL) return null
            val size = Size.values().firstOrNull { it.name == fields[1] } ?: return null
            val visible = when (fields[2]) {
                "1" -> true
                "0" -> false
                else -> return null
            }
            if (parsed.any { it.id == id }) return null
            parsed.add(Slot(id, size, visible))
        }
        return if (parsed.isEmpty()) null else normalize(parsed)
    }

    /** 去重、补缺、丢弃未知 id；保持已有顺序。 */
    fun normalize(layout: List<Slot>): List<Slot> {
        val out = ArrayList<Slot>(ALL.size)
        for (slot in layout) {
            if (slot.id !in ALL) continue
            if (out.any { it.id == slot.id }) continue
            out.add(slot)
        }
        for (id in ALL) {
            if (out.none { it.id == id }) out.add(defaultSlot(id))
        }
        if (out.none { it.visible }) {
            val idx = out.indexOfFirst { it.id == RANGE }.takeIf { it >= 0 } ?: 0
            out[idx] = out[idx].copy(visible = true)
        }
        return out
    }

    /** 该布局下可见卡片的排序（隐藏卡不参与）。 */
    fun visible(layout: List<Slot>): List<Slot> = layout.filter { it.visible }

    fun withSize(layout: List<Slot>, id: String, size: Size): List<Slot> =
        layout.map { if (it.id == id) it.copy(size = size) else it }

    /** 显示/隐藏一张卡；不允许把最后一张可见卡也隐藏。 */
    fun withVisible(layout: List<Slot>, id: String, visible: Boolean): List<Slot> {
        if (!visible && layout.count { it.visible } <= 1 && layout.any { it.id == id && it.visible }) return layout
        return layout.map { if (it.id == id) it.copy(visible = visible) else it }
    }

    /**
     * 计算一条横排里每张卡的宽度（逻辑移植自 cardesk）。
     *
     * @param rowWidth 可用宽度
     * @param gap 卡间距
     * @param naturalWidth 该卡的自然/固定宽度（不含档位缩放）
     * @param minWidth 最小宽度保护
     * @return 可见卡按顺序的 (id, width)；不会返回隐藏卡。
     */
    fun widths(
        layout: List<Slot>,
        rowWidth: Float,
        gap: Float,
        naturalWidth: (String) -> Float,
        minWidth: Float = 160f,
    ): List<Pair<String, Float>> {
        val slots = visible(layout)
        if (slots.isEmpty()) return emptyList()
        val gaps = gap * (slots.size - 1)
        val base = slots.map { slot ->
            if (slot.id == RANGE && slot.size == Size.AUTO) 0f else naturalWidth(slot.id) * slot.size.scale
        }
        val leftover = rowWidth - base.sum() - gaps
        val widths = base.toMutableList()
        val rangeIndex = slots.indexOfFirst { it.id == RANGE && it.size == Size.AUTO }
        if (rangeIndex >= 0) {
            if (leftover < minWidth) {
                val others = slots.indices.filter { it != rangeIndex && slots[it].size == Size.AUTO }
                val totalOthers = others.sumOf { base[it].toDouble() }.toFloat()
                val need = minWidth - leftover
                if (totalOthers > 0f) {
                    val keep = (1f - need / totalOthers).coerceIn(0.25f, 1f)
                    for (i in others) widths[i] = base[i] * keep
                }
                widths[rangeIndex] = minWidth
            } else {
                widths[rangeIndex] = leftover
            }
        } else {
            val targets = slots.indices.filter { slots[it].size == Size.AUTO }
            if (targets.isNotEmpty()) {
                if (leftover >= 0f) {
                    val share = leftover / targets.size
                    for (i in targets) widths[i] += share
                } else {
                    val totalAuto = targets.sumOf { base[it].toDouble() }.toFloat()
                    val deficit = -leftover
                    if (totalAuto > 0f) {
                        val keep = (1f - deficit / totalAuto).coerceIn(0.4f, 1f)
                        for (i in targets) widths[i] = base[i] * keep
                    }
                }
            } else {
                val totalFixed = base.sum()
                if (totalFixed > 0f) {
                    val scale = ((rowWidth - gaps) / totalFixed).coerceAtLeast(0.4f)
                    for (i in slots.indices) widths[i] = base[i] * scale
                }
            }
        }
        val result = slots.mapIndexed { i, slot -> slot.id to widths[i].coerceAtLeast(minWidth * 0.75f) }.toMutableList()
        val maxTotal = (rowWidth - gaps).coerceAtLeast(1f)
        val actualTotal = result.sumOf { it.second.toDouble() }.toFloat()
        if (actualTotal > maxTotal + 0.5f && actualTotal > 0f) {
            val scale = maxTotal / actualTotal
            for (i in result.indices) {
                result[i] = result[i].first to (result[i].second * scale)
            }
        }
        return result
    }

    interface Store {
        fun load(): List<Slot>?
        fun save(layout: List<Slot>)
    }

    class PrefsStore(private val prefs: Prefs) : Store {
        override fun load(): List<Slot>? {
            val saved = decode(prefs.stringValue(KEY, ""))
            if (saved == null) {
                save(DEFAULT)
                return DEFAULT
            }
            return saved
        }

        override fun save(layout: List<Slot>) {
            prefs.setStringValue(KEY, encode(normalize(layout)))
        }
    }
}
