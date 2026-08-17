package com.cadria.app.wakeword

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WakeWordActivationGateTest {
    @Test
    fun approvedCadriaModelIsTheOnlyProductionConfiguration() {
        assertEquals("CadrIA", WakeWordModelConfig.NAME)
        assertEquals("cadria_v0.2.onnx", WakeWordModelConfig.ASSET)
        assertEquals(0.50f, WakeWordModelConfig.THRESHOLD)
    }

    @Test
    fun cadriaProducesOneActivation() {
        val gate = WakeWordActivationGate()

        assertTrue(gate.accept(1_000L))
    }

    @Test
    fun repeatedFramesWithinCooldownProduceOneActivation() {
        val gate = WakeWordActivationGate()

        assertTrue(gate.accept(1_000L))
        assertFalse(gate.accept(1_001L))
        assertFalse(gate.accept(2_999L))
    }

    @Test
    fun cadriaCanActivateAgainAfterCooldown() {
        val gate = WakeWordActivationGate()

        assertTrue(gate.accept(1_000L))
        assertTrue(gate.accept(3_000L))
        assertTrue(gate.accept(5_000L))
    }
}
