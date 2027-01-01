package io.github.heartsantor.mytube.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import io.github.heartsantor.mytube.data.settings.ThemeMode

/** Neutral like the videos' surroundings should be; the amber accent is ours and marks progress and choices. */
private val Dark = darkColorScheme(
    primary = Color(0xFFFFB547),
    onPrimary = Color(0xFF2A1900),
    primaryContainer = Color(0xFF3A2A0E),
    onPrimaryContainer = Color(0xFFFFDDB0),
    secondary = Color(0xFFF1F1F1),
    onSecondary = Color(0xFF0F0F0F),
    secondaryContainer = Color(0xFF272727),
    onSecondaryContainer = Color(0xFFF1F1F1),
    background = Color(0xFF0F0F0F),
    onBackground = Color(0xFFF1F1F1),
    surface = Color(0xFF0F0F0F),
    onSurface = Color(0xFFF1F1F1),
    surfaceVariant = Color(0xFF272727),
    onSurfaceVariant = Color(0xFFAAAAAA),
    inverseSurface = Color(0xFFF1F1F1),
    inverseOnSurface = Color(0xFF0F0F0F),
    surfaceContainerLowest = Color(0xFF0A0A0A),
    surfaceContainerLow = Color(0xFF181818),
    surfaceContainer = Color(0xFF212121),
    surfaceContainerHigh = Color(0xFF282828),
    surfaceContainerHighest = Color(0xFF3A3A3A),
    outline = Color(0xFF717171),
    outlineVariant = Color(0xFF303030),
)

/** Real black switches OLED pixels off. */
private val Black = Dark.copy(
    background = Color.Black,
    surface = Color.Black,
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF141414),
    surfaceContainerHigh = Color(0xFF1C1C1C),
)

private val Light = lightColorScheme(
    primary = Color(0xFF9A5B00),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE8C9),
    onPrimaryContainer = Color(0xFF2B1700),
    secondary = Color(0xFF0F0F0F),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2F2F2),
    onSecondaryContainer = Color(0xFF0F0F0F),
    background = Color.White,
    onBackground = Color(0xFF0F0F0F),
    surface = Color.White,
    onSurface = Color(0xFF0F0F0F),
    surfaceVariant = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFF606060),
    inverseSurface = Color(0xFF0F0F0F),
    inverseOnSurface = Color(0xFFF1F1F1),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF9F9F9),
    surfaceContainer = Color(0xFFF9F9F9),
    surfaceContainerHigh = Color(0xFFF2F2F2),
    surfaceContainerHighest = Color(0xFFE5E5E5),
    outline = Color(0xFF909090),
    outlineVariant = Color(0xFFE5E5E5),
)

private fun text(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
    TextStyle(fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)

private val Type = Typography(
    headlineSmall = text(22, 28, FontWeight.Bold),
    titleLarge = text(20, 26, FontWeight.Bold),
    titleMedium = text(16, 22, FontWeight.Medium),
    titleSmall = text(14, 20, FontWeight.Medium),
    bodyLarge = text(16, 22),
    bodyMedium = text(14, 20),
    bodySmall = text(12, 17),
    labelLarge = text(14, 20, FontWeight.Medium),
    labelMedium = text(12, 16, FontWeight.Medium),
    labelSmall = text(10, 13, FontWeight.Medium),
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
    MaterialTheme(colorScheme = colors, typography = Type, content = content)
}
