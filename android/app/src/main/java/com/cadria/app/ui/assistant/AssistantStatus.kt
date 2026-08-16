package com.cadria.app.ui.assistant

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.theme.AccentCyan
import com.cadria.app.ui.theme.AccentViolet
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun AssistantStatus(
    state: CadrIAState
) {

    val text = when (state) {
        CadrIAState.IDLE -> "Listo para ayudarte"
        CadrIAState.WAKE_WORD_DETECTED -> "Hola, te escucho"
        CadrIAState.LISTENING -> "Escuchando..."
        CadrIAState.THINKING -> "Procesando..."
        CadrIAState.SPEAKING -> "Hablando..."
    }

    val targetColor = when (state) {
        CadrIAState.IDLE -> TextSecondary
        CadrIAState.WAKE_WORD_DETECTED -> AccentCyan
        CadrIAState.LISTENING -> AccentCyan
        CadrIAState.THINKING -> AccentViolet
        CadrIAState.SPEAKING -> Color.White
    }

    val color by animateColorAsState(
        targetValue = targetColor,
        label = "assistantStatusColor"
    )

    AnimatedContent(
        targetState = text,
        label = "assistantStatusText"
    ) { status ->
        Text(
            text = status,
            style = MaterialTheme.typography.titleMedium,
            color = color
        )
    }
}