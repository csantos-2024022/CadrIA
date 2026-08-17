package com.cadria.app.messaging.whatsapp

import com.cadria.app.messaging.ConversationMatch
import com.cadria.app.messaging.MessagingStore
import com.cadria.app.messaging.RecentConversation
import java.util.UUID

data class PendingReplyAttempt(
    val id: String,
    val conversationId: String,
    val conversationTitle: String,
    val notificationKey: String,
    val packageName: String,
    val generation: Long,
    val text: String,
)

enum class ReplyResultCode {
    SUCCESS, NO_ACTIVE_NOTIFICATION, REPLY_UNAVAILABLE, CONVERSATION_AMBIGUOUS,
    EMPTY_MESSAGE, EXPIRED, CONSUMED, PENDING_INTENT_CANCELED, FAILED,
}

data class NotificationReplyResult(
    val code: ReplyResultCode,
    val message: String,
    val attempt: PendingReplyAttempt? = null,
)

class NotificationReplyController(
    private val conversationById: (String) -> RecentConversation? = MessagingStore.conversations::conversation,
    private val conversationByQuery: (String) -> ConversationMatch = MessagingStore.conversations::messagesFor,
    private val actions: ReplyActionSource = WhatsAppReplyStore.actions,
) {
    private val lock = Any()
    private val consumed = mutableSetOf<String>()

    fun prepare(conversationId: String, text: String): NotificationReplyResult {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return result(ReplyResultCode.EMPTY_MESSAGE)
        val conversation = conversationById(conversationId)
            ?: return result(ReplyResultCode.NO_ACTIVE_NOTIFICATION)
        return prepare(conversation, cleanText)
    }

    fun prepareForQuery(query: String, text: String): NotificationReplyResult = when (val match = conversationByQuery(query)) {
        is ConversationMatch.Found -> prepare(match.conversation, text.trim())
        is ConversationMatch.Ambiguous -> result(ReplyResultCode.CONVERSATION_AMBIGUOUS)
        ConversationMatch.NotFound -> result(ReplyResultCode.NO_ACTIVE_NOTIFICATION)
    }

    fun send(attempt: PendingReplyAttempt): NotificationReplyResult = synchronized(lock) {
        if (!consumed.add(attempt.id)) return@synchronized result(ReplyResultCode.CONSUMED)
        if (attempt.text.isBlank()) return@synchronized result(ReplyResultCode.EMPTY_MESSAGE)
        val conversation = conversationById(attempt.conversationId)
            ?: return@synchronized result(ReplyResultCode.NO_ACTIVE_NOTIFICATION)
        if (conversation.packageName != attempt.packageName || conversation.activeNotificationKey != attempt.notificationKey) {
            return@synchronized result(ReplyResultCode.EXPIRED)
        }
        val target = actions.current(attempt.notificationKey)
            ?: return@synchronized result(ReplyResultCode.REPLY_UNAVAILABLE)
        if (target.reference != attempt.reference()) return@synchronized result(ReplyResultCode.EXPIRED)
        when (target.dispatch(attempt.text)) {
            ReplyDispatchOutcome.SENT -> result(ReplyResultCode.SUCCESS)
            ReplyDispatchOutcome.CANCELED -> result(ReplyResultCode.PENDING_INTENT_CANCELED)
            ReplyDispatchOutcome.FAILED -> result(ReplyResultCode.FAILED)
        }
    }

    private fun prepare(conversation: RecentConversation, text: String): NotificationReplyResult {
        if (text.isBlank()) return result(ReplyResultCode.EMPTY_MESSAGE)
        val key = conversation.activeNotificationKey ?: return result(ReplyResultCode.NO_ACTIVE_NOTIFICATION)
        if (!conversation.canReply) return result(ReplyResultCode.REPLY_UNAVAILABLE)
        val target = actions.current(key) ?: return result(ReplyResultCode.REPLY_UNAVAILABLE)
        if (target.reference.conversationId != conversation.id || target.reference.packageName != conversation.packageName) {
            return result(ReplyResultCode.EXPIRED)
        }
        val attempt = PendingReplyAttempt(
            UUID.randomUUID().toString(), conversation.id, conversation.title ?: "Conversación",
            key, conversation.packageName, target.reference.generation, text,
        )
        return NotificationReplyResult(ReplyResultCode.SUCCESS, "Respuesta preparada.", attempt)
    }

    private fun PendingReplyAttempt.reference() =
        ReplyActionReference(notificationKey, packageName, conversationId, generation)

    private fun result(code: ReplyResultCode) = NotificationReplyResult(code, when (code) {
        ReplyResultCode.SUCCESS -> "Respuesta entregada a WhatsApp."
        ReplyResultCode.NO_ACTIVE_NOTIFICATION -> "La notificación ya no está disponible."
        ReplyResultCode.REPLY_UNAVAILABLE -> "WhatsApp ya no permite responder a esta notificación."
        ReplyResultCode.CONVERSATION_AMBIGUOUS -> "Encontré varias conversaciones posibles."
        ReplyResultCode.EMPTY_MESSAGE -> "Escribe un mensaje antes de continuar."
        ReplyResultCode.EXPIRED -> "La conversación cambió. Prepara nuevamente la respuesta."
        ReplyResultCode.CONSUMED -> "Este intento de respuesta ya fue utilizado."
        ReplyResultCode.PENDING_INTENT_CANCELED -> "WhatsApp canceló la acción de respuesta."
        ReplyResultCode.FAILED -> "No pude entregar la respuesta a WhatsApp."
    })
}

object NotificationReplyServices {
    val controller = NotificationReplyController()
}
