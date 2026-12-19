package com.e03.launcher.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import com.e03.launcher.MainActivity
import com.e03.launcher.R
import com.e03.launcher.core.AdbAutoStart
import com.e03.launcher.core.HotspotController
import com.e03.launcher.core.Prefs
import com.e03.launcher.core.key.CarSignalWatcher
import com.e03.launcher.core.key.RecentsSuppressor
import com.e03.launcher.core.key.OemKeyReceiver
import com.e03.launcher.core.key.WheelLogTap
import com.e03.launcher.core.key.WheelTracks
import com.e03.launcher.core.live.Camera360Link
import com.e03.launcher.core.live.InstrumentCast
import com.e03.launcher.core.live.VehicleAuto
import com.e03.launcher.core.live.VehicleBridge
import com.e03.launcher.core.media.MediaBridge

/** 桌面后台服务：前台保活，同时承载方控、360 联动与原车媒体桥（Activity 不在时也保持）。 */
class LauncherBackendService : Service() {
    private val mediaKeys = OemKeyReceiver(mediaOnly = true)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        startForeground(NOTIFICATION_ID, buildNotification())
        val prefs = Prefs(this)
        MediaBridge.get().start(this)
        registerReceiver(mediaKeys, OemKeyReceiver.mediaFilter())
        WheelTracks.sync(this, prefs.mediaKeyTakeover)
        WheelLogTap.sync(this, prefs.mediaKeyTakeover && prefs.mediaKeySource == Prefs.MEDIA_KEY_SOURCE_LOG_TAP)
        CarSignalWatcher.sync(this, prefs.mediaKeyTakeover && prefs.mediaKeySource == Prefs.MEDIA_KEY_SOURCE_CAR_SIGNAL)
        // 开机自动补齐媒体授权（通知使用权）：车机可能开机重置权限，导致媒体会话读不到。
        runCatching { MediaBridge.get().ensureNotificationAccess(this) }
        if (!VehicleBridge.isReal) VehicleBridge.start(this)
        VehicleAuto.start(this, prefs)
        Camera360Link.start(this, prefs)
        runCatching { InstrumentCast.sync(this) }
        RecentsSuppressor.release(this, prefs)
        AdbAutoStart.apply(applicationContext, AdbAutoStart.TRIGGER_BOOT)
        HotspotController.applyAutoStart(applicationContext, "后台服务启动")
        if (prefs.startSwitchEnabled) VehicleBridge.applyDriveMode(prefs.startSwitchMode)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        runCatching { startForegroundService(Intent(this, LauncherBackendService::class.java)) }
    }

    override fun onDestroy() {
        WheelTracks.sync(this, false)
        WheelLogTap.sync(this, false)
        CarSignalWatcher.sync(this, false)
        unregisterReceiver(mediaKeys)
        Camera360Link.stop()
        VehicleAuto.stop()
        InstrumentCast.stop()
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "桌面后台", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }
        val intent = MainActivity.homeIntent(this)
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        val pending = PendingIntent.getActivity(this, 0, intent, flags or PendingIntent.FLAG_UPDATE_CURRENT)
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
        }
        return builder
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle("E03 桌面后台")
            .setContentText("桌面服务运行中")
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "e03_launcher"
        private const val NOTIFICATION_ID = 2026
    }
}
