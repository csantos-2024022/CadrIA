package com.cadria.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL

class BackendClientRequestTest {
    @Test
    fun `DELETE without body does not declare JSON content`() {
        val connection = FakeConnection()

        configureJsonRequest(connection, "DELETE", hasBody = false)

        assertEquals("DELETE", connection.requestMethod)
        assertFalse(connection.doOutput)
        assertNull(connection.getRequestProperty("Content-Type"))
    }

    @Test
    fun `DELETE with confirmation body keeps JSON content type`() {
        val connection = FakeConnection()

        configureJsonRequest(connection, "DELETE", hasBody = true)

        assertEquals("DELETE", connection.requestMethod)
        assertTrue(connection.doOutput)
        assertEquals("application/json; charset=utf-8", connection.getRequestProperty("Content-Type"))
    }

    private class FakeConnection : HttpURLConnection(URL("http://localhost")) {
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun connect() = Unit
    }
}
