package com.cadria.app.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun ChatInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    state: CadrIAState,
    modifier: Modifier = Modifier,
) {
    val active = state == CadrIAState.LISTENING || state == CadrIAState.WAKE_WORD_DETECTED
    val thinking = state == CadrIAState.THINKING
    val pulseTransition = rememberInfiniteTransition(label = "inputPulse")
    val pulse by pulseTransition.animateFloat(
        initialValue = .92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(if (active) 700 else 1400), RepeatMode.Reverse),
        label = "inputMicPulse",
    )
    val micScale by animateFloatAsState(if (active) pulse else 1f, label = "micScale")
    val edge by animateColorAsState(
        if (active) Color(0xFFB88AFF) else if (thinking) Color(0xFF7045B5) else Color(0xFF492B75),
        label = "inputEdge",
    )
    val shape = RoundedCornerShape(31.dp)

    GlassSurface(modifier = modifier, shape = shape, elevation = 20.dp) {
        Box(
            Modifier
                .matchParentSize()
                .border(1.dp, edge.copy(alpha = .55f), shape)
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 19.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = input,
                onValueChange = onInputChange,
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = TextPrimary),
                cursorBrush = SolidColor(AccentPurple),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (input.isEmpty()) Text("Pregúntale algo a CadrIA…", color = TextSecondary)
                        inner()
                    }
                },
            )
            Spacer(Modifier.width(8.dp))
            CircleAction(
                active = active,
                enabled = true,
                modifier = Modifier.scale(micScale),
                onClick = onMicClick,
            ) { MicrophoneGlyph() }
            Spacer(Modifier.width(7.dp))
            CircleAction(active = input.isNotBlank(), enabled = input.isNotBlank(), onClick = onSendClick) {
                SendGlyph(enabled = input.isNotBlank())
            }
        }
    }
}

@Composable
private fun CircleAction(
    active: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = modifier
            .size(46.dp)
            .background(
                if (active) Brush.radialGradient(listOf(Color(0xFFBE8AFF), Color(0xFF6F35C8)))
                else Brush.radialGradient(listOf(Color(0xFF24172F), Color(0xFF100B16))),
                CircleShape,
            )
            .border(1.dp, Color.White.copy(alpha = if (active) .30f else .10f), CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
private fun MicrophoneGlyph() = Canvas(Modifier.size(21.dp)) {
    val stroke = 1.8.dp.toPx()
    drawRoundRect(
        color = Color.White,
        topLeft = Offset(size.width * .34f, size.height * .08f),
        size = Size(size.width * .32f, size.height * .52f),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.width * .16f),
        style = Stroke(stroke),
    )
    drawArc(Color.White, 0f, 180f, false, topLeft = Offset(size.width * .18f, size.height * .30f), size = Size(size.width * .64f, size.height * .45f), style = Stroke(stroke, cap = StrokeCap.Round))
    drawLine(Color.White, Offset(size.width * .5f, size.height * .75f), Offset(size.width * .5f, size.height * .91f), stroke)
    drawLine(Color.White, Offset(size.width * .34f, size.height * .91f), Offset(size.width * .66f, size.height * .91f), stroke, StrokeCap.Round)
}

@Composable
private fun SendGlyph(enabled: Boolean) = Canvas(Modifier.size(20.dp)) {
    val color = Color.White.copy(alpha = if (enabled) 1f else .35f)
    val path = androidx.compose.ui.graphics.Path().apply {
        moveTo(size.width * .14f, size.height * .17f)
        lineTo(size.width * .88f, size.height * .50f)
        lineTo(size.width * .14f, size.height * .83f)
        lineTo(size.width * .29f, size.height * .53f)
        close()
    }
    drawPath(path, color)
}
