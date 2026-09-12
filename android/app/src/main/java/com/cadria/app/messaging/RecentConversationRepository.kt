package com.cadria.app.messaging

class RecentConversationRepository(
    private val maxConversations: Int = 20,
    private val maxMessagesPerConversation: Int = 20,
    private val maxMessagesTotal: Int = 50,
    private val retentionMillis: Long = 6 * 60 * 60 * 1000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private val conversations = linkedMapOf<String, RecentConversation>()

    fun upsert(parsed: ParsedMessagingNotification) = synchronized(lock) {
        pruneLocked()
        if (parsed.isGroupSummary || parsed.messages.isEmpty()) return@synchronized
        parsed.messages.groupBy { it.conversationId }.forEach { (id, incoming) ->
            val previous = conversations[id]
            val merged = (previous?.messages.orEmpty() + incoming)
                .associateBy { it.id }.values
                .sortedByDescending { it.timestamp }
                .take(maxMessagesPerConversation)
            conversations[id] = RecentConversation(
                id = id,
                packageName = parsed.packageName,
                title = parsed.conversationTitle ?: parsed.title ?: previous?.title,
                messages = merged,
                lastUpdated = merged.maxOf { it.timestamp },
                activeNotificationKey = parsed.notificationKey,
                canReply = parsed.canReply,
            )
        }
        trimLocked()
    }

    fun replaceActive(parsed: List<ParsedMessagingNotification>) = synchronized(lock) {
        conversations.replaceAll { _, value -> value.copy(activeNotificationKey = null, canReply = false) }
        parsed.forEach(::upsert)
        pruneLocked()
    }

    fun onNotificationRemoved(notificationKey: String) = synchronized(lock) {
        conversations.replaceAll { _, value ->
            if (value.activeNotificationKey == notificationKey) {
                value.copy(activeNotificationKey = null, canReply = false)
            } else value
        }
        pruneLocked()
    }

    fun conversations(): List<RecentConversation> = synchronized(lock) {
        pruneLocked(); snapshotLocked()
    }

    fun conversation(id: String): RecentConversation? = synchronized(lock) {
        pruneLocked(); conversations[id]
    }

    fun recentMessages(limit: Int = 20): List<RecentMessage> = synchronized(lock) {
        pruneLocked()
        conversations.values.flatMap { it.messages }.distinctBy { it.id }
            .sortedByDescending { it.timestamp }.take(limit.coerceIn(1, 100))
    }

    fun messagesFor(query: String): ConversationMatch = synchronized(lock) {
        pruneLocked(); ConversationMatcher.match(snapshotLocked(), query)
    }

    fun lastMessage(query: String): RecentMessage? = when (val match = messagesFor(query)) {
        is ConversationMatch.Found -> match.conversation.messages.maxByOrNull { it.timestamp }
        else -> null
    }

    private fun pruneLocked() {
        val cutoff = now() - retentionMillis
        val retained = conversations.mapValues { (_, conversation) ->
            // Android puede mantener activa una notificación cuyo timestamp interno
            // de MessagingStyle sea anterior al TTL. Mientras siga activa continúa
            // siendo consultable; al retirarse vuelve a aplicar el TTL normal.
            val messages = if (conversation.activeNotificationKey != null) conversation.messages
            else conversation.messages.filter { it.timestamp >= cutoff }
            conversation.copy(messages = messages, lastUpdated = messages.maxOfOrNull { it.timestamp } ?: 0L)
        }.filterValues { it.messages.isNotEmpty() }
        conversations.clear()
        conversations.putAll(retained)
    }

    private fun trimLocked() {
        val keep = conversations.values.sortedByDescending { it.lastUpdated }.take(maxConversations).map { it.id }.toSet()
        conversations.keys.retainAll(keep)
        val messageIds = conversations.values.flatMap { it.messages }
            .sortedByDescending { it.timestamp }
            .take(maxMessagesTotal)
            .map { it.id }
            .toSet()
        conversations.replaceAll { _, conversation ->
            val messages = conversation.messages.filter { it.id in messageIds }
            conversation.copy(messages = messages, lastUpdated = messages.maxOfOrNull { it.timestamp } ?: 0L)
        }
        conversations.entries.removeAll { it.value.messages.isEmpty() }
    }

    private fun snapshotLocked() = conversations.values.sortedByDescending { it.lastUpdated }
}

object MessagingStore {
    val conversations = RecentConversationRepository()
}
