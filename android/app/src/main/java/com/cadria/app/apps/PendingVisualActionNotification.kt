package com.cadria.app.apps

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.cadria.app.R

class PendingVisualActionNotification(private val context: Context) {
    fun show(intent: Intent, title: String, actionLabel: String): Boolean = runCatching {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Acciones visuales", NotificationManager.IMPORTANCE_HIGH))
        val pending = PendingIntent.getActivity(context, title.hashCode(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher).setContentTitle("CadrIA").setContentText(title)
            .setContentIntent(pending).addAction(0, actionLabel, pending).setAutoCancel(true)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build()
        manager.notify(NOTIFICATION_ID, notification)
        true
    }.getOrDefault(false)

    private companion object { const val CHANNEL = "cadria_visual_actions"; const val NOTIFICATION_ID = 7321 }
}
