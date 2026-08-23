package com.cadria.app.reminders

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class SharedPreferencesReminderRepository(context: Context) : ReminderRepository {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    override fun listScheduled(): List<Reminder> = readAll().filter { it.status == ReminderStatus.SCHEDULED }.sortedBy { it.triggerAt }

    @Synchronized
    override fun create(text: String, triggerAt: Long, createdAt: Long): Reminder {
        val records = readAll().toMutableList()
        records.firstOrNull {
            it.status == ReminderStatus.SCHEDULED && it.text.equals(text, ignoreCase = true) && kotlin.math.abs(it.triggerAt - triggerAt) < 60_000
        }?.let { return it }
        val reminder = Reminder((records.maxOfOrNull { it.id } ?: 0) + 1, text, triggerAt, createdAt, ReminderStatus.SCHEDULED)
        records += reminder
        writeAll(records)
        return reminder
    }

    @Synchronized
    override fun findScheduled(id: Int): Reminder? = listScheduled().firstOrNull { it.id == id }

    @Synchronized
    override fun updateStatus(id: Int, status: ReminderStatus): Boolean {
        val records = readAll().toMutableList()
        val index = records.indexOfFirst { it.id == id && it.status == ReminderStatus.SCHEDULED }
        if (index < 0) return false
        records[index] = records[index].copy(status = status)
        writeAll(records)
        return true
    }

    private fun readAll(): List<Reminder> = runCatching {
        val array = JSONArray(preferences.getString(KEY_RECORDS, "[]"))
        List(array.length()) { index ->
            val item = array.getJSONObject(index)
            Reminder(item.getInt("id"), item.getString("text"), item.getLong("triggerAt"), item.getLong("createdAt"), ReminderStatus.valueOf(item.getString("status")))
        }
    }.getOrDefault(emptyList())

    private fun writeAll(records: List<Reminder>) {
        val array = JSONArray()
        records.forEach { reminder -> array.put(JSONObject().put("id", reminder.id).put("text", reminder.text).put("triggerAt", reminder.triggerAt).put("createdAt", reminder.createdAt).put("status", reminder.status.name)) }
        preferences.edit().putString(KEY_RECORDS, array.toString()).commit()
    }

    private companion object { const val PREFERENCES = "cadria_reminders"; const val KEY_RECORDS = "records" }
}
