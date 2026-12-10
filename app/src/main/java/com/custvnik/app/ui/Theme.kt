package com.custvnik.app.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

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
    onSecondaryContainer = Color(0xFF1D192B),
    tertiary = Color(0xFF7D5260),
    tertiaryContainer = Color(0xFFFFD8E4),
    background = Color(0xFFFFFBFE),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFBFE),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFF3EDF7),
    onSurfaceVariant = Color(0xFF49454F),
    outline = Color(0xFFCAC4D0),
    outlineVariant = Color(0xFFE7E0EC),
    error = Color(0xFFB3261E),
    errorContainer = Color(0xFFF9DEDC)
)

private val WinterColors = darkColorScheme(
    primary = Color(0xFF9CC9FF),
    onPrimary = Color(0xFF001B33),
    primaryContainer = Color(0xFF163A5F),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFFB7C7DA),
    onSecondary = Color(0xFF1A2633),
    secondaryContainer = Color(0xFF2A3644),
    onSecondaryContainer = Color(0xFFD6E4F7),
    tertiary = Color(0xFFD2C2F2),
    tertiaryContainer = Color(0xFF3F3458),
    background = Color(0xFF05080D),
    onBackground = Color(0xFFE6EDF5),
    surface = Color(0xFF0C121A),
    onSurface = Color(0xFFE6EDF5),
    surfaceVariant = Color(0xFF141C26),
    onSurfaceVariant = Color(0xFFB7C7D8),
    outline = Color(0xFF2A3644),
    outlineVariant = Color(0xFF1C2733),
    error = Color(0xFFFFB4AB),
    errorContainer = Color(0xFF93000A)
)

data class AppPalette(
    val bg: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val line: Color,
    val primary: Color,
    val primary2: Color,
    val primarySoft: Color,
    val green: Color,
    val greenSoft: Color,
    val amber: Color,
    val amberSoft: Color,
    val rose: Color,
    val roseSoft: Color,
    val blue: Color,
    val blueSoft: Color,
)

fun paletteFromScheme(s: ColorScheme, style: String) = AppPalette(
    bg = s.background,
    surface = s.surface,
    text = s.onSurface,
    muted = s.onSurfaceVariant,
    line = s.outlineVariant,
    primary = s.primary,
    primary2 = s.secondary,
    primarySoft = s.primaryContainer,
    green = if (style == "winter") Color(0xFF8FD19A) else Color(0xFF4CAF7A),
    greenSoft = if (style == "winter") Color(0xFF1E3A2A) else Color(0xFFEAF7F1),
    amber = if (style == "winter") Color(0xFFF2C97D) else Color(0xFFE6A85C),
    amberSoft = if (style == "winter") Color(0xFF3A2F1A) else Color(0xFFFFF5E6),
    rose = s.error,
    roseSoft = s.errorContainer,
    blue = if (style == "winter") Color(0xFF9CC9FF) else Color(0xFF5B9BFF),
    blueSoft = if (style == "winter") Color(0xFF1A334D) else Color(0xFFEDF4FF),
)

val LocalPalette = staticCompositionLocalOf { paletteFromScheme(M3Colors, "m3") }

private val M3Shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun CustvnikTheme(style: String = "m3", content: @Composable () -> Unit) {
    val colors = when (style) {
        "standard" -> StandardColors
        "winter" -> WinterColors
        else -> M3Colors
    }
    val palette = paletteFromScheme(colors, style)
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, shapes = M3Shapes, content = content)
    }
}

object C {
    val bg: Color @Composable get() = LocalPalette.current.bg
    val surface: Color @Composable get() = LocalPalette.current.surface
    val text: Color @Composable get() = LocalPalette.current.text
    val muted: Color @Composable get() = LocalPalette.current.muted
    val line: Color @Composable get() = LocalPalette.current.line
    val primary: Color @Composable get() = LocalPalette.current.primary
    val primary2: Color @Composable get() = LocalPalette.current.primary2
    val primarySoft: Color @Composable get() = LocalPalette.current.primarySoft
    val green: Color @Composable get() = LocalPalette.current.green
    val greenSoft: Color @Composable get() = LocalPalette.current.greenSoft
    val amber: Color @Composable get() = LocalPalette.current.amber
    val amberSoft: Color @Composable get() = LocalPalette.current.amberSoft
    val rose: Color @Composable get() = LocalPalette.current.rose
    val roseSoft: Color @Composable get() = LocalPalette.current.roseSoft
    val blue: Color @Composable get() = LocalPalette.current.blue
    val blueSoft: Color @Composable get() = LocalPalette.current.blueSoft
}
