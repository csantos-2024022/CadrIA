package com.cadria.app.contacts

data class ContactPhone(
    val number: String,
    val label: String,
    val type: Int,
    val normalizedNumber: String? = null,
)

data class ContactCandidate(
    val contactId: Long,
    val displayName: String,
    val nicknames: List<String> = emptyList(),
    val phones: List<ContactPhone>,
    val lookupKey: String? = null,
)

sealed interface ContactResolution {
    data class Found(val contact: ContactCandidate, val phone: ContactPhone) : ContactResolution
    data class MultipleContacts(val contacts: List<ContactCandidate>) : ContactResolution
    data class MultipleNumbers(val contact: ContactCandidate, val phones: List<ContactPhone>) : ContactResolution
    data object NotFound : ContactResolution
    data object PermissionRequired : ContactResolution
}

fun interface ContactResolver {
    fun resolve(query: String, preferredLabel: String?): ContactResolution
}

sealed interface ContactSearchResult {
    data class Found(val contacts: List<ContactCandidate>) : ContactSearchResult
    data object PermissionRequired : ContactSearchResult
}

interface ContactDirectory : ContactResolver {
    fun search(query: String): ContactSearchResult
    fun contact(contactId: Long): ContactCandidate?
    fun contactByLookupKey(lookupKey: String): ContactCandidate? = null
}
