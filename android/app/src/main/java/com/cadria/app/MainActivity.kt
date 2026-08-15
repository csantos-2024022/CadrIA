package com.cadria.app

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.cadria.app.network.BackendClient
import com.cadria.app.ui.theme.CadrIATheme
import com.cadria.app.wakeword.WakeWordForegroundService
import com.rementia.openwakeword.lib.WakeWordEngine
import com.rementia.openwakeword.lib.model.DetectionMode
import com.rementia.openwakeword.lib.model.WakeWordModel
import kotlinx.coroutines.launch
import java.util.Locale

data class ChatMessage(val text: String, val isUser: Boolean)

class MainActivity : ComponentActivity() {

    private var currentIntentState = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CrashLogger.install(this)
        enableEdgeToEdge()
        currentIntentState.value = intent
        setContent {
            CadrIATheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    ChatScreen(
                        modifier = Modifier.padding(innerPadding),
                        incomingIntent = currentIntentState.value
                    )
                }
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
fun ChatScreen(modifier: Modifier = Modifier, incomingIntent: Intent? = null) {
    var messages by remember { mutableStateOf(listOf<ChatMessage>()) }
    var input by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var wakeWordActive by remember { mutableStateOf(false) }
    var backgroundActive by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val ttsRef = remember { mutableStateOf<TextToSpeech?>(null) }
    DisposableEffect(Unit) {
        lateinit var tts: TextToSpeech
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts.language = Locale("es", "GT")
            }
        }
        ttsRef.value = tts
        onDispose {
            tts.stop()
            tts.shutdown()
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty() || isLoading) return

        messages = messages + ChatMessage(text, isUser = true)
        input = ""
        isLoading = true

        scope.launch {
            BackendClient.sendMessage(text)
                .onSuccess { reply ->
                    messages = messages + ChatMessage(reply, isUser = false)
                    if (voiceEnabled) {
                        ttsRef.value?.speak(reply, TextToSpeech.QUEUE_FLUSH, null, null)
                    }
                }
                .onFailure { err ->
                    messages = messages + ChatMessage("Error: ${err.message}", isUser = false)
                }
            isLoading = false
        }
    }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spokenText = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spokenText.isNullOrBlank()) {
                input = spokenText
                send()
            }
        }
    }

    fun startListening() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-GT")
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Dile algo a CadrIA...")
        }
        try {
            speechLauncher.launch(intent)
        } catch (e: Exception) {
        }
    }

    LaunchedEffect(incomingIntent) {
        if (incomingIntent?.getBooleanExtra(WakeWordForegroundService.EXTRA_AUTO_LISTEN, false) == true) {
            incomingIntent.removeExtra(WakeWordForegroundService.EXTRA_AUTO_LISTEN)
            startListening()
        }
    }

    val engineRef = remember { mutableStateOf<WakeWordEngine?>(null) }

val micPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
) { granted ->
    if (granted) {
        wakeWordActive = true
    }
}

val notificationPermissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
) { granted ->
    if (granted) {
        backgroundActive = true
    }
}

fun releaseInAppEngine() {
    engineRef.value?.let {
        it.stop()
        it.release()
    }
    engineRef.value = null
}

fun createInAppEngineIfNeeded() {
    if (engineRef.value != null) return
    try {
        engineRef.value = WakeWordEngine(
            context = context,
            models = listOf(
                WakeWordModel("Hey Jarvis", "hey_jarvis_v0.1.onnx", threshold = 0.5f)
            ),
            detectionMode = DetectionMode.SINGLE_BEST
        )
    } catch (e: Throwable) {
        Log.e("CadrIA", "Error creando WakeWordEngine (app abierta)", e)
    }
}

DisposableEffect(Unit) {
    onDispose { releaseInAppEngine() }
}

LaunchedEffect(wakeWordActive, backgroundActive) {
    if (wakeWordActive && !backgroundActive) {
        createInAppEngineIfNeeded()
        val engine = engineRef.value ?: return@LaunchedEffect
        engine.start()
        launch {
            engine.detections.collect { detection ->
                Log.d("CadrIA", "Wake word detectada: ${detection.model.name} (${detection.score})")
                startListening()
            }
        }
    } else {
        releaseInAppEngine()
    }
}

    fun toggleWakeWord() {
        val hasPermission = ContextCompat.checkSelfPermission(
            context, Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPermission) {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        } else {
            wakeWordActive = !wakeWordActive
        }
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

        backgroundActive = !backgroundActive
        val serviceIntent = Intent(context, WakeWordForegroundService::class.java)
        if (backgroundActive) {
            ContextCompat.startForegroundService(context, serviceIntent)
        } else {
            context.stopService(serviceIntent)
        }
    }

    Column(modifier = modifier.fillMaxSize().padding(16.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Button(onClick = { openNotificationAccessSettings(context) }) {
                Text("Notificaciones")
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("🔊")
                Switch(checked = voiceEnabled, onCheckedChange = { voiceEnabled = it })
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (wakeWordActive) "🟢 App abierta" else "⚪ App abierta")
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = wakeWordActive,
                onCheckedChange = { toggleWakeWord() },
                enabled = !backgroundActive
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (backgroundActive) "🎙️ Segundo plano (mic siempre visible)" else "⚪ Segundo plano")
            Spacer(modifier = Modifier.width(8.dp))
            Switch(checked = backgroundActive, onCheckedChange = { toggleBackground() })
        }
        Spacer(modifier = Modifier.height(8.dp))

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { msg ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (msg.isUser) Arrangement.End else Arrangement.Start
                ) {
                    Surface(
                        color = if (msg.isUser)
                            MaterialTheme.colorScheme.primaryContainer
                        else
                            MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Text(text = msg.text, modifier = Modifier.padding(12.dp))
                    }
                }
            }
            if (isLoading) {
                item {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("Escribe algo para CadrIA...") },
                singleLine = true
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(onClick = { startListening() }) {
                Text("🎤")
            }
            Spacer(modifier = Modifier.width(4.dp))
            Button(onClick = { send() }, enabled = !isLoading) {
                Text("Enviar")
            }
        }
    }
}