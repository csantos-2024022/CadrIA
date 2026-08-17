package com.cadria.app.wakeword

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundWakeWordStateTest {
    @Test
    fun microphoneOwnershipMatchesServiceTransitions() {
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.STARTING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.LISTENING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.RELEASING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_STARTING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_LISTENING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_RESULT).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_ERROR).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.TURN_PROCESSING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.TTS_SPEAKING).ownsMicrophone)
        assertTrue(BackgroundWakeWordStatus(true, BackgroundWakeWordState.RESTORING_WAKE).ownsMicrophone)
        assertFalse(
            BackgroundWakeWordStatus(true, BackgroundWakeWordState.PAUSED_FOR_FOREGROUND)
                .ownsMicrophone
        )
        // Reserva lógica del siguiente turno: impide que la Activity abra
        // otro recognizer mientras el servicio espera confirmación.
        assertTrue(
            BackgroundWakeWordStatus(true, BackgroundWakeWordState.AWAITING_USER)
                .ownsMicrophone
        )
    }

    @Test
    fun stoppedStatusDisablesBackgroundMode() {
        val status = BackgroundWakeWordStatus()
        assertFalse(status.modeEnabled)
        assertFalse(status.ownsMicrophone)
    }
}
