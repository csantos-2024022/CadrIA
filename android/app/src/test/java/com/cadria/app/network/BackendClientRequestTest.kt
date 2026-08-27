package com.cadria.app.network

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.io.ByteArrayOutputStream

class BackendClientRequestTest {
    @Test
    fun `DELETE without body sends neither content type nor form body`() {
        val connection = FakeConnection()

        configureAndWriteJsonRequest(connection, "DELETE", body = null)

        assertEquals("DELETE", connection.requestMethod)
        assertFalse(connection.doOutput)
        assertNull(connection.getRequestProperty("Content-Type"))
        assertEquals(0, connection.outputStreamAccesses)
        assertEquals(0, connection.writtenBody.size())
    }

    @Test
    fun `DELETE with confirmation body keeps JSON content type`() {
        val connection = FakeConnection()

        val body = """{"confirmation":"BORRAR TODA MI MEMORIA"}""".toByteArray()
        configureAndWriteJsonRequest(connection, "DELETE", body)

        assertEquals("DELETE", connection.requestMethod)
        assertTrue(connection.doOutput)
        assertEquals("application/json; charset=utf-8", connection.getRequestProperty("Content-Type"))
        assertEquals(1, connection.outputStreamAccesses)
        assertEquals(body.toList(), connection.writtenBody.toByteArray().toList())
    }

    @Test fun `backend bearer token is added only when provisioned`() {
        val configured = FakeConnection()
        configureCadriaAuthorization(configured, "personal-token")
        assertEquals("Bearer personal-token", configured.getRequestProperty("Authorization"))

        val absent = FakeConnection()
        configureCadriaAuthorization(absent, "")
        assertNull(absent.getRequestProperty("Authorization"))
    }

    private class FakeConnection : HttpURLConnection(URL("http://localhost")) {
        val writtenBody = ByteArrayOutputStream()
        var outputStreamAccesses = 0

        override fun getOutputStream() = writtenBody.also { outputStreamAccesses++ }
        override fun disconnect() = Unit
        override fun usingProxy() = false
        override fun connect() = Unit
    }
}
