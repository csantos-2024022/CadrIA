package com.cadria.app.wakeword

import org.junit.Assert.assertEquals
import org.junit.Test

class WakeWordLabAggregatorTest {
    @Test
    fun recordsPeaksAndCountsEachThresholdOncePerAttempt() {
        val aggregator = WakeWordLabAggregator()

        aggregator.record(0.42f, 1_000L)
        val state = aggregator.record(0.65f, 1_100L)
        aggregator.record(0.80f, 1_200L)

        assertEquals(0.65f, state.attemptPeak)
        assertEquals(1, state.shadowCounts.getValue(0.30f))
        assertEquals(1, state.shadowCounts.getValue(0.40f))
        assertEquals(1, state.shadowCounts.getValue(0.50f))
        assertEquals(1, state.shadowCounts.getValue(0.60f))
        assertEquals(0, state.shadowCounts.getValue(0.70f))
    }

    @Test
    fun newAttemptResetsAttemptPeakButKeepsSessionAndCounters() {
        val aggregator = WakeWordLabAggregator()
        aggregator.record(0.72f, 1_000L)

        val reset = aggregator.newAttempt()
        val next = aggregator.record(0.51f, 2_000L)

        assertEquals(0f, reset.attemptPeak)
        assertEquals(0.72f, next.sessionMaximum)
        assertEquals(0.51f, next.attemptPeak)
        assertEquals(2, next.shadowCounts.getValue(0.50f))
        assertEquals(1, next.shadowCounts.getValue(0.60f))
    }

    @Test
    fun recentPeakDropsScoresOutsideThreeSecondWindow() {
        val aggregator = WakeWordLabAggregator()
        aggregator.record(0.9f, 1_000L)

        val state = aggregator.record(0.2f, 4_001L)

        assertEquals(0.2f, state.recentPeak)
        assertEquals(0.9f, state.sessionMaximum)
    }
}
