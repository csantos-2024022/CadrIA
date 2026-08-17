package com.cadria.app.messaging

import com.cadria.app.messaging.whatsapp.NotificationReplyController
import com.cadria.app.messaging.whatsapp.ReplyActionReference
import com.cadria.app.messaging.whatsapp.ReplyActionSource
import com.cadria.app.messaging.whatsapp.ReplyActionTarget
import com.cadria.app.messaging.whatsapp.ReplyDispatchOutcome
import com.cadria.app.messaging.whatsapp.VoiceConfirmation
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceCommand
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceCommandParser
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceOutcome
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppVoiceSessionTest {
    @Test fun `parsea respuesta con destinatario y conserva mensaje`() {
        assertEquals(
            WhatsAppVoiceCommand.Reply("mamá", "ya voy"),
            WhatsAppVoiceCommandParser.parse("Respóndele a mamá que ya voy"),
        )
        assertEquals(
            WhatsAppVoiceCommand.Reply("mi amor", "ya llegué a la casa"),
            WhatsAppVoiceCommandParser.parse("Contéstale a mi amor que ya llegué a la casa"),
        )
    }

    @Test fun `parsea respuesta contextual y rechaza comando invalido`() {
        assertEquals(
            WhatsAppVoiceCommand.Reply(null, "sí"),
            WhatsAppVoiceCommandParser.parse("Respóndele que sí"),
        )
        assertNull(WhatsAppVoiceCommandParser.parse("Busca restaurantes cerca"))
    }

    @Test fun `parsea variantes naturales preservando literalmente el cuerpo`() {
        listOf("Dile", "Avísale", "Mándale", "Escríbele").forEach { verb ->
            assertEquals(
                WhatsAppVoiceCommand.NewMessage("mamá", null, "Mañana llego a las 7:30"),
                WhatsAppVoiceCommandParser.parse("$verb a mamá que Mañana llego a las 7:30"),
            )
        }
        assertEquals(
            WhatsAppVoiceCommand.NewMessage("mamá", null, "voy en camino"),
            WhatsAppVoiceCommandParser.parse("Manda un WhatsApp a mamá diciendo que voy en camino"),
        )
    }

    @Test fun `clasifica confirmaciones sin modelo`() {
        listOf("sí", "sí envíalo", "envíalo", "dale", "hazlo").forEach {
            assertEquals(VoiceConfirmation.POSITIVE, WhatsAppVoiceCommandParser.confirmation(it))
        }
        listOf("no", "cancela", "no lo envíes", "mejor no", "déjalo").forEach {
            assertEquals(VoiceConfirmation.NEGATIVE, WhatsAppVoiceCommandParser.confirmation(it))
        }
        listOf("quizás", "").forEach {
            assertEquals(VoiceConfirmation.UNKNOWN, WhatsAppVoiceCommandParser.confirmation(it))
        }
    }

    @Test fun `crea pendiente confirma y envia exactamente una vez`() {
        val fixture = Fixture()
        assertTrue(fixture.session.handle("Responde a mamá que Ya voy pronto") is WhatsAppVoiceOutcome.Prompt)
        assertEquals("Ya voy pronto", fixture.session.pendingMessage?.text)
        assertEquals(WhatsAppVoiceOutcome.Completed("Listo"), fixture.session.handle("sí"))
        assertEquals(1, fixture.target.dispatches)
        assertNull(fixture.session.pendingMessage)
        assertEquals(WhatsAppVoiceOutcome.NotHandled, fixture.session.handle("sí"))
        assertEquals(1, fixture.target.dispatches)
    }

    @Test fun `confirmacion negativa cancela sin enviar`() {
        val fixture = Fixture()
        fixture.session.handle("Responde a mamá que ya voy")
        assertEquals(WhatsAppVoiceOutcome.Completed("Cancelado"), fixture.session.handle("no"))
        assertEquals(0, fixture.target.dispatches)
    }

    @Test fun `pendiente expirado nunca envia`() {
        val fixture = Fixture()
        fixture.session.handle("Responde a mamá que ya voy")
        fixture.clock = 100_000
        assertTrue((fixture.session.handle("sí") as WhatsAppVoiceOutcome.Completed).speech.contains("expiró"))
        assertEquals(0, fixture.target.dispatches)
    }

    @Test fun `notificacion retirada o cambiada impide envio`() {
        val fixture = Fixture()
        fixture.session.handle("Responde a mamá que ya voy")
        fixture.conversation = fixture.conversation.copy(activeNotificationKey = null, canReply = false)
        fixture.source.target = null
        assertEquals(
            WhatsAppVoiceOutcome.Completed("Ya no puedo responder a esa conversación."),
            fixture.session.handle("sí"),
        )
        assertEquals(0, fixture.target.dispatches)
    }

    @Test fun `contexto solo funciona vigente y con misma notificacion`() {
        val fixture = Fixture()
        assertTrue(fixture.session.handle("Qué me escribió mamá") is WhatsAppVoiceOutcome.Completed)
        assertTrue(fixture.session.handle("Respóndele que ya voy") is WhatsAppVoiceOutcome.Prompt)

        val expired = Fixture()
        expired.session.handle("Qué me escribió mamá")
        expired.clock = 100_000
        assertEquals(
            WhatsAppVoiceOutcome.Completed("¿A quién quieres responderle?"),
            expired.session.handle("Respóndele que ya voy"),
        )
    }

    @Test fun `contexto se puede limpiar sin conservar la conversacion`() {
        val fixture = Fixture()
        fixture.session.handle("Qué me escribió mamá")
        fixture.session.clearContext()
        assertEquals(
            WhatsAppVoiceOutcome.Completed("¿A quién quieres responderle?"),
            fixture.session.handle("Respóndele que ya voy"),
        )
    }

    @Test fun `matching ambiguo nunca prepara respuesta`() {
        val fixture = Fixture(ambiguous = true)
        assertTrue((fixture.session.handle("Responde a Daniel que sí") as WhatsAppVoiceOutcome.Completed).speech.contains("más de una"))
        assertNull(fixture.session.pendingMessage)
        assertEquals(0, fixture.target.dispatches)
    }

    private class Fixture(ambiguous: Boolean = false) {
        var clock = 1_000L
        var conversation = conversation("mamá", "Mamá ❤️")
        private val other = conversation("daniel-2", "Daniel Colegio")
        val reference = ReplyActionReference("key", "com.whatsapp", conversation.id, 1)
        val target = FakeTarget(reference)
        val source = FakeSource(target)
        private val replyController = NotificationReplyController(
            conversationById = { id -> conversation.takeIf { it.id == id } },
            conversationByQuery = { ConversationMatch.Found(conversation) },
            actions = source,
        )
        val session = WhatsAppVoiceSession(
            conversations = { listOf(conversation) },
            match = {
                if (ambiguous) ConversationMatch.Ambiguous(listOf(conversation, other))
                else ConversationMatch.Found(conversation)
            },
            replyController = replyController,
            now = { clock },
            ttlMillis = 10_000,
            contextTtlMillis = 10_000,
        )

        companion object {
            fun conversation(id: String, title: String) = RecentConversation(
                id, "com.whatsapp", title,
                listOf(RecentMessage("m", "key", "com.whatsapp", id, title, title, "¿Dónde estás?", 900, false, true, true, true)),
                900, "key", true,
            )
        }
    }

    private class FakeSource(var target: ReplyActionTarget?) : ReplyActionSource {
        override fun current(notificationKey: String): ReplyActionTarget? = target
    }

    private class FakeTarget(override val reference: ReplyActionReference) : ReplyActionTarget {
        var dispatches = 0
        override fun dispatch(text: String): ReplyDispatchOutcome {
            dispatches++
            return ReplyDispatchOutcome.SENT
        }
    }
}
