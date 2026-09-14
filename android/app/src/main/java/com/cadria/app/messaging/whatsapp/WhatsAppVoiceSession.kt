package com.cadria.app.messaging.whatsapp

import com.cadria.app.messaging.ConversationMatch
import com.cadria.app.messaging.MessagingStore
import com.cadria.app.messaging.RecentConversation
import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.notifications.NotificationAccessStatus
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
    private val generalContext: ConversationContextStore = ConversationContextStore(),
    private val notificationAccessAvailable: () -> Boolean = { true },
    private val targetProblem: (String) -> String? = { null },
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
        if (com.cadria.app.messaging.smartreply.SmartReplyController.isSmartReplyCommand(
                text, generalContext.current()?.currentDomain == com.cadria.app.conversation.InteractionDomain.SMART_REPLIES,
            )
        ) {
            return@synchronized WhatsAppVoiceOutcome.NotHandled
        }
        if (pending?.expiresAt?.let { it <= now() } == true) {
            pending = null
            return@synchronized WhatsAppVoiceOutcome.Completed("La respuesta pendiente expiró.")
        }
        expireContextLocked()
        if (pending?.state == PendingMessageState.AWAITING_CONFIRMATION) return@synchronized confirmLocked(text)
        val command = WhatsAppVoiceCommandParser.parse(text)
        val target = when (command) {
            is WhatsAppVoiceCommand.ReadConversation -> command.target
            is WhatsAppVoiceCommand.NewMessage -> command.target
            is WhatsAppVoiceCommand.Reply -> command.target
            is WhatsAppVoiceCommand.OpenConversation -> command.target
            else -> null
        }
        target?.let { targetProblem(it) }?.let { return@synchronized WhatsAppVoiceOutcome.Completed(it) }
        when (command) {
            null -> WhatsAppVoiceOutcome.NotHandled
            is WhatsAppVoiceCommand.Reply -> prepareReplyLocked(command, newMessages)
            is WhatsAppVoiceCommand.NewMessage -> prepareNewMessageLocked(command, newMessages)
            is WhatsAppVoiceCommand.NewMessageToReference -> prepareReferencedMessageLocked(command, newMessages)
            is WhatsAppVoiceCommand.OpenConversation -> openConversationLocked(command.target, newMessages)
            is WhatsAppVoiceCommand.ReadConversation -> readConversationLocked(command.target)
            WhatsAppVoiceCommand.ReadRecent -> readRecentLocked()
            WhatsAppVoiceCommand.ListRecentSenders -> listRecentSendersLocked()
            WhatsAppVoiceCommand.Summary -> summaryLocked()
            WhatsAppVoiceCommand.Count -> countLocked()
            WhatsAppVoiceCommand.Important -> importantLocked()
            WhatsAppVoiceCommand.MissedCalls -> WhatsAppVoiceOutcome.Completed(
                "No tengo información fiable sobre llamadas perdidas disponible.",
            )
        }
    }

    fun prepareSuggestedReply(
        conversationId: String,
        message: String,
        newMessages: NewWhatsAppMessageController?,
    ): WhatsAppVoiceOutcome = synchronized(lock) {
        val conversation = conversations().singleOrNull { it.id == conversationId }
            ?: return@synchronized WhatsAppVoiceOutcome.Completed("La conversación ya no está disponible.")
        val prepared = replyController.prepare(conversation.id, message)
        val attempt = prepared.attempt
        if (attempt == null) {
            return@synchronized prepareNewMessageLocked(
                WhatsAppVoiceCommand.NewMessage(conversation.title ?: "la conversación", null, message),
                newMessages,
            )
        }
        val timestamp = now()
        val recipient = conversation.title ?: "la conversación"
        pending = PendingMessage(
            UUID.randomUUID().toString(), conversation.id, attempt.notificationKey, recipient,
            message, timestamp, timestamp + ttlMillis,
            PendingMessageState.AWAITING_CONFIRMATION, attempt,
        )
        context = ConversationContext(conversation.id, attempt.notificationKey, timestamp + contextTtlMillis)
        WhatsAppVoiceOutcome.Prompt("Voy a responderle a $recipient: $message. ¿Lo envío?")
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

    private fun prepareReferencedMessageLocked(
        command: WhatsAppVoiceCommand.NewMessageToReference,
        controller: NewWhatsAppMessageController?,
    ): WhatsAppVoiceOutcome {
        if (controller == null) return WhatsAppVoiceOutcome.Completed("No puedo preparar WhatsApp en este momento.")
        val current = generalContext.current()
        val selected = current?.selectedContact
            ?: return WhatsAppVoiceOutcome.Completed("¿A quién quieres enviarle el WhatsApp?")
        val phone = current.selectedPhone ?: selected.phones.singleOrNull()
            ?: return WhatsAppVoiceOutcome.Completed("${selected.displayName} tiene varios números. ¿Cuál quieres usar?")
        return when (val result = controller.prepareResolved(selected, phone, command.message)) {
            is NewWhatsAppPreparation.Error -> WhatsAppVoiceOutcome.Completed(result.speech)
            is NewWhatsAppPreparation.Ready -> {
                val timestamp = now()
                val prepared = result.message
                pending = PendingMessage(
                    UUID.randomUUID().toString(), "new:${prepared.phoneDigits}", "new", prepared.recipient,
                    prepared.message, timestamp, timestamp + ttlMillis,
                    PendingMessageState.AWAITING_CONFIRMATION, null, prepared,
                )
                WhatsAppVoiceOutcome.Prompt("Voy a preparar un WhatsApp para ${prepared.recipient}: ${prepared.message}. ¿Continuar?")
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

    private fun prepareReplyLocked(
        command: WhatsAppVoiceCommand.Reply,
        newMessages: NewWhatsAppMessageController?,
    ): WhatsAppVoiceOutcome {
        if (command.target != null && ordinalIndex(ContactNormalizer.normalize(command.target)) != null &&
            generalContext.current()?.recentConversationIds.isNullOrEmpty()
        ) return WhatsAppVoiceOutcome.Completed("¿A cuál conversación te refieres?")
        val conversation = if (command.target != null) {
            when (val result = resolveConversationLocked(command.target)) {
                is ConversationMatch.Found -> result.conversation
                is ConversationMatch.Ambiguous -> return WhatsAppVoiceOutcome.Completed("Encontré más de una conversación. ¿Con quién quieres responder?")
                ConversationMatch.NotFound -> return prepareNewMessageLocked(
                    WhatsAppVoiceCommand.NewMessage(command.target, null, command.message),
                    newMessages,
                )
            }
        } else {
            val validContext = context?.takeIf { it.expiresAt > now() }
                ?: return WhatsAppVoiceOutcome.Completed("¿A quién quieres responderle?")
            conversations().singleOrNull {
                it.id == validContext.conversationId && it.activeNotificationKey == validContext.notificationKey
            } ?: return WhatsAppVoiceOutcome.Completed("¿A quién quieres responderle?")
        }
        val prepared = replyController.prepare(conversation.id, command.message)
        val attempt = prepared.attempt ?: return if (command.target != null) {
            prepareNewMessageLocked(
                WhatsAppVoiceCommand.NewMessage(command.target, null, command.message),
                newMessages,
            )
        } else WhatsAppVoiceOutcome.Completed(prepared.message)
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

    private fun openConversationLocked(
        target: String,
        controller: NewWhatsAppMessageController?,
    ): WhatsAppVoiceOutcome {
        if (controller == null) return WhatsAppVoiceOutcome.Completed("No puedo abrir WhatsApp en este momento.")
        return when (val result = controller.prepareConversation(target)) {
            is NewWhatsAppPreparation.Error -> WhatsAppVoiceOutcome.Completed(result.speech)
            is NewWhatsAppPreparation.Ready -> WhatsAppVoiceOutcome.NewMessageConfirmed(
                prepared = result.message,
                nonce = UUID.randomUUID().toString(),
                speech = "Abriendo WhatsApp con ${result.message.recipient}.",
            )
        }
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

    private fun readConversationLocked(target: String): WhatsAppVoiceOutcome {
        unavailableLocked()?.let { return it }
        if (ordinalIndex(ContactNormalizer.normalize(target)) != null &&
            generalContext.current()?.recentConversationIds.isNullOrEmpty()
        ) return WhatsAppVoiceOutcome.Completed("¿A cuál conversación te refieres?")
        return when (val result = resolveConversationLocked(target)) {
        is ConversationMatch.Ambiguous -> WhatsAppVoiceOutcome.Completed("Encontré más de una conversación. ¿De quién quieres que lea los mensajes?")
        ConversationMatch.NotFound -> WhatsAppVoiceOutcome.Completed(
            if (conversations().isEmpty()) NO_RECENT_MESSAGES else "No encontré mensajes recientes de $target.",
        )
        is ConversationMatch.Found -> {
            val messages = result.conversation.messages.sortedByDescending { it.timestamp }.take(3).reversed()
            if (messages.isEmpty()) return WhatsAppVoiceOutcome.Completed(NO_RECENT_MESSAGES)
            val timestamp = now()
            result.conversation.activeNotificationKey?.let {
                context = ConversationContext(result.conversation.id, it, timestamp + contextTtlMillis)
            }
            generalContext.rememberPerson(result.conversation.title ?: target)
            generalContext.selectConversation(result.conversation.id, result.conversation.title ?: target, "READ_MESSAGES")
            val remaining = (result.conversation.messages.size - messages.size).coerceAtLeast(0)
            val suffix = when (remaining) {
                0 -> ""
                1 -> " Tienes otro mensaje de ${result.conversation.title ?: target}."
                else -> " Tienes otros $remaining mensajes de ${result.conversation.title ?: target}."
            }
            WhatsAppVoiceOutcome.Completed(
                "${result.conversation.title ?: target} te escribió: ${messages.joinToString(" ") { safeText(it.text) }}.$suffix",
            )
        }
        }
    }

    private fun readRecentLocked(): WhatsAppVoiceOutcome {
        unavailableLocked()?.let { return it }
        val recent = conversations().flatMap { conversation ->
            conversation.messages.take(1).map { conversation to it }
        }.sortedByDescending { it.second.timestamp }.take(5)
        if (recent.isEmpty()) return WhatsAppVoiceOutcome.Completed(NO_RECENT_MESSAGES)
        generalContext.rememberConversations(recent.map { it.first.id }, "READ_RECENT_MESSAGES")
        return WhatsAppVoiceOutcome.Completed(recent.joinToString(" ") { (conversation, message) ->
            "${conversation.title ?: "Una conversación"}: ${safeGeneralText(message.text)}."
        })
    }

    private fun listRecentSendersLocked(): WhatsAppVoiceOutcome {
        unavailableLocked()?.let { return it }
        val recent = conversations()
            .filter { it.messages.isNotEmpty() }
            .sortedByDescending { it.lastUpdated }
            .distinctBy { ContactNormalizer.normalize(it.title.orEmpty()) }
        if (recent.isEmpty()) return WhatsAppVoiceOutcome.Completed(NO_RECENT_MESSAGES)
        generalContext.rememberConversations(recent.take(5).map { it.id }, "LIST_RECENT_SENDERS")
        val senders = recent.take(5).map { it.title?.trim()?.takeIf(String::isNotEmpty) ?: "una conversación" }
        val names = when (senders.size) {
            1 -> senders.single()
            2 -> senders.joinToString(" y ")
            else -> senders.dropLast(1).joinToString(", ") + " y " + senders.last()
        }
        val remaining = (recent.size - senders.size).coerceAtLeast(0)
        val suffix = if (remaining > 0) " También tienes mensajes de otras $remaining personas." else ""
        return WhatsAppVoiceOutcome.Completed(if (senders.size == 1) "Te escribió $names.$suffix" else "Te escribieron $names.$suffix")
    }

    private fun summaryLocked(): WhatsAppVoiceOutcome {
        unavailableLocked()?.let { return it }
        val recent = conversations().filter { it.messages.isNotEmpty() }.sortedByDescending { it.lastUpdated }
        if (recent.isEmpty()) return WhatsAppVoiceOutcome.Completed(NO_RECENT_MESSAGES)
        val count = recent.sumOf { it.messages.size }
        val people = recent.take(5).joinToString(", ") { it.title ?: "una conversación" }
        generalContext.rememberConversations(recent.take(5).map { it.id }, "MESSAGE_SUMMARY")
        return WhatsAppVoiceOutcome.Completed("Tienes $count mensajes recientes de ${recent.size} conversaciones: $people.")
    }

    private fun countLocked(): WhatsAppVoiceOutcome {
        unavailableLocked()?.let { return it }
        val recent = conversations().filter { it.messages.isNotEmpty() }
        if (recent.isEmpty()) return WhatsAppVoiceOutcome.Completed(NO_RECENT_MESSAGES)
        return WhatsAppVoiceOutcome.Completed("Tienes ${recent.sumOf { it.messages.size }} mensajes recientes en ${recent.size} conversaciones.")
    }

    private fun importantLocked(): WhatsAppVoiceOutcome {
        unavailableLocked()?.let { return it }
        val recent = conversations().filter { it.messages.isNotEmpty() }
        if (recent.isEmpty()) return WhatsAppVoiceOutcome.Completed(NO_RECENT_MESSAGES)
        return WhatsAppVoiceOutcome.Completed(
            "No puedo determinar con seguridad cuáles son importantes, pero tienes ${recent.sumOf { it.messages.size }} mensajes de ${recent.size} conversaciones.",
        )
    }

    private fun resolveConversationLocked(target: String): ConversationMatch {
        val normalized = ContactNormalizer.normalize(target)
        val contextualId = contextualConversationId(normalized)
        if (contextualId != null) {
            val conversation = conversations().singleOrNull { it.id == contextualId }
                ?: return ConversationMatch.NotFound
            return ConversationMatch.Found(conversation)
        }
        if (normalized in CONTEXT_REFERENCES) return ConversationMatch.NotFound
        val ordinal = ordinalIndex(normalized)
        if (ordinal == null) return match(target)
        val ids = generalContext.current()?.recentConversationIds.orEmpty()
        if (ordinal !in ids.indices) return ConversationMatch.NotFound
        val conversation = conversations().singleOrNull { it.id == ids[ordinal] } ?: return ConversationMatch.NotFound
        return ConversationMatch.Found(conversation)
    }

    private fun contextualConversationId(value: String): String? {
        val current = generalContext.current() ?: return null
        if (value in setOf("esa", "ese", "a esa", "a ese")) return current.selectedConversationId
        val selected = current.selectedConversationId ?: return null
        val ids = current.recentConversationIds
        if (value in setOf("la otra", "el otro", "a la otra", "al otro") && ids.size == 2) {
            return ids.singleOrNull { it != selected }
        }
        if (value in setOf("la anterior", "el anterior", "a la anterior", "al anterior")) {
            val index = ids.indexOf(selected)
            return ids.getOrNull(index - 1)
        }
        return null
    }

    private fun ordinalIndex(value: String): Int? = when (value) {
        "el primero", "la primera", "al primero", "a la primera", "primero", "primera" -> 0
        "el segundo", "la segunda", "al segundo", "a la segunda", "segundo", "segunda" -> 1
        "el tercero", "la tercera", "al tercero", "a la tercera", "tercero", "tercera" -> 2
        "el ultimo", "la ultima", "al ultimo", "a la ultima", "ultimo", "ultima" ->
            generalContext.current()?.recentConversationIds?.lastIndex
        else -> null
    }

    private fun unavailableLocked(): WhatsAppVoiceOutcome.Completed? =
        if (conversations().isEmpty() && !notificationAccessAvailable()) {
            WhatsAppVoiceOutcome.Completed("CadrIA necesita acceso a notificaciones para decirte quién te escribió.")
        } else null

    private fun safeGeneralText(text: String): String {
        val otp = Regex("(?:codigo|code|otp|verificacion).{0,20}\\b\\d{4,8}\\b", RegexOption.IGNORE_CASE)
        return if (otp.containsMatchIn(text)) "Tienes un mensaje de verificación" else safeText(text)
    }

    private fun safeText(text: String): String = text
        .replace(Regex("https?://\\S+", RegexOption.IGNORE_CASE), "un enlace")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(MAX_SPOKEN_MESSAGE_CHARS)

    private fun expireContextLocked() {
        if (context?.expiresAt?.let { it <= now() } == true) context = null
    }

    private data class ConversationContext(val conversationId: String, val notificationKey: String, val expiresAt: Long)

    private companion object {
        const val NO_RECENT_MESSAGES = "No tengo mensajes recientes disponibles."
        const val MAX_SPOKEN_MESSAGE_CHARS = 240
        val CONTEXT_REFERENCES = setOf(
            "esa", "ese", "a esa", "a ese", "la otra", "el otro", "a la otra", "al otro",
            "la anterior", "el anterior", "a la anterior", "al anterior",
        )
    }
}

object WhatsAppVoiceServices {
    @Volatile private var aliasMatcher: ((String) -> ConversationMatch)? = null
    @Volatile private var aliasProblem: ((String) -> String?)? = null
    fun configureAliases(context: android.content.Context) {
        NotificationAccessStatus.requestReconnectIfNeeded(context)
        val store = com.cadria.app.personalization.AndroidPersonalizationStore.get(context)
        val contacts = com.cadria.app.contacts.AndroidContactRepository(context)
        aliasProblem = { query ->
            if (store.alias(query) == null) null else when (val result = contacts.search(query)) {
                com.cadria.app.contacts.ContactSearchResult.PermissionRequired -> "Necesito permiso para acceder a tus contactos."
                is com.cadria.app.contacts.ContactSearchResult.Found -> if (result.contacts.size == 1) null else "El contacto asociado al alias ya no está disponible."
            }
        }
        aliasMatcher = { query ->
            if (store.alias(query) == null) MessagingStore.conversations.messagesFor(query)
            else when (val result = contacts.search(query)) {
                com.cadria.app.contacts.ContactSearchResult.PermissionRequired -> ConversationMatch.NotFound
                is com.cadria.app.contacts.ContactSearchResult.Found -> result.contacts.singleOrNull()?.let {
                    MessagingStore.conversations.messagesFor(it.displayName)
                } ?: ConversationMatch.NotFound
            }
        }
    }
    val session = WhatsAppVoiceSession(
        targetProblem = { query -> aliasProblem?.invoke(query) },
        match = { query -> aliasMatcher?.invoke(query) ?: MessagingStore.conversations.messagesFor(query) },
        generalContext = ConversationContextServices.store,
        notificationAccessAvailable = NotificationAccessStatus::isConnected,
    )

    fun resolveConversation(query: String): ConversationMatch =
        aliasMatcher?.invoke(query) ?: MessagingStore.conversations.messagesFor(query)
}
