package com.cadria.app.ui.chat

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.theme.AccentCyan
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.GlassBorder
import com.cadria.app.ui.theme.GlassTintStrong
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeChild

@Composable
fun ChatInputBar(
    input: String,
    onInputChange: (String) -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    hazeState: HazeState,
    state: CadrIAState,
    modifier: Modifier = Modifier
) {
    val micActive =
        state == CadrIAState.LISTENING ||
        state == CadrIAState.WAKE_WORD_DETECTED

    val micScale by animateFloatAsState(
        targetValue = if (micActive) 1.08f else 1f,
        label = "micScale"
    )

    val micBackground by animateColorAsState(
        targetValue =
            if (micActive)
                AccentCyan.copy(alpha = 0.20f)
            else
                Color.White.copy(alpha = 0.08f),
        label = "micBackground"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .hazeChild(state = hazeState)
            .background(
                color = GlassTintStrong,
                shape = RoundedCornerShape(30.dp)
            )
            .border(
                width = 1.dp,
                color = GlassBorder,
                shape = RoundedCornerShape(30.dp)
            )
            .padding(
                start = 14.dp,
                end = 8.dp,
                top = 7.dp,
                bottom = 7.dp
            ),
        verticalAlignment = Alignment.CenterVertically
    ) {

        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            modifier = Modifier.weight(1f),
            placeholder = {
                Text(
                    text = "Pregúntale algo a CadrIA...",
                    color = TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            singleLine = true,
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = TextPrimary,
                unfocusedTextColor = TextPrimary,
                focusedBorderColor = Color.Transparent,
                unfocusedBorderColor = Color.Transparent,
                disabledBorderColor = Color.Transparent,
                cursorColor = AccentCyan
            )
        )

        Spacer(modifier = Modifier.width(8.dp))

        Box(
            contentAlignment = Alignment.Center
        ) {
            if (micActive) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .blur(18.dp)
                        .background(
                            color = AccentCyan.copy(alpha = 0.28f),
                            shape = CircleShape
                        )
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .scale(micScale)
                    .background(
                        color = micBackground,
                        shape = CircleShape
                    )
                    .border(
                        width = 1.dp,
                        color =
                            if (micActive)
                                AccentCyan.copy(alpha = 0.55f)
                            else
                                GlassBorder,
                        shape = CircleShape
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onMicClick
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "🎙",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        }

        Spacer(modifier = Modifier.width(6.dp))

        Box(
            modifier = Modifier
                .size(42.dp)
                .background(
                    color =
                        if (input.isNotBlank())
                            AccentPurple.copy(alpha = 0.20f)
                        else
                            Color.White.copy(alpha = 0.05f),
                    shape = CircleShape
                )
                .border(
                    width = 1.dp,
                    color =
                        if (input.isNotBlank())
                            AccentPurple.copy(alpha = 0.32f)
                        else
                            GlassBorder,
                    shape = CircleShape
                )
                .clickable(
                    enabled = input.isNotBlank(),
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSendClick
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "➤",
                color =
                    if (input.isNotBlank())
                        TextPrimary
                    else
                        TextSecondary.copy(alpha = 0.45f)
            )
        }
    }
}