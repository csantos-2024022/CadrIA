package com.cadria.app.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.cadria.app.messaging.MessagingStore
import com.cadria.app.messaging.whatsapp.WhatsAppNotificationParser
import com.cadria.app.messaging.whatsapp.WhatsAppReplyStore

/**
 * Mantiene localmente únicamente las conversaciones de WhatsApp que pueden
 * interpretarse y responderse con seguridad. Ningún contenido sale del teléfono.
 */
class CadrIANotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Ignora notificaciones de la propia CadrIA para evitar eco/ruido.
        if (sbn.packageName == packageName) return

        // WhatsApp se procesa exclusivamente en memoria dentro del dispositivo.
        // Su título, mensajes y remitentes nunca se sincronizan con el backend.
        if (WhatsAppNotificationParser.isWhatsApp(sbn.packageName)) {
            val parsed = WhatsAppNotificationParser.parse(sbn)
            parsed?.let {
                MessagingStore.conversations.upsert(parsed)
                WhatsAppReplyStore.actions.update(this, sbn.notification, parsed)
            }
            Log.i(LOG_TAG, "notification_received=true parsed=${parsed != null} store_size=${MessagingStore.conversations.conversations().size}")
            return
        }

        // Otras apps no se clasifican como mensajes en esta fase y se ignoran.
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (WhatsAppNotificationParser.isWhatsApp(sbn.packageName)) {
            MessagingStore.conversations.onNotificationRemoved(sbn.key)
            WhatsAppReplyStore.actions.remove(sbn.key)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        NotificationAccessStatus.onConnected()
        val active = runCatching { activeNotifications.orEmpty().toList() }.getOrElse {
            Log.w(LOG_TAG, "active_notification_sync=false")
            emptyList()
        }
        val activeWhatsApp = active
            .filter { WhatsAppNotificationParser.isWhatsApp(it.packageName) }
            .mapNotNull { sbn -> WhatsAppNotificationParser.parse(sbn)?.let { sbn to it } }
        MessagingStore.conversations.replaceActive(activeWhatsApp.map { it.second })
        WhatsAppReplyStore.actions.replaceActive(activeWhatsApp.map { (sbn, parsed) -> Triple(this, sbn.notification, parsed) })
        Log.i(LOG_TAG, "listener_connected=true active_notification_count=${active.size} messaging_candidate_count=${activeWhatsApp.size} store_size=${MessagingStore.conversations.conversations().size}")
    }

    override fun onListenerDisconnected() {
        NotificationAccessStatus.onDisconnected()
        Log.w(LOG_TAG, "listener_connected=false")
        super.onListenerDisconnected()
    }

    private companion object { const val LOG_TAG = "CadrIANotifications" }
}
