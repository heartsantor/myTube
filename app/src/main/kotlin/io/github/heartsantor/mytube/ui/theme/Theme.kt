package io.github.heartsantor.mytube.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import io.github.heartsantor.mytube.data.settings.ThemeMode

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB547),
    onPrimary = Color(0xFF2A1900),
    primaryContainer = Color(0xFF4A3208),
    onPrimaryContainer = Color(0xFFFFDDB0),
    secondary = Color(0xFFC9C3B8),
    onSecondary = Color(0xFF302D26),
    secondaryContainer = Color(0xFF36332C),
    onSecondaryContainer = Color(0xFFEAE3D7),
    background = Color(0xFF121316),
    onBackground = Color(0xFFECEBE8),
    surface = Color(0xFF121316),
    onSurface = Color(0xFFECEBE8),
    surfaceVariant = Color(0xFF26282D),
    onSurfaceVariant = Color(0xFFB2B3B8),
    surfaceContainerLowest = Color(0xFF0C0D0F),
    surfaceContainerLow = Color(0xFF17191C),
    surfaceContainer = Color(0xFF1B1D21),
    surfaceContainerHigh = Color(0xFF23262A),
    surfaceContainerHighest = Color(0xFF2D3035),
    outline = Color(0xFF6C6E75),
    outlineVariant = Color(0xFF383A40),
)

/** Real black switches OLED pixels off. */
private val Black = Dark.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0C0D),
    surfaceContainer = Color(0xFF101113),
)

private val Light = lightColorScheme(
    primary = Color(0xFF875200),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDDB6),
    onPrimaryContainer = Color(0xFF2B1700),
    secondary = Color(0xFF615B50),
    secondaryContainer = Color(0xFFE9E1D3),
    onSecondaryContainer = Color(0xFF1D1B14),
    background = Color(0xFFFBFAF7),
    onBackground = Color(0xFF1B1B1D),
    surface = Color(0xFFFBFAF7),
    onSurface = Color(0xFF1B1B1D),
    surfaceVariant = Color(0xFFE6E4DF),
    onSurfaceVariant = Color(0xFF55565B),
    surfaceContainerLow = Color(0xFFF5F3EF),
    surfaceContainer = Color(0xFFF0EEE9),
    surfaceContainerHigh = Color(0xFFEAE8E3),
    surfaceContainerHighest = Color(0xFFE3E1DC),
    outline = Color(0xFF85868B),
    outlineVariant = Color(0xFFCFCDC8),
)

@Composable
fun isDarkTheme(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK, ThemeMode.BLACK -> true
}

@Composable
fun MyTubeTheme(mode: ThemeMode, content: @Composable () -> Unit) {
    val colors = when {
        mode == ThemeMode.BLACK -> Black
        isDarkTheme(mode) -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = colors, content = content)
}
