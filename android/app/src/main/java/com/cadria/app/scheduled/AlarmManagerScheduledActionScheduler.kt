package com.cadria.app.scheduled

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build

class AlarmManagerScheduledActionScheduler(private val context: Context) : ScheduledActionScheduler {
    private val manager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(action: ScheduledAction): Boolean = runCatching {
        val operation = pendingIntent(action.id)
        val trigger = maxOf(action.executeAt, System.currentTimeMillis() + 1_000)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
        } else manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
        true
    }.getOrDefault(false)

    override fun cancel(id: Int) { manager.cancel(pendingIntent(id)) }

    private fun pendingIntent(id: Int) = PendingIntent.getBroadcast(
        context, REQUEST_OFFSET + id,
        Intent(context, ScheduledActionReceiver::class.java).setAction(ACTION_FIRE).putExtra(EXTRA_ID, id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val ACTION_FIRE = "com.cadria.app.scheduled.FIRE"
        const val EXTRA_ID = "scheduled_action_id"
        private const val REQUEST_OFFSET = 100_000
    }
}
