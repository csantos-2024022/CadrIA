package com.cadria.app.messaging.whatsapp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat

class PendingWhatsAppNotification(
    private val context: Context,
    private val launcher: WhatsAppConversationLauncher = WhatsAppConversationLauncher(context),
) {
    companion object {
        private const val CHANNEL_ID = "cadria_whatsapp_messages"
        private const val NOTIFICATION_ID = 2301
    }

    fun show(prepared: PreparedNewWhatsAppMessage, nonce: String): Boolean = runCatching {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Mensajes de WhatsApp", NotificationManager.IMPORTANCE_HIGH),
        )
        val pendingIntent = PendingIntent.getActivity(
            context,
            nonce.hashCode(),
            launcher.buildIntent(prepared),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle("WhatsApp para ${prepared.recipient}")
            .setContentText(prepared.message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(prepared.message))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.ic_menu_send, "Abrir y enviar", pendingIntent)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
        true
    }.getOrDefault(false)
}
