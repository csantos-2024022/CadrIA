package com.cadria.app.scheduled

import com.cadria.app.network.DeviceAction

enum class ScheduledActionStatus { PENDING, EXECUTED, CANCELLED, FAILED }

data class ScheduledAction(
    val id: Int,
    val action: DeviceAction,
    val executeAt: Long,
    val createdAt: Long,
    val status: ScheduledActionStatus,
)

interface ScheduledActionRepository {
    fun listPending(): List<ScheduledAction>
    fun create(action: DeviceAction, executeAt: Long, createdAt: Long): ScheduledAction
    fun claim(id: Int): ScheduledAction?
    fun updateStatus(id: Int, status: ScheduledActionStatus): Boolean
}

interface ScheduledActionScheduler {
    fun schedule(action: ScheduledAction): Boolean
    fun cancel(id: Int)
}
