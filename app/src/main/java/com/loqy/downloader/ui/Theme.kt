package com.loqy.downloader.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Paleta LOQY tomada del logo: negro, blanco y teal #019CAF. */
object Loqy {
    // Paleta tomada del logo: negro, blanco y el degradado teal del centro.
    val Bg = Color(0xFF000000)
    val Panel = Color(0xFF0B1619)
    val Elevated = Color(0xFF13262B)
    val Outline = Color(0xFF1F3C42)
    val NavBar = Color(0xFF050B0D)
    val Teal = Color(0xFF019CAF)      // pico del degradado del logo
    val TealMid = Color(0xFF016471)
    val TealDark = Color(0xFF013037)
    val Soft = Color(0xFF6FD3E0)      // tono claro del teal para iconos secundarios
    val Muted = Color(0xFF8FA9AE)
    val White = Color(0xFFFFFFFF)
    val Danger = Color(0xFFFFBA98)

    val Accent = Brush.horizontalGradient(listOf(Color(0xFF14B8CC), Teal))
    val AccentDiagonal = Brush.linearGradient(listOf(Color(0xFF14B8CC), Teal))
}

private val LoqyColors = darkColorScheme(
    primary = Loqy.Teal,
    onPrimary = Loqy.Bg,
    secondary = Loqy.Soft,
    onSecondary = Loqy.Bg,
    background = Loqy.Bg,
    onBackground = Loqy.White,
    surface = Loqy.Panel,
    onSurface = Loqy.White,
    surfaceVariant = Loqy.Elevated,
    onSurfaceVariant = Loqy.Muted,
    outline = Loqy.Outline,
    error = Loqy.Danger
)

@Composable
fun LoqyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LoqyColors, content = content)
}
