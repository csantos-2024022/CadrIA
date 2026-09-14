package com.cadria.app.scheduled

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.device.DeviceActionExecutor

class ScheduledActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmManagerScheduledActionScheduler.EXTRA_ID, -1)
        if (id < 1) return
        val repository = SharedPreferencesScheduledActionRepository(context)
        val scheduled = repository.claim(id) ?: return
        val result = DeviceActionExecutor.execute(context, scheduled.action, DeviceActionExecutionMode.BACKGROUND_NOTIFICATION)
        repository.updateStatus(id, if (result.success) ScheduledActionStatus.EXECUTED else ScheduledActionStatus.FAILED)
    }
}
