package com.mg300studio.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import com.mg300studio.app.ui.screens.*
import com.mg300studio.app.viewmodel.StudioViewModel

private val tabs = listOf("Pedal", "JAM", "Presets", "Lab", "Conexión")

@Composable
fun StudioApp(vm: StudioViewModel) {
    val state by vm.state.collectAsState()
    var tab by rememberSaveable { mutableStateOf(0) }

    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream"),
    ) { vm.writeExport(it) }
    LaunchedEffect(state.export) { state.export?.let { exporter.launch(it.fileName) } }

    val view = LocalView.current
    LaunchedEffect(state.connected) { view.keepScreenOn = state.connected }

    MaterialTheme(colorScheme = StudioColors) {
        Box(Modifier.fillMaxSize().background(StudioBackground)) {
            Scaffold(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onBackground,
                bottomBar = { BottomBar(tab) { tab = it } },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when (tab) {
                        0 -> PedalScreen(state, vm)
                        1 -> JamScreen(state, vm)
                        2 -> PresetsScreen(state, vm)
                        3 -> MidiLabScreen(state, vm)
                        else -> ConnectionScreen(state, vm)
                    }
                }
            }
        }
        state.import?.let { ImportDialog(it, vm) }
    }
}

@Composable
private fun BottomBar(selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)
            .clip(RoundedCornerShape(28.dp)).background(Color(0xF0181E30)).padding(6.dp),
    ) {
        tabs.forEachIndexed { i, label ->
            val active = i == selected
            val color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(22.dp))
                    .background(if (active) color.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable { onSelect(i) }
                    .padding(vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                NavIcon(i, color)
                Text(label, color = color, style = MaterialTheme.typography.labelSmall, maxLines = 1)
            }
        }
    }
}

/** Iconos dibujados: perilla, loop, lista, onda y enchufe. */
@Composable
private fun NavIcon(index: Int, color: Color) {
    Canvas(Modifier.size(24.dp)) {
        val w = size.width
        val line = 2.dp.toPx()
        fun segment(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(w * x1, w * y1), Offset(w * x2, w * y2), line, StrokeCap.Round)
        when (index) {
            0 -> {
                drawCircle(color, radius = w * 0.38f, style = Stroke(line))
                segment(0.5f, 0.5f, 0.68f, 0.3f)
            }
            1 -> {
                drawArc(color, 30f, 300f, false, style = Stroke(line, cap = StrokeCap.Round))
                drawCircle(color, radius = w * 0.16f)
            }
            2 -> listOf(0.25f, 0.5f, 0.75f).forEach { segment(0.15f, it, 0.85f, it) }
            3 -> {
                segment(0.05f, 0.5f, 0.25f, 0.5f)
                segment(0.25f, 0.5f, 0.4f, 0.15f)
                segment(0.4f, 0.15f, 0.6f, 0.85f)
                segment(0.6f, 0.85f, 0.75f, 0.5f)
                segment(0.75f, 0.5f, 0.95f, 0.5f)
            }
            else -> {
                segment(0.35f, 0.1f, 0.35f, 0.35f)
                segment(0.65f, 0.1f, 0.65f, 0.35f)
                drawArc(color, 0f, 180f, false, Offset(w * 0.2f, w * 0.1f), size * 0.6f, style = Stroke(line))
                segment(0.5f, 0.7f, 0.5f, 0.92f)
            }
        }
    }
}
