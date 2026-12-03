package com.gucodero.avdtoolbox.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Verde Android (el del ícono). */
val AndroidGreen = Color(0xFF3DDC84)
val PlayGreen = Color(0xFF1DB866)
val StopRed = Color(0xFFE5484D)
val Amber = Color(0xFFF5A524)

private val Light: ColorScheme = lightColorScheme(
    primary = Color(0xFF0F8A4F),
    onPrimary = Color.White,
    secondary = Color(0xFF1F6B4A),
    surface = Color(0xFFF7F8F7),
    onSurface = Color(0xFF1A1C1B),
    surfaceVariant = Color(0xFFE9ECEA),
    onSurfaceVariant = Color(0xFF5C6360),
    outline = Color(0xFFD2D7D4),
    error = StopRed,
)

private val Dark: ColorScheme = darkColorScheme(
    primary = AndroidGreen,
    onPrimary = Color(0xFF00210F),
    secondary = Color(0xFF8FD8AF),
    surface = Color(0xFF1C1F1E),
    onSurface = Color(0xFFE6E9E7),
    surfaceVariant = Color(0xFF2A2E2C),
    onSurfaceVariant = Color(0xFF9DA5A1),
    outline = Color(0xFF3A3F3C),
    error = StopRed,
)

private fun typography() = Typography(
    titleSmall = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 13.sp),
    bodySmall = TextStyle(fontSize = 11.sp),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

@Composable
fun AppTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, typography = typography()) {
        // Panel compacto de escritorio: sin el área táctil mínima de 48 dp.
        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp, content = content)
    }
}
