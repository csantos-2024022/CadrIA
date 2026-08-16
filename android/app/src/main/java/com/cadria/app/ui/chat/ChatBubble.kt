package com.cadria.app.ui.chat

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.theme.AccentBlue
import com.cadria.app.ui.theme.GlassBorder
import com.cadria.app.ui.theme.GlassTint
import com.cadria.app.ui.theme.TextPrimary
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically

@Composable
fun ChatBubble(
    text: String,
    isUser: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = if (isUser) {
        RoundedCornerShape(
            topStart = 22.dp,
            topEnd = 22.dp,
            bottomStart = 22.dp,
            bottomEnd = 8.dp
        )
    } else {
        RoundedCornerShape(
            topStart = 22.dp,
            topEnd = 22.dp,
            bottomStart = 8.dp,
            bottomEnd = 22.dp
        )
    }

    val backgroundColor =
        if (isUser) AccentBlue.copy(alpha = 0.18f)
        else GlassTint

    val borderColor =
        if (isUser) AccentBlue.copy(alpha = 0.28f)
        else GlassBorder

    AnimatedVisibility(
    visible = true,
    enter = fadeIn() + slideInVertically(
        initialOffsetY = { it / 3 }
    )
) {
    Box(
        modifier = modifier
            .background(
                color = backgroundColor,
                shape = shape
            )
            .border(
                width = 1.dp,
                color = borderColor,
                shape = shape
            )
            .padding(
                horizontal = 15.dp,
                vertical = 12.dp
            )
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )
    }
}
}