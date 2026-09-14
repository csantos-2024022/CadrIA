package com.cadria.app.scheduled

class ScheduledActionRestorer(
    private val repository: ScheduledActionRepository,
    private val scheduler: ScheduledActionScheduler,
    private val now: () -> Long = System::currentTimeMillis,
) {
    fun restore(): Int {
        var restored = 0
        repository.listPending().forEach { action ->
            if (action.executeAt <= now()) repository.updateStatus(action.id, ScheduledActionStatus.FAILED)
            else if (scheduler.schedule(action)) restored++
            else repository.updateStatus(action.id, ScheduledActionStatus.FAILED)
        }
        return restored
    }
}
