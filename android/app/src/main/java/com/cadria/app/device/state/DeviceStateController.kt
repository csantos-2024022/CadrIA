package com.cadria.app.device.state

import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction
import java.util.Locale

class DeviceStateController(private val state: DeviceStateProvider) {
    fun handle(input: String): ChatResponse? {
        val message = ContactNormalizer.normalize(input)
        return when {
            message in BATTERY -> battery(false)
            message in CHARGING -> battery(true)
            message in CONNECTION -> ChatResponse(connectionReply(state.connection()))
            message in BLUETOOTH -> bluetooth()
            message in STORAGE -> storage()
            message in VOLUME -> volume()
            SET_VOLUME.matchEntire(message) != null -> {
                val percent = SET_VOLUME.matchEntire(message)!!.groupValues[1].toInt().coerceIn(0, 100)
                ChatResponse("Ajustando el volumen multimedia al $percent%.", DeviceAction("VOLUME_SET", target = percent.toString()))
            }
            message in MEDIA_TITLE -> mediaTitle()
            message in PLAYBACK -> playback()
            message in COMBINED -> combined()
            else -> null
        }
    }

    private fun battery(chargingOnly: Boolean): ChatResponse {
        val value = state.battery() ?: return ChatResponse("No pude consultar la batería.")
        return if (chargingOnly) ChatResponse(if (value.charging) "El teléfono está cargando." else "El teléfono no está cargando.")
        else ChatResponse("Tienes ${value.percentage}% de batería${if (value.charging) " y el teléfono está cargando" else ""}.")
    }

    private fun bluetooth(): ChatResponse = when (val value = state.bluetooth()) {
        is BluetoothState.Available -> ChatResponse(if (value.enabled) "Bluetooth está activado." else "Bluetooth está desactivado.")
        BluetoothState.PermissionRequired -> ChatResponse("Necesito permiso para consultar Bluetooth.", DeviceAction("GET_BLUETOOTH"))
        BluetoothState.Unavailable -> ChatResponse("No pude consultar Bluetooth en este teléfono.")
    }

    private fun storage(): ChatResponse {
        val value = state.storage() ?: return ChatResponse("No pude consultar el almacenamiento.")
        return ChatResponse("Te quedan aproximadamente ${gb(value.availableBytes)} disponibles de ${gb(value.totalBytes)}.")
    }

    private fun volume(): ChatResponse {
        val value = state.volume() ?: return ChatResponse("No pude consultar el volumen.")
        return ChatResponse(if (value.muted) "El volumen multimedia está silenciado." else "El volumen multimedia está aproximadamente al ${value.percentage}%.")
    }

    private fun mediaTitle(): ChatResponse {
        val media = state.media()
        if (!media.available || media.title.isNullOrBlank()) return ChatResponse("No puedo identificar lo que está sonando ahora.")
        return ChatResponse("Está sonando ${media.title}${media.artist?.takeIf(String::isNotBlank)?.let { " de $it" }.orEmpty()}.")
    }

    private fun playback(): ChatResponse {
        val media = state.media()
        return ChatResponse(when (media.playing) { true -> "Hay música reproduciéndose."; false -> "La música está pausada."; null -> "No detecto una sesión multimedia activa." })
    }

    private fun combined(): ChatResponse {
        val parts = mutableListOf<String>()
        state.battery()?.let { parts += "tienes ${it.percentage}% de batería" }
        parts += connectionReply(state.connection()).removeSuffix(".").replaceFirstChar { it.lowercase() }
        state.storage()?.let { parts += "te quedan unos ${gb(it.availableBytes)} libres" }
        return ChatResponse(parts.take(3).joinToString(", ").replaceFirstChar { it.uppercase() } + ".")
    }

    private fun connectionReply(value: ConnectionState): String {
        if (value.transport == ConnectionTransport.NONE) return "Ahora mismo no detecto una conexión de red."
        val transport = when (value.transport) { ConnectionTransport.WIFI -> "Wi-Fi"; ConnectionTransport.MOBILE -> "datos móviles"; ConnectionTransport.ETHERNET -> "Ethernet"; else -> "una red" }
        return if (value.validated) "Estás conectado por $transport y Android indica acceso a Internet."
        else "Estás conectado por $transport, pero Android no confirma acceso a Internet."
    }

    private fun gb(bytes: Long) = String.format(Locale.US, "%.1f GB", bytes / 1_073_741_824.0)

    private companion object {
        val BATTERY = setOf("cuanta bateria tengo", "que porcentaje de bateria tengo", "como esta mi bateria", "nivel de bateria", "dime mi bateria")
        val CHARGING = setOf("estoy cargando", "esta cargando", "el telefono esta cargando")
        val CONNECTION = setOf("estoy conectado a wifi", "estoy conectado a wi fi", "tengo internet", "estoy usando wifi o datos", "estoy usando wi fi o datos", "como estoy conectado")
        val BLUETOOTH = setOf("tengo bluetooth", "tengo bluetooth activado", "esta encendido el bluetooth", "bluetooth esta activado")
        val STORAGE = setOf("cuanto almacenamiento tengo", "cuanto espacio me queda", "tengo espacio disponible", "cuanto almacenamiento libre tengo")
        val VOLUME = setOf("que volumen tengo", "a cuanto esta el volumen multimedia", "esta silenciado")
        val SET_VOLUME = Regex("^(?:pon|ajusta) (?:el )?volumen(?: multimedia)? (?:al|a) (\\d{1,3})(?: por ciento)?$")
        val MEDIA_TITLE = setOf("que cancion esta sonando", "que estoy escuchando", "quien canta esta cancion")
        val PLAYBACK = setOf("esta pausada la musica", "hay musica reproduciendose")
        val COMBINED = setOf("como esta mi telefono", "estado de mi telefono")
    }
}
