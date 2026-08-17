package com.cadria.app.wakeword

enum class WakeWordLabLabel(val displayName: String) {
    CADRIA("CadrIA"),
    CADA_DIA("cada día"),
    CADERA("cadera"),
    ADRIAN("Adrián"),
    CAERIA("caería"),
    CADIZ("Cádiz"),
    SILENCE_NOISE("silencio/ruido"),
}

data class WakeWordLabState(
    val currentScore: Float = 0f,
    val recentPeak: Float = 0f,
    val attemptPeak: Float = 0f,
    val sessionMaximum: Float = 0f,
    val attemptNumber: Int = 1,
    val selectedLabel: WakeWordLabLabel = WakeWordLabLabel.CADRIA,
    val shadowCounts: Map<Float, Int> = SHADOW_THRESHOLDS.associateWith { 0 },
)

val SHADOW_THRESHOLDS = listOf(0.30f, 0.40f, 0.50f, 0.60f, 0.70f)

internal class WakeWordLabAggregator(
    private val recentWindowMs: Long = 3_000L,
) {
    private val recentScores = ArrayDeque<Pair<Long, Float>>()
    private val countedThresholds = mutableSetOf<Float>()
    private var state = WakeWordLabState()

    fun record(score: Float, timestampMs: Long): WakeWordLabState {
        val safeScore = score.coerceIn(0f, 1f)
        recentScores.addLast(timestampMs to safeScore)
        while (recentScores.firstOrNull()?.first?.let { timestampMs - it > recentWindowMs } == true) {
            recentScores.removeFirst()
        }

        val counts = state.shadowCounts.toMutableMap()
        SHADOW_THRESHOLDS.forEach { threshold ->
            if (safeScore >= threshold && countedThresholds.add(threshold)) {
                counts[threshold] = counts.getValue(threshold) + 1
            }
        }

        state = state.copy(
            currentScore = safeScore,
            recentPeak = recentScores.maxOfOrNull { it.second } ?: safeScore,
            attemptPeak = maxOf(state.attemptPeak, safeScore),
            sessionMaximum = maxOf(state.sessionMaximum, safeScore),
            shadowCounts = counts,
        )
        return state
    }

    fun newAttempt(): WakeWordLabState {
        countedThresholds.clear()
        state = state.copy(
            currentScore = 0f,
            attemptPeak = 0f,
            attemptNumber = state.attemptNumber + 1,
        )
        return state
    }

    fun selectLabel(label: WakeWordLabLabel): WakeWordLabState {
        state = state.copy(selectedLabel = label)
        return state
    }
}
