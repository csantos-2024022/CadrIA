package com.cadria.app.personalization

import com.cadria.app.contacts.ContactCandidate
import com.cadria.app.contacts.ContactNormalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

data class ContactAlias(val alias: String, val lookupKey: String, val label: String)
data class PersonalPlace(
    val id: String, val alias: String, val label: String, val destination: String,
    val createdAt: Long, val updatedAt: Long,
)
data class PersonalizationData(
    val aliases: List<ContactAlias> = emptyList(), val places: List<PersonalPlace> = emptyList(),
)

/** Only explicit user data. No phone numbers, audio, notification history or inferred location. */
class PersonalizationStore(
    initial: PersonalizationData = PersonalizationData(),
    private val persist: (PersonalizationData) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val mutable = MutableStateFlow(initial)
    val state = mutable.asStateFlow()
    fun alias(query: String) = state.value.aliases.firstOrNull { key(it.alias) == key(query) }

    /** null means no alias; empty means its target disappeared. Never fall back in the latter case. */
    fun aliasContacts(query: String, contacts: List<ContactCandidate>): List<ContactCandidate>? =
        alias(query)?.let { saved -> contacts.filter { it.lookupKey == saved.lookupKey } }

    @Synchronized fun saveAlias(alias: String, contact: ContactCandidate) {
        require(!contact.lookupKey.isNullOrBlank()) { "El contacto no tiene una identidad estable disponible." }
        validate(alias)
        val next = ContactAlias(alias.trim(), contact.lookupKey, contact.displayName)
        update(state.value.copy(aliases = state.value.aliases.filterNot { key(it.alias) == key(alias) } + next))
    }
    @Synchronized fun renameAlias(old: String, replacement: String) {
        validate(replacement)
        val existing = alias(old) ?: error("El alias ya no existe.")
        require(key(old) == key(replacement) || alias(replacement) == null) { "Ese alias ya existe." }
        update(state.value.copy(aliases = state.value.aliases.map { if (it == existing) it.copy(alias = replacement.trim()) else it }))
    }
    @Synchronized fun deleteAlias(alias: String) = update(state.value.copy(aliases = state.value.aliases.filterNot { key(it.alias) == key(alias) }))

    fun places(query: String): List<PersonalPlace> {
        val normalized = key(query)
        if (normalized.isBlank()) return emptyList()
        val exact = state.value.places.filter { key(it.alias) == normalized }
        return exact.ifEmpty { state.value.places.filter { ContactNormalizer.tokens(key(it.alias)).containsAll(ContactNormalizer.tokens(normalized)) } }
    }
    @Synchronized fun savePlace(alias: String, destination: String, id: String? = null) {
        validate(alias); validate(destination, 500)
        val existing = if (id != null) state.value.places.find { it.id == id }
            ?: error("El lugar ya no existe.") else state.value.places.find { key(it.alias) == key(alias) }
        require(state.value.places.none { key(it.alias) == key(alias) && it.id != existing?.id }) { "Ese nombre ya existe." }
        val timestamp = now()
        val place = PersonalPlace(existing?.id ?: UUID.randomUUID().toString(), alias.trim(), alias.trim(), destination.trim(), existing?.createdAt ?: timestamp, timestamp)
        update(state.value.copy(places = state.value.places.filterNot { it.id == place.id } + place))
    }
    @Synchronized fun deletePlace(id: String) = update(state.value.copy(places = state.value.places.filterNot { it.id == id }))
    private fun update(next: PersonalizationData) { persist(next); mutable.value = next }
    private fun validate(value: String, max: Int = 120) {
        require(key(value).isNotBlank() && value.length <= max) { "Revisa el texto y su longitud." }
        require(!Regex("\\b(password|contrasena|token|credencial|api key|clave secreta|pin|cvv)\\b").containsMatchIn(key(value))) { "No guardo credenciales ni secretos." }
    }
    companion object {
        fun key(text: String) = ContactNormalizer.normalize(text).replace(Regex("^(?:mi|el|la|al) "), "")
    }
}
