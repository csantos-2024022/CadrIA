package com.cadria.app.ui.assistant

import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.theme.AccentMagenta
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.AccentViolet
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun CadrIAOrb(
    state: CadrIAState,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
) {
    val motion = rememberInfiniteTransition(label = "orbInternalMotion")
    val speed = when (state) {
        CadrIAState.THINKING -> 3_800
        CadrIAState.SPEAKING -> 2_200
        CadrIAState.LISTENING, CadrIAState.WAKE_WORD_DETECTED -> 3_000
        CadrIAState.IDLE -> 7_800
    }
    val driftA by motion.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(speed, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "orbDriftA",
    )
    val driftB by motion.animateFloat(
        initialValue = 1f,
        targetValue = -1f,
        animationSpec = infiniteRepeatable(tween((speed * 1.37f).toInt(), easing = EaseInOutSine), RepeatMode.Reverse),
        label = "orbDriftB",
    )
    val orbit by motion.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween((speed * 1.85f).toInt(), easing = LinearEasing)),
        label = "orbParticleOrbit",
    )
    val breath by motion.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(if (state == CadrIAState.IDLE) 3_400 else 1_150, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "orbBreath",
    )

    val energy = when (state) {
        CadrIAState.IDLE -> .42f
        CadrIAState.WAKE_WORD_DETECTED -> .92f
        CadrIAState.LISTENING -> .78f
        CadrIAState.THINKING -> .72f
        CadrIAState.SPEAKING -> .84f
    }

    Box(modifier = modifier.size(size)) {
        // 1. Halo exterior difuso: separado para que el blur no afecte el cristal.
        Canvas(Modifier.fillMaxSize().blur(24.dp)) {
            val center = Offset(this.size.width / 2f, this.size.height * .47f)
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        AccentPurple.copy(alpha = (.13f + breath * .05f) * energy),
                        AccentViolet.copy(alpha = .07f * energy),
                        Color.Transparent,
                    ),
                    center,
                    this.size.minDimension * .52f,
                ),
                radius = this.size.minDimension * .49f,
                center = center,
            )
        }

        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height * .45f)
            val radius = this.size.minDimension * .345f
            val sphereRect = Rect(center - Offset(radius, radius), Size(radius * 2f, radius * 2f))
            val sphereClip = Path().apply { addOval(sphereRect) }

            // 2. Suspensión: reflejos elípticos, sin plataforma sólida.
            repeat(3) { index ->
                val expansion = index * 12.dp.toPx()
                drawOval(
                    color = AccentPurple.copy(alpha = (.075f - index * .018f) * energy),
                    topLeft = Offset(center.x - radius * .72f - expansion, center.y + radius * .93f + index * 4.dp.toPx()),
                    size = Size(radius * 1.44f + expansion * 2f, 8.dp.toPx() + index * 3.dp.toPx()),
                    style = Stroke(width = 1.dp.toPx()),
                )
            }

            // 3. Cuerpo oscuro: luz desplazada arriba a la izquierda y profundidad inferior.
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF50406B), Color(0xFF17111F), Color(0xFF050407), Color(0xFF010102)),
                    center = Offset(center.x - radius * .34f, center.y - radius * .39f),
                    radius = radius * 1.48f,
                ),
                radius = radius,
                center = center,
            )

            clipPath(sphereClip) {
                // 4. Nebulosas internas: tres masas independientes y translúcidas.
                val blobA = Offset(center.x - radius * (.20f - driftA * .12f), center.y + radius * (.05f + driftB * .10f))
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(AccentMagenta.copy(alpha = .38f * energy), AccentPurple.copy(alpha = .17f * energy), Color.Transparent),
                        blobA,
                        radius * .82f,
                    ),
                    radius = radius * (.68f + breath * .04f),
                    center = blobA,
                    blendMode = BlendMode.Screen,
                )

                val blobB = Offset(center.x + radius * (.30f + driftB * .11f), center.y - radius * (.18f - driftA * .08f))
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFFAE8CFF).copy(alpha = .31f * energy), Color(0xFF57309D).copy(alpha = .18f * energy), Color.Transparent),
                        blobB,
                        radius * .72f,
                    ),
                    radius = radius * .61f,
                    center = blobB,
                    blendMode = BlendMode.Screen,
                )

                val blobC = Offset(center.x + radius * driftA * .16f, center.y + radius * (.38f + driftB * .06f))
                drawOval(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF7B3EC8).copy(alpha = .25f * energy), Color.Transparent),
                        blobC,
                        radius * .7f,
                    ),
                    topLeft = Offset(blobC.x - radius * .58f, blobC.y - radius * .24f),
                    size = Size(radius * 1.16f, radius * .48f),
                    blendMode = BlendMode.Screen,
                )

                // 5. Corrientes curvas: no comparten la rotación de las partículas.
                repeat(3) { index ->
                    val y = center.y - radius * .28f + index * radius * .27f + driftB * 5.dp.toPx()
                    val current = Path().apply {
                        moveTo(center.x - radius * .78f, y)
                        cubicTo(
                            center.x - radius * .22f,
                            y - radius * (.28f - index * .04f) * driftA,
                            center.x + radius * .28f,
                            y + radius * (.24f + index * .03f) * driftB,
                            center.x + radius * .79f,
                            y - radius * .08f,
                        )
                    }
                    drawPath(
                        current,
                        color = Color(0xFFD9CAFF).copy(alpha = (.10f + index * .025f) * energy),
                        style = Stroke(width = (1.1f + index * .35f).dp.toPx(), cap = StrokeCap.Round),
                    )
                }

                // 6. Partículas: pocas, pequeñas y confinadas dentro de la esfera.
                val radians = Math.toRadians(orbit.toDouble())
                repeat(7) { index ->
                    val angle = radians * (if (index % 2 == 0) 1.0 else -0.72) + index * .91
                    val track = radius * (.25f + (index % 3) * .17f)
                    val particle = Offset(
                        center.x + cos(angle).toFloat() * track,
                        center.y + sin(angle).toFloat() * track * .68f,
                    )
                    drawCircle(
                        color = Color(0xFFE8DDFF).copy(alpha = (.18f + (index % 3) * .08f) * energy),
                        radius = (1.1f + index % 2).dp.toPx(),
                        center = particle,
                    )
                }

                // 7. Núcleo y sombra interior desplazada.
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(Color(0xFF130C1A).copy(alpha = .35f), Color(0xFF020203).copy(alpha = .91f), Color.Transparent),
                        center = Offset(center.x + radius * .38f, center.y + radius * .30f),
                        radius = radius * .72f,
                    ),
                    radius = radius * .82f,
                    center = Offset(center.x + radius * .30f, center.y + radius * .25f),
                )

                // SPEAKING modula energía concéntrica dentro del volumen, no un equalizer plano.
                if (state == CadrIAState.SPEAKING) {
                    repeat(3) { index ->
                        drawCircle(
                            color = AccentMagenta.copy(alpha = (.16f - index * .035f) * (1f - breath * .28f)),
                            radius = radius * (.22f + index * .13f + breath * .035f),
                            center = Offset(center.x - radius * .08f, center.y + radius * .04f),
                            style = Stroke((1.2f + index * .35f).dp.toPx()),
                        )
                    }
                }
            }

            // 8. Cristal: borde casi invisible, arco curvo y brillo especular.
            drawCircle(
                brush = Brush.sweepGradient(
                    listOf(Color.Transparent, Color.White.copy(alpha = .18f), Color.Transparent, AccentPurple.copy(alpha = .11f), Color.Transparent),
                    center,
                ),
                radius = radius - .8.dp.toPx(),
                center = center,
                style = Stroke(1.15.dp.toPx()),
            )
            drawArc(
                color = Color(0xFFF1E9FF).copy(alpha = .25f),
                startAngle = 205f,
                sweepAngle = 71f,
                useCenter = false,
                topLeft = sphereRect.topLeft + Offset(radius * .09f, radius * .08f),
                size = Size(radius * 1.78f, radius * 1.74f),
                style = Stroke(1.35.dp.toPx(), cap = StrokeCap.Round),
            )
            drawCircle(
                brush = Brush.radialGradient(listOf(Color.White.copy(alpha = .46f), Color.Transparent)),
                radius = radius * .11f,
                center = Offset(center.x - radius * .42f, center.y - radius * .48f),
            )
        }
    }
}
