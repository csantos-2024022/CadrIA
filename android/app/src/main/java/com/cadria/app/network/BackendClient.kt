package com.cadria.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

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
)

data class ChatResponse(
    val reply: String,
    val action: DeviceAction? = null
)

object BackendClient {

    private const val BASE_URL = "http://192.168.0.7:3000"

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
                            )

                        } else {
                            null
                        }

                    Result.success(
                        ChatResponse(
                            reply = json.getString("reply"),
                            action = action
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

private fun JSONObject.optIntOrNull(name: String): Int? =
    if (has(name) && !isNull(name)) optInt(name) else null
