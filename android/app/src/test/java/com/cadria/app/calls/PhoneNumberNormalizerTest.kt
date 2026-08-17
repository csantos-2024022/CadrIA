package com.cadria.app.calls

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneNumberNormalizerTest {
    @Test
    fun `normaliza numero local con espacios`() {
        assertEquals("55551234", PhoneNumberNormalizer.normalize("5555 1234"))
    }

    @Test
    fun `conserva prefijo internacional`() {
        assertEquals("+50255551234", PhoneNumberNormalizer.normalize("+502 5555-1234"))
    }

    @Test
    fun `rechaza texto y numeros demasiado cortos`() {
        assertNull(PhoneNumberNormalizer.normalize("Carlos"))
        assertNull(PhoneNumberNormalizer.normalize("123"))
    }
}
