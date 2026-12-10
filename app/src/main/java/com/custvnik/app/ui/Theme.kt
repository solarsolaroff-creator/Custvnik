package com.custvnik.app.ui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.unit.dp

private val FallbackLight = lightColorScheme()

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

fun paletteFromScheme(s: androidx.compose.material3.ColorScheme) = AppPalette(
    bg = s.background,
    surface = s.surface,
    text = s.onSurface,
    muted = s.onSurfaceVariant,
    line = s.outlineVariant,
    primary = s.primary,
    primary2 = s.secondary,
    primarySoft = s.primaryContainer,
    green = Color(0xFF386A20),
    greenSoft = s.tertiaryContainer,
    amber = Color(0xFF7A5900),
    amberSoft = s.secondaryContainer,
    rose = s.error,
    roseSoft = s.errorContainer,
    blue = s.tertiary,
    blueSoft = s.tertiaryContainer,
)

val LocalPalette = staticCompositionLocalOf { paletteFromScheme(FallbackLight) }

private val M3Shapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun CustvnikTheme(style: String = "m3", content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colors = when {
        dynamic -> if (dark) dynamicDarkColorScheme(LocalContext.current) else dynamicLightColorScheme(LocalContext.current)
        else -> FallbackLight
    }
    val palette = paletteFromScheme(colors)
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, shapes = M3Shapes, content = content)
    }
}
