package com.cadria.app.ui.chat

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.theme.AccentCyan

@Composable
fun ThinkingIndicator() {
    val transition = rememberInfiniteTransition(
        label = "thinkingIndicator"
    )

    val alpha1 by transition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )

    val alpha2 by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(750),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )

    val alpha3 by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )

    Row {
        Dot(alpha1)
        Spacer(modifier = Modifier.width(6.dp))
        Dot(alpha2)
        Spacer(modifier = Modifier.width(6.dp))
        Dot(alpha3)
    }
}

@Composable
private fun Dot(alpha: Float) {
    Spacer(
        modifier = Modifier
            .size(7.dp)
            .background(
                color = AccentCyan.copy(alpha = alpha),
                shape = CircleShape
            )
    )
}