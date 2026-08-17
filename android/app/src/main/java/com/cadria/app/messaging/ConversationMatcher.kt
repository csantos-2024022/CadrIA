package com.cadria.app.messaging

import com.cadria.app.contacts.ContactNormalizer

sealed interface ConversationMatch {
    data class Found(val conversation: RecentConversation) : ConversationMatch
    data class Ambiguous(val conversations: List<RecentConversation>) : ConversationMatch
    data object NotFound : ConversationMatch
}

object ConversationMatcher {
    fun match(conversations: List<RecentConversation>, query: String): ConversationMatch {
        val normalizedQuery = ContactNormalizer.normalize(query)
        if (normalizedQuery.isBlank()) return ConversationMatch.NotFound
        val ranked = conversations.mapNotNull { conversation ->
            val names = buildSet {
                conversation.title?.let(::add)
                conversation.messages.mapNotNullTo(this) { it.sender }
            }.map(ContactNormalizer::normalize).filter(String::isNotBlank)
            val score = names.maxOfOrNull { score(it, normalizedQuery) } ?: 0
            score.takeIf { it > 0 }?.let { conversation to it }
        }
        if (ranked.isEmpty()) return ConversationMatch.NotFound
        val top = ranked.maxOf { it.second }
        val best = if (top == EXACT) ranked.filter { it.second >= TOKENS } else ranked.filter { it.second == top }
        val unique = best.map { it.first }.distinctBy { it.id }
        return if (unique.size == 1) ConversationMatch.Found(unique.single())
        else ConversationMatch.Ambiguous(unique)
    }

    private fun score(candidate: String, query: String): Int {
        if (candidate == query) return EXACT
        val candidateTokens = ContactNormalizer.tokens(candidate)
        val queryTokens = ContactNormalizer.tokens(query)
        if (queryTokens.isNotEmpty() && candidateTokens.containsAll(queryTokens)) return TOKENS
        if (query.length >= 4 && candidate.startsWith(query)) return PARTIAL
        return 0
    }

    private const val EXACT = 300
    private const val TOKENS = 200
    private const val PARTIAL = 100
}
