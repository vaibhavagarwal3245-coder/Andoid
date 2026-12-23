package com.atharv.kodex.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object KodexColors {
    val background = Color(0xFF0E1117)
    val panel = Color(0xFF151A23)
    val panelAlt = Color(0xFF1B212C)
    val border = Color(0xFF2A3140)
    val accent = Color(0xFFFF8A3D)
    val text = Color(0xFFE6E9EF)
    val muted = Color(0xFF8B93A5)
    val green = Color(0xFF3DDC84)
    val red = Color(0xFFFF6166)
}

@Composable
fun KodexTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(
            primary = KodexColors.accent, onPrimary = Color.Black,
            background = KodexColors.background, onBackground = KodexColors.text,
            surface = KodexColors.panel, onSurface = KodexColors.text,
            surfaceVariant = KodexColors.panelAlt, onSurfaceVariant = KodexColors.muted,
            error = KodexColors.red,
        ),
        content = content,
    )
}
