package com.cadria.app.device.alarm

import com.cadria.app.network.DeviceAction

sealed interface ClockRequest {
    val label: String?

    data class Alarm(
        val hour: Int,
        val minute: Int,
        val dayOffset: Int?,
        override val label: String?,
    ) : ClockRequest

    data class Timer(
        val durationSeconds: Int,
        override val label: String?,
    ) : ClockRequest
}

sealed interface ClockRequestResult {
    data class Valid(val request: ClockRequest) : ClockRequestResult
    data class Invalid(val message: String) : ClockRequestResult
}

object AlarmModels {
    fun from(action: DeviceAction): ClockRequestResult = when (action.type) {
        "SET_ALARM" -> {
            val hour = action.hour
            val minute = action.minute
            val dayOffset = action.dayOffset
            if (hour == null || minute == null || hour !in 0..23 || minute !in 0..59 ||
                (dayOffset != null && dayOffset !in 0..1)
            ) {
                ClockRequestResult.Invalid("No entendí para qué hora quieres la alarma.")
            } else {
                ClockRequestResult.Valid(ClockRequest.Alarm(hour, minute, dayOffset, action.label))
            }
        }
        "SET_TIMER" -> {
            val seconds = action.durationSeconds
            if (seconds == null || seconds !in 1..MAX_TIMER_SECONDS) {
                ClockRequestResult.Invalid("La duración del temporizador no es válida.")
            } else {
                ClockRequestResult.Valid(ClockRequest.Timer(seconds, action.label))
            }
        }
        else -> ClockRequestResult.Invalid("La acción de reloj no es válida.")
    }

    const val MAX_TIMER_SECONDS = 86_400
}
