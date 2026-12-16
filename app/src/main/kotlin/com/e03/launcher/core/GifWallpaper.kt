package com.e03.launcher.core

import android.content.Context
import android.graphics.BitmapFactory
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * GIF 动图壁纸（参考嘟嘟桌面导入规格：动画文件不大于 5MB、GIF 格式）。
 * 日/夜双槽与视频壁纸一致；落盘在应用私有目录，由 LauncherView 用 ImageDecoder 播放。
 */
object GifWallpaper {
    const val MAX_BYTES: Long = 5L * 1024 * 1024
    private const val DIR = "gif_wallpaper"
    private const val FILE_DAY = "wallpaper.gif"
    private const val FILE_NIGHT = "wallpaper_night.gif"

    /** 最近一次导入失败原因（成功清空）。 */
    @Volatile
    var lastError: String? = null
        private set

    fun dayFile(context: Context): File = File(File(context.filesDir, DIR), FILE_DAY)

    fun nightFile(context: Context): File = File(File(context.filesDir, DIR), FILE_NIGHT)

    fun hasDay(context: Context): Boolean {
        val f = dayFile(context)
        return f.isFile && f.length() > 0L
    }

    fun hasNight(context: Context): Boolean {
        val f = nightFile(context)
        return f.isFile && f.length() > 0L
    }

    fun has(context: Context): Boolean = hasDay(context) || hasNight(context)

    fun sizeBytes(context: Context): Long {
        val f = dayFile(context)
        return if (f.isFile) f.length() else 0L
    }

    fun nightSizeBytes(context: Context): Long {
        val f = nightFile(context)
        return if (f.isFile) f.length() else 0L
    }

    fun delete(context: Context) {
        deleteFile(dayFile(context))
    }

    fun deleteNight(context: Context) {
        deleteFile(nightFile(context))
    }

    /** 纯函数：是否为 GIF 文件头（GIF87a / GIF89a）。 */
    fun isGifHeader(header: ByteArray?): Boolean {
        if (header == null || header.size < 6) return false
        val magic = String(header, 0, 6, Charsets.US_ASCII)
        return magic == "GIF87a" || magic == "GIF89a"
    }

    /** 纯函数：规格校验，通过返回 null，否则返回拒绝原因。 */
    fun validate(bytes: Long, header: ByteArray?): String? {
        if (bytes <= 0L) return "文件不存在或为空"
        if (bytes > MAX_BYTES) return "动图超过 5MB（当前 ${formatMb(bytes)}）"
        if (!isGifHeader(header)) return "仅支持 GIF 格式动图"
        return null
    }

    private fun formatMb(bytes: Long): String =
        String.format(java.util.Locale.US, "%.1fMB", bytes / 1024.0 / 1024.0)

    /** 从本地文件导入（后台线程调用）；失败写入 [lastError]。 */
    fun importFromFile(context: Context, source: File, night: Boolean = false): Boolean {
        lastError = null
        if (!source.isFile) {
            lastError = "文件不存在或为空"
            return false
        }
        val header = ByteArray(6)
        val read = runCatching { FileInputStream(source).use { it.read(header) } }.getOrDefault(-1)
        validate(source.length(), if (read == 6) header else null)?.let {
            lastError = it
            Logx.w(LogTags.SETTING, "GIF 壁纸导入失败：$it", "path" to source.absolutePath)
            return false
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching { BitmapFactory.decodeFile(source.absolutePath, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            lastError = "动图解码失败（文件可能已损坏）"
            Logx.w(LogTags.SETTING, "GIF 壁纸导入失败：解码失败", "path" to source.absolutePath)
            return false
        }
        val out = if (night) nightFile(context) else dayFile(context)
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, "${out.name}.tmp")
        return try {
            FileInputStream(source).use { input ->
                FileOutputStream(tmp).use { sink -> input.copyTo(sink) }
            }
            if (!tmp.renameTo(out)) {
                tmp.delete()
                lastError = "保存动图壁纸失败"
                return false
            }
            Logx.i(LogTags.SETTING, "GIF 壁纸已导入", "night" to night, "bytes" to out.length(), "path" to out.absolutePath)
            true
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            lastError = "读取动图文件失败"
            Logx.w(LogTags.SETTING, "GIF 壁纸导入失败", e)
            false
        }
    }

    private fun deleteFile(file: File) {
        runCatching { file.delete() }
        runCatching { File(file.parentFile, "${file.name}.tmp").delete() }
    }
}
