package com.cadria.app.voice

import com.cadria.app.contacts.ContactNormalizer

object ContinuousConversationPolicy {
    fun isExplicitEnd(text: String): Boolean {
        val value = ContactNormalizer.normalize(text).replace(Regex("^cadria "), "")
        return ENDINGS.any { value == it || value.endsWith(" $it") }
    }

    fun shouldListenAgain(
        explicitFollowUp: Boolean,
        continuousEnabled: Boolean,
        originatedFromVoice: Boolean,
        voiceOutputEnabled: Boolean,
        compatible: Boolean,
    ) = compatible &&
        voiceOutputEnabled &&
        originatedFromVoice &&
        (explicitFollowUp || continuousEnabled)

    private val ENDINGS = setOf(
        "gracias", "gracias cadria", "eso es todo", "listo", "terminamos",
        "puedes dejar de escuchar", "deja de escuchar", "fin de la conversacion",
    )
}
