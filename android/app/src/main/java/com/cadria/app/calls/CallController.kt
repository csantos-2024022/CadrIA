package com.cadria.app.calls

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import com.cadria.app.contacts.AndroidContactRepository
import com.cadria.app.contacts.ContactResolution
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.DeviceAction
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.ConversationContextStore

enum class CallExecutionMode { DIRECT, BACKGROUND_NOTIFICATION }

class CallController(
    private val context: Context,
    private val contacts: AndroidContactRepository = AndroidContactRepository(context),
    private val notifications: PendingCallNotification = PendingCallNotification(context),
    private val conversationContext: ConversationContextStore = ConversationContextServices.store,
) {
    fun execute(action: DeviceAction, mode: CallExecutionMode): DeviceActionResult = runCatching {
        when (action.type) {
            "CALL_CONTACT" -> callContact(action, mode)
            "CALL_NUMBER" -> callNumber(action, mode)
            else -> DeviceActionResult(false)
        }
    }.getOrElse {
        DeviceActionResult(false, "No pude preparar la llamada.")
    }

    private fun callContact(action: DeviceAction, mode: CallExecutionMode): DeviceActionResult {
        val query = (action.query ?: action.target).orEmpty().trim()
        if (query.isBlank()) return DeviceActionResult(false, "No entendí a qué contacto quieres llamar.")

        return when (val resolution = contacts.resolve(query, action.phoneLabel)) {
            ContactResolution.PermissionRequired -> permissionRequired(
                action,
                mode,
                Manifest.permission.READ_CONTACTS,
                "Necesito permiso para acceder a tus contactos.",
            )
            ContactResolution.NotFound -> DeviceActionResult(false, "No encontré un contacto llamado $query.")
            is ContactResolution.MultipleContacts -> {
                conversationContext.rememberCandidates(resolution.contacts, "CALL")
                DeviceActionResult(false, "Encontré ${resolution.contacts.size} contactos llamados $query.")
            }
            is ContactResolution.MultipleNumbers -> {
                conversationContext.select(resolution.contact, action = "CALL")
                val labels = resolution.phones.map { it.label.lowercase() }.distinct().joinToString(" o ")
                DeviceActionResult(
                    false,
                    "${resolution.contact.displayName} tiene varios números. ¿Quieres $labels?",
                )
            }
            is ContactResolution.Found -> {
                conversationContext.select(resolution.contact, resolution.phone, "CALL")
                placeOrOfferCall(action, mode, resolution.contact.displayName, resolution.phone.number)
            }
        }
    }

    private fun callNumber(action: DeviceAction, mode: CallExecutionMode): DeviceActionResult {
        val number = PhoneNumberNormalizer.normalize(action.number ?: action.target)
            ?: return DeviceActionResult(false, "El número indicado no es válido.")
        return placeOrOfferCall(action, mode, action.query?.takeIf { it.isNotBlank() } ?: number, number)
    }

    private fun placeOrOfferCall(
        action: DeviceAction,
        mode: CallExecutionMode,
        displayName: String,
        number: String,
    ): DeviceActionResult {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) !=
            PackageManager.PERMISSION_GRANTED
        ) return permissionRequired(
            action,
            mode,
            Manifest.permission.CALL_PHONE,
            "Necesito permiso para realizar llamadas.",
        )

        val normalized = PhoneNumberNormalizer.normalize(number)
            ?: return DeviceActionResult(false, "El número indicado no es válido.")

        if (mode == CallExecutionMode.BACKGROUND_NOTIFICATION) {
            val shown = notifications.showCall(displayName, normalized)
            return DeviceActionResult(
                success = shown,
                reply = if (shown) "Preparé la llamada a $displayName. Toca la notificación para llamar."
                else "No pude preparar la llamada.",
            )
        }

        return runCatching {
            context.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", normalized, null)))
            DeviceActionResult(true, "Llamando a $displayName.")
        }.getOrElse {
            DeviceActionResult(false, "No pude iniciar la llamada.")
        }
    }

    private fun permissionRequired(
        action: DeviceAction,
        mode: CallExecutionMode,
        permission: String,
        reply: String,
    ): DeviceActionResult {
        if (mode == CallExecutionMode.BACKGROUND_NOTIFICATION) {
            val shown = notifications.showPermissionRequired(action)
            return DeviceActionResult(shown, if (shown) "$reply Abre la notificación para continuar." else reply)
        }
        return DeviceActionResult(false, reply, requiredPermission = permission)
    }
}
