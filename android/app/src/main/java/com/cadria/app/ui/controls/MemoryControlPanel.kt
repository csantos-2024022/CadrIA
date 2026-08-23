package com.cadria.app.ui.controls

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cadria.app.memory.MemoryItem
import com.cadria.app.memory.MemoryManagementController
import com.cadria.app.memory.MemoryManagementState
import com.cadria.app.ui.theme.StatusError
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import kotlinx.coroutines.launch

@Composable
fun MemoryControlPanel(controller: MemoryManagementController, onBack: (() -> Unit)? = null, showHeader: Boolean = true) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(MemoryManagementState(loading = true)) }
    var editing by remember { mutableStateOf<MemoryItem?>(null) }
    var editValue by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<MemoryItem?>(null) }
    var confirmDeleteAll by remember { mutableStateOf(false) }

    LaunchedEffect(controller) { state = controller.load() }

    if (showHeader) {
        ActionRow("‹", "Memoria", "Recuerdos guardados por CadrIA", "") { onBack?.invoke() }
        Spacer(Modifier.height(14.dp))
    }
    ControlGroup("CONFIGURACIÓN") {
        ToggleRow(
            "✦", "Sugerencias de memoria",
            if (state.suggestionsEnabled) "CadrIA puede proponer recuerdos" else "Desactivadas por privacidad",
            state.suggestionsEnabled,
        ) {
            scope.launch { state = controller.setSuggestions(state, !state.suggestionsEnabled) }
        }
    }
    Spacer(Modifier.height(14.dp))
    ControlGroup("RECUERDOS") {
        when {
            state.loading -> Text("Cargando…", color = TextSecondary, modifier = Modifier.padding(16.dp))
            state.memories.isEmpty() -> Text("Aún no hay recuerdos guardados.", color = TextSecondary, modifier = Modifier.padding(16.dp))
            else -> state.memories.forEach { memory ->
                ActionRow("◇", memory.key, memory.value, "›") {
                    editing = memory
                    editValue = memory.value
                }
            }
        }
        state.error?.let { Text(it, color = StatusError, modifier = Modifier.padding(16.dp)) }
    }
    Spacer(Modifier.height(14.dp))
    ControlGroup("PRIVACIDAD") {
        ActionRow("×", "Borrar toda la memoria", "Requiere confirmación", "›") { confirmDeleteAll = true }
    }

    editing?.let { memory ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(memory.key, color = TextPrimary) },
            text = {
                OutlinedTextField(
                    value = editValue,
                    onValueChange = { if (it.length <= 1_000) editValue = it },
                    label = { Text("Valor") },
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(enabled = editValue.isNotBlank(), onClick = {
                    scope.launch {
                        state = controller.update(state, memory.id, editValue)
                        editing = null
                    }
                }) { Text("Guardar") }
            },
            dismissButton = {
                TextButton(onClick = { editing = null; deleting = memory }) { Text("Eliminar") }
            },
        )
    }

    deleting?.let { memory ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Eliminar recuerdo") },
            text = { Text("¿Quieres eliminar ${memory.key}?") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { state = controller.delete(state, memory.id); deleting = null }
                }) { Text("Eliminar") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancelar") } },
        )
    }

    if (confirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAll = false },
            title = { Text("Borrar toda la memoria") },
            text = { Text("Esto eliminará todos los recuerdos guardados sobre ti. Esta acción no se puede deshacer.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { state = controller.deleteAll(state); confirmDeleteAll = false }
                }) { Text("Borrar todo") }
            },
            dismissButton = { TextButton(onClick = { confirmDeleteAll = false }) { Text("Cancelar") } },
        )
    }
}
