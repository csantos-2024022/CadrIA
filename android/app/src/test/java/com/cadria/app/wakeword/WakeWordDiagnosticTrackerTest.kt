package com.cadria.app.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordDiagnosticTrackerTest {
    @Test fun `pico aislado queda visible como un solo frame`() {
        val tracker = WakeWordDiagnosticTracker()
        tracker.record(.91f, 1_000L)
        tracker.record(.10f, 1_080L)
        val snapshot = tracker.snapshot()
        assertEquals(.91f, snapshot.attemptPeak)
        assertEquals(0, snapshot.consecutiveHighFrames)
        assertEquals(0L, snapshot.highDurationMs)
    }

    @Test fun `frames consistentes acumulan evidencia temporal`() {
        val tracker = WakeWordDiagnosticTracker()
        tracker.record(.70f, 1_000L)
        tracker.record(.72f, 1_080L)
        tracker.record(.75f, 1_160L)
        val snapshot = tracker.snapshot()
        assertEquals(3, snapshot.consecutiveHighFrames)
        assertEquals(240L, snapshot.highDurationMs)
    }

    @Test fun `score igual al threshold no cuenta como deteccion`() {
        val tracker = WakeWordDiagnosticTracker()
        tracker.record(.50f, 1_000L)
        assertEquals(0, tracker.snapshot().consecutiveHighFrames)
        assertEquals(0, tracker.snapshot().shadowDetections.getValue(.50f))
    }

    @Test fun `cooldown agrupa frames de una misma pronunciacion`() {
        val tracker = WakeWordDiagnosticTracker()
        tracker.record(.80f, 1_000L)
        tracker.record(.82f, 1_080L)
        tracker.record(.84f, 2_999L)
        assertEquals(1, tracker.snapshot().shadowDetections.getValue(.50f))
        tracker.record(.80f, 3_000L)
        assertEquals(2, tracker.snapshot().shadowDetections.getValue(.50f))
    }

    @Test fun `pico reciente expira sin borrar maximo de sesion`() {
        val tracker = WakeWordDiagnosticTracker()
        tracker.record(.90f, 1_000L)
        tracker.record(.20f, 4_001L)
        assertEquals(.20f, tracker.snapshot().recentPeak)
        assertEquals(.90f, tracker.snapshot().sessionPeak)
    }

    @Test fun `nuevo intento y reset son deterministas`() {
        val tracker = WakeWordDiagnosticTracker()
        tracker.record(.70f, 1_000L)
        tracker.newAttempt()
        assertEquals(1, tracker.snapshot().attempts)
        assertEquals(0f, tracker.snapshot().attemptPeak)
        tracker.reset()
        assertEquals(WakeWordDiagnosticSnapshot(), tracker.snapshot())
    }

    @Test fun `lab es pasivo y produccion conserva activacion`() {
        assertFalse(WakeWordRunMode.DIAGNOSTIC_PASSIVE.activatesAssistant)
        assertTrue(WakeWordRunMode.PRODUCTION.activatesAssistant)
    }

    @Test fun `lab y produccion comparten modelo y thresholds auditados`() {
        assertEquals("cadria_v0.2.onnx", WakeWordModelConfig.ASSET)
        assertEquals(.50f, WakeWordModelConfig.THRESHOLD)
        assertEquals(listOf(.40f, .45f, .50f, .55f, .60f, .65f, .70f, .75f, .80f), WAKE_WORD_LAB_THRESHOLDS)
    }
}
