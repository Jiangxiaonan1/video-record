package com.videorecord.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Green = Color(0xFF0B3D2E)
private val GreenSoft = Color(0xFF1B5E45)
private val Cream = Color(0xFFF3F7F4)
private val Ink = Color(0xFF12221C)
private val Accent = Color(0xFFC62828)

private val LightColors = lightColorScheme(
    primary = Green,
    onPrimary = Color.White,
    secondary = GreenSoft,
    onSecondary = Color.White,
    background = Cream,
    onBackground = Ink,
    surface = Color.White,
    onSurface = Ink,
    error = Accent
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF7BC9A6),
    onPrimary = Ink,
    secondary = Color(0xFF3D7A62),
    onSecondary = Color.White,
    background = Color(0xFF0E1612),
    onBackground = Color(0xFFE6F0EA),
    surface = Color(0xFF15201A),
    onSurface = Color(0xFFE6F0EA),
    error = Accent
)

@Composable
fun VideoRecordTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    MaterialTheme(
        colorScheme = if (dark) DarkColors else LightColors,
        content = content
    )
}
