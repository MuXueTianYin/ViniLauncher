package com.e03.launcher.core.net

import android.content.Context
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.VehicleSignals
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.Locale

/**
 * 局域网 HTTP：文件传输 + 只读调试页（同一端口）。
 *
 * - `GET /`                 文件列表 + 上传
 * - `GET /f/<name>`         下载
 * - `PUT /u/<name>`         上传
 * - `GET /debug`            调试首页（HTML）
 * - `GET /debug/prefs.json` 偏好快照
 * - `GET /debug/logs.txt`   最近日志
 * - `GET /debug/status.txt` 运行状态（含 360 实车信号）
 */
object LanServer {

    const val PORT = 8686

    @Volatile
    var running: Boolean = false
        private set

    @Volatile
    private var lastError: String? = null

    private var server: ServerSocket? = null
    private var thread: Thread? = null
    private var rootDir: File? = null
    @Volatile
    private var appCtx: Context? = null

    fun root(context: Context): File =
        File(context.applicationContext.getExternalFilesDir(null) ?: context.filesDir, "LanTransfer")
            .apply { if (!exists()) mkdirs() }

    fun error(): String? = lastError

    /** 车机在局域网里的 IPv4（取第一个非回环地址）；没有网络时返回 null。 */
    fun localIpv4(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .asSequence()
            .filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList().asSequence() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull()
            ?.hostAddress
    }.getOrNull()

    fun start(context: Context): Boolean {
        if (running) return true
        val app = context.applicationContext
        appCtx = app
        val dir = root(app)
        rootDir = dir
        return runCatching {
            val socket = ServerSocket(PORT)
            server = socket
            running = true
            lastError = null
            thread = Thread({ acceptLoop(socket, dir) }, "e03-lan-server").apply {
                isDaemon = true
                start()
            }
            Logx.i(LogTags.LAN, "局域网传输已启动", "port" to PORT, "dir" to dir.absolutePath)
            true
        }.getOrElse {
            lastError = "${it.javaClass.simpleName}: ${it.message}"
            running = false
            Logx.w(LogTags.LAN, "局域网传输启动失败", "port" to PORT, "reason" to lastError)
            false
        }
    }

    fun stop() {
        running = false
        runCatching { server?.close() }
        server = null
        thread = null
        Logx.i(LogTags.LAN, "局域网传输已停止")
    }

    private fun acceptLoop(socket: ServerSocket, dir: File) {
        while (running && !socket.isClosed) {
            val client = runCatching { socket.accept() }.getOrNull() ?: break
            runCatching { handle(client, dir) }
                .onFailure { Logx.d(LogTags.LAN, "局域网请求处理失败", "reason" to "${it.javaClass.simpleName}: ${it.message}") }
            runCatching { client.close() }
        }
    }

    private fun handle(client: Socket, dir: File) {
        val input = BufferedInputStream(client.getInputStream())
        val output = BufferedOutputStream(client.getOutputStream())
        val requestLine = readLine(input) ?: return
        val parts = requestLine.split(' ')
        if (parts.size < 2) return respond(output, 400, "text/plain", "bad request".toByteArray())

        var contentLength = 0L
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(':').trim().toLongOrNull() ?: 0L
            }
        }

        val method = parts[0].uppercase(Locale.US)
        val path = parts[1].substringBefore('?')
        when {
            method == "GET" && (path == "/" || path.isEmpty()) ->
                respond(output, 200, "text/html; charset=utf-8", page(dir).toByteArray())

            method == "GET" && (path == "/debug" || path == "/debug/") ->
                respond(output, 200, "text/html; charset=utf-8", debugPage().toByteArray())

            method == "GET" && path == "/debug/prefs.json" ->
                respond(output, 200, "application/json; charset=utf-8", prefsJson().toByteArray())

            method == "GET" && path == "/debug/logs.txt" ->
                respond(output, 200, "text/plain; charset=utf-8", Logx.tail(200).ifBlank { "(暂无日志)" }.toByteArray())

            method == "GET" && path == "/debug/status.txt" ->
                respond(output, 200, "text/plain; charset=utf-8", statusText().toByteArray())

            method == "GET" && path.startsWith("/f/") -> {
                val name = decode(path.removePrefix("/f/"))
                val file = safeFile(dir, name)
                if (file == null || !file.isFile) {
                    respond(output, 404, "text/plain; charset=utf-8", "文件不存在".toByteArray())
                    return
                }
                val header = "HTTP/1.1 200 OK\r\n" +
                    "Content-Type: application/octet-stream\r\n" +
                    "Content-Length: ${file.length()}\r\n" +
                    "Content-Disposition: attachment; filename=\"$name\"\r\n\r\n"
                output.write(header.toByteArray())
                FileInputStream(file).use { it.copyTo(output, 64 * 1024) }
                output.flush()
            }

            method == "PUT" && path.startsWith("/u/") -> {
                val name = decode(path.removePrefix("/u/"))
                val target = safeFile(dir, name)
                if (target == null || contentLength <= 0L) {
                    respond(output, 400, "text/plain; charset=utf-8", "非法文件名".toByteArray())
                    return
                }
                var remaining = contentLength
                target.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    while (remaining > 0) {
                        val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                        if (read <= 0) break
                        out.write(buffer, 0, read)
                        remaining -= read
                    }
                }
                Logx.i(LogTags.LAN, "局域网收到文件", "name" to name, "bytes" to target.length())
                respond(output, 200, "text/plain; charset=utf-8", "ok".toByteArray())
            }

            else -> respond(output, 404, "text/plain; charset=utf-8", "not found".toByteArray())
        }
    }

    private fun prefsJson(): String {
        val ctx = appCtx ?: return "{}"
        val all = runCatching {
            ctx.getSharedPreferences("launcher_prefs", Context.MODE_PRIVATE).all
        }.getOrDefault(emptyMap())
        val body = all.entries.sortedBy { it.key }.joinToString(",\n") { (k, v) ->
            val value = when (v) {
                null -> "null"
                is Boolean, is Number -> v.toString()
                else -> "\"${escapeJson(v.toString())}\""
            }
            "  \"${escapeJson(k)}\": $value"
        }
        return "{\n$body\n}\n"
    }

    private fun statusText(): String {
        val snap = VehicleSignals.snapshot()
        return buildString {
            append("running=").append(running).append('\n')
            append("ip=").append(localIpv4() ?: "-").append('\n')
            append("port=").append(PORT).append('\n')
            append("360=").append(Camera360Link.liveStatus()).append('\n')
            append("signal.available=").append(snap.available).append('\n')
            append("signal.speedKmh=").append(snap.speedKmh).append('\n')
            append("signal.turnLamp=").append(snap.turnLamp).append('\n')
            append("signal.doorOpen=").append(snap.doorOpen).append('\n')
            append("signal.parkAssist=").append(snap.parkAssist).append('\n')
        }
    }

    private fun debugPage(): String = """
<!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>viniLauncher · 局域网调试</title>
<style>
body{font-family:system-ui,-apple-system,'Microsoft YaHei',sans-serif;background:#0f1519;color:#e6edf3;margin:0;padding:24px}
h1{font-size:20px;margin:0 0 8px}a{color:#5ee0b5;text-decoration:none;margin-right:16px}
p.muted{color:#8b98a5;font-size:13px}pre{background:#161d23;border:1px solid #232c34;border-radius:12px;padding:14px;overflow:auto;white-space:pre-wrap}
</style></head><body>
<h1>viniLauncher · 局域网调试</h1>
<p class="muted">只读快照 · 端口 $PORT</p>
<p><a href="/debug/status.txt">status.txt</a><a href="/debug/prefs.json">prefs.json</a><a href="/debug/logs.txt">logs.txt</a><a href="/">文件传输</a></p>
<pre>${escape(statusText())}</pre>
</body></html>
""".trimIndent()

    private fun escapeJson(value: String): String =
        value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")


    /** 只允许根目录下的单层文件名，挡掉 `../` 之类的路径穿越。 */
    private fun safeFile(dir: File, name: String): File? {
        val trimmed = name.trim().replace("\\", "").replace("/", "")
        if (trimmed.isEmpty() || trimmed == "." || trimmed == "..") return null
        return File(dir, trimmed)
    }

    private fun decode(value: String): String =
        runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

    private fun respond(out: BufferedOutputStream, code: Int, type: String, body: ByteArray) {
        val reason = when (code) {
            200 -> "OK"
            400 -> "Bad Request"
            404 -> "Not Found"
            else -> "Error"
        }
        out.write(
            ("HTTP/1.1 $code $reason\r\n" +
                "Content-Type: $type\r\n" +
                "Content-Length: ${body.size}\r\n" +
                "Connection: close\r\n\r\n").toByteArray(),
        )
        out.write(body)
        out.flush()
    }

    private fun readLine(input: BufferedInputStream): String? {
        val buffer = StringBuilder()
        while (true) {
            val b = input.read()
            if (b == -1) return if (buffer.isEmpty()) null else buffer.toString()
            if (b == '\n'.code) return buffer.toString().trimEnd('\r')
            buffer.append(b.toChar())
            if (buffer.length > 8192) return buffer.toString()
        }
    }

    private fun humanSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", bytes / 1024.0 / 1024.0)
        bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
        else -> "$bytes B"
    }

    private fun page(dir: File): String {
        val files = dir.listFiles()?.sortedByDescending { it.lastModified() } ?: emptyList()
        val rows = if (files.isEmpty()) {
            "<p class=muted>目录为空，先上传一个文件试试。</p>"
        } else {
            files.joinToString("") { f ->
                val name = f.name
                "<li><a href=\"/f/${encode(name)}\">${escape(name)}</a>" +
                    "<span class=muted>${humanSize(f.length())}</span></li>"
            }.let { "<ul>$it</ul>" }
        }
        return """
<!DOCTYPE html><html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>viniLauncher · 局域网传输</title>
<style>
body{font-family:system-ui,-apple-system,'Microsoft YaHei',sans-serif;background:#0f1519;color:#e6edf3;margin:0;padding:24px}
h1{font-size:20px;margin:0 0 4px}
p.muted,span.muted{color:#8b98a5;font-size:13px}
ul{list-style:none;padding:0;margin:16px 0}
li{display:flex;justify-content:space-between;align-items:center;padding:12px 14px;background:#161d23;border:1px solid #232c34;border-radius:12px;margin-bottom:8px}
a{color:#5ee0b5;text-decoration:none;word-break:break-all}
label{display:inline-block;margin-top:8px;padding:10px 16px;background:#1f6f5c;border-radius:10px;cursor:pointer}
input[type=file]{display:none}
#tip{margin-left:12px;font-size:13px;color:#8b98a5}
</style></head><body>
<h1>viniLauncher · 局域网传输</h1>
<p class="muted">目录：${escape(dir.absolutePath)}</p>
$rows
<label>上传文件<input type="file" multiple onchange="upload(this.files)"></label>
<span id="tip"></span>
<script>
async function upload(files){
  const tip=document.getElementById('tip');
  for(const f of files){
    tip.textContent='正在上传 '+f.name+' …';
    const r=await fetch('/u/'+encodeURIComponent(f.name),{method:'PUT',body:f});
    if(!r.ok){tip.textContent='上传失败：'+f.name;return;}
  }
  tip.textContent='上传完成，正在刷新…';
  location.reload();
}
</script>
</body></html>
""".trimIndent()
    }

    private fun encode(value: String): String =
        java.net.URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun escape(value: String): String =
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
