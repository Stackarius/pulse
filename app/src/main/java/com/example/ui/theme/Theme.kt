package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

val LocalIsDarkTheme = compositionLocalOf { true }

private val DarkMonochromeColorScheme = darkColorScheme(
    primary = PulsePrimaryDark,
    onPrimary = PulseBackgroundDark,
    primaryContainer = PulseElevatedDark,
    onPrimaryContainer = PulsePrimaryDark,
    secondary = Color(0xFFD4D4D4),
    onSecondary = PulseBackgroundDark,
    secondaryContainer = PulseCardDark,
    onSecondaryContainer = Color(0xFFD4D4D4),
    tertiary = PulseSecondaryTextDark,
    onTertiary = PulseBackgroundDark,
    tertiaryContainer = PulseElevatedDark,
    onTertiaryContainer = PulsePrimaryDark,
    background = PulseBackgroundDark,
    onBackground = PulsePrimaryDark,
    surface = PulseSurfaceDark,
    onSurface = PulsePrimaryDark,
    surfaceVariant = PulseCardDark,
    onSurfaceVariant = PulseSecondaryTextDark,
    outline = PulseBorderDark,
    outlineVariant = Color(0xFF1F1F21),
    error = PulsePrimaryDark,
    onError = PulseBackgroundDark
)

private val LightMonochromeColorScheme = lightColorScheme(
    primary = PulsePrimaryLight,
    onPrimary = PulseBackgroundLight,
    primaryContainer = PulseElevatedLight,
    onPrimaryContainer = PulsePrimaryLight,
    secondary = Color(0xFF3A3A3C),
    onSecondary = PulseBackgroundLight,
    secondaryContainer = PulseCardLight,
    onSecondaryContainer = PulsePrimaryLight,
    tertiary = PulseSecondaryTextLight,
    onTertiary = PulseBackgroundLight,
    tertiaryContainer = PulseElevatedLight,
    onTertiaryContainer = PulsePrimaryLight,
    background = PulseBackgroundLight,
    onBackground = PulsePrimaryLight,
    surface = PulseSurfaceLight,
    onSurface = PulsePrimaryLight,
    surfaceVariant = PulseCardLight,
    onSurfaceVariant = PulseSecondaryTextLight,
    outline = PulseBorderLight,
    outlineVariant = Color(0xFFD1D1D6),
    error = PulsePrimaryLight,
    onError = PulseBackgroundLight
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val scheme = if (darkTheme) DarkMonochromeColorScheme else LightMonochromeColorScheme

    CompositionLocalProvider(LocalIsDarkTheme provides darkTheme) {
        MaterialTheme(
            colorScheme = scheme,
            typography = Typography,
            content = content
        )
    }
}
