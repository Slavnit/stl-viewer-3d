package com.stlviewer3d.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val StudioBackground = Color(0xFF090D16)
val HudSurface = Color(0xD9121A2B)
val HudSurfaceElevated = Color(0xEB1A253B)
val HudBorder = Color(0x3894A3B8)
val AccentCyan = Color(0xFF38BDF8)
val AccentCyanDark = Color(0xFF0284C7)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val DarkStudioColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF04131F),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = Color(0xFF64748B),
    onSecondary = Color.White,
    background = StudioBackground,
    onBackground = TextPrimary,
    surface = Color(0xFF111827),
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = TextSecondary,
    error = Color(0xFFF87171),
    onError = Color(0xFF2A0707)
)

@Composable
fun STLViewer3DTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkStudioColorScheme,
        content = content
    )
}
