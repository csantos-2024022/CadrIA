package com.cadria.app.scheduled

import android.content.Intent
import com.cadria.app.conversation.ConversationContextStore
import com.cadria.app.network.DeviceAction
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ScheduledActionControllerTest {
    @Test fun `reminder and immediate media never become scheduled actions`() {
        assertNull(ScheduledActionCommandParser.parse("Recuérdame en 10 minutos poner música"))
        assertNull(ScheduledActionCommandParser.parse("Pon música"))
    }

    @Test fun `parses every supported delayed action`() {
        val cases = mapOf(
            "Pon música en 10 minutos" to "MEDIA_PLAY",
            "Pausa la música en media hora" to "MEDIA_PAUSE",
            "Pon la siguiente canción en 2 minutos" to "MEDIA_NEXT",
            "Pon la canción anterior en 3 minutos" to "MEDIA_PREVIOUS",
            "Pon DAKITI en cinco minutos" to "MEDIA_SEARCH_AND_PLAY",
            "En 10 minutos pon volumen al 30%" to "VOLUME_SET",
            "Silencia la música en 20 minutos" to "VOLUME_MUTE",
        )
        cases.forEach { (phrase, type) -> assertEquals(phrase, type, ScheduledActionCommandParser.parse(phrase)?.action?.type) }
        assertEquals("dakiti", ScheduledActionCommandParser.parse("Pon DAKITI en cinco minutos")?.action?.query)
        assertEquals("30", ScheduledActionCommandParser.parse("En 10 minutos pon volumen al 30%")?.action?.target)
    }

    @Test fun `persists schedules lists and cancels without double claim`() {
        val repository = FakeRepository()
        val scheduler = FakeScheduler()
        val context = ConversationContextStore()
        val now = 1_000_000L
        val controller = ScheduledActionController(null, repository, scheduler, context) { now }
        val create = DeviceAction("CREATE_SCHEDULED_ACTION", triggerAt = Instant.ofEpochMilli(now + 60_000).toString(), scheduledActionType = "MEDIA_PAUSE")
        assertTrue(controller.execute(create).success)
        assertEquals(1, repository.listPending().size)
        assertTrue(controller.execute(DeviceAction("LIST_SCHEDULED_ACTIONS")).reply!!.contains("1."))
        val record = repository.listPending().single()
        assertNotNull(repository.claim(record.id))
        assertNull(repository.claim(record.id))
    }

    @Test fun `restores future actions and fails expired ones`() {
        val repository = FakeRepository()
        val scheduler = FakeScheduler()
        repository.create(DeviceAction("MEDIA_PLAY"), 2_000, 0)
        repository.create(DeviceAction("MEDIA_PAUSE"), 500, 0)
        assertEquals(1, ScheduledActionRestorer(repository, scheduler) { 1_000 }.restore())
        assertEquals(1, scheduler.scheduled.size)
        assertEquals(1, repository.listPending().size)
    }

    @Test fun `lists then cancels the second action through shared context`() {
        val repository = FakeRepository()
        val scheduler = FakeScheduler()
        val context = ConversationContextStore()
        val now = 1_000_000L
        val controller = ScheduledActionController(null, repository, scheduler, context) { now }
        repository.create(DeviceAction("MEDIA_PLAY"), now + 60_000, now)
        repository.create(DeviceAction("MEDIA_PAUSE"), now + 120_000, now)
        controller.execute(DeviceAction("LIST_SCHEDULED_ACTIONS"))

        val command = ScheduledActionConversationController(context) { now }.handle("Cancela la segunda")!!
        assertTrue(controller.execute(command.action!!).success)
        assertEquals(listOf(2), scheduler.cancelled)
        assertEquals(listOf(1), repository.listPending().map { it.id })
    }

    @Test fun `boot completed restores and unrelated broadcasts do nothing`() {
        var restores = 0
        assertFalse(ScheduledActionBootHandler.handle("other") { restores++ })
        assertTrue(ScheduledActionBootHandler.handle(Intent.ACTION_BOOT_COMPLETED) { restores++ })
        assertEquals(1, restores)
    }

    private class FakeScheduler : ScheduledActionScheduler {
        val scheduled = mutableListOf<Int>(); val cancelled = mutableListOf<Int>()
        override fun schedule(action: ScheduledAction) = true.also { scheduled += action.id }
        override fun cancel(id: Int) { cancelled += id }
    }

    private class FakeRepository : ScheduledActionRepository {
        val records = mutableListOf<ScheduledAction>()
        override fun listPending() = records.filter { it.status == ScheduledActionStatus.PENDING }.sortedBy { it.executeAt }
        override fun create(action: DeviceAction, executeAt: Long, createdAt: Long) = ScheduledAction(records.size + 1, action, executeAt, createdAt, ScheduledActionStatus.PENDING).also(records::add)
        override fun claim(id: Int): ScheduledAction? {
            val index = records.indexOfFirst { it.id == id && it.status == ScheduledActionStatus.PENDING }; if (index < 0) return null
            return records[index].also { records[index] = it.copy(status = ScheduledActionStatus.EXECUTED) }
        }
        override fun updateStatus(id: Int, status: ScheduledActionStatus): Boolean {
            val index = records.indexOfFirst { it.id == id }; if (index < 0) return false
            records[index] = records[index].copy(status = status); return true
        }
    }
}
