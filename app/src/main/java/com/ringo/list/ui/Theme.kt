package com.ringo.list.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightRingo = lightColorScheme(
    primary = Color(0xFFC62F45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFADCE1),
    onPrimaryContainer = Color(0xFF5C0A18),
    background = Color(0xFFFAF7F7),
    onBackground = Color(0xFF1D1B1B),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1D1B1B),
    surfaceVariant = Color(0xFFF3E8E9),
    onSurfaceVariant = Color(0xFF6B5A5D),
    secondary = Color(0xFF2E7D32)
)

private val DarkRingo = darkColorScheme(
    primary = Color(0xFFFF8A9A),
    onPrimary = Color(0xFF4A0E1A),
    primaryContainer = Color(0xFF7A2436),
    onPrimaryContainer = Color(0xFFFADCE1),
    background = Color(0xFF141112),
    onBackground = Color(0xFFECE6E8),
    surface = Color(0xFF1E1A1C),
    onSurface = Color(0xFFECE6E8),
    surfaceVariant = Color(0xFF2B2326),
    onSurfaceVariant = Color(0xFFB3A4A8),
    secondary = Color(0xFF9CCC9F)
)

@Composable
fun RingoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkRingo else LightRingo, content = content)
}
