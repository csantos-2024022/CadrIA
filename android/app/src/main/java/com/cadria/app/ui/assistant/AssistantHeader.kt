package com.cadria.app.ui.assistant

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun AssistantHeader(
    onControlsClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {

        Column {
            Text(
                text = "CadrIA",
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary
            )

            Text(
                text = "Personal AI Assistant",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        // Botón temporal sin depender de Material Icons Extended.
        // Después lo convertiremos en un control Liquid Glass real.
        Text(
            text = "☰",
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onControlsClick)
        )
    }
}