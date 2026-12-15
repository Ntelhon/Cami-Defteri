package com.camidefteri.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF0F5C55)
val TealLight = Color(0xFF7FC8BE)
val Gold = Color(0xFFC9A227)
val Cream = Color(0xFFFBF8F1)
val VisitedGreen = Color(0xFF2E9E5B)
val NotVisitedGrey = Color(0xFF9AA1A6)

private val Light = lightColorScheme(
    primary = Teal,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBE6),
    onPrimaryContainer = Color(0xFF00201C),
    secondary = Gold,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFFF6E7B4),
    onSecondaryContainer = Color(0xFF261A00),
    background = Cream,
    surface = Cream,
    surfaceContainer = Color(0xFFF1EDE3),
)

private val Dark = darkColorScheme(
    primary = TealLight,
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF0F4F49),
    onPrimaryContainer = Color(0xFFCDEBE6),
    secondary = Color(0xFFE4C65C),
    onSecondary = Color(0xFF3D2E00),
    secondaryContainer = Color(0xFF574400),
    onSecondaryContainer = Color(0xFFF6E7B4),
)

@Composable
fun CamiDefteriTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
