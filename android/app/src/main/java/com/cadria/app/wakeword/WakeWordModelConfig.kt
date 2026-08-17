package com.cadria.app.wakeword

internal object WakeWordModelConfig {
    const val NAME = "CadrIA"
    const val ASSET = "cadria_v0.2.onnx"
    const val THRESHOLD = 0.50f
}

/** Prevents repeated frames from starting more than one assistant turn. */
internal class WakeWordActivationGate(
    private val cooldownMs: Long = 2_000L,
) {
    private var lastActivationAt: Long? = null

    fun accept(timestampMs: Long): Boolean {
        val previous = lastActivationAt
        if (previous != null && timestampMs - previous < cooldownMs) return false
        lastActivationAt = timestampMs
        return true
    }
}
