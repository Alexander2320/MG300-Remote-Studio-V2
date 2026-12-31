package com.mg300studio.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mg300studio.app.ui.components.*
import com.mg300studio.app.viewmodel.*
import com.mg300studio.presets.PresetNumbers

@Composable
fun PresetsScreen(state: UiState, vm: StudioViewModel) {
    var pending by remember { mutableStateOf<Int?>(null) }
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.importFile(it) }
    val idle = state.connected && state.progress == null && !state.saving

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        item {
            Column(Modifier.padding(vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::backupAll, enabled = idle, modifier = Modifier.fillMaxWidth()) {
                    Text("Respaldar los 72 presets (solo lectura)")
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { importer.launch(arrayOf("*/*")) }) { Text("Importar archivo") }
                    OutlinedButton(onClick = vm::loadNames, enabled = idle) { Text("Releer nombres") }
                }
                state.progress?.let { (done, total) -> Text("Leyendo $done/$total…") }
                Text(state.message, style = MaterialTheme.typography.bodySmall)
            }
        }
        items((0 until PresetNumbers.COUNT).toList()) { p ->
            Row(
                Modifier.fillMaxWidth()
                    .clickable(enabled = state.connected && !state.readOnly && !state.saving) {
                        if (state.modified) pending = p else vm.selectPreset(p)
                    }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(PresetNumbers.label(p), Modifier.width(56.dp), color = MaterialTheme.colorScheme.primary)
                Text((if (state.preset == p) "▶ " else "") + (state.names[p] ?: "—"), Modifier.weight(1f))
                TextButton(onClick = { vm.exportPreset(p) }, enabled = idle) { Text("Exportar") }
            }
        }
        item { Text("Respaldos en el teléfono", Modifier.padding(top = 20.dp), style = MaterialTheme.typography.titleMedium) }
        items(state.backups) { name ->
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(name, style = MaterialTheme.typography.bodySmall)
                Row {
                    TextButton(onClick = { vm.restoreBackup(name) }) { Text("Restaurar…") }
                    TextButton(onClick = { vm.exportBackup(name) }) { Text("Exportar") }
                }
            }
        }
    }
    pending?.let { p ->
        Confirm("Hay cambios sin guardar", "Si cambias de preset se perderán.", { vm.selectPreset(p) }) { pending = null }
    }
}

/** Importar / copiar / restaurar: elegir qué preset del archivo y a qué posición de usuario. */
@Composable
fun ImportDialog(choice: ImportChoice, vm: StudioViewModel) {
    var item by remember { mutableStateOf(0) }
    var slot by remember { mutableStateOf("") }
    val state by vm.state.collectAsState()
    AlertDialog(
        onDismissRequest = vm::cancelImport,
        title = { Text("Escribir en la pedalera") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (choice.names.size > 1) {
                    LazyColumn(Modifier.height(200.dp)) {
                        items(choice.names.indices.toList()) { i ->
                            Row(Modifier.fillMaxWidth().clickable { item = i }, verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = item == i, onClick = { item = i })
                                Text(choice.names[i])
                            }
                        }
                    }
                } else {
                    Text(choice.names.firstOrNull() ?: "")
                }
                SlotField(slot, { slot = it }, state.names)
                if (!state.presetWritesEnabled) Text("La escritura de presets está desactivada en esta versión.", color = MaterialTheme.colorScheme.error)
                if (state.readOnly) Text("Desactiva Solo lectura para escribir.", color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                onClick = { parseSlot(slot)?.let { vm.confirmImport(item, it) } },
                enabled = state.presetWritesEnabled && parseSlot(slot) != null && state.connected && !state.readOnly &&
                    state.verifiedFirmware && !state.saving && state.progress == null,
            ) { Text("Sobrescribir") }
        },
        dismissButton = { TextButton(onClick = vm::cancelImport) { Text("Cancelar") } },
    )
}
