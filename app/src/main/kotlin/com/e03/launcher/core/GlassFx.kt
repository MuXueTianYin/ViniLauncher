package com.e03.launcher.core

/**
 * 玻璃琉璃质感（v0.26.0）纯 Kotlin 计算：
 * - [boxBlur]：壁纸 1/8 缩略图的分离式盒式模糊（背景模糊底）；
 * - [tint] / [stroke] / [sheenTop] / [glow]：玻璃卡片的着色、描边、高光与辉光色（随日/夜与卡片透明度联动）。
 */
object GlassFx {
    const val BACKDROP_W = 192
    const val BACKDROP_H = 108
    const val BLUR_RADIUS = 4

    /** 可分离盒式模糊（水平 + 垂直滑窗，边界钳制），返回模糊后的新数组。 */
    fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
        val out = src.copyOf()
        if (radius <= 0 || w <= 0 || h <= 0 || out.size < w * h) return out
        val r = radius.coerceAtMost(maxOf(w, h))
        val win = 2 * r + 1
        val tmp = IntArray(w * h)
        for (y in 0 until h) {
            val row = y * w
            var a = 0
            var rr = 0
            var g = 0
            var b = 0
            for (i in -r..r) {
                val c = out[row + i.coerceIn(0, w - 1)]
                a += (c ushr 24) and 0xFF
                rr += (c ushr 16) and 0xFF
                g += (c ushr 8) and 0xFF
                b += c and 0xFF
            }
            for (x in 0 until w) {
                tmp[row + x] = ((a / win) shl 24) or ((rr / win) shl 16) or ((g / win) shl 8) or (b / win)
                val add = out[row + (x + r + 1).coerceAtMost(w - 1)]
                val sub = out[row + (x - r).coerceAtLeast(0)]
                a += ((add ushr 24) and 0xFF) - ((sub ushr 24) and 0xFF)
                rr += ((add ushr 16) and 0xFF) - ((sub ushr 16) and 0xFF)
                g += ((add ushr 8) and 0xFF) - ((sub ushr 8) and 0xFF)
                b += (add and 0xFF) - (sub and 0xFF)
            }
        }
        for (x in 0 until w) {
            var a = 0
            var rr = 0
            var g = 0
            var b = 0
            for (i in -r..r) {
                val c = tmp[i.coerceIn(0, h - 1) * w + x]
                a += (c ushr 24) and 0xFF
                rr += (c ushr 16) and 0xFF
                g += (c ushr 8) and 0xFF
                b += c and 0xFF
            }
            for (y in 0 until h) {
                out[y * w + x] = ((a / win) shl 24) or ((rr / win) shl 16) or ((g / win) shl 8) or (b / win)
                val add = tmp[(y + r + 1).coerceAtMost(h - 1) * w + x]
                val sub = tmp[(y - r).coerceAtLeast(0) * w + x]
                a += ((add ushr 24) and 0xFF) - ((sub ushr 24) and 0xFF)
                rr += ((add ushr 16) and 0xFF) - ((sub ushr 16) and 0xFF)
                g += ((add ushr 8) and 0xFF) - ((sub ushr 8) and 0xFF)
                b += (add and 0xFF) - (sub and 0xFF)
            }
        }
        return out
    }

    /** 玻璃底色：取主题面色的 RGB，alpha 按日/夜、普通/强面板取档；卡片透明度滑杆按比例缩放。 */
    fun tint(p: Palette, strong: Boolean): Int {
        val baseAlpha = if (p.dark) 0xC4 else 0xC7
        val factor = (Themes.alpha(p.surface).toFloat() / baseAlpha).coerceIn(0f, 1f)
        val a = ((if (strong) (if (p.dark) 0x8C else 0xB8) else (if (p.dark) 0x66 else 0x80)) * factor + 0.5f).toInt().coerceIn(0, 255)
        val rgb = (if (strong) p.surfaceStrong else p.surface) and 0x00FFFFFF
        return (rgb and 0x00FFFFFF) or (a shl 24)
    }

    /** 玻璃描边基色（琉璃边缘高光）。 */
    fun stroke(p: Palette): Int = if (p.dark) 0x40FFFFFF else 0x99FFFFFF.toInt()

    /** 顶部高光起点色（向下渐隐到全透明）。 */
    fun sheenTop(p: Palette, strong: Boolean): Int = when {
        p.dark && strong -> 0x2BFFFFFF
        p.dark -> 0x1FFFFFFF
        strong -> 0x59FFFFFF
        else -> 0x40FFFFFF
    }

    /** 云蓝用冰蓝反光，其余主题随强调色。 */
    fun glow(p: Palette): Int = if (p.accent == Themes.DEFAULT_ACCENT) {
        Themes.withAlpha(Themes.ICE_BLUE, if (p.dark) 0x77 else 0xCC)
    } else Themes.withAlpha(p.accentLight, if (p.dark) 0x59 else 0x40)
}
