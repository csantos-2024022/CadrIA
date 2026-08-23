package com.cadria.app.reminders

class ReminderRestorer(
    private val repository: ReminderRepository,
    private val scheduler: ReminderScheduler,
) {
    fun restore(): Int = repository.listScheduled().count { scheduler.schedule(it).scheduled }
}
