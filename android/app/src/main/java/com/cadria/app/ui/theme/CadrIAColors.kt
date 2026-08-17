package com.cadria.app.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

val CadrIABlack = Color(0xFF020203)
val CadrIABackground = Color(0xFF050507)
val CadrIASurface = Color(0xFF0C0911)
val CadrIASurfaceElevated = Color(0xFF15101E)

val AccentBlue = Color(0xFF7057D9)
val AccentCyan = Color(0xFFC8B9FF)
val AccentViolet = Color(0xFF8D5CFF)
val AccentPurple = Color(0xFFA568FF)
val AccentMagenta = Color(0xFFD899FF)

val OrbCore = Color(0xFFE7E9FF)

val GlassTint = Color(0xB30E0A14)
val GlassTintStrong = Color(0xE6130D1D)
val GlassTintSoft = Color(0x66120C1B)

val GlassBorder = Color(0x2ECDBAFF)
val GlassBorderStrong = Color(0x52D8CAFF)

val TextPrimary = Color(0xFFF8F5FA)
val TextSecondary = Color(0xFFB2AABB)
val TextMuted = Color(0xFF777080)

val StatusActive = Color(0xFF78E6B4)
val StatusWarning = Color(0xFFFFC56E)
val StatusError = Color(0xFFFF7B8B)

val BackgroundGradient = Brush.verticalGradient(
    colors = listOf(
        Color(0xFF090611),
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
