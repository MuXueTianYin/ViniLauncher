package com.e03.launcher.core

object Design {
    const val W = 1920
    const val H = 1080
    /** 顶部状态栏高度（设计像素）；页面卡片、抽屉/最近任务面板与滑动手势区据此适配。 */
    const val STATUS_BAR_H = 48f
    private const val MIN_SCALE = 0.15f

    /** 1920×1080 设计坐标整层等比缩放到实际屏幕，非法尺寸返回 1。 */
    fun scaleFor(width: Int, height: Int): Float {
        if (width <= 0 || height <= 0) return 1f
        return minOf(width.toFloat() / W, height.toFloat() / H).coerceAtLeast(MIN_SCALE)
    }
}

object Shape {
    var CARD = 28f
    var INNER = 20f
    var TILE = 18f
    const val PILL = 999f
}
