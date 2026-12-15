package com.e03.launcher.core.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.provider.Settings

data class MediaSnapshot(
    val title: String,
    val artist: String,
    val source: String,
    val playing: Boolean,
    val positionMs: Long,
    val durationMs: Long,
    val artwork: Bitmap?,
    val pkg: String,
)

/** 标准 MediaSession 桥接：有通知使用权或 MEDIA_CONTENT_CONTROL 时读取真实会话并下发控制。 */
object MediaBridge {
    private var app: Context? = null
    private var manager: MediaSessionManager? = null
    private var listener: ComponentName? = null
    private var controller: MediaController? = null
    private val main = Handler(Looper.getMainLooper())

    fun get(): MediaBridge = this

    fun start(context: Context) {
        app = context.applicationContext
        listener = ComponentName(app!!, MediaNotificationListener::class.java)
        manager = app!!.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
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
            controller = sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
                ?: sessions.firstOrNull { !it.metadata?.getText(MediaMetadata.METADATA_KEY_TITLE).isNullOrBlank() }
                ?: sessions.firstOrNull()
        }
    }

    fun snapshot(): MediaSnapshot? {
        val c = controller ?: return null
        val meta = c.metadata ?: return null
        val title = meta.getText(MediaMetadata.METADATA_KEY_TITLE)?.toString().orEmpty()
        val artist = meta.getText(MediaMetadata.METADATA_KEY_ARTIST)?.toString().orEmpty()
        if (title.isBlank() && artist.isBlank()) return null
        val state = c.playbackState
        val pkg = c.packageName.orEmpty()
        val label = app?.packageManager?.let { pm ->
            runCatching { pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
        } ?: pkg
        return MediaSnapshot(
            title = title,
            artist = artist,
            source = label.ifEmpty { pkg },
            playing = state?.state == PlaybackState.STATE_PLAYING,
            positionMs = state?.position?.takeIf { it >= 0L } ?: 0L,
            durationMs = meta.getLong(MediaMetadata.METADATA_KEY_DURATION).takeIf { it > 0L } ?: 0L,
            artwork = runCatching { meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) }.getOrNull(),
            pkg = pkg,
        )
    }

    fun playPause() {
        val c = controller ?: return
        if (snapshot()?.playing == true) c.transportControls.pause() else c.transportControls.play()
    }

    fun next() {
        controller?.transportControls?.skipToNext()
    }

    fun prev() {
        controller?.transportControls?.skipToPrevious()
    }

    fun notificationAccessGranted(context: Context): Boolean {
        val component = ComponentName(context.applicationContext, MediaNotificationListener::class.java)
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        }.getOrNull().orEmpty()
        return enabled.contains(component.flattenToString()) || enabled.contains(component.packageName)
    }

    fun openNotificationAccess(context: Context) {
        val intent = Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

}
