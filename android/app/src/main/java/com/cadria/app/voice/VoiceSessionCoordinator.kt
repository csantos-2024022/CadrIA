package com.cadria.app.voice

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface WakeWordSession {
    val isRunning: Boolean
    suspend fun start()
    suspend fun stopAndRelease()
    suspend fun destroy() = stopAndRelease()
}

interface SpeechRecognitionSession {
    fun startListening()
    fun cancel()
}

class VoiceSessionCoordinator(
    private val scope: CoroutineScope,
    private val wakeWord: WakeWordSession,
    private val speechRecognition: SpeechRecognitionSession,
    private val onStateChanged: (VoiceSessionState) -> Unit = {},
) {
    private val transitionMutex = Mutex()

    private var state = VoiceSessionState.IDLE
    private var wakeWordEnabled = false
    private var activityVisible = true
    private var ttsSpeaking = false
    private var backgroundOwnsMicrophone = false
    private var followUpTurnHeld = false

    fun updateConditions(
        wakeWordEnabled: Boolean,
        activityVisible: Boolean,
        ttsSpeaking: Boolean,
        backgroundOwnsMicrophone: Boolean,
    ): Job = scope.launch {
        transitionMutex.withLock {
            this@VoiceSessionCoordinator.wakeWordEnabled = wakeWordEnabled
            this@VoiceSessionCoordinator.activityVisible = activityVisible
            this@VoiceSessionCoordinator.ttsSpeaking = ttsSpeaking
            this@VoiceSessionCoordinator.backgroundOwnsMicrophone = backgroundOwnsMicrophone

            if (!activityVisible || backgroundOwnsMicrophone) {
                if (isSpeechActive()) speechRecognition.cancel()
                followUpTurnHeld = false
                if (state != VoiceSessionState.DESTROYED) setState(VoiceSessionState.IDLE)
            }

            reconcileWakeWord()
        }
    }

    fun requestSpeech(source: VoiceActivationSource): Job = scope.launch {
        transitionMutex.withLock {
            if (!activityVisible || ttsSpeaking || backgroundOwnsMicrophone || isSpeechActive()) {
                return@withLock
            }
            if (source == VoiceActivationSource.WAKE_WORD && !wakeWordEnabled) return@withLock

            setState(VoiceSessionState.RELEASING_WAKE_WORD)
            wakeWord.stopAndRelease()

            if (!activityVisible || backgroundOwnsMicrophone) {
                setState(VoiceSessionState.IDLE)
                reconcileWakeWord()
                return@withLock
            }

            setState(VoiceSessionState.STARTING_STT)
            speechRecognition.startListening()
        }
    }

    fun onSpeechStateChanged(speechState: SpeechRecognitionState): Job = scope.launch {
        transitionMutex.withLock {
            when (speechState) {
                SpeechRecognitionState.STARTING -> setState(VoiceSessionState.STARTING_STT)
                SpeechRecognitionState.LISTENING -> setState(VoiceSessionState.STT_LISTENING)
                SpeechRecognitionState.IDLE -> Unit
            }
        }
    }

    fun onSpeechTerminated(): Job = scope.launch {
        transitionMutex.withLock {
            if (state == VoiceSessionState.DESTROYED) return@withLock
            followUpTurnHeld = false
            setState(VoiceSessionState.IDLE)
            reconcileWakeWord()
        }
    }

    fun holdForFollowUp(): Job = scope.launch {
        transitionMutex.withLock {
            followUpTurnHeld = true
            setState(VoiceSessionState.TTS_SPEAKING)
            if (wakeWord.isRunning) wakeWord.stopAndRelease()
        }
    }

    fun requestFollowUpSpeech(): Job = scope.launch {
        transitionMutex.withLock {
            // Se invoca únicamente después de que TextToSpeechController.speak() termina.
            // El callback visual de ttsSpeaking puede llegar una recomposición después.
            if (!followUpTurnHeld || !activityVisible || backgroundOwnsMicrophone) return@withLock
            followUpTurnHeld = false
            if (wakeWord.isRunning) wakeWord.stopAndRelease()
            setState(VoiceSessionState.STARTING_STT)
            speechRecognition.startListening()
            setState(VoiceSessionState.FOLLOW_UP_LISTENING)
        }
    }

    fun finishFollowUp(): Job = scope.launch {
        transitionMutex.withLock {
            followUpTurnHeld = false
            if (state != VoiceSessionState.DESTROYED) {
                setState(VoiceSessionState.IDLE)
                reconcileWakeWord()
            }
        }
    }

    fun cancelActiveSession(): Job = scope.launch {
        transitionMutex.withLock {
            if (isSpeechActive()) speechRecognition.cancel()
            followUpTurnHeld = false
            if (state != VoiceSessionState.DESTROYED) {
                setState(VoiceSessionState.IDLE)
                reconcileWakeWord()
            }
        }
    }

    fun destroy(): Job = scope.launch {
        transitionMutex.withLock {
            if (state == VoiceSessionState.DESTROYED) return@withLock
            speechRecognition.cancel()
            wakeWord.destroy()
            setState(VoiceSessionState.DESTROYED)
        }
    }

    private suspend fun reconcileWakeWord() {
        val shouldRun = wakeWordEnabled &&
            activityVisible &&
            !ttsSpeaking &&
            !followUpTurnHeld &&
            !backgroundOwnsMicrophone &&
            !isSpeechActive()

        if (shouldRun) {
            try {
                if (!wakeWord.isRunning) wakeWord.start()
                setState(VoiceSessionState.WAKE_WORD_LISTENING)
            } catch (_: Throwable) {
                setState(VoiceSessionState.IDLE)
            }
        } else {
            if (wakeWord.isRunning) wakeWord.stopAndRelease()
            if (!isSpeechActive() && !followUpTurnHeld && state != VoiceSessionState.DESTROYED) {
                setState(VoiceSessionState.IDLE)
            }
        }
    }

    private fun isSpeechActive(): Boolean = state == VoiceSessionState.RELEASING_WAKE_WORD ||
        state == VoiceSessionState.STARTING_STT ||
        state == VoiceSessionState.STT_LISTENING ||
        state == VoiceSessionState.FOLLOW_UP_LISTENING

    private fun setState(newState: VoiceSessionState) {
        if (state == newState) return
        state = newState
        onStateChanged(newState)
    }
}
