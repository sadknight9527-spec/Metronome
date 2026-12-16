package com.example.metronome.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val MetronomeColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    secondary = Accent,
    onSecondary = OnAccent,
    tertiary = Accent,
    onTertiary = OnAccent,
    background = BgDark,
    onBackground = TextPrimary,
    surface = PanelBg,
    onSurface = TextPrimary,
    surfaceVariant = PanelBg,
    onSurfaceVariant = TextSecondary,
    outline = BorderColor,
    outlineVariant = BorderColor,
)

@Composable
fun MetronomeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = MetronomeColorScheme,
        typography = Typography,
        content = content
    )
}
