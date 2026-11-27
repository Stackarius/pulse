package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Apple-Inspired Monochrome Palette (Dark / Pure Black Mode)
val PulseBackgroundDark = Color(0xFF000000)       // Pure OLED black canvas
val PulseSurfaceDark = Color(0xFF000000)          // Seamless pure black surface
val PulseCardDark = Color(0xFF141416)             // Apple dark grouped card surface
val PulseElevatedDark = Color(0xFF1C1C1E)         // Apple dark tertiary fill
val PulseBorderDark = Color(0xFF2C2C2E)           // Crisp hairline separator
val PulsePrimaryDark = Color(0xFFFFFFFF)          // Crisp white primary action
val PulseSecondaryTextDark = Color(0xFF8E8E93)    // Apple iOS secondary label gray

// Apple-Inspired Monochrome Palette (Light / Pure White Mode)
val PulseBackgroundLight = Color(0xFFFFFFFF)      // Pure white canvas
val PulseSurfaceLight = Color(0xFFFFFFFF)         // Seamless pure white surface
val PulseCardLight = Color(0xFFF2F2F7)            // Apple light grouped card surface
val PulseElevatedLight = Color(0xFFE5E5EA)        // Apple light tertiary fill
val PulseBorderLight = Color(0xFFE5E5EA)          // Crisp hairline separator
val PulsePrimaryLight = Color(0xFF000000)         // Crisp black primary action
val PulseSecondaryTextLight = Color(0xFF6E6E73)   // Apple iOS light secondary label gray

// Legacy semantic aliases retained for compatibility
val PulseBackground = PulseBackgroundDark
val PulseSurface = PulseSurfaceDark
val PulseCard = PulseCardDark
val PulseBorder = PulseBorderDark
val PulsePrimary = PulsePrimaryDark
val PulseSecondary = Color(0xFFD4D4D4)
val PulseTertiary = PulseSecondaryTextDark
val PulseTextHeadline = Color(0xFFFFFFFF)
val PulseTextBody = PulseSecondaryTextDark
val PulseError = Color(0xFFE5E5E5)
