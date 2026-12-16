package com.e03.launcher.core

/**
 * 9 张原创风景，按生成尺寸 1672×941 压缩为 WebP，保留原下标与资源名。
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

    /** 默认壁纸下标（晴湾灯塔）。 */
    const val DEFAULT_INDEX = 0

    private val SPEC_LIST = listOf(
        WallpaperSpec(0, "晴湾灯塔", "松岬与白帆", "preset_wallpaper_0"),
        WallpaperSpec(1, "云岫初阳", "云海上的双鹤", "preset_wallpaper_1"),
        WallpaperSpec(2, "晚霞列车", "驶过海岸的电车", "preset_wallpaper_2"),
        WallpaperSpec(3, "雪湖灯火", "松林中的小屋", "preset_wallpaper_3"),
        WallpaperSpec(4, "茶山晴风", "起伏的绿茶梯田", "preset_wallpaper_4"),
        WallpaperSpec(5, "玫瑰沙丘", "新月下的暖色沙海", "preset_wallpaper_5"),
        WallpaperSpec(6, "江城微光", "雨后江畔的天际线", "preset_wallpaper_6"),
        WallpaperSpec(7, "樱落浅湾", "春日花枝与远岛", "preset_wallpaper_7"),
        WallpaperSpec(8, "极光峡湾", "星光映照的北境湖面", "preset_wallpaper_8"),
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
