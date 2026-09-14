package com.cadria.app.scheduled

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ScheduledActionBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        ScheduledActionBootHandler.handle(intent.action) {
            ScheduledActionRestorer(SharedPreferencesScheduledActionRepository(context), AlarmManagerScheduledActionScheduler(context)).restore()
        }
    }
}

internal object ScheduledActionBootHandler {
    fun handle(action: String?, restore: () -> Unit): Boolean {
        if (action != Intent.ACTION_BOOT_COMPLETED) return false
        restore()
        return true
    }
}
