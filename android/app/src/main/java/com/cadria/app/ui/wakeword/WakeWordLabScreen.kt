package com.cadria.app.ui.wakeword

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.StatusActive
import com.cadria.app.ui.theme.TextMuted
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import com.cadria.app.wakeword.SHADOW_THRESHOLDS
import com.cadria.app.wakeword.WakeWordLabLabel
import com.cadria.app.wakeword.WakeWordLabState
import java.util.Locale

@Composable
fun WakeWordLabScreen(
    state: WakeWordLabState,
    onLabelSelected: (WakeWordLabLabel) -> Unit,
    onNewAttempt: () -> Unit,
    onExit: () -> Unit,
) {
    BackHandler(onBack = onExit)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BackgroundGradient)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "‹",
                color = AccentPurple,
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.clickable(onClick = onExit).padding(end = 14.dp),
            )
            Column {
                Text("CadrIA — Wake Word Lab", color = TextPrimary, style = MaterialTheme.typography.headlineSmall)
                Text("Modo sombra · no activa el asistente", color = StatusActive, style = MaterialTheme.typography.bodySmall)
            }
        }

        LabCard("MODELOS") {
            ModelRow("Modelo estable", "Hey Jarvis", "Threshold: 0.50")
            Spacer(Modifier.padding(top = 5.dp))
            ModelRow("Modelo experimental", "CadrIA v0.2", "Solo medición")
        }

        LabCard("SCORES CADRIA") {
            ScoreRow("Score actual", state.currentScore)
            ScoreRow("Pico últimos 3 segundos", state.recentPeak)
            ScoreRow("Pico del intento", state.attemptPeak)
            ScoreRow("Máximo de sesión", state.sessionMaximum)
        }

        LabCard("CONTADORES SOMBRA") {
            SHADOW_THRESHOLDS.forEach { threshold ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatScore(threshold), color = TextSecondary)
                    Text((state.shadowCounts[threshold] ?: 0).toString(), color = TextPrimary)
                }
            }
        }

        Text("ETIQUETA DEL INTENTO", color = TextMuted, style = MaterialTheme.typography.labelMedium)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            WakeWordLabLabel.entries.chunked(2).forEach { labels ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labels.forEach { label ->
                        val selected = state.selectedLabel == label
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .background(
                                    if (selected) AccentPurple.copy(alpha = .28f) else Color.White.copy(alpha = .06f),
                                    RoundedCornerShape(14.dp),
                                )
                                .clickable { onLabelSelected(label) }
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(label.displayName, color = if (selected) TextPrimary else TextSecondary)
                        }
                    }
                    if (labels.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        Button(
            onClick = onNewAttempt,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = AccentPurple),
            shape = RoundedCornerShape(18.dp),
        ) {
            Text("Nuevo intento · ${state.attemptNumber}", modifier = Modifier.padding(vertical = 5.dp))
        }
        Text(
            "No se guarda audio ni se envían datos fuera del teléfono.",
            color = TextMuted,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
    }
}

@Composable
private fun LabCard(title: String, content: @Composable () -> Unit) {
    GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, color = TextMuted, style = MaterialTheme.typography.labelMedium)
            content()
        }
    }
}

@Composable
private fun ModelRow(label: String, model: String, detail: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(label, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            Text(model, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
        }
        Text(detail, color = AccentPurple, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun ScoreRow(label: String, score: Float) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = TextSecondary)
        Text(formatScore(score), color = TextPrimary, style = MaterialTheme.typography.titleMedium)
    }
}

private fun formatScore(score: Float): String = String.format(Locale.US, "%.3f", score)
