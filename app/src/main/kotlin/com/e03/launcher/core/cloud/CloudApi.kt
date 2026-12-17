package com.e03.launcher.core.cloud

import com.e03.launcher.core.JsonLite
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * 车机云端服务 API（后端 muxuetianyin-backend 的 /app-api/launcher 接口）。
 *
 * - 云端应用列表：GET /app-api/launcher/app/list
 * - 在线更新检查：GET /app-api/launcher/update/check?versionCode=&platform=e03&channel=stable
 *
 * 解析函数为纯 Kotlin（依赖 [JsonLite]），可直接 JVM 单测。
 */
object CloudApi {

    const val BASE_URL = "https://muxuetianyin.cn"
    const val PLATFORM = "e03"
    const val CHANNEL = "stable"
    const val APPS_PATH = "/app-api/launcher/app/list"
    const val UPDATE_PATH = "/app-api/launcher/update/check"

    data class CloudApp(
        val id: Long,
        val name: String,
        val packageName: String,
        val versionName: String,
        val versionCode: Int,
        val iconUrl: String,
        val description: String,
        val category: String,
        val sizeBytes: Long,
        val sha256: String,
        val downloadUrl: String,
    )

    data class UpdateInfo(
        val hasUpdate: Boolean,
        val versionCode: Int,
        val versionName: String,
        val title: String,
        val changelog: String,
        val downloadUrl: String,
        val sizeBytes: Long,
        val sha256: String,
        val forceUpdate: Boolean,
        val publishedAt: String,
    )

    data class Result<T>(val ok: Boolean, val data: T? = null, val error: String = "")

    /** 解析 `/app-api/launcher/app/list` 的 BaseResponse。 */
    fun parseAppsResponse(json: String): List<CloudApp>? {
        val root = JsonLite.parseObject(json) ?: return null
        if (JsonLite.int(root, "code", -1) != 200) return null
        val arr = root["data"] as? List<*> ?: return null
        return arr.mapNotNull { parseApp(it as? Map<String, Any?>) }
    }

    private fun parseApp(m: Map<String, Any?>?): CloudApp? {
        if (m == null) return null
        val name = JsonLite.str(m, "name").trim()
        val pkg = JsonLite.str(m, "packageName").trim()
        val url = JsonLite.str(m, "downloadUrl").trim()
        if (name.isEmpty() || pkg.isEmpty() || url.isEmpty()) return null
        return CloudApp(
            id = JsonLite.long(m, "id", 0L),
            name = name,
            packageName = pkg,
            versionName = JsonLite.str(m, "versionName").trim(),
            versionCode = JsonLite.int(m, "versionCode", 0),
            iconUrl = JsonLite.str(m, "iconUrl").trim(),
            description = JsonLite.str(m, "description").trim(),
            category = JsonLite.str(m, "category").trim(),
            sizeBytes = JsonLite.long(m, "sizeBytes", 0L),
            sha256 = JsonLite.str(m, "sha256").trim(),
            downloadUrl = url,
        )
    }

    /** 解析 `/app-api/launcher/update/check` 的 BaseResponse。 */
    fun parseUpdateResponse(json: String): UpdateInfo? {
        val root = JsonLite.parseObject(json) ?: return null
        if (JsonLite.int(root, "code", -1) != 200) return null
        val d = root["data"] as? Map<String, Any?> ?: return null
        return UpdateInfo(
            hasUpdate = JsonLite.bool(d, "hasUpdate"),
            versionCode = JsonLite.int(d, "latestVersionCode", 0),
            versionName = JsonLite.str(d, "latestVersionName").trim(),
            title = JsonLite.str(d, "title").trim(),
            changelog = JsonLite.str(d, "changelog").trim(),
            downloadUrl = JsonLite.str(d, "downloadUrl").trim(),
            sizeBytes = JsonLite.long(d, "sizeBytes", 0L),
            sha256 = JsonLite.str(d, "sha256").trim(),
            forceUpdate = JsonLite.bool(d, "forceUpdate"),
            publishedAt = JsonLite.str(d, "publishedAt").trim(),
        )
    }

    /** 字节数转人类可读（B / KB / MB / GB）。 */
    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }

    fun fetchApps(timeoutMs: Int = 10_000): Result<List<CloudApp>> {
        val res = fetchText(BASE_URL + APPS_PATH, timeoutMs)
        if (!res.ok) return Result(false, null, res.error)
        val list = parseAppsResponse(res.data.orEmpty()) ?: return Result(false, null, "接口返回格式错误")
        return Result(true, list)
    }

    fun checkUpdate(versionCode: Int, timeoutMs: Int = 10_000): Result<UpdateInfo> {
        val url = "$BASE_URL$UPDATE_PATH?versionCode=$versionCode&platform=$PLATFORM&channel=$CHANNEL"
        val res = fetchText(url, timeoutMs)
        if (!res.ok) return Result(false, null, res.error)
        val info = parseUpdateResponse(res.data.orEmpty()) ?: return Result(false, null, "接口返回格式错误")
        return Result(true, info)
    }

    private fun fetchText(url: String, timeoutMs: Int): Result<String> {
        var conn: HttpURLConnection? = null
        return try {
            conn = URL(url).openConnection() as HttpURLConnection
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", "E03Launcher")
            conn.setRequestProperty("Accept", "application/json")
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                Result(false, null, "HTTP $code")
            } else {
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                Result(true, text)
            }
        } catch (t: Throwable) {
            runCatching { conn?.disconnect() }
            Result(false, null, t.message ?: "网络异常")
        }
    }
}
