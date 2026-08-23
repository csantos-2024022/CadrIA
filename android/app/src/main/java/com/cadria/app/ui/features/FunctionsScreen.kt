package com.cadria.app.ui.features

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.navigation.AppSection
import com.cadria.app.ui.navigation.SectionGlyph
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding

private data class CapabilityGroup(val title: String, val items: List<Pair<String, String>>)

private val capabilityGroups = listOf(
    CapabilityGroup("COMUNICACIÓN", listOf("WhatsApp" to "Enviar y responder mensajes", "Llamadas" to "Contactos y números")),
    CapabilityGroup("MÚSICA", listOf("YouTube Music" to "Buscar y reproducir música", "Controles multimedia" to "Pausar, continuar y cambiar canción")),
    CapabilityGroup("PRODUCTIVIDAD", listOf("Recordatorios" to "Avisos locales que sobreviven al cierre", "Alarmas" to "Crear alarmas por voz", "Temporizadores" to "Iniciar cuentas regresivas", "Google Calendar" to "Consultar próximos eventos")),
    CapabilityGroup("INFORMACIÓN", listOf("Búsqueda web" to "Información pública y actual", "Conversación" to "Preguntas y asistencia con Gemini", "Gmail" to "Consultar el correo conectado")),
    CapabilityGroup("DISPOSITIVO", listOf("Linterna" to "Encender y apagar", "Volumen" to "Subir, bajar y silenciar", "Batería" to "Consultar el nivel actual", "Aplicaciones" to "Abrir apps instaladas")),
)

@Composable
fun FunctionsScreen() {
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BackgroundGradient).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Funciones", color = TextPrimary, style = MaterialTheme.typography.headlineLarge)
            Text("Todo lo que puedes pedirle a CadrIA", color = TextSecondary)
            Spacer(Modifier.height(8.dp))
        }
        items(capabilityGroups, key = { it.title }) { group ->
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(group.title, color = AccentPurple.copy(alpha = .82f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
                group.items.forEach { (title, subtitle) -> CapabilityCard(title, subtitle) }
            }
        }
    }
}

@Composable
private fun CapabilityCard(title: String, subtitle: String) {
    GlassSurface(modifier = Modifier.fillMaxWidth(), elevation = 9.dp) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionGlyph(AppSection.FUNCTIONS, Color(0xFFD5B7FF), Modifier.size(25.dp))
            Column(Modifier.padding(start = 14.dp)) {
                Text(title, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
