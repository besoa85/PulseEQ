package com.pulseeq.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object PulseColors {
    val BgDark = Color(0xFF0B0E14)
    val CardDark = Color(0xFF131822)
    val SurfaceElevated = Color(0xFF1B2230)
    val BorderSubtle = Color(0xFF263042)
    val CyanAccent = Color(0xFF00E5FF)
    val VioletAccent = Color(0xFF9D4EDD)
    val GreenActive = Color(0xFF00E676)
    val TextPrimary = Color(0xFFF0F4F8)
    val TextSecondary = Color(0xFF8B99AE)
}

private val DarkPalette = darkColorScheme(
    primary = PulseColors.CyanAccent,
    secondary = PulseColors.VioletAccent,
    background = PulseColors.BgDark,
    surface = PulseColors.CardDark,
    onPrimary = Color.Black,
    onBackground = PulseColors.TextPrimary,
    onSurface = PulseColors.TextPrimary
)

@Composable
fun PulseEQTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkPalette,
        content = content
    )
}
