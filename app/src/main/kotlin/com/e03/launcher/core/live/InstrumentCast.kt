package com.e03.launcher.core.live

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.log.LogTags
import com.e03.launcher.core.log.Logx
import com.e03.launcher.core.media.MediaNotificationListener
import java.io.File
import java.io.FileOutputStream
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * 仪表盘投屏（DIM，参考 E03Tools DimApi/DimClient/NavCastService/MediaCastService，按需精简）：
 * - 导航投屏：监听高德车机广播（ICON/路名/剩余距离/时间），通过原车 DiServer 旧接口 Turn 或新
 *   AdaptAPI DimInteraction 推送到仪表盘；12 秒无数据自动收回；
 * - 媒体投屏：每 1.5 秒读取 MediaSession，把歌名/歌手/专辑/封面 Uri/播放状态/进度推送到仪表盘；
 * - 双接口反射：优先 `com.ecarx.xui.adaptapi.diminteraction.DimInteraction`，同时绑定旧服务
 *   `com.ecarx.dim_interaction/.server.DiServer`；模拟器无服务时安全降级为不可用，不崩溃。
 */
object InstrumentCast {
    private const val PKG = "com.ecarx.dim_interaction"
    private const val SVC = "com.ecarx.dim_interaction.server.DiServer"
    private const val ACT_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND"
    private const val ACT_RECV = "AUTONAVI_STANDARD_BROADCAST_RECV"
    private const val ACT_INFO = "com.autonavi.amapauto.action.NAVI_INFO"
    private const val ACT_STD = "AUTONAVI_STANDARD_BROADCAST"
    private const val IDLE_MS = 12000L
    /** 与原车 MediaCenter / E03Tools 同源目录，仪表侧按 file Uri 读封面。 */
    private const val COVER_DIR = "/sdcard/Music/mediacenter/images"
    private const val COVER_FILE = "probe_cover.jpg"
    private const val COVER_MAX_PX = 512

    private var app: Context? = null
    private var prefs: Prefs? = null
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private var started = false
    private var wantNav = false
    private var wantMedia = false
    private var registered = false
    private var legacyBound = false
    private var connectChecked = false
    private var dimApi: Any? = null
    private var newNavi: Any? = null
    private var newMedia: Any? = null
    private var adapter: Any? = null
    private var legacyNavi: Any? = null
    private var legacyMedia: Any? = null
    private var failedReason: String? = null
    @Volatile private var statusText: String = "未启用"
    @Volatile private var navText: String = "未启用"
    @Volatile private var mediaText: String = "未启用"

    private var guiding = false
    private var lastNavKey = ""
    private var lastNavAt = 0L
    private var lastMediaKey = ""
    private var lastPushedAt = 0L

    fun status(): String = statusText
    fun navStatus(): String = navText
    fun mediaStatus(): String = mediaText

    fun sync(context: Context) {
        val ctx = context.applicationContext
        val p = Prefs(ctx)
        app = ctx
        prefs = p
        wantNav = p.dimNavCast
        wantMedia = p.dimMediaCast
        if (!wantNav && !wantMedia) {
            stopInternal()
            statusText = "未启用"
            navText = "未启用"
            mediaText = "未启用"
            return
        }
        ensureConnected(ctx)
        if (wantNav && !registered) registerNav(ctx)
        if (!wantNav && registered) {
            unregisterNav()
            endTurn("关闭导航投屏")
            navText = "未启用"
        }
        if (wantNav) navText = if (navReady()) "等待高德广播" else "DIM 不可用"
        if (wantMedia) mediaText = if (mediaReady()) "等待媒体会话" else "DIM 不可用"
        if (!started) {
            started = true
            main.postDelayed(poll, 500L)
        }
        updateStatus()
    }

    fun stop() {
        stopInternal()
        statusText = "未启用"
        navText = "未启用"
        mediaText = "未启用"
    }

    private fun stopInternal() {
        val ctx = app
        if (registered) {
            endTurn("停止投屏")
            unregisterNav()
        }
        started = false
        main.removeCallbacks(poll)
        if (legacyBound && ctx != null) {
            runCatching { ctx.unbindService(connection) }
        }
        legacyBound = false
        adapter = null
        legacyNavi = null
        legacyMedia = null
    }

    private fun navReady(): Boolean = legacyNavi != null || newNavi != null
    private fun mediaReady(): Boolean = newMedia != null || legacyMedia != null

    private fun ensureConnected(ctx: Context) {
        if (navReady() || mediaReady()) return
        if (!connectChecked) {
            connectChecked = true
            tryNewApi(ctx)
        }
        if (!legacyBound) {
            val bound = runCatching {
                val intent = Intent().setClassName(PKG, SVC).putExtra("app_type", "com.ecarx.di_server")
                ctx.bindService(intent, connection, Context.BIND_AUTO_CREATE)
            }.getOrDefault(false)
            legacyBound = bound
            if (!bound) {
                failedReason = "bindService 返回 false（无 DiServer）"
                updateStatus()
            }
        }
    }

    private fun tryNewApi(ctx: Context) {
        runCatching {
            val api = Class.forName("com.ecarx.xui.adaptapi.diminteraction.DimInteraction")
                .getMethod("create", Context::class.java)
                .invoke(null, ctx)
            dimApi = api
            newNavi = api.javaClass.getMethod("getNaviInteraction").invoke(api)
            newMedia = api.javaClass.getMethod("getMediaInteraction").invoke(api)
            Logx.i(LogTags.CLUSTER, "DIM 新接口已连接", "navi" to (newNavi != null), "media" to (newMedia != null))
        }.onFailure { failedReason = "新接口不可用：${it.javaClass.simpleName}" }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            runCatching {
                val stub = Class.forName("com.ecarx.dim_interaction.bussiness.bean.IAdapterDI\$Stub")
                    .getDeclaredMethod("asInterface", IBinder::class.java)
                    .invoke(null, binder)
                adapter = stub
                legacyNavi = call0(stub, "getINavigationDI")
                legacyMedia = call0(stub, "getIMediaDI")
                failedReason = null
                Logx.i(LogTags.CLUSTER, "DIM 旧服务已连接", "navi" to (legacyNavi != null), "media" to (legacyMedia != null))
                updateStatus()
            }.onFailure {
                failedReason = "旧服务连接失败：${it.javaClass.simpleName}"
                updateStatus()
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            adapter = null
            legacyNavi = null
            legacyMedia = null
            failedReason = "DiServer 断开"
            Logx.w(LogTags.CLUSTER, "DIM 旧服务断开")
            updateStatus()
        }
    }

    private fun updateStatus() {
        val readyNav = navReady()
        val readyMedia = mediaReady()
        statusText = when {
            readyNav || readyMedia -> "已连接（导航${if (readyNav) "✓" else "×"} · 媒体${if (readyMedia) "✓" else "×"}）"
            legacyBound -> "连接中（等待 DiServer）"
            else -> "不可用：${failedReason ?: "模拟器/无 DIM 服务"}"
        }
    }

    private val poll = object : Runnable {
        override fun run() {
            if (!started) return
            if (wantNav && guiding && SystemClock.uptimeMillis() - lastNavAt > IDLE_MS) {
                endTurn("超过 12 秒没有引导数据")
            }
            if (wantMedia) mediaTick()
            main.postDelayed(this, 1500L)
        }
    }

    // ------------------------------------------------------------------ 导航投屏

    private val navReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            runCatching { handleNav(intent) }
                .onFailure { Logx.w(LogTags.CLUSTER, "导航投屏处理失败", "err" to it.message) }
        }
    }

    private fun registerNav(ctx: Context) {
        val filter = IntentFilter().apply {
            addAction(ACT_SEND)
            addAction(ACT_RECV)
            addAction(ACT_INFO)
            addAction(ACT_STD)
        }
        runCatching { ctx.registerReceiver(navReceiver, filter); registered = true }
            .onFailure { Logx.w(LogTags.CLUSTER, "注册导航投屏广播失败", "err" to it.message) }
    }

    private fun unregisterNav() {
        if (!registered) return
        runCatching { app?.unregisterReceiver(navReceiver) }
        registered = false
    }

    private fun handleNav(intent: Intent) {
        val extras = intent.extras ?: return
        if (intOf(extras, "KEY_TYPE", -1) != 10001) return
        val icon = intOf(extras, "ICON", -1)
        if (icon <= 0) {
            endTurn("收到无引导图标（ICON=$icon）")
            return
        }
        val road = str(extras, "NEXT_ROAD_NAME").ifEmpty { str(extras, "CUR_ROAD_NAME") }
        val segDis = str(extras, "SEG_REMAIN_DIS")
        val segTime = str(extras, "SEG_REMAIN_TIME")
        val routeDis = str(extras, "ROUTE_REMAIN_DIS")
        val routeTime = str(extras, "ROUTE_REMAIN_TIME")
        val key = "$icon|$segDis|$road"
        val now = SystemClock.uptimeMillis()
        if (key == lastNavKey && now - lastNavAt < 2000L) return
        lastNavKey = key
        lastNavAt = now
        if (!guiding) beginTurn(road)
        pushTurn(icon, road, segDis, segTime, routeDis, routeTime)
        if (wantNav) navText = "投屏中：${arrowLabel(icon)} ${road.ifEmpty { "—" }}"
    }

    private fun beginTurn(road: String) {
        guiding = true
        lastNavAt = SystemClock.uptimeMillis()
        callNoArg(newNavi, "notifyTurnByTurnStarted")
        Logx.i(LogTags.CLUSTER, "导航投屏开始", "road" to road)
        if (wantNav) navText = "投屏中"
    }

    private fun endTurn(reason: String) {
        if (!guiding) return
        guiding = false
        if (legacyNavi != null) {
            runCatching {
                val turn = Class.forName("com.ecarx.dim_interaction.bussiness.bean.Turn").getDeclaredConstructor().newInstance()
                invokeObj(turn, "setTurnState", 0)
                invokeObj(turn, "setArrow2", 0)
                invokeObj(turn, "setStreetName3", "")
                invokeObj(turn, "setDistance5", "")
                invokeObj(turn, "setTimeEstimated7", "")
                invokeObj(turn, "setDistanceToNextGuidance9", "")
                invokeObj(turn, "setNameOfSource8", "")
                invokeObj(legacyNavi, "turnByTurn", turn)
            }
        }
        callNoArg(newNavi, "notifyTurnByTurnStopped")
        Logx.i(LogTags.CLUSTER, "导航投屏结束", "reason" to reason)
        lastNavKey = ""
        if (wantNav) navText = if (navReady()) "等待高德广播" else "DIM 不可用"
    }

    private fun pushTurn(icon: Int, road: String, segDis: String, segTime: String, routeDis: String, routeTime: String) {
        if (legacyNavi != null) {
            val ok = runCatching {
                val turn = Class.forName("com.ecarx.dim_interaction.bussiness.bean.Turn").getDeclaredConstructor().newInstance()
                invokeObj(turn, "setTurnState", 1)
                invokeObj(turn, "setArrow2", mapWhiteArrow(icon))
                invokeObj(turn, "setNavigationIcon1", 0.toShort())
                invokeObj(turn, "setDistanceIcon4", 0.toShort())
                invokeObj(turn, "setTimeIcon6", 0.toShort())
                invokeObj(turn, "setStreetName3", road)
                invokeObj(turn, "setDistance5", routeDis)
                invokeObj(turn, "setTimeEstimated7", routeTime)
                invokeObj(turn, "setNameOfSource8", "高德")
                invokeObj(turn, "setDistanceToNextGuidance9", segDis)
                invokeObj(legacyNavi, "turnByTurn", turn)
                true
            }.getOrDefault(false)
            if (ok) {
                logPushed("导航", "${arrowLabel(icon)} $road 本段$segDis 剩$routeTime/$routeDis")
                return
            }
        }
        if (newNavi != null) {
            val ok = runCatching {
                val cls = Class.forName("com.ecarx.xui.adaptapi.diminteraction.INaviInteraction\$INavigationInfo")
                val map = HashMap<String, Any>()
                map["getNextGuidancePointName"] = road
                map["getDistanceToNextGuidancePoint"] = segDis.toLongOrNull() ?: 0L
                map["getDistanceToDestination"] = routeDis.toLongOrNull() ?: 0L
                map["getETA"] = routeTime.toLongOrNull() ?: 0L
                map["getNavigationTurnId"] = mapAmapIcon(icon)
                map["getNavigationTurnSVG"] = ""
                map["getNavigationStatus"] = 1
                map["getMuteState"] = 0
                map["getDayNightMode"] = 0
                map["getDrivingDirection"] = 0
                invokeObj(newNavi, "updateNavigationInfo", proxy(cls, map))
                true
            }.getOrDefault(false)
            if (ok) {
                logPushed("导航", "${arrowLabel(icon)} $road 本段$segDis")
            }
        }
    }

    private fun logPushed(kind: String, detail: String) {
        if (lastPushedAt == 0L || SystemClock.uptimeMillis() - lastPushedAt >= 5000L) {
            lastPushedAt = SystemClock.uptimeMillis()
            Logx.i(LogTags.CLUSTER, "DIM 投屏（$kind）", "detail" to detail.take(80))
        }
    }

    // ------------------------------------------------------------------ 媒体投屏

    private fun mediaTick() {
        val ctx = app ?: return
        if (!mediaReady()) return
        val msm = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager ?: return
        val sessions = runCatching { msm.getActiveSessions(null) }.getOrElse {
            runCatching {
                msm.getActiveSessions(ComponentName(ctx, MediaNotificationListener::class.java))
            }.getOrDefault(emptyList())
        }
        if (sessions.isEmpty()) return
        val controller = pickSession(sessions) ?: return
        val meta = controller.metadata ?: return
        val title = meta.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString().orEmpty()
        val artist = meta.getText(MediaMetadata.METADATA_KEY_ARTIST)?.toString().orEmpty()
        val album = meta.getText(MediaMetadata.METADATA_KEY_ALBUM)?.toString().orEmpty()
        if (title.isBlank() && artist.isBlank()) return
        val duration = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).coerceAtLeast(0L)
        val state = controller.playbackState
        val playing = state?.state == PlaybackState.STATE_PLAYING
        val position = state?.position?.coerceAtLeast(0L) ?: 0L
        val artwork = resolveArtworkUri(meta)
        val artKey = artwork?.toString().orEmpty()
        val key = "${controller.packageName}|$title|$artist|$album|$playing|$artKey"
        if (key != lastMediaKey) {
            lastMediaKey = key
            val ok = pushMedia(
                controller.packageName.orEmpty(),
                title,
                artist,
                album,
                artwork,
                playing,
                duration,
                position,
            )
            if (ok) {
                mediaText = "投屏中：${title.ifBlank { "—" }} - ${artist.ifBlank { "—" }}" +
                    if (artwork != null) " · 封面" else ""
                Logx.i(
                    LogTags.CLUSTER,
                    "DIM 媒体投屏",
                    "title" to title,
                    "artist" to artist,
                    "playing" to playing,
                    "cover" to (artwork != null),
                )
            } else {
                mediaText = "投屏失败"
            }
        }
        callProgress(position)
    }

    private fun pickSession(sessions: List<MediaController>): MediaController? {
        return sessions.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PLAYING && !it.metadata?.getText(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank()
        } ?: sessions.firstOrNull { !it.metadata?.getText(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() } ?: sessions.firstOrNull()
    }

    /**
     * 优先复用会话自带 Uri；否则把位图落盘到原车 MediaCenter 封面目录，返回 file Uri
     *（`IPlaybackInfo.getArtwork` / `Media.setAlbumCover2` 均要 Uri）。
     */
    private fun resolveArtworkUri(meta: MediaMetadata): Uri? {
        for (key in arrayOf(MediaMetadata.METADATA_KEY_ALBUM_ART_URI, MediaMetadata.METADATA_KEY_ART_URI)) {
            val raw = meta.getString(key)?.takeIf { it.isNotBlank() } ?: continue
            val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: continue
            when (uri.scheme) {
                "content", "file", "android.resource" -> return uri
            }
        }
        val bitmap = runCatching { meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) }.getOrNull()
            ?: runCatching { meta.getBitmap(MediaMetadata.METADATA_KEY_ART) }.getOrNull()
            ?: return null
        return persistCover(bitmap)
    }

    private fun persistCover(src: Bitmap): Uri? = runCatching {
        val scaled = scaleCover(src)
        val dir = File(COVER_DIR)
        if (!dir.exists()) dir.mkdirs()
        val out = File(dir, COVER_FILE)
        FileOutputStream(out).use { fos ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 85, fos)
            fos.flush()
        }
        if (scaled !== src) scaled.recycle()
        out.setReadable(true, false)
        Uri.fromFile(out)
    }.getOrNull()

    private fun scaleCover(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        if (w <= 0 || h <= 0) return src
        val max = maxOf(w, h)
        if (max <= COVER_MAX_PX) return src
        val scale = COVER_MAX_PX.toFloat() / max
        return Bitmap.createScaledBitmap(src, (w * scale).toInt().coerceAtLeast(1), (h * scale).toInt().coerceAtLeast(1), true)
    }

    private fun pushMedia(
        pkg: String,
        title: String,
        artist: String,
        album: String,
        artwork: Uri?,
        playing: Boolean,
        duration: Long,
        position: Long,
    ): Boolean {
        if (newMedia != null) {
            val ok = runCatching {
                val cls = Class.forName("com.ecarx.xui.adaptapi.diminteraction.IMediaInteraction\$IPlaybackInfo")
                val map = HashMap<String, Any?>()
                map["getTitle"] = title
                map["getArtist"] = artist
                map["getAlbum"] = album
                map["getArtwork"] = artwork
                map["getDuration"] = duration
                map["getPlaybackStatus"] = if (playing) 1 else 0
                map["getSourceType"] = sourceType(pkg)
                map["getUUID"] = "e03launcher"
                invokeObj(newMedia, "updatePlaybackInfo", proxy(cls, map))
                true
            }.getOrDefault(false)
            if (ok) return true
        }
        val media = legacyMedia ?: return false
        return runCatching {
            val bean = Class.forName("com.ecarx.dim_interaction.bussiness.bean.Media").getDeclaredConstructor().newInstance()
            invokeObj(bean, "setSongTitle10", title)
            invokeObj(bean, "setArtistName11", artist)
            invokeObj(bean, "setAlbumName9", album)
            if (artwork != null) invokeObj(bean, "setAlbumCover2", artwork)
            invokeObj(bean, "setCurrentSource8", sourceName(pkg))
            invokeObj(bean, "setBasePlayState", if (playing) 1 else 0)
            invokeObj(bean, "setBaseMediaType", 1)
            invokeObj(bean, "setBaseCurrentTime", position)
            invokeObj(media, "updateMediaInfo", bean)
            true
        }.getOrDefault(false)
    }

    private fun callProgress(position: Long) {
        if (newMedia != null) runCatching { invokeObj(newMedia, "updateCurrentProgress", position) }
        if (legacyMedia != null) runCatching { invokeObj(legacyMedia, "updateCurrentProgress", position) }
    }

    private fun sourceName(pkg: String?): String = when {
        pkg.isNullOrBlank() -> "媒体"
        pkg.contains("radio") -> "收音机"
        pkg.contains("video") -> "视频"
        pkg.contains("music") || pkg.contains("kugou") || pkg.contains("qqmusic") -> "音乐"
        else -> "媒体"
    }

    private fun sourceType(pkg: String?): Int = when {
        pkg.isNullOrBlank() -> 1
        pkg.contains("radio") -> 2
        pkg.contains("video") -> 3
        else -> 1
    }

    // ------------------------------------------------------------------ 反射工具

    private fun call0(target: Any?, name: String): Any? =
        if (target == null) null else runCatching { target.javaClass.getMethod(name).invoke(target) }.getOrNull()

    private fun callNoArg(target: Any?, name: String) {
        if (target == null) return
        runCatching { target.javaClass.getMethod(name).invoke(target) }
    }

    private fun invokeObj(target: Any?, name: String, vararg args: Any?): Any? {
        if (target == null) return null
        for (method: Method in target.javaClass.methods) {
            if (method.name != name || method.parameterTypes.size != args.size) continue
            if (!matches(method.parameterTypes, args)) continue
            val coerced = Array<Any?>(args.size) { i ->
                val t = method.parameterTypes[i]
                val v = args[i]
                when {
                    t == Short::class.javaPrimitiveType && v is Int -> v.toShort()
                    t == Byte::class.javaPrimitiveType && v is Int -> v.toByte()
                    t == Long::class.javaPrimitiveType && v is Int -> v.toLong()
                    t == Float::class.javaPrimitiveType && v is Double -> v.toFloat()
                    else -> v
                }
            }
            return runCatching { method.invoke(target, *coerced) }.getOrNull()
        }
        return null
    }

    private fun matches(types: Array<Class<*>>, args: Array<out Any?>): Boolean {
        for (i in types.indices) {
            val cls = types[i]
            val obj = args[i] ?: if (cls.isPrimitive) return false else continue
            if (cls.isPrimitive) {
                val ok = when (cls) {
                    Integer.TYPE -> obj is Int
                    java.lang.Long.TYPE -> obj is Long || obj is Int
                    java.lang.Short.TYPE -> obj is Short || obj is Int
                    java.lang.Byte.TYPE -> obj is Byte || obj is Int
                    java.lang.Float.TYPE -> obj is Float || obj is Double
                    java.lang.Double.TYPE -> obj is Double || obj is Float
                    java.lang.Boolean.TYPE -> obj is Boolean
                    else -> false
                }
                if (!ok) return false
            } else if (!cls.isInstance(obj) && !(obj is String && CharSequence::class.java.isAssignableFrom(cls))) {
                return false
            }
        }
        return true
    }

    private fun proxy(cls: Class<*>, map: Map<String, Any?>): Any =
        Proxy.newProxyInstance(cls.classLoader, arrayOf(cls)) { _, method, args ->
            val name = method.name
            if (map.containsKey(name)) return@newProxyInstance map[name]
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                Integer.TYPE -> 0
                java.lang.Long.TYPE -> 0L
                java.lang.Short.TYPE -> 0.toShort()
                java.lang.Byte.TYPE -> 0.toByte()
                java.lang.Float.TYPE -> 0f
                java.lang.Double.TYPE -> 0.0
                else -> when (name) {
                    "hashCode" -> System.identityHashCode(method)
                    "equals" -> args?.firstOrNull() === map
                    "toString" -> "E03DimProxy"
                    else -> null
                }
            }
        }

    private fun intOf(bundle: android.os.Bundle, key: String, def: Int): Int {
        val value = bundle.get(key)
        return when (value) {
            is Int -> value
            is Number -> value.toInt()
            null -> def
            else -> value.toString().toIntOrNull() ?: def
        }
    }

    private fun str(bundle: android.os.Bundle, key: String): String =
        bundle.get(key)?.toString()?.trim().orEmpty()

    // ------------------------------------------------------------------ 纯映射（E03Tools 同源，可单测）

    internal fun mapAmapIcon(i: Int): Int = when (i) {
        1 -> 1
        2 -> 7
        3 -> 6
        4 -> 5
        5 -> 4
        6 -> 2
        7 -> 3
        8 -> 2
        9 -> 3
        10 -> 15
        11 -> 29
        12 -> 17
        else -> 1
    }

    internal fun mapWhiteArrow(i: Int): Int = when (i) {
        1 -> 109
        2 -> 108
        3 -> 119
        4 -> 105
        5 -> 104
        6 -> 103
        7 -> 102
        8 -> 108
        9 -> 119
        10 -> 111
        11 -> 121
        12 -> 115
        else -> 109
    }

    private fun arrowLabel(i: Int): String = when (i) {
        1 -> "直行"
        2, 8 -> "左前方"
        3, 9 -> "右前方"
        4 -> "左转"
        5 -> "右转"
        6 -> "掉头"
        7 -> "环岛"
        10 -> "进入环岛"
        11 -> "环岛出口"
        12 -> "到达终点"
        else -> "引导"
    }
}
