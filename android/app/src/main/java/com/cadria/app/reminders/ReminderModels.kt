package com.cadria.app.reminders

enum class ReminderStatus { SCHEDULED, COMPLETED, CANCELLED }

data class Reminder(
    val id: Int,
    val text: String,
    val triggerAt: Long,
    val createdAt: Long,
    val status: ReminderStatus,
)

interface ReminderRepository {
    fun listScheduled(): List<Reminder>
    fun create(text: String, triggerAt: Long, createdAt: Long): Reminder
    fun findScheduled(id: Int): Reminder?
    fun updateStatus(id: Int, status: ReminderStatus): Boolean
}

interface ReminderScheduler {
    fun schedule(reminder: Reminder): ScheduleResult
    fun cancel(id: Int)
}

data class ScheduleResult(val scheduled: Boolean, val exact: Boolean)
