package com.custvnik.app.ui

import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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
    background = Color(0xFFFFFBFE),
    onBackground = Color(0xFF1C1B1F),
    surface = Color(0xFFFFFBFE),
    onSurface = Color(0xFF1C1B1F),
    surfaceVariant = Color(0xFFE7E0EC),
    onSurfaceVariant = Color(0xFF49454F),
    outline = Color(0xFFCAC4D0),
    error = Color(0xFFB3261E)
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

private val StandardPalette = AppPalette(
    bg = Color(0xFFF6F7FB), surface = Color(0xFFFFFFFF), text = Color(0xFF1A1D2B), muted = Color(0xFF6F7690),
    line = Color(0xFFE7E9F2), primary = Color(0xFF5B6CFF), primary2 = Color(0xFF8A6BFF), primarySoft = Color(0xFFEEF0FF),
    green = Color(0xFF2EAA6A), greenSoft = Color(0xFFEAF8F1), amber = Color(0xFFF0A23A), amberSoft = Color(0xFFFFF6E6),
    rose = Color(0xFFE85D75), roseSoft = Color(0xFFFDEEF1), blue = Color(0xFF3D8BFF), blueSoft = Color(0xFFEBF3FF)
)

private val M3Palette = AppPalette(
    bg = Color(0xFFFFFBFE), surface = Color(0xFFF7F2FA), text = Color(0xFF1C1B1F), muted = Color(0xFF49454F),
    line = Color(0xFFCAC4D0), primary = Color(0xFF6750A4), primary2 = Color(0xFF7D5260), primarySoft = Color(0xFFEADDFF),
    green = Color(0xFF386A20), greenSoft = Color(0xFFDDF6C8), amber = Color(0xFF7A5900), amberSoft = Color(0xFFFFDEA6),
    rose = Color(0xFFB3261E), roseSoft = Color(0xFFF9DEDC), blue = Color(0xFF0061A4), blueSoft = Color(0xFFD1E4FF)
)

val LocalPalette = staticCompositionLocalOf { M3Palette }

private val StandardShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

private val M3ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp),
    extraLarge = RoundedCornerShape(36.dp)
)

@Composable
fun CustvnikTheme(style: String = "m3", content: @Composable () -> Unit) {
    val useM3 = style != "standard"
    val dynamic = useM3 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colors = when {
        dynamic -> dynamicLightColorScheme(LocalContext.current)
        useM3 -> M3Colors
        else -> StandardColors
    }
    val palette = when {
        dynamic -> AppPalette(
            bg = colors.background,
            surface = colors.surface,
            text = colors.onSurface,
            muted = colors.onSurfaceVariant,
            line = colors.outlineVariant,
            primary = colors.primary,
            primary2 = colors.secondary,
            primarySoft = colors.primaryContainer,
            green = Color(0xFF386A20),
            greenSoft = Color(0xFFDDF6C8),
            amber = Color(0xFF7A5900),
            amberSoft = Color(0xFFFFDEA6),
            rose = colors.error,
            roseSoft = colors.errorContainer,
            blue = colors.tertiary,
            blueSoft = colors.tertiaryContainer
        )
        useM3 -> M3Palette
        else -> StandardPalette
    }
    val shapes = if (useM3) M3ExpressiveShapes else StandardShapes
    CompositionLocalProvider(LocalPalette provides palette) {
        MaterialTheme(colorScheme = colors, shapes = shapes, content = content)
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
