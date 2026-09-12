package com.cadria.app.personalization

import com.cadria.app.contacts.*
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction

/** A bounded, explicit local conversation. A confirmation never survives its TTL. */
class PersonalizationController(
    private val store: PersonalizationStore,
    private val contacts: ContactDirectory,
    private val now: () -> Long = System::currentTimeMillis,
    private val currentDestination: () -> String? = { null },
    private val onContactSelected: (ContactCandidate) -> Unit = {},
) {
    private data class Pending(val alias: String, val candidates: List<ContactCandidate>, val expires: Long, val selected: ContactCandidate? = null)
    private var pending: Pending? = null
    private var profile: Pair<String, Long>? = null
    private var confirmedProfile: String? = null
    private var originalInput = ""
    private var placeProposal: Triple<String, String, Long>? = null
    @Synchronized fun takeConfirmedProfile(): String? = confirmedProfile.also { confirmedProfile = null }

    @Synchronized fun handle(input: String): ChatResponse? {
        originalInput = input.trim().replace(Regex("^[¿¡\\s]*cadr[ií]a[,:]?\\s+", RegexOption.IGNORE_CASE), "")
        val text = ContactNormalizer.normalize(originalInput)
        if (pending?.expires?.let { it <= now() } == true) pending = null
        if (profile?.second?.let { it <= now() } == true) profile = null
        if (placeProposal?.third?.let { it <= now() } == true) placeProposal = null
        if (text in setOf("no", "cancelar", "cancela", "olvidalo") && (pending != null || profile != null || placeProposal != null)) {
            pending = null; profile = null; placeProposal = null; return ChatResponse("Cancelado. No guardé cambios.")
        }
        placeProposal?.let { proposal ->
            placeProposal = null
            if (text in YES) return savePlace(proposal.first, proposal.second)
        }
        pending?.let { request ->
            if (request.selected != null && text in YES) {
                pending = null
                val fresh = request.selected.lookupKey?.let(contacts::contactByLookupKey)
                if (fresh?.lookupKey != request.selected.lookupKey) return ChatResponse("El contacto asociado ya no está disponible.")
                return safely { store.saveAlias(request.alias, fresh!!); "Alias guardado." }
            }
            if (request.selected == null) {
                if (text in YES) return ChatResponse("Primero elige cuál de los contactos encontrados quieres asociar.", awaitingFollowUp = true)
                val ordinal = listOf("el primero", "el segundo", "el tercero", "el cuarto", "el quinto").indexOf(text)
                val selected = request.candidates.getOrNull(ordinal)
                    ?: request.candidates.filter { ContactNormalizer.normalize(it.displayName) == text }.singleOrNull()
                if (selected != null) { pending = request.copy(selected = selected); return confirmation(request.alias, selected) }
            }
            // Unrelated commands cancel the pending mutation, rather than trapping the user.
            pending = null
        }
        profile?.let { proposal ->
            profile = null
            if (text in YES) { confirmedProfile = proposal.first; return ChatResponse("Guardando tu perfil.") }
        }
        groups(text, "^cuando diga (.+?) me refiero a (.+)$")?.let { return proposeAlias(it[0], it[1]) }
        groups(text, "^guarda a (.+?) como (.+)$")?.let { return proposeAlias(it[1], it[0]) }
        groups(text, "^quiero que (.+?) sea (.+)$")?.let { return proposeAlias(it[1], it[0]) }
        if (text in setOf("que alias de contactos tengo", "mis alias de contactos", "lista mis alias")) {
            return ChatResponse(store.state.value.aliases.take(10).joinToString("; ") { "${it.alias}: ${it.label}" }.ifEmpty { "No tienes alias de contactos guardados." })
        }
        groups(text, "^(?:elimina|borra) el alias (.+)$")?.let { args -> return safely { store.deleteAlias(args[0]); "Alias eliminado." } }
        groups(text, "^cambia el alias (.+?) a (.+)$")?.let { args -> return safely { store.renameAlias(args[0], args[1]); "Alias actualizado." } }
        groups(text, "^quien es (.+)$")?.let { args ->
            store.alias(args[0])?.let { alias ->
                return when (val result = contacts.search(alias.label)) {
                    ContactSearchResult.PermissionRequired -> ChatResponse("Necesito permiso para acceder a tus contactos.")
                    is ContactSearchResult.Found -> ChatResponse(if (contacts.contactByLookupKey(alias.lookupKey) != null) "${alias.alias} es ${alias.label}." else "El contacto asociado ya no está disponible.")
                }
            }
        }
        groups(text, "^(?:llama|marca|escribele|escribe) a (.+)$")?.let { args ->
            store.alias(args[0])?.let { alias ->
                if (contacts.search(alias.label) == ContactSearchResult.PermissionRequired) return ChatResponse("Necesito permiso para acceder a tus contactos.")
                val contact = contacts.contactByLookupKey(alias.lookupKey)
                    ?: return ChatResponse("El contacto asociado ya no está disponible. Actualiza o elimina el alias.")
                if (text.startsWith("escrib")) { onContactSelected(contact); return ChatResponse("¿Qué mensaje quieres enviarle a ${contact.displayName}?", awaitingFollowUp = true) }
            }
        }
        groups(text, "^cuando diga (.+?) quiero decir (.+)$")?.let { return savePlace(it[0], it[1]) }
        groups(text, "^(?:guarda|recuerda) (.+?) como (.+)$")?.let { return savePlace(it[1], it[0]) }
        groups(text, "^(?:recuerda que|guarda que|quiero que recuerdes que) mi (?:lugar de )?(casa|trabajo|universidad|oficina|escuela) es (.+)$")?.let { return savePlace(it[0], it[1]) }
        groups(text, "^cambia mi (.+?) a (.+)$")?.let { args ->
            if (store.places(args[0]).isNotEmpty()) return withPlace(args[0]) { safely { store.savePlace(it.alias, args[1], it.id); "Lugar actualizado." } }
        }
        groups(text, "^(?:elimina|borra) mi lugar (.+)$")?.let { return withPlace(it[0]) { place -> safely { store.deletePlace(place.id); "Lugar eliminado." } } }
        if (text in setOf("que lugares tienes guardados", "mis lugares", "lista mis lugares")) return ChatResponse(
            store.state.value.places.take(10).joinToString("; ") { "${it.alias}: ${it.destination}" }.ifEmpty { "No tienes lugares guardados." },
        )
        groups(text, "^donde (?:queda|esta) (.+)$")?.let { args ->
            if (store.places(args[0]).isNotEmpty() || args[0].startsWith("mi ")) return withPlace(args[0]) { ChatResponse("${it.label}: ${it.destination}.") }
        }
        groups(text, "^(?:llevame|ve|navega|abre la ruta) (?:a |al |a la )?(.+)$")?.let { args ->
            if (store.places(args[0]).isNotEmpty()) return withPlace(args[0]) { ChatResponse("Abriendo la ruta a ${it.label}.", DeviceAction("MAP_NAVIGATE", query = it.destination)) }
            if (PersonalizationStore.key(args[0]) in setOf("casa", "trabajo", "universidad")) return ChatResponse("Primero guarda ese lugar con su dirección.")
        }
        groups(text, "^(?:busca|muestrame) (.+?) cerca (?:de |del )(.+)$")?.let { args ->
            if (store.places(args[1]).isNotEmpty()) return withPlace(args[1]) { ChatResponse("Buscando cerca de ${it.label}.", DeviceAction("MAP_SEARCH", query = "${args[0]} cerca de ${it.destination}")) }
        }
        groups(text, "^mi (?:lugar de )?(casa|trabajo|universidad|oficina|escuela) es (.+)$")?.let {
            placeProposal = Triple(it[0], it[1], now() + 90_000)
            return ChatResponse("¿Quieres guardar ese lugar como ${it[0]}?", awaitingFollowUp = true)
        }
        groups(text, "^(.+?) es mi (casa|trabajo|universidad|oficina|escuela)$")?.let {
            placeProposal = Triple(it[1], it[0], now() + 90_000)
            return ChatResponse("¿Quieres guardar ese lugar como ${it[1]}?", awaitingFollowUp = true)
        }
        // Declarative facts are proposals, not implicit writes. Explicit Memory V1 commands pass through.
        if (Regex("^(?:mi (?:aplicacion de musica favorita|nombre preferido|nombre|proyecto principal|lugar de trabajo) (?:es |se llama )?|me llamo |puedes llamarme ).+").matches(text)) {
            profile = originalInput to (now() + 90_000)
            return ChatResponse("¿Quieres que guarde ese dato en tu perfil?", awaitingFollowUp = true)
        }
        return null
    }
    private fun proposeAlias(alias: String, target: String): ChatResponse = when (val result = contacts.search(target)) {
        ContactSearchResult.PermissionRequired -> ChatResponse("Necesito permiso para acceder a tus contactos. Concédelo en Ajustes y repite la solicitud.")
        is ContactSearchResult.Found -> {
            val candidates = result.contacts
            when {
                candidates.isEmpty() -> ChatResponse("No encontré ese contacto. No guardé el alias.")
                candidates.size == 1 -> { pending = Pending(alias, candidates, now() + 90_000, candidates.single()); confirmation(alias, candidates.single()) }
                else -> { pending = Pending(alias, candidates, now() + 90_000); ChatResponse("Encontré varios contactos: " + candidates.take(5).mapIndexed { i, c -> "${i + 1}: ${c.displayName}" }.joinToString("; ") + ". ¿Cuál?", awaitingFollowUp = true) }
            }
        }
    }
    private fun confirmation(alias: String, contact: ContactCandidate) = ChatResponse("¿Guardar $alias como ${contact.displayName}?", awaitingFollowUp = true)
    private fun savePlace(alias: String, destination: String): ChatResponse {
        val resolved = if (ContactNormalizer.normalize(destination) in setOf("este lugar", "esta direccion")) currentDestination() else destination
        if (resolved.isNullOrBlank()) return ChatResponse("Dime la dirección o el nombre del lugar que quieres guardar. No conozco tu ubicación actual.")
        return safely { store.savePlace(alias, resolved); "Lugar guardado." }
    }
    private fun withPlace(query: String, block: (PersonalPlace) -> ChatResponse): ChatResponse {
        val matches = store.places(query)
        return when (matches.size) { 0 -> ChatResponse("No tengo ese lugar guardado."); 1 -> block(matches.single()); else -> ChatResponse("Hay varios lugares: ${matches.joinToString { it.alias }}. Dime el nombre completo.") }
    }
    private fun safely(block: () -> String) = try { ChatResponse(block()) } catch (_: Exception) { ChatResponse("No pude guardar el cambio. Revisa el nombre, el destino y que no contengan secretos.") }
    // Match normalized commands, but retain punctuation/accents in user-provided addresses and names.
    // This also preserves explicitly supplied coordinates, rather than turning decimals into spaces.
    private fun groups(text: String, pattern: String): List<String>? {
        val match = Regex(pattern).matchEntire(text) ?: return null
        val tokens = Regex("[\\p{L}\\p{M}\\p{N}]+").findAll(originalInput).toList()
        return (1 until match.groups.size).map { index ->
            val group = match.groups[index]!!
            val before = text.substring(0, group.range.first).trim().split(' ').count { it.isNotBlank() }
            val count = group.value.split(' ').count { it.isNotBlank() }
            val first = tokens.getOrNull(before)
            val last = tokens.getOrNull(before + count - 1)
            if (first == null || last == null) group.value else {
                val start = first.range.first
                val signedStart = if (start > 0 && originalInput[start - 1] in "+-" && first.value.first().isDigit()) start - 1 else start
                originalInput.substring(signedStart, last.range.last + 1)
            }
        }
    }
    private companion object { val YES = setOf("si", "si guarda", "si guardalo", "confirmo", "confirmar", "guarda", "guardalo") }
}
