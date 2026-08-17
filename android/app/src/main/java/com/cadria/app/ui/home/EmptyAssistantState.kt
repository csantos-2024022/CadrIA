package com.cadria.app.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cadria.app.state.CadrIAState
import com.cadria.app.ui.assistant.AssistantStatus
import com.cadria.app.ui.assistant.CadrIAOrb

@Composable
fun EmptyAssistantState(
    state: CadrIAState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.weight(.72f))
        CadrIAOrb(state = state, size = 208.dp)
        Spacer(Modifier.height(12.dp))
        AssistantStatus(state = state)
        Spacer(Modifier.weight(1f))
    }
}
