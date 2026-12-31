package com.mg300studio.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mg300studio.app.ui.components.Knob
import com.mg300studio.app.ui.components.Panel
import com.mg300studio.app.viewmodel.*
import com.mg300studio.repository.LoopAction

private val loopColor = Color(0xFFFF5D73)
private val drumColor = Color(0xFFFFCF4A)

private fun colorOf(action: LoopAction) = when (action) {
    LoopAction.REC -> Color(0xFFFF5D73)
    LoopAction.PLAY -> Color(0xFF4ADE80)
    LoopAction.DUB -> Color(0xFFFF9F43)
    LoopAction.STOP -> Color(0xFFE2E8F0)
    LoopAction.CLEAR -> Color(0xFF94A3B8)
}

@Composable
fun JamScreen(state: UiState, vm: StudioViewModel) {
    val on = state.canPerform
    var testValue by remember { mutableStateOf(0) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
        Text("JAM", fontSize = 34.sp, fontWeight = FontWeight.Black, letterSpacing = 6.sp)
        Text(
            "Experimental: estos controles salen de la tabla MIDI de QuickTone y aún no se han probado en una pedalera. " +
                "No guardan presets; el tempo sí cambia el de la escena activa hasta que cambies de preset.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (!on) Text("Conecta la pedalera para activar los controles.", color = MaterialTheme.colorScheme.secondary)

        Panel(accent = loopColor) {
            Text("LOOPER", fontWeight = FontWeight.Black, letterSpacing = 3.sp)
            val learning = state.loops.firstOrNull { it.learning }
            listOf(
                listOf(LoopAction.REC, LoopAction.PLAY, LoopAction.STOP),
                listOf(LoopAction.DUB, LoopAction.CLEAR),
            ).forEach { row ->
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceEvenly) {
                    row.forEach { action ->
                        val loop = state.loops.firstOrNull { it.action == action }
                        LoopButton(action, loop, on) {
                            if (loop?.value != null) vm.loop(action) else vm.learnLoop(action)
                        }
                    }
                }
            }
            if (learning != null) {
                Text("Ahora pulsa ${learning.action.label.uppercase()} en el pedal…", color = colorOf(learning.action))
                TextButton(onClick = { vm.learnLoop(null) }) { Text("Cancelar") }
            } else {
                Text(
                    "Un botón con “?” aún no sabe su código: tócalo y luego haz esa acción en el pedal. " +
                        "Último código recibido o enviado: ${state.jam.loopState ?: "—"}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Knob("Volumen loop", state.jam.loopLevel ?: 50, 0, 100, on, vm::setLoopLevel, color = loopColor)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), Arrangement.spacedBy(6.dp)) {
                    Text("Si el pedal no envía códigos, pruébalos:", style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = { testValue = (testValue - 1).coerceAtLeast(0) }) { Text("−") }
                        Text("$testValue", style = MaterialTheme.typography.titleLarge)
                        TextButton(onClick = { testValue = (testValue + 1).coerceAtMost(15) }) { Text("+") }
                        OutlinedButton(onClick = { vm.testLoopValue(testValue) }, enabled = on) { Text("Probar") }
                    }
                    AssignMenu(testValue, vm)
                }
            }
            TextButton(onClick = vm::forgetLoops) { Text("Olvidar códigos aprendidos") }
        }

        Panel(accent = drumColor) {
            Text("BATERÍA", fontWeight = FontWeight.Black, letterSpacing = 3.sp)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.setDrum(true) }, enabled = on, modifier = Modifier.weight(1f).height(56.dp)) { Text("▶  Iniciar") }
                FilledTonalButton(onClick = { vm.setDrum(false) }, enabled = on, modifier = Modifier.weight(1f).height(56.dp)) { Text("■  Parar") }
            }
            val type = state.jam.drumType
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { vm.setDrumType((type ?: 1) - 1) }, enabled = on) { Text("‹") }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("RITMO", style = MaterialTheme.typography.labelSmall)
                    Text(type?.toString() ?: "—", fontSize = 40.sp, fontWeight = FontWeight.Black, color = drumColor)
                }
                FilledTonalButton(onClick = { vm.setDrumType((type ?: -1) + 1) }, enabled = on) { Text("›") }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Knob("Volumen", state.jam.drumLevel ?: 50, 0, 100, on, vm::setDrumLevel, color = drumColor)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${state.tempo ?: "--"} BPM", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { state.tempo?.let { vm.setJamTempo(it - 1) } }, enabled = on && state.tempo != null) { Text("−") }
                        OutlinedButton(onClick = { state.tempo?.let { vm.setJamTempo(it + 1) } }, enabled = on && state.tempo != null) { Text("+") }
                    }
                    Button(onClick = vm::tapTempo, enabled = on) { Text("TAP") }
                }
            }
        }
    }
}

@Composable
private fun LoopButton(action: LoopAction, loop: LoopUi?, enabled: Boolean, onClick: () -> Unit) {
    val color = colorOf(action)
    val learning = loop?.learning == true
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(84.dp).clip(CircleShape)
                .background(color.copy(alpha = if (learning) 0.55f else 0.16f))
                .border(3.dp, color.copy(alpha = if (enabled) 1f else 0.3f), CircleShape)
                .clickable(enabled = enabled, onClick = onClick),
            Alignment.Center,
        ) {
            Text(
                when (action) {
                    LoopAction.REC -> "●"
                    LoopAction.PLAY -> "▶"
                    LoopAction.DUB -> "⊕"
                    LoopAction.STOP -> "■"
                    LoopAction.CLEAR -> "✕"
                },
                fontSize = 30.sp, color = color,
            )
        }
        Text(action.label + if (loop?.value == null) " ?" else "", textAlign = TextAlign.Center, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun AssignMenu(value: Int, vm: StudioViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) { Text("Asignar $value a… ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            LoopAction.entries.forEach { a ->
                DropdownMenuItem(text = { Text(a.label) }, onClick = { open = false; vm.assignLoopValue(a, value) })
            }
        }
    }
}
