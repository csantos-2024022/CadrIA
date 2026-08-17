package com.cadria.app.calls

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import com.cadria.app.MainActivity
import com.cadria.app.network.DeviceAction

class PendingCallNotification(private val context: Context) {
    companion object {
        const val EXTRA_ACTION_TYPE = "cadria_pending_phone_action_type"
        const val EXTRA_QUERY = "cadria_pending_phone_query"
        const val EXTRA_NUMBER = "cadria_pending_phone_number"
        const val EXTRA_PHONE_LABEL = "cadria_pending_phone_label"
        private const val CHANNEL_ID = "cadria_calls"
        private const val NOTIFICATION_ID = 2101
    }

    fun showCall(displayName: String, number: String): Boolean = runCatching {
        createChannel()
        val callIntent = Intent(Intent.ACTION_CALL, Uri.fromParts("tel", number, null))
        val callPendingIntent = PendingIntent.getActivity(
            context,
            number.hashCode(),
            callIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notify(
            title = "Llamar a $displayName",
            text = "Toca para iniciar la llamada",
            actionLabel = "Llamar a $displayName",
            pendingIntent = callPendingIntent,
        )
        true
    }.getOrDefault(false)

    fun showPermissionRequired(action: DeviceAction): Boolean = runCatching {
        createChannel()
        val appIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_ACTION_TYPE, action.type)
            putExtra(EXTRA_QUERY, action.query ?: action.target)
            putExtra(EXTRA_NUMBER, action.number ?: action.target)
            putExtra(EXTRA_PHONE_LABEL, action.phoneLabel)
        }
        val appPendingIntent = PendingIntent.getActivity(
            context,
            action.hashCode(),
            appIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        notify(
            title = "Permiso necesario para llamar",
            text = "Abre CadrIA para conceder el permiso y continuar",
            actionLabel = "Abrir CadrIA",
            pendingIntent = appPendingIntent,
        )
        true
    }.getOrDefault(false)

    private fun notify(title: String, text: String, actionLabel: String, pendingIntent: PendingIntent) {
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .addAction(android.R.drawable.sym_action_call, actionLabel, pendingIntent)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
    }

    private fun createChannel() {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Llamadas de CadrIA",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = "Confirmaciones de llamadas solicitadas a CadrIA" }
        )
    }
}
