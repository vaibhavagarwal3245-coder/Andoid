package com.kodex.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/**
 * Matches Kodex-fixed iOS palette:
 * ink-violet surfaces + electric violet / hot pink / mint accents.
 */
object KodexColors {
    // ContentView.swift
    val accent = Color(0xFF9E6BFF)   // 0.62, 0.42, 1.00
    val pink = Color(0xFFFF66BC)     // 1.00, 0.40, 0.74
    val mint = Color(0xFF5CFFBF)     // 0.36, 1.00, 0.75
    val bgMain = Color(0xFF0E0C19)   // 0.055, 0.047, 0.098
    val bgPanel = Color(0xFF141124)  // 0.080, 0.068, 0.140
    val bgBar = Color(0xFF19152B)    // 0.098, 0.083, 0.170
    val bgDeep = Color(0xFF160E29)   // gradient end ~ 0.085, 0.055, 0.16
    val onBg = Color(0xFFF2F0FA)
    val secondaryText = Color(0xFF9E96C8)

    val glowBrush = Brush.horizontalGradient(listOf(accent, pink))

    // ConsoleKind colours from ConsoleModel.swift
    val output = Color(0xFFE0F5EB)     // 0.88, 0.96, 0.92
    val error = Color(0xFFFF6178)      // 1.00, 0.38, 0.47
    val warning = Color(0xFFFFCC59)    // 1.00, 0.80, 0.35
    val compiler = Color(0xFF75D6FF)   // 0.46, 0.84, 1.00
    val system = Color(0xFF9E94CC)     // 0.62, 0.58, 0.80
    val success = Color(0xFF6BF5A8)    // 0.42, 0.96, 0.66
    val input = Color(0xFFD6A8FF)      // 0.84, 0.66, 1.00
}

private val DarkColors = darkColorScheme(
    primary = KodexColors.accent,
    onPrimary = Color.Black,
    secondary = KodexColors.pink,
    tertiary = KodexColors.mint,
    background = KodexColors.bgMain,
    onBackground = KodexColors.onBg,
    surface = KodexColors.bgPanel,
    onSurface = KodexColors.onBg,
    surfaceVariant = KodexColors.bgBar,
    onSurfaceVariant = KodexColors.secondaryText,
    outline = KodexColors.accent.copy(alpha = 0.35f)
)

@Composable
fun KodexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
