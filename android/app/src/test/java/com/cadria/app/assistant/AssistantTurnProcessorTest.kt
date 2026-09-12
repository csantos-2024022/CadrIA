package com.cadria.app.assistant

import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.ChatResponse
import com.cadria.app.network.DeviceAction
import com.cadria.app.network.ResponseContext
import com.cadria.app.network.ResponseContextEntity
import com.cadria.app.conversation.ConversationContextServices
import com.cadria.app.conversation.InteractionDomain
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantTurnProcessorTest {
    @Test
    fun `stores structured backend options and selected entity ephemerally`() = runBlocking {
        ConversationContextServices.store.clear()
        val context = ResponseContext(
            domain = "MUSIC",
            options = listOf(
                ResponseContextEntity("song:1", "Mónaco", "Bad Bunny", "SONG"),
                ResponseContextEntity("song:2", "La Bachata", "Manuel Turizo", "SONG"),
            ),
            selected = ResponseContextEntity("song:1", "Mónaco", "Bad Bunny", "SONG"),
        )

        processor(ChatResponse("Mónaco, de Bad Bunny.", context = context)).process("la primera").getOrThrow()

        val stored = ConversationContextServices.store.current()
        assertEquals(InteractionDomain.MUSIC, stored?.currentDomain)
        assertEquals("Mónaco", stored?.selectedEntity?.label)
    }
    @Test
    fun `returns backend reply when no action is requested`() = runBlocking {
        val processor = processor(ChatResponse("Son las diez"))

        val result = processor.process("qué hora es").getOrThrow()

        assertEquals("Son las diez", result.reply)
        assertEquals(AssistantActionStatus.NOT_REQUESTED, result.actionStatus)
    }

    @Test
    fun `preserves backend follow up request without executing an action`() = runBlocking {
        val result = processor(ChatResponse("¿Quieres la de Bad Bunny?", awaitingFollowUp = true))
            .process("pon DAKITI").getOrThrow()

        assertTrue(result.awaitingFollowUp)
        assertEquals(AssistantActionStatus.NOT_REQUESTED, result.actionStatus)
    }

    @Test
    fun `uses local action reply when action executes`() = runBlocking {
        val action = DeviceAction("TORCH_ON")
        val processor = processor(ChatResponse("Encendiendo", action)) {
            DeviceActionResult(true, "Encendí la linterna.")
        }

        val result = processor.process("enciende la linterna").getOrThrow()

        assertEquals("Encendí la linterna.", result.reply)
        assertEquals(AssistantActionStatus.EXECUTED, result.actionStatus)
    }

    @Test
    fun `blocked action is not executed`() = runBlocking {
        var executed = false
        val action = DeviceAction("OPEN_APP", "whatsapp")
        val processor = AssistantTurnProcessor(
            sendMessage = { Result.success(ChatResponse("Abriendo", action)) },
            executeAction = {
                executed = true
                DeviceActionResult(true)
            },
            canExecuteAction = { false },
        )

        val result = processor.process("abre whatsapp").getOrThrow()

        assertFalse(executed)
        assertEquals(AssistantActionStatus.BLOCKED, result.actionStatus)
        assertTrue(result.reply.contains("abras CadrIA"))
    }

    @Test
    fun `backend failure is propagated`() = runBlocking {
        val expected = IllegalStateException("sin conexión")
        val processor = AssistantTurnProcessor(
            sendMessage = { Result.failure(expected) },
            executeAction = { DeviceActionResult(true) },
        )

        assertEquals(expected, processor.process("hola").exceptionOrNull())
    }

    @Test
    fun `action exception becomes a failed action without losing backend reply`() = runBlocking {
        val action = DeviceAction("VOLUME_UP")
        val processor = processor(ChatResponse("No pude cambiar el volumen", action)) {
            throw SecurityException("bloqueado")
        }

        val result = processor.process("sube el volumen").getOrThrow()

        assertEquals(AssistantActionStatus.FAILED, result.actionStatus)
        assertEquals("No pude cambiar el volumen", result.reply)
    }

    @Test
    fun `empty message never reaches backend`() = runBlocking {
        var called = false
        val processor = AssistantTurnProcessor(
            sendMessage = {
                called = true
                Result.success(ChatResponse("respuesta"))
            },
            executeAction = { DeviceActionResult(true) },
        )

        assertTrue(processor.process("   ").isFailure)
        assertFalse(called)
    }

    private fun processor(
        response: ChatResponse,
        executeAction: (DeviceAction) -> DeviceActionResult = { DeviceActionResult(true) },
    ) = AssistantTurnProcessor(
        sendMessage = { Result.success(response) },
        executeAction = executeAction,
    )
}
