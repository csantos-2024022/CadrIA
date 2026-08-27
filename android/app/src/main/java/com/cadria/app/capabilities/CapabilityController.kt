package com.cadria.app.capabilities

import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.network.ChatResponse

class CapabilityController {
    fun handle(input: String): ChatResponse? {
        val text = ContactNormalizer.normalize(input).removePrefix("cadria ").trim()
        if (text in GENERAL) return ChatResponse(summary(CapabilityRegistry.available()))
        if (text in OFFLINE) return ChatResponse(summary(CapabilityRegistry.available(offlineOnly = true), "Sin Internet puedo"))
        val how = Regex("^(?:como (?:uso|te pido)|como puedo usar) (.+)$").find(text)
        val can = Regex("^(?:puedes|sabes) (.+)$").find(text)
        val query = how?.groupValues?.get(1) ?: can?.groupValues?.get(1) ?: return null
        val feature = CapabilityRegistry.find(query) ?: return ChatResponse("Esa función todavía no está disponible en CadrIA.")
        if (!feature.available) return ChatResponse("${feature.title} no está disponible actualmente.")
        val example = feature.examples.firstOrNull()
        val prefix = if (can != null) "Sí. ${feature.description}" else feature.description
        return ChatResponse(prefix + (example?.let { " Por ejemplo, puedes decir: ‘$it’." } ?: "") + (feature.note?.let { " $it" } ?: ""))
    }

    private fun summary(values: List<com.cadria.app.ui.features.FeatureHelp>, prefix: String = "Puedo") : String {
        val names = values.map { it.title }.distinct()
        return "$prefix ayudarte con ${names.take(10).joinToString(", ")}${if (names.size > 10) " y otras funciones" else ""}. Puedes preguntarme cómo usar cualquiera de ellas."
    }
    private companion object {
        val GENERAL = setOf("que puedes hacer", "que funciones tienes", "dime tus funciones", "como puedes ayudarme")
        val OFFLINE = setOf("que puedes hacer sin internet", "que funciones tienes sin internet", "que funciona sin internet")
    }
}
