package com.cadria.app.messaging.whatsapp

import com.cadria.app.calls.PhoneNumberNormalizer
import com.cadria.app.contacts.ContactResolver
import com.cadria.app.contacts.ContactResolution
import com.cadria.app.contacts.ContactCandidate
import com.cadria.app.contacts.ContactDirectory
import com.cadria.app.contacts.ContactPhone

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
        return prepareTarget(target, preferredLabel, message, allowEmpty = false)
    }

    fun prepareConversation(target: String): NewWhatsAppPreparation =
        prepareTarget(target, null, "", allowEmpty = true)

    private fun prepareTarget(
        target: String,
        preferredLabel: String?,
        message: String,
        allowEmpty: Boolean,
    ): NewWhatsAppPreparation {
        val resolved = when (val result = contacts.resolve(target, preferredLabel)) {
            ContactResolution.PermissionRequired -> return NewWhatsAppPreparation.Error("Necesito permiso para acceder a tus contactos.")
            ContactResolution.NotFound -> return NewWhatsAppPreparation.Error("No encontré un contacto llamado $target.")
            is ContactResolution.MultipleContacts -> return NewWhatsAppPreparation.Error("Encontré más de un contacto llamado $target.")
            is ContactResolution.MultipleNumbers -> return NewWhatsAppPreparation.Error("${result.contact.displayName} tiene más de un número. Necesito que elijas cuál.")
            is ContactResolution.Found -> result
        }
        return prepareResolvedInternal(resolved.contact, resolved.phone, message, allowEmpty)
    }

    fun prepareResolved(contact: ContactCandidate, phone: ContactPhone, message: String): NewWhatsAppPreparation {
        if (message.isBlank()) return NewWhatsAppPreparation.Error("El mensaje está vacío.")
        return prepareResolvedInternal(contact, phone, message, allowEmpty = false)
    }

    private fun prepareResolvedInternal(
        contact: ContactCandidate,
        phone: ContactPhone,
        message: String,
        allowEmpty: Boolean,
    ): NewWhatsAppPreparation {
        if (!allowEmpty && message.isBlank()) return NewWhatsAppPreparation.Error("El mensaje está vacío.")
        val directory = contacts as? ContactDirectory
        val freshContact = if (directory == null) contact else directory.contact(contact.contactId)
            ?: return NewWhatsAppPreparation.Error("Ese contacto ya no está disponible.")
        val phoneKey = phone.number.filter(Char::isDigit)
        val freshPhone = freshContact.phones.singleOrNull { it.number.filter(Char::isDigit) == phoneKey }
            ?: return NewWhatsAppPreparation.Error("Ese número ya no está disponible.")
        val sourceNumber = freshPhone.normalizedNumber ?: freshPhone.number
        val normalized = PhoneNumberNormalizer.normalize(sourceNumber)
            ?: return NewWhatsAppPreparation.Error("El número de ${freshContact.displayName} no es válido.")
        val digits = normalized.filter(Char::isDigit)
        if (!normalized.startsWith('+') && digits.length <= 8) {
            return NewWhatsAppPreparation.Error("El número de ${freshContact.displayName} necesita código internacional.")
        }
        val packageName = when (availability()) {
            WhatsAppAvailability.NORMAL -> WhatsAppConversationLauncher.NORMAL_PACKAGE
            WhatsAppAvailability.BUSINESS -> WhatsAppConversationLauncher.BUSINESS_PACKAGE
            WhatsAppAvailability.NONE -> return NewWhatsAppPreparation.Error("WhatsApp no está instalado.")
            WhatsAppAvailability.BOTH -> return NewWhatsAppPreparation.Error("Tienes WhatsApp y WhatsApp Business. Necesito que elijas cuál usar.")
        }
        return NewWhatsAppPreparation.Ready(
            PreparedNewWhatsAppMessage(freshContact.displayName, digits, message.trim(), packageName),
        )
    }
}
