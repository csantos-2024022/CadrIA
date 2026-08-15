package com.cadria.app.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object BackendClient {
    private const val BASE_URL = "http://192.168.0.7:3000"

    suspend fun checkHealth(): Result<String> = withContext(Dispatchers.IO) {
        try {
            val connection = URL("$BASE_URL/health").openConnection() as HttpURLConnection
            connection.requestMethod = "GET"
            connection.connectTimeout = 5000
            connection.readTimeout = 5000

            val code = connection.responseCode
            val body = connection.inputStream.bufferedReader().readText()
            connection.disconnect()

            if (code == 200) Result.success(body)
            else Result.failure(Exception("HTTP $code: $body"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun sendMessage(message: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val connection = URL("$BASE_URL/chat").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.connectTimeout = 10000
            // El agente puede tardar varios segundos si usa Tools o hace
            // varias rondas de llamadas al proveedor de IA.
            connection.readTimeout = 30000

            val requestBody = JSONObject().apply { put("message", message) }.toString()
            connection.outputStream.use { it.write(requestBody.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream.bufferedReader().readText()
            connection.disconnect()

            if (code == 200) {
                val json = JSONObject(responseText)
                Result.success(json.getString("reply"))
            } else {
                Result.failure(Exception("HTTP $code: $responseText"))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun syncNotifications(notifications: List<JSONObject>): Result<String> =
    withContext(Dispatchers.IO) {
        try {
            val connection = URL("$BASE_URL/notifications/sync").openConnection() as HttpURLConnection
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.connectTimeout = 5000
            connection.readTimeout = 5000

            val body = JSONObject().apply {
                put("notifications", org.json.JSONArray(notifications))
            }.toString()
            connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream.bufferedReader().readText()
            connection.disconnect()

            if (code == 200) Result.success(responseText)
            else Result.failure(Exception("HTTP $code: $responseText"))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}