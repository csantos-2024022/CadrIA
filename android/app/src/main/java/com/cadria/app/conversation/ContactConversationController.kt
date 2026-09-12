package com.cadria.app.conversation

import com.cadria.app.contacts.ContactCandidate
import com.cadria.app.contacts.ContactDirectory
import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.contacts.ContactPhone
import com.cadria.app.contacts.ContactSearchResult
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction

class ContactConversationController(
    private val contacts: ContactDirectory,
    private val context: ConversationContextStore = ConversationContextServices.store,
) {
    fun handle(input: String): ChatResponse? {
        val message = ContactNormalizer.normalize(input)
        if (message.isBlank()) return null

        parseDirectCall(message)?.let { (query, label) -> return prepareDirectCall(query, label) }
        parseCountQuery(message)?.let { return searchAndDescribe(it, countOnly = true) }
        parseListQuery(message)?.let { return searchAndDescribe(it, countOnly = false) }
        parseOrdinalNumberQuery(message)?.let { return describeOrdinalNumber(it) }
        parseNumberQuery(message)?.let { query ->
            return if (query.isBlank()) describeCurrentNumbers() else describeSearchNumbers(query)
        }

        if (message in LIST_CURRENT) return describeCurrentCandidates()
        if (message in CURRENT_NUMBERS) return describeCurrentNumbers()
        if (hasContactCandidates()) {
            parseOrdinal(message)?.let { return selectOrdinal(it) }
        }
        parseLabel(message)?.let { return selectLabel(it) }
        if (message in CALL_REFERENCE) return callSelected()
        if (message in WHATSAPP_REFERENCE) {
            return ChatResponse(if (resolveSelectedContact() == null) "¿A quién quieres enviarle el WhatsApp?" else "¿Qué mensaje quieres enviarle?")
        }
        if (message in BARE_REFERENCES && hasContactReference()) return ChatResponse("¿A cuál te refieres?")
        return null
    }

    private fun hasContactCandidates(): Boolean = context.current()?.contactCandidates?.isNotEmpty() == true

    private fun hasContactReference(): Boolean = context.current()?.let {
        it.selectedContact != null || it.contactCandidates.isNotEmpty() || it.lastPerson != null
    } == true

    private fun searchAndDescribe(query: String, countOnly: Boolean): ChatResponse = when (val result = contacts.search(query)) {
        ContactSearchResult.PermissionRequired -> ChatResponse("Necesito permiso para acceder a tus contactos.")
        is ContactSearchResult.Found -> {
            val matches = result.contacts
            if (matches.isEmpty()) ChatResponse("No encontré contactos llamados $query.") else {
                context.rememberCandidates(matches, "CONTACT_QUERY")
                if (matches.size == 1) context.select(matches.single(), action = "CONTACT_QUERY")
                if (countOnly) ChatResponse("Tienes ${matches.size.asSpanishCount()} contacto${if (matches.size == 1) "" else "s"} que coincide${if (matches.size == 1) "" else "n"} con $query.")
                else ChatResponse(describeContacts(matches))
            }
        }
    }

    private fun prepareDirectCall(query: String, preferredLabel: String?): ChatResponse? {
        if (query.filter(Char::isDigit).length >= 4) return null
        return when (val result = contacts.search(query)) {
            ContactSearchResult.PermissionRequired -> ChatResponse("Necesito permiso para acceder a tus contactos.")
            is ContactSearchResult.Found -> when (result.contacts.size) {
                0 -> ChatResponse("No encontré un contacto llamado $query.")
                1 -> {
                    val contact = result.contacts.single()
                    val phones = usablePhones(contact)
                    val labeled = preferredLabel?.let { wanted ->
                        phones.filter { ContactNormalizer.normalizeLabel(it.label) == wanted }
                    }.orEmpty()
                    val phone = if (preferredLabel != null) labeled.singleOrNull() else phones.singleOrNull()
                    if (phone == null) {
                        context.select(contact, action = "CALL")
                        val labels = (if (preferredLabel != null && labeled.isNotEmpty()) labeled else phones)
                            .map { naturalLabel(it.label) }.distinct().joinToString(" o ")
                        ChatResponse(if (labels.isBlank()) "No encontré un número disponible para ${contact.displayName}." else "${contact.displayName} tiene varios números. ¿Quieres $labels?")
                    } else {
                        context.select(contact, phone, "CALL")
                        ChatResponse(
                            "Preparando la llamada a ${contact.displayName}.",
                            DeviceAction(type = "CALL_NUMBER", query = contact.displayName, number = phone.number),
                        )
                    }
                }
                else -> {
                    context.rememberCandidates(result.contacts, "CALL")
                    ChatResponse("Encontré ${result.contacts.size.asSpanishCount()} contactos llamados $query.")
                }
            }
        }
    }

    private fun describeCurrentCandidates(): ChatResponse {
        val candidates = context.current()?.contactCandidates.orEmpty()
        return if (candidates.isEmpty()) ChatResponse("¿Qué contactos quieres que busque?")
        else ChatResponse(describeContacts(candidates))
    }

    private fun describeSearchNumbers(query: String): ChatResponse = when (val result = contacts.search(query)) {
        ContactSearchResult.PermissionRequired -> ChatResponse("Necesito permiso para acceder a tus contactos.")
        is ContactSearchResult.Found -> when (result.contacts.size) {
            0 -> ChatResponse("No encontré un contacto llamado $query.")
            1 -> {
                val contact = result.contacts.single()
                context.select(contact, action = "PHONE_QUERY")
                describeNumbers(listOf(contact))
            }
            else -> {
                context.rememberCandidates(result.contacts, "PHONE_QUERY")
                ChatResponse("Encontré varios contactos. ${describeContacts(result.contacts)}")
            }
        }
    }

    private fun describeCurrentNumbers(): ChatResponse {
        val current = context.current() ?: return ChatResponse("¿De quién quieres saber los números?")
        if (current.selectedContact == null && current.contactCandidates.isEmpty() && current.lastPerson != null) {
            return describeSearchNumbers(current.lastPerson)
        }
        val targets = current.selectedContact?.let(::listOf) ?: current.contactCandidates
        if (targets.isEmpty()) return ChatResponse("¿De quién quieres saber los números?")
        return describeNumbers(targets)
    }

    private fun describeNumbers(candidates: List<ContactCandidate>): ChatResponse {
        val fresh = candidates.mapNotNull { contacts.contact(it.contactId) }
        if (fresh.isEmpty()) return ChatResponse("Esos contactos ya no están disponibles.")
        if (fresh.size == 1) context.select(fresh.single(), action = "PHONE_QUERY")
        val speech = fresh.take(5).joinToString(" ") { contact ->
            val phones = usablePhones(contact)
            if (phones.isEmpty()) "${contact.displayName} no tiene un número disponible."
            else "${contact.displayName}: " + phones.joinToString(", ") { "${naturalLabel(it.label)}, ${it.number}" } + "."
        }
        return ChatResponse(speech)
    }

    private fun selectOrdinal(index: Int): ChatResponse {
        val candidates = context.current()?.contactCandidates.orEmpty()
        if (index !in candidates.indices) return ChatResponse("¿A cuál te refieres?")
        val fresh = contacts.contact(candidates[index].contactId)
            ?: return ChatResponse("Ese contacto ya no está disponible.")
        context.select(fresh, action = "CONTACT_SELECTION")
        return ChatResponse("El ${ordinalName(index)} es ${fresh.displayName}.")
    }

    private fun describeOrdinalNumber(index: Int): ChatResponse {
        val candidates = context.current()?.contactCandidates.orEmpty()
        if (index !in candidates.indices) return ChatResponse("¿A cuál te refieres?")
        val fresh = contacts.contact(candidates[index].contactId)
            ?: return ChatResponse("Ese contacto ya no está disponible.")
        context.select(fresh, action = "PHONE_QUERY")
        return describeNumbers(listOf(fresh))
    }

    private fun selectLabel(label: String): ChatResponse {
        val current = context.current() ?: return ChatResponse("¿De quién quieres elegir el número $label?")
        val targets = current.selectedContact?.let(::listOf) ?: current.contactCandidates
        val matches = targets.mapNotNull { candidate ->
            val fresh = contacts.contact(candidate.contactId) ?: return@mapNotNull null
            usablePhones(fresh).filter { ContactNormalizer.normalizeLabel(it.label) == label }
                .singleOrNull()?.let { fresh to it }
        }
        return when (matches.size) {
            0 -> ChatResponse("No encontré un número de $label en la selección actual.")
            1 -> {
                val (contact, phone) = matches.single()
                context.select(contact, phone, "PHONE_SELECTION")
                ChatResponse("Seleccioné el número de ${naturalLabel(phone.label)} de ${contact.displayName}.")
            }
            else -> ChatResponse("Hay varios números de $label. ¿De qué contacto?")
        }
    }

    private fun callSelected(): ChatResponse {
        val storedContact = context.current()?.selectedContact
        if (storedContact != null && contacts.contact(storedContact.contactId) == null) {
            return ChatResponse("Ese contacto ya no está disponible.")
        }
        val selected = resolveSelectedContact() ?: return ChatResponse("¿A quién quieres que llame?")
        val fresh = contacts.contact(selected.contactId) ?: return ChatResponse("Ese contacto ya no está disponible.")
        val storedPhone = context.current()?.selectedPhone
        val phones = usablePhones(fresh)
        val phone = storedPhone?.let { stored -> phones.singleOrNull { phoneKey(it) == phoneKey(stored) } }
            ?: phones.singleOrNull()
        if (phone == null) {
            context.select(fresh, action = "CALL")
            val labels = phones.map { naturalLabel(it.label) }.distinct().joinToString(" o ")
            return ChatResponse(if (labels.isBlank()) "No encontré un número disponible." else "${fresh.displayName} tiene varios números. ¿Quieres $labels?")
        }
        context.select(fresh, phone, "CALL")
        return ChatResponse(
            reply = "Preparando la llamada a ${fresh.displayName}.",
            action = DeviceAction(type = "CALL_NUMBER", query = fresh.displayName, number = phone.number),
        )
    }

    private fun resolveSelectedContact(): ContactCandidate? {
        val current = context.current() ?: return null
        current.selectedContact?.let { return contacts.contact(it.contactId) }
        val person = current.lastPerson ?: return null
        val matches = (contacts.search(person) as? ContactSearchResult.Found)?.contacts.orEmpty()
        if (matches.size != 1) return null
        return matches.single().also { context.select(it, action = "PERSON_REFERENCE") }
    }

    private fun describeContacts(matches: List<ContactCandidate>): String {
        val shown = matches.take(5)
        val names = shown.mapIndexed { index, contact -> "${index + 1}, ${contact.displayName}" }.joinToString(". ")
        val prefix = "Encontré ${matches.size.asSpanishCount()} contacto${if (matches.size == 1) "" else "s"}."
        return if (matches.size > shown.size) "$prefix Los primeros son: $names." else "$prefix $names."
    }

    private fun usablePhones(contact: ContactCandidate) = contact.phones
        .filter { phoneKey(it).length in 4..15 }
        .distinctBy(::phoneKey)

    private fun phoneKey(phone: ContactPhone) = phone.number.filter(Char::isDigit)
    private fun naturalLabel(label: String) = ContactNormalizer.normalizeLabel(label).ifBlank { "número" }

    private fun parseCountQuery(value: String) = Regex("^cuantos? (.+?) tengo$").matchEntire(value)?.groupValues?.get(1)
    private fun parseListQuery(value: String) = Regex("^cuales (.+?) tengo$").matchEntire(value)?.groupValues?.get(1)
    private fun parseNumberQuery(value: String): String? {
        if (value in CURRENT_NUMBERS || value == "que numero tiene") return ""
        return Regex("^(?:que|cual es el) numero (?:tiene|de) (.+)$").matchEntire(value)?.groupValues?.get(1)
    }
    private fun parseOrdinalNumberQuery(value: String): Int? {
        val ordinal = Regex("^(?:cual es el|que) numero (?:tiene )?(?:el|la|del|de la) (primero|primera|segundo|segunda|tercero|tercera|ultimo|ultima)$")
            .matchEntire(value)?.groupValues?.get(1) ?: return null
        return parseOrdinal("el $ordinal")
    }
    private fun parseOrdinal(value: String): Int? = when (value) {
        "el primero", "la primera", "primero", "primera" -> 0
        "el segundo", "la segunda", "segundo", "segunda" -> 1
        "el tercero", "la tercera", "tercero", "tercera" -> 2
        "el ultimo", "la ultima", "ultimo", "ultima" -> context.current()?.contactCandidates?.lastIndex
        else -> null
    }
    private fun parseLabel(value: String): String? = when (value) {
        "el del trabajo", "el de trabajo", "trabajo" -> "trabajo"
        "el de casa", "casa" -> "casa"
        "el movil", "el celular", "movil", "celular" -> "movil"
        else -> null
    }
    private fun parseDirectCall(value: String): Pair<String, String?>? {
        val target = Regex("^(?:llama|llamale|marca|marcale|quiero hablar con)(?: a| al)? (.+)$")
            .matchEntire(value)?.groupValues?.get(1)?.trim() ?: return null
        val labelMatch = Regex("^(.+?) (?:al|a la) (trabajo|oficina|movil|celular|casa|hogar)$").matchEntire(target)
        return if (labelMatch == null) target to null else {
            labelMatch.groupValues[1] to ContactNormalizer.normalizeLabel(labelMatch.groupValues[2])
        }
    }
    private fun ordinalName(index: Int) = listOf("primero", "segundo", "tercero", "cuarto", "quinto").getOrElse(index) { "seleccionado" }
    private fun Int.asSpanishCount() = when (this) { 1 -> "un"; 2 -> "dos"; 3 -> "tres"; 4 -> "cuatro"; 5 -> "cinco"; else -> toString() }

    private companion object {
        val LIST_CURRENT = setOf("cuales son", "cuales", "quienes son")
        val CURRENT_NUMBERS = setOf("cuales son sus numeros", "que numeros tienen", "cuales son los numeros", "que numero tiene")
        val CALL_REFERENCE = setOf("llamalo", "llamala", "llamale", "marcale", "marca a ese contacto")
        val WHATSAPP_REFERENCE = setOf("mandale un whatsapp", "enviale un whatsapp", "escribele", "mandale un mensaje")
        val BARE_REFERENCES = setOf("el", "ella", "le", "lo", "la", "ese", "esa", "ese contacto", "esa persona")
    }
}
