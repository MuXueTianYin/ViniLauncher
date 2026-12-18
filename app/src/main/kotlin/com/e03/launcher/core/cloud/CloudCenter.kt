package com.e03.launcher.core.cloud

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.net.Digest
import com.e03.launcher.core.net.FileDownload
import java.io.File
import java.util.concurrent.Executors

/**
 * 云端应用 / 在线更新的运行态（单例）：拉清单、检查更新、下载校验、静默安装。
 *
 * 状态只在主线程读写（后台线程结果统一 post 回主线程），UI 绑定 [bind] 后每次变化自动 invalidate。
 * 下载复用 [FileDownload]（长度 + SHA-256 校验），安装复用 [AppManager.installApk]（PackageInstaller）。
 */
object CloudCenter {

    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "e03-cloud").apply { isDaemon = true } }

    private var owner: Any? = null
    private var onChanged: (() -> Unit)? = null

    var apps: List<CloudApi.CloudApp>? = null
        private set
    var appsLoading: Boolean = false
        private set
    var appsError: String = ""
        private set

    var update: CloudApi.UpdateInfo? = null
        private set
    var updateLoading: Boolean = false
        private set
    var updateError: String = ""
        private set
    private var updateCheckedFor = -1

    /** 当前进行中的任务："app:<id>" / "update" / 空串。 */
    var busyKey: String = ""
        private set
    var progress: Int = 0
        private set
    var phase: String = ""
        private set
    var detail: String = ""
        private set
    var lastMessage: String = ""
        private set
    var lastMessageIsError: Boolean = false
        private set
    var updateMessage: String = ""
        private set
    var updateMessageIsError: Boolean = false
        private set

    fun bind(owner: Any, onChanged: () -> Unit) {
        this.owner = owner
        this.onChanged = onChanged
    }

    fun unbind(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            this.onChanged = null
        }
    }

    private fun update(block: () -> Unit) {
        val apply = {
            block()
            onChanged?.invoke()
        }
        if (Looper.myLooper() == Looper.getMainLooper()) apply() else main.post { apply() }
    }

    fun ensureApps() {
        if (apps != null || appsLoading) return
        loadApps()
    }

    fun refreshApps() {
        if (appsLoading) return
        loadApps()
    }

    private fun loadApps() {
        appsLoading = true
        appsError = ""
        update {}
        io.execute {
            val res = CloudApi.fetchApps()
            Logx.i(LogTags.APK_STORE, "云端应用清单拉取", "ok" to res.ok, "count" to (res.data?.size ?: 0), "reason" to res.error)
            update {
                appsLoading = false
                if (res.ok) {
                    apps = res.data ?: emptyList()
                    appsError = ""
                } else {
                    appsError = res.error.ifBlank { "网络异常" }
                }
            }
        }
    }

    fun ensureUpdate(versionCode: Int) {
        if (updateLoading || busyKey == "update") return
        if (updateCheckedFor == versionCode) return
        loadUpdate(versionCode)
    }

    fun refreshUpdate(versionCode: Int) {
        if (updateLoading || busyKey == "update") return
        loadUpdate(versionCode)
    }

    private fun loadUpdate(versionCode: Int) {
        updateCheckedFor = versionCode
        updateLoading = true
        updateError = ""
        updateMessage = ""
        updateMessageIsError = false
        update {}
        io.execute {
            val res = CloudApi.checkUpdate(versionCode)
            Logx.i(
                LogTags.UPDATE,
                "在线更新检查",
                "versionCode" to versionCode,
                "ok" to res.ok,
                "hasUpdate" to (res.data?.hasUpdate ?: false),
                "latest" to (res.data?.versionCode ?: 0),
                "reason" to res.error,
            )
            update {
                updateLoading = false
                if (res.ok) {
                    update = res.data
                    updateError = ""
                } else {
                    updateError = res.error.ifBlank { "网络异常" }
                }
            }
        }
    }

    /** 下载并静默安装一个云端应用。 */
    fun installApp(context: Context, app: CloudApi.CloudApp) {
        if (busyKey.isNotEmpty()) return
        val appCtx = context.applicationContext
        busyKey = "app:${app.id}"
        progress = 0
        phase = "下载中"
        detail = ""
        lastMessage = ""
        lastMessageIsError = false
        update {}
        io.execute {
            val dir = File(appCtx.cacheDir, "cloud").apply { mkdirs() }
            val target = File(dir, "${app.packageName}-${app.versionCode}.apk")
            Logx.i(
                LogTags.APK_STORE,
                "云端应用开始下载",
                "name" to app.name,
                "pkg" to app.packageName,
                "size" to app.sizeBytes,
                "url" to app.downloadUrl,
            )
            val fail = downloadTo(target, app.downloadUrl, app.sizeBytes, app.sha256, LogTags.APK_STORE, "云端应用") { p, text ->
                update {
                    progress = p
                    if (text.isNotEmpty()) detail = text
                }
            }
            if (fail != null) {
                update {
                    busyKey = ""
                    phase = ""
                    detail = ""
                    lastMessage = "下载失败：$fail"
                    lastMessageIsError = true
                }
                return@execute
            }
            update {
                progress = 100
                phase = "安装中"
                detail = ""
            }
            main.post {
                AppManager.installApk(appCtx, target, app.name) { ok, msg ->
                    update {
                        busyKey = ""
                        phase = ""
                        detail = ""
                        lastMessage = if (ok) "「${app.name}」安装成功" else "「${app.name}」安装失败：$msg"
                        lastMessageIsError = !ok
                    }
                }
            }
        }
    }

    /** 下载并静默安装在线更新 APK。 */
    fun installUpdate(context: Context, info: CloudApi.UpdateInfo) {
        if (busyKey.isNotEmpty()) return
        val appCtx = context.applicationContext
        busyKey = "update"
        progress = 0
        phase = "下载中"
        detail = ""
        updateMessage = ""
        updateMessageIsError = false
        update {}
        io.execute {
            val dir = File(appCtx.cacheDir, "cloud").apply { mkdirs() }
            val safeName = info.versionName.ifBlank { info.versionCode.toString() }
                .replace(Regex("""[/\\:*?"<>|\r\n\t]+"""), "_")
            val target = File(dir, "E03Launcher-$safeName.apk")
            Logx.i(
                LogTags.UPDATE,
                "在线更新开始下载",
                "versionCode" to info.versionCode,
                "versionName" to info.versionName,
                "size" to info.sizeBytes,
                "url" to info.downloadUrl,
            )
            val fail = downloadTo(target, info.downloadUrl, info.sizeBytes, info.sha256, LogTags.UPDATE, "在线更新") { p, text ->
                update {
                    progress = p
                    if (text.isNotEmpty()) detail = text
                }
            }
            if (fail != null) {
                update {
                    busyKey = ""
                    phase = ""
                    detail = ""
                    updateMessage = "更新下载失败：$fail"
                    updateMessageIsError = true
                }
                return@execute
            }
            update {
                progress = 100
                phase = "安装中"
                detail = ""
            }
            main.post {
                AppManager.installApk(appCtx, target, "viniLauncher ${info.versionName}") { ok, msg ->
                    update {
                        busyKey = ""
                        phase = ""
                        detail = ""
                        updateMessage = if (ok) "更新安装成功，桌面将自动重启" else "更新安装失败：$msg"
                        updateMessageIsError = !ok
                    }
                }
            }
        }
    }

    /** 下载到 target 并校验长度/SHA-256；成功返回 null，失败返回原因。 */
    private fun downloadTo(
        target: File,
        url: String,
        expectSize: Long,
        expectSha: String,
        tag: String,
        label: String,
        onProg: (Int, String) -> Unit,
    ): String? {
        if (isLocalFileValid(target, expectSize, expectSha)) {
            Logx.i(tag, "$label 本地已有完整缓存，直接复用", "file" to target.name, "bytes" to target.length())
            onProg(100, "")
            return null
        }
        var lastPct = -1
        var lastDetailAt = 0L
        val res = FileDownload.download(
            url = url,
            target = target,
            expectSize = expectSize,
            expectSha256 = expectSha,
            onProgress = { p ->
                if (p != lastPct) {
                    lastPct = p
                    onProg(p, "")
                }
            },
            onDetail = { read, total, elapsed ->
                val now = System.currentTimeMillis()
                if (now - lastDetailAt >= 250L) {
                    lastDetailAt = now
                    val sec = (elapsed / 1000.0).coerceAtLeast(0.1)
                    val totalText = if (total > 0) CloudApi.formatBytes(total) else "?"
                    val text = "${CloudApi.formatBytes(read)} / $totalText · ${CloudApi.formatBytes((read / sec).toLong())}/s"
                    val pct = if (total > 0) ((read * 100) / total).toInt().coerceIn(0, 100) else lastPct.coerceAtLeast(0)
                    onProg(pct, text)
                }
            },
        )
        return when (res) {
            is FileDownload.Result.Ok -> {
                Logx.i(tag, "$label 下载完成", "file" to target.name, "bytes" to res.bytes, "elapsedMs" to res.elapsedMs)
                null
            }
            is FileDownload.Result.Failed -> {
                Logx.w(tag, "$label 下载失败", "file" to target.name, "reason" to res.reason, "url" to url)
                res.reason
            }
        }
    }

    private fun isLocalFileValid(file: File, expectSize: Long, expectSha: String): Boolean {
        if (!file.isFile || file.length() <= 0L) return false
        if (expectSize > 0L && file.length() != expectSize) return false
        if (expectSha.isBlank()) return false
        val actual = Digest.sha256Hex(file) ?: return false
        return actual.equals(expectSha, ignoreCase = true)
    }
}
