package com.cadria.app.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cadria.app.ChatMessage
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.assistant.AssistantHeader
import com.cadria.app.ui.chat.ChatBubble
import com.cadria.app.ui.chat.ChatInputBar
import com.cadria.app.ui.chat.ThinkingIndicator
import com.cadria.app.ui.theme.BackgroundGradient

@Composable
fun CadrIAHomeScreen(
    messages: List<ChatMessage>,
    input: String,
    state: CadrIAState,
    isLoading: Boolean,
    onInputChange: (String) -> Unit,
    onMicClick: () -> Unit,
    onSendClick: () -> Unit,
    onControlsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val hasMessages = messages.isNotEmpty()

    LaunchedEffect(messages.size, isLoading) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(if (isLoading) messages.size else messages.lastIndex)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(BackgroundGradient),
    ) {
        AmbientStars(Modifier.fillMaxSize())

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp),
        ) {
            AssistantHeader(
                state = state,
                compact = hasMessages,
                onControlsClick = onControlsClick,
                modifier = Modifier.padding(top = 8.dp, bottom = if (hasMessages) 4.dp else 0.dp),
            )

            AnimatedContent(
                targetState = hasMessages,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                transitionSpec = {
                    if (targetState) {
                        (fadeIn() + slideInVertically { it / 10 }) togetherWith
                            (fadeOut() + scaleOut(targetScale = 0.92f))
                    } else {
                        (fadeIn() + scaleIn(initialScale = 0.94f)) togetherWith
                            (fadeOut() + slideOutVertically { it / 10 })
                    }.using(SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> spring() }))
                },
                label = "homeContent",
            ) { conversationVisible ->
                if (conversationVisible) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(9.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp),
                    ) {
                        itemsIndexed(messages, key = { index, _ -> index }) { _, message ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = if (message.isUser) Arrangement.End else Arrangement.Start,
                            ) {
                                ChatBubble(
                                    text = message.text,
                                    isUser = message.isUser,
                                    modifier = Modifier.fillMaxWidth(0.88f),
                                )
                            }
                        }
                        if (isLoading) {
                            item { ThinkingIndicator() }
                        }
                    }
                } else {
                    EmptyAssistantState(state = state, modifier = Modifier.fillMaxSize())
                }
            }

            ChatInputBar(
                input = input,
                onInputChange = onInputChange,
                onMicClick = onMicClick,
                onSendClick = onSendClick,
                state = state,
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .padding(top = 8.dp, bottom = 10.dp),
            )
        }
    }
}

@Composable
private fun AmbientStars(modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val points = listOf(
            .08f to .14f, .19f to .31f, .31f to .09f, .43f to .22f,
            .58f to .12f, .72f to .29f, .88f to .16f, .94f to .42f,
            .13f to .58f, .79f to .62f, .24f to .78f, .66f to .84f,
        )
        points.forEachIndexed { index, point ->
            drawCircle(
                color = Color(0xFFC8B9FF).copy(alpha = if (index % 3 == 0) .16f else .08f),
                radius = if (index % 4 == 0) 1.4.dp.toPx() else .8.dp.toPx(),
                center = Offset(size.width * point.first, size.height * point.second),
            )
        }
    }
}
