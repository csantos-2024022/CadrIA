package com.cadria.app.messaging.whatsapp

import com.cadria.app.calls.PhoneNumberNormalizer
import com.cadria.app.contacts.ContactResolver
import com.cadria.app.contacts.ContactResolution

sealed interface NewWhatsAppPreparation {
    data class Ready(val message: PreparedNewWhatsAppMessage) : NewWhatsAppPreparation
    data class Error(val speech: String) : NewWhatsAppPreparation
}

class NewWhatsAppMessageController(
    private val contacts: ContactResolver,
    private val availability: () -> WhatsAppAvailability,
) {
    fun prepare(target: String, preferredLabel: String?, message: String): NewWhatsAppPreparation {
        if (message.isBlank()) return NewWhatsAppPreparation.Error("El mensaje está vacío.")
        val resolved = when (val result = contacts.resolve(target, preferredLabel)) {
            ContactResolution.PermissionRequired -> return NewWhatsAppPreparation.Error("Necesito permiso para acceder a tus contactos.")
            ContactResolution.NotFound -> return NewWhatsAppPreparation.Error("No encontré un contacto llamado $target.")
            is ContactResolution.MultipleContacts -> return NewWhatsAppPreparation.Error("Encontré más de un contacto llamado $target.")
            is ContactResolution.MultipleNumbers -> return NewWhatsAppPreparation.Error("${result.contact.displayName} tiene más de un número. Necesito que elijas cuál.")
            is ContactResolution.Found -> result
        }
        val sourceNumber = resolved.phone.normalizedNumber ?: resolved.phone.number
        val normalized = PhoneNumberNormalizer.normalize(sourceNumber)
            ?: return NewWhatsAppPreparation.Error("El número de ${resolved.contact.displayName} no es válido.")
        val digits = normalized.filter(Char::isDigit)
        if (!normalized.startsWith('+') && digits.length <= 8) {
            return NewWhatsAppPreparation.Error("El número de ${resolved.contact.displayName} necesita código internacional.")
        }
        val packageName = when (availability()) {
            WhatsAppAvailability.NORMAL -> WhatsAppConversationLauncher.NORMAL_PACKAGE
            WhatsAppAvailability.BUSINESS -> WhatsAppConversationLauncher.BUSINESS_PACKAGE
            WhatsAppAvailability.NONE -> return NewWhatsAppPreparation.Error("WhatsApp no está instalado.")
            WhatsAppAvailability.BOTH -> return NewWhatsAppPreparation.Error("Tienes WhatsApp y WhatsApp Business. Necesito que elijas cuál usar.")
        }
        return NewWhatsAppPreparation.Ready(
            PreparedNewWhatsAppMessage(resolved.contact.displayName, digits, message.trim(), packageName),
        )
    }
}
