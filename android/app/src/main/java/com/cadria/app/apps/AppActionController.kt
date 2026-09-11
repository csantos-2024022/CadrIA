package com.cadria.app.apps

import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction

class AppActionController(private val context: ConversationContextStore = ConversationContextServices.store) {
    fun handle(input: String): ChatResponse? {
        val message = ContactNormalizer.normalize(input)
        mapSearch(message)?.let { query -> context.rememberApp("maps", query, "MAP_SEARCH"); return action("Buscando $query en Maps.", "MAP_SEARCH", query) }
        navigation(message)?.let { destination -> context.rememberApp("maps", destination, "MAP_NAVIGATE"); return action("Abriendo indicaciones para $destination.", "MAP_NAVIGATE", destination) }
        youtubeSearch(message)?.let { query -> context.rememberApp("youtube", query, "YOUTUBE_SEARCH"); return action("Buscando $query en YouTube.", "YOUTUBE_SEARCH", query) }
        explicitUrl(input)?.let { url -> return ChatResponse("Abriendo el enlace.", DeviceAction("OPEN_URL", target = url)) }
        settings(message)?.let { target -> return action("Abriendo configuración.", "OPEN_SETTINGS", target) }
        panel(message)?.let { target -> return action("Android requiere que lo cambies desde el panel del sistema.", "OPEN_SYSTEM_PANEL", target) }
        openApp(message)?.let { app -> context.rememberApp(app, action = "OPEN_APP"); return ChatResponse("Abriendo ${display(app)}.", DeviceAction("OPEN_APP", target = app)) }

        if (message in NAVIGATE_REFERENCE) {
            val destination = context.current()?.lastDestination ?: return ChatResponse("¿A qué lugar quieres ir?")
            return action("Abriendo indicaciones para $destination.", "MAP_NAVIGATE", destination)
        }
        FOLLOW_UP_SEARCH.matchEntire(message)?.groupValues?.get(1)?.trim()?.let { query ->
            if (context.current()?.lastApp == "maps") {
                context.rememberApp("maps", query, "MAP_SEARCH")
                return action("Buscando $query en Maps.", "MAP_SEARCH", query)
            }
        }
        if (looksLikeUnsupportedDeviceAction(message) && !TORCH_ACTION.matches(message)) {
            return ChatResponse("Esa acción todavía no está disponible.")
        }
        return null
    }

    private fun action(reply: String, type: String, query: String) = ChatResponse(reply, DeviceAction(type, query = query))
    private fun mapSearch(value: String) = Regex("^(?:busca|muestrame) (.+?) (?:en maps|en el mapa)$").matchEntire(value)?.groupValues?.get(1)
        ?: Regex("^busca (.+? cerca(?: de mi)?)$").matchEntire(value)?.groupValues?.get(1)
    private fun navigation(value: String) = Regex("^(?:llevame|navega|como llego|dame indicaciones para llegar)(?: a| al| a la)? (.+)$").matchEntire(value)?.groupValues?.get(1)
    private fun youtubeSearch(value: String) = Regex("^busca (.+?) en youtube$").matchEntire(value)?.groupValues?.get(1)
    private fun openApp(value: String): String? {
        val raw = Regex("^abre (?:la aplicacion de |la app de |el )?(.+)$").matchEntire(value)?.groupValues?.get(1) ?: return null
        return ALIASES[raw]
    }
    private fun settings(value: String): String? = when (value) {
        "abre los ajustes", "abre ajustes", "abre configuracion" -> "general"
        "abre configuracion de bluetooth", "abre ajustes de bluetooth" -> "bluetooth"
        "abre configuracion de wifi", "abre ajustes de wifi" -> "wifi"
        "abre ajustes de notificaciones de cadria" -> "notifications"
        else -> null
    }
    private fun panel(value: String): String? = when (value) {
        "activa el wifi", "enciende el wifi", "desactiva el wifi", "apaga el wifi" -> "internet"
        "activa el bluetooth", "enciende el bluetooth", "desactiva el bluetooth", "apaga el bluetooth" -> "bluetooth"
        else -> null
    }
    private fun explicitUrl(raw: String): String? {
        val candidate = Regex("(?i)^\\s*abre\\s+([^\\s]+)\\s*[.!?]*$").matchEntire(raw)?.groupValues?.get(1) ?: return null
        val url = if (candidate.matches(Regex("(?i)^[a-z0-9.-]+\\.[a-z]{2,}(?:/.*)?$"))) "https://$candidate" else candidate
        return url.takeIf { it.startsWith("https://", true) || it.startsWith("http://", true) }
    }
    private fun display(app: String) = DISPLAY[app] ?: app
    private fun looksLikeUnsupportedDeviceAction(value: String) = Regex("^(?:activa|desactiva|enciende|apaga|configura) .+").matches(value)

    private companion object {
        val ALIASES = mapOf(
            "instagram" to "instagram", "whatsapp" to "whatsapp", "youtube" to "youtube",
            "youtube music" to "youtube_music", "yt music" to "youtube_music", "maps" to "maps",
            "google maps" to "maps", "chrome" to "chrome", "navegador" to "browser", "gmail" to "gmail",
            "spotify" to "spotify", "tiktok" to "tiktok",
        )
        val DISPLAY = mapOf("youtube_music" to "YouTube Music", "maps" to "Maps", "browser" to "el navegador")
        val NAVIGATE_REFERENCE = setOf("mejor llevame ahi", "llevame ahi", "como llego", "como llego ahi")
        val FOLLOW_UP_SEARCH = Regex("^busca (.+)$")
        val TORCH_ACTION = Regex("^(?:activa|desactiva|enciende|apaga|prende) (?:la )?(?:linterna|luz|flash)$")
    }
}
