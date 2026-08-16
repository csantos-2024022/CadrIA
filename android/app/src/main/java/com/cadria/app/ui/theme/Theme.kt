package com.cadria.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val CadrIADarkColorScheme = darkColorScheme(
    primary = AccentBlue,
    secondary = AccentViolet,
    tertiary = AccentMagenta,

    background = CadrIABackground,
    surface = CadrIASurface,
    surfaceVariant = CadrIASurfaceElevated,

    onPrimary = TextPrimary,
    onSecondary = TextPrimary,
    onTertiary = TextPrimary,

    onBackground = TextPrimary,
    onSurface = TextPrimary,
    onSurfaceVariant = TextSecondary,

    error = StatusError,
    onError = TextPrimary
)

@Composable
fun CadrIATheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = CadrIADarkColorScheme,
        typography = Typography,
        content = content
    )
}