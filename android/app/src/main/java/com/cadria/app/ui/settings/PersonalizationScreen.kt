package com.cadria.app.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cadria.app.memory.BackendMemoryGateway
import com.cadria.app.memory.MemoryItem
import com.cadria.app.personalization.AndroidPersonalizationStore
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

private data class PersonalEdit(val section: Int, val id: String, val key: String, val value: String)

@Composable
fun PersonalizationScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember(context) { AndroidPersonalizationStore.get(context) }
    val data by store.state.collectAsState()
    val scope = rememberCoroutineScope()
    var profile by remember { mutableStateOf<List<MemoryItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    var section by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<PersonalEdit?>(null) }
    var deleting by remember { mutableStateOf<PersonalEdit?>(null) }
    var busy by remember { mutableStateOf(false) }
    suspend fun refresh() {
        loading = true
        BackendMemoryGateway.list().onSuccess { profile = it; error = null }
            .onFailure { error = "No pude cargar el perfil. Los contactos y lugares locales siguen disponibles." }
        loading = false
    }
    LaunchedEffect(Unit) { refresh() }
    BackHandler(onBack = onBack)
    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BackgroundGradient).statusBarsPadding(),
        contentPadding = PaddingValues(18.dp, 16.dp, 18.dp, 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            TextButton(onClick = onBack) { Text("‹ Ajustes") }
            Text("Personalización", color = TextPrimary, style = MaterialTheme.typography.headlineMedium)
            Text("Solo lo que decides guardar", color = TextSecondary)
            Row {
                listOf("Perfil", "Contactos", "Lugares").forEachIndexed { index, label ->
                    TextButton(onClick = { section = index }) { Text(if (section == index) "• $label" else label) }
                }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        }
        if (section == 0) {
            item {
                Text("Datos guardados en Memoria V1. Para añadir uno, di: «Recuerda que puedes llamarme Cristian».", color = TextSecondary)
                TextButton(onClick = { scope.launch { refresh() } }, enabled = !loading) { Text(if (loading) "Cargando…" else "Actualizar") }
                if (!loading && profile.isEmpty()) Text("No hay datos guardados.", color = TextSecondary)
            }
            items(profile, key = { "profile-${it.id}" }) { memory ->
                PersonalRow(memory.key, memory.value, { editing = PersonalEdit(0, memory.id.toString(), memory.key, memory.value) }, { deleting = PersonalEdit(0, memory.id.toString(), memory.key, memory.value) })
            }
        }
        if (section == 1) {
            item { Text("En este teléfono. Añade o cambia la asociación diciendo: «Cuando diga mamá me refiero a María Santos». Siempre te pediré confirmación.", color = TextSecondary) }
            if (data.aliases.isEmpty()) item { Text("No hay alias guardados.", color = TextSecondary) }
            items(data.aliases, key = { "alias-${it.alias}" }) { alias ->
                PersonalRow(alias.alias, alias.label, { editing = PersonalEdit(1, alias.alias, alias.alias, alias.label) }, { deleting = PersonalEdit(1, alias.alias, alias.alias, alias.label) })
            }
        }
        if (section == 2) {
            item { Text("En este teléfono. Añade un lugar diciendo: «Guarda Universidad X como universidad». No se captura tu ubicación.", color = TextSecondary) }
            if (data.places.isEmpty()) item { Text("No hay lugares guardados.", color = TextSecondary) }
            items(data.places, key = { it.id }) { place ->
                PersonalRow(place.alias, place.destination, { editing = PersonalEdit(2, place.id, place.alias, place.destination) }, { deleting = PersonalEdit(2, place.id, place.alias, place.destination) })
            }
        }
    }
    editing?.let { item ->
        var key by remember(item) { mutableStateOf(item.key) }
        var value by remember(item) { mutableStateOf(item.value) }
        AlertDialog(
            onDismissRequest = { if (!busy) editing = null }, title = { Text("Editar ${item.key}") },
            text = { Column {
                if (item.section != 0) OutlinedTextField(key, { key = it }, label = { Text("Alias") })
                if (item.section != 1) OutlinedTextField(value, { value = it }, label = { Text(if (item.section == 2) "Destino" else "Valor") })
                else Text("Contacto: ${item.value}. Para cambiar la persona, usa una nueva solicitud por voz o chat y confírmala.")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            } },
            confirmButton = { TextButton(enabled = !busy, onClick = { scope.launch {
                busy = true
                val result = runCatching {
                    when (item.section) {
                        0 -> BackendMemoryGateway.update(item.id.toInt(), value).getOrThrow()
                        1 -> store.renameAlias(item.id, key)
                        else -> store.savePlace(key, value, item.id)
                    }
                }
                if (result.isSuccess) { editing = null; error = null; if (item.section == 0) refresh() }
                else error = "No pude guardar el cambio. Revisa el dato; no se permiten secretos ni nombres duplicados."
                busy = false
            } }) { Text("Guardar") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { editing = null }) { Text("Cancelar") } },
        )
    }
    deleting?.let { item ->
        AlertDialog(onDismissRequest = { if (!busy) deleting = null }, title = { Text("¿Eliminar ${item.key}?") },
            text = { Text("Se eliminará únicamente este dato guardado, no el contacto del teléfono.") },
            confirmButton = { TextButton(enabled = !busy, onClick = { scope.launch {
                busy = true
                val result = runCatching { when (item.section) {
                    0 -> BackendMemoryGateway.delete(item.id.toInt()).getOrThrow()
                    1 -> store.deleteAlias(item.id)
                    else -> store.deletePlace(item.id)
                } }
                if (result.isSuccess) { deleting = null; error = null; if (item.section == 0) refresh() }
                else { deleting = null; error = "No pude eliminar ese dato. Inténtalo de nuevo." }
                busy = false
            } }) { Text("Eliminar") } },
            dismissButton = { TextButton(enabled = !busy, onClick = { deleting = null }) { Text("Cancelar") } })
    }
}

@Composable private fun PersonalRow(title: String, value: String, onEdit: () -> Unit, onDelete: () -> Unit) {
    GlassSurface(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text(title, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
            Text(value, color = TextSecondary)
            Row { TextButton(onClick = onEdit) { Text("Editar") }; TextButton(onClick = onDelete) { Text("Eliminar") } }
        }
    }
}
