package com.cadria.app.notifications

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.cadria.app.network.BackendClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Escucha notificaciones del sistema y las envía al backend para que el
 * agente pueda consultarlas (Tool getRecentNotifications). No procesa nada
 * localmente con IA: solo captura y reenvía, tal como define la sección 10
 * del documento (integración de notificaciones, permiso de lectura).
 */
class CadrIANotificationListener : NotificationListenerService() {

    // Scope propio porque este servicio no tiene lifecycle de Activity/ViewModel.
    private val scope = CoroutineScope(Dispatchers.IO)

    private val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
        timeZone = TimeZone.getTimeZone("UTC")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        // Ignora notificaciones de la propia CadrIA para evitar eco/ruido.
        if (sbn.packageName == packageName) return

        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString()
        val text = extras.getCharSequence("android.text")?.toString()

        // Notificaciones sin título ni texto (ej. solo un ícono de progreso)
        // no aportan nada útil al agente; las descartamos.
        if (title.isNullOrBlank() && text.isNullOrBlank()) return

        val appLabel = try {
            val appInfo = packageManager.getApplicationInfo(sbn.packageName, 0)
            packageManager.getApplicationLabel(appInfo).toString()
        } catch (e: Exception) {
            sbn.packageName
        }

        val payload = JSONObject().apply {
            put("packageName", sbn.packageName)
            put("appLabel", appLabel)
            put("title", title ?: "")
            put("body", text ?: "")
            put("postedAt", isoFormat.format(Date(sbn.postTime)))
        }

        scope.launch {
            BackendClient.syncNotifications(listOf(payload))
                .onFailure { Log.w("CadrIA", "No se pudo sincronizar notificación: ${it.message}") }
        }
    }
}