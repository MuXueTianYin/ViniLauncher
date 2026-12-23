package com.e03.launcher.core

/**
 * 保养记录账本（本地 JSON）。
 *
 * 预设项目对照 LubeLogger / Fuelio / Mashina / Revloguum 常见保养类目裁剪为车机可点选的短标签；
 * 用户也可手填自定义项。不伪造里程：无车机里程时允许留空或手改。
 */
data class ServiceRecord(
    val id: Long,
    val at: Long,
    val odometerKm: Int?,
    val items: List<String>,
    val costYuan: Double = 0.0,
    val note: String = "",
) {
    fun itemsLabel(sep: String = " · "): String = items.joinToString(sep)
}

class ServiceLedger {
    val records = mutableListOf<ServiceRecord>()

    fun all(): List<ServiceRecord> = records.sortedByDescending { it.at }

    fun recent(limit: Int = 4): List<ServiceRecord> = all().take(limit)

    fun latest(): ServiceRecord? = all().firstOrNull()

    fun add(record: ServiceRecord) {
        require(record.items.isNotEmpty()) { "items empty" }
        records.removeAll { it.id == record.id }
        records.add(record)
        trim()
    }

    fun delete(id: Long): Boolean = records.removeAll { it.id == id }

    fun clear(): Int {
        val n = records.size
        records.clear()
        return n
    }

    /** 距最近一次保养的公里差；任一侧里程缺失返回 null。 */
    fun kmSinceLatest(currentOdo: Int?): Int? {
        val last = latest()?.odometerKm?.takeIf { it > 0 } ?: return null
        val now = currentOdo?.takeIf { it > 0 } ?: return null
        return (now - last).coerceAtLeast(0)
    }

    fun toJson(): String {
        val root = linkedMapOf<String, Any?>(
            "records" to records.map {
                linkedMapOf<String, Any?>(
                    "id" to it.id,
                    "at" to it.at,
                    "odo" to (it.odometerKm ?: -1),
                    "items" to it.items,
                    "cost" to it.costYuan,
                    "note" to it.note,
                )
            },
        )
        return JsonLite.write(root)
    }

    companion object {
        const val MAX_RECORDS = 100

        /** 预设保养项（多选）；顺序即录入页 chips 顺序。 */
        val PRESETS: List<String> = listOf(
            "机油机滤", "空气滤芯", "空调滤芯", "燃油滤芯", "火花塞",
            "刹车片/盘", "刹车油", "变速箱油", "防冻液",
            "轮胎更换", "轮胎换位", "四轮定位", "蓄电池", "雨刮片",
            "常规保养包",
        )

        fun fromJson(text: String?): ServiceLedger {
            val ledger = ServiceLedger()
            if (text.isNullOrBlank()) return ledger
            @Suppress("UNCHECKED_CAST")
            val root = JsonLite.parseObject(text) ?: return ledger
            val list = root["records"] as? List<*> ?: return ledger
            for (raw in list) {
                @Suppress("UNCHECKED_CAST")
                val m = raw as? Map<String, Any?> ?: continue
                val odo = JsonLite.int(m, "odo", -1)
                val itemsRaw = m["items"] as? List<*>
                val items = itemsRaw?.mapNotNull { it?.toString()?.trim()?.takeIf { s -> s.isNotEmpty() } }.orEmpty()
                if (items.isEmpty()) continue
                ledger.records.add(
                    ServiceRecord(
                        id = JsonLite.long(m, "id"),
                        at = JsonLite.long(m, "at"),
                        odometerKm = if (odo > 0) odo else null,
                        items = items,
                        costYuan = JsonLite.double(m, "cost"),
                        note = JsonLite.str(m, "note"),
                    ),
                )
            }
            ledger.trim()
            return ledger
        }
    }

    private fun trim() {
        if (records.size <= MAX_RECORDS) return
        val keep = all().take(MAX_RECORDS)
        records.clear()
        records.addAll(keep)
    }
}
