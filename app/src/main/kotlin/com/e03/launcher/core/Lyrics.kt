package com.e03.launcher.core

/**
 * 根据基准播放位置、更新时间（SystemClock.elapsedRealtime 时基）与倍速推算当前位置。
 * 用于 MediaSession 快照与桌面歌词高频进度共用，避免 uptime/elapsed 时基混用或倍速导致歌词滞后。
 */
fun extrapolatePositionMs(baseMs: Long, updateTimeMs: Long, nowMs: Long, speed: Float, durationMs: Long): Long {
    val elapsed = (nowMs - updateTimeMs).coerceAtLeast(0L)
    val rate = if (speed.isFinite() && speed > 0f) speed else 1f
    val pos = baseMs.coerceAtLeast(0L) + (elapsed * rate).toLong()
    return if (durationMs > 0L) pos.coerceIn(0L, durationMs) else pos
}

data class LyricLine(val timeMs: Long, val text: String)

data class LyricTimeline(val lines: List<LyricLine>) {
    fun indexAt(positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var lo = 0
        var hi = lines.lastIndex
        var ans = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                ans = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return ans
    }

    fun wipeFraction(positionMs: Long, index: Int, durationMs: Long): Float {
        if (index !in lines.indices) return 0f
        val start = lines[index].timeMs
        val next = lines.getOrNull(index + 1)?.timeMs
        val end = next ?: if (durationMs > start) durationMs else start + 5000L
        if (end <= start) return 1f
        return ((positionMs - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
    }

    fun prev(index: Int): String = lines.getOrNull(index - 1)?.text.orEmpty()
    fun current(index: Int): String = lines.getOrNull(index)?.text.orEmpty()
    fun next(index: Int): String = lines.getOrNull(index + 1)?.text.orEmpty()
}

object LrcParser {
    private val tag = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val offsetTag = Regex("""\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)

    fun parse(raw: String?): LyricTimeline? {
        if (raw.isNullOrBlank()) return null
        val offset = offsetTag.find(raw)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
        val lines = ArrayList<LyricLine>()
        for (line in raw.lineSequence()) {
            val matches = tag.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.substring(matches.last().range.last + 1).trim()
            if (text.isEmpty()) continue
            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> (frac.toLongOrNull() ?: 0L) * 100L
                    2 -> (frac.toLongOrNull() ?: 0L) * 10L
                    else -> frac.take(3).toLongOrNull() ?: 0L
                }
                lines.add(LyricLine((min * 60_000L + sec * 1000L + ms - offset).coerceAtLeast(0L), text))
            }
        }
        if (lines.size < 2) return null
        return LyricTimeline(lines.sortedBy { it.timeMs })
    }
}
