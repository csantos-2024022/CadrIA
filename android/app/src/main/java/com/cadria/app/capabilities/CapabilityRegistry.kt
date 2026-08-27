package com.cadria.app.capabilities

import com.cadria.app.ui.features.FeatureHelp
import com.cadria.app.ui.features.FeatureHelpCatalog

/** Fuente única para la pantalla Funciones y las respuestas deterministas. */
object CapabilityRegistry {
    val capabilities: List<FeatureHelp> get() = FeatureHelpCatalog.features
    fun available(offlineOnly: Boolean = false): List<FeatureHelp> = capabilities.filter { it.available && (!offlineOnly || !it.requiresInternet) }
    fun find(query: String): FeatureHelp? {
        val words = normalize(query).split(" ").filter { it.length > 2 }.toSet()
        return capabilities.map { feature -> feature to (words intersect normalize("${feature.id} ${feature.title} ${feature.description}").split(" ").toSet()).size }
            .filter { it.second > 0 }.maxByOrNull { it.second }?.first
    }
    private fun normalize(value: String) = stripAccents(value.lowercase()).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
    private fun stripAccents(value: String) = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")
}
