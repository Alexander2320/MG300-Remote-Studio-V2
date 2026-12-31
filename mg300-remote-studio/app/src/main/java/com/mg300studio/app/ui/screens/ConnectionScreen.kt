package com.mg300studio.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mg300studio.app.viewmodel.*

@Composable
fun ConnectionScreen(state: UiState, vm: StudioViewModel) {
    LaunchedEffect(state.connected) { vm.refreshUsb() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp), Arrangement.spacedBy(12.dp)) {
        Text("Diagnóstico de conexión", style = MaterialTheme.typography.titleLarge)
        Text(
            "Estado: ${if (state.connected) "conectada" else "desconectada"}\n" +
                "Dispositivo: ${state.device.ifEmpty { "—" }}\n" +
                "Modelo: ${state.model.ifEmpty { "—" }}\n" +
                "Firmware: ${state.firmware.ifEmpty { "—" }}" +
                if (state.model.isNotEmpty() && !state.verifiedFirmware) "\n⚠ Firmware no verificado: guardar está bloqueado" else "",
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = vm::reconnect) { Text("Reconectar") }
            OutlinedButton(onClick = vm::refreshUsb) { Text("Revisar USB") }
        }
        SelectionContainer { Text(state.usbReport, style = MaterialTheme.typography.bodySmall) }
        Text(
            "Xiaomi: activa Ajustes → Ajustes adicionales → OTG. Se apaga solo tras 10 minutos sin uso.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("Registro de operaciones", style = MaterialTheme.typography.titleMedium)
        state.operations.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
}
