package com.cadria.app.messaging.smartreply

import com.cadria.app.contacts.ContactNormalizer
import com.cadria.app.conversation.ContextEntity
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.conversation.InteractionDomain
import com.cadria.app.messaging.ConversationMatch
import com.cadria.app.messaging.MessagingStore
import com.cadria.app.messaging.RecentConversation
import com.cadria.app.network.BackendClient
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction
import com.cadria.app.network.SmartReplySuggestion
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceServices

class SmartReplyController(
    private val context: ConversationContextStore = ConversationContextServices.store,
    private val conversations: () -> List<RecentConversation> = MessagingStore.conversations::conversations,
    private val resolve: (String) -> ConversationMatch = WhatsAppVoiceServices::resolveConversation,
    private val generate: suspend (String) -> Result<List<SmartReplySuggestion>> = BackendClient::generateSmartReplies,
) {
    private var awaitingConversationSelection = false

    suspend fun handle(input: String): ChatResponse? {
        val normalized = ContactNormalizer.normalize(input)
        parseRequest(normalized)?.let { request -> return suggest((request as? ReplyRequest.Target)?.value) }
        if (awaitingConversationSelection) {
            ordinalIndex(normalized.substringAfterLast(" "), context.current()?.recentConversationIds?.size ?: 0)?.let { index ->
                val id = context.current()?.recentConversationIds?.getOrNull(index)
                    ?: return ChatResponse("No existe esa conversación.")
                val conversation = conversations().singleOrNull { it.id == id }
                    ?: return ChatResponse("Esa conversación ya no está disponible.")
                awaitingConversationSelection = false
                return suggestForConversation(conversation)
            }
        }
        if (context.current()?.currentDomain != InteractionDomain.SMART_REPLIES) return null

        parseSendReference(normalized)?.let { reference ->
            val suggestion = resolveSuggestion(reference) ?: return ChatResponse("¿Cuál respuesta quieres usar?")
            val conversationId = suggestion.detail ?: return ChatResponse("La conversación ya no está disponible.")
            return ChatResponse(
                "Preparando la respuesta.",
                DeviceAction("PREPARE_SMART_REPLY", query = conversationId, text = suggestion.label),
                awaitingFollowUp = true,
            )
        }
        parseSelectionReference(normalized)?.let { reference ->
            val suggestion = resolveSuggestion(reference) ?: return ChatResponse("No existe esa opción.")
            return ChatResponse("Seleccionaste: ${suggestion.label}")
        }
        return null
    }

    private suspend fun suggest(target: String?): ChatResponse {
        val conversation = resolveTarget(target)
        if (conversation == null) {
            if (target == null && context.current()?.recentConversationIds?.isNotEmpty() == true) awaitingConversationSelection = true
            return ChatResponse(if (target == null) "¿De cuál conversación quieres que sugiera respuestas?" else "No encontré un mensaje reciente de esa conversación.")
        }
        return suggestForConversation(conversation)
    }

    private suspend fun suggestForConversation(conversation: RecentConversation): ChatResponse {
        val message = conversation.messages.maxByOrNull { it.timestamp }
            ?: return ChatResponse("No encontré un mensaje reciente de esa conversación.")
        val suggestions = generate(message.text).getOrElse {
            return ChatResponse("No pude generar respuestas en este momento.")
        }.take(3)
        if (suggestions.isEmpty()) return ChatResponse("No pude generar respuestas útiles para ese mensaje.")
        context.rememberEntities(InteractionDomain.SMART_REPLIES, suggestions.map {
            ContextEntity(it.id, it.text, conversation.id, "SMART_REPLY")
        })
        return ChatResponse("Podrías responder: " + suggestions.mapIndexed { index, item -> "${index + 1}. ${item.text}" }.joinToString(" "))
    }

    private fun resolveTarget(target: String?): RecentConversation? {
        if (!target.isNullOrBlank()) return (resolve(target) as? ConversationMatch.Found)?.conversation
        val selectedId = context.current()?.selectedConversationId
        if (selectedId != null) conversations().singleOrNull { it.id == selectedId }?.let { return it }
        return conversations().singleOrNull()
    }

    private fun resolveSuggestion(reference: String): ContextEntity? {
        val current = context.current() ?: return null
        if (reference == "selected") return current.selectedEntity
        val index = ordinalIndex(reference, current.recentEntities.size) ?: return null
        return context.selectEntity(index)
    }

    companion object {
        fun isSmartReplyCommand(input: String, active: Boolean): Boolean {
            val text = ContactNormalizer.normalize(input)
            return parseRequest(text) != null || (active && (parseSendReference(text) != null || parseSelectionReference(text) != null))
        }

        private sealed interface ReplyRequest { data object Current : ReplyRequest; data class Target(val value: String) : ReplyRequest }

        private fun parseRequest(value: String): ReplyRequest? {
            if (value in setOf("que le respondo", "que puedo responderle", "dame respuestas para contestarle", "recomiendame una respuesta", "dame opciones para responder", "como le puedo contestar", "propon respuestas", "que le digo", "dame tres respuestas")) return ReplyRequest.Current
            val match = Regex("(?:dame respuestas para|que (?:le )?puedo responder(?:le)? a|como le puedo contestar a) (.+)").matchEntire(value)
            return match?.groupValues?.get(1)?.let(ReplyRequest::Target)
        }

        private fun parseSendReference(value: String): String? = when {
            value in setOf("envia esa", "responde con esa") -> "selected"
            Regex("(?:envia|responde con) (?:la |el )?(primera|primero|segunda|segundo|tercera|tercero|ultima|ultimo)").matches(value) -> value.substringAfterLast(" ")
            else -> null
        }

        private fun parseSelectionReference(value: String): String? = when {
            value in setOf("usa esa", "quiero esa", "esa esta bien") -> "selected"
            Regex("(?:(?:usa|quiero) )?(?:la |el )?(primera|primero|segunda|segundo|tercera|tercero|ultima|ultimo)").matches(value) -> value.substringAfterLast(" ")
            else -> null
        }

        private fun ordinalIndex(value: String, size: Int): Int? = when (value) {
            "primera", "primero" -> 0
            "segunda", "segundo" -> 1
            "tercera", "tercero" -> 2
            "ultima", "ultimo" -> size - 1
            else -> null
        }
    }
}
