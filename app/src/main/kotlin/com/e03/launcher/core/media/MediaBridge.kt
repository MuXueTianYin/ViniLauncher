package com.e03.launcher.core.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import com.e03.launcher.core.LrcParser
import com.e03.launcher.core.LyricTimeline
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.extrapolatePositionMs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx

data class MediaSnapshot(
    val title: String,
    val artist: String,
    val source: String,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val artwork: Bitmap?,
    val pkg: String,
    val sourceId: String = MediaSources.GENERIC_ID,
    val lyrics: LyricTimeline? = null,
    val lyricIndex: Int = -1,
    val lyricWipe: Float = 0f,
    val lyricPending: Boolean = false,
    val playbackSpeed: Float = 1f,
)

/** 标准 MediaSession + QQ/网易云车机版专用通道；无会话/无权限时显示空态，不再用本地模拟媒体。 */
object MediaBridge {
    private var app: Context? = null
    private var prefs: Prefs? = null
    private var manager: MediaSessionManager? = null
    private var listener: ComponentName? = null
    @Volatile private var controller: MediaController? = null
    private var boundController: MediaController? = null
    private var boundCallback: MediaController.Callback? = null
    private var qqPayload: QqBridge.Payload? = null
    private var qqReceivedAt = 0L
    private var lastPkg: String = ""
    private var lastLrc: String? = null
    private var lastTimeline: LyricTimeline? = null
    /** 媒体会话/QQ 播放状态或元数据变化回调（由桌面立即同步快照并驱动高频歌词高亮）。 */
    var onSessionStateChanged: (() -> Unit)? = null
    private val main = Handler(Looper.getMainLooper())
    private var launchAfter = 0L
    private var autoLaunchRunning = false
    private var autoLaunchDone = false
    private var autoLaunchToken = 0
    private var autoLaunchTicks = 0
    private var autoLaunchPlaySent = false
    private var autoLaunchLaunchAttempts = 0
    /** 音乐自启动状态机：每秒检查一次，最多 10 次（约 10 秒）。 */
    private val AUTO_LAUNCH_MAX_TICKS = 10

    fun get(): MediaBridge = this

    fun start(context: Context) {
        val application = context.applicationContext
        app = application
        prefs = Prefs(application)
        lastPkg = prefs?.stringValue("last_media_pkg", "") ?: ""
        listener = ComponentName(application, MediaNotificationListener::class.java)
        manager = application.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
        QqBridge.start(application) { payload ->
            qqPayload = payload
            qqReceivedAt = SystemClock.elapsedRealtime()
            onSessionStateChanged?.invoke()
        }
        if (prefs?.musicSource == "qq") QqBridge.openSendDoor(application)
        invalidate()
    }

    fun invalidate() {
        val msm = manager ?: return
        val component = listener
        main.post {
            val sessions = runCatching {
                val enabled = component?.let { msm.getActiveSessions(it) }
                if (!enabled.isNullOrEmpty()) enabled else msm.getActiveSessions(null)
            }.getOrElse {
                runCatching { msm.getActiveSessions(null) }.getOrDefault(emptyList())
            }
            val preferred = preferredPackage()
            val chosen = sessions.firstOrNull { preferred != null && it.packageName == preferred && usable(it) }
                ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING && usable(it) }
                ?: sessions.firstOrNull { usable(it) }
                ?: sessions.firstOrNull()
            controller = chosen
            bindControllerCallback(chosen)
        }
    }

    /** 订阅绑定会话的播放状态/元数据变化，暂停、切歌、seek 后立即刷新歌词与进度。 */
    private fun bindControllerCallback(c: MediaController?) {
        if (c === boundController) return
        val oldC = boundController
        val oldCb = boundCallback
        boundController = c
        boundCallback = null
        if (oldC != null && oldCb != null) runCatching { oldC.unregisterCallback(oldCb) }
        if (c == null) return
        val cb = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: PlaybackState?) {
                onSessionStateChanged?.invoke()
            }

            override fun onMetadataChanged(metadata: MediaMetadata?) {
                onSessionStateChanged?.invoke()
            }
        }
        runCatching { c.registerCallback(cb) }.onSuccess { boundCallback = cb }
    }

    private fun usable(c: MediaController): Boolean {
        val meta = c.metadata ?: return false
        return !meta.getText(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
    }

    private fun preferredPackage(): String? {
        val ctx = app ?: return null
        val source = MediaSources.byId(prefs?.musicSource)
        return MediaSources.installedPackage(ctx, source)
    }

    fun snapshot(): MediaSnapshot? {
        if (app == null) return null
        val selectedId = prefs?.musicSource ?: MediaSources.GENERIC_ID
        val c = controller
        val qq = qqPayload
        val useQq = selectedId == "qq" && qq != null
        if (useQq && qq != null) return qqSnapshot(qq, selectedId)
        if (c == null) return null
        val meta = c.metadata ?: return null
        val title = meta.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString().orEmpty()
        val artist = meta.getText(MediaMetadata.METADATA_KEY_ARTIST)?.toString().orEmpty()
        if (title.isBlank() && artist.isBlank()) return null
        val pkg = c.packageName.orEmpty()
        rememberPackage(pkg)
        val sourceId = MediaSources.resolveSourceId(MediaSources.idForPackage(pkg), selectedId)
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0L } ?: 0L
        val state = c.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val base = state?.position?.coerceAtLeast(0L) ?: 0L
        val speed = state?.playbackSpeed?.takeIf { it.isFinite() && it > 0f } ?: 1f
        val position = if (playing) {
            extrapolatePositionMs(base, state?.lastPositionUpdateTime ?: 0L, SystemClock.elapsedRealtime(), speed, duration)
        } else {
            if (duration > 0L) base.coerceAtMost(duration) else base
        }
        val embedded = embeddedLyric(meta)
        val lyrics = parsedLyrics(embedded) ?: OnlineLyrics.cached(title, artist)
        val onlineAllowed = prefs?.onlineLyricEnabled != false
        if (lyrics == null && onlineAllowed && title.isNotBlank()) {
            OnlineLyrics.request(title, artist) { invalidate() }
        }
        val index = lyrics?.indexAt(position) ?: -1
        return MediaSnapshot(
            title = title,
            artist = artist,
            source = MediaSources.byId(sourceId).label,
            playing = playing,
            positionMs = position,
            durationMs = duration,
            artwork = runCatching { meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) }.getOrNull(),
            pkg = pkg,
            sourceId = sourceId,
            lyrics = lyrics,
            lyricIndex = index,
            lyricWipe = if (lyrics != null && index >= 0) lyrics.wipeFraction(position, index, duration) else 0f,
            lyricPending = lyrics == null && onlineAllowed && OnlineLyrics.isPending(title, artist),
            playbackSpeed = if (playing) speed else 1f,
        )
    }

    private fun qqSnapshot(qq: QqBridge.Payload, selectedId: String): MediaSnapshot {
        val lyrics = parsedLyrics(qq.lyric) ?: OnlineLyrics.cached(qq.title, qq.artist)
        val onlineAllowed = prefs?.onlineLyricEnabled != false
        if (lyrics == null && onlineAllowed && qq.title.isNotBlank()) {
            OnlineLyrics.request(qq.title, qq.artist) { invalidate() }
        }
        val position = if (qq.playing) {
            val at = qqReceivedAt.takeIf { it > 0L } ?: SystemClock.elapsedRealtime()
            extrapolatePositionMs(qq.positionMs, at, SystemClock.elapsedRealtime(), 1f, qq.durationMs)
        } else {
            if (qq.durationMs > 0L) qq.positionMs.coerceAtMost(qq.durationMs) else qq.positionMs
        }
        val index = lyrics?.indexAt(position) ?: -1
        return MediaSnapshot(
            title = qq.title.ifBlank { "QQ音乐" },
            artist = qq.artist,
            source = MediaSources.byId(MediaSources.resolveSourceId(selectedId, selectedId)).label,
            playing = qq.playing,
            positionMs = position,
            durationMs = qq.durationMs,
            artwork = null,
            pkg = QqBridge.PACKAGE,
            sourceId = "qq",
            lyrics = lyrics,
            lyricIndex = index,
            lyricWipe = if (lyrics != null && index >= 0) lyrics.wipeFraction(position, index, qq.durationMs) else 0f,
            lyricPending = lyrics == null && onlineAllowed && OnlineLyrics.isPending(qq.title, qq.artist),
        )
    }

    private fun parsedLyrics(raw: String?): LyricTimeline? {
        if (raw != lastLrc) {
            lastTimeline = LrcParser.parse(raw)
            lastLrc = raw
        }
        return lastTimeline
    }

    private fun embeddedLyric(meta: MediaMetadata): String? {
        val keys = arrayOf("lyric", "lyrics", "lrc", "lyric_text", "current_lyric", "caption", "subtitles", "android.media.metadata.LYRIC")
        for (key in keys) {
            val value = runCatching { meta.getString(key) }.getOrNull()
                ?: runCatching { meta.getText(key)?.toString() }.getOrNull()
            if (!value.isNullOrBlank()) return value
        }
        return null
    }

    fun playPause() = transport(if (isPlaying()) "pause" else "play")

    fun play() = transport("play")

    fun pause() = transport("pause")

    fun controlAction(action: String): Boolean {
        when (action) {
            "play", "pause", "next", "previous" -> transport(action)
            else -> return false
        }
        return true
    }

    fun next() = transport("next")

    fun prev() = transport("previous")

    fun selectSource(context: Context, id: String, launch: Boolean = false) {
        val ctx = context.applicationContext
        prefs?.musicSource = id
        val source = MediaSources.byId(id)
        if (id == "qq") QqBridge.openSendDoor(ctx)
        if (launch) {
            MediaSources.launchIntent(ctx, source)?.let { runCatching { ctx.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
        }
        invalidate()
    }

    fun applyDefaultSource(context: Context) {
        val ctx = context.applicationContext
        val p = prefs ?: Prefs(ctx).also { prefs = it }
        val id = p.defaultMusicSource
        p.musicSource = id
        if (id == "qq") QqBridge.openSendDoor(ctx)
        invalidate()
    }

    /**
     * 开机自动启动并播放默认媒体（v0.22.0 状态机）：
     * 多个触发点（开机广播/桌面前台/通知监听连接）都可调用；先补齐媒体授权（通知使用权），
     * 拉起播放器后每秒检查目标 MediaSession 最多约 10 秒：就绪后下发播放并校验正在播放，
     * 未就绪/未拉起时自动重试，成功/超时写日志。不新增设置项。
     */
    fun launchDefaultIfNeeded(context: Context) {
        val ctx = context.applicationContext
        if (app == null) start(ctx)
        val p = prefs ?: Prefs(ctx).also { prefs = it }
        if (!p.autoLaunchMediaApp) return
        if (autoLaunchRunning || autoLaunchDone) return
        val now = android.os.SystemClock.uptimeMillis()
        if (launchAfter == 0L) {
            launchAfter = now + 2500L
            main.postAtTime({ launchDefaultIfNeeded(ctx) }, launchAfter)
            return
        }
        if (now < launchAfter) return
        if (!notificationAccessGranted(ctx)) {
            val ok = enableNotificationAccess(ctx)
            Logx.i(LogTags.MEDIA, "自动启动音乐补齐通知使用权", "ok" to ok)
        }
        // 优先用设置里选好的默认媒体源；默认源是通用兜底时退回上次真实播放过的播放器
        val source = MediaSources.byId(p.defaultMusicSource)
        var intent = if (source.id != MediaSources.GENERIC_ID) MediaSources.launchIntent(ctx, source) else null
        var resolvedFrom = source.id
        if (intent == null) {
            val altSource = MediaSources.byId(p.musicSource)
            if (altSource.id != MediaSources.GENERIC_ID && altSource.id != source.id) {
                intent = MediaSources.launchIntent(ctx, altSource)
                if (intent != null) resolvedFrom = altSource.id
            }
            if (intent == null && lastPkg.isNotBlank()) {
                intent = runCatching { ctx.packageManager.getLaunchIntentForPackage(lastPkg) }.getOrNull()
                if (intent != null) resolvedFrom = lastPkg
            }
        }
        if (intent == null) {
            Logx.i(LogTags.MEDIA, "启动默认播放器跳过", "reason" to "未配置/未安装", "source" to source.id)
            return
        }
        val targetPkg = intent.component?.packageName
            ?: runCatching { intent.resolveActivity(ctx.packageManager)?.packageName }.getOrNull()
            ?: ""
        if (targetPkg.isNotEmpty() && targetPkg == p.rightPanelPkg && com.e03.launcher.ui.widget.MapEmbed.canSplitRight(ctx)) return
        autoLaunchRunning = true
        autoLaunchDone = false
        autoLaunchToken++
        autoLaunchTicks = 0
        autoLaunchPlaySent = false
        autoLaunchLaunchAttempts = 0
        val token = autoLaunchToken
        val launched = runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        autoLaunchLaunchAttempts++
        Logx.i(
            LogTags.MEDIA,
            "启动默认播放器",
            "from" to resolvedFrom,
            "target" to targetPkg,
            "attempt" to autoLaunchLaunchAttempts,
            "ok" to launched,
            "mode" to "state-machine",
        )
        main.postDelayed({ pollAutoStart(ctx, intent, targetPkg, token) }, if (launched) 800L else 1400L)
    }

    /** 通知监听服务连接：作为自启动的补充触发点（开机时媒体应用/权限可能晚于桌面就绪）。 */
    fun onListenerConnected() {
        invalidate()
        val ctx = app ?: return
        if (!autoLaunchDone && !autoLaunchRunning) launchDefaultIfNeeded(ctx)
    }

    private fun pollAutoStart(ctx: Context, intent: Intent, target: String, token: Int) {
        if (token != autoLaunchToken || !autoLaunchRunning) return
        autoLaunchTicks++
        val tick = autoLaunchTicks
        invalidate()
        main.postDelayed({
            if (token != autoLaunchToken || !autoLaunchRunning) return@postDelayed
            val c = controller
            val pkg = c?.packageName.orEmpty()
            val state = c?.playbackState?.state ?: PlaybackState.STATE_NONE
            val ready = c != null && (target.isBlank() || pkg == target)
            if (ready && state == PlaybackState.STATE_PLAYING) {
                autoLaunchRunning = false
                autoLaunchDone = true
                Logx.i(LogTags.MEDIA, "自动启动音乐成功", "tick" to tick, "pkg" to pkg)
                return@postDelayed
            }
            if (ready) {
                if (!autoLaunchPlaySent || tick == 4 || tick == 7) {
                    autoLaunchPlaySent = true
                    transport("play")
                    Logx.i(LogTags.MEDIA, "自动启动音乐下发播放", "tick" to tick, "pkg" to pkg, "state" to state)
                }
            } else {
                if (tick <= 2) {
                    dispatchGlobal("play")
                    Logx.i(LogTags.MEDIA, "自动启动音乐全局播放键", "tick" to tick, "target" to target)
                }
                if (tick == 2 || tick == 5) {
                    val again = runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
                    autoLaunchLaunchAttempts++
                    Logx.i(
                        LogTags.MEDIA,
                        "自动启动音乐重试拉起",
                        "tick" to tick,
                        "attempt" to autoLaunchLaunchAttempts,
                        "ok" to again,
                    )
                }
            }
            if (tick >= AUTO_LAUNCH_MAX_TICKS) {
                autoLaunchRunning = false
                Logx.w(
                    LogTags.MEDIA,
                    "自动启动音乐超时",
                    "ticks" to tick,
                    "target" to target,
                    "controller" to (if (c == null) "none" else pkg),
                    "state" to state,
                    "playSent" to autoLaunchPlaySent,
                )
                return@postDelayed
            }
            main.postDelayed({ pollAutoStart(ctx, intent, target, token) }, 800L)
        }, 200L)
    }

    /** 开机/服务启动时自动补齐通知使用权（媒体授权），已授权时直接返回 true。 */
    fun ensureNotificationAccess(context: Context): Boolean {
        val ctx = context.applicationContext
        if (notificationAccessGranted(ctx)) return true
        return enableNotificationAccess(ctx)
    }

    /** 拖动进度条跳转（毫秒）：直接下发 MediaSession.transportControls.seekTo。 */
    fun seekTo(positionMs: Long) {
        val c = controller
        Logx.d(LogTags.MEDIA, "媒体控制", "action" to "seek", "包名" to (c?.packageName ?: "无会话"), "位置" to positionMs)
        if (c == null) return
        runCatching { c.transportControls.seekTo(positionMs) }
            .onFailure { Logx.w(LogTags.MEDIA, "seek 下发失败", "reason" to it.message) }
    }

    private fun isPlaying(): Boolean {
        val qq = qqPayload
        if ((prefs?.musicSource == "qq") && qq != null) return qq.playing
        return controller?.playbackState?.state == PlaybackState.STATE_PLAYING
    }

    private fun transport(action: String) {
        val ctx = app ?: return
        val selectedId = prefs?.musicSource ?: MediaSources.GENERIC_ID
        val c = controller
        Logx.d(LogTags.MEDIA, "媒体控制", "action" to action, "包名" to (c?.packageName ?: "无会话（走全局按键）"), "来源" to selectedId)
        val qqActive = selectedId == "qq" && (QqBridge.isInstalled(ctx) || qqPayload != null)
        if (qqActive) {
            if (QqBridge.sendControl(ctx, action, foreground = false)) return
            if (action == "play" && QqBridge.sendControl(ctx, action, foreground = true)) return
        }
        if (c == null) {
            dispatchGlobal(action)
            return
        }
        val pkg = c.packageName.orEmpty()
        val netease = pkg == MediaSources.NETEASE_PACKAGE
        if (netease && action != "play") {
            val key = when (action) {
                "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
                "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                else -> KeyEvent.KEYCODE_MEDIA_PAUSE
            }
            val now = SystemClock.uptimeMillis()
            c.dispatchMediaButtonEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0))
            c.dispatchMediaButtonEvent(KeyEvent(now, now + 1, KeyEvent.ACTION_UP, key, 0))
            return
        }
        when (action) {
            "play" -> c.transportControls.play()
            "pause" -> c.transportControls.pause()
            "next" -> c.transportControls.skipToNext()
            "previous" -> c.transportControls.skipToPrevious()
        }
    }

    private fun dispatchGlobal(action: String) {
        val ctx = app ?: return
        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val key = when (action) {
            "play" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> return
        }
        val now = SystemClock.uptimeMillis()
        am.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, key, 0))
        am.dispatchMediaKeyEvent(KeyEvent(now, now + 1, KeyEvent.ACTION_UP, key, 0))
    }

    fun notificationAccessGranted(context: Context): Boolean {
        val app = context.applicationContext
        val component = ComponentName(app, MediaNotificationListener::class.java)
        val checked = runCatching {
            val nm = app.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            nm?.isNotificationListenerAccessGranted(component)
        }.getOrNull()
        if (checked != null) return checked
        val enabled = runCatching {
            Settings.Secure.getString(app.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        return enabled.contains(component.flattenToString()) || enabled.contains(component.packageName)
    }

    fun openNotificationAccess(context: Context): Boolean {
        val intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    /**
     * 参考公签版自动开启通知使用权（媒体授权）：
     * 1) system 包（android.uid.system）直接调用 NotificationManagerService 隐藏接口放行本桌面监听服务；
     * 2) 回退 `cmd notification allow_listener`；
     * 3) 最后回退写 Settings.Secure（enabled_notification_listeners + notification_enabled）。
     * 返回是否已真正授权；失败由调用方打开系统通知使用权页兜底。
     */
    fun enableNotificationAccess(context: Context): Boolean {
        val app = context.applicationContext
        if (notificationAccessGranted(app)) return true
        val component = ComponentName(app, MediaNotificationListener::class.java)
        val direct = runCatching {
            val binder = Class.forName("android.os.ServiceManager")
                .getMethod("getService", String::class.java)
                .invoke(null, "notification") as? android.os.IBinder ?: return@runCatching false
            val nm = Class.forName("android.app.INotificationManager\$Stub")
                .getMethod("asInterface", android.os.IBinder::class.java)
                .invoke(null, binder)
            val method = nm.javaClass.methods.firstOrNull {
                it.name == "setNotificationListenerAccessGranted" &&
                    it.parameterTypes.isNotEmpty() &&
                    it.parameterTypes[0] == ComponentName::class.java
            } ?: return@runCatching false
            val args = Array<Any?>(method.parameterTypes.size) { index ->
                when {
                    index == 0 -> component
                    method.parameterTypes[index] == Boolean::class.javaPrimitiveType -> true
                    method.parameterTypes[index] == Int::class.javaPrimitiveType -> 0
                    else -> null
                }
            }
            method.invoke(nm, *args)
            true
        }.getOrDefault(false)
        if (direct) {
            Logx.i(LogTags.MEDIA, "已自动开启通知使用权（系统接口）", "component" to component.flattenToString())
            return true
        }
        val cmd = runCatching {
            val p = Runtime.getRuntime().exec(arrayOf("cmd", "notification", "allow_listener", component.flattenToString()))
            p.waitFor() == 0
        }.getOrDefault(false)
        if (cmd && notificationAccessGranted(app)) {
            Logx.i(LogTags.MEDIA, "已自动开启通知使用权（cmd）", "component" to component.flattenToString())
            return true
        }
        val secureOk = runCatching {
            val cr = app.contentResolver
            val flat = component.flattenToString()
            val cur = Settings.Secure.getString(cr, "enabled_notification_listeners")
                .orEmpty().let { if (it == "null") "" else it }
            if (!cur.contains(flat)) {
                Settings.Secure.putString(cr, "enabled_notification_listeners", if (cur.isBlank()) flat else "$cur:$flat")
            }
            Settings.Secure.putInt(cr, "notification_enabled", 1)
            notificationAccessGranted(app)
        }.getOrDefault(false)
        Logx.i(
            LogTags.MEDIA,
            if (secureOk) "已自动开启通知使用权（安全设置）" else "自动开启通知使用权失败，需打开系统设置页",
            "component" to component.flattenToString(),
        )
        return secureOk
    }

    /** 当前绑定的播放器包名（没有会话时为空串）。 */
    fun currentPackage(): String = controller?.packageName.orEmpty()

    /**
     * 拉起播放器：先正在播放 / 上次播放过的播放器包，再按当前源 / 默认源 / **任意已安装**的音乐源退底。
     * 供媒体卡空态的「打开播放器」使用（9 个来源里有哪个装了就用哪个）。
     */
    fun openPlayer(context: Context, openSplit: (String) -> Boolean): Boolean {
        val ctx = context.applicationContext
        val p = prefs ?: Prefs(ctx).also { prefs = it }
        // 先正在播放的会话，再最近一次真实播放过的播放器包，最后当前绑定会话（可能是空闲态）
        val playing = controller?.takeIf { it.playbackState?.state == PlaybackState.STATE_PLAYING }?.packageName.orEmpty()
        val packages = listOf(playing, lastPkg, currentPackage()).filter { it.isNotBlank() }.distinct()
        for (pkg in packages) {
            val intent = runCatching { ctx.packageManager.getLaunchIntentForPackage(pkg) }.getOrNull() ?: continue
            if (openSplit(intent.component?.packageName.orEmpty())) return true
            if (runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
                Logx.d(LogTags.MEDIA, "打开播放器", "pkg" to pkg)
                return true
            }
        }
        val candidates = buildList {
            add(p.musicSource)
            add(p.defaultMusicSource)
            MediaSources.LIST.forEach { add(it.id) }
        }
        for (id in candidates.distinct()) {
            val source = MediaSources.byId(id)
            val intent = MediaSources.launchIntent(ctx, source) ?: continue
            if (openSplit(intent.component?.packageName.orEmpty())) return true
            if (runCatching { ctx.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) {
                return true
            }
        }
        return false
    }

    private fun rememberPackage(pkg: String) {
        if (pkg.isBlank() || pkg == lastPkg) return
        lastPkg = pkg
        prefs?.setStringValue("last_media_pkg", pkg)
    }

    /** 当前能否枚举媒体会话：system 包有 MEDIA_CONTENT_CONTROL，普通包需通知使用权。 */
    fun canEnumerate(context: Context): Boolean {
        val granted = runCatching {
            context.checkSelfPermission("android.permission.MEDIA_CONTENT_CONTROL") ==
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        return granted || notificationAccessGranted(context)
    }
}
