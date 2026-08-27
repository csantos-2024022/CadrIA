package com.cadria.app.wakeword

internal val WAKE_WORD_LAB_THRESHOLDS = listOf(.40f, .45f, .50f, .55f, .60f, .65f, .70f, .75f, .80f)

internal data class WakeWordDiagnosticSnapshot(
    val currentScore: Float = 0f,
    val recentPeak: Float = 0f,
    val attemptPeak: Float = 0f,
    val sessionPeak: Float = 0f,
    val consecutiveHighFrames: Int = 0,
    val highDurationMs: Long = 0,
    val attempts: Int = 0,
    val shadowDetections: Map<Float, Int> = WAKE_WORD_LAB_THRESHOLDS.associateWith { 0 },
)

internal class WakeWordDiagnosticTracker(
    private val productionThreshold: Float = WakeWordModelConfig.THRESHOLD,
    private val recentWindowMs: Long = 3_000L,
    private val groupingCooldownMs: Long = 2_000L,
) {
    private val recent = ArrayDeque<Pair<Long, Float>>()
    private val shadowCounts = WAKE_WORD_LAB_THRESHOLDS.associateWithTo(linkedMapOf()) { 0 }
    private val lastShadowAt = mutableMapOf<Float, Long>()
    private var current = 0f
    private var attemptPeak = 0f
    private var sessionPeak = 0f
    private var consecutiveHighFrames = 0
    private var highRunStartedAt: Long? = null
    private var highDurationMs = 0L
    private var attempts = 0

    @Synchronized
    fun record(score: Float, timestampMs: Long) {
        val safeScore = score.coerceIn(0f, 1f)
        current = safeScore
        attemptPeak = maxOf(attemptPeak, safeScore)
        sessionPeak = maxOf(sessionPeak, safeScore)
        recent.addLast(timestampMs to safeScore)
        while (recent.firstOrNull()?.first?.let { timestampMs - it > recentWindowMs } == true) recent.removeFirst()

        if (safeScore > productionThreshold) {
            consecutiveHighFrames++
            val startedAt = highRunStartedAt ?: timestampMs.also { highRunStartedAt = it }
            highDurationMs = (timestampMs - startedAt).coerceAtLeast(0L) + SCORE_CADENCE_MS
        } else {
            consecutiveHighFrames = 0
            highRunStartedAt = null
            highDurationMs = 0L
        }

        WAKE_WORD_LAB_THRESHOLDS.forEach { threshold ->
            if (safeScore > threshold && timestampMs - (lastShadowAt[threshold] ?: Long.MIN_VALUE / 2) >= groupingCooldownMs) {
                shadowCounts[threshold] = shadowCounts.getValue(threshold) + 1
                lastShadowAt[threshold] = timestampMs
            }
        }
    }

    @Synchronized
    fun newAttempt() {
        attempts++
        attemptPeak = 0f
        consecutiveHighFrames = 0
        highRunStartedAt = null
        highDurationMs = 0L
    }

    @Synchronized
    fun reset() {
        recent.clear()
        shadowCounts.replaceAll { _, _ -> 0 }
        lastShadowAt.clear()
        current = 0f
        attemptPeak = 0f
        sessionPeak = 0f
        consecutiveHighFrames = 0
        highRunStartedAt = null
        highDurationMs = 0L
        attempts = 0
    }

    @Synchronized
    fun snapshot() = WakeWordDiagnosticSnapshot(
        currentScore = current,
        recentPeak = recent.maxOfOrNull { it.second } ?: 0f,
        attemptPeak = attemptPeak,
        sessionPeak = sessionPeak,
        consecutiveHighFrames = consecutiveHighFrames,
        highDurationMs = highDurationMs,
        attempts = attempts,
        shadowDetections = shadowCounts.toMap(),
    )

    private companion object {
        const val SCORE_CADENCE_MS = 80L
    }
}

internal enum class WakeWordRunMode(val activatesAssistant: Boolean) {
    PRODUCTION(true),
    DIAGNOSTIC_PASSIVE(false),
}
