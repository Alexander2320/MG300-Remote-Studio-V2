package com.mg300studio.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mg300studio.presets.PresetNumbers
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Perilla: arrastrar arriba/abajo. Los botones −/+ permiten ajuste fino. */
@Composable
fun Knob(
    label: String, value: Int, min: Int, max: Int, enabled: Boolean, onChange: (Int) -> Unit,
    modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary,
) {
    val current by rememberUpdatedState(value)
    val send by rememberUpdatedState(onChange)
    val accent = if (enabled) color else MaterialTheme.colorScheme.outline
    val track = MaterialTheme.colorScheme.surfaceVariant
    val range = (max - min).coerceAtLeast(1)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 2, textAlign = TextAlign.Center)
        Canvas(
            Modifier
                .size(84.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = value.toString()
                }
                .pointerInput(enabled, min, max) {
                    if (!enabled) return@pointerInput
                    var position = 0f
                    detectVerticalDragGestures(onDragStart = { position = current.toFloat() }) { change, dy ->
                        change.consume()
                        position = (position - dy * range / 220.dp.toPx()).coerceIn(min.toFloat(), max.toFloat())
                        val v = position.roundToInt()
                        if (v != current) send(v)
                    }
                },
        ) {
            val stroke = 8.dp.toPx()
            val arc = Size(size.width - stroke, size.height - stroke)
            val corner = Offset(stroke / 2, stroke / 2)
            val fraction = ((value - min).toFloat() / range).coerceIn(0f, 1f)
            drawArc(track, 135f, 270f, false, corner, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(accent, 135f, 270f * fraction, false, corner, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            drawArc(accent.copy(alpha = 0.18f), 135f, 270f * fraction, false, corner, arc, style = Stroke(stroke * 2f, cap = StrokeCap.Round))
            drawCircle(Brush.verticalGradient(listOf(Color(0xFF2B3350), Color(0xFF10131F))), radius = arc.width / 2 - stroke)
            val angle = Math.toRadians(135.0 + 270.0 * fraction)
            val r = arc.width / 2 - stroke
            drawLine(
                accent, center,
                Offset(center.x + r * cos(angle).toFloat(), center.y + r * sin(angle).toFloat()),
                strokeWidth = 4.dp.toPx(), cap = StrokeCap.Round,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { onChange((value - 1).coerceAtLeast(min)) }, enabled = enabled) { Text("−") }
            Text(value.toString(), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { onChange((value + 1).coerceAtMost(max)) }, enabled = enabled) { Text("+") }
        }
    }
}

@Composable
fun Confirm(title: String, text: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { onDismiss(); onConfirm() }) { Text("Confirmar") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } },
    )
}

/** Elige un preset de usuario escribiendo su posición (1A…9D). */
@Composable
fun SlotField(value: String, onChange: (String) -> Unit, names: Map<Int, String>) {
    val slot = parseSlot(value)
    OutlinedTextField(
        value = value,
        onValueChange = { onChange(it.uppercase().take(2)) },
        label = { Text("Preset de usuario (1A–9D)") },
        supportingText = { Text(if (slot == null) "No válido" else "Se sobrescribe: ${names[slot] ?: "(sin nombre)"}") },
        isError = slot == null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
    )
}

fun parseSlot(text: String): Int? =
    (0 until PresetNumbers.USER_COUNT).firstOrNull { PresetNumbers.slot(it) == text.trim().uppercase() }

/** Tarjeta translúcida con borde de color: la base visual de todas las pantallas. */
@Composable
fun Panel(modifier: Modifier = Modifier, accent: Color = MaterialTheme.colorScheme.primary, content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xCC151A2B)),
        border = BorderStroke(1.dp, Brush.verticalGradient(listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0.05f)))),
    ) {
        Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), content = content)
    }
}
