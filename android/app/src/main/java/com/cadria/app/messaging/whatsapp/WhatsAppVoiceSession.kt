package com.cadria.app.messaging.whatsapp

import com.cadria.app.messaging.ConversationMatch
import com.cadria.app.messaging.MessagingStore
import com.cadria.app.messaging.RecentConversation
import java.util.UUID

enum class PendingMessageState { PREPARED, AWAITING_CONFIRMATION, SENDING, SENT, CANCELED, EXPIRED, FAILED }

data class PendingMessage(
    val id: String,
    val conversationId: String,
    val notificationKey: String,
    val recipient: String,
    val text: String,
    val createdAt: Long,
    val expiresAt: Long,
    val state: PendingMessageState,
    internal val replyAttempt: PendingReplyAttempt?,
    internal val newMessage: PreparedNewWhatsAppMessage? = null,
    val confirmationAttempts: Int = 0,
)

sealed interface WhatsAppVoiceOutcome {
    data object NotHandled : WhatsAppVoiceOutcome
    data class Prompt(val speech: String) : WhatsAppVoiceOutcome
    data class Completed(val speech: String) : WhatsAppVoiceOutcome
    data class RetryConfirmation(val speech: String) : WhatsAppVoiceOutcome
    data class NewMessageConfirmed(
        val prepared: PreparedNewWhatsAppMessage,
        val nonce: String,
        val speech: String = "Listo, te lo preparé en WhatsApp.",
    ) : WhatsAppVoiceOutcome
}

class WhatsAppVoiceSession(
    private val conversations: () -> List<RecentConversation> = MessagingStore.conversations::conversations,
    private val match: (String) -> ConversationMatch = MessagingStore.conversations::messagesFor,
    private val replyController: NotificationReplyController = NotificationReplyServices.controller,
    private val now: () -> Long = System::currentTimeMillis,
    private val ttlMillis: Long = 90_000L,
    private val contextTtlMillis: Long = 180_000L,
) {
    private val lock = Any()
    private var pending: PendingMessage? = null
    private var context: ConversationContext? = null

    val pendingMessage: PendingMessage? get() = synchronized(lock) {
        if (pending?.expiresAt?.let { it <= now() } == true) pending = null
        expireContextLocked()
        pending
    }

    fun handle(
        text: String,
        newMessages: NewWhatsAppMessageController? = null,
    ): WhatsAppVoiceOutcome = synchronized(lock) {
        if (pending?.expiresAt?.let { it <= now() } == true) {
            pending = null
            return@synchronized WhatsAppVoiceOutcome.Completed("La respuesta pendiente expiró.")
        }
        expireContextLocked()
        if (pending?.state == PendingMessageState.AWAITING_CONFIRMATION) return@synchronized confirmLocked(text)
        when (val command = WhatsAppVoiceCommandParser.parse(text)) {
            null -> WhatsAppVoiceOutcome.NotHandled
            is WhatsAppVoiceCommand.Reply -> prepareReplyLocked(command)
            is WhatsAppVoiceCommand.NewMessage -> prepareNewMessageLocked(command, newMessages)
            is WhatsAppVoiceCommand.ReadConversation -> readConversationLocked(command.target)
            WhatsAppVoiceCommand.ReadRecent -> readRecentLocked()
        }
    }

    private fun prepareNewMessageLocked(
        command: WhatsAppVoiceCommand.NewMessage,
        controller: NewWhatsAppMessageController?,
    ): WhatsAppVoiceOutcome {
        if (controller == null) return WhatsAppVoiceOutcome.Completed("No puedo preparar WhatsApp en este momento.")
        return when (val result = controller.prepare(command.target, command.preferredLabel, command.message)) {
            is NewWhatsAppPreparation.Error -> WhatsAppVoiceOutcome.Completed(result.speech)
            is NewWhatsAppPreparation.Ready -> {
                val timestamp = now()
                val prepared = result.message
                pending = PendingMessage(
                    UUID.randomUUID().toString(), "new:${prepared.phoneDigits}", "new", prepared.recipient,
                    prepared.message, timestamp, timestamp + ttlMillis,
                    PendingMessageState.AWAITING_CONFIRMATION, null, prepared,
                )
                WhatsAppVoiceOutcome.Prompt(
                    "Voy a preparar un WhatsApp para ${prepared.recipient}: ${prepared.message}. ¿Continuar?",
                )
            }
        }
    }

    fun cancel() = synchronized(lock) {
        pending = pending?.copy(state = PendingMessageState.CANCELED)
        pending = null
    }

    fun clearContext() = synchronized(lock) {
        context = null
    }

    private fun prepareReplyLocked(command: WhatsAppVoiceCommand.Reply): WhatsAppVoiceOutcome {
        val conversation = if (command.target != null) {
            when (val result = match(command.target)) {
                is ConversationMatch.Found -> result.conversation
                is ConversationMatch.Ambiguous -> return WhatsAppVoiceOutcome.Completed("Encontré más de una conversación. ¿Con quién quieres responder?")
                ConversationMatch.NotFound -> return WhatsAppVoiceOutcome.Completed("No encontré una conversación activa con ${command.target}.")
            }
        } else {
            val validContext = context?.takeIf { it.expiresAt > now() }
                ?: return WhatsAppVoiceOutcome.Completed("¿A quién quieres responderle?")
            conversations().singleOrNull {
                it.id == validContext.conversationId && it.activeNotificationKey == validContext.notificationKey
            } ?: return WhatsAppVoiceOutcome.Completed("¿A quién quieres responderle?")
        }
        val prepared = replyController.prepare(conversation.id, command.message)
        val attempt = prepared.attempt ?: return WhatsAppVoiceOutcome.Completed(prepared.message)
        val timestamp = now()
        val recipient = conversation.title ?: "la conversación"
        pending = PendingMessage(
            UUID.randomUUID().toString(), conversation.id, attempt.notificationKey, recipient,
            command.message, timestamp, timestamp + ttlMillis,
            PendingMessageState.AWAITING_CONFIRMATION, attempt,
        )
        context = ConversationContext(conversation.id, attempt.notificationKey, timestamp + contextTtlMillis)
        return WhatsAppVoiceOutcome.Prompt("Voy a responderle a $recipient: ${command.message}. ¿Lo envío?")
    }

    private fun confirmLocked(text: String): WhatsAppVoiceOutcome {
        val current = pending ?: return WhatsAppVoiceOutcome.Completed("La respuesta pendiente ya no está disponible.")
        if (current.expiresAt <= now()) {
            pending = null
            return WhatsAppVoiceOutcome.Completed("La respuesta pendiente expiró.")
        }
        return when (WhatsAppVoiceCommandParser.confirmation(text)) {
            VoiceConfirmation.NEGATIVE -> {
                pending = null
                WhatsAppVoiceOutcome.Completed("Cancelado")
            }
            VoiceConfirmation.UNKNOWN -> {
                val attempts = current.confirmationAttempts + 1
                if (attempts >= 2) {
                    pending = null
                    WhatsAppVoiceOutcome.Completed("Cancelado porque no pude confirmar.")
                } else {
                    pending = current.copy(confirmationAttempts = attempts)
                    WhatsAppVoiceOutcome.RetryConfirmation("No entendí la confirmación. ¿Lo envío?")
                }
            }
            VoiceConfirmation.POSITIVE -> {
                pending = current.copy(state = PendingMessageState.SENDING)
                current.newMessage?.let { prepared ->
                    pending = current.copy(state = PendingMessageState.SENT)
                    pending = null
                    return WhatsAppVoiceOutcome.NewMessageConfirmed(prepared, current.id)
                }
                val replyAttempt = current.replyAttempt
                    ?: return WhatsAppVoiceOutcome.Completed("Ya no puedo preparar ese mensaje.")
                val result = replyController.send(replyAttempt)
                pending = current.copy(state = if (result.code == ReplyResultCode.SUCCESS) PendingMessageState.SENT else PendingMessageState.FAILED)
                val speech = if (result.code == ReplyResultCode.SUCCESS) "Listo" else "Ya no puedo responder a esa conversación."
                pending = null
                WhatsAppVoiceOutcome.Completed(speech)
            }
        }
    }

    private fun readConversationLocked(target: String): WhatsAppVoiceOutcome = when (val result = match(target)) {
        is ConversationMatch.Ambiguous -> WhatsAppVoiceOutcome.Completed("Encontré más de una conversación.")
        ConversationMatch.NotFound -> WhatsAppVoiceOutcome.Completed("No encontré mensajes recientes de $target.")
        is ConversationMatch.Found -> {
            val message = result.conversation.messages.maxByOrNull { it.timestamp }
                ?: return WhatsAppVoiceOutcome.Completed("No encontré mensajes recientes de $target.")
            val timestamp = now()
            result.conversation.activeNotificationKey?.let {
                context = ConversationContext(result.conversation.id, it, timestamp + contextTtlMillis)
            }
            WhatsAppVoiceOutcome.Completed("${result.conversation.title ?: target} escribió: ${message.text}.")
        }
    }

    private fun readRecentLocked(): WhatsAppVoiceOutcome {
        val recent = conversations().flatMap { conversation ->
            conversation.messages.take(1).map { conversation to it }
        }.sortedByDescending { it.second.timestamp }.take(3)
        if (recent.isEmpty()) return WhatsAppVoiceOutcome.Completed("No encontré mensajes recientes.")
        return WhatsAppVoiceOutcome.Completed(recent.joinToString(" ") { (conversation, message) ->
            "${conversation.title ?: "Una conversación"} escribió: ${message.text}."
        })
    }

    private fun expireContextLocked() {
        if (context?.expiresAt?.let { it <= now() } == true) context = null
    }

    private data class ConversationContext(val conversationId: String, val notificationKey: String, val expiresAt: Long)
}

object WhatsAppVoiceServices {
    val session = WhatsAppVoiceSession()
}
