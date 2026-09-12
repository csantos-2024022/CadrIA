package com.cadria.app.personalization

import com.cadria.app.contacts.*
import org.junit.Assert.*
import org.junit.Test

class PersonalizationTest {
    private fun person(id: Long, name: String) = ContactCandidate(id, name, phones = listOf(ContactPhone("55551234", "móvil", 2)), lookupKey = "lookup-$id")
    private class Directory(var people: List<ContactCandidate>) : ContactDirectory {
        override fun search(query: String) = ContactSearchResult.Found(ContactMatcher.findCandidates(people, query))
        override fun contact(contactId: Long) = people.find { it.contactId == contactId }
        override fun contactByLookupKey(lookupKey: String) = people.singleOrNull { it.lookupKey == lookupKey }
        override fun resolve(query: String, preferredLabel: String?) = ContactMatcher.resolve(people, query, preferredLabel)
    }
    @Test fun `alias exacto tiene prioridad y no cae a otro contacto al desaparecer`() {
        val store = PersonalizationStore()
        val maria = person(1, "María Santos")
        store.saveAlias("Mamá ❤️", maria)
        assertEquals(listOf(maria), store.aliasContacts("mama", listOf(maria, person(2, "Mamá"))))
        assertEquals(emptyList<ContactCandidate>(), store.aliasContacts("mamá", listOf(person(2, "Mamá"))))
        store.deleteAlias("mama")
        assertNull(store.aliasContacts("mama", listOf(maria)))
    }
    @Test fun `confirma contacto antes de guardar y resuelve ambiguedad`() {
        val store = PersonalizationStore()
        val directory = Directory(listOf(person(1, "José Pérez"), person(2, "José López")))
        val controller = PersonalizationController(store, directory)
        assertTrue(controller.handle("Guarda a José como compañero")!!.reply.contains("varios"))
        assertTrue(store.state.value.aliases.isEmpty())
        assertTrue(controller.handle("José Pérez")!!.awaitingFollowUp)
        controller.handle("sí")
        assertEquals("lookup-1", store.alias("compañero")!!.lookupKey)
    }
    @Test fun `confirmacion expira y contacto borrado no se guarda`() {
        val store = PersonalizationStore()
        val directory = Directory(listOf(person(1, "María Santos")))
        var time = 0L
        val controller = PersonalizationController(store, directory, now = { time })
        controller.handle("Cuando diga mamá me refiero a María Santos")
        time = 90_001
        controller.handle("sí")
        assertTrue(store.state.value.aliases.isEmpty())
        controller.handle("Cuando diga mamá me refiero a María Santos")
        directory.people = emptyList()
        assertTrue(controller.handle("sí")!!.reply.contains("no está disponible"))
        assertTrue(store.state.value.aliases.isEmpty())
    }
    @Test fun `lugares CRUD deduplica y conserva identidad`() {
        var now = 1L
        var persisted = PersonalizationData()
        val store = PersonalizationStore(persist = { persisted = it }, now = { now })
        store.savePlace("Universidad", "Universidad X")
        val first = store.places("la universidad").single()
        now = 2
        store.savePlace("universidad", "Universidad Y")
        assertEquals(1, store.state.value.places.size)
        assertEquals(first.id, store.places("universidad").single().id)
        assertEquals(1L, persisted.places.single().createdAt)
        assertEquals(2L, persisted.places.single().updatedAt)
        store.deletePlace(first.id)
        assertTrue(store.state.value.places.isEmpty())
    }
    @Test fun `navegacion busqueda y ambiguedad son locales`() {
        val store = PersonalizationStore()
        val controller = PersonalizationController(store, Directory(emptyList()))
        controller.handle("Guarda zona 4 como trabajo")
        assertEquals("zona 4", controller.handle("Llévame al trabajo")!!.action!!.query)
        assertEquals("MAP_NAVIGATE", controller.handle("Abre la ruta a trabajo")!!.action!!.type)
        assertEquals("restaurantes cerca de zona 4", controller.handle("Busca restaurantes cerca del trabajo")!!.action!!.query)
        store.savePlace("casa norte", "zona 1"); store.savePlace("casa sur", "zona 2")
        val ambiguous = controller.handle("Llévame a casa")!!
        assertNull(ambiguous.action)
        assertTrue(ambiguous.reply.contains("varios"))
        controller.handle("Elimina mi lugar trabajo")
        assertTrue(store.places("trabajo").isEmpty())
    }
    @Test fun `este lugar exige contexto y no obtiene coordenadas`() {
        val store = PersonalizationStore()
        val controller = PersonalizationController(store, Directory(emptyList()))
        assertTrue(controller.handle("Guarda este lugar como casa")!!.reply.contains("Dime la dirección"))
        assertTrue(store.state.value.places.isEmpty())
    }
    @Test fun `perfil declarativo solo se guarda tras confirmacion`() {
        val controller = PersonalizationController(PersonalizationStore(), Directory(emptyList()))
        assertTrue(controller.handle("Mi proyecto principal se llama CadrIA")!!.awaitingFollowUp)
        assertNull(controller.takeConfirmedProfile())
        controller.handle("sí")
        assertEquals("Mi proyecto principal se llama CadrIA", controller.takeConfirmedProfile())
        assertNull(controller.takeConfirmedProfile())
    }
    @Test fun `variantes declarativas de nombre requieren confirmacion y las explicitas pasan a Memory V1`() {
        listOf("Me llamo Cristian", "Mi nombre es Cristian", "Puedes llamarme Cristian").forEach { phrase ->
            val controller = PersonalizationController(PersonalizationStore(), Directory(emptyList()))
            assertTrue(controller.handle(phrase)!!.awaitingFollowUp)
            assertNull(controller.takeConfirmedProfile())
            controller.handle("sí")
            assertEquals(phrase, controller.takeConfirmedProfile())
        }
        listOf(
            "Recuerda que me llamo Cristian",
            "Recuerda que mi nombre es Cristian",
            "Recuerda que puedes llamarme Cristian",
            "Quiero que recuerdes que me llamo Cristian",
        ).forEach { phrase ->
            val controller = PersonalizationController(PersonalizationStore(), Directory(emptyList()))
            assertNull(controller.handle(phrase))
            assertNull(controller.takeConfirmedProfile())
        }
    }
    @Test fun `no guarda secretos ni publica estado si falla persistencia`() {
        val store = PersonalizationStore()
        assertTrue(runCatching { store.savePlace("trabajo", "password secreto") }.isFailure)
        val failing = PersonalizationStore(persist = { error("disk") })
        assertTrue(runCatching { failing.savePlace("casa", "zona 1") }.isFailure)
        assertTrue(failing.state.value.places.isEmpty())
    }
    @Test fun `conserva direccion literal y lugar declarativo requiere confirmar`() {
        val store = PersonalizationStore()
        val controller = PersonalizationController(store, Directory(emptyList()))
        controller.handle("CadrIA, guarda 14.600, -90.500 como casa")
        assertEquals("14.600, -90.500", store.places("casa").single().destination)
        controller.handle("Mi universidad es Universidad José Martí")
        assertTrue(store.places("universidad").isEmpty())
        controller.handle("sí")
        assertEquals("Universidad José Martí", store.places("universidad").single().destination)
    }
    @Test fun `consultas y navegacion personal no llaman al backend`() = kotlinx.coroutines.runBlocking {
        val store = PersonalizationStore()
        val controller = PersonalizationController(store, Directory(emptyList()))
        var calls = 0
        val processor = com.cadria.app.assistant.AssistantTurnProcessor(
            sendMessage = { calls++; error("No backend") },
            executeAction = { com.cadria.app.device.DeviceActionResult(true) },
            processLocalTurn = controller::handle,
        )
        listOf("Guarda zona 4 como trabajo", "Llévame al trabajo", "Qué lugares tienes guardados", "Qué alias de contactos tengo", "Elimina el alias mamá").forEach {
            assertTrue(processor.process(it).isSuccess)
        }
        assertEquals(0, calls)
    }
    @Test fun `consulta mensajes por alias queda en router de notificaciones`() {
        val command = com.cadria.app.messaging.whatsapp.WhatsAppVoiceCommandParser.parse("¿Tengo mensajes de mamá?")
        assertEquals(com.cadria.app.messaging.whatsapp.WhatsAppVoiceCommand.ReadConversation("mama"), command)
    }
}
