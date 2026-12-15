package com.e03.launcher.core.media

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/** QQ 音乐车机版专用协议：广播取歌名/歌词，URI action=20 下发真实播控。 */
object QqBridge {
    const val PACKAGE = "com.tencent.qqmusiccar"
    private const val ACTION_FROM_QQ = "com.tencent.qqmusiccar.action.PLAY_COMMAND_SEND_FOR_THIRD"
    private const val EXTRA = "com.tencent.qqmusiccar.EXTRA_COMMAND_DATA"
    private const val ACTION_TO_QQ = "com.tencent.qqmusiccar.action"
    private const val EXTRA_ACTION = "action"
    private const val EXTRA_PULL = "pull_from"
    private const val CMD_ALLOW_SEND_OUTSIDE = 100
    private const val URI_CONTROL = 20

    data class Payload(
        val title: String,
        val artist: String,
        val durationMs: Long,
        val positionMs: Long,
        val playing: Boolean,
        val lyric: String?,
    )

    private var receiver: BroadcastReceiver? = null
    private var onPayload: ((Payload) -> Unit)? = null

    fun start(context: Context, onPayload: (Payload) -> Unit) {
        this.onPayload = onPayload
        if (receiver != null) return
        val app = context.applicationContext
        val r = object : BroadcastReceiver() {
            override fun onReceive(c: Context, intent: Intent) {
                val raw = intent.getStringExtra(EXTRA) ?: return
                parse(raw)?.let { onPayload(it) }
            }
        }
        receiver = r
        runCatching { app.registerReceiver(r, IntentFilter(ACTION_FROM_QQ)) }
    }

    fun stop(context: Context) {
        receiver?.let { runCatching { context.applicationContext.unregisterReceiver(it) } }
        receiver = null
        onPayload = null
    }

    fun isInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(PACKAGE, 0) }.isSuccess

    fun openSendDoor(context: Context) {
        if (!isInstalled(context)) return
        runCatching {
            val intent = Intent(ACTION_TO_QQ)
                .putExtra(EXTRA_ACTION, CMD_ALLOW_SEND_OUTSIDE)
                .putExtra(EXTRA_PULL, 45124L)
                .setPackage(PACKAGE)
            context.applicationContext.sendBroadcast(intent)
        }
    }

    fun sendControl(context: Context, action: String, foreground: Boolean = false): Boolean {
        val code = when (action) {
            "play" -> 0
            "pause" -> 1
            "previous" -> 2
            "next" -> 3
            else -> return false
        }
        if (!isInstalled(context)) return false
        val uri = "qqmusiccar://?action=$URI_CONTROL&m0=$code"
        return runCatching {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).setPackage(PACKAGE)
            if (foreground) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.applicationContext.startActivity(intent)
            } else {
                context.applicationContext.sendBroadcast(intent)
            }
            true
        }.getOrDefault(false)
    }

    fun parse(raw: String?): Payload? {
        if (raw.isNullOrBlank()) return null
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val command = root.optJSONObject("command") ?: return null
        val data = command.optJSONObject("data") ?: return null
        val title = data.optString("key_title").trim()
        val lyric = data.optString("lyric").takeIf { it.isNotBlank() }
        val state = if (data.has("state")) data.optInt("state", 1) else 1
        if (title.isBlank() && lyric == null) return null
        return Payload(
            title = title,
            artist = artistOf(data),
            durationMs = data.optLong("total_time", 0L).coerceAtLeast(0L),
            positionMs = data.optLong("curr_time", 0L).coerceAtLeast(0L),
            playing = state == 1,
            lyric = lyric,
        )
    }

    private fun artistOf(data: JSONObject): String {
        val value = data.opt("key_artist") ?: return data.optString("singer").trim()
        if (value is String) return value.trim()
        if (value is JSONObject) return value.optString("singer").trim()
        if (value is JSONArray) {
            for (i in 0 until value.length()) {
                val item = value.opt(i)
                val name = when (item) {
                    is JSONObject -> item.optString("singer")
                    is String -> item
                    else -> ""
                }
                if (name.isNotBlank()) return name.trim()
            }
        }
        return data.optString("singer").trim()
    }
}
