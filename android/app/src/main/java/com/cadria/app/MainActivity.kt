package com.cadria.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.cadria.app.auth.GoogleAuthManager
import com.cadria.app.calls.PendingCallNotification
import com.cadria.app.device.DeviceActionExecutor
import com.cadria.app.device.DeviceActionResult
import com.cadria.app.network.BackendClient
import com.cadria.app.memory.BackendMemoryGateway
import com.cadria.app.memory.MemoryManagementController
import com.cadria.app.network.DeviceAction
import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.assistant.AssistantFollowUpPolicy
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.assistant.CadrIAOrb
import com.cadria.app.ui.theme.CadrIATheme
import com.cadria.app.wakeword.WakeWordForegroundService
import com.cadria.app.wakeword.InAppWakeWordController
import com.cadria.app.wakeword.BackgroundWakeWordServiceClient
import com.cadria.app.wakeword.WakeWordLabDialog
import kotlinx.coroutines.launch
import com.cadria.app.ui.controls.CadrIAControlSheet
import com.cadria.app.ui.home.CadrIAHomeScreen
import com.cadria.app.ui.features.FunctionsScreen
import com.cadria.app.ui.memory.MemoryScreen
import com.cadria.app.ui.navigation.CadrIANavigationHost
import com.cadria.app.ui.settings.SettingsScreen
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceOutcome
import com.cadria.app.messaging.whatsapp.WhatsAppVoiceServices
import com.cadria.app.messaging.whatsapp.NewWhatsAppMessageController
import com.cadria.app.messaging.whatsapp.WhatsAppConversationLauncher
import com.cadria.app.messaging.whatsapp.WhatsAppLaunchResult
import com.cadria.app.contacts.AndroidContactRepository
import com.cadria.app.voice.SpeechRecognitionController
import com.cadria.app.voice.SpeechRecognitionError
import com.cadria.app.voice.SpeechRecognitionState
import com.cadria.app.voice.TextToSpeechController
import com.cadria.app.voice.VoiceActivationSource
import com.cadria.app.voice.VoiceSessionCoordinator
import com.cadria.app.voice.VoiceSessionState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first

data class ChatMessage(val text: String, val isUser: Boolean)

class MainActivity : ComponentActivity() {

    private var currentIntentState = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        currentIntentState.value = intent
        setContent {
            CadrIATheme {
                ChatScreen(incomingIntent = currentIntentState.value)
            }
        }
    }

    override fun onNewIntent(newIntent: Intent) {
        super.onNewIntent(newIntent)
        setIntent(newIntent)
        currentIntentState.value = newIntent
    }
}

private fun openNotificationAccessSettings(context: Context) {
    val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    context.startActivity(intent)
}

@Composable
fun ChatScreen(incomingIntent: Intent? = null) {
    val context = LocalContext.current
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    var input by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var isSpeechListening by remember { mutableStateOf(false) }
    var wakeWordFlash by remember { mutableStateOf(false) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var wakeWordActive by remember { mutableStateOf(false) }
    val conversationPreferences = remember(context) { com.cadria.app.voice.ContinuousConversationPreferences(context) }
    var conversationConfig by remember { mutableStateOf(conversationPreferences.read()) }
    var activityVisible by remember { mutableStateOf(true) }
    var googleConnected by remember { mutableStateOf(false) }
    var googleError by remember { mutableStateOf<String?>(null) }
    var showControls by remember { mutableStateOf(false) }
    var pendingPhoneAction by remember { mutableStateOf<DeviceAction?>(null) }
    var pendingPhonePermission by remember { mutableStateOf<String?>(null) }
    var showWakeWordLab by remember { mutableStateOf(false) }
    var wakeWordLabRequested by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Estado visual derivado — una sola fuente de verdad para el orbe y
    // futuras animaciones (v0.9.1). No reemplaza la lógica existente,
    // solo la observa.
    val cadriaState = when {
        wakeWordFlash -> CadrIAState.WAKE_WORD_DETECTED
        isSpeechListening -> CadrIAState.LISTENING
        isLoading -> CadrIAState.THINKING
        isSpeaking -> CadrIAState.SPEAKING
        else -> CadrIAState.IDLE
    }

    val assistantTurnProcessor = remember(context) { AssistantTurnProcessor.create(context) }
    val memoryManagementController = remember { MemoryManagementController(BackendMemoryGateway) }
    val whatsAppLauncher = remember(context) { WhatsAppConversationLauncher(context) }
    val newWhatsAppMessages = remember(context) {
        NewWhatsAppMessageController(AndroidContactRepository(context), whatsAppLauncher::availability)
    }
    val ttsController = remember(context) {
        TextToSpeechController(context) { speaking -> isSpeaking = speaking }
    }
    DisposableEffect(Unit) {
        onDispose {
            ttsController.destroy()
        }
    }
    val coordinatorRef = remember { mutableStateOf<VoiceSessionCoordinator?>(null) }
    var followUpTimeoutJob by remember { mutableStateOf<Job?>(null) }

    fun cancelFollowUpTimeout() {
        followUpTimeoutJob?.cancel()
        followUpTimeoutJob = null
    }

    fun openFollowUpWindow() {
        cancelFollowUpTimeout()
        followUpTimeoutJob = scope.launch {
            delay(conversationConfig.followUpSeconds * 1_000L)
            coordinatorRef.value?.cancelActiveSession()?.join()
        }
    }

    fun send(message: String = input, showUserMessage: Boolean = true, originatedFromVoice: Boolean = false) {
        val text = message.trim()
        if (text.isEmpty() || isLoading) return

        // El texto escrito y la voz deben atravesar la misma frontera local de
        // privacidad. Las consultas y acciones claras de WhatsApp nunca llegan
        // al backend ni a Gemini.
        if (!originatedFromVoice) {
            when (val local = WhatsAppVoiceServices.session.handle(text, newWhatsAppMessages)) {
                WhatsAppVoiceOutcome.NotHandled -> Unit
                is WhatsAppVoiceOutcome.Prompt,
                is WhatsAppVoiceOutcome.RetryConfirmation,
                is WhatsAppVoiceOutcome.Completed,
                -> {
                    if (showUserMessage) messages = messages + ChatMessage(text, isUser = true)
                    input = ""
                    val speech = when (local) {
                        is WhatsAppVoiceOutcome.Prompt -> local.speech
                        is WhatsAppVoiceOutcome.RetryConfirmation -> local.speech
                        is WhatsAppVoiceOutcome.Completed -> local.speech
                        else -> error("unreachable")
                    }
                    messages = messages + ChatMessage(speech, isUser = false)
                    return
                }
                is WhatsAppVoiceOutcome.NewMessageConfirmed -> {
                    if (showUserMessage) messages = messages + ChatMessage(text, isUser = true)
                    input = ""
                    messages = messages + ChatMessage(local.speech, isUser = false)
                    val launchError = when (whatsAppLauncher.launch(local.prepared)) {
                        WhatsAppLaunchResult.OPENED -> null
                        WhatsAppLaunchResult.NOT_AVAILABLE -> "WhatsApp ya no está disponible."
                        WhatsAppLaunchResult.FAILED -> "No pude abrir WhatsApp."
                    }
                    launchError?.let { messages = messages + ChatMessage(it, isUser = false) }
                    return
                }
            }
        }

        if (showUserMessage) messages = messages + ChatMessage(text, isUser = true)
        input = ""
        isLoading = true

        scope.launch {
            assistantTurnProcessor.process(text)
                .onSuccess { turn ->
                    messages = messages + ChatMessage(
                        turn.reply,
                        isUser = false
                    )

                    val listenAgain = AssistantFollowUpPolicy.shouldListen(
                        turn.awaitingFollowUp, conversationConfig.enabled, originatedFromVoice,
                        voiceEnabled, activityVisible,
                    )
                    if (listenAgain) {
                        coordinatorRef.value?.holdForFollowUp()?.join()
                        val spoken = ttsController.speak(turn.reply).isSuccess
                        if (spoken && activityVisible) {
                            coordinatorRef.value?.requestFollowUpSpeech()?.join()
                            openFollowUpWindow()
                        } else {
                            coordinatorRef.value?.finishFollowUp()?.join()
                        }
                    } else if (voiceEnabled) {
                        ttsController.speak(turn.reply)
                        if (originatedFromVoice) coordinatorRef.value?.finishFollowUp()?.join()
                    } else if (originatedFromVoice) {
                        coordinatorRef.value?.finishFollowUp()?.join()
                    }

                    turn.actionResult?.requiredPermission?.let { permission ->
                        pendingPhoneAction = turn.action
                        pendingPhonePermission = permission
                    }
                }
                .onFailure { err ->
                    messages = messages + ChatMessage("Error: ${err.message}", isUser = false)
                    if (originatedFromVoice) coordinatorRef.value?.finishFollowUp()?.join()
                }
            isLoading = false
        }
    }

    val partialResultHandler = rememberUpdatedState<(String) -> Unit> { partial ->
        input = partial
    }
    var activityWhatsAppTurn by remember { mutableStateOf(false) }

    val finalResultHandler = rememberUpdatedState<(String) -> Unit> { finalText ->
        cancelFollowUpTimeout()
        input = finalText
        messages = messages + ChatMessage(finalText, isUser = true)
        if (com.cadria.app.voice.ContinuousConversationPolicy.isExplicitEnd(finalText)) {
            WhatsAppVoiceServices.session.cancel()
            scope.launch {
                coordinatorRef.value?.holdForFollowUp()?.join()
                messages = messages + ChatMessage("Listo.", isUser = false)
                if (voiceEnabled) ttsController.speak("Listo.")
                coordinatorRef.value?.finishFollowUp()?.join()
            }
            return@rememberUpdatedState
        }
        when (val outcome = WhatsAppVoiceServices.session.handle(finalText, newWhatsAppMessages)) {
            WhatsAppVoiceOutcome.NotHandled -> {
                coordinatorRef.value?.holdForFollowUp()
                send(finalText, showUserMessage = false, originatedFromVoice = true)
            }
            is WhatsAppVoiceOutcome.Prompt,
            is WhatsAppVoiceOutcome.RetryConfirmation,
            is WhatsAppVoiceOutcome.Completed,
            -> {
                val speech = when (outcome) {
                    is WhatsAppVoiceOutcome.Prompt -> outcome.speech
                    is WhatsAppVoiceOutcome.RetryConfirmation -> outcome.speech
                    is WhatsAppVoiceOutcome.Completed -> outcome.speech
                    is WhatsAppVoiceOutcome.NewMessageConfirmed -> error("unreachable")
                    WhatsAppVoiceOutcome.NotHandled -> error("unreachable")
                }
                val needsFollowUp = outcome is WhatsAppVoiceOutcome.Prompt ||
                    outcome is WhatsAppVoiceOutcome.RetryConfirmation
                activityWhatsAppTurn = needsFollowUp
                scope.launch {
                    coordinatorRef.value?.holdForFollowUp()?.join()
                    messages = messages + ChatMessage(speech, isUser = false)
                    val spoken = ttsController.speak(speech).isSuccess
                    if (needsFollowUp && spoken && activityVisible && WhatsAppVoiceServices.session.pendingMessage != null) {
                        coordinatorRef.value?.requestFollowUpSpeech()?.join()
                    } else {
                        if (needsFollowUp && !spoken) WhatsAppVoiceServices.session.cancel()
                        activityWhatsAppTurn = false
                        coordinatorRef.value?.finishFollowUp()?.join()
                    }
                }
            }
            is WhatsAppVoiceOutcome.NewMessageConfirmed -> {
                activityWhatsAppTurn = true
                scope.launch {
                    coordinatorRef.value?.holdForFollowUp()?.join()
                    messages = messages + ChatMessage(outcome.speech, isUser = false)
                    ttsController.speak(outcome.speech)
                    val launchResult = whatsAppLauncher.launch(outcome.prepared)
                    val error = when (launchResult) {
                        WhatsAppLaunchResult.OPENED -> null
                        WhatsAppLaunchResult.NOT_AVAILABLE -> "WhatsApp ya no está disponible."
                        WhatsAppLaunchResult.FAILED -> "No pude abrir WhatsApp."
                    }
                    error?.let { messages = messages + ChatMessage(it, isUser = false) }
                    activityWhatsAppTurn = false
                    coordinatorRef.value?.finishFollowUp()?.join()
                }
            }
        }
    }
    val errorHandler = rememberUpdatedState<(SpeechRecognitionError) -> Unit> { error ->
        cancelFollowUpTimeout()
        val message = when (error) {
            SpeechRecognitionError.NO_MATCH -> "No pude entender lo que dijiste."
            SpeechRecognitionError.SPEECH_TIMEOUT -> "No escuché ninguna voz."
            SpeechRecognitionError.RECOGNIZER_BUSY ->
                "El reconocimiento de voz está ocupado. Intenta de nuevo."
            SpeechRecognitionError.AUDIO -> "No pude acceder correctamente al micrófono."
            SpeechRecognitionError.NETWORK ->
                "El reconocimiento de voz necesita conexión en este dispositivo."
            SpeechRecognitionError.INSUFFICIENT_PERMISSIONS ->
                "CadrIA necesita permiso para usar el micrófono."
            SpeechRecognitionError.NOT_AVAILABLE ->
                "El reconocimiento de voz no está disponible en este dispositivo."
            SpeechRecognitionError.UNKNOWN -> "No pude iniciar el reconocimiento de voz."
        }
        messages = messages + ChatMessage(message, isUser = false)
        if (activityWhatsAppTurn) {
            activityWhatsAppTurn = false
            WhatsAppVoiceServices.session.cancel()
            coordinatorRef.value?.finishFollowUp()
        } else {
            coordinatorRef.value?.onSpeechTerminated()
        }
    }

    val speechController = remember(context) {
        SpeechRecognitionController(
            context = context,
            onStateChanged = { state ->
                isSpeechListening = state != SpeechRecognitionState.IDLE
                coordinatorRef.value?.onSpeechStateChanged(state)
            },
            onPartialResult = { partialResultHandler.value(it) },
            onFinalResult = { finalResultHandler.value(it) },
            onError = { errorHandler.value(it) },
            onSpeechStarted = { cancelFollowUpTimeout() },
        )
    }

    val voiceScope = remember {
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    }
    val backgroundServiceClient = remember(context) {
        BackgroundWakeWordServiceClient(context, voiceScope)
    }
    val backgroundServiceStatus by backgroundServiceClient.status.collectAsState()
    val backgroundActive = backgroundServiceStatus.modeEnabled
    val wakeWordController = remember(context) {
        InAppWakeWordController(context) {
            Log.i("CadrIA_WAKE_WORD", "Wake word detected: CADRIA")
            voiceScope.launch {
                coordinatorRef.value?.requestSpeech(VoiceActivationSource.WAKE_WORD)
            }
        }
    }
    val voiceCoordinator = remember(speechController, wakeWordController) {
        VoiceSessionCoordinator(
            scope = voiceScope,
            wakeWord = wakeWordController,
            speechRecognition = speechController,
            onStateChanged = { state ->
                wakeWordFlash = state == VoiceSessionState.RELEASING_WAKE_WORD
            },
        )
    }
    SideEffect {
        coordinatorRef.value = voiceCoordinator
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, speechController, voiceCoordinator) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> activityVisible = true
                Lifecycle.Event.ON_STOP -> {
                    cancelFollowUpTimeout()
                    activityVisible = false
                    if (activityWhatsAppTurn) {
                        activityWhatsAppTurn = false
                        ttsController.stop()
                        WhatsAppVoiceServices.session.cancel()
                        voiceCoordinator.finishFollowUp()
                    }
                    voiceCoordinator.updateConditions(
                        wakeWordEnabled = wakeWordActive,
                        activityVisible = false,
                        ttsSpeaking = isSpeaking,
                        backgroundOwnsMicrophone = backgroundActive,
                    ).invokeOnCompletion {
                        backgroundServiceClient.setActivityVisible(false)
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        backgroundServiceClient.bind(activityVisible = true)
        onDispose {
            cancelFollowUpTimeout()
            lifecycleOwner.lifecycle.removeObserver(observer)
            backgroundServiceClient.unbind()
            voiceCoordinator.destroy().invokeOnCompletion { voiceScope.cancel() }
            speechController.destroy()
        }
    }

    LaunchedEffect(activityVisible) {
        if (activityVisible) backgroundServiceClient.setActivityVisible(true)
    }

    LaunchedEffect(wakeWordActive, activityVisible, isSpeaking, backgroundServiceStatus, showWakeWordLab) {
        voiceCoordinator.updateConditions(
            wakeWordEnabled = wakeWordActive && !showWakeWordLab,
            activityVisible = activityVisible,
            ttsSpeaking = isSpeaking,
            backgroundOwnsMicrophone = backgroundServiceStatus.ownsMicrophone,
        )
    }

    val manualMicPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            voiceCoordinator.requestSpeech(VoiceActivationSource.MANUAL)
        } else {
            errorHandler.value(SpeechRecognitionError.INSUFFICIENT_PERMISSIONS)
        }
    }

    fun startManualListening() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED

        if (hasPermission) {
            voiceCoordinator.requestSpeech(VoiceActivationSource.MANUAL)
        } else {
            manualMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun handleContinuedPhoneAction(action: DeviceAction, result: DeviceActionResult) {
        val reply = result.reply ?: if (result.success) {
            "Acción completada."
        } else {
            "No pude completar la llamada."
        }
        messages = messages + ChatMessage(reply, isUser = false)
        if (voiceEnabled) scope.launch { ttsController.speak(reply) }

        pendingPhoneAction = if (result.requiredPermission != null) action else null
        pendingPhonePermission = result.requiredPermission
    }

    val phonePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingPhoneAction
        val requestedPermission = pendingPhonePermission
        pendingPhonePermission = null

        if (granted && action != null) {
            handleContinuedPhoneAction(action, DeviceActionExecutor.execute(context, action))
        } else {
            pendingPhoneAction = null
            val reply = when (requestedPermission) {
                Manifest.permission.READ_CONTACTS ->
                    "No puedo buscar el contacto sin permiso para acceder a tus contactos."
                Manifest.permission.CALL_PHONE ->
                    "No puedo iniciar la llamada sin el permiso de teléfono."
                Manifest.permission.CAMERA ->
                    "No puedo controlar la linterna sin el permiso de cámara."
                else -> "No puedo continuar sin el permiso solicitado."
            }
            messages = messages + ChatMessage(reply, isUser = false)
        }
    }

    LaunchedEffect(pendingPhonePermission) {
        pendingPhonePermission?.let(phonePermissionLauncher::launch)
    }

    LaunchedEffect(incomingIntent) {
        if (incomingIntent?.getBooleanExtra(WakeWordForegroundService.EXTRA_AUTO_LISTEN, false) == true) {
            incomingIntent.removeExtra(WakeWordForegroundService.EXTRA_AUTO_LISTEN)
            voiceCoordinator.requestSpeech(VoiceActivationSource.MANUAL)
        }

        val pendingType = incomingIntent?.getStringExtra(PendingCallNotification.EXTRA_ACTION_TYPE)
        if (pendingType == "CALL_CONTACT" || pendingType == "CALL_NUMBER") {
            val action = DeviceAction(
                type = pendingType,
                query = incomingIntent.getStringExtra(PendingCallNotification.EXTRA_QUERY),
                number = incomingIntent.getStringExtra(PendingCallNotification.EXTRA_NUMBER),
                phoneLabel = incomingIntent.getStringExtra(PendingCallNotification.EXTRA_PHONE_LABEL),
            )
            incomingIntent.removeExtra(PendingCallNotification.EXTRA_ACTION_TYPE)
            incomingIntent.removeExtra(PendingCallNotification.EXTRA_QUERY)
            incomingIntent.removeExtra(PendingCallNotification.EXTRA_NUMBER)
            incomingIntent.removeExtra(PendingCallNotification.EXTRA_PHONE_LABEL)
            handleContinuedPhoneAction(action, DeviceActionExecutor.execute(context, action))
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) wakeWordActive = true }

    val labPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) wakeWordLabRequested = true }

    LaunchedEffect(wakeWordLabRequested) {
        if (!wakeWordLabRequested) return@LaunchedEffect
        if (backgroundActive) {
            backgroundServiceClient.disable()
            backgroundServiceClient.status.first { !it.ownsMicrophone }
        }
        voiceCoordinator.updateConditions(
            wakeWordEnabled = false,
            activityVisible = activityVisible,
            ttsSpeaking = isSpeaking,
            backgroundOwnsMicrophone = backgroundServiceStatus.ownsMicrophone,
        ).join()
        showWakeWordLab = true
        wakeWordLabRequested = false
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> if (granted) backgroundServiceClient.enable() }

    val authorizationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            scope.launch {
                try {
                    val authResult = GoogleAuthManager.authorizationResultFromIntent(context, data)
                    val code = authResult.serverAuthCode
                    if (code != null) {
                        BackendClient.exchangeGoogleAuthCode(code)
                            .onSuccess { googleConnected = true; googleError = null }
                            .onFailure { googleError = "Error del backend: ${it.message}" }
                    } else {
                        googleError = "Google no devolvió un authorization code."
                    }
                } catch (e: Exception) {
                    googleError = "Error procesando autorización: ${e.message}"
                }
            }
        } else {
            googleError = "Autorización cancelada."
        }
    }

    fun connectGoogle() {
        scope.launch {
            try {
                val authResult = GoogleAuthManager.authorize(context)
                if (authResult.hasResolution()) {
                    authResult.pendingIntent?.let {
                        authorizationLauncher.launch(IntentSenderRequest.Builder(it.intentSender).build())
                    } ?: run { googleError = "No se pudo iniciar la autorización." }
                } else {
                    val code = authResult.serverAuthCode
                    if (code != null) {
                        BackendClient.exchangeGoogleAuthCode(code)
                            .onSuccess { googleConnected = true; googleError = null }
                            .onFailure { googleError = "Error del backend: ${it.message}" }
                    } else {
                        googleError = "Google no devolvió un authorization code."
                    }
                }
            } catch (e: Exception) {
                googleError = "Error de autorización: ${e.message}"
            }
        }
    }

    fun toggleWakeWord() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPermission) micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        else wakeWordActive = !wakeWordActive
    }

    fun openWakeWordLab() {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        if (granted) wakeWordLabRequested = true else labPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    fun toggleBackground() {
        val hasMicPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasMicPermission) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val hasNotifPermission = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotifPermission && !backgroundActive) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        if (backgroundActive) backgroundServiceClient.disable()
        else backgroundServiceClient.enable()
    }

    CadrIANavigationHost(
        chat = {
            CadrIAHomeScreen(
                messages = messages,
                input = input,
                state = cadriaState,
                isLoading = isLoading,
                onInputChange = { input = it },
                onMicClick = { startManualListening() },
                onSendClick = { send() },
                onControlsClick = { showControls = true },
            )
        },
        functions = { FunctionsScreen() },
        memory = { MemoryScreen(memoryManagementController) },
        settings = {
            SettingsScreen(
                wakeWordActive = wakeWordActive,
                onWakeWordToggle = { toggleWakeWord() },
                backgroundActive = backgroundActive,
                onBackgroundToggle = { toggleBackground() },
                voiceEnabled = voiceEnabled,
                onVoiceChange = { voiceEnabled = it },
                googleConnected = googleConnected,
                googleError = googleError,
                onGoogleClick = { connectGoogle() },
                onEmailClick = { send("Consulta mi correo") },
                onCalendarClick = { send("Consulta mi calendario") },
                onNotificationSettingsClick = { openNotificationAccessSettings(context) },
                onWakeWordLabClick = { openWakeWordLab() },
                continuousConversation = conversationConfig.enabled,
                onContinuousConversationChange = { enabled ->
                    conversationPreferences.setEnabled(enabled)
                    conversationConfig = conversationPreferences.read()
                    if (!enabled) {
                        cancelFollowUpTimeout()
                        coordinatorRef.value?.cancelActiveSession()
                    }
                },
                followUpSeconds = conversationConfig.followUpSeconds,
                onFollowUpSecondsChange = { seconds ->
                    conversationPreferences.setFollowUpSeconds(seconds)
                    conversationConfig = conversationPreferences.read()
                },
            )
        },
    )

    CadrIAControlSheet(
        visible = showControls,
        onDismiss = { showControls = false },
        wakeWordActive = wakeWordActive,
        onWakeWordToggle = { toggleWakeWord() },
        backgroundActive = backgroundActive,
        onBackgroundToggle = { toggleBackground() },
        voiceEnabled = voiceEnabled,
        onVoiceChange = { voiceEnabled = it },
    )

    if (showWakeWordLab) {
        WakeWordLabDialog(onDismiss = { showWakeWordLab = false })
    }
}
