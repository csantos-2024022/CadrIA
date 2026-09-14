package com.cadria.app.scheduled

import android.content.Context
import com.cadria.app.network.DeviceAction
import org.json.JSONArray
import org.json.JSONObject

class SharedPreferencesScheduledActionRepository(context: Context) : ScheduledActionRepository {
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized override fun listPending() = readAll().filter { it.status == ScheduledActionStatus.PENDING }.sortedBy { it.executeAt }

    @Synchronized override fun create(action: DeviceAction, executeAt: Long, createdAt: Long): ScheduledAction {
        val records = readAll().toMutableList()
        records.firstOrNull { it.status == ScheduledActionStatus.PENDING && it.action == action && kotlin.math.abs(it.executeAt - executeAt) < 30_000 }?.let { return it }
        val record = ScheduledAction((records.maxOfOrNull { it.id } ?: 0) + 1, action, executeAt, createdAt, ScheduledActionStatus.PENDING)
        records += record
        writeAll(records)
        return record
    }

    @Synchronized override fun claim(id: Int): ScheduledAction? {
        val records = readAll().toMutableList()
        val index = records.indexOfFirst { it.id == id && it.status == ScheduledActionStatus.PENDING }
        if (index < 0) return null
        val claimed = records[index]
        records[index] = claimed.copy(status = ScheduledActionStatus.EXECUTED)
        writeAll(records)
        return claimed
    }

    @Synchronized override fun updateStatus(id: Int, status: ScheduledActionStatus): Boolean {
        val records = readAll().toMutableList()
        val index = records.indexOfFirst { it.id == id }
        if (index < 0) return false
        records[index] = records[index].copy(status = status)
        writeAll(records)
        return true
    }

    private fun readAll(): List<ScheduledAction> = runCatching {
        val array = JSONArray(preferences.getString(KEY_RECORDS, "[]"))
        List(array.length()) { index -> parse(array.getJSONObject(index)) }
    }.getOrDefault(emptyList())

    private fun parse(item: JSONObject) = ScheduledAction(
        id = item.getInt("id"),
        action = DeviceAction(
            type = item.getString("actionType"),
            target = item.optString("target").takeIf(String::isNotBlank),
            query = item.optString("query").takeIf(String::isNotBlank),
            videoId = item.optString("videoId").takeIf(String::isNotBlank),
        ),
        executeAt = item.getLong("executeAt"), createdAt = item.getLong("createdAt"),
        status = ScheduledActionStatus.valueOf(item.getString("status")),
    )

    private fun writeAll(records: List<ScheduledAction>) {
        val array = JSONArray()
        records.forEach { record ->
            array.put(JSONObject()
                .put("id", record.id).put("actionType", record.action.type)
                .put("target", record.action.target).put("query", record.action.query).put("videoId", record.action.videoId)
                .put("executeAt", record.executeAt).put("createdAt", record.createdAt).put("status", record.status.name))
        }
        preferences.edit().putString(KEY_RECORDS, array.toString()).commit()
    }

    private companion object { const val PREFERENCES = "cadria_scheduled_actions"; const val KEY_RECORDS = "records" }
}
