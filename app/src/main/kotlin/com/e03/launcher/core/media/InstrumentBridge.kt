package com.e03.launcher.core.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import java.util.concurrent.Executors

/** 原车 MediaCenter 方控/仪表桥（精简版）：无 SDK/权限/服务时安全降级为不可用。 */
object InstrumentBridge {
    private const val SDK_PACKAGE = "com.ecarx.sdk.mediacenter"
    private const val PLUGIN_PACKAGE = "com.ecarx.systemui.plugin"
    private const val PERMISSION = "ecarx.oem.permission.OPENAPI_MEDIACENTER_PERMISSION"
    private const val SERVICE_ACTION = "ecarx.xsf.MEDIA_CENTER_SERVICE"
    private const val SERVICE_PACKAGE = "ecarx.xsf.mediacenter"
    private const val SERVICE_CLASS = "ecarx.xsf.mediacenter.MediaCenterService"
    private const val SERVICE_INTERFACE = "ecarx.xsf.mediacenter.IMediaCenterSvc"
    private const val ONLINE = 6

    data class Sample(
        val title: String = "",
        val artist: String = "",
        val album: String = "",
        val duration: Long = 0L,
        val position: Long = 0L,
        val playing: Boolean = false,
        val available: Boolean = false,
    )

    @Volatile var status: String = "未启用"
        private set

    private var context: Context? = null
    private var commands: ((String) -> Boolean)? = null
    private var api: Any? = null
    private var token: Any? = null
    private var wireClient: Any? = null
    private var wirePlayback: Any? = null
    private var sample = Sample()
    @Volatile private var running = false
    @Volatile private var registered = false
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val worker by lazy { Executors.newSingleThreadExecutor { Thread(it, "e03-bridge").apply { isDaemon = true } } }

    fun setEnabled(ctx: Context, enabled: Boolean, commands: (String) -> Boolean) {
        if (enabled) start(ctx, commands) else stop()
    }

    fun start(ctx: Context, commands: (String) -> Boolean) {
        if (running) return
        context = ctx.applicationContext
        this.commands = commands
        running = true
        status = "正在连接原车媒体中心"
        worker.execute { initialize() }
    }

    fun stop() {
        running = false
        registered = false
        token = null
        api = null
        wireClient = null
        wirePlayback = null
        context?.let { runCatching { it.unbindService(connection) } }
        status = "未启用"
    }

    fun update(title: String, artist: String, album: String, duration: Long, position: Long, playing: Boolean, available: Boolean) {
        sample = Sample(title, artist, album, duration, position, playing, available)
        if (registered) worker.execute { publish() }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            worker.execute {
                if (!running) return@execute
                try {
                    val loader = sdkLoader ?: context?.classLoader
                    api = Class.forName("$SERVICE_INTERFACE\$Stub", true, loader)
                        .getMethod("asInterface", IBinder::class.java)
                        .invoke(null, binder)
                    register()
                } catch (t: Throwable) {
                    status = "原车媒体连接失败：${t.javaClass.simpleName}"
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            registered = false
            token = null
            status = "原车媒体服务已断开"
        }
    }
    private var sdkLoader: ClassLoader? = null

    private fun initialize() {
        val ctx = context ?: return
        val granted = runCatching {
            ctx.checkSelfPermission(PERMISSION) == PackageManager.PERMISSION_GRANTED
        }.getOrDefault(false)
        if (!granted) {
            status = "不可用：原车媒体中心权限未授予"
            return
        }
        try {
            var loader: ClassLoader = ctx.classLoader
            try {
                Class.forName("$SDK_PACKAGE.IMusicClient", true, loader)
            } catch (_: ClassNotFoundException) {
                loader = ctx.createPackageContext(
                    PLUGIN_PACKAGE,
                    Context.CONTEXT_INCLUDE_CODE or Context.CONTEXT_IGNORE_SECURITY,
                ).classLoader
            }
            sdkLoader = loader
            val clientType = Class.forName("$SDK_PACKAGE.IMusicClient", true, loader)
            val playbackType = Class.forName("$SDK_PACKAGE.IMusicPlaybackInfo", true, loader)
            val mediaInfoType = Class.forName("$SDK_PACKAGE.IMediaInfo", true, loader)
            val playback = Proxy.newProxyInstance(loader, arrayOf(playbackType)) { _, method, _ -> playbackValue(method) }
            val mediaInfo = Proxy.newProxyInstance(loader, arrayOf(mediaInfoType)) { _, method, _ -> playbackValue(method) }
            val client = Proxy.newProxyInstance(loader, arrayOf(clientType)) { _, method, args ->
                clientValue(method, args, playback, mediaInfo)
            }
            wireClient = runCatching {
                val ctor = Class.forName("$SDK_PACKAGE.MusicClientWrapper", true, loader).getDeclaredConstructor(clientType)
                ctor.isAccessible = true
                ctor.newInstance(client)
            }.getOrNull()
            wirePlayback = runCatching {
                Class.forName("$SDK_PACKAGE.PlaybackInfoWrapper", true, loader)
                    .getConstructor(playbackType)
                    .newInstance(playback)
            }.getOrNull()
            if (wireClient == null || wirePlayback == null) {
                status = "不可用：原车媒体 SDK 包装类缺失"
                return
            }
            val bound = ctx.bindService(
                Intent(SERVICE_ACTION).setComponent(ComponentName(SERVICE_PACKAGE, SERVICE_CLASS)),
                connection,
                Context.BIND_AUTO_CREATE,
            )
            if (!bound) status = "不可用：原车媒体中心未接受绑定"
        } catch (t: Throwable) {
            status = "不可用：${t.javaClass.simpleName}"
        }
    }

    private fun register() {
        val client = wireClient ?: return
        token = invokeApi("registerMusic", client)
        registered = token != null
        if (registered) {
            invokeApi("updateMediaSourceTypeList", token, intArrayOf(ONLINE))
            if (sample.available && sample.playing) claim()
            publish()
            status = "已连接原车媒体中心"
        } else {
            status = "原车媒体注册未返回令牌"
        }
    }

    private fun claim() {
        val t = token ?: return
        if (runCatching { invokeApi("requestPlay", t) as? Boolean == true }.getOrDefault(false)) {
            runCatching { invokeApi("updateCurrentSourceType", t, ONLINE) }
        }
    }

    private fun publish() {
        val t = token ?: return
        val p = wirePlayback ?: return
        runCatching { invokeApi("updateMusicPlaybackState", t, p) }
        runCatching { invokeApi("updateCurrentProgress", t, sample.position) }
    }

    private fun clientValue(method: java.lang.reflect.Method, args: Array<Any?>?, playback: Any, mediaInfo: Any): Any? {
        objectMethod(method)?.let { return it }
        return when (method.name) {
            "getCurrentProgress" -> sample.position.toInt()
            "getCurrentSourceType" -> if (sample.available || registered) ONLINE else -1
            "getMediaSourceTypeList" -> intArrayOf(ONLINE)
            "getMusicPlaybackInfo" -> playback
            "getPlaylist" -> if (sample.available) listOf(mediaInfo) else emptyList<Any>()
            "onNext" -> dispatch("next")
            "onPrevious" -> dispatch("previous")
            "onPlay" -> dispatch("play")
            "onPause" -> dispatch("pause")
            "onExit" -> dispatch("pause")
            "onReplay" -> dispatch("play")
            "onForward" -> dispatch("next")
            "onRewind" -> dispatch("previous")
            "onSourceSelected" -> (args?.firstOrNull() as? Number)?.toInt() == ONLINE && dispatch("play")
            else -> defaultValue(method.returnType)
        }
    }

    private fun playbackValue(method: java.lang.reflect.Method): Any? {
        objectMethod(method)?.let { return it }
        val s = sample
        return when (method.name) {
            "getTitle" -> s.title
            "getArtist" -> s.artist
            "getAlbum" -> s.album
            "getDuration" -> s.duration
            "getPlayingItemPositionInQueue" -> 0
            "getSourceType" -> ONLINE
            "getPlaybackStatus" -> if (s.playing) 1 else 0
            "getLoopMode" -> 0
            "isSupportCollect", "isCollected", "isSupportLoopModeSwitch" -> false
            "isSupportVrCtrlPlayStatus" -> true
            "getCurrentLyricSentence", "getLyricContent", "getRadioFrequency", "getRadioStationName" -> ""
            else -> defaultValue(method.returnType)
        }
    }

    private fun dispatch(action: String): Boolean {
        val cb = commands ?: return false
        main.post { cb(action) }
        return true
    }

    private fun invokeApi(name: String, vararg args: Any?): Any? {
        val target = api ?: return null
        val method = target.javaClass.methods.firstOrNull { it.name == name && it.parameterTypes.size == args.size } ?: return null
        return runCatching { method.invoke(target, *args) }.getOrNull()
    }

    private fun objectMethod(method: java.lang.reflect.Method): Any? = when (method.name) {
        "toString" -> "E03InstrumentProxy"
        "hashCode" -> System.identityHashCode(this)
        "equals" -> false
        else -> null
    }

    private fun defaultValue(type: Class<*>): Any? = when (type) {
        java.lang.Boolean.TYPE -> false
        java.lang.Integer.TYPE -> 0
        java.lang.Long.TYPE -> 0L
        java.lang.Float.TYPE -> 0f
        java.lang.Double.TYPE -> 0.0
        else -> null
    }
}
