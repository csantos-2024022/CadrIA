package com.cadria.app.wakeword

import android.content.Context
import com.cadria.app.voice.WakeWordSession
import com.rementia.openwakeword.lib.WakeWordEngine
import com.rementia.openwakeword.lib.model.DetectionMode
import com.rementia.openwakeword.lib.model.WakeWordModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class InAppWakeWordController(
    context: Context,
    private val onScore: ((score: Float, timestampMs: Long) -> Unit)? = null,
    private val mode: WakeWordRunMode = WakeWordRunMode.PRODUCTION,
    private val onDetected: () -> Unit,
) : WakeWordSession {
    private val appContext = context.applicationContext
    private val lifecycleScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val engineMutex = Mutex()

    @Volatile
    private var engine: WakeWordEngine? = null
    private var engineJob: Job? = null
    private var detectionJob: Job? = null
    private var scoreJob: Job? = null

    override val isRunning: Boolean
        get() = engine != null

    override suspend fun start() = withContext(Dispatchers.Default) {
        engineMutex.withLock {
            if (engine != null) return@withLock

            val ownedEngineJob = SupervisorJob()
            val ownedEngineScope = CoroutineScope(ownedEngineJob + Dispatchers.Default)
            val activationGate = WakeWordActivationGate()
            val newEngine = WakeWordEngine(
                context = appContext,
                models = listOf(
                    WakeWordModel(
                        WakeWordModelConfig.NAME,
                        WakeWordModelConfig.ASSET,
                        threshold = WakeWordModelConfig.THRESHOLD,
                    ),
                ),
                detectionMode = DetectionMode.SINGLE_BEST,
                scope = ownedEngineScope,
            )

            engineJob = ownedEngineJob
            engine = newEngine
            if (mode.activatesAssistant) {
                detectionJob = lifecycleScope.launch {
                    newEngine.detections.collect { detection ->
                        if (activationGate.accept(detection.timestamp)) onDetected()
                    }
                }
            }
            scoreJob = onScore?.let { observer ->
                lifecycleScope.launch {
                    newEngine.scores.collect { score -> observer(score.score, score.timestamp) }
                }
            }

            try {
                newEngine.start()
            } catch (error: Throwable) {
                detectionJob?.cancelAndJoin()
                detectionJob = null
                scoreJob?.cancelAndJoin()
                scoreJob = null
                ownedEngineJob.cancelAndJoin()
                newEngine.release()
                engineJob = null
                engine = null
                throw error
            }
        }
    }

    override suspend fun stopAndRelease() = withContext(Dispatchers.Default) {
        engineMutex.withLock {
            val currentEngine = engine ?: return@withLock
            val currentEngineJob = engineJob

            // Stop accepting detections before releasing the recording coroutine.
            detectionJob?.cancelAndJoin()
            detectionJob = null
            scoreJob?.cancelAndJoin()
            scoreJob = null

            currentEngine.stop()

            // WakeWordEngine.stop() only cancels its internal Job. Joining the
            // injected parent scope confirms AudioRecorder's finally block ran,
            // including AudioRecord.stop() and AudioRecord.release().
            currentEngineJob?.cancelAndJoin()

            currentEngine.release()
            engineJob = null
            engine = null
        }
    }

    override suspend fun destroy() {
        stopAndRelease()
        lifecycleScope.cancel()
    }
}
