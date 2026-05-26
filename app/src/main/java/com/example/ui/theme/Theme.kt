package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColorScheme = darkColorScheme(
    primary = SleekPrimary,
    secondary = SleekEggplant,
    tertiary = CyberGreen,
    background = SleekBg,
    surface = SleekCard,
    onPrimary = SleekEggplant,
    onSecondary = SleekOnBg,
    onTertiary = SleekEggplant,
    onBackground = SleekOnBg,
    onSurface = SleekOnBg
)

private val LightColorScheme = lightColorScheme(
    primary = SleekEggplant,
    secondary = SleekPrimary,
    tertiary = CyberGreen,
    background = Color(0xFFF7F2FA),
    surface = Color.White,
    onPrimary = Color.White,
    onSecondary = SleekBg,
    onTertiary = Color.White,
    onBackground = SleekBg,
    onSurface = SleekBg
)

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = true, // Default to gorgeous dark cyber theme
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
