package com.e03.launcher.core.media

import android.content.Context
import android.content.pm.PackageManager

data class MediaSource(
    val id: String,
    val label: String,
    val packages: List<String>,
    val color: Int,
)

/** 固定 9 个媒体来源与包名映射（与 cardesk 2.0.4 口径对齐）。 */
object MediaSources {
    const val GENERIC_ID = "generic"
    const val QQ_PACKAGE = "com.tencent.qqmusiccar"
    const val NETEASE_PACKAGE = "com.netease.cloudmusic.iot"

    val LIST: List<MediaSource> = listOf(
        MediaSource("qq", "QQ音乐", listOf(QQ_PACKAGE), 0xFF31C27C.toInt()),
        MediaSource("netease", "网易云音乐", listOf(NETEASE_PACKAGE), 0xFFE6393F.toInt()),
        MediaSource("kugou", "酷狗音乐", listOf("com.kugou.android.auto"), 0xFFFF6A3D.toInt()),
        MediaSource("kuwo", "酷我音乐", listOf("cn.kuwo.kwmusiccarclone", "cn.kuwo.kwmusiccar"), 0xFFFFB020.toInt()),
        MediaSource("soda", "汽水音乐", listOf("com.luna.music.car"), 0xFF00B8D9.toInt()),
        MediaSource("local", "多媒体", listOf("com.tencent.wecarflow", "com.ecarx.multimedia"), 0xFFA855F7.toInt()),
        MediaSource(GENERIC_ID, "通用音乐", emptyList(), 0xFFEC4899.toInt()),
        MediaSource("bluetooth", "蓝牙音乐", listOf("com.tencent.wecarflow", "com.ecarx.multimedia", "com.android.music"), 0xFF2F7BFF.toInt()),
        MediaSource("usb", "USB音乐", listOf("com.tencent.wecarflow", "com.ecarx.multimedia", "com.android.music"), 0xFF8A94A6.toInt()),
    )

    fun byId(id: String?): MediaSource = LIST.firstOrNull { it.id == id } ?: LIST.first { it.id == GENERIC_ID }

    fun idForPackage(pkg: String?): String {
        if (pkg.isNullOrBlank()) return GENERIC_ID
        val lower = pkg.lowercase()
        LIST.firstOrNull { it.packages.any { candidate -> candidate.equals(pkg, ignoreCase = true) } }?.let { return it.id }
        return when {
            lower.contains("qqmusic") -> "qq"
            lower.contains("cloudmusic") -> "netease"
            lower.contains("kugou") -> "kugou"
            lower.contains("kwmusic") || lower.contains("kuwo") -> "kuwo"
            lower.contains("luna.music") -> "soda"
            lower.contains("bluetooth") || lower.contains("btmusic") -> "bluetooth"
            lower.contains("usb") || lower.contains("localmusic") -> "usb"
            lower.contains("wecarflow") || lower.contains("multimedia") -> "local"
            else -> GENERIC_ID
        }
    }

    fun isInstalled(context: Context, source: MediaSource): Boolean =
        source.packages.any { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }

    fun installedPackage(context: Context, source: MediaSource): String? =
        source.packages.firstOrNull { pkg ->
            runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
        }

    fun status(context: Context, source: MediaSource): String = when {
        source.packages.isEmpty() -> "兜底来源"
        isInstalled(context, source) -> "已安装"
        else -> "未安装"
    }

    fun launchIntent(context: Context, source: MediaSource) = source.packages.firstNotNullOfOrNull { pkg ->
        runCatching { context.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull()
    }

    fun labelForPackage(pkg: String?): String = byId(idForPackage(pkg)).label

    fun resolveSourceId(trackSourceId: String, selectedId: String): String =
        if (trackSourceId != GENERIC_ID) byId(trackSourceId).id else byId(selectedId).id
}
