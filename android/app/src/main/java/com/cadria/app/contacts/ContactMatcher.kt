package com.cadria.app.contacts

object ContactMatcher {
    fun resolve(
        contacts: List<ContactCandidate>,
        query: String,
        preferredLabel: String? = null,
    ): ContactResolution {
        val normalizedQuery = ContactNormalizer.normalize(query)
        if (normalizedQuery.isBlank()) return ContactResolution.NotFound

        val ranked = contacts.mapNotNull { contact ->
            val names = buildList {
                add(ContactNormalizer.normalize(contact.displayName))
                contact.nicknames.mapTo(this) { ContactNormalizer.normalize(it) }
            }.filter { it.isNotBlank() }
            val score = names.maxOfOrNull { matchScore(it, normalizedQuery) } ?: 0
            score.takeIf { it > 0 }?.let { contact to it }
        }
        if (ranked.isEmpty()) return ContactResolution.NotFound

        val bestScore = ranked.maxOf { it.second }
        val best = ranked.filter { it.second == bestScore }.map { it.first }.distinctBy { it.contactId }

        // A query that exactly matches a short name must not silently choose it
        // when other contacts begin with the same complete token sequence.
        val exact = bestScore == EXACT
        val related = if (exact) {
            ranked.filter { (_, score) -> score >= TOKENS }.map { it.first }.distinctBy { it.contactId }
        } else best
        if (related.size > 1) return ContactResolution.MultipleContacts(related)

        return resolvePhone(related.single(), preferredLabel)
    }

    private fun resolvePhone(contact: ContactCandidate, preferredLabel: String?): ContactResolution {
        val phones = contact.phones
            .filter { PhoneNumberLike.isUsable(it.number) }
            .distinctBy { PhoneNumberLike.comparisonKey(it.number) }
        if (phones.isEmpty()) return ContactResolution.NotFound

        val requestedLabel = ContactNormalizer.normalizeLabel(preferredLabel)
        if (requestedLabel.isNotBlank()) {
            val labeled = phones.filter { ContactNormalizer.normalizeLabel(it.label) == requestedLabel }
            return when (labeled.size) {
                1 -> ContactResolution.Found(contact, labeled.single())
                0 -> ContactResolution.MultipleNumbers(contact, phones)
                else -> ContactResolution.MultipleNumbers(contact, labeled)
            }
        }

        return if (phones.size == 1) {
            ContactResolution.Found(contact, phones.single())
        } else {
            ContactResolution.MultipleNumbers(contact, phones)
        }
    }

    private fun matchScore(candidate: String, query: String): Int {
        if (candidate == query) return EXACT
        val candidateTokens = ContactNormalizer.tokens(candidate)
        val queryTokens = ContactNormalizer.tokens(query)
        if (queryTokens.isNotEmpty() && candidateTokens.containsAll(queryTokens)) return TOKENS
        if (query.length >= 4 && (candidate.startsWith(query) || candidate.contains(" $query"))) return PARTIAL
        return 0
    }

    private const val EXACT = 300
    private const val TOKENS = 200
    private const val PARTIAL = 100
}

private object PhoneNumberLike {
    fun comparisonKey(number: String): String = number.filter(Char::isDigit)
    fun isUsable(number: String): Boolean = comparisonKey(number).length in 4..15
}
