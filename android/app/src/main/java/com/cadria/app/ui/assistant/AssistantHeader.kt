package com.cadria.app.ui.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.GlassBorder
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun AssistantHeader(
    state: CadrIAState,
    compact: Boolean,
    onControlsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column {
            Text("CadrIA", style = MaterialTheme.typography.headlineSmall, color = TextPrimary)
            AnimatedVisibility(visible = !compact, enter = fadeIn(), exit = fadeOut()) {
                Text("YOUR PERSONAL ASSISTANT", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
            }
        }
        Spacer(Modifier.weight(1f))
        if (compact) {
            CompactStatus(state)
            Spacer(Modifier.width(12.dp))
        }
        Box(
            modifier = Modifier
                .size(46.dp)
                .background(Brush.radialGradient(listOf(androidx.compose.ui.graphics.Color(0xFF2A1943), androidx.compose.ui.graphics.Color(0xFF0B0911))), CircleShape)
                .border(1.dp, GlassBorder, CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onControlsClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(Modifier.size(20.dp)) {
                val stroke = 1.7.dp.toPx()
                listOf(.28f, .5f, .72f).forEach { y ->
                    drawLine(TextPrimary, Offset(size.width * .12f, size.height * y), Offset(size.width * .88f, size.height * y), stroke)
                }
            }
        }
    }
}

@Composable
private fun CompactStatus(state: CadrIAState) {
    val label = when (state) {
        CadrIAState.IDLE -> "Lista"
        CadrIAState.WAKE_WORD_DETECTED, CadrIAState.LISTENING -> "Escuchando"
        CadrIAState.THINKING -> "Pensando"
        CadrIAState.SPEAKING -> "Hablando"
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(AccentPurple, CircleShape))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = TextSecondary)
    }
}
