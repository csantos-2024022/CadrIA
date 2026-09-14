package com.cadria.app.messaging.smartreply

import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.messaging.ConversationMatch
import com.cadria.app.messaging.RecentConversation
import com.cadria.app.messaging.RecentMessage
import com.cadria.app.network.SmartReplySuggestion
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class SmartReplyControllerTest {
    private val conversation = RecentConversation("mom", "com.whatsapp", "Mamá", listOf(
        RecentMessage("m1", "key", "com.whatsapp", "mom", "Mamá", "Mamá", "¿Ya vienes?", 10, false, true, true, true),
    ), 10, "key", true)

    @Test fun `uses only the selected real message and stores at most three suggestions`() = runBlocking {
        val store = ConversationContextStore()
        var sentToBackend: String? = null
        val controller = controller(store) { message -> sentToBackend = message; Result.success(suggestions()) }
        val response = controller.handle("¿Qué le puedo responder a mamá?")!!
        assertEquals("¿Ya vienes?", sentToBackend)
        assertTrue(response.reply.contains("1. Sí, ya voy."))
        assertEquals(3, store.current()!!.recentEntities.size)
    }

    @Test fun `ordinal selects but does not send and explicit send prepares existing flow`() = runBlocking {
        val store = ConversationContextStore()
        val controller = controller(store) { Result.success(suggestions()) }
        controller.handle("Dame respuestas para mamá")
        val selected = controller.handle("La segunda")!!
        assertNull(selected.action)
        assertEquals("Voy saliendo.", store.current()!!.selectedEntity?.label)
        val send = controller.handle("Envía esa")!!
        assertEquals("PREPARE_SMART_REPLY", send.action?.type)
        assertEquals("mom", send.action?.query)
        assertEquals("Voy saliendo.", send.action?.text)
    }

    @Test fun `without identifiable message asks instead of inventing`() = runBlocking {
        val controller = SmartReplyController(ConversationContextStore(), { emptyList() }, { ConversationMatch.NotFound }, { Result.success(emptyList()) })
        assertTrue(controller.handle("¿Qué le respondo?")!!.reply.startsWith("¿De cuál"))
    }

    @Test fun `music ordinal is not claimed outside smart reply domain`() = runBlocking {
        assertNull(controller(ConversationContextStore()) { Result.success(suggestions()) }.handle("La segunda"))
    }

    @Test fun `selects a conversation ordinal before generating suggestions`() = runBlocking {
        val other = conversation.copy(id = "other", title = "Karen")
        val store = ConversationContextStore().apply { rememberConversations(listOf("mom", "other"), "MESSAGES") }
        var received: String? = null
        val controller = SmartReplyController(
            store, { listOf(conversation, other) }, { ConversationMatch.NotFound },
            { message -> received = message; Result.success(suggestions()) },
        )
        assertTrue(controller.handle("¿Qué le respondo?")!!.reply.startsWith("¿De cuál"))
        assertTrue(controller.handle("La segunda")!!.reply.contains("Podrías responder"))
        assertEquals("¿Ya vienes?", received)
        assertEquals("other", store.current()!!.recentEntities.first().detail)
    }

    private fun controller(store: ConversationContextStore, generate: suspend (String) -> Result<List<SmartReplySuggestion>>) =
        SmartReplyController(store, { listOf(conversation) }, { ConversationMatch.Found(conversation) }, generate)

    private fun suggestions() = listOf(
        SmartReplySuggestion("1", "Sí, ya voy."), SmartReplySuggestion("2", "Voy saliendo."),
        SmartReplySuggestion("3", "Todavía no, pero ya casi."), SmartReplySuggestion("4", "Extra"),
    )
}
