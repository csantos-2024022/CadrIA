package com.cadria.app.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.StatusError
import com.cadria.app.ui.theme.TextMuted
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CadrIAControlSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    wakeWordActive: Boolean,
    onWakeWordToggle: () -> Unit,
    backgroundActive: Boolean,
    onBackgroundToggle: () -> Unit,
    voiceEnabled: Boolean,
    onVoiceChange: (Boolean) -> Unit,
    googleConnected: Boolean,
    googleError: String?,
    onGoogleClick: () -> Unit,
    onEmailClick: () -> Unit,
    onCalendarClick: () -> Unit,
    onNotificationSettingsClick: () -> Unit,
    onWakeWordLabClick: () -> Unit,
) {
    if (!visible) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = .72f),
        dragHandle = null,
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
            shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
            elevation = 28.dp,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 14.dp),
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterHorizontally)
                        .width(54.dp)
                        .height(4.dp)
                        .background(Brush.horizontalGradient(listOf(Color.Transparent, AccentPurple, Color.Transparent)), CircleShape)
                )
                Spacer(Modifier.height(19.dp))
                Text("Centro de control", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
                Text("Configura CadrIA sin salir de la conversación", color = TextSecondary)
                Spacer(Modifier.height(22.dp))

                ControlGroup("GENERAL") {
                    ToggleRow("✦", "Hey Jarvis", "Activación por wake word", wakeWordActive, onWakeWordToggle)
                    ToggleRow("◉", "Segundo plano", "Escuchar mientras usas otras apps", backgroundActive, onBackgroundToggle)
                    ToggleRow("◖", "Respuestas por voz", "Reproducir respuestas con TTS", voiceEnabled) { onVoiceChange(!voiceEnabled) }
                }

                Spacer(Modifier.height(15.dp))
                ControlGroup("INTEGRACIONES") {
                    ActionRow("G", "Google", if (googleConnected) "Cuenta conectada" else "Conectar Gmail y Calendar", if (googleConnected) "✓" else "›", onGoogleClick)
                    ActionRow("✉", "Correo", "Consultar Gmail", "›", onEmailClick)
                    ActionRow("◷", "Calendario", "Consultar próximos eventos", "›", onCalendarClick)
                    ActionRow("●", "Notificaciones", "Acceso del dispositivo", "›", onNotificationSettingsClick)
                    googleError?.let { Text(it, color = StatusError, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp)) }
                }

                Spacer(Modifier.height(15.dp))
                ControlGroup("SISTEMA") {
                    ActionRow("◉", "Wake Word Lab", "CadrIA v0.2 en modo sombra", "›", onWakeWordLabClick)
                    InfoRow("CadrIA", "Asistente conectado", "ACTIVA")
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun ControlGroup(label: String, content: @Composable ColumnScope.() -> Unit) {
    Text(label, color = TextMuted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 7.dp, bottom = 8.dp))
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = .055f), Color(0xFF0A0710).copy(alpha = .78f))), RoundedCornerShape(24.dp))
            .padding(vertical = 5.dp),
        content = content,
    )
}

@Composable
private fun ToggleRow(icon: String, title: String, subtitle: String, checked: Boolean, onClick: () -> Unit) {
    ControlRow(icon, title, subtitle, onClick) {
        Switch(
            checked = checked,
            onCheckedChange = { onClick() },
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AccentPurple,
                uncheckedThumbColor = TextSecondary,
                uncheckedTrackColor = Color(0xFF211A29),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun ActionRow(icon: String, title: String, subtitle: String, action: String, onClick: () -> Unit) {
    ControlRow(icon, title, subtitle, onClick) {
        Text(action, color = AccentPurple, style = MaterialTheme.typography.titleMedium)
    }
}

@Composable
private fun InfoRow(title: String, subtitle: String, status: String) {
    ControlRow("✧", title, subtitle, {}) {
        Text(status, color = Color(0xFF9AEEBF), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun ControlRow(
    icon: String,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    trailing: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(39.dp).background(Brush.radialGradient(listOf(Color(0xFF57338A), Color(0xFF1B1029))), RoundedCornerShape(13.dp)),
            contentAlignment = Alignment.Center,
        ) { Text(icon, color = TextPrimary) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.width(10.dp))
        trailing()
    }
}
