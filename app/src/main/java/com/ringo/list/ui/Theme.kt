package com.ringo.list.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Refined rose-red theme on warm neutrals. Secondary container matches the
// primary container so selected chips/filters don't render default lavender.
private val LightRingo = lightColorScheme(
    primary = Color(0xFFC62F45),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF9DEE3),
    onPrimaryContainer = Color(0xFF5C0E1B),
    secondary = Color(0xFF2E7D32),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF9DEE3),
    onSecondaryContainer = Color(0xFF5C0E1B),
    tertiary = Color(0xFF9A6A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFEFC4),
    onTertiaryContainer = Color(0xFF4A3400),
    background = Color(0xFFFAF7F6),
    onBackground = Color(0xFF201B1C),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF201B1C),
    surfaceVariant = Color(0xFFF3ECEB),
    onSurfaceVariant = Color(0xFF6E5F62),
    outline = Color(0xFFC9BCBE),
    outlineVariant = Color(0xFFE9DFDF),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B)
)

private val DarkRingo = darkColorScheme(
    primary = Color(0xFFFF8A9A),
    onPrimary = Color(0xFF4A0E1A),
    primaryContainer = Color(0xFF7A2436),
    onPrimaryContainer = Color(0xFFF9DEE3),
    secondary = Color(0xFF9CCC9F),
    onSecondary = Color(0xFF0C3A12),
    secondaryContainer = Color(0xFF7A2436),
    onSecondaryContainer = Color(0xFFF9DEE3),
    tertiary = Color(0xFFFFC94D),
    onTertiary = Color(0xFF3D2A00),
    tertiaryContainer = Color(0xFF6B4E00),
    onTertiaryContainer = Color(0xFFFFEFC4),
    background = Color(0xFF161314),
    onBackground = Color(0xFFECE5E6),
    surface = Color(0xFF221E1F),
    onSurface = Color(0xFFECE5E6),
    surfaceVariant = Color(0xFF2E2729),
    onSurfaceVariant = Color(0xFFB9A9AC),
    outline = Color(0xFF8E7E80),
    outlineVariant = Color(0xFF443A3C),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6)
)

@Composable
fun RingoTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkRingo else LightRingo, content = content)
}
