package com.cadria.app.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(AlarmManagerReminderScheduler.EXTRA_ID, -1)
        if (id < 1) return
        val repository = SharedPreferencesReminderRepository(context)
        val reminder = repository.findScheduled(id) ?: return
        ReminderNotification(context).show(reminder)
        repository.updateStatus(id, ReminderStatus.COMPLETED)
    }
}
