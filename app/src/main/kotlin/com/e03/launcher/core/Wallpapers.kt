package com.e03.launcher.core

/**
 * 预设壁纸目录（v0.13.0）：9 张用户提供的 1920×1080 实景/插画壁纸，
 * 压缩为 JPEG（q82~85）放在 `res/drawable-nodpi/preset_wallpaper_*.jpg`。
 *
 * 渲染由 [com.e03.launcher.ui.widget.WallpaperRenderer] 按 Bitmap 缓存绘制，
 * 夜间叠加统一暗部罩层；纯 Kotlin 元数据可直接 JVM 单测。
 */
object Wallpapers {

    /** 一张预设壁纸的元数据（[resName] 对应 drawable-nodpi 资源名）。 */
    data class WallpaperSpec(
        val index: Int,
        val name: String,
        val desc: String,
        val resName: String,
    )

    /** 默认壁纸下标（绯刃余晖）。 */
    const val DEFAULT_INDEX = 0

    private val SPEC_LIST = listOf(
        WallpaperSpec(0, "绯刃余晖", "废墟之上的金发剑士", "preset_wallpaper_0"),
        WallpaperSpec(1, "暮蓝海线", "电线与海面的蓝调剪影", "preset_wallpaper_1"),
        WallpaperSpec(2, "碧海红帽", "浪花与红帽少女", "preset_wallpaper_2"),
        WallpaperSpec(3, "雪夜列车", "雪原上的红色列车", "preset_wallpaper_3"),
        WallpaperSpec(4, "窗畔果香", "暖光室内的红果时刻", "preset_wallpaper_4"),
        WallpaperSpec(5, "夕照单车", "海滨夕阳下的单车", "preset_wallpaper_5"),
        WallpaperSpec(6, "雾原星尘", "薄雾荒原上的宇航员", "preset_wallpaper_6"),
        WallpaperSpec(7, "白墙笑颜", "六人并肩的明亮合影", "preset_wallpaper_7"),
        WallpaperSpec(8, "流星之夜", "星空下并肩看流星", "preset_wallpaper_8"),
    )

    /** 全部 9 张壁纸（顺序固定）。 */
    val SPECS: List<WallpaperSpec> = SPEC_LIST

    /** 壁纸总数。 */
    val COUNT: Int = SPEC_LIST.size

    /** 壁纸名（顺序同 [SPECS]）。 */
    val NAMES: List<String> = SPEC_LIST.map { it.name }

    /** 把任意下标规整进 `0 until COUNT`（负数、越界都兜得住）。 */
    fun normalize(index: Int): Int = ((index % COUNT) + COUNT) % COUNT

    /** 取壁纸定义（越界自动兜到合法值）。 */
    fun spec(index: Int): WallpaperSpec = SPEC_LIST[normalize(index)]

    /** 取壁纸名（越界自动兜到合法值）。 */
    fun name(index: Int): String = spec(index).name

    /** 下一张（末尾回到开头）。 */
    fun next(index: Int): Int = normalize(index + 1)

    /** 上一张（开头回到末尾）。 */
    fun prev(index: Int): Int = normalize(index - 1)
}
