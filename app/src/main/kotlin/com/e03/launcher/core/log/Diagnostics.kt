package com.e03.launcher.core.log

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.e03.launcher.core.AdbAutoStart
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.live.VehicleBridge
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 诊断包导出：把日志 + 运行快照打成一个 zip，落到公共目录（移植自 cardesk core/log/Diagnostics.kt，适配 E03）。
 *
 * 产物：
 * `Download/E03Launcher/e03-logs-yyyyMMdd-HHmmss.zip`
 *   ├── summary.txt 环境 / 版本 / 权限 / 车控通道 / 设置全量键值
 *   └── logs/ 全部日志文件（e03-yyyyMMdd-N.txt）
 *
 * 分享走 MediaStore 的 content:// URI + ACTION_SEND，不引入第三方依赖。
 */
object Diagnostics {

    sealed class Result {
        data class Ok(
            val uri: Uri?,
            val displayPath: String,
            val fileCount: Int,
            val bytes: Long,
        ) : Result()

        data class Fail(val reason: String) : Result()
    }

    private const val TAG = LogTags.LOG
    private const val PUBLIC_DIR_NAME = "E03Launcher"
    private const val STAMP_FMT = "yyyyMMdd-HHmmss"
    private const val PACK_LOG_BYTES = 2L * 1024 * 1024
    private const val PACK_NAME_PREFIX = "e03-logs-"
    private const val KEEP_PACKS = 3

    private val PERMISSIONS = listOf(
        android.Manifest.permission.INTERNET,
        android.Manifest.permission.ACCESS_NETWORK_STATE,
        android.Manifest.permission.ACCESS_WIFI_STATE,
        android.Manifest.permission.CHANGE_WIFI_STATE,
        android.Manifest.permission.ACCESS_COARSE_LOCATION,
        android.Manifest.permission.RECEIVE_BOOT_COMPLETED,
        "android.permission.QUERY_ALL_PACKAGES",
        android.Manifest.permission.WRITE_EXTERNAL_STORAGE,
        android.Manifest.permission.WRITE_SECURE_SETTINGS,
        android.Manifest.permission.WRITE_SETTINGS,
        android.Manifest.permission.CHANGE_COMPONENT_ENABLED_STATE,
        android.Manifest.permission.REBOOT,
        android.Manifest.permission.GET_TASKS,
        "android.permission.REAL_GET_TASKS",
        android.Manifest.permission.MEDIA_CONTENT_CONTROL,
    )

    /** 导出诊断包；必须在后台线程调用。 */
    fun export(context: Context): Result {
        val app = context.applicationContext
        val stamp = SimpleDateFormat(STAMP_FMT, Locale.CHINA).format(Date())
        val name = "$PACK_NAME_PREFIX$stamp.zip"
        return try {
            Logx.flush(2000L)
            val all = Logx.logDirectory()?.listFiles().orEmpty().sortedBy { it.lastModified() }
            val picked = ArrayList<Picked>()
            var pickedBytes = 0L
            var tailCutBytes = 0L
            for (f in all.asReversed()) {
                val remain = PACK_LOG_BYTES - pickedBytes
                if (remain <= 0L) break
                val len = f.length()
                if (len <= remain) {
                    picked.add(Picked(f, -1L))
                    pickedBytes += len
                } else {
                    picked.add(Picked(f, remain))
                    tailCutBytes = remain
                    pickedBytes += remain
                    break
                }
            }
            val logs = picked.map { it.file }
            val droppedFiles = all.size - picked.size
            val summary = summary(app, droppedFiles > 0, droppedFiles, tailCutBytes)
            val cacheZip = File(app.cacheDir, name)
            var bytes = 0L
            ZipOutputStream(FileOutputStream(cacheZip)).use { zos ->
                zos.putNextEntry(ZipEntry("summary.txt"))
                zos.write(summary.toByteArray(Charsets.UTF_8))
                zos.closeEntry()
                for (item in picked) {
                    val entryName = "logs/${item.file.name}"
                    zos.putNextEntry(ZipEntry(entryName))
                    if (item.bytes < 0L || item.file.length() <= item.bytes) {
                        item.file.inputStream().use { it.copyTo(zos) }
                    } else {
                        copyTail(zos, item.file, item.bytes)
                    }
                    zos.closeEntry()
                }
            }
            bytes = cacheZip.length()

            val target = publish(app, cacheZip, name)
            runCatching { cacheZip.delete() }
            pruneOldPacks(app)
            when (target) {
                is PublishResult.PublishedUri -> {
                    Logx.i(TAG, "诊断包已导出", "uri" to target.contentUri, "bytes" to bytes, "files" to logs.size)
                    Result.Ok(target.contentUri, target.display, logs.size, bytes)
                }
                is PublishResult.Path -> {
                    Logx.i(TAG, "诊断包已导出", "path" to target.path, "bytes" to bytes, "files" to logs.size)
                    Result.Ok(null, target.path, logs.size, bytes)
                }
                is PublishResult.Fail -> {
                    Logx.w(TAG, "诊断包导出失败", "reason" to target.reason)
                    Result.Fail(target.reason)
                }
            }
        } catch (t: Throwable) {
            Logx.e(TAG, "诊断包导出异常", t)
            Result.Fail(t.message ?: t.javaClass.simpleName)
        }
    }

    private data class Picked(val file: File, val bytes: Long)

    /** 把一个文件的尾部 [maxBytes] 字节写进 zip，并对齐行边界。 */
    private fun copyTail(out: OutputStream, file: File, maxBytes: Long) {
        val len = file.length()
        if (len <= maxBytes) {
            file.inputStream().use { it.copyTo(out) }
            return
        }
        val start = (len - maxBytes).coerceAtLeast(0L)
        RandomAccessFile(file, "r").use { raf ->
            raf.seek(start)
            val buf = ByteArray(16 * 1024)
            var written = 0L
            var skipping = true
            while (written < maxBytes) {
                val n = raf.read(buf)
                if (n <= 0) break
                if (skipping) {
                    val idx = buf.indexOf('\n'.code.toByte())
                    if (idx < 0) continue
                    skipping = false
                    val from = idx + 1
                    if (from >= n) continue
                    val can = minOf((n - from).toLong(), maxBytes - written)
                    out.write(buf, from, can.toInt())
                    written += can
                } else {
                    val can = minOf(n.toLong(), maxBytes - written)
                    out.write(buf, 0, can.toInt())
                    written += can
                }
            }
        }
    }

    internal fun copyTailForTest(out: OutputStream, file: File, maxBytes: Long) =
        copyTail(out, file, maxBytes)

    /** 分享诊断包（需要先 [export] 拿到 Uri）。 */
    fun shareIntent(uri: Uri, subject: String = "viniLauncher 诊断日志"): Intent =
        Intent(Intent.ACTION_SEND).apply {
            type = "application/zip"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

    private fun pruneOldPacks(context: Context) {
        runCatching {
            val resolver = context.contentResolver
            if (Build.VERSION.SDK_INT >= 29) {
                val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME)
                val selection =
                    "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                val args = arrayOf("$PACK_NAME_PREFIX%", "%$PUBLIC_DIR_NAME%")
                val rows = ArrayList<Pair<Long, String>>()
                resolver.query(collection, projection, selection, args, null)?.use { c ->
                    val idIdx = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val nameIdx = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
                    while (c.moveToNext()) {
                        val name = c.getString(nameIdx)
                        if (!name.startsWith(PACK_NAME_PREFIX)) continue
                        rows.add(c.getLong(idIdx) to name)
                    }
                }
                if (rows.size <= KEEP_PACKS) return
                rows.sortBy { it.second }
                rows.take(rows.size - KEEP_PACKS).forEach { (id, name) ->
                    val delSelection =
                        "${MediaStore.Downloads._ID} = ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ? " +
                            "AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
                    val delArgs = arrayOf(id.toString(), name, "%$PUBLIC_DIR_NAME%")
                    val deleted = resolver.delete(collection, delSelection, delArgs)
                    Logx.d(LogTags.LOG, "清理旧诊断包", "name" to name, "deleted" to deleted)
                }
            } else {
                val dir = File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                    PUBLIC_DIR_NAME,
                )
                val packs = dir.listFiles { f -> f.name.startsWith(PACK_NAME_PREFIX) && f.name.endsWith(".zip") }
                    ?.sortedBy { it.name }
                    ?: return
                if (packs.size <= KEEP_PACKS) return
                packs.take(packs.size - KEEP_PACKS).forEach { f ->
                    runCatching { f.delete() }
                    Logx.d(LogTags.LOG, "清理旧诊断包", "name" to f.name)
                }
            }
        }.onFailure { Logx.d(LogTags.LOG, "清理旧诊断包失败", "reason" to "${it.javaClass.simpleName}: ${it.message}") }
    }

    /** 运行快照：环境 / 版本 / 权限 / 车控通道 / 热点 / ADB / 设置全量键值 / 日志占用。 */
    fun summary(
        context: Context,
        truncated: Boolean = false,
        droppedCount: Int = 0,
        tailCutBytes: Long = 0L,
    ): String {
        val app = context.applicationContext
        val sb = StringBuilder()
        sb.append("==== viniLauncher 诊断快照 ====\n")
        sb.append("生成时间: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())).append('\n')
        sb.append("包名: ").append(app.packageName).append('\n')
        sb.append("版本: ").append(versionName(app)).append(" (code ").append(versionCode(app)).append(")\n")
        sb.append("安装时间: ").append(installTime(app)).append('\n')
        sb.append("系统: Android ").append(Build.VERSION.RELEASE)
            .append(" (SDK ").append(Build.VERSION.SDK_INT).append(")\n")
        sb.append("设备: ").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        sb.append("指纹: ").append(Build.FINGERPRINT).append('\n')
        sb.append("分辨率: ").append(display(app)).append('\n')
        sb.append("日志级别: ").append(Logx.level().label).append('\n')

        sb.append("\n---- 权限 ----\n")
        for (perm in PERMISSIONS) {
            sb.append(perm.substringAfterLast('.')).append(": ")
                .append(if (hasPermission(app, perm)) "已授予" else "未授予").append('\n')
        }

        sb.append("\n---- 运行状态 ----\n")
        runCatching { sb.append(StatusSnapshot.text(app)).append('\n') }
            .onFailure { sb.append("状态读取失败: ").append(it.message).append('\n') }

        sb.append("\n---- 车控通道 ----\n")
        runCatching {
            sb.append("来源: ").append(VehicleBridge.source).append('\n')
            sb.append("真实车控: ").append(VehicleBridge.isReal).append('\n')
            sb.append("最近错误: ").append(VehicleBridge.lastError ?: "无").append('\n')
            sb.append("360 开关: ").append(VehicleBridge.is360On).append('\n')
            val apState = HotspotController.getApState(app)
            val apSsid = HotspotController.readSsid(app)
            sb.append("热点状态: ").append(HotspotController.stateLabel(apState))
                .append(" (state=").append(apState)
                .append(if (!apSsid.isNullOrBlank()) ", ssid=$apSsid" else "")
                .append(")\n")
        }.onFailure { sb.append("车控状态读取失败: ").append(it.message).append('\n') }

        sb.append("\n---- 自动 ADB ----\n")
        runCatching { sb.append(AdbAutoStart.describe(app)) }
            .onFailure { sb.append("自动 ADB 状态读取失败: ").append(it.message).append('\n') }

        sb.append("\n---- 设置全量键值（SharedPreferences: launcher_prefs）----\n")
        runCatching {
            val sp = app.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE)
            val keys = sp.all.keys.sorted()
            if (keys.isEmpty()) sb.append("(空)\n")
            for (k in keys) {
                val v = sp.all[k]
                sb.append(k).append(" = ").append(truncate(v?.toString()))
                    .append(" [").append(v?.javaClass?.simpleName ?: "null").append(']')
                    .append('\n')
            }
        }.onFailure { sb.append("读取设置失败: ").append(it.message).append('\n') }

        sb.append("\n---- 日志文件 ----\n")
        val dir = Logx.logDirectory()
        if (dir == null || !dir.exists()) {
            sb.append("(无)\n")
        } else {
            val files = dir.listFiles().orEmpty().sortedBy { it.name }
            if (files.isEmpty()) sb.append("(无)\n")
            var total = 0L
            for (f in files) {
                sb.append(f.name).append("  ").append(f.length()).append(" bytes\n")
                total += f.length()
            }
            sb.append("合计: ").append(total).append(" bytes（上限 ")
                .append(FileLogSink.MAX_TOTAL_BYTES).append(" bytes / ")
                .append(FileLogSink.MAX_FILES).append(" 份）\n")
            sb.append("落盘: 已写 ").append(Logx.writtenLines()).append(" 行，平均 ")
                .append(Logx.avgWriteMicros()).append(" µs/行\n")
            if (Logx.degraded()) {
                sb.append("⚠ 日志落盘已降级：磁盘剩余空间不足，只写 Logcat 不写文件\n")
            }
            if (truncated) {
                sb.append("⚠ 诊断包内日志已截断（超出包体上限 ").append(humanBytes(PACK_LOG_BYTES))
                    .append("）：最老的 ").append(droppedCount).append(" 个文件未包含\n")
            }
            if (tailCutBytes > 0L) {
                sb.append("⚠ 当前日志文件过大，已只保留最后 ")
                    .append(humanBytes(tailCutBytes)).append("（最近的内容都在里面）\n")
            }
        }
        return sb.toString()
    }

    internal fun humanBytes(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> "${bytes / (1024L * 1024L)} MB"
        bytes >= 1024L -> "${bytes / 1024L} KB"
        else -> "$bytes B"
    }

    private fun truncate(s: String?): String {
        if (s == null) return "null"
        return if (s.length > 300) s.take(300) + "…" else s
    }

    private fun versionName(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
    }.getOrDefault("?")

    private fun versionCode(context: Context): Long = runCatching {
        val pi = context.packageManager.getPackageInfo(context.packageName, 0)
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else pi.versionCode.toLong()
    }.getOrDefault(0L)

    private fun installTime(context: Context): String = runCatching {
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.CHINA)
            .format(Date(context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime))
    }.getOrDefault("?")

    private fun display(context: Context): String = runCatching {
        val dm = context.resources.displayMetrics
        "${dm.widthPixels}x${dm.heightPixels} @${dm.densityDpi}dpi"
    }.getOrDefault("?")

    private fun hasPermission(context: Context, permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun exportProfile(context: Context, json: String): String = runCatching {
        val name = "e03-profile-${System.currentTimeMillis()}.zip"
        val file = File(context.cacheDir, name)
        try {
            ZipOutputStream(file.outputStream()).use {
                it.putNextEntry(ZipEntry("profile.json"))
                it.write(json.toByteArray())
                it.closeEntry()
            }
            when (val target = publish(context, file, name)) {
                is PublishResult.PublishedUri -> target.display
                is PublishResult.Path -> target.path
                is PublishResult.Fail -> target.reason
            }
        } finally {
            file.delete()
        }
    }.getOrElse { "模拟配置导出失败" }

    private sealed class PublishResult {
        data class PublishedUri(val contentUri: Uri, val display: String) : PublishResult()
        data class Path(val path: String) : PublishResult()
        data class Fail(val reason: String) : PublishResult()
    }

    private fun publish(context: Context, zip: File, name: String): PublishResult =
        if (Build.VERSION.SDK_INT >= 29) {
            publishViaMediaStore(context, zip, name)
        } else {
            publishViaFile(context, zip, name)
        }

    private fun publishViaMediaStore(context: Context, zip: File, name: String): PublishResult = try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, name)
            put(MediaStore.Downloads.MIME_TYPE, "application/zip")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$PUBLIC_DIR_NAME")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = context.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        if (uri == null) {
            PublishResult.Fail("公共目录写入失败（MediaStore 返回空 Uri）")
        } else {
            resolver.openOutputStream(uri)?.use { out: OutputStream -> zip.inputStream().use { it.copyTo(out) } }
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            PublishResult.PublishedUri(uri, "Download/$PUBLIC_DIR_NAME/$name")
        }
    } catch (t: Throwable) {
        PublishResult.Fail(t.message ?: "公共目录写入异常")
    }

    private fun publishViaFile(context: Context, zip: File, name: String): PublishResult {
        if (!hasPermission(context, android.Manifest.permission.WRITE_EXTERNAL_STORAGE)) {
            return PublishResult.Fail("没有存储写入权限（Android 9 及以下需要 WRITE_EXTERNAL_STORAGE）")
        }
        return try {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                PUBLIC_DIR_NAME,
            )
            if (!dir.exists() && !dir.mkdirs()) {
                return PublishResult.Fail("无法创建目录 ${dir.absolutePath}")
            }
            val out = File(dir, name)
            zip.inputStream().use { input -> FileOutputStream(out).use { output -> input.copyTo(output) } }
            PublishResult.Path(out.absolutePath)
        } catch (t: Throwable) {
            PublishResult.Fail(t.message ?: "公共目录写入异常")
        }
    }
}
