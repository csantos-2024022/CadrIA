package com.cadria.app.media.youtubemusic

import android.app.ActivityOptions
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat

class PendingYouTubeMusicNotification(private val context: Context) {
    fun show(query: String, intent: Intent): Boolean = runCatching {
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "CadrIA - YouTube Music", NotificationManager.IMPORTANCE_HIGH),
            )
        }
        val options = if (Build.VERSION.SDK_INT >= 34) {
            ActivityOptions.makeBasic().apply {
                pendingIntentCreatorBackgroundActivityStartMode = if (Build.VERSION.SDK_INT >= 36) {
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS
                } else {
                    @Suppress("DEPRECATION")
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
                }
            }.toBundle()
        } else null
        val pendingIntent = PendingIntent.getActivity(
            context,
            query.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            options,
        )
        manager.notify(
            NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setContentTitle("Reproducir en YouTube Music")
                .setContentText(query)
                .setStyle(NotificationCompat.BigTextStyle().bigText(query))
                .setContentIntent(pendingIntent)
                .addAction(android.R.drawable.ic_media_play, "Abrir YouTube Music", pendingIntent)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build(),
        )
        true
    }.getOrDefault(false)

    private companion object {
        const val CHANNEL_ID = "cadria_youtube_music"
        const val NOTIFICATION_ID = 4301
    }
}
