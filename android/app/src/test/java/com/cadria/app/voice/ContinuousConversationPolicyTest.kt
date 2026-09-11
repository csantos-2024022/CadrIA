package com.cadria.app.voice

import org.junit.Assert.*
import org.junit.Test

class ContinuousConversationPolicyTest {
    @Test fun `reconoce cierres naturales sin confundir frases normales`() {
        listOf("Gracias CadrIA", "Eso es todo", "listo", "terminamos", "puedes dejar de escuchar")
            .forEach { assertTrue(it, ContinuousConversationPolicy.isExplicitEnd(it)) }
        assertFalse(ContinuousConversationPolicy.isExplicitEnd("Estoy listo para salir"))
        assertFalse(ContinuousConversationPolicy.isExplicitEnd("Lista mis recordatorios"))
    }
    @Test fun `configuracion solo acepta ventanas seguras`() {
        listOf(5, 10, 15).forEach { assertEquals(it, ContinuousConversationConfig(true, it).followUpSeconds) }
        assertTrue(runCatching { ContinuousConversationConfig(true, 30) }.isFailure)
    }
}
