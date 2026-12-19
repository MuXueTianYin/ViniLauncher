package com.e03.launcher.core.key

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import java.io.BufferedReader
import java.io.InputStreamReader

/** 平台签名系统包可用 READ_LOGS 监听 XCInputService 的 ECARX 媒体键日志，补齐显式广播只发原厂媒体中心的问题。 */
object WheelLogTap {
    @Volatile private var process: Process? = null

    fun keyCodeOf(line: String): Int? = when {
        line.contains("injectInputEvent MEDIA_NEXT") -> KeyEvent.KEYCODE_MEDIA_NEXT
        line.contains("injectInputEvent MEDIA_PREVIOUS") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        line.contains("injectInputEvent MEDIA_PLAY_PAUSE") -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        line.contains("injectInputEvent R_MEDIA_PLAY_PAUSE") -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        line.contains("injectInputEvent KEYCODE_MEDIA_FAST_FORWARD") -> KeyEvent.KEYCODE_MEDIA_NEXT
        line.contains("injectInputEvent KEYCODE_MEDIA_REWIND") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        else -> null
    }

    @Synchronized
    fun sync(context: Context, enabled: Boolean) {
        if (!enabled) {
            stop()
            return
        }
        if (process != null) return
        val app = context.applicationContext ?: context
        val handler = Handler(Looper.getMainLooper())
        val p = runCatching {
            ProcessBuilder("/system/bin/logcat", "-v", "brief", "-T", "1", "-s", "ECARX")
                .redirectErrorStream(true)
                .start()
        }.getOrNull() ?: return
        process = p
        Thread({
            try {
                BufferedReader(InputStreamReader(p.inputStream)).useLines { lines ->
                    for (line in lines) {
                        val code = keyCodeOf(line) ?: continue
                        handler.post { OemKeyReceiver.handleMedia(app, code, "LogTap") }
                    }
                }
            } catch (_: Throwable) {
            } finally {
                stopProcess(p)
            }
        }, "wheel-log-tap").apply { isDaemon = true }.start()
    }

    @Synchronized
    private fun stop() {
        process?.destroy()
        process = null
    }

    @Synchronized
    private fun stopProcess(p: Process) {
        if (process === p) process = null
    }
}
