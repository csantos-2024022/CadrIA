package com.cadria.app.capabilities

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CapabilityControllerTest {
    private val controller = CapabilityController()

    @Test fun `lists real capabilities locally`() {
        val reply = controller.handle("¿Qué puedes hacer?")!!.reply
        assertTrue(reply.contains("Recordatorios"))
        assertTrue(reply.contains("Google Calendar"))
    }

    @Test fun `individual query includes an example`() {
        val reply = controller.handle("¿Puedes crear recordatorios?")!!.reply
        assertTrue(reply.contains("Por ejemplo"))
        assertTrue(reply.contains("recuérdame", ignoreCase = true))
    }

    @Test fun `offline list is metadata driven`() {
        val reply = controller.handle("¿Qué puedes hacer sin Internet?")!!.reply
        assertTrue(reply.contains("Recordatorios"))
        assertFalse(reply.contains("Búsqueda web"))
        assertFalse(reply.contains("Google Calendar"))
    }

    @Test fun `unknown capability is not invented`() {
        assertTrue(controller.handle("¿Puedes reservar vuelos?")!!.reply.contains("no está disponible"))
    }
}
