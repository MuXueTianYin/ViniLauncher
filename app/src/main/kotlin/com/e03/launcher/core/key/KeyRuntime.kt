package com.e03.launcher.core.key

import com.e03.launcher.core.dockToast
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import com.e03.launcher.core.AppManager
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.media.MediaBridge

/** 车机方控按键协议与解析。 */
object OemKeyProtocol {
    const val ACTION_MEDIA_BUTTON = "android.intent.action.MEDIA_BUTTON"
    const val ACTION_VOICE = "ecarx.intent.action.ECARX_KEY_RVOICEASSIST_EVENT"
    const val ACTION_CUSTOM = "ecarx.intent.action.ECARX_KEY_CUSTOM_EVENT"
    const val ACTION_SRC = "ecarx.intent.action.ECARX_KEY_RSRC_EVENT"
    const val ACTION_CALL = "ecarx.intent.action.ECARX_KEY_RCALL_EVENT"
    const val ACTION_MULTI = "ecarx.intent.action.ECARX_KEY_RMULTIFUNCTION_EVENT"
    const val ACTION_VOICE_LAUNCH = "ecarx.intent.action.ECARX_KEY_EVENT_RVOICE_EVENT"
    const val EXTRA_KEY_EVENT = "android.intent.extra.KEY_EVENT"
    const val EXTRA_KEY_TYPE = "ecarx.extra.ECARX_KEY_EVENT_TYPE"
    const val EXTRA_KEY_ACTION = "ecarx.extra.ECARX_KEY_ACTION_TYPE"
    const val KEY_R_VOICE_ASSIST = 200231
    const val KEY_R_VOICE_FRONT = 400001
    const val KEY_ASSIST = 219
    const val KEY_VOICE_ASSIST = 231
    const val KEY_SEARCH = 84
    const val KEY_VOICE_COMMAND = 112
    const val KEY_MEDIA_PLAY_PAUSE = 85
    const val KEY_MEDIA_PREV = 88
    const val KEY_R_MEDIA_PREV = 200088
    const val KEY_MEDIA_NEXT = 87
    const val KEY_R_MEDIA_NEXT = 200087
    val OEM_ACTIONS = listOf(ACTION_VOICE, ACTION_CUSTOM, ACTION_SRC, ACTION_CALL, ACTION_MULTI)
    val VOICE_KEY_CODES = intArrayOf(KEY_R_VOICE_ASSIST, KEY_VOICE_ASSIST, KEY_ASSIST, KEY_SEARCH, 108, 204, KEY_VOICE_COMMAND, KEY_R_VOICE_FRONT)
    fun isVoiceKey(code: Int): Boolean = VOICE_KEY_CODES.contains(code)
    fun isOemAction(action: String?): Boolean = action != null && OEM_ACTIONS.contains(action)
    fun isMediaPrev(code: Int): Boolean = code == KEY_MEDIA_PREV || code == KEY_R_MEDIA_PREV
    fun isMediaNext(code: Int): Boolean = code == KEY_MEDIA_NEXT || code == KEY_R_MEDIA_NEXT
    val trackKeys = intArrayOf(KEY_MEDIA_NEXT, KEY_MEDIA_PREV, KEY_R_MEDIA_NEXT, KEY_R_MEDIA_PREV,
        KeyEvent.KEYCODE_MEDIA_FAST_FORWARD, KeyEvent.KEYCODE_MEDIA_REWIND)

    fun trackCode(code: Int): Int = when (code) {
        KEY_R_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> KEY_MEDIA_NEXT
        KEY_R_MEDIA_PREV, KeyEvent.KEYCODE_MEDIA_REWIND -> KEY_MEDIA_PREV
        else -> code
    }

    fun describe(keyCode: Int, press: String): String = "$press #$keyCode"
}

/** 语音键单击/双击/长按 → 驾驶模式/360/语音助手；Home 手势由 HomeKeyRuntime 单独处理。 */
object KeyRuntime {
    @Volatile var onToggle360: (() -> Unit)? = null
    @Volatile var onVoiceAssist: (() -> Unit)? = null

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var pendingClick: Runnable? = null
    private var pendingKey = -1
    private var pendingAt = 0L
    private var downKey = -1
    private var longHandled = false
    private var longRunnable: Runnable? = null

    fun dispatchOem(context: Context, keyCode: Int, press: String, sourceAction: String): Boolean {
        val prefs = Prefs(context)
        if (!prefs.keysEnhanced || !OemKeyProtocol.isVoiceKey(keyCode)) return false
        prefs.lastKeyDiag = "${OemKeyProtocol.describe(keyCode, press)} · $sourceAction"
        return when (press) {
            "LONG" -> {
                cancelPending()
                val action = prefs.voiceLongAction
                if (action == Prefs.ACTION_NONE) false else perform(context, action, prefs.voiceLongMode)
            }
            "DOUBLE" -> {
                cancelPending()
                val action = if (prefs.voiceDoubleAction == Prefs.ACTION_NONE) prefs.voiceClickAction else prefs.voiceDoubleAction
                if (action == Prefs.ACTION_NONE || action == Prefs.ACTION_VOICE_ASSIST) false
                else perform(context, action, prefs.voiceDoubleMode)
            }
            else -> handleClick(context, prefs, keyCode)
        }
    }

    fun onKeyEvent(context: Context, event: KeyEvent): Boolean {
        val prefs = Prefs(context)
        val code = event.keyCode
        if (prefs.mediaKeyTakeover && OemKeyProtocol.trackCode(code) in KeyEvent.KEYCODE_MEDIA_NEXT..KeyEvent.KEYCODE_MEDIA_PREVIOUS) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                OemKeyReceiver.handleMedia(context, code, "KeyEvent")
            }
            return true
        }
        if (!prefs.keysEnhanced || !OemKeyProtocol.isVoiceKey(code)) return false
        val hasCustom = listOf(prefs.voiceClickAction, prefs.voiceDoubleAction, prefs.voiceLongAction)
            .any { it != Prefs.ACTION_NONE && it != Prefs.ACTION_VOICE_ASSIST }
        if (!hasCustom) return false
        when (event.action) {
            KeyEvent.ACTION_DOWN -> {
                if (event.repeatCount > 0) return true
                downKey = code
                longHandled = false
                val r = Runnable {
                    if (downKey == code && !longHandled) {
                        longHandled = true
                        prefs.lastKeyDiag = "${OemKeyProtocol.describe(code, "LONG")} · KeyEvent"
                        val action = prefs.voiceLongAction
                        if (action != Prefs.ACTION_NONE && action != Prefs.ACTION_VOICE_ASSIST) {
                            perform(context, action, prefs.voiceLongMode)
                        } else if (action == Prefs.ACTION_VOICE_ASSIST) {
                            launchVoice(context)
                        }
                    }
                }
                longRunnable = r
                main.postDelayed(r, 500L)
                return true
            }
            KeyEvent.ACTION_UP -> {
                if (event.keyCode != downKey) return false
                longRunnable?.let { main.removeCallbacks(it) }
                downKey = -1
                if (longHandled) {
                    longHandled = false
                    return true
                }
                prefs.lastKeyDiag = "${OemKeyProtocol.describe(code, "CLICK")} · KeyEvent"
                handleClick(context, prefs, code)
                return true
            }
        }
        return false
    }

    fun simulate(context: Context, press: String): Boolean {
        val handled = dispatchOem(context, OemKeyProtocol.KEY_R_VOICE_ASSIST, press, "selftest")
        prefs(context).lastKeyDiag = "${
            OemKeyProtocol.describe(OemKeyProtocol.KEY_R_VOICE_ASSIST, press)
        } · selftest · ${if (handled) "已处理" else "放行"}"
        return handled
    }

    private fun handleClick(context: Context, prefs: Prefs, keyCode: Int): Boolean {
        val now = SystemClock.uptimeMillis()
        val pending = pendingClick
        if (pending != null && pendingKey == keyCode && now - pendingAt <= 380L) {
            main.removeCallbacks(pending)
            pendingClick = null
            pendingKey = -1
            val action = if (prefs.voiceDoubleAction == Prefs.ACTION_NONE) prefs.voiceClickAction else prefs.voiceDoubleAction
            if (action == Prefs.ACTION_NONE || action == Prefs.ACTION_VOICE_ASSIST) return false
            return perform(context, action, prefs.voiceDoubleMode)
        }
        val clickAction = prefs.voiceClickAction
        val marker = Runnable {
            pendingClick = null
            pendingKey = -1
        }
        pendingClick = marker
        pendingKey = keyCode
        pendingAt = now
        if (clickAction == Prefs.ACTION_NONE || clickAction == Prefs.ACTION_VOICE_ASSIST) {
            main.postDelayed(marker, 380L)
            return false
        }
        val runClick = Runnable {
            pendingClick = null
            pendingKey = -1
            perform(context, clickAction, prefs.voiceClickMode)
        }
        pendingClick = runClick
        main.postDelayed(runClick, 380L)
        return true
    }

    private fun perform(context: Context, action: Int, mode: Int): Boolean = when (action) {
        Prefs.ACTION_DRIVE_MODE -> {
            val ok = VehicleBridge.applyDriveMode(mode)
            if (!ok) {
                val label = Prefs.DRIVE_MODE_LABELS.getOrElse(Prefs.DRIVE_MODES.indexOf(mode)) { "舒适" }
                dockToast(context, "驾驶模式（模拟）：$label")
            }
            true
        }
        Prefs.ACTION_360_TOGGLE -> {
            val callback = onToggle360
            if (callback != null) callback() else VehicleBridge.toggle360()
            true
        }
        Prefs.ACTION_VOICE_ASSIST -> {
            val callback = onVoiceAssist
            if (callback != null) callback() else launchVoice(context)
            true
        }
        Prefs.ACTION_IGNORE_360 -> {
            Camera360Link.ignoreTriggersMinutes(5)
            dockToast(context, "已忽略 360 增强触发 5 分钟")
            true
        }
        Prefs.ACTION_ISS_TOGGLE -> {
            Thread({
                VehicleBridge.toggleIss { _, msg ->
                    main.post { dockToast(context.applicationContext, msg) }
                }
            }, "key-iss-toggle").apply { isDaemon = true }.start()
            true
        }
        Prefs.ACTION_OPEN_APP -> {
            val pkg = prefs(context).voiceOpenAppPkg
            if (pkg.isBlank()) {
                dockToast(context, "未设置语音键打开的应用")
                true
            } else if (AppManager.launch(context, pkg)) {
                true
            } else {
                dockToast(context, "无法打开指定应用")
                true
            }
        }
        else -> false
    }

    fun launchVoice(context: Context) {
        runCatching {
            val intent = Intent(OemKeyProtocol.ACTION_VOICE_LAUNCH)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND or 0x01000000)
            context.sendOrderedBroadcast(intent, null)
        }.onFailure {
            runCatching {
                context.startActivity(Intent("android.intent.action.VOICE_ASSIST").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private fun cancelPending() {
        pendingClick?.let { main.removeCallbacks(it) }
        pendingClick = null
        pendingKey = -1
    }

    private fun prefs(context: Context): Prefs = Prefs(context)
}

/** 静态方控接收器：语音键 → KeyRuntime；媒体键接管（ecarx 媒体广播 + MEDIA_BUTTON）→ MediaBridge。 */
object WheelTracks : InputHub.Listener {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var app: Context? = null

    fun sync(context: Context, enabled: Boolean) {
        if (enabled == (app != null)) return
        app = if (enabled) context.applicationContext else null
        if (enabled) InputHub.register(context, OemKeyProtocol.trackKeys, this)
        else InputHub.unregister(this)
    }

    override fun onKeyPressed(keyCode: Int): Boolean {
        val ctx = app ?: return false
        val active = MediaBridge.get().currentPackage().isNotBlank()
        main.post {
            if (app == null) return@post
            if (active && MediaBridge.get().currentPackage().isNotBlank()) {
                OemKeyReceiver.handleMedia(ctx, keyCode, "AdaptAPI")
            } else {
                Prefs(ctx).lastKeyDiag = "AdaptAPI · $keyCode · 无媒体会话"
            }
        }
        return active
    }

    override fun onKeyReleased(keyCode: Int) = app != null && MediaBridge.get().currentPackage().isNotBlank()
}

class OemKeyReceiver(private val mediaOnly: Boolean = false) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action.orEmpty()
        val prefs = Prefs(context)
        if (isMediaAction(action)) {
            if (prefs.mediaKeyTakeover) {
                val code = mediaKeyCode(intent, action)
                if (code >= 0) {
                    if (handleMedia(context, code, action) && isOrderedBroadcast) abortBroadcast()
                    return
                }
            }
            if (action == OemKeyProtocol.ACTION_MEDIA_BUTTON) return
        }
        if (mediaOnly || !OemKeyProtocol.isOemAction(action)) return
        val keyCode = intent.getIntExtra(OemKeyProtocol.EXTRA_KEY_TYPE, 0)
        val actionType = intent.getIntExtra(OemKeyProtocol.EXTRA_KEY_ACTION, 0)
        val press = if (actionType == 1) "LONG" else "CLICK"
        if (KeyRuntime.dispatchOem(context, keyCode, press, action)) {
            runCatching { abortBroadcast() }
        }
    }

    private fun isMediaAction(action: String): Boolean =
        action == OemKeyProtocol.ACTION_MEDIA_BUTTON ||
            action in MEDIA_ACTIONS

    /** 参考 E03Tools KeyInjectService：从 KeyEvent / extras / action 名解析媒体键码。 */
    private fun mediaKeyCode(intent: Intent, action: String): Int {
        val rawKey = intent.getIntExtra(OemKeyProtocol.EXTRA_KEY_TYPE, -1)
        if (OemKeyProtocol.isMediaNext(rawKey) || OemKeyProtocol.isMediaPrev(rawKey)) return rawKey
        if (action == OemKeyProtocol.ACTION_MEDIA_BUTTON) {
            @Suppress("DEPRECATION")
            val event = intent.getParcelableExtra<KeyEvent>(OemKeyProtocol.EXTRA_KEY_EVENT) ?: return -1
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount != 0) return -1
            return event.keyCode
        }
        val extras = intent.extras
        if (extras != null) {
            for (key in extras.keySet()) {
                val value = extras.get(key)
                if (value is Int && OemKeyProtocol.trackCode(value) in MEDIA_KEY_CODES) return value
            }
        }
        val upper = action.uppercase()
        return when {
            upper.contains("NEXT") -> KeyEvent.KEYCODE_MEDIA_NEXT
            upper.contains("PREV") -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            upper.contains("SEEK_INC") -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            upper.contains("SEEK_DEC") -> KeyEvent.KEYCODE_MEDIA_REWIND
            // RMULTIFUNCTION/RSRC/CUSTOM 既可能承载媒体键（extras 中为 85/87/88/89/90），也可能承载语音键
            // （extras 为 KEY_TYPE/KEY_ACTION）；未带媒体键码时不按 action 名猜测，交给下方 OEM 语音键分发。
            else -> -1
        }
    }

    companion object {
        fun mediaFilter() = android.content.IntentFilter().apply {
            MEDIA_ACTIONS.forEach { addAction(it) }
            addAction(OemKeyProtocol.ACTION_MEDIA_BUTTON)
            priority = 1000
        }

        // 方向盘同一次按压可能经动态广播、静态广播和 Activity 重复送达。
        var lastRawMediaKey: Int? = null
            private set

        fun handleMedia(context: Context, raw: Int, action: String): Boolean {
            val code = OemKeyProtocol.trackCode(raw)
            if (code !in MEDIA_KEY_CODES) return false
            val media = MediaBridge.get()
            if (action == OemKeyProtocol.ACTION_MEDIA_BUTTON && media.currentPackage().isEmpty()) return false
            val now = SystemClock.uptimeMillis()
            if (code == lastMediaKeyCode && now - lastMediaKeyAt < 500L) return true
            lastRawMediaKey = raw
            lastMediaKeyCode = code
            lastMediaKeyAt = now
            if (media.currentPackage().isEmpty()) media.start(context.applicationContext)
            val label = when (code) {
                KeyEvent.KEYCODE_MEDIA_NEXT -> { media.next(); "下一曲" }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> { media.prev(); "上一曲" }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { media.playPause(); "播放/暂停" }
                KeyEvent.KEYCODE_MEDIA_PLAY -> { media.play(); "播放" }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> { media.pause(); "暂停" }
                else -> return false
            }
            Prefs(context).lastKeyDiag = "$label · $raw → $code · $action"
            Logx.i(LogTags.KEYS, "方控多媒体键接管", "key" to code, "action" to label, "from" to action)
            return true
        }

        private val MEDIA_ACTIONS = setOf(
            "ecarx.intent.action.ECARX_KEY_RMULTIFUNCTION_EVENT",
            "ecarx.intent.action.ECARX_KEY_RSRC_EVENT",
            "ecarx.intent.action.ECARX_KEY_CUSTOM_EVENT",
            "ecarx.intent.action.ECARX_KEY_SEEK_INC",
            "ecarx.intent.action.ECARX_KEY_SEEK_DEC",
            "ecarx.intent.action.ECARX_KEY_RNEXT_EVENT",
            "ecarx.intent.action.ECARX_KEY_RPREVIOUS_EVENT",
        )
        private val MEDIA_KEY_CODES = intArrayOf(
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_NEXT,
            KeyEvent.KEYCODE_MEDIA_PREVIOUS,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
        )
        @Volatile private var lastMediaKeyAt = 0L
        @Volatile private var lastMediaKeyCode = -1
    }
}
