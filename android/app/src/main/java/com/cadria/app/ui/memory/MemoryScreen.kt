package com.cadria.app.ui.memory

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cadria.app.memory.MemoryManagementController
import com.cadria.app.ui.controls.MemoryControlPanel
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@Composable
fun MemoryScreen(controller: MemoryManagementController) {
    Column(
        modifier = Modifier.fillMaxSize().background(BackgroundGradient).statusBarsPadding().navigationBarsPadding()
            .verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 104.dp),
    ) {
        Text("Memoria", color = TextPrimary, style = MaterialTheme.typography.headlineLarge)
        Text("Lo que CadrIA recuerda para ayudarte", color = TextSecondary)
        Spacer(Modifier.height(20.dp))
        MemoryControlPanel(controller = controller, showHeader = false)
    }
}
