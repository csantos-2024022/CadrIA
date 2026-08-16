package com.cadria.app.ui.assistant

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.theme.AccentBlue
import com.cadria.app.ui.theme.AccentCyan
import com.cadria.app.ui.theme.AccentMagenta
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.OrbCore
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CadrIAOrb(
    state: CadrIAState,
    modifier: Modifier = Modifier,
    size: Dp = 190.dp
) {
    val transition = rememberInfiniteTransition(
        label = "CadrIAOrbTransition"
    )

    // Respiración general
    val breath by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    CadrIAState.IDLE -> 2600
                    CadrIAState.LISTENING -> 900
                    CadrIAState.THINKING -> 1300
                    CadrIAState.SPEAKING -> 700
                    CadrIAState.WAKE_WORD_DETECTED -> 450
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "OrbBreath"
    )

    // Rotación visual para THINKING
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 5000,
                easing = LinearEasing
            )
        ),
        label = "OrbRotation"
    )

    // Halos exteriores
    val haloPulse by transition.animateFloat(
        initialValue = 0.82f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    CadrIAState.LISTENING -> 950
                    CadrIAState.SPEAKING -> 700
                    CadrIAState.WAKE_WORD_DETECTED -> 400
                    else -> 2200
                }
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "HaloPulse"
    )

    val orbScale = when (state) {
        CadrIAState.IDLE ->
            0.97f + (breath * 0.03f)

        CadrIAState.WAKE_WORD_DETECTED ->
            1.03f + (breath * 0.06f)

        CadrIAState.LISTENING ->
            0.98f + (breath * 0.05f)

        CadrIAState.THINKING ->
            1f

        CadrIAState.SPEAKING ->
            0.98f + (breath * 0.07f)
    }

    val haloAlpha = when (state) {
        CadrIAState.IDLE -> 0.16f
        CadrIAState.WAKE_WORD_DETECTED -> 0.52f
        CadrIAState.LISTENING -> 0.38f
        CadrIAState.THINKING -> 0.30f
        CadrIAState.SPEAKING -> 0.42f
    }

    Box(
        modifier = modifier.size(size)
    ) {

        // ─────────────────────────────
        // Glow difuso exterior
        // ─────────────────────────────

        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = haloPulse
                    scaleY = haloPulse
                    alpha = haloAlpha
                }
                .blur(24.dp)
        ) {
            val center = Offset(
                this.size.width / 2f,
                this.size.height / 2f
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AccentPurple.copy(alpha = 0.75f),
                        AccentBlue.copy(alpha = 0.35f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = this.size.minDimension * 0.52f
                ),
                radius = this.size.minDimension * 0.48f,
                center = center
            )
        }

        // ─────────────────────────────
        // Halo fino exterior
        // ─────────────────────────────

        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = haloPulse
                    scaleY = haloPulse
                }
        ) {
            val center = Offset(
                this.size.width / 2f,
                this.size.height / 2f
            )

            val radius = this.size.minDimension * 0.43f

            drawCircle(
                color = AccentCyan.copy(
                    alpha = haloAlpha * 0.38f
                ),
                radius = radius
            )

            drawCircle(
                color = Color.Black.copy(alpha = 0.92f),
                radius = radius - 2.dp.toPx()
            )
        }

        // ─────────────────────────────
        // Orb principal
        // ─────────────────────────────

        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    scaleX = orbScale
                    scaleY = orbScale

                    rotationZ =
                        if (state == CadrIAState.THINKING)
                            rotation
                        else
                            0f
                }
        ) {
            val center = Offset(
                this.size.width / 2f,
                this.size.height / 2f
            )

            val radius =
                this.size.minDimension * 0.34f

            val radians =
                Math.toRadians(rotation.toDouble())

            val movingCenter = Offset(
                x = center.x +
                    cos(radians).toFloat() *
                    radius * 0.22f,

                y = center.y +
                    sin(radians).toFloat() *
                    radius * 0.22f
            )

            // Capa exterior oscura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF2A2150),
                        Color(0xFF10101C),
                        Color(0xFF07070D)
                    ),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )

            // Energía interna
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AccentCyan.copy(alpha = 0.92f),
                        AccentBlue.copy(alpha = 0.82f),
                        AccentPurple.copy(alpha = 0.70f),
                        AccentMagenta.copy(alpha = 0.34f),
                        Color.Transparent
                    ),
                    center = movingCenter,
                    radius = radius * 1.25f
                ),
                radius = radius * 0.96f,
                center = center
            )

            // Núcleo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        OrbCore.copy(alpha = 0.92f),
                        AccentCyan.copy(alpha = 0.48f),
                        Color.Transparent
                    ),
                    center = Offset(
                        center.x - radius * 0.15f,
                        center.y - radius * 0.18f
                    ),
                    radius = radius * 0.72f
                ),
                radius = radius * 0.72f,
                center = center
            )

            // Reflejo superior
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.32f),
                        Color.Transparent
                    ),
                    center = Offset(
                        center.x - radius * 0.27f,
                        center.y - radius * 0.32f
                    ),
                    radius = radius * 0.40f
                ),
                radius = radius * 0.38f,
                center = Offset(
                    center.x - radius * 0.18f,
                    center.y - radius * 0.22f
                )
            )
        }

        // ─────────────────────────────
        // Núcleo central de energía
        // ─────────────────────────────

        Canvas(
            modifier = Modifier
                .matchParentSize()
                .blur(7.dp)
        ) {
            val center = Offset(
                this.size.width / 2f,
                this.size.height / 2f
            )

            val coreRadius =
                this.size.minDimension *
                when (state) {
                    CadrIAState.IDLE -> 0.065f
                    CadrIAState.WAKE_WORD_DETECTED -> 0.095f
                    CadrIAState.LISTENING -> 0.080f
                    CadrIAState.THINKING -> 0.072f
                    CadrIAState.SPEAKING -> 0.085f
                }

            drawCircle(
                color = OrbCore.copy(
                    alpha = 0.80f
                ),
                radius = coreRadius,
                center = center
            )
        }
    }
}