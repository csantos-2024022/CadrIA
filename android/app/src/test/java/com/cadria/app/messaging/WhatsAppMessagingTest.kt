package com.cadria.app.messaging

import com.cadria.app.messaging.whatsapp.WhatsAppMessageSnapshot
import com.cadria.app.messaging.whatsapp.WhatsAppNotificationParser
import com.cadria.app.messaging.whatsapp.WhatsAppNotificationSnapshot
import com.cadria.app.notifications.NotificationAccessStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WhatsAppMessagingTest {
    @Test
    fun `estado del listener refleja conexion desconexion y reconexion`() {
        NotificationAccessStatus.onDisconnected()
        assertFalse(NotificationAccessStatus.isConnected())
        NotificationAccessStatus.onConnected()
        assertTrue(NotificationAccessStatus.isConnected())
        NotificationAccessStatus.onDisconnected()
        assertFalse(NotificationAccessStatus.isConnected())
        NotificationAccessStatus.onConnected()
        assertTrue(NotificationAccessStatus.isConnected())
    }

    @Test
    fun `parsea mensaje individual visible`() {
        val parsed = parse(title = "Mamá ❤️", text = "Ya llegué")

        assertEquals("Mamá ❤️", parsed.conversationTitle)
        assertEquals("Ya llegué", parsed.messages.single().text)
        assertEquals("Mamá ❤️", parsed.messages.single().sender)
        assertFalse(parsed.messages.single().fromExtraMessages)
    }

    @Test
    fun `parsea multiples mensajes de MessagingStyle sin duplicarlos`() {
        val parsed = parse(
            title = "Mamá ❤️",
            messages = listOf(message("Mamá ❤️", "Uno", 900), message("Mamá ❤️", "Dos", 1_000)),
            messagingStyle = true,
        )

        assertEquals(2, parsed.messages.size)
        assertTrue(parsed.messages.all { it.fromExtraMessages && it.isMessagingStyle })
    }

    @Test
    fun `separa grupo y remitente`() {
        val parsed = parse(
            title = "Familia",
            conversationTitle = "Familia",
            isGroup = true,
            messages = listOf(message("Carlos", "Nos vemos mañana", 1_000)),
        )

        assertEquals("Familia", parsed.conversationTitle)
        assertEquals("Carlos", parsed.messages.single().sender)
        assertEquals(true, parsed.messages.single().isGroup)
    }

    @Test
    fun `no convierte resumen agrupado en mensaje`() {
        val parsed = parse(title = "WhatsApp", text = "3 mensajes de 2 chats", summary = true)
        assertTrue(parsed.isGroupSummary)
        assertTrue(parsed.messages.isEmpty())
    }

    @Test
    fun `rechaza paquetes que no son WhatsApp`() {
        assertFalse(WhatsAppNotificationParser.isWhatsApp("com.spotify.music"))
        assertFalse(WhatsAppNotificationParser.isWhatsApp("com.google.android.youtube"))
    }

    @Test
    fun `repositorio deduplica historial repetido y acepta actualizaciones`() {
        val repository = repository()
        repository.upsert(parse(title = "Mamá", messages = listOf(message("Mamá", "Uno", 900))))
        repository.upsert(parse(title = "Mamá", messages = listOf(message("Mamá", "Uno", 900), message("Mamá", "Dos", 1_000))))

        assertEquals(listOf("Dos", "Uno"), repository.conversations().single().messages.map { it.text })
    }

    @Test
    fun `retirar notificacion invalida reply sin borrar inmediatamente el texto`() {
        val repository = repository()
        repository.upsert(parse(title = "Mamá", text = "Hola", canReply = true))
        repository.onNotificationRemoved("key")

        val conversation = repository.conversations().single()
        assertFalse(conversation.canReply)
        assertNull(conversation.activeNotificationKey)
        assertEquals("Hola", conversation.messages.single().text)
    }

    @Test
    fun `limita conversaciones y mensajes`() {
        val repository = RecentConversationRepository(maxConversations = 2, maxMessagesPerConversation = 2, now = { 2_000 })
        repository.upsert(parse(title = "A", messages = listOf(message("A", "1", 1_000), message("A", "2", 1_100), message("A", "3", 1_200))))
        repository.upsert(parse(title = "B", text = "B", postTime = 1_300))
        repository.upsert(parse(title = "C", text = "C", postTime = 1_400))

        assertEquals(2, repository.conversations().size)
        assertTrue(repository.conversations().all { it.messages.size <= 2 })
    }

    @Test
    fun `limita globalmente el historial a cincuenta mensajes`() {
        val repository = RecentConversationRepository(maxMessagesPerConversation = 100, now = { 10_000 })
        repository.upsert(parse(
            title = "Karen",
            messages = (1..60).map { message("Karen", "Mensaje $it", it.toLong()) },
        ))

        assertEquals(50, repository.recentMessages(100).size)
    }

    @Test
    fun `expira contenido fuera de retencion`() {
        var now = 1_000L
        val repository = RecentConversationRepository(retentionMillis = 100, now = { now })
        repository.upsert(parse(title = "Mamá", text = "Hola", postTime = 950))
        repository.onNotificationRemoved("key")
        now = 1_101

        assertTrue(repository.conversations().isEmpty())
    }

    @Test
    fun `notificacion activa sobrevive al ttl y se recupera al reconectar`() {
        var now = 1_000L
        val repository = RecentConversationRepository(retentionMillis = 100, now = { now })
        val active = parse(title = "Mamá", text = "Hola", postTime = 900)

        repository.replaceActive(listOf(active))
        now = 5_000

        assertEquals("Hola", repository.conversations().single().messages.single().text)
    }

    @Test
    fun `reconexion invalida acciones viejas pero carga las activas actuales`() {
        val repository = repository()
        repository.upsert(parse(title = "Anterior", text = "Viejo", key = "old"))

        repository.replaceActive(listOf(parse(title = "Mamá", text = "Nuevo", key = "new")))

        assertNull(repository.conversation("com.whatsapp:anterior")?.activeNotificationKey)
        assertEquals("new", repository.conversation("com.whatsapp:mama")?.activeNotificationKey)
    }

    @Test
    fun `matching ignora tildes y emojis`() {
        val repository = repository()
        repository.upsert(parse(title = "Mamá ❤️", text = "Hola"))

        assertTrue(repository.messagesFor("mama") is ConversationMatch.Found)
    }

    @Test
    fun `matching no elige entre conversaciones ambiguas`() {
        val repository = repository()
        repository.upsert(parse(title = "Daniel", text = "Uno", key = "one"))
        repository.upsert(parse(title = "Daniel Colegio", text = "Dos", key = "two"))

        assertTrue(repository.messagesFor("Daniel") is ConversationMatch.Ambiguous)
    }

    private fun repository() = RecentConversationRepository(now = { 2_000 })

    private fun message(sender: String?, text: String, timestamp: Long) =
        WhatsAppMessageSnapshot(sender, text, timestamp)

    private fun parse(
        title: String? = null,
        text: String? = null,
        conversationTitle: String? = null,
        isGroup: Boolean? = false,
        summary: Boolean = false,
        messages: List<WhatsAppMessageSnapshot> = emptyList(),
        messagingStyle: Boolean = messages.isNotEmpty(),
        canReply: Boolean = true,
        key: String = "key",
        postTime: Long = 1_000,
    ) = WhatsAppNotificationParser.parse(
        WhatsAppNotificationSnapshot(
            notificationKey = key,
            packageName = "com.whatsapp",
            groupKey = "group",
            postTime = postTime,
            title = title,
            text = text,
            bigText = null,
            conversationTitle = conversationTitle,
            isGroup = isGroup,
            isGroupSummary = summary,
            actionCount = 1,
            canReply = canReply,
            extraMessages = messages,
            isMessagingStyle = messagingStyle,
        )
    )
}
