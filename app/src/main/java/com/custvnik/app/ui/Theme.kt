package com.custvnik.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val StandardColors = lightColorScheme(
    primary = Color(0xFF5B6CFF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE8EBFF),
    onPrimaryContainer = Color(0xFF1A2370),
    secondary = Color(0xFF7C5CFF),
    onSecondary = Color.White,
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF1A1D2B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1A1D2B),
    surfaceVariant = Color(0xFFF0F2F8),
    onSurfaceVariant = Color(0xFF5F657D),
    outline = Color(0xFFE3E6F0),
    error = Color(0xFFD95366)
)

private val M3Colors = lightColorScheme(
    primary = Color(0xFF6750A4),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEADDFF),
    onPrimaryContainer = Color(0xFF21005D),
    secondary = Color(0xFF625B71),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8DEF8),
    background = Color(0xFFFFFBFE),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFBFE),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    outline = Color(0xFFCAC4D0),
    error = Color(0xFFB3261E)
)

@Composable
fun CustvnikTheme(style: String = "standard", content: @Composable () -> Unit) {
    val colors = if (style == "m3") M3Colors else StandardColors
    MaterialTheme(colorScheme = colors, content = content)
}

object C {
    val bg = Color(0xFFF6F7FB)
    val surface = Color(0xFFFFFFFF)
    val text = Color(0xFF1A1D2B)
    val muted = Color(0xFF6F7690)
    val line = Color(0xFFE7E9F2)
    val primary = Color(0xFF5B6CFF)
    val primary2 = Color(0xFF8A6BFF)
    val primarySoft = Color(0xFFEEF0FF)
    val green = Color(0xFF2EAA6A)
    val greenSoft = Color(0xFFEAF8F1)
    val amber = Color(0xFFF0A23A)
    val amberSoft = Color(0xFFFFF6E6)
    val rose = Color(0xFFE85D75)
    val roseSoft = Color(0xFFFDEEF1)
    val blue = Color(0xFF3D8BFF)
    val blueSoft = Color(0xFFEBF3FF)
}
