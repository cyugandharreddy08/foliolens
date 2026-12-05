package com.scanforge.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scanforge.ai.rust.DocumentRecord
import com.scanforge.ai.rust.SearchHit
import com.scanforge.ai.rust.SortOrder
import com.scanforge.ai.ui.theme.FolioBrushes
import com.scanforge.ai.ui.theme.FolioColors
import com.scanforge.ai.viewmodel.LibraryUiState
import com.scanforge.ai.viewmodel.ScanViewModel
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: LibraryUiState,
    viewModel: ScanViewModel,
    onOpenScanner: () -> Unit,
    onOpenInsights: () -> Unit,
    onImportGallery: () -> Unit,
    onOpenDoc: (DocumentRecord) -> Unit
) {
    val categoryCounts = remember(state.stats.categories) {
        state.stats.categories.mapNotNull { pair ->
            val name = pair.getOrNull(0)?.toString()?.trim('"') ?: return@mapNotNull null
            val count = pair.getOrNull(1)?.toString()?.toIntOrNull() ?: 0
            name to count
        }
    }
    val countMap = remember(categoryCounts, state.totalIndexed) {
        buildMap {
            put("All", state.totalIndexed)
            categoryCounts.forEach { (name, count) -> put(name, count) }
        }
    }
    val allCategories = remember(categoryCounts) {
        (listOf("All") + categoryCounts.map { it.first }).distinct()
    }

    val pulseTransition = rememberInfiniteTransition(label = "PulseDot")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "PulseAlpha"
    )

    var isSearchFocused by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(FolioColors.ObsidianBg)
    ) {
        // Subtle atmospheric aurora glow behind header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            FolioColors.CyberMint.copy(alpha = 0.10f),
                            FolioColors.ElectricAzure.copy(alpha = 0.06f),
                            FolioColors.AuroraViolet.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        center = Offset(220f, 80f),
                        radius = 700f
                    )
                )
        )

        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = FolioColors.ObsidianBg.copy(alpha = 0.92f)
                    ),
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FolioPrismEmblem(modifier = Modifier.size(40.dp))
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    "FolioLens",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = FolioColors.TextPrimary
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(6.dp)
                                            .alpha(pulseAlpha)
                                            .clip(CircleShape)
                                            .background(FolioColors.CyberMint)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        "Rust Engine • ${state.totalIndexed} docs • ${state.searchLatencyUs} μs",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = FolioColors.CyberMint.copy(alpha = 0.9f)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        GlassIconButton(
                            onClick = onImportGallery,
                            contentDescription = "Import Image",
                            icon = Icons.Default.PhotoLibrary,
                            tint = FolioColors.TextPrimary
                        )
                        Spacer(Modifier.width(6.dp))
                        GlassIconButton(
                            onClick = { viewModel.runQuickSampleScan() },
                            contentDescription = "Quick Sample Scan",
                            icon = Icons.Default.AutoAwesome,
                            tint = FolioColors.CyberMint
                        )
                        Spacer(Modifier.width(6.dp))
                        GlassIconButton(
                            onClick = onOpenInsights,
                            contentDescription = "Local ML Insights",
                            icon = Icons.Default.Psychology,
                            tint = FolioColors.ElectricAzure
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                )
            },
            floatingActionButton = {
                Surface(
                    onClick = onOpenScanner,
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Transparent,
                    shadowElevation = 12.dp,
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier
                            .background(FolioBrushes.MintAzure)
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.DocumentScanner,
                            contentDescription = null,
                            tint = FolioColors.ObsidianBg,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Scan",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = FolioColors.ObsidianBg
                        )
                    }
                }
            }
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp)
            ) {
                AnimatedVisibility(
                    visible = state.statusBanner != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    state.statusBanner?.let { banner ->
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(FolioColors.ObsidianCard)
                                .border(
                                    1.dp,
                                    FolioBrushes.MintAzure,
                                    RoundedCornerShape(14.dp)
                                )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(FolioColors.CyberMint)
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        banner,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = FolioColors.TextPrimary
                                    )
                                }
                                IconButton(
                                    onClick = { viewModel.clearBanner() },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Dismiss",
                                        tint = FolioColors.TextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Sleek Glassmorphic Search Pill
                val searchBorderBrush = if (isSearchFocused || state.query.isNotEmpty()) {
                    FolioBrushes.AuroraSpectrum
                } else {
                    FolioBrushes.SubtleAuroraBorder
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(FolioColors.ObsidianCard.copy(alpha = 0.88f))
                        .border(1.dp, searchBorderBrush, RoundedCornerShape(22.dp))
                ) {
                    TextField(
                        value = state.query,
                        onValueChange = { viewModel.updateQuery(it) },
                        placeholder = {
                            Text(
                                "Hybrid semantic + fuzzy search...",
                                color = FolioColors.TextMuted,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = if (isSearchFocused) FolioColors.CyberMint else FolioColors.ElectricAzure
                            )
                        },
                        trailingIcon = {
                            if (state.query.isNotEmpty()) {
                                IconButton(onClick = { viewModel.updateQuery("") }) {
                                    Icon(
                                        Icons.Default.Clear,
                                        contentDescription = "Clear",
                                        tint = FolioColors.TextSecondary
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = FolioColors.TextPrimary,
                            unfocusedTextColor = FolioColors.TextPrimary,
                            cursorColor = FolioColors.CyberMint
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { isSearchFocused = it.isFocused }
                    )
                }

                Spacer(Modifier.height(12.dp))

                // Dynamic Category Chips with Count & Dot Styling
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allCategories.forEach { cat ->
                        val isSelected = state.selectedCategory == cat
                        val count = countMap[cat]
                        CategoryPillChip(
                            label = cat,
                            count = count,
                            selected = isSelected,
                            dotColor = categoryDotColor(cat),
                            onClick = { viewModel.selectCategory(cat) }
                        )
                    }
                }

                Spacer(Modifier.height(8.dp))

                // Sleek Sort Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Sort,
                        contentDescription = "Sort",
                        tint = FolioColors.TextMuted,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(2.dp))
                    SortOrder.entries.forEach { order ->
                        val isSelected = state.sortOrder == order
                        val bgColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                FolioColors.ElectricAzure.copy(alpha = 0.16f)
                            } else {
                                FolioColors.ObsidianSurface.copy(alpha = 0.7f)
                            },
                            label = "SortBg"
                        )
                        val borderColor by animateColorAsState(
                            targetValue = if (isSelected) {
                                FolioColors.ElectricAzure.copy(alpha = 0.65f)
                            } else {
                                FolioColors.GlassBorder
                            },
                            label = "SortBorder"
                        )
                        Surface(
                            onClick = { viewModel.selectSortOrder(order) },
                            shape = RoundedCornerShape(50),
                            color = bgColor,
                            border = BorderStroke(1.dp, borderColor)
                        ) {
                            Text(
                                order.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = if (isSelected) FolioColors.ElectricAzure else FolioColors.TextSecondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                AnimatedVisibility(visible = state.isProcessing) {
                    Column {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = FolioColors.CyberMint,
                            trackColor = FolioColors.ObsidianCard
                        )
                        Spacer(Modifier.height(10.dp))
                    }
                }

                if (state.hits.isEmpty()) {
                    EmptyLibraryState(
                        onRunSampleScan = { viewModel.runQuickSampleScan() },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(bottom = 96.dp)
                    ) {
                        items(state.hits, key = { it.doc.id }) { hit ->
                            DocumentCard(
                                hit = hit,
                                viewModel = viewModel,
                                modifier = Modifier.animateItem(),
                                onClick = { onOpenDoc(hit.doc) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FolioPrismEmblem(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(FolioColors.ObsidianCard)
            .border(1.2.dp, FolioBrushes.AuroraSpectrum, RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(7.dp)) {
            val w = size.width
            val h = size.height
            val cx = w / 2f
            val cy = h / 2f

            // Glass folio outline
            val folioPath = Path().apply {
                moveTo(w * 0.18f, h * 0.14f)
                lineTo(w * 0.68f, h * 0.14f)
                lineTo(w * 0.86f, h * 0.32f)
                lineTo(w * 0.86f, h * 0.88f)
                lineTo(w * 0.18f, h * 0.88f)
                close()
            }
            drawPath(
                path = folioPath,
                brush = Brush.linearGradient(
                    listOf(
                        FolioColors.CyberMint.copy(alpha = 0.25f),
                        FolioColors.AuroraViolet.copy(alpha = 0.20f)
                    )
                )
            )
            drawPath(
                path = folioPath,
                brush = FolioBrushes.AuroraSpectrum,
                style = Stroke(width = 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Central prism diamond
            val prism = Path().apply {
                moveTo(cx, cy - h * 0.18f)
                lineTo(cx + w * 0.18f, cy + h * 0.04f)
                lineTo(cx, cy + h * 0.24f)
                lineTo(cx - w * 0.18f, cy + h * 0.04f)
                close()
            }
            drawPath(
                path = prism,
                brush = FolioBrushes.MintAzure,
                style = Stroke(width = 2.2f, join = StrokeJoin.Round)
            )

            // Laser scan refraction line
            drawLine(
                brush = FolioBrushes.AuroraSpectrum,
                start = Offset(w * 0.08f, cy + h * 0.04f),
                end = Offset(w * 0.92f, cy + h * 0.04f),
                strokeWidth = 2.2f,
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun GlassIconButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = FolioColors.ObsidianCard.copy(alpha = 0.85f),
        border = BorderStroke(1.dp, FolioColors.GlassBorderBright.copy(alpha = 0.6f)),
        modifier = Modifier.size(38.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
private fun CategoryPillChip(
    label: String,
    count: Int?,
    selected: Boolean,
    dotColor: Color,
    onClick: () -> Unit
) {
    val containerColor by animateColorAsState(
        targetValue = if (selected) {
            FolioColors.CyberMint.copy(alpha = 0.14f)
        } else {
            FolioColors.ObsidianCard.copy(alpha = 0.78f)
        },
        label = "ChipBg"
    )
    val textColor by animateColorAsState(
        targetValue = if (selected) FolioColors.TextPrimary else FolioColors.TextSecondary,
        label = "ChipText"
    )
    val borderBrush = if (selected) {
        FolioBrushes.MintAzure
    } else {
        Brush.linearGradient(listOf(FolioColors.GlassBorderBright, FolioColors.GlassBorder))
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(containerColor)
            .border(1.dp, borderBrush, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (selected) FolioColors.CyberMint else dotColor.copy(alpha = 0.75f))
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1
        )
        if (count != null) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(
                        if (selected) {
                            FolioColors.CyberMint.copy(alpha = 0.20f)
                        } else {
                            FolioColors.ObsidianCardElevated
                        }
                    )
                    .padding(horizontal = 6.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "$count",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 10.sp,
                    color = if (selected) FolioColors.CyberMint else FolioColors.TextMuted
                )
            }
        }
    }
}

@Composable
private fun EmptyLibraryState(
    onRunSampleScan: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(horizontal = 24.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(FolioBrushes.GlassCardFill)
                    .border(1.dp, FolioBrushes.SubtleAuroraBorder, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.DocumentScanner,
                    contentDescription = null,
                    modifier = Modifier.size(38.dp),
                    tint = FolioColors.CyberMint
                )
            }
            Spacer(Modifier.height(18.dp))
            Text(
                "No scanned documents yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = FolioColors.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Tap Scan, Import, or the Sparkle icon to run a Rust-accelerated sample scan.",
                style = MaterialTheme.typography.bodySmall,
                color = FolioColors.TextSecondary
            )
            Spacer(Modifier.height(20.dp))
            Surface(
                onClick = onRunSampleScan,
                shape = RoundedCornerShape(16.dp),
                color = FolioColors.ObsidianCard,
                border = BorderStroke(1.dp, FolioBrushes.MintAzure)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.AutoAwesome,
                        contentDescription = null,
                        tint = FolioColors.CyberMint,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Generate & Index Sample Scan",
                        style = MaterialTheme.typography.labelLarge,
                        color = FolioColors.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun DocumentCard(
    hit: SearchHit,
    viewModel: ScanViewModel,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val doc = hit.doc
    val bmp = remember(doc.thumbnailPath) { viewModel.loadBitmap(doc.thumbnailPath) }
    val dateStr = remember(doc.createdAtMs) {
        SimpleDateFormat("MMM dd, HH:mm", Locale.getDefault()).format(Date(doc.createdAtMs))
    }
    val dotColor = remember(doc.category) { categoryDotColor(doc.category) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(FolioBrushes.GlassCardFill)
            .border(1.dp, FolioBrushes.SubtleAuroraBorder, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Thumbnail with Page-Count Overlay Pill
            Box(
                modifier = Modifier
                    .size(width = 68.dp, height = 90.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(FolioColors.ObsidianBg)
                    .border(1.dp, FolioColors.GlassBorderBright.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = doc.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Default.Description,
                        contentDescription = null,
                        tint = FolioColors.TextMuted,
                        modifier = Modifier.size(28.dp)
                    )
                }

                // Page-count glass badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(FolioColors.ObsidianBg.copy(alpha = 0.84f))
                        .border(0.8.dp, FolioColors.ElectricAzure.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text(
                        "${doc.pageCount}p",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = FolioColors.ElectricAzure
                    )
                }
            }

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = FolioColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(Modifier.height(5.dp))

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Category + ML Confidence Pill
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(dotColor.copy(alpha = 0.14f))
                            .border(0.8.dp, dotColor.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                        Text(
                            "${doc.category} ${(doc.categoryConfidence * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = FolioColors.TextPrimary
                        )
                    }

                    Text(
                        dateStr,
                        style = MaterialTheme.typography.labelSmall,
                        color = FolioColors.TextMuted
                    )
                }

                if (hit.matchSnippet.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        hit.matchSnippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = FolioColors.TextSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val hasEntities = doc.entities.amounts.isNotEmpty() ||
                    doc.entities.dates.isNotEmpty() ||
                    doc.tags.isNotEmpty()
                if (hasEntities) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        doc.entities.amounts.take(2).forEach { amt ->
                            EntityBadgeChip(
                                text = amt,
                                accent = FolioColors.CyberMint
                            )
                        }
                        doc.entities.dates.take(1).forEach { dt ->
                            EntityBadgeChip(
                                text = dt,
                                accent = FolioColors.ElectricAzure
                            )
                        }
                        doc.tags.take(3).forEach { tag ->
                            EntityBadgeChip(
                                text = "#$tag",
                                accent = FolioColors.AuroraViolet
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EntityBadgeChip(text: String, accent: Color) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(accent.copy(alpha = 0.12f))
            .border(0.8.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
            .padding(horizontal = 7.dp, vertical = 3.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = accent.copy(alpha = 0.95f),
            maxLines = 1
        )
    }
}

private fun categoryDotColor(category: String): Color {
    if (category.equals("All", ignoreCase = true)) return FolioColors.CyberMint
    val palette = listOf(
        FolioColors.CyberMint,
        FolioColors.ElectricAzure,
        FolioColors.AuroraViolet
    )
    return palette[abs(category.hashCode()) % palette.size]
}
