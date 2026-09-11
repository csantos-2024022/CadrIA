package com.cadria.app.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

enum class SpeechRecognitionState {
    IDLE,
    STARTING,
    LISTENING,
}

enum class SpeechRecognitionError {
    NO_MATCH,
    SPEECH_TIMEOUT,
    RECOGNIZER_BUSY,
    AUDIO,
    NETWORK,
    INSUFFICIENT_PERMISSIONS,
    NOT_AVAILABLE,
    UNKNOWN,
}

class SpeechRecognitionController(
    context: Context,
    private val onStateChanged: (SpeechRecognitionState) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (SpeechRecognitionError) -> Unit,
    private val onSpeechStarted: () -> Unit = {},
    private val onRawError: (Int) -> Unit = {},
) : SpeechRecognitionSession {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var state = SpeechRecognitionState.IDLE
    private var ignoreNextClientError = false
    private var destroyed = false

    override fun startListening() = runOnMainThread {
        if (destroyed || state != SpeechRecognitionState.IDLE) return@runOnMainThread

        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError(SpeechRecognitionError.NOT_AVAILABLE)
            return@runOnMainThread
        }

        ignoreNextClientError = false
        val speechRecognizer = recognizer ?: createRecognizer()
        updateState(SpeechRecognitionState.STARTING)

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-GT")
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "es-GT")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }

        try {
            speechRecognizer.startListening(intent)
        } catch (_: SecurityException) {
            finishWithError(SpeechRecognitionError.INSUFFICIENT_PERMISSIONS)
        } catch (_: RuntimeException) {
            finishWithError(SpeechRecognitionError.UNKNOWN)
        }
    }

    override fun cancel() = runOnMainThread {
        if (destroyed || state == SpeechRecognitionState.IDLE) return@runOnMainThread
        ignoreNextClientError = true
        recognizer?.cancel()
        updateState(SpeechRecognitionState.IDLE)
    }

    fun destroy() = runOnMainThread {
        if (destroyed) return@runOnMainThread
        destroyed = true
        ignoreNextClientError = true
        recognizer?.cancel()
        recognizer?.destroy()
        recognizer = null
        updateState(SpeechRecognitionState.IDLE)
    }

    private fun createRecognizer(): SpeechRecognizer {
        return SpeechRecognizer.createSpeechRecognizer(appContext).also {
            it.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    updateState(SpeechRecognitionState.LISTENING)
                }

                override fun onBeginningOfSpeech() {
                    updateState(SpeechRecognitionState.LISTENING)
                    onSpeechStarted()
                }

                override fun onRmsChanged(rmsdB: Float) = Unit
                override fun onBufferReceived(buffer: ByteArray?) = Unit
                override fun onEndOfSpeech() = Unit
                override fun onEvent(eventType: Int, params: Bundle?) = Unit

                override fun onPartialResults(partialResults: Bundle?) {
                    firstResult(partialResults)?.let(onPartialResult)
                }

                override fun onResults(results: Bundle?) {
                    val finalText = firstResult(results).orEmpty().trim()
                    updateState(SpeechRecognitionState.IDLE)
                    if (finalText.isNotEmpty()) {
                        onFinalResult(finalText)
                    } else {
                        onError(SpeechRecognitionError.NO_MATCH)
                    }
                }

                override fun onError(errorCode: Int) {
                    if (ignoreNextClientError && errorCode == SpeechRecognizer.ERROR_CLIENT) {
                        ignoreNextClientError = false
                        return
                    }
                    ignoreNextClientError = false
                    onRawError(errorCode)
                    finishWithError(mapError(errorCode))
                }
            })
        }.also { recognizer = it }
    }

    private fun firstResult(bundle: Bundle?): String? =
        bundle
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()
            ?.takeIf { it.isNotBlank() }

    private fun finishWithError(error: SpeechRecognitionError) {
        updateState(SpeechRecognitionState.IDLE)
        onError(error)
    }

    private fun mapError(errorCode: Int): SpeechRecognitionError = when (errorCode) {
        SpeechRecognizer.ERROR_NO_MATCH -> SpeechRecognitionError.NO_MATCH
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechRecognitionError.SPEECH_TIMEOUT
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> SpeechRecognitionError.RECOGNIZER_BUSY
        SpeechRecognizer.ERROR_AUDIO -> SpeechRecognitionError.AUDIO
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> SpeechRecognitionError.NETWORK
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
            SpeechRecognitionError.INSUFFICIENT_PERMISSIONS
        else -> SpeechRecognitionError.UNKNOWN
    }

    private fun updateState(newState: SpeechRecognitionState) {
        if (state == newState) return
        state = newState
        onStateChanged(newState)
    }

    private inline fun runOnMainThread(crossinline action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            action()
        } else {
            mainHandler.post { action() }
        }
    }
}
