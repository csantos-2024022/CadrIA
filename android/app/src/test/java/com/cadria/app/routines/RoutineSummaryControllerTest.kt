package com.cadria.app.routines

import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.messaging.RecentConversation
import com.cadria.app.messaging.RecentMessage
import com.cadria.app.reminders.Reminder
import com.cadria.app.reminders.ReminderStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class RoutineSummaryControllerTest {
    private val zone = ZoneId.of("America/Guatemala")
    private val now = Instant.parse("2026-08-24T13:00:00Z").toEpochMilli()

    @Test fun `buenos dias combina recordatorios y remitentes sin backend`() = runBlocking {
        val controller = controller(
            reminders = listOf(reminder(1, "entregar el trabajo", "2026-08-24T15:00:00Z")),
            conversations = listOf(conversation("k", "Karen"), conversation("c", "Carlos")),
        )
        var backendCalls = 0
        val processor = AssistantTurnProcessor(
            sendMessage = { backendCalls++; error("No debe usar backend") },
            executeAction = { DeviceActionResult(true) },
            processLocalTurn = controller::handle,
        )

        val response = processor.process("Buenos días, CadrIA").getOrThrow().reply

        assertTrue(response.contains("entregar el trabajo"))
        assertTrue(response.contains("Karen y Carlos"))
        assertEquals(0, backendCalls)
    }

    @Test fun `sin datos responde con certeza limitada`() = runBlocking {
        val response = controller().handle("¿Qué tengo hoy?")!!.reply
        assertEquals("No tienes recordatorios pendientes para hoy.", response)
    }

    @Test fun `si una fuente falla conserva el resumen parcial`() = runBlocking {
        val controller = RoutineSummaryController(
            reminders = { listOf(reminder(1, "comprar pan", "2026-08-24T16:00:00Z")) },
            conversations = { error("listener no disponible") },
            context = ConversationContextStore(), now = { now }, zoneId = zone,
        )
        assertTrue(controller.handle("Buenos días")!!.reply.contains("comprar pan"))
    }

    @Test fun `hoy y manana usan la fecha de Guatemala`() = runBlocking {
        val values = listOf(
            reminder(1, "hoy", "2026-08-24T23:00:00Z"),
            reminder(2, "mañana", "2026-08-25T15:00:00Z"),
        )
        val controller = controller(reminders = values)
        assertTrue(controller.handle("Qué tengo hoy")!!.reply.contains("hoy, a las"))
        assertTrue(controller.handle("Qué tengo mañana")!!.reply.contains("mañana, a las"))
    }

    @Test fun `buenas noches es informativa y resume manana`() = runBlocking {
        val response = controller(listOf(reminder(2, "entregar informe", "2026-08-25T15:00:00Z")))
            .handle("Me voy a dormir")!!
        assertTrue(response.reply.startsWith("Buenas noches"))
        assertTrue(response.reply.contains("entregar informe"))
        assertEquals(null, response.action)
    }

    @Test fun `follow up cuales reutiliza solo recordatorios vigentes`() = runBlocking {
        val context = ConversationContextStore()
        val controller = controller(
            reminders = listOf(
                reminder(1, "comprar pan", "2026-08-24T15:00:00Z"),
                reminder(2, "llamar al médico", "2026-08-24T16:00:00Z"),
            ),
            context = context,
        )
        controller.handle("Buenos días")
        val response = controller.handle("¿Cuáles?")!!.reply
        assertTrue(response.contains("comprar pan"))
        assertTrue(response.contains("llamar al médico"))
    }

    private fun controller(
        reminders: List<Reminder> = emptyList(),
        conversations: List<RecentConversation> = emptyList(),
        context: ConversationContextStore = ConversationContextStore(),
    ) = RoutineSummaryController({ reminders }, { conversations }, context, { now }, zone)

    private fun reminder(id: Int, text: String, instant: String) =
        Reminder(id, text, Instant.parse(instant).toEpochMilli(), now, ReminderStatus.SCHEDULED)

    private fun conversation(id: String, title: String) = RecentConversation(
        id, "com.whatsapp", title,
        listOf(RecentMessage("m-$id", "key-$id", "com.whatsapp", id, title, title, "privado", now, false, true, true, true)),
        now, "key-$id", true,
    )
}
