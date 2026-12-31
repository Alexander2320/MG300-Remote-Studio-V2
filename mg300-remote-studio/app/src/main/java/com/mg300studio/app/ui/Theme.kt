package com.mg300studio.app.ui

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val StudioColors = darkColorScheme(
    primary = Color(0xFF7CF5D4),
    onPrimary = Color(0xFF00231B),
    secondary = Color(0xFFA78BFA),
    secondaryContainer = Color(0xFF233247),
    onSecondaryContainer = Color(0xFFE5F0FF),
    background = Color(0xFF080A12),
    onBackground = Color(0xFFEDF1FA),
    surface = Color(0xFF111522),
    onSurface = Color(0xFFEDF1FA),
    surfaceVariant = Color(0xFF232A3D),
    onSurfaceVariant = Color(0xFFA9B3CA),
    surfaceContainerLow = Color(0xFF111522),
    surfaceContainer = Color(0xFF141928),
    surfaceContainerHigh = Color(0xFF181E2F),
    surfaceContainerHighest = Color(0xFF181E2F),
    outline = Color(0xFF4A546E),
    outlineVariant = Color(0xFF283048),
)

val StudioBackground = Brush.verticalGradient(listOf(Color(0xFF171B33), Color(0xFF0A0C16), Color(0xFF07080D)))

/** Un color por tipo de bloque, para reconocer la cadena de un vistazo. */
fun blockColor(id: String): Color = when (id) {
    "CMP" -> Color(0xFF2DD4BF)
    "EFX" -> Color(0xFFFF9F43)
    "AMP" -> Color(0xFFFF5D73)
    "EQ" -> Color(0xFF8BE04E)
    "NR" -> Color(0xFF94A3B8)
    "MOD" -> Color(0xFFB07CFF)
    "DLY" -> Color(0xFF4CA8FF)
    "RVB" -> Color(0xFF38E1FF)
    "CAB" -> Color(0xFFFFCF4A)
    else -> Color(0xFFE2E8F0)
}
