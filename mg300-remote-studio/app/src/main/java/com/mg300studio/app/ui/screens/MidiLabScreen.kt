@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mg300studio.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.mg300studio.app.ui.components.Confirm
import com.mg300studio.app.viewmodel.*
import com.mg300studio.diagnostics.Direction
import com.mg300studio.diagnostics.Kind

@Composable
fun MidiLabScreen(state: UiState, vm: StudioViewModel) {
    var hiddenKinds by rememberSaveable { mutableStateOf("") }
    var showIn by rememberSaveable { mutableStateOf(true) }
    var showOut by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var note by rememberSaveable { mutableStateOf("") }
    var raw by rememberSaveable { mutableStateOf("") }
    var confirmRaw by remember { mutableStateOf<String?>(null) }
    val comparer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { vm.compareWith(it) }

    fun applyFilter() {
        val kinds = Kind.entries.filter { it.name !in hiddenKinds.split(',') }.toSet()
        val dirs = buildSet {
            if (showIn) add(Direction.IN)
            if (showOut) add(Direction.OUT)
        }
        vm.filter(kinds, dirs, query)
    }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                FilterChip(showIn, { showIn = !showIn; applyFilter() }, { Text("Entrantes") })
                FilterChip(showOut, { showOut = !showOut; applyFilter() }, { Text("Salientes") })
                Kind.entries.forEach { k ->
                    val hidden = hiddenKinds.split(',')
                    FilterChip(
                        k.name !in hidden,
                        {
                            hiddenKinds = if (k.name in hidden) (hidden - k.name).joinToString(",")
                            else (hidden + k.name).joinToString(",")
                            applyFilter()
                        },
                        { Text(k.label) },
                    )
                }
            }
        }
        item {
            OutlinedTextField(query, { query = it; applyFilter() }, Modifier.fillMaxWidth(),
                label = { Text("Buscar (hex o texto)") }, singleLine = true)
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { vm.pause(!state.logPaused) }) { Text(if (state.logPaused) "Reanudar" else "Pausar") }
                OutlinedButton(onClick = vm::clearLog) { Text("Limpiar") }
                OutlinedButton(onClick = vm::exportCapture) { Text("Exportar") }
                OutlinedButton(onClick = { comparer.launch(arrayOf("text/*", "*/*")) }) { Text("Comparar con…") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(note, { note = it }, Modifier.weight(1f), label = { Text("Marca: qué vas a tocar") }, singleLine = true)
                Button(onClick = { if (note.isNotBlank()) { vm.mark(note); note = "" } }) { Text("Marcar") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::takeSnapshot) { Text("Foto A") }
                Button(onClick = { vm.sync() }) { Text("Sincronizar") }
                Button(onClick = vm::compareSnapshot, enabled = state.snapshotA) { Text("Comparar") }
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(raw, { raw = it }, Modifier.weight(1f), label = { Text("Enviar hex") },
                    placeholder = { Text("F0 43 58 00 F7") })
                Button(onClick = { if (vm.sendRaw(raw) != null) confirmRaw = raw }) { Text("Enviar") }
            }
        }
        if (state.analysis.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    SelectionContainer { Text(state.analysis, Modifier.padding(12.dp), fontFamily = FontFamily.Monospace) }
                }
            }
        }
        item { Text("${state.logTotal} mensajes (se muestran los 200 más recientes)", style = MaterialTheme.typography.labelMedium) }
        items(state.log) { line ->
            SelectionContainer { Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall) }
            HorizontalDivider()
        }
    }
    confirmRaw?.let { text ->
        Confirm("Enviar escritura", "Este mensaje cambia el estado de la pedalera:\n$text", { vm.sendRaw(text, true) }) { confirmRaw = null }
    }
}
