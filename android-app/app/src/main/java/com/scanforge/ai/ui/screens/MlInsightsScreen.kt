package com.scanforge.ai.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ModelTraining
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scanforge.ai.ui.theme.FolioBrushes
import com.scanforge.ai.ui.theme.FolioColors
import com.scanforge.ai.viewmodel.LibraryUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MlInsightsScreen(
    state: LibraryUiState,
    onBack: () -> Unit
) {
    val totalDocs = state.stats.totalDocs.coerceAtLeast(1)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FolioColors.ObsidianBg)
    ) {
        // Subtle radial aurora wash
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FolioColors.ElectricAzure.copy(alpha = 0.11f),
                            FolioColors.AuroraViolet.copy(alpha = 0.07f),
                            Color.Transparent
                        ),
                        center = Offset(520f, 60f),
                        radius = 650f
                    )
                )
        )

        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent
                    ),
                    title = {
                        Column {
                            Text(
                                "Local ML & Rust Engine",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = FolioColors.TextPrimary
                            )
                            Text(
                                "ON-DEVICE • ZERO CLOUD",
                                style = MaterialTheme.typography.labelSmall,
                                color = FolioColors.CyberMint,
                                letterSpacing = 0.8.sp
                            )
                        }
                    },
                    navigationIcon = {
                        Surface(
                            onClick = onBack,
                            shape = RoundedCornerShape(12.dp),
                            color = FolioColors.ObsidianCard.copy(alpha = 0.85f),
                            border = BorderStroke(1.dp, FolioColors.GlassBorderBright.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .padding(start = 8.dp, end = 4.dp)
                                .size(38.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "Back",
                                    tint = FolioColors.TextPrimary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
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
                // Hero 2x2 Bento Telemetry Grid
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryTile(
                        label = "Indexed Docs",
                        value = "${state.stats.totalDocs}",
                        icon = Icons.Default.Description,
                        accent = FolioColors.CyberMint,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryTile(
                        label = "Search Latency",
                        value = "${state.searchLatencyUs} μs",
                        icon = Icons.Default.Bolt,
                        accent = FolioColors.ElectricAzure,
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    TelemetryTile(
                        label = "Index Vocabulary",
                        value = "${state.stats.totalTerms}",
                        subtitle = "unique terms",
                        icon = Icons.Default.Psychology,
                        accent = FolioColors.AuroraViolet,
                        modifier = Modifier.weight(1f)
                    )
                    TelemetryTile(
                        label = "ML Training",
                        value = "${state.stats.totalTrainedDocs}",
                        subtitle = "samples",
                        icon = Icons.Default.ModelTraining,
                        accent = FolioColors.CyberMint,
                        modifier = Modifier.weight(1f)
                    )
                }

                // Explicit User Feedback Banner Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(FolioBrushes.GlassCardFill)
                        .border(1.dp, FolioBrushes.SubtleAuroraBorder, RoundedCornerShape(18.dp))
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(FolioColors.ElectricAzure.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = FolioColors.ElectricAzure,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    "Explicit User Feedback Updates",
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = FolioColors.TextPrimary
                                )
                                Text(
                                    "On-device classifier refinements",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = FolioColors.TextSecondary
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(FolioColors.CyberMint.copy(alpha = 0.14f))
                                .border(0.8.dp, FolioColors.CyberMint.copy(alpha = 0.45f), RoundedCornerShape(50))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "${state.stats.userFeedbackCount} edits",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = FolioColors.CyberMint
                            )
                        }
                    }
                }

                // Learned Category Distribution Card
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(FolioBrushes.GlassCardFill)
                        .border(1.dp, FolioBrushes.SubtleAuroraBorder, RoundedCornerShape(20.dp))
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Learned Category Distribution",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = FolioColors.TextPrimary
                            )
                            Text(
                                "${state.stats.categories.size} clusters",
                                style = MaterialTheme.typography.labelSmall,
                                color = FolioColors.ElectricAzure
                            )
                        }

                        if (state.stats.categories.isEmpty()) {
                            Text(
                                "Scan or import documents to train your on-device ML model.",
                                style = MaterialTheme.typography.bodySmall,
                                color = FolioColors.TextSecondary
                            )
                        } else {
                            state.stats.categories.forEachIndexed { idx, pair ->
                                val name = pair.getOrNull(0)?.toString()?.trim('"') ?: "General"
                                val count = pair.getOrNull(1)?.toString()?.toIntOrNull() ?: 0
                                val targetRatio = (count.toFloat() / totalDocs.toFloat()).coerceIn(0.06f, 1f)
                                val animRatio by animateFloatAsState(
                                    targetValue = targetRatio,
                                    animationSpec = tween(700, easing = FastOutSlowInEasing),
                                    label = "CategoryBar_$name"
                                )
                                val pct = ((count.toFloat() / totalDocs.toFloat()) * 100).toInt()
                                val barAccent = when (idx % 3) {
                                    0 -> FolioColors.CyberMint
                                    1 -> FolioColors.ElectricAzure
                                    else -> FolioColors.AuroraViolet
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(barAccent)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                name,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = FolioColors.TextPrimary
                                            )
                                        }
                                        Text(
                                            "$count docs • $pct%",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = barAccent
                                        )
                                    }

                                    // Gradient Progress Track
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(7.dp)
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(FolioColors.ObsidianBg)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(animRatio)
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(4.dp))
                                                .background(
                                                    Brush.horizontalGradient(
                                                        listOf(barAccent, FolioColors.ElectricAzure)
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TelemetryTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    subtitle: String? = null
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(FolioBrushes.GlassCardFill)
            .border(1.dp, FolioBrushes.SubtleAuroraBorder, RoundedCornerShape(18.dp))
            .padding(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    color = FolioColors.TextSecondary
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(accent.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    color = FolioColors.TextPrimary
                )
                if (subtitle != null) {
                    Spacer(Modifier.width(6.dp))
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
            }
        }
    }
}
