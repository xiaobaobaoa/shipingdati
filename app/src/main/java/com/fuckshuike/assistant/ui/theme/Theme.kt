package com.fuckshuike.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF6C63FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3D34B0),
    secondary = Color(0xFF03DAC6),
    tertiary = Color(0xFFFBBF24),
    background = Color(0xFF121212),
    surface = Color(0xFF1E1E2E),
    surfaceVariant = Color(0xFF2A2A3E),
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFFB0B0C0),
    error = Color(0xFFEF4444),
    outline = Color(0xFF3D3D5C),
)

@Composable
fun FuckShuiKeTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColors,
        content = content
    )
}
