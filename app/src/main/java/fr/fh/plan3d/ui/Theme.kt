package fr.fh.plan3d.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val VertProfond = Color(0xFF0B3D3B)
val VertClair = Color(0xFF1F6F68)
val OrangePlan = Color(0xFFF0A03C)
val VertValide = Color(0xFF2E9E5B)
val OrangePartiel = Color(0xFFE8912A)
val GrisNonVu = Color(0xFF9AA3A0)
val RougeAlerte = Color(0xFFC0392B)
val FondClair = Color(0xFFF5F7F2)

private val clair = lightColorScheme(
    primary = VertProfond,
    onPrimary = Color.White,
    secondary = VertClair,
    onSecondary = Color.White,
    tertiary = OrangePlan,
    background = FondClair,
    surface = Color.White,
    surfaceVariant = Color(0xFFE4EBE6),
    error = RougeAlerte
)

private val sombre = darkColorScheme(
    primary = Color(0xFF7FD1C7),
    onPrimary = Color(0xFF06201F),
    secondary = Color(0xFF9FD8C1),
    tertiary = OrangePlan,
    background = Color(0xFF0E1514),
    surface = Color(0xFF16201F),
    surfaceVariant = Color(0xFF1F2B2A),
    error = Color(0xFFEF7A6B)
)

@Composable
fun Plan3DTheme(contenu: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) sombre else clair, content = contenu)
}
