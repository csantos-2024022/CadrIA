package com.cadria.app.ui.controls

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.theme.*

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

    onNotificationSettingsClick: () -> Unit
) {
    if (!visible) return

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color.Transparent,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 10.dp, bottom = 8.dp)
                    .width(42.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(100))
                    .background(Color.White.copy(alpha = 0.25f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 24.dp)
                .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                .background(GlassTintStrong)
                .border(
                    width = 1.dp,
                    color = GlassBorder,
                    shape = RoundedCornerShape(
                        topStart = 30.dp,
                        topEnd = 30.dp
                    )
                )
                .padding(22.dp)
        ) {

            Text(
                text = "Controles de CadrIA",
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary
            )

            Text(
                text = "Configura cómo interactúa tu asistente",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )

            Spacer(modifier = Modifier.height(26.dp))

            SectionLabel("ASISTENTE")

            ControlSwitch(
                title = "Wake word",
                subtitle = "Detectar \"Hey Jarvis\"",
                checked = wakeWordActive,
                onClick = onWakeWordToggle
            )

            ControlSwitch(
                title = "Segundo plano",
                subtitle = "Mantener CadrIA escuchando",
                checked = backgroundActive,
                onClick = onBackgroundToggle
            )

            ControlSwitch(
                title = "Respuestas por voz",
                subtitle = "CadrIA responde utilizando TTS",
                checked = voiceEnabled,
                onClick = {
                    onVoiceChange(!voiceEnabled)
                }
            )

            SectionDivider()

            SectionLabel("CUENTA")

            ActionRow(
                title = "Google",
                subtitle = if (googleConnected)
                    "Cuenta conectada"
                else
                    "Correo y calendario",
                action = if (googleConnected)
                    "Conectado"
                else
                    "Conectar",
                onClick = onGoogleClick
            )

            googleError?.let { error ->
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodyMedium,
                    color = StatusError,
                    modifier = Modifier.padding(
                        start = 4.dp,
                        top = 8.dp
                    )
                )
            }

            SectionDivider()

            SectionLabel("SISTEMA")

            ActionRow(
                title = "Notificaciones",
                subtitle = "Acceso a notificaciones del dispositivo",
                action = "Configurar",
                onClick = onNotificationSettingsClick
            )

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = TextMuted,
        modifier = Modifier.padding(
            start = 4.dp,
            bottom = 8.dp
        )
    )
}

@Composable
private fun SectionDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 20.dp),
        color = Color.White.copy(alpha = 0.08f)
    )
}

@Composable
private fun ControlSwitch(
    title: String,
    subtitle: String,
    checked: Boolean,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(
                horizontal = 4.dp,
                vertical = 12.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Switch(
            checked = checked,
            onCheckedChange = { onClick() }
        )
    }
}

@Composable
private fun ActionRow(
    title: String,
    subtitle: String,
    action: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(
                horizontal = 4.dp,
                vertical = 12.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Text(
            text = action,
            style = MaterialTheme.typography.labelLarge,
            color = AccentCyan
        )
    }
}