package com.cadria.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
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
import com.cadria.app.network.DeviceAction
import com.cadria.app.assistant.AssistantTurnProcessor
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.assistant.CadrIAOrb
import com.cadria.app.ui.glass.GlassButton
import com.cadria.app.ui.glass.GlassCard
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.CadrIATheme
import com.cadria.app.ui.theme.GlassBorder
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import com.cadria.app.ui.theme.AccentCyan
import com.cadria.app.wakeword.WakeWordForegroundService
import com.cadria.app.wakeword.InAppWakeWordController
import com.cadria.app.wakeword.BackgroundWakeWordServiceClient
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild
import kotlinx.coroutines.launch
import com.cadria.app.ui.assistant.AssistantHeader
import com.cadria.app.ui.assistant.AssistantStatus
import com.cadria.app.ui.controls.CadrIAControlSheet
import androidx.compose.ui.graphics.Color
import com.cadria.app.ui.chat.ChatInputBar
import com.cadria.app.ui.glass.GlassPill
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.blur
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.AccentBlue
import com.cadria.app.ui.chat.ChatBubble
import com.cadria.app.ui.chat.ThinkingIndicator
import androidx.compose.foundation.lazy.rememberLazyListState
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
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var isSpeaking by remember { mutableStateOf(false) }
    var isSpeechListening by remember { mutableStateOf(false) }
    var wakeWordFlash by remember { mutableStateOf(false) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var wakeWordActive by remember { mutableStateOf(false) }
    var activityVisible by remember { mutableStateOf(true) }
    var googleConnected by remember { mutableStateOf(false) }
    var googleError by remember { mutableStateOf<String?>(null) }
    var showControls by remember { mutableStateOf(false) }
    var pendingPhoneAction by remember { mutableStateOf<DeviceAction?>(null) }
    var pendingPhonePermission by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val hazeState = remember { HazeState() }

    LaunchedEffect(messages.size, isLoading) {
    if (messages.isNotEmpty()) {
        listState.animateScrollToItem(
            index = if (isLoading) messages.size else messages.lastIndex
        )
    }
}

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
    val ttsController = remember(context) {
        TextToSpeechController(context) { speaking -> isSpeaking = speaking }
    }
    DisposableEffect(Unit) {
        onDispose {
            ttsController.destroy()
        }
    }

    fun send(message: String = input) {
        val text = message.trim()
        if (text.isEmpty() || isLoading) return

        messages = messages + ChatMessage(text, isUser = true)
        input = ""
        isLoading = true

        scope.launch {
            assistantTurnProcessor.process(text)
                .onSuccess { turn ->
                    messages = messages + ChatMessage(
                        turn.reply,
                        isUser = false
                    )

                    if (voiceEnabled) {
                        ttsController.speak(turn.reply)
                    }

                    turn.actionResult?.requiredPermission?.let { permission ->
                        pendingPhoneAction = turn.action
                        pendingPhonePermission = permission
                    }
                }
                .onFailure { err ->
                    messages = messages + ChatMessage("Error: ${err.message}", isUser = false)
                }
            isLoading = false
        }
    }

    val partialResultHandler = rememberUpdatedState<(String) -> Unit> { partial ->
        input = partial
    }
    val coordinatorRef = remember { mutableStateOf<VoiceSessionCoordinator?>(null) }

    val finalResultHandler = rememberUpdatedState<(String) -> Unit> { finalText ->
        input = finalText
        send(finalText)
        coordinatorRef.value?.onSpeechTerminated()
    }
    val errorHandler = rememberUpdatedState<(SpeechRecognitionError) -> Unit> { error ->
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
        coordinatorRef.value?.onSpeechTerminated()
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
                    activityVisible = false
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
            lifecycleOwner.lifecycle.removeObserver(observer)
            backgroundServiceClient.unbind()
            voiceCoordinator.destroy().invokeOnCompletion { voiceScope.cancel() }
            speechController.destroy()
        }
    }

    LaunchedEffect(activityVisible) {
        if (activityVisible) backgroundServiceClient.setActivityVisible(true)
    }

    LaunchedEffect(wakeWordActive, activityVisible, isSpeaking, backgroundServiceStatus) {
        voiceCoordinator.updateConditions(
            wakeWordEnabled = wakeWordActive,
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

    // ---------- UI ----------
    // ---------- UI ----------

// ---------- UI ----------

Box(
    modifier = Modifier
        .fillMaxSize()
        .background(BackgroundGradient)
        .haze(state = hazeState)
) {

    // Glow azul
    Box(
        modifier = Modifier
            .size(260.dp)
            .align(Alignment.TopCenter)
            .offset(y = 110.dp)
            .blur(80.dp)
            .background(
                color = AccentBlue.copy(alpha = 0.12f),
                shape = CircleShape
            )
    )

    // Glow violeta
    Box(
        modifier = Modifier
            .size(220.dp)
            .align(Alignment.TopCenter)
            .offset(x = 70.dp, y = 150.dp)
            .blur(90.dp)
            .background(
                color = AccentPurple.copy(alpha = 0.10f),
                shape = CircleShape
            )
    )

    // Contenido principal
    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp)
    ) {

        Spacer(modifier = Modifier.height(10.dp))

        AssistantHeader(
            onControlsClick = {
                showControls = true
            }
        )

        Spacer(modifier = Modifier.height(30.dp))

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            CadrIAOrb(
                state = cadriaState,
                size = 200.dp
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            AssistantStatus(
                state = cadriaState
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center
        ) {
            GlassPill(
                icon = "✉",
                text = "Correo",
                hazeState = hazeState,
                onClick = {
                    input = "Consulta mi correo"
                    send()
                }
            )

            Spacer(modifier = Modifier.width(10.dp))

            GlassPill(
                icon = "◷",
                text = "Calendario",
                hazeState = hazeState,
                onClick = {
                    input = "Consulta mi calendario"
                    send()
                }
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(
                    top = 4.dp,
                    bottom = 12.dp
                )
            ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        if (msg.isUser)
                            Arrangement.End
                        else
                            Arrangement.Start
                ) {
                    ChatBubble(
                        text = msg.text,
                        isUser = msg.isUser,
                        modifier = Modifier.fillMaxWidth(0.82f)
                    )
                }
            }

            if (isLoading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start
                    ) {
                        ThinkingIndicator()
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        ChatInputBar(
            input = input,
            onInputChange = { input = it },
            onMicClick = { startManualListening() },
            onSendClick = { send() },
            hazeState = hazeState,
            state = cadriaState,
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
        )

        Spacer(modifier = Modifier.height(12.dp))
    }

    CadrIAControlSheet(
        visible = showControls,
        onDismiss = { showControls = false },

        wakeWordActive = wakeWordActive,
        onWakeWordToggle = { toggleWakeWord() },

        backgroundActive = backgroundActive,
        onBackgroundToggle = { toggleBackground() },

        voiceEnabled = voiceEnabled,
        onVoiceChange = { voiceEnabled = it },

        googleConnected = googleConnected,
        googleError = googleError,

        onGoogleClick = { connectGoogle() },

        onNotificationSettingsClick = {
            openNotificationAccessSettings(context)
        }
    )
}

    // ─────────────────────────────
    // Panel de controles
    // ─────────────────────────────

    CadrIAControlSheet(
        visible = showControls,

        onDismiss = {
            showControls = false
        },

        wakeWordActive = wakeWordActive,

        onWakeWordToggle = {
            toggleWakeWord()
        },

        backgroundActive = backgroundActive,

        onBackgroundToggle = {
            toggleBackground()
        },

        voiceEnabled = voiceEnabled,

        onVoiceChange = {
            voiceEnabled = it
        },

        googleConnected = googleConnected,

        googleError = googleError,

        onGoogleClick = {
            connectGoogle()
        },

        onNotificationSettingsClick = {
            openNotificationAccessSettings(context)
        }
    )
}
