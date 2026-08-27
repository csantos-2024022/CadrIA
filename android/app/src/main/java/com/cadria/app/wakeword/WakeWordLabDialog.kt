package com.cadria.app.wakeword

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private val diagnosticLabels = listOf(
    "CadrIA normal", "CadrIA voz baja", "CadrIA rápida", "CadrIA lenta",
    "CA", "CAD", "CADA", "cada día", "cadera", "cadena", "cadencia", "cardia",
    "Adrián", "Andrea", "Cádiz", "cuadrilla", "conversación normal",
    "televisión/música", "silencio",
)

@Composable
fun WakeWordLabDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val tracker = remember { WakeWordDiagnosticTracker() }
    val workerScope = remember { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    var snapshot by remember { mutableStateOf(tracker.snapshot()) }
    var label by remember { mutableStateOf(diagnosticLabels.first()) }
    var error by remember { mutableStateOf<String?>(null) }
    var closing by remember { mutableStateOf(false) }
    val controller = remember(context) {
        InAppWakeWordController(
            context = context,
            onDetected = {},
            onScore = tracker::record,
            mode = WakeWordRunMode.DIAGNOSTIC_PASSIVE,
        )
    }

    fun closeSafely() {
        if (closing) return
        closing = true
        workerScope.launch {
            controller.destroy()
            withContext(Dispatchers.Main) { onDismiss() }
        }
    }

    DisposableEffect(controller) {
        workerScope.launch {
            runCatching { controller.start() }.onFailure {
                withContext(Dispatchers.Main) { error = "No pude iniciar el micrófono del laboratorio." }
            }
        }
        onDispose {
            workerScope.launch {
                controller.destroy()
                workerScope.cancel()
            }
        }
    }
    LaunchedEffect(Unit) {
        while (true) {
            snapshot = tracker.snapshot()
            delay(125L)
        }
    }

    Dialog(
        onDismissRequest = ::closeSafely,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().background(BackgroundGradient).statusBarsPadding().navigationBarsPadding(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Text("CadrIA — Wake Word Lab", color = TextPrimary, style = MaterialTheme.typography.headlineMedium)
                Text("Diagnóstico pasivo · nada sale del teléfono", color = TextSecondary)
            }
            item {
                GlassSurface(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Metric("Modelo", "CadrIA v0.2")
                        Metric("Threshold real", "0.50")
                        Metric("Score actual", snapshot.currentScore.score())
                        Metric("Pico últimos 3 s", snapshot.recentPeak.score())
                        Metric("Pico del intento", snapshot.attemptPeak.score())
                        Metric("Máximo de sesión", snapshot.sessionPeak.score())
                        Metric("Frames consecutivos > 0.50", snapshot.consecutiveHighFrames.toString())
                        Metric("Duración sobre 0.50", "${snapshot.highDurationMs} ms")
                        Metric("Intentos", snapshot.attempts.toString())
                    }
                }
            }
            item {
                Text("ETIQUETA DEL INTENTO", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(diagnosticLabels) { option ->
                        FilterChip(selected = label == option, onClick = { label = option }, label = { Text(option) })
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { tracker.newAttempt(); snapshot = tracker.snapshot() }, modifier = Modifier.weight(1f)) {
                        Text("Nuevo intento")
                    }
                    OutlinedButton(onClick = { tracker.reset(); snapshot = tracker.snapshot() }, modifier = Modifier.weight(1f)) {
                        Text("Reiniciar")
                    }
                }
            }
            item {
                GlassSurface(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("DETECCIONES SOMBRA", color = TextSecondary, style = MaterialTheme.typography.labelMedium)
                        WAKE_WORD_LAB_THRESHOLDS.forEach { threshold ->
                            Metric(threshold.score(), snapshot.shadowDetections[threshold].orEmpty().toString())
                        }
                    }
                }
            }
            error?.let { message -> item { Text(message, color = Color(0xFFFF8295)) } }
            item {
                Text("Durante este modo no se inicia STT, Vosk, backend, TTS ni acciones; no se guarda audio ni scores.", color = TextSecondary)
                OutlinedButton(onClick = ::closeSafely, enabled = !closing, modifier = Modifier.fillMaxWidth().padding(top = 10.dp)) {
                    Text(if (closing) "Cerrando…" else "Cerrar laboratorio")
                }
            }
        }
    }
}

@Composable
private fun Metric(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextSecondary)
        Text(value, color = TextPrimary)
    }
}

private fun Float.score() = String.format(Locale.US, "%.3f", this)
private fun Int?.orEmpty() = this ?: 0
