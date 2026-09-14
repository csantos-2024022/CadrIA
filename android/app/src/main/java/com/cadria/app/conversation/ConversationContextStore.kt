package com.cadria.app.conversation

import com.cadria.app.contacts.ContactCandidate
import com.cadria.app.contacts.ContactPhone

data class ConversationContextSnapshot(
    val currentDomain: InteractionDomain? = null,
    val selectedEntity: ContextEntity? = null,
    val recentEntities: List<ContextEntity> = emptyList(),
    val relevantDate: String? = null,
    val webTopic: String? = null,
    val contactCandidates: List<ContactCandidate> = emptyList(),
    val selectedContact: ContactCandidate? = null,
    val selectedPhone: ContactPhone? = null,
    val lastPerson: String? = null,
    val recentConversationIds: List<String> = emptyList(),
    val selectedConversationId: String? = null,
    val recentReminderIds: List<Int> = emptyList(),
    val lastApp: String? = null,
    val lastDestination: String? = null,
    val lastAction: String? = null,
    val updatedAt: Long,
)

enum class InteractionDomain { CONTACTS, NOTIFICATIONS, REMINDERS, SCHEDULED_ACTIONS, SMART_REPLIES, CALENDAR, WEB, MEDIA, MUSIC, APPS, ROUTINE }
data class ContextEntity(val id: String, val label: String, val detail: String? = null, val type: String? = null)

class ConversationContextStore(
    private val ttlMillis: Long = 3 * 60_000L,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val lock = Any()
    private var context: ConversationContextSnapshot? = null

    fun rememberCandidates(contacts: List<ContactCandidate>, action: String? = null) = synchronized(lock) {
        context = ConversationContextSnapshot(
            contactCandidates = contacts.take(MAX_OPTIONS),
            lastAction = action,
            updatedAt = now(),
        )
    }

    fun select(contact: ContactCandidate, phone: ContactPhone? = null, action: String? = null) = synchronized(lock) {
        val current = validLocked()
        context = ConversationContextSnapshot(
            contactCandidates = current?.contactCandidates.orEmpty(),
            selectedContact = contact,
            selectedPhone = phone,
            lastPerson = contact.displayName,
            lastAction = action ?: current?.lastAction,
            updatedAt = now(),
        )
    }

    fun rememberPerson(name: String) = synchronized(lock) {
        val current = validLocked()
        context = (current ?: ConversationContextSnapshot(updatedAt = now())).copy(
            lastPerson = name,
            updatedAt = now(),
        )
    }

    fun rememberConversations(ids: List<String>, action: String? = null) = synchronized(lock) {
        val current = validLocked()
        context = (current ?: ConversationContextSnapshot(updatedAt = now())).copy(
            recentConversationIds = ids.distinct().take(MAX_OPTIONS),
            selectedConversationId = null,
            lastAction = action ?: current?.lastAction,
            updatedAt = now(),
        )
    }

    fun selectConversation(id: String, person: String?, action: String? = null) = synchronized(lock) {
        val current = validLocked()
        context = (current ?: ConversationContextSnapshot(updatedAt = now())).copy(
            selectedConversationId = id,
            lastPerson = person ?: current?.lastPerson,
            lastAction = action ?: current?.lastAction,
            updatedAt = now(),
        )
    }

    fun rememberReminders(ids: List<Int>, action: String) = synchronized(lock) {
        val current = validLocked()
        context = (current ?: ConversationContextSnapshot(updatedAt = now())).copy(
            recentReminderIds = ids.distinct().take(MAX_OPTIONS),
            lastAction = action,
            updatedAt = now(),
        )
    }

    fun rememberRoutine(reminderIds: List<Int>, conversationIds: List<String>, action: String) = synchronized(lock) {
        val current = validLocked()
        context = (current ?: ConversationContextSnapshot(updatedAt = now())).copy(
            recentReminderIds = reminderIds.distinct().take(MAX_OPTIONS),
            recentConversationIds = conversationIds.distinct().take(MAX_OPTIONS),
            lastAction = action,
            updatedAt = now(),
        )
    }

    fun rememberApp(app: String, destination: String? = null, action: String? = null) = synchronized(lock) {
        val current = validLocked()
        context = (current ?: ConversationContextSnapshot(updatedAt = now())).copy(
            lastApp = app,
            lastDestination = destination ?: current?.lastDestination,
            lastAction = action ?: current?.lastAction,
            updatedAt = now(),
        )
    }

    fun rememberEntities(domain: InteractionDomain, entities: List<ContextEntity>, relevantDate: String? = null, topic: String? = null) = synchronized(lock) {
        context = ConversationContextSnapshot(
            currentDomain = domain,
            selectedEntity = entities.singleOrNull(),
            recentEntities = entities.take(MAX_OPTIONS),
            relevantDate = relevantDate,
            webTopic = topic,
            updatedAt = now(),
        )
    }

    fun selectEntity(index: Int): ContextEntity? = synchronized(lock) {
        val current = validLocked() ?: return@synchronized null
        val selected = current.recentEntities.getOrNull(index) ?: return@synchronized null
        context = current.copy(selectedEntity = selected, updatedAt = now())
        selected
    }

    fun selectEntity(id: String): ContextEntity? = synchronized(lock) {
        val current = validLocked() ?: return@synchronized null
        val selected = current.recentEntities.singleOrNull { it.id == id } ?: return@synchronized null
        context = current.copy(selectedEntity = selected, updatedAt = now())
        selected
    }

    fun current(renew: Boolean = true): ConversationContextSnapshot? = synchronized(lock) {
        val valid = validLocked() ?: return@synchronized null
        if (renew) context = valid.copy(updatedAt = now())
        context
    }

    fun clear() = synchronized(lock) { context = null }

    private fun validLocked(): ConversationContextSnapshot? {
        val value = context ?: return null
        if (now() - value.updatedAt >= ttlMillis) {
            context = null
            return null
        }
        return value
    }

    private companion object { const val MAX_OPTIONS = 5 }
}

object ConversationContextServices {
    val store = ConversationContextStore()
}
