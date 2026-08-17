package com.cadria.app.messaging

import com.cadria.app.messaging.whatsapp.NotificationReplyController
import com.cadria.app.messaging.whatsapp.ReplyActionReference
import com.cadria.app.messaging.whatsapp.ReplyActionSource
import com.cadria.app.messaging.whatsapp.ReplyActionTarget
import com.cadria.app.messaging.whatsapp.ReplyDispatchOutcome
import com.cadria.app.messaging.whatsapp.ReplyResultCode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class NotificationReplyControllerTest {
    @Test fun `reply disponible prepara intento sin enviar`() {
        val fixture = Fixture()
        val result = fixture.controller.prepare("conversation", "Ya voy")
        assertEquals(ReplyResultCode.SUCCESS, result.code)
        assertNotNull(result.attempt)
        assertEquals(0, fixture.target.dispatches)
    }

    @Test fun `reply no disponible no prepara`() {
        val fixture = Fixture(targetPresent = false)
        assertEquals(ReplyResultCode.REPLY_UNAVAILABLE, fixture.controller.prepare("conversation", "Hola").code)
    }

    @Test fun `mensaje vacio se rechaza`() {
        val fixture = Fixture()
        assertEquals(ReplyResultCode.EMPTY_MESSAGE, fixture.controller.prepare("conversation", "   ").code)
    }

    @Test fun `conversacion inexistente se rechaza`() {
        val fixture = Fixture(conversationPresent = false)
        assertEquals(ReplyResultCode.NO_ACTIVE_NOTIFICATION, fixture.controller.prepare("conversation", "Hola").code)
    }

    @Test fun `conversacion ambigua se rechaza`() {
        val fixture = Fixture(ambiguous = true)
        assertEquals(ReplyResultCode.CONVERSATION_AMBIGUOUS, fixture.controller.prepareForQuery("Daniel", "Hola").code)
    }

    @Test fun `notificacion retirada antes de enviar invalida intento`() {
        val fixture = Fixture()
        val attempt = fixture.controller.prepare("conversation", "Hola").attempt!!
        fixture.conversation = fixture.conversation.copy(activeNotificationKey = null, canReply = false)
        fixture.source.target = null
        assertEquals(ReplyResultCode.EXPIRED, fixture.controller.send(attempt).code)
        assertEquals(0, fixture.target.dispatches)
    }

    @Test fun `intento consumido nunca se ejecuta dos veces`() {
        val fixture = Fixture()
        val attempt = fixture.controller.prepare("conversation", "Hola").attempt!!
        assertEquals(ReplyResultCode.SUCCESS, fixture.controller.send(attempt).code)
        assertEquals(ReplyResultCode.CONSUMED, fixture.controller.send(attempt).code)
        assertEquals(1, fixture.target.dispatches)
    }

    @Test fun `PendingIntent cancelado no se reintenta`() {
        val fixture = Fixture(outcome = ReplyDispatchOutcome.CANCELED)
        val attempt = fixture.controller.prepare("conversation", "Hola").attempt!!
        assertEquals(ReplyResultCode.PENDING_INTENT_CANCELED, fixture.controller.send(attempt).code)
        assertEquals(ReplyResultCode.CONSUMED, fixture.controller.send(attempt).code)
        assertEquals(1, fixture.target.dispatches)
    }

    @Test fun `actualizacion entre preparacion y envio expira intento`() {
        val fixture = Fixture()
        val attempt = fixture.controller.prepare("conversation", "Hola").attempt!!
        fixture.source.target = FakeTarget(fixture.reference.copy(generation = 2))
        assertEquals(ReplyResultCode.EXPIRED, fixture.controller.send(attempt).code)
        assertEquals(0, fixture.target.dispatches)
    }

    @Test fun `WhatsApp normal y Business no se cruzan`() {
        val fixture = Fixture(packageName = "com.whatsapp.w4b")
        val attempt = fixture.controller.prepare("conversation", "Hola").attempt!!
        fixture.source.target = FakeTarget(fixture.reference.copy(packageName = "com.whatsapp"))
        assertEquals(ReplyResultCode.EXPIRED, fixture.controller.send(attempt).code)
    }

    private class Fixture(
        targetPresent: Boolean = true,
        conversationPresent: Boolean = true,
        ambiguous: Boolean = false,
        outcome: ReplyDispatchOutcome = ReplyDispatchOutcome.SENT,
        packageName: String = "com.whatsapp",
    ) {
        val reference = ReplyActionReference("key", packageName, "conversation", 1)
        val target = FakeTarget(reference, outcome)
        val source = FakeSource(if (targetPresent) target else null)
        var conversation = conversation(packageName)
        val controller = NotificationReplyController(
            conversationById = { if (conversationPresent) conversation else null },
            conversationByQuery = {
                if (ambiguous) ConversationMatch.Ambiguous(listOf(conversation, conversation.copy(id = "other")))
                else ConversationMatch.Found(conversation)
            },
            actions = source,
        )

        private fun conversation(packageName: String) = RecentConversation(
            id = "conversation",
            packageName = packageName,
            title = "Mamá ❤️",
            messages = emptyList(),
            lastUpdated = 1,
            activeNotificationKey = "key",
            canReply = true,
        )
    }

    private class FakeSource(var target: ReplyActionTarget?) : ReplyActionSource {
        override fun current(notificationKey: String): ReplyActionTarget? = target
    }

    private class FakeTarget(
        override val reference: ReplyActionReference,
        private val outcome: ReplyDispatchOutcome = ReplyDispatchOutcome.SENT,
    ) : ReplyActionTarget {
        var dispatches = 0
        override fun dispatch(text: String): ReplyDispatchOutcome { dispatches += 1; return outcome }
    }
}
