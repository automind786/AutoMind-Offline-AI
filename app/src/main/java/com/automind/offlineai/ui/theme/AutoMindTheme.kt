package com.automind.offlineai.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val ChatGptDark = darkColorScheme(
    primary = Color(0xFF10A37F), onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF174D40), onPrimaryContainer = Color(0xFFE4FFF6),
    secondary = Color(0xFFB4B4B4), onSecondary = Color(0xFF171717),
    background = Color(0xFF212121), onBackground = Color(0xFFECECEC),
    surface = Color(0xFF2F2F2F), onSurface = Color(0xFFECECEC),
    surfaceVariant = Color(0xFF171717), onSurfaceVariant = Color(0xFFB4B4B4),
    outline = Color(0xFF3A3A3A), error = Color(0xFFFF6B6B)
)

@Composable
fun AutoMindTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = ChatGptDark, content = content)
}
