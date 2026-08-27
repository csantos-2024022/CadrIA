package com.cadria.app.device.state

import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.device.DeviceActionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceStateControllerTest {
    @Test fun `resuelve consultas de estado sin backend`() = runBlocking {
        val controller = DeviceStateController(FakeState())
        var backendCalls = 0
        val processor = AssistantTurnProcessor(
            sendMessage = { backendCalls++; error("No backend") },
            executeAction = { DeviceActionResult(true) },
            processLocalTurn = controller::handle,
        )
        val queries = listOf(
            "¿Cuánta batería tengo?", "¿Estoy cargando?", "¿Estoy conectado a Wi-Fi?",
            "¿Cuánto espacio me queda?", "¿Qué volumen tengo?", "¿Qué canción está sonando?",
            "¿Cómo está mi teléfono?",
        )
        queries.forEach { assertTrue(processor.process(it).isSuccess) }
        assertEquals(0, backendCalls)
    }

    @Test fun `porcentaje de volumen queda limitado a cien`() {
        val response = DeviceStateController(FakeState()).handle("Pon el volumen al 150%")!!
        assertEquals("VOLUME_SET", response.action?.type)
        assertEquals("100", response.action?.target)
    }

    @Test fun `distingue red validada y metadata multimedia`() {
        val controller = DeviceStateController(FakeState())
        assertTrue(controller.handle("¿Tengo Internet?")!!.reply.contains("Android indica acceso"))
        assertEquals("Está sonando Birds of a Feather de Billie Eilish.", controller.handle("¿Qué estoy escuchando?")!!.reply)
    }

    private class FakeState : DeviceStateProvider {
        override fun battery() = BatteryState(72, true)
        override fun connection() = ConnectionState(ConnectionTransport.WIFI, true)
        override fun bluetooth() = BluetoothState.Available(true)
        override fun storage() = StorageState(40L * 1_073_741_824, 128L * 1_073_741_824)
        override fun volume() = VolumeState(60, false)
        override fun media() = CurrentMediaState("Birds of a Feather", "Billie Eilish", true, true)
    }
}
