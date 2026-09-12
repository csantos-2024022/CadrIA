package com.cadria.app.ui.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.theme.TextPrimary

@Composable
fun ChatBubble(text: String, isUser: Boolean, modifier: Modifier = Modifier) {
    val shape = if (isUser) {
        RoundedCornerShape(24.dp, 24.dp, 7.dp, 24.dp)
    } else {
        RoundedCornerShape(24.dp, 24.dp, 24.dp, 7.dp)
    }
    val fill = if (isUser) {
        Brush.linearGradient(listOf(Color(0xFF39205E), Color(0xFF1B112A)))
    } else {
        Brush.verticalGradient(listOf(Color(0xFF21182E), Color(0xFF0D0A12)))
    }
    val border = if (isUser) Color(0x667F52C5) else Color(0x3DD7C5F4)

    AnimatedVisibility(
        visible = true,
        enter = fadeIn() + slideInVertically(animationSpec = spring(), initialOffsetY = { it / 4 }),
    ) {
        Box(
            modifier = modifier
                .shadow(10.dp, shape, ambientColor = Color(0x552D126A), spotColor = Color(0x662D126A))
                .background(fill, shape)
                .border(1.dp, border, shape)
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            Text(
                if (isUser) text else ChatDisplayTextSanitizer.sanitize(text),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary,
            )
        }
    }
}
