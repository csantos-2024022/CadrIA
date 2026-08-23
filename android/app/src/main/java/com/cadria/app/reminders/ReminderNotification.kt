package com.cadria.app.reminders

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cadria.app.MainActivity

class ReminderNotification(private val context: Context) {
    fun show(reminder: Reminder): Boolean {
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        return runCatching {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Recordatorios", NotificationManager.IMPORTANCE_HIGH))
            val content = PendingIntent.getActivity(context, reminder.id, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val payload = payload(reminder)
            manager.notify(payload.notificationId, NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(payload.title)
                .setContentText(payload.text).setStyle(NotificationCompat.BigTextStyle().bigText(payload.text))
                .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(content).build())
            true
        }.getOrDefault(false)
    }

    data class Payload(val notificationId: Int, val title: String, val text: String)
    companion object {
        const val CHANNEL_ID = "cadria_reminders"; const val NOTIFICATION_BASE = 41_000
        fun payload(reminder: Reminder) = Payload(NOTIFICATION_BASE + reminder.id, "Recordatorio", reminder.text)
    }
}
