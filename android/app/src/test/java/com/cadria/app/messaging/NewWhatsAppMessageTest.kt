package com.cadria.app.messaging

import com.cadria.app.contacts.ContactCandidate
import com.cadria.app.contacts.ContactPhone
import com.cadria.app.contacts.ContactResolution
import com.cadria.app.contacts.ContactResolver
import com.cadria.app.messaging.whatsapp.NewWhatsAppMessageController
import com.cadria.app.messaging.whatsapp.NewWhatsAppPreparation
import com.cadria.app.messaging.whatsapp.WhatsAppAvailability
import com.cadria.app.messaging.whatsapp.WhatsAppConversationLauncher
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceCommand
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceCommandParser
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceOutcome
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceSession
import com.cadria.app.conversation.ConversationContextStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NewWhatsAppMessageTest {
    @Test fun `distingue mensaje nuevo de respuesta`() {
        assertEquals(
            WhatsAppVoiceCommand.NewMessage("mamá", null, "ya voy"),
            WhatsAppVoiceCommandParser.parse("Dile a mamá que ya voy"),
        )
        assertEquals(
            WhatsAppVoiceCommand.NewMessage("mamá", null, "llegué"),
            WhatsAppVoiceCommandParser.parse("Escríbele a mamá que llegué"),
        )
        assertEquals(
            WhatsAppVoiceCommand.NewMessage("mi amor", null, "la amo"),
            WhatsAppVoiceCommandParser.parse("Mándale un WhatsApp a mi amor diciendo que la amo"),
        )
        assertEquals(
            WhatsAppVoiceCommand.Reply("mamá", "ya voy"),
            WhatsAppVoiceCommandParser.parse("Respóndele a mamá que ya voy"),
        )
        assertEquals(
            WhatsAppVoiceCommand.Reply(null, "sí"),
            WhatsAppVoiceCommandParser.parse("Respóndele que sí"),
        )
    }

    @Test fun `extrae etiqueta de telefono sin incluirla en destinatario`() {
        assertEquals(
            WhatsAppVoiceCommand.NewMessage("Carlos", "trabajo", "voy tarde"),
            WhatsAppVoiceCommandParser.parse("Escríbele a Carlos al trabajo que voy tarde"),
        )
    }

    @Test fun `mensaje pronominal reutiliza contacto temporal y conserva confirmacion`() {
        val selected = contact()
        val context = ConversationContextStore().apply { select(selected, selected.phones.single()) }
        val session = WhatsAppVoiceSession(
            conversations = { emptyList() },
            now = { 1_000L },
            generalContext = context,
        )
        val messages = controller(ContactResolution.Found(selected, selected.phones.single()))

        assertEquals(
            WhatsAppVoiceCommand.NewMessageToReference("ya voy"),
            WhatsAppVoiceCommandParser.parse("Mejor mándale un WhatsApp diciendo que ya voy"),
        )
        assertTrue(session.handle("Mejor mándale un WhatsApp diciendo que ya voy", messages) is WhatsAppVoiceOutcome.Prompt)
        val confirmed = session.handle("sí", messages) as WhatsAppVoiceOutcome.NewMessageConfirmed
        assertEquals("Mamá ❤️", confirmed.prepared.recipient)
        assertEquals("ya voy", confirmed.prepared.message)
    }

    @Test fun `mensaje pronominal sin contexto pide destinatario`() {
        val session = WhatsAppVoiceSession(conversations = { emptyList() }, generalContext = ConversationContextStore())
        val outcome = session.handle(
            "Mándale un WhatsApp diciendo que ya voy",
            controller(ContactResolution.NotFound),
        ) as WhatsAppVoiceOutcome.Completed
        assertEquals("¿A quién quieres enviarle el WhatsApp?", outcome.speech)
    }

    @Test fun `prepara contacto con e164 normalizado y conserva unicode`() {
        val contact = contact(phone = ContactPhone("5555-1234", "Móvil", 2, "+50255551234"))
        val controller = controller(ContactResolution.Found(contact, contact.phones.single()))
        val result = controller.prepare("mamá", null, "Te amo ❤️ ¿sí?") as NewWhatsAppPreparation.Ready

        assertEquals("50255551234", result.message.phoneDigits)
        assertEquals("Te amo ❤️ ¿sí?", result.message.message)
        assertEquals("com.whatsapp", result.message.packageName)
    }

    @Test fun `numero local sin codigo internacional se rechaza`() {
        val contact = contact(phone = ContactPhone("5555 1234", "Móvil", 2))
        val result = controller(ContactResolution.Found(contact, contact.phones.single()))
            .prepare("mamá", null, "hola") as NewWhatsAppPreparation.Error
        assertTrue(result.speech.contains("código internacional"))
    }

    @Test fun `contacto ambiguo y multiples numeros no se eligen`() {
        val first = contact(id = 1)
        val second = contact(id = 2)
        assertTrue(
            controller(ContactResolution.MultipleContacts(listOf(first, second)))
                .prepare("Daniel", null, "hola") is NewWhatsAppPreparation.Error,
        )
        assertTrue(
            controller(ContactResolution.MultipleNumbers(first, first.phones))
                .prepare("Daniel", null, "hola") is NewWhatsAppPreparation.Error,
        )
    }

    @Test fun `WhatsApp ausente o doble instalacion requieren decision`() {
        val contact = contact()
        val resolution = ContactResolution.Found(contact, contact.phones.single())
        assertTrue(controller(resolution, WhatsAppAvailability.NONE).prepare("Mamá", null, "hola") is NewWhatsAppPreparation.Error)
        assertTrue(controller(resolution, WhatsAppAvailability.BOTH).prepare("Mamá", null, "hola") is NewWhatsAppPreparation.Error)
        val business = controller(resolution, WhatsAppAvailability.BUSINESS)
            .prepare("Mamá", null, "hola") as NewWhatsAppPreparation.Ready
        assertEquals("com.whatsapp.w4b", business.message.packageName)
    }

    @Test fun `click to chat codifica tildes signos y emoji`() {
        assertEquals(
            "https://wa.me/50255551234?text=Te%20amo%20%E2%9D%A4%EF%B8%8F%20%C2%BFs%C3%AD%3F",
            WhatsAppConversationLauncher.clickToChatUrl("50255551234", "Te amo ❤️ ¿sí?"),
        )
    }

    @Test fun `abre conversacion concreta sin inventar aplicacion de mensajes generica`() {
        val contact = contact()
        val messages = controller(ContactResolution.Found(contact, contact.phones.single()))
        val session = WhatsAppVoiceSession(conversations = { emptyList() })

        assertEquals(
            WhatsAppVoiceCommand.OpenConversation("mamá"),
            WhatsAppVoiceCommandParser.parse("Abre WhatsApp con mamá"),
        )
        assertEquals(
            WhatsAppVoiceCommand.OpenConversation("mamá"),
            WhatsAppVoiceCommandParser.parse("Escríbele a mamá"),
        )
        val outcome = session.handle("Abre WhatsApp con mamá", messages) as WhatsAppVoiceOutcome.NewMessageConfirmed
        assertEquals("", outcome.prepared.message)
        assertEquals("https://wa.me/50255551234", WhatsAppConversationLauncher.clickToChatUrl(outcome.prepared.phoneDigits, ""))
    }

    @Test fun `respuesta sin RemoteInput usa fallback visible y conserva confirmacion`() {
        val contact = contact()
        val messages = controller(ContactResolution.Found(contact, contact.phones.single()))
        val session = WhatsAppVoiceSession(
            conversations = { emptyList() },
            match = { ConversationMatch.NotFound },
            now = { 1_000L },
        )

        val prompt = session.handle("Respóndele a mamá que ya voy", messages)

        assertTrue(prompt is WhatsAppVoiceOutcome.Prompt)
        val confirmed = session.handle("sí", messages) as WhatsAppVoiceOutcome.NewMessageConfirmed
        assertEquals("ya voy", confirmed.prepared.message)
    }

    @Test fun `consultas naturales de alias permanecen locales`() {
        val session = WhatsAppVoiceSession(conversations = { emptyList() })
        listOf("¿Tengo algo de mamá?", "¿Tengo mensajes de mamá?").forEach {
            assertTrue(session.handle(it) is WhatsAppVoiceOutcome.Completed)
        }
    }

    @Test fun `mensaje nuevo requiere confirmacion y solo se prepara una vez`() {
        val contact = contact()
        val newMessages = controller(ContactResolution.Found(contact, contact.phones.single()))
        val session = WhatsAppVoiceSession(conversations = { emptyList() }, now = { 1_000L })

        assertTrue(session.handle("Dile a mamá que ya voy", newMessages) is WhatsAppVoiceOutcome.Prompt)
        val confirmed = session.handle("sí", newMessages) as WhatsAppVoiceOutcome.NewMessageConfirmed
        assertEquals("ya voy", confirmed.prepared.message)
        assertEquals(WhatsAppVoiceOutcome.NotHandled, session.handle("sí", newMessages))
    }

    @Test fun `mensaje nuevo cancelado o expirado no genera apertura`() {
        val contact = contact()
        val newMessages = controller(ContactResolution.Found(contact, contact.phones.single()))
        var clock = 1_000L
        val canceled = WhatsAppVoiceSession(conversations = { emptyList() }, now = { clock })
        canceled.handle("Dile a mamá que ya voy", newMessages)
        assertEquals(WhatsAppVoiceOutcome.Completed("Cancelado"), canceled.handle("no", newMessages))

        val expired = WhatsAppVoiceSession(
            conversations = { emptyList() },
            now = { clock },
            ttlMillis = 1_000,
        )
        expired.handle("Dile a mamá que ya voy", newMessages)
        clock = 3_000
        assertEquals(
            WhatsAppVoiceOutcome.Completed("La respuesta pendiente expiró."),
            expired.handle("sí", newMessages),
        )
    }

    private fun controller(
        resolution: ContactResolution,
        availability: WhatsAppAvailability = WhatsAppAvailability.NORMAL,
    ) = NewWhatsAppMessageController(ContactResolver { _, _ -> resolution }) { availability }

    private fun contact(
        id: Long = 1,
        phone: ContactPhone = ContactPhone("+502 5555-1234", "Móvil", 2),
    ) = ContactCandidate(id, "Mamá ❤️", emptyList(), listOf(phone))
}
