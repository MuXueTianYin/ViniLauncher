package com.e03.launcher.core

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.io.File
import java.util.Locale

/**
 * U 盘 / 可移动存储浏览（零第三方依赖）。
 * 优先 [StorageManager.getStorageVolumes]，再兜底浅枚举 `/storage`、`/mnt/media_rw`（不递归）。
 * 仅列可读目录；删除/安装由调用方二次确认。
 * 无 BroadcastReceiver / StorageEventListener：由 UI 显式调用 [volumes]/[list]，避免后台 IO。
 */
object UsbStorage {
    data class Volume(
        val id: String,
        val label: String,
        val root: File,
        val removable: Boolean,
    )

    data class Entry(
        val file: File,
        val name: String,
        val isDir: Boolean,
        val size: Long,
        val lastModified: Long,
    ) {
        val isApk: Boolean get() = !isDir && name.endsWith(".apk", ignoreCase = true)
    }

    fun volumes(context: Context): List<Volume> {
        val out = LinkedHashMap<String, Volume>()
        collectFromStorageManager(context, out)
        collectFromKnownRoots(out)
        val list = out.values
            .filter { it.root.isDirectory && it.root.canRead() }
            .sortedWith(compareByDescending<Volume> { it.removable }.thenBy { it.label.lowercase(Locale.US) })
        Logx.i(LogTags.SYS, "U盘卷扫描", "count" to list.size, "paths" to list.joinToString { it.root.absolutePath })
        return list
    }

    fun list(dir: File): List<Entry> {
        if (!dir.isDirectory || !dir.canRead()) return emptyList()
        val files = runCatching { dir.listFiles() }.getOrNull() ?: return emptyList()
        return files
            .asSequence()
            .filter { !it.name.startsWith('.') }
            .map { f ->
                Entry(
                    file = f,
                    name = f.name,
                    isDir = f.isDirectory,
                    size = if (f.isFile) f.length() else 0L,
                    lastModified = f.lastModified(),
                )
            }
            .sortedWith(
                compareByDescending<Entry> { it.isDir }
                    .thenByDescending { it.isApk }
                    .thenBy { it.name.lowercase(Locale.US) },
            )
            .toList()
    }

    fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024))
        else -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024 * 1024))
    }

    fun isUnderVolume(file: File, root: File): Boolean {
        val path = runCatching { file.canonicalPath }.getOrElse { file.absolutePath }
        val base = runCatching { root.canonicalPath }.getOrElse { root.absolutePath }
        return path == base || path.startsWith(base + File.separator)
    }

    private fun collectFromStorageManager(context: Context, out: MutableMap<String, Volume>) {
        val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager ?: return
        val vols = runCatching { sm.storageVolumes }.getOrNull() ?: return
        for (v in vols) {
            val path = volumePath(v) ?: continue
            if (isPrimaryOrEmulated(path, v)) continue
            val removable = runCatching { v.isRemovable }.getOrDefault(true)
            val label = runCatching {
                if (Build.VERSION.SDK_INT >= 24) v.getDescription(context) else null
            }.getOrNull()?.takeIf { it.isNotBlank() } ?: path.name
            val id = runCatching { v.uuid }.getOrNull()?.takeIf { !it.isNullOrBlank() } ?: path.absolutePath
            out[path.absolutePath] = Volume(id = id, label = label, root = path, removable = removable)
        }
    }

    private fun volumePath(v: StorageVolume): File? {
        // compileSdk 29 无 StorageVolume.directory（API 30）；统一反射兼容
        runCatching {
            val m = StorageVolume::class.java.getMethod("getDirectory")
            m.invoke(v) as? File
        }.getOrNull()?.let { return it }
        runCatching {
            val m = StorageVolume::class.java.getMethod("getPathFile")
            m.invoke(v) as? File
        }.getOrNull()?.let { return it }
        runCatching {
            val m = StorageVolume::class.java.getMethod("getPath")
            (m.invoke(v) as? String)?.let { File(it) }
        }.getOrNull()?.let { return it }
        return null
    }

    private fun isPrimaryOrEmulated(path: File, v: StorageVolume): Boolean {
        if (runCatching { v.isPrimary }.getOrDefault(false)) return true
        if (runCatching { v.isEmulated }.getOrDefault(false)) return true
        val p = path.absolutePath.lowercase(Locale.US)
        if (p.contains("/emulated/") || p.endsWith("/emulated") || p.endsWith("/self")) return true
        val primary = Environment.getExternalStorageDirectory()?.absolutePath
        if (primary != null && path.absolutePath == primary) return true
        return false
    }

    private fun collectFromKnownRoots(out: MutableMap<String, Volume>) {
        val candidates = ArrayList<File>()
        File("/storage").listFiles()?.forEach { candidates.add(it) }
        File("/mnt/media_rw").listFiles()?.forEach { candidates.add(it) }
        for (dir in candidates) {
            if (!dir.isDirectory || !dir.canRead()) continue
            val name = dir.name.lowercase(Locale.US)
            if (name == "emulated" || name == "self" || name == "sdcard0") continue
            val path = dir.absolutePath
            if (out.containsKey(path)) continue
            out[path] = Volume(id = path, label = dir.name, root = dir, removable = true)
        }
    }
}
