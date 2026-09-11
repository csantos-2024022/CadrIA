package com.cadria.app.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.StatusError
import com.cadria.app.ui.theme.TextMuted
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun SettingsScreen(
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
    continuousConversation: Boolean,
    onContinuousConversationChange: (Boolean) -> Unit,
    followUpSeconds: Int,
    onFollowUpSecondsChange: (Int) -> Unit,
) {
    var personalizationOpen by remember { mutableStateOf(false) }
    if (personalizationOpen) {
        PersonalizationScreen(onBack = { personalizationOpen = false })
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BackgroundGradient).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Ajustes", color = TextPrimary, style = MaterialTheme.typography.headlineLarge)
            Text("Configura tu experiencia con CadrIA", color = TextSecondary)
            Spacer(Modifier.height(8.dp))
        }
        item {
            SettingsGroup("PERSONALIZACIÓN") {
                SettingAction("Personalización", "Perfil, alias de contactos y lugares", { personalizationOpen = true })
            }
        }
        item {
            SettingsGroup("VOZ") {
                SettingToggle("Wake word CadrIA", "Activación por voz", wakeWordActive, onWakeWordToggle)
                SettingToggle("Segundo plano", "Escuchar mientras usas otras apps", backgroundActive, onBackgroundToggle)
                SettingToggle("Respuestas por voz", "Reproducir respuestas con TTS", voiceEnabled) { onVoiceChange(!voiceEnabled) }
                SettingToggle(
                    "Conversación continua",
                    "Permite seguir hablando sin repetir CadrIA",
                    continuousConversation,
                ) { onContinuousConversationChange(!continuousConversation) }
                if (continuousConversation) {
                    SettingAction("Ventana de seguimiento", "$followUpSeconds segundos") {
                        onFollowUpSecondsChange(when (followUpSeconds) { 5 -> 10; 10 -> 15; else -> 5 })
                    }
                }
            }
        }
        item {
            SettingsGroup("INTEGRACIONES") {
                SettingAction("Google", if (googleConnected) "Cuenta conectada" else "Conectar Gmail y Calendar", onGoogleClick)
                SettingAction("Correo", "Consultar Gmail", onEmailClick)
                SettingAction("Calendario", "Consultar próximos eventos", onCalendarClick)
                googleError?.let { Text(it, color = StatusError, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(14.dp)) }
            }
        }
        item {
            SettingsGroup("SISTEMA") {
                SettingAction("Permisos de notificaciones", "Administrar acceso del dispositivo", onNotificationSettingsClick)
                SettingAction("Wake Word Lab", "Diagnóstico pasivo temporal", onWakeWordLabClick)
                SettingInfo("Estado", "Asistente conectado", "ACTIVA")
            }
        }
        item {
            SettingsGroup("INFORMACIÓN") {
                SettingInfo("CadrIA", "Tu asistente personal", "v1.1")
            }
        }
    }
}

@Composable
private fun SettingsGroup(label: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, color = TextMuted, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
        GlassSurface(modifier = Modifier.fillMaxWidth(), elevation = 10.dp) { Column(Modifier.padding(vertical = 4.dp)) { content() } }
    }
}

@Composable
private fun SettingToggle(title: String, subtitle: String, checked: Boolean, onClick: () -> Unit) {
    SettingRow(title, subtitle, onClick) {
        Switch(checked, { onClick() }, colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = AccentPurple, uncheckedTrackColor = Color(0xFF211A29), uncheckedBorderColor = Color.Transparent))
    }
}

@Composable
private fun SettingAction(title: String, subtitle: String, onClick: () -> Unit) = SettingRow(title, subtitle, onClick) {
    Text("›", color = AccentPurple, style = MaterialTheme.typography.titleLarge)
}

@Composable
private fun SettingInfo(title: String, subtitle: String, value: String) = SettingRow(title, subtitle, {}) {
    Text(value, color = AccentPurple, style = MaterialTheme.typography.labelMedium)
}

@Composable
private fun SettingRow(title: String, subtitle: String, onClick: () -> Unit, trailing: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
        }
        Spacer(Modifier.padding(5.dp))
        trailing()
    }
}
