package com.e03.launcher.core

import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 主题模式与强调色（v0.11.0）：
 * - 模式：日间 / 夜间 / 自动（按本地时间 06:00–18:00 日间，其余夜间），选择持久化；
 * - 强调色：预设取自溯璃项目（#7C3AED 溯璃紫 / #2563EB 品牌蓝 / #16A34A 松绿 / #F59E0B 琥珀 / #EF4444 珊瑚）
 *   与当前默认青碧；支持色相自定义（[hsvColor]），统一派生 accent / accentSoft / accentLight / accentInk / glow。
 * 纯 Kotlin 逻辑，便于 JVM 单测。
 */
object Themes {
    const val MODE_AUTO = "auto"
    const val MODE_DAY = "day"
    const val MODE_NIGHT = "night"

    /** 日间时段 [06:00, 18:00)。 */
    const val DAY_START_MIN = 6 * 60
    const val NIGHT_START_MIN = 18 * 60

    data class AccentPreset(val id: String, val label: String, val color: Int)

    /** color = 0 表示跟随主题默认（青碧，日/夜各用主题自带明度）。 */
    val PRESETS: List<AccentPreset> = listOf(
        AccentPreset("teal", "青碧", 0),
        AccentPreset("lilac", "溯璃紫", 0xFF7C3AED.toInt()),
        AccentPreset("blue", "品牌蓝", 0xFF2563EB.toInt()),
        AccentPreset("green", "松绿", 0xFF16A34A.toInt()),
        AccentPreset("amber", "琥珀", 0xFFF59E0B.toInt()),
        AccentPreset("coral", "珊瑚", 0xFFEF4444.toInt()),
    )

    fun normalizeMode(mode: String?): String = when (mode) {
        MODE_AUTO, MODE_DAY, MODE_NIGHT -> mode
        else -> MODE_NIGHT
    }

    fun modeLabel(mode: String): String = when (normalizeMode(mode)) {
        MODE_AUTO -> "自动"
        MODE_DAY -> "日间"
        else -> "夜间"
    }

    fun isNightAt(minuteOfDay: Int): Boolean {
        val m = ((minuteOfDay % 1440) + 1440) % 1440
        return m < DAY_START_MIN || m >= NIGHT_START_MIN
    }

    fun minuteNow(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    fun resolveNight(mode: String, minuteOfDay: Int, fallbackNight: Boolean): Boolean =
        when (normalizeMode(mode)) {
            MODE_AUTO -> isNightAt(minuteOfDay)
            MODE_DAY -> false
            MODE_NIGHT -> true
            else -> fallbackNight
        }

    fun swatchColor(preset: AccentPreset, night: Boolean): Int =
        if (preset.color == 0) Palettes.of(night).accent else preset.color

    fun parseHex(text: String): Int? {
        val s = text.trim().removePrefix("#")
        if (s.length != 6) return null
        return s.toLongOrNull(16)?.let { (0xFF000000L or it).toInt() }
    }

    fun toHex(argb: Int): String = String.format(Locale.US, "#%06X", argb and 0xFFFFFF)

    fun red(argb: Int): Int = (argb ushr 16) and 0xFF
    fun green(argb: Int): Int = (argb ushr 8) and 0xFF
    fun blue(argb: Int): Int = argb and 0xFF

    fun alpha(argb: Int): Int = (argb ushr 24) and 0xFF

    fun withAlpha(argb: Int, a: Int): Int = (argb and 0xFFFFFF) or ((a.coerceIn(0, 255)) shl 24)

    fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = (red(a) + (red(b) - red(a)) * k).roundToInt().coerceIn(0, 255)
        val g = (green(a) + (green(b) - green(a)) * k).roundToInt().coerceIn(0, 255)
        val bl = (blue(a) + (blue(b) - blue(a)) * k).roundToInt().coerceIn(0, 255)
        return withAlpha(0xFF000000.toInt() or (r shl 16) or (g shl 8) or bl, alpha(a))
    }

    /** 纯 Kotlin HSV→ARGB（hue 0..360，s/v 0..1）。 */
    fun hsvColor(hue: Float, saturation: Float = 0.72f, value: Float = 0.84f): Int {
        val h = (((hue % 360f) + 360f) % 360f) / 60f
        val s = saturation.coerceIn(0f, 1f)
        val v = value.coerceIn(0f, 1f)
        val c = v * s
        val x = c * (1f - kotlin.math.abs(h % 2f - 1f))
        val m = v - c
        val (r1, g1, b1) = when (h.toInt()) {
            0 -> Triple(c, x, 0f)
            1 -> Triple(x, c, 0f)
            2 -> Triple(0f, c, x)
            3 -> Triple(0f, x, c)
            4 -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return withAlpha(0xFF000000.toInt() or (r shl 16) or (g shl 8) or b, 0xFF)
    }

    /** 取颜色色相（0..360），用于自定义色相条初始位置。 */
    fun hueOf(argb: Int): Float {
        val r = red(argb) / 255f
        val g = green(argb) / 255f
        val b = blue(argb) / 255f
        val mx = maxOf(r, g, b)
        val mn = minOf(r, g, b)
        val d = mx - mn
        if (d < 0.0001f) return 0f
        val h = when (mx) {
            r -> 60f * (((g - b) / d) % 6f)
            g -> 60f * (((b - r) / d) + 2f)
            else -> 60f * (((r - g) / d) + 4f)
        }
        return ((h % 360f) + 360f) % 360f
    }

    fun luminance(argb: Int): Float =
        0.2126f * red(argb) / 255f + 0.7152f * green(argb) / 255f + 0.0722f * blue(argb) / 255f

    /** 按强调色派生整套强调色板；accentColor=0 表示跟随主题默认。 */
    fun withAccent(base: Palette, accentColor: Int): Palette {
        if (accentColor == 0) return base
        val rgb = accentColor or 0xFF000000.toInt()
        // 日间白底需要略深的强调色，夜间深底原色即可，保证对比度
        val accent = if (base.dark) rgb else mix(rgb, 0xFF000000.toInt(), 0.12f)
        val accentLight = if (base.dark) mix(accent, 0xFFFFFFFF.toInt(), 0.20f) else accent
        val accentInk = if (luminance(accent) > 0.58f) 0xFF06131A.toInt() else 0xFFFFFFFF.toInt()
        val accentSoft = withAlpha(accent, if (base.dark) 0x2E else 0x22)
        val glow = mix(base.glow, accent, if (base.dark) 0.24f else 0.14f)
        return base.copy(
            accent = accent,
            accentSoft = accentSoft,
            accentLight = accentLight,
            accentInk = accentInk,
            glow = glow,
        )
    }
}
