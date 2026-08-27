package com.cadria.app.ui.features

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cadria.app.ui.glass.GlassSurface
import com.cadria.app.ui.navigation.AppSection
import com.cadria.app.ui.navigation.SectionGlyph
import com.cadria.app.ui.theme.AccentPurple
import com.cadria.app.ui.theme.BackgroundGradient
import com.cadria.app.ui.theme.TextPrimary
import com.cadria.app.ui.theme.TextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FunctionsScreen() {
    var selectedFeature by remember { mutableStateOf<FeatureHelp?>(null) }
    val groups = remember { FeatureHelpCatalog.features.groupBy(FeatureHelp::category) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().background(BackgroundGradient).statusBarsPadding().navigationBarsPadding(),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Text("Funciones", color = TextPrimary, style = MaterialTheme.typography.headlineLarge)
            Text("Todo lo que puedes pedirle a CadrIA", color = TextSecondary)
            Spacer(Modifier.height(8.dp))
        }
        items(groups.entries.toList(), key = { it.key }) { (category, features) ->
            Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text(category, color = AccentPurple.copy(alpha = .82f), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 6.dp))
                features.forEach { feature ->
                    CapabilityCard(feature = feature, onClick = { selectedFeature = feature })
                }
            }
        }
    }

    selectedFeature?.let { feature ->
        ModalBottomSheet(
            onDismissRequest = { selectedFeature = null },
            containerColor = Color.Transparent,
            scrimColor = Color.Black.copy(alpha = .72f),
            dragHandle = null,
        ) {
            FeatureHelpSheet(feature)
        }
    }
}

@Composable
private fun CapabilityCard(feature: FeatureHelp, onClick: () -> Unit) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Ver comandos de ${feature.title}" }.clickable(onClick = onClick),
        elevation = 9.dp,
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            SectionGlyph(AppSection.FUNCTIONS, Color(0xFFD5B7FF), Modifier.size(25.dp))
            Column(Modifier.padding(start = 14.dp).weight(1f)) {
                Text(feature.title, color = TextPrimary, style = MaterialTheme.typography.titleMedium)
                Text(feature.description, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
            Text("›", color = AccentPurple.copy(alpha = .85f), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun FeatureHelpSheet(feature: FeatureHelp) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
        shape = RoundedCornerShape(topStart = 34.dp, topEnd = 34.dp),
        elevation = 24.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 22.dp, end = 22.dp, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                Modifier.align(Alignment.CenterHorizontally).size(width = 42.dp, height = 4.dp).background(Color.White.copy(alpha = .28f), RoundedCornerShape(50)),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionGlyph(AppSection.FUNCTIONS, Color(0xFFD5B7FF), Modifier.size(30.dp))
                Column(Modifier.padding(start = 14.dp).weight(1f)) {
                    Text(feature.title, color = TextPrimary, style = MaterialTheme.typography.headlineSmall)
                    Text(feature.description, color = TextSecondary, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text("PUEDES DECIR", color = AccentPurple.copy(alpha = .9f), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            feature.examples.forEach { example ->
                Text(
                    text = "“$example”",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = .055f), RoundedCornerShape(16.dp)).padding(horizontal = 15.dp, vertical = 12.dp),
                )
            }
            feature.note?.let { note ->
                Text(note, color = TextSecondary, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
