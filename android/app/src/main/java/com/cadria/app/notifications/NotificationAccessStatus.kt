package com.cadria.app.notifications

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService

object NotificationAccessStatus {
    @Volatile private var connected = false

    fun isConnected(): Boolean = connected
    fun onConnected() { connected = true }
    fun onDisconnected() { connected = false }

    fun isGranted(context: Context): Boolean {
        val component = ComponentName(context, CadrIANotificationListener::class.java)
        return Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            .orEmpty().split(':').any { ComponentName.unflattenFromString(it) == component }
    }

    fun requestReconnectIfNeeded(context: Context) {
        if (!connected && isGranted(context)) {
            NotificationListenerService.requestRebind(ComponentName(context, CadrIANotificationListener::class.java))
        }
    }
}
