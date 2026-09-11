package com.cadria.app.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import java.io.File
import java.io.FileOutputStream

enum class VoskRecognitionState {
    PREPARING,
    LISTENING,
    PROCESSING,
}

class VoskBackgroundSpeechRecognitionController(
    context: Context,
    private val onStateChanged: (VoskRecognitionState) -> Unit,
    private val onPartialResult: (String) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (String) -> Unit,
    private val maxSessionMillis: Long = DEFAULT_MAX_SESSION_MILLIS,
) {
    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val MODEL_ASSET_DIRECTORY = "vosk-model-small-es-0.42"
        private const val MODEL_INSTALL_DIRECTORY = "vosk/model-small-es-0.42"
        private const val MODEL_READY_MARKER = ".cadria-model-ready"
        private const val DEFAULT_MAX_SESSION_MILLIS = 10_000L
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var recognitionJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var recognizer: Recognizer? = null
    private var model: Model? = null

    val isRunning: Boolean
        get() = recognitionJob?.isActive == true || audioRecord != null

    suspend fun start() {
        if (isRunning) return
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            onError("Permiso de micrófono no disponible")
            return
        }

        withContext(Dispatchers.Main.immediate) { onStateChanged(VoskRecognitionState.PREPARING) }
        try {
            val installedModel = withContext(Dispatchers.IO) { installModelIfNeeded() }
            val ownedModel = withContext(Dispatchers.IO) { Model(installedModel.absolutePath) }
            val ownedRecognizer = withContext(Dispatchers.IO) { Recognizer(ownedModel, SAMPLE_RATE.toFloat()) }
            val ownedAudioRecord = createAudioRecord()

            model = ownedModel
            recognizer = ownedRecognizer
            audioRecord = ownedAudioRecord
            ownedAudioRecord.startRecording()
            withContext(Dispatchers.Main.immediate) { onStateChanged(VoskRecognitionState.LISTENING) }
            recognitionJob = scope.launch { capture(ownedAudioRecord, ownedRecognizer) }
        } catch (error: Throwable) {
            releaseResources()
            withContext(Dispatchers.Main.immediate) {
                onError(error.message?.takeIf { it.isNotBlank() } ?: "No se pudo iniciar Vosk")
            }
        }
    }

    suspend fun cancel() {
        recognitionJob?.let { job ->
            job.cancel()
            try {
                if (audioRecord?.recordingState == AudioRecord.RECORDSTATE_RECORDING) audioRecord?.stop()
            } catch (_: IllegalStateException) {
                // Stopping is best-effort; releaseResources() still owns final cleanup.
            }
            job.join()
        }
        recognitionJob = null
        releaseResources()
    }

    suspend fun destroy() {
        cancel()
        scope.cancel()
    }

    private suspend fun capture(ownedAudioRecord: AudioRecord, ownedRecognizer: Recognizer) {
        val bufferSize = maxOf(
            AudioRecord.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            ),
            SAMPLE_RATE / 2,
        )
        val buffer = ByteArray(bufferSize)
        val startedAt = SystemClock.elapsedRealtime()
        var finalText: String? = null
        var failure: String? = null

        try {
            while (currentCoroutineContext().isActive &&
                SystemClock.elapsedRealtime() - startedAt < maxSessionMillis
            ) {
                val count = ownedAudioRecord.read(buffer, 0, buffer.size)
                if (count < 0) throw IllegalStateException("Error de captura de audio: $count")
                if (count == 0) continue

                if (ownedRecognizer.acceptWaveForm(buffer, count)) {
                    val text = extractText(ownedRecognizer.result, "text")
                    if (text.isNotBlank()) {
                        withContext(Dispatchers.Main.immediate) {
                            onStateChanged(VoskRecognitionState.PROCESSING)
                        }
                        finalText = text
                        break
                    }
                } else {
                    val partial = extractText(ownedRecognizer.partialResult, "partial")
                    if (partial.isNotBlank()) {
                        withContext(Dispatchers.Main.immediate) { onPartialResult(partial) }
                    }
                }
            }

            if (finalText == null && currentCoroutineContext().isActive) {
                withContext(Dispatchers.Main.immediate) {
                    onStateChanged(VoskRecognitionState.PROCESSING)
                }
                finalText = extractText(ownedRecognizer.finalResult, "text")
                if (finalText.isNullOrBlank()) failure = "No entendí la orden"
            }
        } catch (error: Throwable) {
            if (currentCoroutineContext().isActive) {
                failure = error.message?.takeIf { it.isNotBlank() } ?: "Error al reconocer la voz"
            }
        } finally {
            releaseResources()
            recognitionJob = null
        }

        withContext(Dispatchers.Main.immediate) {
            if (failure != null) onError(failure!!) else onFinalResult(finalText.orEmpty())
        }
    }

    private fun createAudioRecord(): AudioRecord {
        check(ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
            "Permiso de micrófono no disponible"
        }
        val minimum = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        check(minimum > 0) { "Configuración de audio no disponible" }
        return AudioRecord(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            minimum * 2,
        ).also {
            check(it.state == AudioRecord.STATE_INITIALIZED) { "No se pudo abrir el micrófono" }
        }
    }

    private fun releaseResources() {
        audioRecord?.let { recorder ->
            try {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) recorder.stop()
            } catch (_: IllegalStateException) {
                // The recorder is still released below.
            }
            recorder.release()
        }
        audioRecord = null
        recognizer?.close()
        recognizer = null
        model?.close()
        model = null
    }

    private fun installModelIfNeeded(): File {
        val destination = File(appContext.filesDir, MODEL_INSTALL_DIRECTORY)
        val marker = File(destination, MODEL_READY_MARKER)
        if (marker.isFile) return destination

        destination.deleteRecursively()
        copyAssetDirectory(MODEL_ASSET_DIRECTORY, destination)
        check(marker.createNewFile()) { "No se pudo validar el modelo Vosk" }
        return destination
    }

    private fun copyAssetDirectory(assetPath: String, destination: File) {
        val children = appContext.assets.list(assetPath).orEmpty()
        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()
            appContext.assets.open(assetPath).use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
            return
        }

        check(destination.mkdirs() || destination.isDirectory) {
            "No se pudo preparar el modelo Vosk"
        }
        children.forEach { child ->
            copyAssetDirectory("$assetPath/$child", File(destination, child))
        }
    }

    private fun extractText(json: String, key: String): String =
        runCatching { JSONObject(json).optString(key).trim() }.getOrDefault("")
}
