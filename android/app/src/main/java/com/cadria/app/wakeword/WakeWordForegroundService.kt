package com.cadria.app.wakeword

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.cadria.app.CrashLogger
import com.cadria.app.MainActivity
import com.cadria.app.assistant.AssistantActionStatus
import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.assistant.AssistantFollowUpPolicy
import com.cadria.app.device.DeviceActionExecutionMode
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceOutcome
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceServices
import com.cadria.app.messaging.whatsapp.NewWhatsAppMessageController
import com.cadria.app.messaging.whatsapp.PendingWhatsAppNotification
import com.cadria.app.messaging.whatsapp.WhatsAppConversationLauncher
import com.cadria.app.contacts.AndroidContactRepository
import com.cadria.app.voice.TextToSpeechController
import com.cadria.app.voice.VoskBackgroundSpeechRecognitionController
import com.cadria.app.voice.VoskRecognitionState
import com.cadria.app.voice.ContinuousConversationPolicy
import com.cadria.app.voice.ContinuousConversationPreferences
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

class WakeWordForegroundService : Service() {
    companion object {
        const val CHANNEL_ID = "cadria_wakeword_channel"
        const val ALERT_CHANNEL_ID = "cadria_wakeword_alert_channel"
        const val NOTIFICATION_ID = 1001
        private const val MESSAGE_NOTIFICATION_ID = 1002
        const val EXTRA_AUTO_LISTEN = "auto_listen"
        const val EXTRA_ACTIVITY_VISIBLE = "activity_visible"
        const val ACTION_ENABLE = "com.cadria.app.wakeword.ENABLE"
        private const val PREFERENCES = "cadria_background_wake_word"
        private const val KEY_ENABLED = "enabled"
        private const val LOG_TAG = "CadrIA_BACKGROUND_VOICE"
        private const val TTS_TIMEOUT_MILLIS = 30_000L
    }

    inner class LocalBinder : Binder() {
        val service: WakeWordForegroundService get() = this@WakeWordForegroundService
        val status: StateFlow<BackgroundWakeWordStatus> get() = this@WakeWordForegroundService.status
        fun setActivityVisible(visible: Boolean) = this@WakeWordForegroundService.setActivityVisible(visible)
    }

    private val binder = LocalBinder()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val transitionMutex = Mutex()
    private val _status = MutableStateFlow(BackgroundWakeWordStatus())
    private val status = _status.asStateFlow()
    private val preferences by lazy { getSharedPreferences(PREFERENCES, MODE_PRIVATE) }
    private var activityVisible = false
    private var wakeWordController: InAppWakeWordController? = null
    private var backgroundSpeechController: VoskBackgroundSpeechRecognitionController? = null
    private var assistantTurnJob: Job? = null
    private var continuousSessionActive = false
    private val conversationPreferences by lazy { ContinuousConversationPreferences(this) }
    private lateinit var textToSpeechController: TextToSpeechController
    private val assistantTurnProcessor by lazy {
        AssistantTurnProcessor.create(
            context = this,
            executionMode = DeviceActionExecutionMode.BACKGROUND_NOTIFICATION,
        )
    }
    private val whatsAppLauncher by lazy { WhatsAppConversationLauncher(this) }
    private val newWhatsAppMessages by lazy {
        NewWhatsAppMessageController(AndroidContactRepository(this), whatsAppLauncher::availability)
    }
    private val pendingWhatsAppNotification by lazy { PendingWhatsAppNotification(this, whatsAppLauncher) }

    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
        createNotificationChannel()
        textToSpeechController = TextToSpeechController(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val enabled = intent?.action == ACTION_ENABLE || preferences.getBoolean(KEY_ENABLED, false)
        if (!enabled) {
            stopSelf()
            return START_NOT_STICKY
        }
        activityVisible = intent?.getBooleanExtra(EXTRA_ACTIVITY_VISIBLE, activityVisible) ?: activityVisible
        preferences.edit().putBoolean(KEY_ENABLED, true).apply()
        startAsForeground()
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STARTING)
        if (activityVisible) pauseForForeground() else resumeBackgroundListening()
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun setActivityVisible(visible: Boolean) {
        activityVisible = visible
        if (!_status.value.modeEnabled) return
        if (isServiceTurnActive()) return
        if (visible) pauseForForeground() else resumeBackgroundListening()
    }

    fun disableBackgroundMode() {
        preferences.edit().putBoolean(KEY_ENABLED, false).apply()
        launchTransition {
            WhatsAppVoiceServices.session.cancel()
            cancelAssistantTurn()
            releaseBackgroundSpeechController()
            releaseWakeWord()
            _status.value = BackgroundWakeWordStatus()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    private fun pauseForForeground() {
        launchTransition {
            if (isServiceTurnActive()) return@launchTransition
            releaseWakeWord()
            _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.PAUSED_FOR_FOREGROUND)
            updateNotification("CadrIA está activa", "Wake word pausado mientras CadrIA está visible")
        }
    }

    private fun resumeBackgroundListening() {
        if (activityVisible || !_status.value.modeEnabled) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            disableBackgroundMode()
            return
        }
        launchTransition { startWakeWordLocked() }
    }

    private suspend fun handleDetection() {
        if (_status.value.state != BackgroundWakeWordState.LISTENING) return
        continuousSessionActive = false
        Log.i(LOG_TAG, "Wake word detected: CADRIA")
        updateNotification("CadrIA detectó la activación", "Liberando micrófono…")
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.RELEASING)
        releaseWakeWord()
        Log.i(LOG_TAG, "Wake word y AudioRecord liberados")
        if (!_status.value.modeEnabled) return
        startVoskRecognitionLocked()
    }

    private suspend fun startWakeWordLocked() {
        if (activityVisible || !_status.value.modeEnabled ||
            backgroundSpeechController != null || assistantTurnJob != null
        ) return
        if (wakeWordController?.isRunning == true) return
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STARTING)
        val controller = InAppWakeWordController(this@WakeWordForegroundService) {
            launchTransition { handleDetection() }
        }
        wakeWordController = controller
        try {
            controller.start()
            _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.LISTENING)
            Log.i(LOG_TAG, "Wake word restaurado y escuchando")
            updateNotification("CadrIA está escuchando", "Di \"CadrIA\" para activarla")
        } catch (error: Throwable) {
            Log.e(LOG_TAG, "No se pudo iniciar el wake word", error)
            releaseWakeWord()
            _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.PAUSED_FOR_FOREGROUND)
        }
    }

    private suspend fun startVoskRecognitionLocked() {
        if (!_status.value.modeEnabled) return
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_STARTING)
        updateNotification("CadrIA", "Preparando reconocimiento local…")

        lateinit var controller: VoskBackgroundSpeechRecognitionController
        controller = VoskBackgroundSpeechRecognitionController(
            context = this,
            onStateChanged = { state ->
                if (backgroundSpeechController === controller && _status.value.modeEnabled) {
                    when (state) {
                        VoskRecognitionState.PREPARING -> {
                            _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_STARTING)
                            updateNotification("CadrIA", "Preparando reconocimiento local…")
                        }
                        VoskRecognitionState.LISTENING -> {
                            _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_LISTENING)
                            updateNotification("CadrIA está escuchando", "Habla ahora")
                            Log.i(LOG_TAG, "Vosk y AudioRecord iniciados")
                        }
                        VoskRecognitionState.PROCESSING -> {
                            updateNotification("CadrIA", "Procesando…")
                        }
                    }
                }
            },
            onPartialResult = { /* El parcial no se muestra ni se registra en segundo plano. */ },
            onFinalResult = { text ->
                launchTransition resultTransition@{
                    if (backgroundSpeechController !== controller) return@resultTransition
                    _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_RESULT)
                    releaseBackgroundSpeechController()
                    if (text.isBlank()) {
                        WhatsAppVoiceServices.session.cancel()
                        restoreWakeWordLocked()
                    } else {
                        handleRecognizedTextLocked(text)
                    }
                }
            },
            onError = { message ->
                launchTransition errorTransition@{
                    if (backgroundSpeechController !== controller) return@errorTransition
                    _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.STT_ERROR)
                    Log.w(LOG_TAG, "Vosk error: $message")
                    WhatsAppVoiceServices.session.cancel()
                    showMessageNotification("No pude escuchar la orden", shortError(message))
                    releaseBackgroundSpeechController()
                    restoreWakeWordLocked()
                }
            },
            maxSessionMillis = if (continuousSessionActive) {
                conversationPreferences.read().followUpSeconds * 1_000L
            } else 10_000L,
        )
        backgroundSpeechController = controller
        Log.i(LOG_TAG, "Iniciando Vosk desde foreground service")
        controller.start()
    }

    private fun handleRecognizedTextLocked(text: String) {
        if (ContinuousConversationPolicy.isExplicitEnd(text)) {
            continuousSessionActive = false
            WhatsAppVoiceServices.session.cancel()
            beginLocalVoiceResponseLocked("Listo.", listenAgain = false)
            return
        }
        when (val outcome = WhatsAppVoiceServices.session.handle(text, newWhatsAppMessages)) {
            WhatsAppVoiceOutcome.NotHandled -> beginAssistantTurnLocked(text)
            is WhatsAppVoiceOutcome.Prompt -> beginLocalVoiceResponseLocked(outcome.speech, listenAgain = true)
            is WhatsAppVoiceOutcome.RetryConfirmation -> beginLocalVoiceResponseLocked(outcome.speech, listenAgain = true)
            is WhatsAppVoiceOutcome.Completed -> beginLocalVoiceResponseLocked(outcome.speech, listenAgain = false)
            is WhatsAppVoiceOutcome.NewMessageConfirmed -> {
                val shown = pendingWhatsAppNotification.show(outcome.prepared, outcome.nonce)
                beginLocalVoiceResponseLocked(
                    if (shown) "Listo. Toca la notificación para abrir y enviar el WhatsApp."
                    else "No pude preparar la notificación de WhatsApp.",
                    listenAgain = false,
                )
            }
        }
    }

    private fun beginLocalVoiceResponseLocked(speech: String, listenAgain: Boolean) {
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.TTS_SPEAKING)
        updateNotification(
            "CadrIA",
            if (listenAgain) "Esperando confirmación…" else "Respondiendo…",
        )
        lateinit var turnJob: Job
        turnJob = serviceScope.launch(start = CoroutineStart.LAZY) {
            var promptWasSpoken = false
            try {
                val speechResult = withTimeoutOrNull(TTS_TIMEOUT_MILLIS) {
                    textToSpeechController.speak(speech)
                }
                if (speechResult == null) textToSpeechController.stop()
                else speechResult
                    .onSuccess { promptWasSpoken = true }
                    .onFailure { Log.w(LOG_TAG, "No se pudo reproducir TTS local", it) }
            } finally {
                launchTransition completion@{
                    if (assistantTurnJob !== turnJob) return@completion
                    assistantTurnJob = null
                    if (listenAgain && promptWasSpoken &&
                        WhatsAppVoiceServices.session.pendingMessage != null && _status.value.modeEnabled
                    ) {
                        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.AWAITING_USER)
                        updateNotification("CadrIA", "Escuchando confirmación…")
                        startVoskRecognitionLocked()
                    } else {
                        if (listenAgain && !promptWasSpoken) WhatsAppVoiceServices.session.cancel()
                        restoreWakeWordLocked()
                    }
                }
            }
        }
        assistantTurnJob = turnJob
        turnJob.start()
    }

    private fun beginAssistantTurnLocked(text: String) {
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.TURN_PROCESSING)
        updateNotification("CadrIA", "Procesando…")

        lateinit var turnJob: Job
        var listenForFollowUp = false
        turnJob = serviceScope.launch(start = CoroutineStart.LAZY) {
            val turnResult = assistantTurnProcessor.process(text)
            if (!isActive || assistantTurnJob !== turnJob) return@launch

            val reply = turnResult.fold(
                onSuccess = { turn ->
                    val config = conversationPreferences.read()
                    listenForFollowUp = AssistantFollowUpPolicy.shouldListen(
                        turn.awaitingFollowUp, config.enabled, originatedFromVoice = true,
                        voiceEnabled = true, compatible = _status.value.modeEnabled && !activityVisible,
                    )
                    if (turn.actionStatus == AssistantActionStatus.BLOCKED) {
                        showMessageNotification(
                            "Acción disponible en CadrIA",
                            "Toca para abrir CadrIA y vuelve a pedir la acción.",
                        )
                    }
                    turn.reply
                },
                onFailure = { error ->
                    listenForFollowUp = false
                    Log.w(LOG_TAG, "Backend no disponible", error)
                    showMessageNotification(
                        "No pude conectar con CadrIA",
                        "Comprueba que el backend esté disponible.",
                    )
                    "No pude conectar con CadrIA"
                },
            )

            if (reply.isNotBlank() && isActive && assistantTurnJob === turnJob) {
                _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.TTS_SPEAKING)
                updateNotification("CadrIA", "Respondiendo…")
                val speechResult = withTimeoutOrNull(TTS_TIMEOUT_MILLIS) {
                    textToSpeechController.speak(reply)
                }
                if (speechResult == null) {
                    textToSpeechController.stop()
                    listenForFollowUp = false
                    Log.w(LOG_TAG, "TTS excedió el tiempo máximo")
                } else {
                    speechResult.onFailure {
                        listenForFollowUp = false
                        Log.w(LOG_TAG, "No se pudo reproducir TTS", it)
                    }
                }
            }
        }
        assistantTurnJob = turnJob
        turnJob.invokeOnCompletion {
            launchTransition completion@{
                if (assistantTurnJob !== turnJob) return@completion
                assistantTurnJob = null
                if (AssistantFollowUpPolicy.inBackground(
                        listenForFollowUp,
                        _status.value.modeEnabled,
                        activityVisible,
                    )
                ) {
                    continuousSessionActive = conversationPreferences.read().enabled
                    _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.AWAITING_USER)
                    _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.FOLLOW_UP_LISTENING)
                    updateNotification("CadrIA", "Puedes seguir hablando")
                    startVoskRecognitionLocked()
                } else {
                    continuousSessionActive = false
                    restoreWakeWordLocked()
                }
            }
        }
        turnJob.start()
    }

    private suspend fun restoreWakeWordLocked() {
        continuousSessionActive = false
        if (!_status.value.modeEnabled) {
            _status.value = BackgroundWakeWordStatus()
            return
        }
        _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.RESTORING_WAKE)
        Log.i(LOG_TAG, "Restaurando wake word")
        if (activityVisible) {
            _status.value = BackgroundWakeWordStatus(true, BackgroundWakeWordState.PAUSED_FOR_FOREGROUND)
            updateNotification("CadrIA está activa", "Wake word pausado mientras CadrIA está visible")
        } else {
            startWakeWordLocked()
        }
    }

    private fun cancelAssistantTurn() {
        val job = assistantTurnJob ?: return
        assistantTurnJob = null
        job.cancel()
        textToSpeechController.stop()
        WhatsAppVoiceServices.session.cancel()
    }

    private suspend fun releaseBackgroundSpeechController() {
        val controller = backgroundSpeechController ?: return
        backgroundSpeechController = null
        controller.destroy()
    }

    private fun isServiceTurnActive(): Boolean = when (_status.value.state) {
        BackgroundWakeWordState.STT_STARTING,
        BackgroundWakeWordState.STT_LISTENING,
        BackgroundWakeWordState.STT_RESULT,
        BackgroundWakeWordState.STT_ERROR,
        BackgroundWakeWordState.TURN_PROCESSING,
        BackgroundWakeWordState.TTS_SPEAKING,
        BackgroundWakeWordState.RESTORING_WAKE,
        BackgroundWakeWordState.AWAITING_USER,
        -> true
        else -> false
    }

    private suspend fun releaseWakeWord() {
        val controller = wakeWordController ?: return
        controller.destroy()
        wakeWordController = null
    }

    private fun launchTransition(block: suspend () -> Unit) {
        serviceScope.launch {
            transitionMutex.withLock { block() }
        }
    }

    private fun startAsForeground() {
        val notification = buildNotification("CadrIA está iniciando", "Preparando escucha en segundo plano")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "CadrIA - Wake word",
            NotificationManager.IMPORTANCE_LOW,
        ).apply { description = "Mantiene CadrIA escuchando la palabra de activación" }
        val alertChannel = NotificationChannel(
            ALERT_CHANNEL_ID,
            "CadrIA - Activación detectada",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply { description = "Avisa cuando CadrIA fue detectada" }
        getSystemService(NotificationManager::class.java).apply {
            createNotificationChannel(channel)
            createNotificationChannel(alertChannel)
        }
    }

    private fun updateNotification(title: String, text: String, autoListen: Boolean = false) {
        getSystemService(NotificationManager::class.java)
            .notify(NOTIFICATION_ID, buildNotification(title, text, autoListen))
    }

    private fun showMessageNotification(title: String, text: String) {
        getSystemService(NotificationManager::class.java).notify(
            MESSAGE_NOTIFICATION_ID,
            NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSmallIcon(android.R.drawable.ic_btn_speak_now)
                .setContentIntent(openAppPendingIntent(requestCode = 2))
                .setAutoCancel(true)
                .setOngoing(false)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build(),
        )
    }

    private fun shortError(message: String): String = message
        .lineSequence()
        .firstOrNull()
        ?.take(80)
        ?.takeIf { it.isNotBlank() }
        ?: "No se pudo reconocer la voz"

    private fun buildNotification(title: String, text: String, autoListen: Boolean = false): android.app.Notification {
        val channelId = if (autoListen) ALERT_CHANNEL_ID else CHANNEL_ID
        return NotificationCompat.Builder(this, channelId)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(openAppPendingIntent(if (autoListen) 1 else 0, autoListen))
            .setOngoing(true)
            .setOnlyAlertOnce(!autoListen)
            .setPriority(if (autoListen) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
            .build()
    }

    private fun openAppPendingIntent(requestCode: Int, autoListen: Boolean = false): PendingIntent {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (autoListen) putExtra(EXTRA_AUTO_LISTEN, true)
        }
        return PendingIntent.getActivity(
            this,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    override fun onDestroy() {
        cancelAssistantTurn()
        textToSpeechController.destroy()
        runBlocking(Dispatchers.Default) {
            releaseBackgroundSpeechController()
            wakeWordController?.destroy()
            wakeWordController = null
        }
        serviceScope.cancel()
        super.onDestroy()
    }
}
