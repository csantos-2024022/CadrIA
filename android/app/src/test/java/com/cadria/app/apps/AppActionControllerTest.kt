package com.cadria.app.apps

import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.device.DeviceActionResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppActionControllerTest {
    @Test fun `rutas claras de apps mapas youtube y ajustes no usan backend`() = runBlocking {
        val controller = AppActionController(ConversationContextStore())
        var backendCalls = 0
        val processor = AssistantTurnProcessor(
            sendMessage = { backendCalls++; error("No backend") }, executeAction = { DeviceActionResult(true) },
            processLocalTurn = controller::handle,
        )
        listOf(
            "Abre Instagram", "Abre YouTube", "Busca McDonald's en Maps", "Llévame al Hospital Roosevelt",
            "Busca gatos en YouTube", "Abre configuración de Bluetooth", "Abre example.com",
        ).forEach { assertTrue(processor.process(it).isSuccess) }
        assertEquals(0, backendCalls)
    }

    @Test fun `youtube y youtube music no son ambiguos`() {
        val controller = AppActionController(ConversationContextStore())
        assertEquals("youtube", controller.handle("Abre YouTube")!!.action?.target)
        assertEquals("youtube_music", controller.handle("Abre YT Music")!!.action?.target)
    }

    @Test fun `mapas conserva destino para seguimiento y expira`() {
        var now = 1_000L
        val context = ConversationContextStore(ttlMillis = 100, now = { now })
        val controller = AppActionController(context)
        controller.handle("Busca McDonald's en Maps")
        assertEquals("mcdonald s", controller.handle("Mejor llévame ahí")!!.action?.query)
        now += 100
        assertNull(controller.handle("Mejor llévame ahí")!!.action)
    }

    @Test fun `solo acepta URLs web y no esquemas peligrosos`() {
        val controller = AppActionController(ConversationContextStore())
        assertEquals("https://example.com", controller.handle("Abre example.com")!!.action?.target)
        assertNull(controller.handle("Abre javascript:alert(1)")?.action)
        assertNull(controller.handle("Abre file:///sdcard/test")?.action)
    }

    @Test fun `abrir maps permite busqueda conservadora posterior`() {
        val controller = AppActionController(ConversationContextStore())
        controller.handle("Abre Maps")
        assertEquals("MAP_SEARCH", controller.handle("Busca gasolineras")!!.action?.type)
    }

    @Test fun `linterna se delega al router estable en lugar de marcarse no disponible`() {
        val controller = AppActionController(ConversationContextStore())
        assertNull(controller.handle("Enciende la linterna"))
        assertNull(controller.handle("Apaga la linterna"))
    }
}
