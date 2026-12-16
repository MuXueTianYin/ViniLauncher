package com.e03.launcher.core.media

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** 通知使用权入口：只负责触发重扫，不读取通知内容。 */
class MediaNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() {
        super.onListenerConnected()
        MediaBridge.get().onListenerConnected()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        MediaBridge.get().invalidate()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        super.onNotificationPosted(sbn)
        MediaBridge.get().invalidate()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        super.onNotificationRemoved(sbn)
        MediaBridge.get().invalidate()
    }
}
