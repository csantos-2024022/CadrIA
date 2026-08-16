package com.cadria.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val CadrIABlack = Color(0xFF050509)
val CadrIABackground = Color(0xFF08080D)
val CadrIASurface = Color(0xFF101018)
val CadrIASurfaceElevated = Color(0xFF171720)

val AccentBlue = Color(0xFF5271FF)
val AccentCyan = Color(0xFF68D8FF)
val AccentViolet = Color(0xFF8456FF)
val AccentPurple = Color(0xFFA855F7)
val AccentMagenta = Color(0xFFDA5BFF)

val OrbCore = Color(0xFFE7E9FF)

val GlassTint = Color(0x12FFFFFF)
val GlassTintStrong = Color(0x1FFFFFFF)
val GlassTintSoft = Color(0x0AFFFFFF)

val GlassBorder = Color(0x22FFFFFF)
val GlassBorderStrong = Color(0x38FFFFFF)

val TextPrimary = Color(0xFFF7F7FB)
val TextSecondary = Color(0xFFA7A7B5)
val TextMuted = Color(0xFF70707E)

val StatusActive = Color(0xFF78E6B4)
val StatusWarning = Color(0xFFFFC56E)
val StatusError = Color(0xFFFF7B8B)

val BackgroundGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF0D0D18),
        CadrIABackground,
        CadrIABlack
    )
)

val OrbGradient = Brush.linearGradient(
    colors = listOf(
        AccentCyan,
        AccentBlue,
        AccentViolet,
        AccentMagenta
    )
)