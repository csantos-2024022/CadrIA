package com.cadria.app.messaging.whatsapp

import com.cadria.app.contacts.ContactNormalizer

sealed interface WhatsAppVoiceCommand {
    data class Reply(val target: String?, val message: String) : WhatsAppVoiceCommand
    data class NewMessage(val target: String, val preferredLabel: String?, val message: String) : WhatsAppVoiceCommand
    data class NewMessageToReference(val message: String) : WhatsAppVoiceCommand
    data class OpenConversation(val target: String) : WhatsAppVoiceCommand
    data class ReadConversation(val target: String) : WhatsAppVoiceCommand
    data object ReadRecent : WhatsAppVoiceCommand
    data object ListRecentSenders : WhatsAppVoiceCommand
    data object Summary : WhatsAppVoiceCommand
    data object Count : WhatsAppVoiceCommand
    data object Important : WhatsAppVoiceCommand
    data object MissedCalls : WhatsAppVoiceCommand
}

enum class VoiceConfirmation { POSITIVE, NEGATIVE, UNKNOWN }

object WhatsAppVoiceCommandParser {
    private val verb = "(?:resp[oó]ndele|responde|cont[eé]stale|contesta)"
    private val explicitReply = Regex("^\\s*$verb\\s+(?:a\\s+)?(.+?)\\s+que\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
    private val contextualReply = Regex("^\\s*$verb\\s+que\\s+(.+?)\\s*$", RegexOption.IGNORE_CASE)
    private val simpleNewMessage = Regex(
        "^\\s*(?:dile|escr[ií]bele|av[ií]sale|m[aá]ndale|env[ií]ale)\\s+a\\s+(.+?)(?:\\s+al\\s+(celular|m[oó]vil|trabajo|casa))?\\s+que\\s+(.+?)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val explicitNewMessage = Regex(
        "^\\s*(?:m[aá]ndale|env[ií]ale|manda|env[ií]a)\\s+(?:un\\s+)?(?:mensaje|whatsapp)\\s+a\\s+(.+?)(?:\\s+al\\s+(celular|m[oó]vil|trabajo|casa))?\\s+(?:diciendo\\s+que|que)\\s+(.+?)\\s*$",
        RegexOption.IGNORE_CASE,
    )
    private val referencedNewMessage = Regex(
        "^\\s*(?:mejor\\s+)?(?:m[aá]ndale|env[ií]ale|escr[ií]bele)\\s+(?:un\\s+)?(?:mensaje|whatsapp)?\\s*(?:diciendo\\s+que|que)\\s+(.+?)\\s*[.!?]*$",
        RegexOption.IGNORE_CASE,
    )
    private val openConversation = Regex(
        "^\\s*(?:abre\\s+whatsapp\\s+con|escr[ií]bele\\s+a)\\s+(.+?)\\s*[.!?]*$",
        RegexOption.IGNORE_CASE,
    )
    private val readConversation = Regex("^(?:que (?:me )?(?:escribio|dijo)|que mensaje (?:mando|envio)|lee (?:el )?mensaje de|(?:tengo|hay)(?: algo| mensajes?(?: nuevos?)?)? de) (.+)$")
    private val readRecent = setOf(
        "lee mis ultimos mensajes",
        "leeme mis ultimos mensajes",
        "lee mis mensajes recientes",
        "leeme mis mensajes recientes",
        "lee mis mensajes",
        "leeme mis mensajes",
        "leeme los mensajes de whatsapp",
        "lee los mensajes de whatsapp",
        "que mensajes tengo",
    )
    private val listRecentSenders = setOf(
        "quien me escribio",
        "quien me mando mensaje",
        "quien me mando un mensaje",
        "tengo mensajes nuevos",
        "tengo mensajes",
        "quien me ha escrito",
        "quien me escribio por whatsapp",
        "tengo mensajes de whatsapp",
    )

    fun parse(text: String): WhatsAppVoiceCommand? {
        explicitReply.matchEntire(text)?.let {
            val target = it.groupValues[1].trim()
            val message = it.groupValues[2].trim()
            if (target.isNotEmpty() && message.isNotEmpty()) return WhatsAppVoiceCommand.Reply(target, message)
        }
        contextualReply.matchEntire(text)?.let {
            val message = it.groupValues[1].trim()
            if (message.isNotEmpty()) return WhatsAppVoiceCommand.Reply(null, message)
        }
        referencedNewMessage.matchEntire(text)?.let {
            val message = it.groupValues[1].trim()
            if (message.isNotEmpty()) return WhatsAppVoiceCommand.NewMessageToReference(message)
        }
        (explicitNewMessage.matchEntire(text) ?: simpleNewMessage.matchEntire(text))?.let {
            val target = it.groupValues[1].trim()
            val label = it.groupValues[2].trim().takeIf(String::isNotEmpty)
            val message = it.groupValues[3].trim()
            if (target.isNotEmpty() && message.isNotEmpty()) {
                return WhatsAppVoiceCommand.NewMessage(target, label, message)
            }
        }
        openConversation.matchEntire(text)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotEmpty()) return WhatsAppVoiceCommand.OpenConversation(target)
        }
        val normalized = ContactNormalizer.normalize(text)
        readConversation.matchEntire(normalized)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotEmpty()) return WhatsAppVoiceCommand.ReadConversation(target)
        }
        if (normalized in readRecent) return WhatsAppVoiceCommand.ReadRecent
        if (normalized in listRecentSenders) return WhatsAppVoiceCommand.ListRecentSenders
        if (normalized in setOf("que me perdi", "resumen de mensajes")) return WhatsAppVoiceCommand.Summary
        if (normalized in setOf("cuantos mensajes tengo", "cuantos mensajes nuevos tengo")) return WhatsAppVoiceCommand.Count
        if (normalized in setOf("tengo algo importante", "hay algo importante")) return WhatsAppVoiceCommand.Important
        if (normalized in setOf("tengo llamadas perdidas", "quien me llamo")) return WhatsAppVoiceCommand.MissedCalls
        return null
    }

    fun confirmation(text: String): VoiceConfirmation {
        val normalized = ContactNormalizer.normalize(text)
        return when (normalized) {
            "si", "si envialo", "envialo", "manda", "mandalo", "confirmar", "confirmo", "dale", "hazlo" -> VoiceConfirmation.POSITIVE
            "no", "cancela", "cancelar", "no lo envies", "mejor no", "dejalo", "olvidalo" -> VoiceConfirmation.NEGATIVE
            else -> VoiceConfirmation.UNKNOWN
        }
    }
}
