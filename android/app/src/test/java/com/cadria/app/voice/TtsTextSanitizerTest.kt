package com.cadria.app.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsTextSanitizerTest {
    @Test fun `removes emphasis and headings`() {
        assertEquals("Hola", TtsTextSanitizer.sanitize("**Hola**"))
        assertEquals("Noticias", TtsTextSanitizer.sanitize("### Noticias"))
    }
    @Test fun `turns lists into natural sentences`() {
        val result = TtsTextSanitizer.sanitize("- Uno\n- Dos")
        assertFalse(result.contains("-")); assertEquals("Uno. Dos", result)
    }
    @Test fun `keeps markdown link label without URL`() {
        assertEquals("OpenAI", TtsTextSanitizer.sanitize("[OpenAI](https://openai.com)"))
    }
    @Test fun `standalone URL becomes a natural message`() {
        val result = TtsTextSanitizer.sanitize("https://example.com/article?id=123")
        assertEquals("Te dejé el enlace en pantalla.", result); assertFalse(result.contains("http"))
    }
    @Test fun `does not read fenced code`() {
        val result = TtsTextSanitizer.sanitize("Mira esto:\n```kotlin\nprintln(1)\n```")
        assertTrue(result.contains("código en pantalla")); assertFalse(result.contains("println"))
    }
    @Test fun `cleans combined markdown and decorative symbols`() {
        assertEquals("Importante. Visita OpenAI", TtsTextSanitizer.sanitize("## **Importante** ✨\n- Visita [OpenAI](https://openai.com)"))
    }
    @Test fun `preserves time percentage currency and normal text`() {
        assertEquals("Son las 7:30", TtsTextSanitizer.sanitize("Son las 7:30"))
        assertEquals("La batería está al 50% y cuesta Q25", TtsTextSanitizer.sanitize("La batería está al 50% y cuesta Q25"))
    }
    @Test fun `empty decoration does not start speech`() {
        assertEquals("", TtsTextSanitizer.sanitize("***"))
    }
    @Test fun `does not speak raw json brackets parentheses or slashes`() {
        assertEquals("Te mostré los detalles en pantalla.", TtsTextSanitizer.sanitize("{\"error\":\"internal\"}"))
        val result = TtsTextSanitizer.sanitize("Resultado [seguro] (local) / detalle")
        assertFalse(result.contains("[")); assertFalse(result.contains("(")); assertFalse(result.contains("/"))
        assertEquals("Resultado seguro local detalle", result)
    }
}
