package com.cadria.app.wakeword

import android.content.Context
import com.rementia.openwakeword.lib.WakeWordEngine
import com.rementia.openwakeword.lib.model.DetectionMode
import com.rementia.openwakeword.lib.model.WakeWordModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Experimental foreground-only score observer. It intentionally exposes no
 * detection callback, so neither model can activate STT or any assistant turn.
 */
class WakeWordLabController(context: Context) {
    private val appContext = context.applicationContext
    private val lifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val engineMutex = Mutex()
    private val aggregator = WakeWordLabAggregator()
    private val _state = MutableStateFlow(WakeWordLabState())

    val state: StateFlow<WakeWordLabState> = _state.asStateFlow()

    private var engine: WakeWordEngine? = null
    private var engineJob: Job? = null
    private var scoreJob: Job? = null
    private var lastPublishedAt = 0L

    suspend fun start() = withContext(Dispatchers.Default) {
        engineMutex.withLock {
            if (engine != null) return@withLock
            val ownedEngineJob = SupervisorJob()
            val ownedScope = CoroutineScope(ownedEngineJob + Dispatchers.Default)
            val newEngine = WakeWordEngine(
                context = appContext,
                models = listOf(
                    WakeWordModel(STABLE_MODEL_NAME, STABLE_MODEL_ASSET, threshold = 0.50f),
                    WakeWordModel(EXPERIMENTAL_MODEL_NAME, EXPERIMENTAL_MODEL_ASSET, threshold = 0.50f),
                ),
                detectionMode = DetectionMode.SINGLE_BEST,
                scope = ownedScope,
            )

            engine = newEngine
            engineJob = ownedEngineJob
            scoreJob = lifecycleScope.launch {
                newEngine.scores.collect { event ->
                    if (event.model.name != EXPERIMENTAL_MODEL_NAME) return@collect
                    val next = aggregator.record(event.score, event.timestamp)
                    val now = event.timestamp
                    if (now - lastPublishedAt >= UI_UPDATE_INTERVAL_MS || next.shadowCounts != _state.value.shadowCounts) {
                        lastPublishedAt = now
                        _state.value = next
                    }
                }
            }

            try {
                newEngine.start()
            } catch (error: Throwable) {
                scoreJob?.cancelAndJoin()
                scoreJob = null
                ownedEngineJob.cancelAndJoin()
                newEngine.release()
                engine = null
                engineJob = null
                throw error
            }
        }
    }

    suspend fun stopAndRelease() = withContext(Dispatchers.Default) {
        engineMutex.withLock {
            val currentEngine = engine ?: return@withLock
            val currentEngineJob = engineJob
            scoreJob?.cancelAndJoin()
            scoreJob = null
            currentEngine.stop()
            currentEngineJob?.cancelAndJoin()
            currentEngine.release()
            engine = null
            engineJob = null
        }
    }

    fun newAttempt() {
        _state.value = aggregator.newAttempt()
    }

    fun selectLabel(label: WakeWordLabLabel) {
        _state.value = aggregator.selectLabel(label)
    }

    suspend fun destroy() {
        stopAndRelease()
        lifecycleScope.cancel()
    }

    private companion object {
        const val STABLE_MODEL_NAME = "Hey Jarvis"
        const val STABLE_MODEL_ASSET = "hey_jarvis_v0.1.onnx"
        const val EXPERIMENTAL_MODEL_NAME = "CadrIA v0.2"
        const val EXPERIMENTAL_MODEL_ASSET = "cadria_v0.2.onnx"
        const val UI_UPDATE_INTERVAL_MS = 100L
    }
}
