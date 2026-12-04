package com.scanforge.ai.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scanforge.ai.viewmodel.LibraryUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MlInsightsScreen(
    state: LibraryUiState,
    onBack: () -> Unit
) {
    val totalDocs = state.stats.totalDocs.coerceAtLeast(1)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Local ML & Rust Engine") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricCard("Indexed Documents", "${state.stats.totalDocs}")
            MetricCard("Inverted Index Vocabulary", "${state.stats.totalTerms} unique terms")
            MetricCard("Last Hybrid Search Latency", "${state.searchLatencyUs} μs")
            MetricCard("User-Data ML Training Samples", "${state.stats.totalTrainedDocs} docs")
            MetricCard("Explicit User Feedback Updates", "${state.stats.userFeedbackCount} corrections")

            Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Learned Category Distribution",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    if (state.stats.categories.isEmpty()) {
                        Text(
                            "Scan or import documents to train your on-device ML model.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        state.stats.categories.forEach { pair ->
                            val name = pair.getOrNull(0)?.toString()?.trim('"') ?: "General"
                            val count = pair.getOrNull(1)?.toString()?.toIntOrNull() ?: 0
                            val targetRatio = (count.toFloat() / totalDocs.toFloat()).coerceIn(0.05f, 1f)
                            val animRatio by animateFloatAsState(
                                targetValue = targetRatio,
                                animationSpec = tween(600),
                                label = "CategoryBar_$name"
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(name)
                                    Text("$count docs", color = MaterialTheme.colorScheme.primary)
                                }
                                LinearProgressIndicator(
                                    progress = { animRatio },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MetricCard(label: String, value: String) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        }
    }
}
