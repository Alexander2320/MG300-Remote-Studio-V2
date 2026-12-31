@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mg300studio.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mg300studio.app.ui.blockColor
import com.mg300studio.app.ui.components.*
import com.mg300studio.app.viewmodel.*
import com.mg300studio.presets.PresetNumbers

@Composable
fun PedalScreen(state: UiState, vm: StudioViewModel) {
    var selected by rememberSaveable { mutableStateOf("AMP") }
    var saving by remember { mutableStateOf(false) }
    var pendingPreset by remember { mutableStateOf<Int?>(null) }
    var reverting by remember { mutableStateOf(false) }
    var copyTo by remember { mutableStateOf<Int?>(null) }
    val canNavigate = state.connected && !state.readOnly && !state.saving
    val canEdit = state.editBlocked == null

    fun go(delta: Int) {
        val current = state.preset ?: return
        val next = (current + delta + PresetNumbers.COUNT) % PresetNumbers.COUNT
        if (state.modified) pendingPreset = next else vm.selectPreset(next)
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), Arrangement.spacedBy(16.dp)) {
        // estado de conexión
        Row(verticalAlignment = Alignment.CenterVertically) {
            val dot = if (state.connected) Color(0xFF4ADE80) else Color(0xFFF87171)
            Box(Modifier.size(18.dp).clip(CircleShape).background(dot.copy(alpha = 0.25f)), Alignment.Center) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(dot))
            }
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text("MG300 STUDIO", fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text(
                    if (state.connected) "${state.model.ifEmpty { "Identificando…" }} · ${state.firmware}" else "Desconectada",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Text("Solo lectura", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.width(8.dp))
            Switch(checked = state.readOnly, onCheckedChange = vm::setReadOnly)
        }

        // preset
        Panel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalButton(onClick = { go(-1) }, enabled = canNavigate && state.preset != null) { Text("‹", fontSize = 24.sp) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        state.preset?.let { PresetNumbers.label(it) } ?: "--",
                        fontSize = 52.sp, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary,
                    )
                    Text(state.presetName + if (state.modified) " •" else "", style = MaterialTheme.typography.titleLarge)
                }
                FilledTonalButton(onClick = { go(1) }, enabled = canNavigate && state.preset != null) { Text("›", fontSize = 24.sp) }
            }
            // escenas: disponibles también en solo lectura
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                repeat(3) { i ->
                    SceneButton(i, state.scene == i, state.canPerform && state.preset != null, Modifier.weight(1f)) {
                        vm.selectScene(i)
                    }
                }
            }
        }
        Text(state.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        // cadena de efectos
        if (state.chain.isNotEmpty()) {
            Text("CADENA DE SEÑAL", style = MaterialTheme.typography.labelMedium, letterSpacing = 2.sp)
            Row(Modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically) {
                state.chain.forEachIndexed { i, b ->
                    if (i > 0) Box(Modifier.width(10.dp).height(3.dp).background(blockColor(b.id).copy(alpha = 0.6f)))
                    BlockTile(b, b.id == selected) { selected = b.id }
                }
            }
        }
        if (state.connected) state.editBlocked?.let {
            Text(it, color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.labelMedium)
        }
        state.chain.firstOrNull { it.id == selected }?.let { block ->
            BlockEditor(block, canEdit, vm)
        }

        if (state.chain.isNotEmpty()) {
            Panel {
                TempoRow(state.tempo, canEdit, vm)
                val scene = state.scene
                if (scene != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Copiar S${scene + 1} a:")
                        (0..2).filter { it != scene }.forEach { s ->
                            OutlinedButton(onClick = { copyTo = s }, enabled = state.saveBlocked == null) { Text("S${s + 1}") }
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { saving = true }, enabled = state.saveBlocked == null, modifier = Modifier.weight(1f)) { Text("Guardar") }
                    OutlinedButton(onClick = vm::sync, modifier = Modifier.weight(1f)) { Text("Sincronizar") }
                    OutlinedButton(onClick = { reverting = true }, enabled = canNavigate && state.modified) { Text("↺") }
                }
                if (!state.presetWritesEnabled) Text("Escritura de presets desactivada", style = MaterialTheme.typography.bodySmall)
                if (state.saveStatus.isNotEmpty()) Text(state.saveStatus)
            }
        } else {
            OutlinedButton(onClick = vm::sync, modifier = Modifier.fillMaxWidth()) { Text("Sincronizar") }
        }
        if (state.saving) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.progress?.let { (done, total) ->
            LinearProgressIndicator(progress = { done.toFloat() / total }, modifier = Modifier.fillMaxWidth())
            Text("Leyendo presets $done/$total", style = MaterialTheme.typography.bodySmall)
        }
    }

    if (saving) SaveDialog(state, vm) { saving = false }
    pendingPreset?.let { p ->
        Confirm("Hay cambios sin guardar", "Si cambias de preset se perderán.", { vm.selectPreset(p) }) { pendingPreset = null }
    }
    if (reverting) Confirm("Descartar cambios", "Se recargará el preset guardado.", vm::revert) { reverting = false }
    copyTo?.let { to ->
        val from = state.scene ?: 0
        Confirm(
            "Copiar escena",
            "Se copiará S${from + 1} sobre S${to + 1} y se GUARDARÁ el preset (incluye los demás cambios sin guardar). Antes se crea un respaldo.",
            { vm.copyScene(from, to) },
        ) { copyTo = null }
    }
}

@Composable
private fun SceneButton(index: Int, active: Boolean, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color by animateColorAsState(
        if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant, label = "escena",
    )
    val text = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    Column(
        modifier.height(64.dp).clip(RoundedCornerShape(18.dp)).background(color.copy(alpha = if (enabled) 1f else 0.4f))
            .clickable(enabled = enabled, onClick = onClick),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text("S${index + 1}", color = text, fontSize = 22.sp, fontWeight = FontWeight.Black)
        Text("ESCENA", color = text, fontSize = 9.sp, letterSpacing = 2.sp)
    }
}

@Composable
private fun BlockTile(block: BlockUi, selected: Boolean, onClick: () -> Unit) {
    val accent = blockColor(block.id)
    val led by animateColorAsState(if (block.bypassed) Color(0xFF3A4258) else accent, label = "led")
    val shape = RoundedCornerShape(20.dp)
    Column(
        Modifier.width(96.dp).height(128.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(accent.copy(alpha = if (block.bypassed) 0.08f else 0.38f), Color(0xFF121624))))
            .border(if (selected) 2.dp else 1.dp, if (selected) accent else accent.copy(alpha = 0.25f), shape)
            .clickable(onClick = onClick)
            .padding(10.dp),
        Arrangement.SpaceBetween, Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(led))
        Text(block.id, fontSize = 20.sp, fontWeight = FontWeight.Black)
        Text(block.modelName, maxLines = 2, textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall)
        Box(Modifier.size(26.dp).clip(CircleShape).background(Color(0xFF2B3350)).border(2.dp, led, CircleShape))
    }
}

@Composable
private fun BlockEditor(block: BlockUi, canEdit: Boolean, vm: StudioViewModel) {
    var menu by remember { mutableStateOf(false) }
    val accent = blockColor(block.id)
    Panel(accent = accent) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { menu = true }, enabled = canEdit && block.switchable) {
                    Text("${block.id}: ${block.modelName} ▾")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    block.models.forEach { (index, name) ->
                        DropdownMenuItem(text = { Text(name) }, onClick = { menu = false; vm.setModel(block.id, index) })
                    }
                }
            }
            Switch(
                checked = !block.bypassed,
                onCheckedChange = { vm.setBypass(block.id, !it) },
                enabled = canEdit && block.switchable,
            )
        }
        val knobs = block.params.filter { it.kind != "fader" && it.choices.isEmpty() && it.kind != "toggle01" }
        val others = block.params - knobs.toSet()
        knobs.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth()) {
                row.forEach { p ->
                    Knob(p.name, p.value, p.min, p.max, canEdit && p.editable,
                        { vm.setParam(block.id, p.name, it) }, Modifier.weight(1f), accent)
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        others.forEach { p -> OtherParam(p, canEdit && p.editable) { vm.setParam(block.id, p.name, it) } }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { vm.moveBlock(block.chainId, -1) }, enabled = canEdit) { Text("← Mover") }
            OutlinedButton(onClick = { vm.moveBlock(block.chainId, 1) }, enabled = canEdit) { Text("Mover →") }
        }
    }
}

@Composable
private fun OtherParam(p: ParamUi, enabled: Boolean, onChange: (Int) -> Unit) {
    Column {
        when {
            p.choices.isNotEmpty() -> {
                Text(p.name)
                Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                    p.choices.forEachIndexed { i, label ->
                        FilterChip(selected = p.value == p.min + i, onClick = { onChange(p.min + i) },
                            label = { Text(label) }, enabled = enabled)
                    }
                }
            }
            p.kind == "toggle01" -> Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.name, Modifier.weight(1f))
                Switch(checked = p.value != p.min, onCheckedChange = { onChange(if (it) p.max else p.min) }, enabled = enabled)
            }
            else -> {
                Text("${p.name}: ${p.value}")
                Slider(
                    value = p.value.toFloat().coerceIn(p.min.toFloat(), p.max.toFloat()),
                    onValueChange = { if (it.toInt() != p.value) onChange(it.toInt()) },
                    valueRange = p.min.toFloat()..p.max.toFloat(),
                    enabled = enabled,
                )
            }
        }
    }
}

@Composable
private fun TempoRow(tempo: Int?, enabled: Boolean, vm: StudioViewModel) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tempo", Modifier.weight(1f))
        listOf(-5, -1).forEach { d ->
            OutlinedButton(onClick = { tempo?.let { vm.setTempo(it + d) } }, enabled = enabled && tempo != null) { Text("$d") }
        }
        Text("${tempo ?: "--"}", style = MaterialTheme.typography.titleLarge)
        listOf(1, 5).forEach { d ->
            OutlinedButton(onClick = { tempo?.let { vm.setTempo(it + d) } }, enabled = enabled && tempo != null) { Text("+$d") }
        }
    }
}

@Composable
private fun SaveDialog(state: UiState, vm: StudioViewModel, onDismiss: () -> Unit) {
    val current = state.preset?.takeIf { PresetNumbers.isUser(it) }
    var slot by remember { mutableStateOf(current?.let { PresetNumbers.slot(it) } ?: "") }
    var name by remember { mutableStateOf(state.presetName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Guardar preset") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it.take(16) }, label = { Text("Nombre") }, singleLine = true)
                SlotField(slot, { slot = it }, state.names)
                Text("Se guardan las 3 escenas. El destino se respalda antes y se verifica después.")
            }
        },
        confirmButton = {
            TextButton(
                onClick = { parseSlot(slot)?.let { vm.save(it, name); onDismiss() } },
                enabled = parseSlot(slot) != null,
            ) { Text("Sobrescribir") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}
