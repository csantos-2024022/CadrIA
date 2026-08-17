package com.cadria.app.messaging.whatsapp

import com.cadria.app.contacts.ContactNormalizer

sealed interface WhatsAppVoiceCommand {
    data class Reply(val target: String?, val message: String) : WhatsAppVoiceCommand
    data class NewMessage(val target: String, val preferredLabel: String?, val message: String) : WhatsAppVoiceCommand
    data class ReadConversation(val target: String) : WhatsAppVoiceCommand
    data object ReadRecent : WhatsAppVoiceCommand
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
    private val readConversation = Regex(
        "^\\s*(?:qu[eé]\\s+me\\s+escribi[oó]|qu[eé]\\s+me\\s+escribi[oó]\\s+el|lee\\s+(?:el\\s+)?mensaje\\s+de)\\s+(.+?)\\s*\\??$",
        RegexOption.IGNORE_CASE,
    )
    private val readRecent = Regex("^\\s*(?:lee|l[eé]eme)\\s+mis\\s+[uú]ltimos\\s+mensajes\\s*\\??$", RegexOption.IGNORE_CASE)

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
        (explicitNewMessage.matchEntire(text) ?: simpleNewMessage.matchEntire(text))?.let {
            val target = it.groupValues[1].trim()
            val label = it.groupValues[2].trim().takeIf(String::isNotEmpty)
            val message = it.groupValues[3].trim()
            if (target.isNotEmpty() && message.isNotEmpty()) {
                return WhatsAppVoiceCommand.NewMessage(target, label, message)
            }
        }
        readConversation.matchEntire(text)?.let {
            val target = it.groupValues[1].trim()
            if (target.isNotEmpty()) return WhatsAppVoiceCommand.ReadConversation(target)
        }
        if (readRecent.matches(text)) return WhatsAppVoiceCommand.ReadRecent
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
