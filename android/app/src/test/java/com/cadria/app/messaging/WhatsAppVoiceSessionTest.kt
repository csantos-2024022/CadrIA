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
import com.cadria.app.conversation.ConversationContextStore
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

    @Test fun `consultas privadas de mensajes siempre se interceptan localmente`() {
        val session = Fixture().session
        listOf(
            "¿Quién me escribió?",
            "¿Qué me escribió mamá?",
            "Léeme mis mensajes recientes",
            "¿Tengo mensajes nuevos?",
            "¿Quién me mandó mensaje?",
        ).forEach { query ->
            assertTrue("La consulta escapó al backend: $query", session.handle(query) is WhatsAppVoiceOutcome.Completed)
        }
    }

    @Test fun `resume remitentes sin leer contenido y limita la respuesta`() {
        val outcome = Fixture().session.handle("¿Quién me escribió?") as WhatsAppVoiceOutcome.Completed
        assertEquals("Te escribió Mamá ❤️.", outcome.speech)
        assertTrue("¿Dónde estás?" !in outcome.speech)
    }

    @Test fun `sin historial devuelve respuesta local estable`() {
        val session = WhatsAppVoiceSession(conversations = { emptyList() }, match = { ConversationMatch.NotFound })
        listOf("¿Quién me escribió?", "Léeme mis mensajes recientes", "¿Qué me escribió mamá?").forEach {
            assertEquals(
                WhatsAppVoiceOutcome.Completed("No tengo mensajes recientes disponibles."),
                session.handle(it),
            )
        }
    }

    @Test fun `lectura ambigua pregunta y no adivina`() {
        val outcome = Fixture(ambiguous = true).session.handle("¿Qué me escribió Daniel?") as WhatsAppVoiceOutcome.Completed
        assertTrue(outcome.speech.contains("¿De quién"))
    }

    @Test fun `lee como maximo tres mensajes en orden natural`() {
        val karen = conversationWithMessages("karen", "Karen", listOf("Uno", "Dos", "Tres", "Cuatro"))
        val session = WhatsAppVoiceSession(
            conversations = { listOf(karen) },
            match = { ConversationMatch.Found(karen) },
        )

        val speech = (session.handle("¿Qué dijo Karen?") as WhatsAppVoiceOutcome.Completed).speech

        assertTrue(speech.indexOf("Dos") < speech.indexOf("Tres"))
        assertTrue(speech.indexOf("Tres") < speech.indexOf("Cuatro"))
        assertTrue("Uno" !in speech)
        assertTrue(speech.contains("otro mensaje"))
    }

    @Test fun `lista remitentes una vez y selecciona el segundo por contexto`() {
        val karen = conversationWithMessages("karen", "Karen", listOf("Hola"), 2_000)
        val carlos = conversationWithMessages("carlos", "Carlos", listOf("Ya llegué"), 1_000)
        val context = ConversationContextStore()
        val session = WhatsAppVoiceSession(
            conversations = { listOf(karen, carlos) },
            match = { query -> if (query.contains("Karen", true)) ConversationMatch.Found(karen) else ConversationMatch.Found(carlos) },
            generalContext = context,
        )

        val senders = (session.handle("¿Quién me escribió?") as WhatsAppVoiceOutcome.Completed).speech
        val second = (session.handle("¿Qué dijo el segundo?") as WhatsAppVoiceOutcome.Completed).speech

        assertEquals("Te escribieron Karen y Carlos.", senders)
        assertTrue(second.startsWith("Carlos te escribió"))
        assertEquals("carlos", context.current()?.selectedConversationId)
    }

    @Test fun `sin acceso explica el permiso y no delega`() {
        val session = WhatsAppVoiceSession(
            conversations = { emptyList() },
            notificationAccessAvailable = { false },
        )
        val outcome = session.handle("¿Quién me escribió?") as WhatsAppVoiceOutcome.Completed
        assertTrue(outcome.speech.contains("necesita acceso a notificaciones"))
    }

    @Test fun `resumen conteo importancia y consultas privadas se resuelven localmente`() {
        val fixture = Fixture()
        listOf(
            "¿Qué me perdí?", "¿Cuántos mensajes tengo?", "¿Tengo algo importante?",
            "Léeme mis mensajes", "¿Quién me escribió por WhatsApp?", "¿Qué dijo mamá?",
        ).forEach { query ->
            assertTrue("No se interceptó: $query", fixture.session.handle(query) is WhatsAppVoiceOutcome.Completed)
        }
    }

    @Test fun `ordinal sin contexto no elige ni responde`() {
        val fixture = Fixture()
        val outcome = fixture.session.handle("¿Qué dijo el segundo?") as WhatsAppVoiceOutcome.Completed
        assertEquals("¿A cuál conversación te refieres?", outcome.speech)
    }

    @Test fun `despues de leer el segundo responde a esa conversacion`() {
        val karen = conversationWithMessages("karen", "Karen", listOf("Hola"), 2_000)
        val carlos = conversationWithMessages("carlos", "Carlos", listOf("Ya llegué"), 1_000)
        val context = ConversationContextStore()
        val reference = ReplyActionReference("key-carlos", "com.whatsapp", carlos.id, 1)
        val target = FakeTarget(reference)
        val controller = NotificationReplyController(
            conversationById = { id -> listOf(karen, carlos).singleOrNull { it.id == id } },
            conversationByQuery = { ConversationMatch.NotFound },
            actions = FakeSource(target),
        )
        val session = WhatsAppVoiceSession(
            conversations = { listOf(karen, carlos) },
            match = { ConversationMatch.NotFound },
            replyController = controller,
            generalContext = context,
        )

        session.handle("¿Quién me escribió?")
        session.handle("¿Qué dijo el segundo?")
        val reply = session.handle("Respóndele que ya voy")

        assertTrue(reply is WhatsAppVoiceOutcome.Prompt)
        assertEquals("Carlos", session.pendingMessage?.recipient)
    }

    @Test fun `lista expirada no permite seleccionar por posicion`() {
        var clock = 1_000L
        val karen = conversationWithMessages("karen", "Karen", listOf("Hola"), 2_000)
        val carlos = conversationWithMessages("carlos", "Carlos", listOf("Ya llegué"), 1_000)
        val context = ConversationContextStore(ttlMillis = 100, now = { clock })
        val session = WhatsAppVoiceSession(
            conversations = { listOf(karen, carlos) },
            generalContext = context,
        )
        session.handle("¿Quién me escribió?")
        clock += 100

        val outcome = session.handle("¿Qué dijo el segundo?") as WhatsAppVoiceOutcome.Completed

        assertEquals("¿A cuál conversación te refieres?", outcome.speech)
    }

    @Test fun `esa la otra y anterior usan solo el contexto temporal`() {
        val first = conversationWithMessages("first", "Primera", listOf("Uno"), 2_000)
        val second = conversationWithMessages("second", "Segunda", listOf("Dos"), 1_000)
        val context = ConversationContextStore()
        val session = WhatsAppVoiceSession(
            conversations = { listOf(first, second) },
            generalContext = context,
        )
        session.handle("¿Quién me escribió?")
        session.handle("¿Qué dijo la segunda?")

        assertTrue((session.handle("¿Qué dijo esa?") as WhatsAppVoiceOutcome.Completed).speech.startsWith("Segunda"))
        assertTrue((session.handle("¿Qué dijo la otra?") as WhatsAppVoiceOutcome.Completed).speech.startsWith("Primera"))
        session.handle("¿Qué dijo la segunda?")
        assertTrue((session.handle("¿Qué dijo la anterior?") as WhatsAppVoiceOutcome.Completed).speech.startsWith("Primera"))
    }

    @Test fun `referencia sin contexto no elige arbitrariamente`() {
        val outcome = Fixture().session.handle("¿Qué dijo esa?") as WhatsAppVoiceOutcome.Completed
        assertTrue(outcome.speech.contains("No encontré") || outcome.speech.contains("¿A cuál"))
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

    @Test fun `respuesta sugerida reutiliza RemoteInput y exige confirmacion`() {
        val fixture = Fixture()
        val prepared = fixture.session.prepareSuggestedReply("mamá", "Sí, ya voy.", null)
        assertTrue(prepared is WhatsAppVoiceOutcome.Prompt)
        assertEquals(0, fixture.target.dispatches)
        assertEquals(WhatsAppVoiceOutcome.Completed("Listo"), fixture.session.handle("sí"))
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

    companion object {
        private fun conversationWithMessages(
            id: String,
            title: String,
            texts: List<String>,
            baseTimestamp: Long = 1_000,
        ) = RecentConversation(
            id, "com.whatsapp", title,
            texts.mapIndexed { index, text ->
                RecentMessage("$id-$index", "key-$id", "com.whatsapp", id, title, title, text, baseTimestamp + index, false, true, true, true)
            }.sortedByDescending { it.timestamp },
            baseTimestamp + texts.lastIndex, "key-$id", true,
        )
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
