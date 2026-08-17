package com.cadria.app.device.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat

class PendingClockNotification(private val context: Context) {
    fun show(intent: Intent, title: String, actionLabel: String): Boolean = runCatching {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Alarmas y temporizadores", NotificationManager.IMPORTANCE_HIGH)
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            (intent.action + title).hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText("Toca para confirmar en la aplicación de reloj")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_lock_idle_alarm, actionLabel, pendingIntent)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        true
    }.getOrDefault(false)

    private companion object {
        const val CHANNEL_ID = "cadria_clock_actions"
        const val NOTIFICATION_ID = 2201
    }
}
