package com.cadria.app.device.alarm

import com.cadria.app.network.DeviceAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmModelsTest {
    @Test
    fun `crea alarma estructurada valida`() {
        val result = AlarmModels.from(DeviceAction("SET_ALARM", hour = 7, minute = 30, dayOffset = 1))

        assertEquals(
            ClockRequestResult.Valid(ClockRequest.Alarm(7, 30, 1, null)),
            result,
        )
    }

    @Test
    fun `rechaza hora invalida o ausente`() {
        assertTrue(AlarmModels.from(DeviceAction("SET_ALARM", hour = 25, minute = 0)) is ClockRequestResult.Invalid)
        assertTrue(AlarmModels.from(DeviceAction("SET_ALARM", hour = 7)) is ClockRequestResult.Invalid)
    }

    @Test
    fun `crea temporizador estructurado valido`() {
        val result = AlarmModels.from(DeviceAction("SET_TIMER", durationSeconds = 4_800))

        assertEquals(
            ClockRequestResult.Valid(ClockRequest.Timer(4_800, null)),
            result,
        )
    }

    @Test
    fun `rechaza temporizadores fuera del rango`() {
        assertTrue(AlarmModels.from(DeviceAction("SET_TIMER", durationSeconds = 0)) is ClockRequestResult.Invalid)
        assertTrue(
            AlarmModels.from(DeviceAction("SET_TIMER", durationSeconds = 86_401)) is ClockRequestResult.Invalid
        )
    }
}
