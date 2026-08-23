package com.cadria.app.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

class AlarmManagerReminderScheduler(private val context: Context) : ReminderScheduler {
    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(reminder: Reminder): ScheduleResult = runCatching {
        val trigger = maxOf(reminder.triggerAt, System.currentTimeMillis() + 1_000)
        val operation = pendingIntent(reminder.id)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        if (exact) manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
        else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
        ScheduleResult(true, exact)
    }.getOrDefault(ScheduleResult(false, false))

    override fun cancel(id: Int) { manager.cancel(pendingIntent(id)) }

    private fun pendingIntent(id: Int) = PendingIntent.getBroadcast(
        context, id,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object { const val ACTION_FIRE = "com.cadria.app.reminders.FIRE"; const val EXTRA_ID = "reminder_id" }
}
