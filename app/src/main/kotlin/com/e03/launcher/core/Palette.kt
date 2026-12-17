package com.e03.launcher.core

data class Palette(
    val dark: Boolean,
    val bgTop: Int,
    val bgBottom: Int,
    val glow: Int,
    val surface: Int,
    val surfaceStrong: Int,
    val surfaceSoft: Int,
    val stroke: Int,
    val text: Int,
    val textDim: Int,
    val textFaint: Int,
    val accent: Int,
    val accentSoft: Int,
    val accentLight: Int,
    val accentInk: Int,
    val ok: Int,
    val warn: Int,
    val danger: Int,
    val dock: Int,
    val scrim: Int,
    val carBody: Int,
)

/** 夜间 / 日间调色板，取自 cardesk / LynkDesk 深色玻璃 + 青色强调体系。 */
object Palettes {
    val night = Palette(
        dark = true,
        bgTop = 0xFF1E2433.toInt(),
        bgBottom = 0xFF0D1219.toInt(),
        glow = 0xFF0C6464.toInt(),
        surface = 0xC4161B22.toInt(),
        surfaceStrong = 0xF0141A22.toInt(),
        surfaceSoft = 0x14FFFFFF,
        stroke = 0x24FFFFFF,
        text = 0xFFEAF0F5.toInt(),
        textDim = 0xFF9AA7B4.toInt(),
        textFaint = 0xFF6B7885.toInt(),
        accent = 0xFF16C2B2.toInt(),
        accentSoft = 0x2E16C2B2,
        accentLight = 0xFF3FD8C8.toInt(),
        accentInk = 0xFF06201D.toInt(),
        ok = 0xFF34D399.toInt(),
        warn = 0xFFF5A623.toInt(),
        danger = 0xFFFF6B6B.toInt(),
        dock = 0xF5131A23.toInt(),
        scrim = 0xA6060A0E.toInt(),
        carBody = 0xFFDDE3EC.toInt(),
    )

    val day = Palette(
        dark = false,
        bgTop = 0xFFEAF2F6.toInt(),
        bgBottom = 0xFFDCE9F1.toInt(),
        glow = 0xFFD3EEF0.toInt(),
        surface = 0xC7FFFFFF.toInt(),
        surfaceStrong = 0xF0F7FAFC.toInt(),
        surfaceSoft = 0x14101820,
        stroke = 0x26101820,
        text = 0xFF101418.toInt(),
        textDim = 0xFF3A4652.toInt(),
        textFaint = 0xFF475462.toInt(),
        accent = 0xFF00857E.toInt(),
        accentSoft = 0x1F00857E,
        accentLight = 0xFF0A9A90.toInt(),
        accentInk = 0xFFFFFFFF.toInt(),
        ok = 0xFF18864B.toInt(),
        warn = 0xFFC47A00.toInt(),
        danger = 0xFFD9383E.toInt(),
        dock = 0xF2F4F7FA.toInt(),
        scrim = 0x66101820,
        carBody = 0xFF7C879C.toInt(),
    )

    fun of(dark: Boolean): Palette = if (dark) night else day
}

object Skin {
    var pal: Palette = Palettes.night

    /** 玻璃琉璃质感开关（v0.26.0）：打开后 [com.e03.launcher.ui.Ui.card] 画模糊底 + 高光渐变描边。 */
    @Volatile
    var glass: Boolean = false
}
