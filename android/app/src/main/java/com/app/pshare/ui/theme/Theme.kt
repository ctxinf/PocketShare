package com.app.pshare.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val DarkColors = darkColorScheme(
    primary = Color(0xFF0A84FF),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0A3A6B),
    onPrimaryContainer = Color(0xFFD6E9FF),
    secondary = Color(0xFF30D158),
    onSecondary = Color(0xFF00210A),
    background = Color(0xFF080A0E),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF14171F),
    onSurface = Color(0xFFF5F5F7),
    surfaceVariant = Color(0xFF1E222D),
    onSurfaceVariant = Color(0xFF98989F),
    error = Color(0xFFFF453A),
    onError = Color.White,
    outline = Color(0xFF2E3340)
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF0071E3),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDCEBFF),
    onPrimaryContainer = Color(0xFF002B5B),
    secondary = Color(0xFF34C759),
    onSecondary = Color.White,
    background = Color(0xFFF4F5F8),
    onBackground = Color(0xFF1D1D1F),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF1D1D1F),
    surfaceVariant = Color(0xFFECEEF3),
    onSurfaceVariant = Color(0xFF6E6E73),
    error = Color(0xFFFF3B30),
    onError = Color.White,
    outline = Color(0xFFDADCE2)
)

@Composable
fun ShareAppTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
