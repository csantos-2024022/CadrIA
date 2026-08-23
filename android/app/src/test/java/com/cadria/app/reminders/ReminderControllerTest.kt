package com.cadria.app.reminders

import com.cadria.app.network.DeviceAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReminderControllerTest {
    private val now = 1_800_000_000_000L

    @Test
    fun `creates persists and schedules a future reminder`() {
        val repository = Repository()
        val scheduler = Scheduler()
        val result = controller(repository, scheduler).execute(create(now + 60_000, "Comprar pan"))
        assertTrue(result.success)
        assertEquals("Comprar pan", repository.listScheduled().single().text)
        assertEquals(repository.listScheduled().single().id, scheduler.scheduled.single())
    }

    @Test
    fun `rejects invalid or past trigger`() {
        val controller = controller(Repository(), Scheduler())
        assertFalse(controller.execute(DeviceAction(type = "CREATE_REMINDER", text = "x", triggerAt = "invalid")).success)
        assertFalse(controller.execute(create(now - 1, "Pasado")).success)
    }

    @Test
    fun `notification denial prevents persistence and scheduling`() {
        val repository = Repository(); val scheduler = Scheduler()
        val result = ReminderController(null, repository, scheduler, { now }, { false }).execute(create(now + 1_000, "x"))
        assertEquals(android.Manifest.permission.POST_NOTIFICATIONS, result.requiredPermission)
        assertTrue(repository.listScheduled().isEmpty()); assertTrue(scheduler.scheduled.isEmpty())
    }

    @Test
    fun `cancels unique match and refuses ambiguity`() {
        val repository = Repository().apply { create("Comprar pan", now + 1_000, now); create("Comprar pan integral", now + 2_000, now) }
        val scheduler = Scheduler(); val controller = controller(repository, scheduler)
        assertFalse(controller.execute(DeviceAction(type = "CANCEL_REMINDER", query = "comprar pan")).success)
        assertTrue(controller.execute(DeviceAction(type = "CANCEL_REMINDER", query = "integral")).success)
        assertEquals(1, repository.listScheduled().size)
    }

    @Test
    fun `restores only scheduled reminders and completed does not return`() {
        val repository = Repository(); val first = repository.create("Uno", now + 1_000, now); repository.create("Dos", now + 2_000, now)
        repository.updateStatus(first.id, ReminderStatus.COMPLETED)
        val scheduler = Scheduler()
        assertEquals(1, ReminderRestorer(repository, scheduler).restore())
        assertEquals(1, scheduler.scheduled.size)
    }

    @Test
    fun `notification and pending identities are unique`() {
        val one = Reminder(1, "Uno", now, now, ReminderStatus.SCHEDULED)
        val two = Reminder(2, "Dos", now, now, ReminderStatus.SCHEDULED)
        assertNotEquals(ReminderNotification.payload(one).notificationId, ReminderNotification.payload(two).notificationId)
        assertEquals("Uno", ReminderNotification.payload(one).text)
    }

    private fun controller(repository: Repository, scheduler: Scheduler) =
        ReminderController(null, repository, scheduler, { now }, { true })
    private fun create(at: Long, text: String) = DeviceAction(type = "CREATE_REMINDER", text = text, triggerAt = java.time.Instant.ofEpochMilli(at).toString())

    private class Scheduler : ReminderScheduler {
        val scheduled = mutableListOf<Int>(); val cancelled = mutableListOf<Int>()
        override fun schedule(reminder: Reminder): ScheduleResult { scheduled += reminder.id; return ScheduleResult(true, true) }
        override fun cancel(id: Int) { cancelled += id }
    }
    private class Repository : ReminderRepository {
        private val records = mutableListOf<Reminder>(); private var next = 1
        override fun listScheduled() = records.filter { it.status == ReminderStatus.SCHEDULED }.sortedBy { it.triggerAt }
        override fun create(text: String, triggerAt: Long, createdAt: Long): Reminder = Reminder(next++, text, triggerAt, createdAt, ReminderStatus.SCHEDULED).also(records::add)
        override fun findScheduled(id: Int) = listScheduled().firstOrNull { it.id == id }
        override fun updateStatus(id: Int, status: ReminderStatus): Boolean { val index = records.indexOfFirst { it.id == id && it.status == ReminderStatus.SCHEDULED }; if (index < 0) return false; records[index] = records[index].copy(status = status); return true }
    }
}
