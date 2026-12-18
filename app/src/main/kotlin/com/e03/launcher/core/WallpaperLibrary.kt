package com.e03.launcher.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 壁纸库（v0.26.10）：自定义照片 / 视频 / 动图统一为多条目缩略图库。
 *
 * - 单一事实来源：[Prefs.wallpaperLibraryId] 指向当前生效条目，空串表示使用预设风景 [Wallpapers]；
 *   旧版 6 个布尔开关只在 [migrateLegacy] 迁移一次后清空，不再参与绘制/轮播判定。
 * - 不限张数，但内存有界：缩略图 480×270（RGB_565）LRU 最多 [THUMB_MEM_MAX] 张 + 磁盘 JPEG 缓存，
 *   全屏图只保留当前生效一张（`cachedFull` 单槽）。
 * - Android 10 适配：图片/GIF 放应用私有 `filesDir/wallpaper_library`（无需额外存储权限）；
 *   视频放 `externalFilesDir("wallpaper_library")`（mediaserver 需按路径读取，同 [VideoWallpaper.dir] 结论）。
 */
object WallpaperLibrary {
    enum class Kind(val label: String) { IMAGE("照片"), VIDEO("视频"), GIF("动图") }

    data class Item(
        val id: String,
        val file: File,
        val kind: Kind,
        val sizeBytes: Long,
        val addedAt: Long,
    )

    const val THUMB_W = 480
    const val THUMB_H = 270
    const val THUMB_MEM_MAX = 48
    private const val THUMB_QUALITY = 84
    private const val DIR_FILES = "wallpaper_library"
    private const val DIR_VIDEO = "wallpaper_library"
    private const val THUMB_DIR = "wallpaper_thumbs"

    @Volatile
    var lastError: String? = null
        private set

    @Volatile
    private var migrated = false

    @Volatile
    private var cachedFullId: String? = null

    @Volatile
    private var cachedFull: Bitmap? = null

    private val thumbCache = object : LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Bitmap>?): Boolean {
            if (size <= THUMB_MEM_MAX) return false
            val bmp = eldest?.value
            if (bmp != null && !bmp.isRecycled) bmp.recycle()
            return true
        }
    }

    fun imageDir(context: Context): File = File(context.filesDir, DIR_FILES)

    /** 视频必须放外部应用目录，媒体服务才读得到；外部存储不可用时回退私有目录。 */
    fun videoDir(context: Context): File {
        val ext = context.getExternalFilesDir(null)
        return if (ext != null) File(ext, DIR_VIDEO) else File(context.filesDir, DIR_VIDEO)
    }

    fun dirFor(context: Context, kind: Kind): File = if (kind == Kind.VIDEO) videoDir(context) else imageDir(context)

    private fun thumbDir(context: Context): File = File(context.cacheDir, THUMB_DIR)

    // ------------------------------------------------------------------ 纯函数（可单测）

    /** 按文件名识别壁纸库条目类型（旧单槽迁移后的 `*_legacy_*` 也遵循同一前缀/后缀）。 */
    fun kindOfName(name: String): Kind? {
        val lower = name.lowercase()
        return when {
            lower.startsWith("img_") && lower.endsWith(".jpg") -> Kind.IMAGE
            lower.startsWith("vid_") && lower.endsWith(".mp4") -> Kind.VIDEO
            lower.startsWith("gif_") && lower.endsWith(".gif") -> Kind.GIF
            else -> null
        }
    }

    fun newId(kind: Kind, now: Long): String = when (kind) {
        Kind.IMAGE -> "img_$now.jpg"
        Kind.VIDEO -> "vid_$now.mp4"
        Kind.GIF -> "gif_$now.gif"
    }

    /** 同一毫秒内连续导入时追加序号，直到 [exists] 返回 false。 */
    fun uniqueId(kind: Kind, now: Long, exists: (String) -> Boolean): String {
        val first = newId(kind, now)
        if (!exists(first)) return first
        var n = 1
        while (true) {
            val candidate = when (kind) {
                Kind.IMAGE -> "img_$now-$n.jpg"
                Kind.VIDEO -> "vid_$now-$n.mp4"
                Kind.GIF -> "gif_$now-$n.gif"
            }
            if (!exists(candidate)) return candidate
            n++
        }
    }

    /** 旧版单槽（GIF > 视频 > 静态，夜间优先夜间版、缺省回退日间版）迁移时应生效的库条目 id。 */
    fun chooseLegacyActive(
        gifEnabled: Boolean,
        gifDay: Boolean,
        gifNight: Boolean,
        videoEnabled: Boolean,
        videoDay: Boolean,
        videoNight: Boolean,
        customEnabled: Boolean,
        customDay: Boolean,
        customNight: Boolean,
        night: Boolean,
    ): String? {
        fun pick(day: Boolean, hasNight: Boolean, dayId: String, nightId: String): String? = when {
            night && hasNight -> nightId
            day -> dayId
            hasNight -> nightId
            else -> null
        }
        if (gifEnabled) pick(gifDay, gifNight, "gif_legacy_day.gif", "gif_legacy_night.gif")?.let { return it }
        if (videoEnabled) pick(videoDay, videoNight, "vid_legacy_day.mp4", "vid_legacy_night.mp4")?.let { return it }
        if (customEnabled) pick(customDay, customNight, "img_legacy_day.jpg", "img_legacy_night.jpg")?.let { return it }
        return null
    }

    /** 删除后当前生效 id 的落点：删中生效项回到预设（空串），否则保持不变。 */
    fun activeIdAfterDelete(activeId: String?, deletedId: String): String =
        if (activeId != null && activeId == deletedId) "" else activeId.orEmpty()

    // ------------------------------------------------------------------ 条目列表与当前生效

    /**
     * 扫描壁纸库条目（含私有目录与外部视频目录），按最近导入/修改时间倒序。
     * 每次调用直接读目录，文件数很小；调用方避免在每帧高频路径反复调用（生效项用 [active]）。
     */
    fun items(context: Context): List<Item> {
        val out = ArrayList<Item>()
        for (dir in listOf(imageDir(context), videoDir(context))) {
            val files = dir.listFiles() ?: continue
            for (f in files) {
                if (!f.isFile) continue
                val kind = kindOfName(f.name) ?: continue
                val len = f.length()
                if (len <= 0L) continue
                out.add(Item(f.name, f, kind, len, f.lastModified()))
            }
        }
        out.sortWith(compareByDescending<Item> { it.addedAt }.thenByDescending { it.id })
        return out
    }

    /** 当前生效条目（O(1) 按 id 定位，不扫目录）；未选中或文件丢失返回 null。 */
    fun active(context: Context, prefs: Prefs): Item? {
        val id = prefs.wallpaperLibraryId
        if (id.isEmpty()) return null
        val kind = kindOfName(id) ?: return null
        val file = File(dirFor(context, kind), id)
        if (!file.isFile || file.length() <= 0L) return null
        return Item(id, file, kind, file.length(), file.lastModified())
    }

    // ------------------------------------------------------------------ 导入

    /** 从本地文件导入（后台线程调用）；失败写 [lastError]。 */
    fun importFromFile(context: Context, source: File, kind: Kind): Item? {
        lastError = null
        if (!source.isFile || source.length() <= 0L) {
            lastError = "文件不存在或为空"
            return null
        }
        val dir = dirFor(context, kind)
        val id = uniqueId(kind, System.currentTimeMillis()) { File(dir, it).exists() }
        val out = File(dir, id)
        return when (kind) {
            Kind.IMAGE -> {
                if (CustomWallpaper.importToFile(source, out)) {
                    logImported(out, kind, source.name)
                    itemOf(out, kind)
                } else {
                    runCatching { out.delete() }
                    lastError = CustomWallpaper.lastError ?: "这张图片解不出来"
                    null
                }
            }
            Kind.VIDEO -> {
                if (!copyAtomic(source, out, VideoSpec.MAX_BYTES)) return null
                logImported(out, kind, source.name)
                itemOf(out, kind)
            }
            Kind.GIF -> {
                val header = ByteArray(6)
                val read = runCatching { FileInputStream(source).use { it.read(header) } }.getOrDefault(-1)
                val reject = GifWallpaper.validate(source.length(), if (read == 6) header else null)
                if (reject != null) {
                    lastError = reject
                    return null
                }
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                runCatching { BitmapFactory.decodeFile(source.absolutePath, bounds) }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                    lastError = "动图解码失败（文件可能已损坏）"
                    return null
                }
                if (!copyAtomic(source, out, GifWallpaper.MAX_BYTES)) return null
                logImported(out, kind, source.name)
                itemOf(out, kind)
            }
        }
    }

    /** 从相册 Uri 导入照片（旧系统选图回调兼容路径）。 */
    fun importFromUri(context: Context, uri: Uri, kind: Kind): Item? {
        lastError = null
        val dir = dirFor(context, kind)
        val id = uniqueId(kind, System.currentTimeMillis()) { File(dir, it).exists() }
        val out = File(dir, id)
        if (kind != Kind.IMAGE) {
            lastError = "仅支持从相册导入照片"
            return null
        }
        return if (CustomWallpaper.importUriToFile(context, uri, out)) {
            logImported(out, kind, uri.toString())
            itemOf(out, kind)
        } else {
            runCatching { out.delete() }
            lastError = CustomWallpaper.lastError ?: "这张图片解不出来"
            null
        }
    }

    private fun itemOf(file: File, kind: Kind): Item =
        Item(file.name, file, kind, file.length(), file.lastModified())

    private fun logImported(file: File, kind: Kind, source: String) {
        Logx.i(LogTags.SETTING, "壁纸库：已导入", "kind" to kind.name, "id" to file.name, "bytes" to file.length(), "src" to source)
    }

    private fun copyAtomic(source: File, out: File, maxBytes: Long): Boolean {
        out.parentFile?.mkdirs()
        val tmp = File(out.parentFile, out.name + ".tmp")
        return try {
            var total = 0L
            FileInputStream(source).use { input ->
                FileOutputStream(tmp).use { sink ->
                    val buf = ByteArray(256 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) throw IllegalArgumentException("文件超过大小上限")
                        sink.write(buf, 0, n)
                    }
                }
            }
            if (total <= 0L) {
                tmp.delete()
                lastError = "文件为空"
                return false
            }
            if (!tmp.renameTo(out)) {
                tmp.delete()
                lastError = "保存壁纸失败"
                return false
            }
            true
        } catch (e: Exception) {
            runCatching { tmp.delete() }
            lastError = if (e is IllegalArgumentException) e.message else "读取文件失败"
            Logx.w(LogTags.SETTING, "壁纸库导入失败", e, "kind" to out.name)
            false
        }
    }

    // ------------------------------------------------------------------ 删除 / 全屏位图缓存

    fun delete(context: Context, item: Item) {
        runCatching { item.file.delete() }
        synchronized(thumbCache) {
            thumbCache.remove(item.id)?.takeIf { !it.isRecycled }?.recycle()
        }
        runCatching { thumbFile(context, item.id).delete() }
        if (cachedFullId == item.id) {
            val old = cachedFull
            cachedFullId = null
            cachedFull = null
            if (old != null && !old.isRecycled) old.recycle()
        }
    }

    fun cachedActiveBitmap(prefs: Prefs): Bitmap? {
        val id = prefs.wallpaperLibraryId
        if (id.isEmpty() || cachedFullId != id) return null
        return cachedFull?.takeIf { !it.isRecycled }
    }

    fun loadActiveBitmap(context: Context, prefs: Prefs): Bitmap? {
        val item = active(context, prefs)?.takeIf { it.kind == Kind.IMAGE } ?: return null
        cachedActiveBitmap(prefs)?.let { return it }
        val bmp = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(item.file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val opts = BitmapFactory.Options().apply {
                inSampleSize = CustomWallpaper.computeSampleSize(
                    bounds.outWidth, bounds.outHeight, CustomWallpaper.TARGET_W, CustomWallpaper.TARGET_H,
                )
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(item.file.absolutePath, opts) ?: return null
            val fitted = CustomWallpaper.fitTo(decoded, CustomWallpaper.TARGET_W, CustomWallpaper.TARGET_H)
            if (fitted !== decoded) decoded.recycle()
            fitted
        }.getOrNull() ?: return null
        val old = synchronized(this) {
            val prev = cachedFull
            cachedFullId = item.id
            cachedFull = bmp
            prev
        }
        if (old != null && old !== bmp && !old.isRecycled) old.recycle()
        return bmp
    }

    // ------------------------------------------------------------------ 缩略图（内存 LRU + 磁盘缓存）

    fun thumbFile(context: Context, id: String): File =
        File(thumbDir(context), id.substringBeforeLast('.') + ".jpg")

    private fun memThumb(id: String): Bitmap? = synchronized(thumbCache) {
        thumbCache[id]?.takeIf { !it.isRecycled }
    }

    private fun putMemThumb(id: String, bmp: Bitmap) = synchronized(thumbCache) {
        thumbCache.remove(id)?.takeIf { !it.isRecycled }?.recycle()
        thumbCache[id] = bmp
    }

    /** 读取缩略图（内存 LRU → 磁盘缓存）；未生成返回 null，由后台 [ensureThumb] 补上。 */
    fun thumb(context: Context, item: Item): Bitmap? {
        memThumb(item.id)?.let { return it }
        val tf = thumbFile(context, item.id)
        if (!tf.isFile || tf.length() <= 0L || tf.lastModified() < item.file.lastModified()) return null
        val opts = BitmapFactory.Options().apply { inPreferredConfig = Bitmap.Config.RGB_565 }
        val bmp = runCatching { BitmapFactory.decodeFile(tf.absolutePath, opts) }.getOrNull() ?: return null
        putMemThumb(item.id, bmp)
        return bmp
    }

    /** 生成并落盘缩略图（后台线程调用）；已缓存直接返回。 */
    fun ensureThumb(context: Context, item: Item): Bitmap? {
        thumb(context, item)?.let { return it }
        if (!item.file.isFile) return null
        val raw = when (item.kind) {
            Kind.IMAGE, Kind.GIF -> decodeImageThumb(item.file)
            Kind.VIDEO -> decodeVideoThumb(item.file)
        } ?: return null
        val fitted = centerCrop(raw, THUMB_W, THUMB_H)
        if (fitted !== raw) raw.recycle()
        saveThumb(thumbFile(context, item.id), fitted)
        putMemThumb(item.id, fitted)
        return fitted
    }

    private fun decodeImageThumb(file: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB_W && bounds.outHeight / (sample * 2) >= THUMB_H) sample *= 2
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.RGB_565
        }
        BitmapFactory.decodeFile(file.absolutePath, opts)
    }.getOrNull()

    private fun decodeVideoThumb(file: File): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(file.absolutePath)
            mmr.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: mmr.getFrameAtTime(-1L)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }

    private fun centerCrop(src: Bitmap, tw: Int, th: Int): Bitmap {
        if (src.width == tw && src.height == th) return src
        val scale = max(tw / src.width.toFloat(), th / src.height.toFloat())
        val nw = max(1, (src.width * scale).roundToInt())
        val nh = max(1, (src.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(src, nw, nh, true)
        val x = ((nw - tw) / 2).coerceAtLeast(0)
        val y = ((nh - th) / 2).coerceAtLeast(0)
        val out = Bitmap.createBitmap(scaled, x, y, tw, th)
        if (out !== scaled) scaled.recycle()
        return out
    }

    private fun saveThumb(target: File, bmp: Bitmap) {
        runCatching {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, target.name + ".tmp")
            FileOutputStream(tmp).use { out -> bmp.compress(Bitmap.CompressFormat.JPEG, THUMB_QUALITY, out) }
            if (!tmp.renameTo(target)) tmp.delete()
        }
    }

    // ------------------------------------------------------------------ 旧版单槽迁移

    /** 迁移成功后清掉旧版 6 个开关，保证只有壁纸库一套生效逻辑。 */
    private fun clearLegacyFlags(prefs: Prefs) {
        prefs.wallpaperCustom = false
        prefs.videoWallpaperEnabled = false
        prefs.videoWallpaper = false
        prefs.gifWallpaperEnabled = false
        prefs.gifWallpaper = false
    }

    /**
     * 旧版日/夜单槽（静态 / 视频 / GIF）迁移进壁纸库，只执行一次。
     * 按旧开关优先级（GIF > 视频 > 静态）与当前日夜模式选定生效条目，随后清空旧开关。
     */
    fun migrateLegacy(context: Context, prefs: Prefs) {
        if (migrated) return
        migrated = true
        runCatching { VideoWallpaper.migrateLegacyFile(context) }
        val night = prefs.nightMode
        val legacy = listOf(
            CustomWallpaper.dayFile(context) to "img_legacy_day.jpg",
            CustomWallpaper.nightFile(context) to "img_legacy_night.jpg",
            VideoWallpaper.dayFile(context) to "vid_legacy_day.mp4",
            VideoWallpaper.nightFile(context) to "vid_legacy_night.mp4",
            GifWallpaper.dayFile(context) to "gif_legacy_day.gif",
            GifWallpaper.nightFile(context) to "gif_legacy_night.gif",
        )
        for ((src, id) in legacy) {
            if (src.isFile && src.length() > 0L) {
                val kind = kindOfName(id) ?: continue
                val dst = File(dirFor(context, kind), id)
                if (dst.isFile && dst.length() > 0L) {
                    runCatching { src.delete() }
                    continue
                }
                moveFile(src, dst)
            }
        }
        val chosen = chooseLegacyActive(
            gifEnabled = prefs.gifWallpaperEnabled,
            gifDay = hasLibFile(context, "gif_legacy_day.gif"),
            gifNight = hasLibFile(context, "gif_legacy_night.gif"),
            videoEnabled = prefs.videoWallpaperEnabled,
            videoDay = hasLibFile(context, "vid_legacy_day.mp4"),
            videoNight = hasLibFile(context, "vid_legacy_night.mp4"),
            customEnabled = prefs.wallpaperCustom,
            customDay = hasLibFile(context, "img_legacy_day.jpg"),
            customNight = hasLibFile(context, "img_legacy_night.jpg"),
            night = night,
        )
        if (prefs.wallpaperLibraryId.isEmpty() && chosen != null && hasLibFile(context, chosen)) {
            prefs.wallpaperLibraryId = chosen
            prefs.wallpaperDefaultDayNight = false
        }
        if (prefs.wallpaperCustom || prefs.videoWallpaperEnabled || prefs.videoWallpaper ||
            prefs.gifWallpaperEnabled || prefs.gifWallpaper
        ) {
            clearLegacyFlags(prefs)
        }
        if (chosen != null) Logx.i(LogTags.SETTING, "壁纸库：旧单槽壁纸已迁移", "active" to chosen)
    }

    private fun hasLibFile(context: Context, id: String): Boolean {
        val kind = kindOfName(id) ?: return false
        val f = File(dirFor(context, kind), id)
        return f.isFile && f.length() > 0L
    }

    private fun moveFile(src: File, dst: File) {
        runCatching {
            dst.parentFile?.mkdirs()
            if (!src.renameTo(dst)) {
                src.copyTo(dst, overwrite = true)
                src.delete()
            }
        }
    }
}
