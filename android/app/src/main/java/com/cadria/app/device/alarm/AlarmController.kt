package com.cadria.app.device.alarm

import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.DeviceAction
import java.time.LocalDateTime

enum class ClockExecutionMode { DIRECT, BACKGROUND_NOTIFICATION }

class AlarmController(
    private val context: Context,
    private val notifications: PendingClockNotification = PendingClockNotification(context),
) {
    fun execute(action: DeviceAction, mode: ClockExecutionMode): DeviceActionResult =
        when (val parsed = AlarmModels.from(action)) {
            is ClockRequestResult.Invalid -> DeviceActionResult(false, parsed.message)
            is ClockRequestResult.Valid -> execute(parsed.request, mode)
        }

    private fun execute(request: ClockRequest, mode: ClockExecutionMode): DeviceActionResult {
        if (request is ClockRequest.Alarm) {
            validateExplicitDay(request)?.let { return DeviceActionResult(false, it) }
        }

        val intent = buildIntent(request)
        if (context.packageManager.resolveActivity(intent, 0) == null) {
            return DeviceActionResult(false, "No encontré una aplicación de alarmas compatible.")
        }

        val description = describe(request)
        if (mode == ClockExecutionMode.BACKGROUND_NOTIFICATION) {
            val shown = notifications.show(intent, "Configurar $description", "Abrir reloj")
            return DeviceActionResult(
                shown,
                if (shown) "Preparé $description. Toca la notificación para confirmarlo."
                else "No pude mostrar la confirmación del reloj.",
            )
        }

        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            DeviceActionResult(true, successReply(request))
        }.getOrElse {
            DeviceActionResult(false, "No pude abrir la aplicación de alarmas.")
        }
    }

    private fun buildIntent(request: ClockRequest): Intent = when (request) {
        is ClockRequest.Alarm -> Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, request.hour)
            putExtra(AlarmClock.EXTRA_MINUTES, request.minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, request.label ?: "CadrIA")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        is ClockRequest.Timer -> Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, request.durationSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, request.label ?: "CadrIA")
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
    }

    private fun validateExplicitDay(alarm: ClockRequest.Alarm): String? {
        val dayOffset = alarm.dayOffset ?: return null
        val now = LocalDateTime.now()
        val requestedMinutes = alarm.hour * 60 + alarm.minute
        val currentMinutes = now.hour * 60 + now.minute
        return when {
            dayOffset == 0 && requestedMinutes <= currentMinutes ->
                "Esa hora de hoy ya pasó. No configuré ninguna alarma."
            dayOffset == 1 && requestedMinutes > currentMinutes ->
                "La aplicación de reloj no permite indicar mañana de forma segura para esa hora. No configuré ninguna alarma."
            else -> null
        }
    }

    private fun describe(request: ClockRequest): String = when (request) {
        is ClockRequest.Alarm -> "alarma para ${formatTime(request.hour, request.minute)}"
        is ClockRequest.Timer -> "temporizador para ${formatDuration(request.durationSeconds)}"
    }

    private fun successReply(request: ClockRequest): String = when (request) {
        is ClockRequest.Alarm -> "Alarma configurada para ${formatTime(request.hour, request.minute)}."
        is ClockRequest.Timer -> "Temporizador configurado para ${formatDuration(request.durationSeconds)}."
    }

    private fun formatTime(hour: Int, minute: Int): String {
        val period = when (hour) {
            in 0..11 -> "de la mañana"
            in 12..18 -> "de la tarde"
            else -> "de la noche"
        }
        val displayHour = when (val value = hour % 12) { 0 -> 12; else -> value }
        val minutes = if (minute == 0) "" else ":${minute.toString().padStart(2, '0')}"
        return "las $displayHour$minutes $period"
    }

    private fun formatDuration(seconds: Int): String {
        val hours = seconds / 3600
        val minutes = seconds % 3600 / 60
        val remainder = seconds % 60
        return buildList {
            if (hours > 0) add("$hours ${if (hours == 1) "hora" else "horas"}")
            if (minutes > 0) add("$minutes ${if (minutes == 1) "minuto" else "minutos"}")
            if (remainder > 0) add("$remainder ${if (remainder == 1) "segundo" else "segundos"}")
        }.joinToString(" y ")
    }
}
