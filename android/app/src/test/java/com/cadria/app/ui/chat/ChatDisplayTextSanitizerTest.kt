package com.cadria.app.ui.chat

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatDisplayTextSanitizerTest {
    @Test fun `removes decorative emphasis without changing meaningful content`() {
        assertEquals(
            "Mónaco y Ojitos Lindos de Bad Bunny.",
            ChatDisplayTextSanitizer.sanitize("*Mónaco* y **Ojitos Lindos** de Bad Bunny."),
        )
        assertEquals("Precio * cantidad", ChatDisplayTextSanitizer.sanitize("Precio * cantidad"))
    }
}
