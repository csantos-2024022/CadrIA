package com.cadria.app.notifications

object NotificationAccessStatus {
    @Volatile private var connected = false

    fun isConnected(): Boolean = connected
    fun onConnected() { connected = true }
    fun onDisconnected() { connected = false }
}
