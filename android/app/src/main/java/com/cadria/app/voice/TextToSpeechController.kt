package com.cadria.app.voice

import android.content.Context
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.Continuation
import kotlin.coroutines.resume

class TextToSpeechController(
    context: Context,
    private val onSpeakingChanged: (Boolean) -> Unit = {},
) {
    companion object {
        private const val INITIALIZATION_TIMEOUT_MILLIS = 10_000L
    }

    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val initialized = CompletableDeferred<Result<Unit>>()
    private var textToSpeech: TextToSpeech? = null
    private var activeUtteranceId: String? = null
    private var activeContinuation: Continuation<Result<Unit>>? = null
    private var destroyed = false

    init {
        runOnMainThread {
            lateinit var engine: TextToSpeech
            engine = TextToSpeech(appContext) { status ->
                if (destroyed) {
                    engine.shutdown()
                    return@TextToSpeech
                }
                if (status == TextToSpeech.SUCCESS) {
                    val languageResult = engine.setLanguage(Locale.forLanguageTag("es-GT"))
                    if (languageResult == TextToSpeech.LANG_MISSING_DATA ||
                        languageResult == TextToSpeech.LANG_NOT_SUPPORTED
                    ) {
                        initialized.complete(Result.failure(IllegalStateException("Español no disponible en TTS")))
                        engine.shutdown()
                        return@TextToSpeech
                    }
                    engine.setOnUtteranceProgressListener(listener)
                    textToSpeech = engine
                    initialized.complete(Result.success(Unit))
                } else {
                    initialized.complete(Result.failure(IllegalStateException("No se pudo iniciar TTS")))
                    engine.shutdown()
                }
            }
        }
    }

    suspend fun speak(text: String): Result<Unit> {
        val normalized = TtsTextSanitizer.sanitize(text)
        if (normalized.isEmpty()) return Result.success(Unit)
        val initialization = withTimeoutOrNull(INITIALIZATION_TIMEOUT_MILLIS) {
            initialized.await()
        } ?: return Result.failure(IllegalStateException("TTS tardó demasiado en iniciar"))
        initialization.exceptionOrNull()?.let { return Result.failure(it) }

        return withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            if (destroyed) return@withContext Result.failure(IllegalStateException("TTS fue destruido"))
            stopActiveUtterance()
            suspendCancellableCoroutine { continuation ->
                val utteranceId = UUID.randomUUID().toString()
                activeUtteranceId = utteranceId
                activeContinuation = continuation
                continuation.invokeOnCancellation {
                    runOnMainThread {
                        if (activeUtteranceId == utteranceId) stopActiveUtterance()
                    }
                }
                val result = textToSpeech?.speak(
                    normalized,
                    TextToSpeech.QUEUE_FLUSH,
                    Bundle(),
                    utteranceId,
                ) ?: TextToSpeech.ERROR
                if (result == TextToSpeech.ERROR) {
                    completeUtterance(utteranceId, Result.failure(IllegalStateException("TTS no pudo hablar")))
                }
            }
        }
    }

    fun stop() = runOnMainThread { stopActiveUtterance() }

    fun destroy() = runOnMainThread {
        if (destroyed) return@runOnMainThread
        destroyed = true
        stopActiveUtterance()
        textToSpeech?.shutdown()
        textToSpeech = null
        if (!initialized.isCompleted) {
            initialized.complete(Result.failure(IllegalStateException("TTS fue destruido")))
        }
    }

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            if (utteranceId == activeUtteranceId) mainHandler.post { onSpeakingChanged(true) }
        }

        override fun onDone(utteranceId: String?) {
            completeUtterance(utteranceId, Result.success(Unit))
        }

        @Deprecated("Deprecated by Android")
        override fun onError(utteranceId: String?) {
            completeUtterance(utteranceId, Result.failure(IllegalStateException("Error de TTS")))
        }

        override fun onError(utteranceId: String?, errorCode: Int) {
            completeUtterance(
                utteranceId,
                Result.failure(IllegalStateException("Error de TTS: $errorCode")),
            )
        }
    }

    private fun stopActiveUtterance() {
        textToSpeech?.stop()
        activeUtteranceId?.let {
            completeUtterance(it, Result.failure(IllegalStateException("TTS cancelado")))
        }
    }

    private fun completeUtterance(utteranceId: String?, result: Result<Unit>) {
        if (utteranceId == null || utteranceId != activeUtteranceId) return
        val continuation = activeContinuation
        activeContinuation = null
        activeUtteranceId = null
        mainHandler.post { onSpeakingChanged(false) }
        continuation?.resume(result)
    }

    private inline fun runOnMainThread(crossinline action: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) action() else mainHandler.post { action() }
    }
}
