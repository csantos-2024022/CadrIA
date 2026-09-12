package com.cadria.app.conversation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InteractionContextStoreTest {
    @Test fun `stores only summarized typed entities and ordinals`() {
        val store = ConversationContextStore()
        store.rememberEntities(InteractionDomain.CALENDAR, listOf(ContextEntity("1", "Dentista"), ContextEntity("2", "Reunión")), "2026-08-26")
        assertEquals("Reunión", store.selectEntity(1)?.label)
        assertEquals(InteractionDomain.CALENDAR, store.current()?.currentDomain)
    }

    @Test fun `expires and is never persisted`() {
        var now = 0L
        val store = ConversationContextStore(100, now = { now })
        store.rememberEntities(InteractionDomain.WEB, listOf(ContextEntity("url", "Tema")), topic = "tema")
        now = 101
        assertNull(store.current())
    }

    @Test fun `domain change replaces incompatible context`() {
        val store = ConversationContextStore()
        store.rememberEntities(InteractionDomain.CALENDAR, listOf(ContextEntity("1", "Evento")))
        store.rememberEntities(InteractionDomain.WEB, listOf(ContextEntity("2", "Resultado")))
        assertEquals(InteractionDomain.WEB, store.current()?.currentDomain)
        assertNull(store.current()?.recentEntities?.find { it.id == "1" })
    }

    @Test fun `selects a structured music entity by stable id`() {
        val store = ConversationContextStore()
        store.rememberEntities(InteractionDomain.MUSIC, listOf(
            ContextEntity("song:1", "Mónaco", "Bad Bunny", "SONG"),
            ContextEntity("song:2", "La Bachata", "Manuel Turizo", "SONG"),
        ))
        assertEquals("La Bachata", store.selectEntity("song:2")?.label)
        assertEquals("SONG", store.current()?.selectedEntity?.type)
    }
}
