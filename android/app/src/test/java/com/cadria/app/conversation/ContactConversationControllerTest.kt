package com.cadria.app.conversation

import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.contacts.ContactCandidate
import com.cadria.app.contacts.ContactDirectory
import com.cadria.app.contacts.ContactMatcher
import com.cadria.app.contacts.ContactPhone
import com.cadria.app.contacts.ContactResolution
import com.cadria.app.contacts.ContactSearchResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContactConversationControllerTest {
    private val joseLopez = contact(1, "José López", phone("+502 1111 1111", "Móvil"))
    private val josePerez = contact(2, "José Pérez", phone("+502 2222 2222", "Casa"))
    private val carlos = contact(3, "Carlos", phone("+502 3333 3333", "Móvil"), phone("+502 4444 4444", "Trabajo"))

    @Test fun `lista selecciona segundo y llama sin enviar seguimiento al backend`() {
        val store = ConversationContextStore()
        val controller = ContactConversationController(directory(), store)
        var backendCalls = 0
        val processor = AssistantTurnProcessor(
            sendMessage = { backendCalls++; error("No debe llegar al backend") },
            executeAction = { com.cadria.app.device.DeviceActionResult(true, "Llamando") },
            processLocalTurn = controller::handle,
        )

        val turns = kotlinx.coroutines.runBlocking {
            listOf("Llama a José", "¿Cuáles son?", "¿Qué números tienen?", "El segundo.", "Llámalo.")
                .map { processor.process(it).getOrThrow() }
        }

        assertTrue(turns[0].reply.contains("dos contactos"))
        assertTrue(turns[1].reply.contains("José López"))
        assertTrue(turns[2].reply.contains("2222 2222"))
        assertEquals("El segundo es José Pérez.", turns[3].reply)
        val turn = turns[4]
        assertEquals("CALL_NUMBER", turn.action?.type)
        assertEquals("+502 2222 2222", turn.action?.number)
        assertEquals(0, backendCalls)
    }

    @Test fun `selecciona numero de trabajo de contacto vigente`() {
        val store = ConversationContextStore()
        store.select(carlos)
        val controller = ContactConversationController(directory(), store)
        assertTrue(controller.handle("El del trabajo")!!.reply.contains("trabajo"))
        assertEquals("+502 4444 4444", store.current()!!.selectedPhone?.number)
    }

    @Test fun `pronombre sin contexto nunca ejecuta`() {
        val response = ContactConversationController(directory(), ConversationContextStore()).handle("Llámalo")
        assertEquals("¿A quién quieres que llame?", response?.reply)
        assertNull(response?.action)
    }

    @Test fun `ordinal sin contexto de contactos queda disponible para otros dominios`() {
        val controller = ContactConversationController(directory(), ConversationContextStore())

        assertNull(controller.handle("La primera"))
        assertNull(controller.handle("Esa"))
    }

    @Test fun `contexto expirado nunca ejecuta`() {
        var now = 1_000L
        val store = ConversationContextStore(ttlMillis = 180_000L, now = { now })
        store.select(joseLopez)
        now += 180_000L
        val response = ContactConversationController(directory(), store).handle("Llámalo")
        assertEquals("¿A quién quieres que llame?", response?.reply)
        assertNull(response?.action)
    }

    @Test fun `busca cuantos contactos y numero especifico localmente`() {
        val controller = ContactConversationController(directory(), ConversationContextStore())
        assertTrue(controller.handle("¿Cuántos José tengo?")!!.reply.contains("dos"))
        val response = controller.handle("¿Cuál es el número de José López?")
        assertNotNull(response)
        assertTrue(response!!.reply.contains("1111 1111"))
    }

    @Test fun `referencia se revalida y no usa contacto eliminado`() {
        val store = ConversationContextStore()
        store.select(joseLopez)
        val empty = FakeDirectory(emptyList())
        val response = ContactConversationController(empty, store).handle("Llámalo")
        assertEquals("Ese contacto ya no está disponible.", response?.reply)
        assertNull(response?.action)
    }

    private fun directory() = FakeDirectory(listOf(joseLopez, josePerez, carlos))

    private class FakeDirectory(private val contacts: List<ContactCandidate>) : ContactDirectory {
        override fun search(query: String) = ContactSearchResult.Found(ContactMatcher.findCandidates(contacts, query))
        override fun contact(contactId: Long) = contacts.firstOrNull { it.contactId == contactId }
        override fun resolve(query: String, preferredLabel: String?): ContactResolution =
            ContactMatcher.resolve(contacts, query, preferredLabel)
    }

    private fun contact(id: Long, name: String, vararg phones: ContactPhone) = ContactCandidate(id, name, phones = phones.toList())
    private fun phone(number: String, label: String) = ContactPhone(number, label, 0)
}
