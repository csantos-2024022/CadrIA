package com.cadria.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import com.cadria.app.memory.MemoryItem

data class DeviceAction(
    val type: String,
    val target: String? = null,
    val query: String? = null,
    val number: String? = null,
    val phoneLabel: String? = null,
    val hour: Int? = null,
    val minute: Int? = null,
    val dayOffset: Int? = null,
    val durationSeconds: Int? = null,
    val label: String? = null,
    val videoId: String? = null,
    val text: String? = null,
    val triggerAt: String? = null,
)

data class ChatResponse(
    val reply: String,
    val action: DeviceAction? = null,
    val awaitingFollowUp: Boolean = false,
)

object BackendClient {

    private const val BASE_URL = "http://192.168.0.7:3000"

    suspend fun listMemories(): Result<List<MemoryItem>> = memoryRequest("/memory", "GET").mapCatching { json ->
        val array = json.getJSONArray("memories")
        List(array.length()) { index -> parseMemory(array.getJSONObject(index)) }
    }

    suspend fun updateMemory(id: Int, value: String): Result<MemoryItem> =
        memoryRequest("/memory/$id", "PATCH", JSONObject().put("value", value)).mapCatching {
            parseMemory(it.getJSONObject("memory"))
        }

    suspend fun deleteMemory(id: Int): Result<Unit> = memoryRequest("/memory/$id", "DELETE").map { Unit }

    suspend fun deleteAllMemories(): Result<Int> = memoryRequest(
        "/memory", "DELETE", JSONObject().put("confirmation", "BORRAR TODA MI MEMORIA"),
    ).mapCatching { it.getInt("deleted") }

    suspend fun getMemorySuggestionsEnabled(): Result<Boolean> =
        memoryRequest("/memory/settings", "GET").mapCatching { it.getBoolean("memorySuggestionsEnabled") }

    suspend fun setMemorySuggestionsEnabled(enabled: Boolean): Result<Boolean> = memoryRequest(
        "/memory/settings", "PATCH", JSONObject().put("memorySuggestionsEnabled", enabled),
    ).mapCatching { it.getBoolean("memorySuggestionsEnabled") }

    private suspend fun memoryRequest(path: String, method: String, body: JSONObject? = null): Result<JSONObject> =
        withContext(Dispatchers.IO) {
            runCatching {
                val connection = URL("$BASE_URL$path").openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                configureJsonRequest(connection, method, body != null)
                if (body != null) {
                    connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                }
                val code = connection.responseCode
                val stream = if (code in 200..299) connection.inputStream else connection.errorStream
                val response = stream.bufferedReader().readText()
                connection.disconnect()
                if (code !in 200..299) throw IllegalStateException("HTTP $code")
                JSONObject(response)
            }
        }

    private fun parseMemory(json: JSONObject) = MemoryItem(
        id = json.getInt("id"),
        key = json.getString("key"),
        value = json.getString("value"),
        category = json.getString("category"),
        updatedAt = json.getString("updatedAt"),
    )

    suspend fun checkHealth(): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val connection =
                    URL("$BASE_URL/health").openConnection() as HttpURLConnection

                connection.requestMethod = "GET"
                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                val code = connection.responseCode
                val body = connection.inputStream
                    .bufferedReader()
                    .readText()

                connection.disconnect()

                if (code == 200) {
                    Result.success(body)
                } else {
                    Result.failure(
                        Exception("HTTP $code: $body")
                    )
                }

            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun sendMessage(
        message: String
    ): Result<ChatResponse> =
        withContext(Dispatchers.IO) {

            try {
                val connection =
                    URL("$BASE_URL/chat").openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                connection.connectTimeout = 10000
                connection.readTimeout = 30000

                val requestBody = JSONObject()
                    .apply {
                        put("message", message)
                    }
                    .toString()

                connection.outputStream.use { output ->
                    output.write(
                        requestBody.toByteArray(
                            Charsets.UTF_8
                        )
                    )
                }

                val code = connection.responseCode

                val stream =
                    if (code in 200..299)
                        connection.inputStream
                    else
                        connection.errorStream

                val responseText =
                    stream.bufferedReader().readText()

                connection.disconnect()

                if (code == 200) {

                    val json = JSONObject(responseText)

                    val actionJson =
                        json.optJSONObject("action")

                    val action: DeviceAction? =
                        if (actionJson != null) {

                            val targetValue =
                                actionJson
                                    .optString("target")
                                    .takeIf { it.isNotBlank() }

                            DeviceAction(
                                type = actionJson.getString("type"),
                                target = targetValue,
                                query = actionJson.optString("query").takeIf { it.isNotBlank() },
                                number = actionJson.optString("number").takeIf { it.isNotBlank() },
                                phoneLabel = actionJson.optString("phoneLabel").takeIf { it.isNotBlank() },
                                hour = actionJson.optIntOrNull("hour"),
                                minute = actionJson.optIntOrNull("minute"),
                                dayOffset = actionJson.optIntOrNull("dayOffset"),
                                durationSeconds = actionJson.optIntOrNull("durationSeconds"),
                                label = actionJson.optString("label").takeIf { it.isNotBlank() },
                                videoId = actionJson.optString("videoId").takeIf { it.isNotBlank() },
                                text = actionJson.optString("text").takeIf { it.isNotBlank() },
                                triggerAt = actionJson.optString("triggerAt").takeIf { it.isNotBlank() },
                            )

                        } else {
                            null
                        }

                    Result.success(
                        ChatResponse(
                            reply = json.getString("reply"),
                            action = action,
                            awaitingFollowUp = json.optBoolean("awaitingFollowUp", false),
                        )
                    )

                } else {

                    Result.failure(
                        Exception(
                            "HTTP $code: $responseText"
                        )
                    )
                }

            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun syncNotifications(
        notifications: List<JSONObject>
    ): Result<String> =
        withContext(Dispatchers.IO) {

            try {
                val connection =
                    URL("$BASE_URL/notifications/sync")
                        .openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                connection.connectTimeout = 5000
                connection.readTimeout = 5000

                val body = JSONObject().apply {
                    put(
                        "notifications",
                        org.json.JSONArray(notifications)
                    )
                }.toString()

                connection.outputStream.use { output ->
                    output.write(
                        body.toByteArray(
                            Charsets.UTF_8
                        )
                    )
                }

                val code = connection.responseCode

                val stream =
                    if (code in 200..299)
                        connection.inputStream
                    else
                        connection.errorStream

                val responseText =
                    stream.bufferedReader().readText()

                connection.disconnect()

                if (code == 200) {
                    Result.success(responseText)
                } else {
                    Result.failure(
                        Exception(
                            "HTTP $code: $responseText"
                        )
                    )
                }

            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun exchangeGoogleAuthCode(
        code: String
    ): Result<String> =
        withContext(Dispatchers.IO) {

            try {
                val connection =
                    URL("$BASE_URL/oauth/google/exchange")
                        .openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type",
                    "application/json; charset=utf-8"
                )

                connection.connectTimeout = 10000
                connection.readTimeout = 10000

                val body = JSONObject()
                    .apply {
                        put("code", code)
                    }
                    .toString()

                connection.outputStream.use { output ->
                    output.write(
                        body.toByteArray(
                            Charsets.UTF_8
                        )
                    )
                }

                val responseCode =
                    connection.responseCode

                val stream =
                    if (responseCode in 200..299)
                        connection.inputStream
                    else
                        connection.errorStream

                val responseText =
                    stream.bufferedReader().readText()

                connection.disconnect()

                if (responseCode == 200) {
                    Result.success(responseText)
                } else {
                    Result.failure(
                        Exception(
                            "HTTP $responseCode: $responseText"
                        )
                    )
                }

            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}

internal fun configureJsonRequest(
    connection: HttpURLConnection,
    method: String,
    hasBody: Boolean,
) {
    connection.requestMethod = method
    if (hasBody) {
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
    }
}

private fun JSONObject.optIntOrNull(name: String): Int? =
    if (has(name) && !isNull(name)) optInt(name) else null
