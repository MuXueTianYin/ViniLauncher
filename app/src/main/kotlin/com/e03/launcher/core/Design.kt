package com.e03.launcher.core

object Design {
    const val W = 1920
    const val H = 1080
    private const val MIN_SCALE = 0.15f

    /** 1920×1080 设计坐标整层等比缩放到实际屏幕，非法尺寸返回 1。 */
    fun scaleFor(width: Int, height: Int): Float {
        if (width <= 0 || height <= 0) return 1f
        return minOf(width.toFloat() / W, height.toFloat() / H).coerceAtLeast(MIN_SCALE)
    }
}

object Shape {
    const val CARD = 28f
    const val INNER = 20f
    const val TILE = 18f
    const val PILL = 999f
}
