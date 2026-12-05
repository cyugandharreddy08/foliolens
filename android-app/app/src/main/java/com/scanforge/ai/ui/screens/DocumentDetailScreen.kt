package com.scanforge.ai.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.scanforge.ai.rust.DocumentRecord
import com.scanforge.ai.viewmodel.ScanViewModel

private val ObsidianCanvas = Color(0xFF070B12)
private val ObsidianCard = Color(0xFF0F172A)
private val ObsidianElevated = Color(0xFF162033)
private val CyberMint = Color(0xFF00F5D4)
private val ElectricAzure = Color(0xFF38BDF8)
private val AuroraViolet = Color(0xFFA855F7)
private val TextPrimary = Color(0xFFF8FAFC)
private val TextMuted = Color(0xFF94A3B8)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DocumentDetailScreen(
    doc: DocumentRecord,
    viewModel: ScanViewModel,
    onBack: () -> Unit
) {
    var titleText by remember(doc.id) { mutableStateOf(doc.title) }
    var categoryText by remember(doc.id) { mutableStateOf(doc.category) }
    var tagsText by remember(doc.id) { mutableStateOf(doc.tags.joinToString(", ")) }

    val pagePaths = remember(doc.id, doc.pagePaths, doc.thumbnailPath) {
        if (doc.pagePaths.isNotEmpty()) doc.pagePaths
        else if (doc.thumbnailPath.isNotBlank()) listOf(doc.thumbnailPath)
        else emptyList()
    }
    var selectedPageIdx by remember(doc.id) { mutableIntStateOf(0) }
    val safePageIdx = selectedPageIdx.coerceIn(0, (pagePaths.size - 1).coerceAtLeast(0))
    val activePath = pagePaths.getOrNull(safePageIdx) ?: doc.thumbnailPath
    val bmp = remember(activePath) { viewModel.loadBitmap(activePath) }

    val clipboardManager = LocalClipboardManager.current
    var copiedOcr by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(doc.id) { visible = true }

    val glassBorderBrush = Brush.linearGradient(
        listOf(
            CyberMint.copy(alpha = 0.35f),
            ElectricAzure.copy(alpha = 0.22f),
            Color.White.copy(alpha = 0.08f)
        )
    )

    Scaffold(
        containerColor = ObsidianCanvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ObsidianCanvas.copy(alpha = 0.92f),
                    titleContentColor = TextPrimary
                ),
                title = {
                    Column {
                        Text(
                            doc.title.ifBlank { "Document Details" },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = TextPrimary
                        )
                        Text(
                            "${doc.category} • ${doc.pageCount.coerceAtLeast(1)} page${if (doc.pageCount > 1) "s" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = CyberMint
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = TextPrimary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.exportDocumentPdf(doc) }) {
                        Icon(
                            Icons.Default.PictureAsPdf,
                            contentDescription = "Export PDF",
                            tint = CyberMint
                        )
                    }
                    IconButton(onClick = { viewModel.deleteDocument(doc.id) }) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = Color(0xFFFB7185)
                        )
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            ObsidianCanvas,
                            Color(0xFF0A1220),
                            ObsidianCanvas
                        )
                    )
                )
                .padding(padding)
        ) {
            AnimatedVisibility(
                visible = visible,
                enter = fadeIn(tween(260)) + slideInVertically(
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    initialOffsetY = { it / 18 }
                )
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Document Page Preview Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ObsidianCard.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, glassBorderBrush),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(330.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Color(0xFF04070C)),
                                contentAlignment = Alignment.Center
                            ) {
                                Crossfade(
                                    targetState = bmp,
                                    animationSpec = tween(220),
                                    label = "DetailPageCrossfade"
                                ) { pageBmp ->
                                    if (pageBmp != null) {
                                        Image(
                                            bitmap = pageBmp.asImageBitmap(),
                                            contentDescription = doc.title,
                                            contentScale = ContentScale.Fit,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = TextMuted,
                                            modifier = Modifier.size(48.dp)
                                        )
                                    }
                                }

                                if (pagePaths.isNotEmpty()) {
                                    Surface(
                                        shape = CircleShape,
                                        color = ObsidianCanvas.copy(alpha = 0.82f),
                                        border = BorderStroke(1.dp, CyberMint.copy(alpha = 0.45f)),
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(10.dp)
                                    ) {
                                        Text(
                                            text = "P${safePageIdx + 1} / ${pagePaths.size}",
                                            color = CyberMint,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }

                            if (pagePaths.size > 1) {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    itemsIndexed(pagePaths) { idx, path ->
                                        val isSelected = idx == safePageIdx
                                        val thumbBmp = remember(path) { viewModel.loadBitmap(path) }
                                        Box(
                                            modifier = Modifier
                                                .size(width = 54.dp, height = 72.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(ObsidianElevated)
                                                .border(
                                                    width = if (isSelected) 2.dp else 1.dp,
                                                    color = if (isSelected) CyberMint else Color.White.copy(alpha = 0.14f),
                                                    shape = RoundedCornerShape(10.dp)
                                                )
                                                .clickable { selectedPageIdx = idx }
                                        ) {
                                            if (thumbBmp != null) {
                                                Image(
                                                    bitmap = thumbBmp.asImageBitmap(),
                                                    contentDescription = "Page ${idx + 1}",
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .fillMaxWidth()
                                                    .background(ObsidianCanvas.copy(alpha = 0.78f))
                                                    .padding(vertical = 2.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    "P${idx + 1}",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = if (isSelected) CyberMint else TextPrimary
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            // Quick metadata pills
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                MetadataPill(
                                    label = doc.category,
                                    accent = CyberMint,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (doc.categoryConfidence > 0f) {
                                    MetadataPill(
                                        label = "${(doc.categoryConfidence * 100).toInt()}% conf",
                                        accent = ElectricAzure
                                    )
                                }
                                if (doc.sizeBytes > 0L) {
                                    val kb = (doc.sizeBytes / 1024L).coerceAtLeast(1L)
                                    val sizeStr = if (kb >= 1024L) "${"%.1f".format(kb / 1024f)} MB" else "$kb KB"
                                    MetadataPill(label = sizeStr, accent = AuroraViolet)
                                }
                            }
                        }
                    }

                    // Local ML Feedback Card
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ObsidianCard.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, glassBorderBrush),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(
                                            Brush.linearGradient(
                                                listOf(CyberMint.copy(alpha = 0.2f), ElectricAzure.copy(alpha = 0.2f))
                                            )
                                        )
                                        .border(1.dp, CyberMint.copy(alpha = 0.4f), RoundedCornerShape(10.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Default.Psychology,
                                        contentDescription = null,
                                        tint = CyberMint,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        "Train Local ML Model",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                    Text(
                                        "User-data fed • Instant Rust engine reinforcement",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextMuted
                                    )
                                }
                            }

                            val fieldColors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CyberMint,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                                focusedLabelColor = CyberMint,
                                unfocusedLabelColor = TextMuted,
                                focusedTextColor = TextPrimary,
                                unfocusedTextColor = TextPrimary,
                                cursorColor = CyberMint,
                                focusedContainerColor = ObsidianCanvas.copy(alpha = 0.55f),
                                unfocusedContainerColor = ObsidianCanvas.copy(alpha = 0.4f)
                            )

                            OutlinedTextField(
                                value = titleText,
                                onValueChange = { titleText = it },
                                label = { Text("Title") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = categoryText,
                                onValueChange = { categoryText = it },
                                label = { Text("Category (type any custom category)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = tagsText,
                                onValueChange = { tagsText = it },
                                label = { Text("Tags (comma separated)") },
                                singleLine = true,
                                leadingIcon = {
                                    Icon(Icons.Default.Tag, contentDescription = null, tint = ElectricAzure)
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            Button(
                                onClick = {
                                    val tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                                    viewModel.trainLocalMlFeedback(doc.id, categoryText, tags, titleText)
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = ObsidianCanvas
                                ),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Brush.horizontalGradient(listOf(CyberMint, ElectricAzure)))
                            ) {
                                Text(
                                    "Save & Reinforce Local ML",
                                    fontWeight = FontWeight.Bold,
                                    color = ObsidianCanvas
                                )
                            }
                        }
                    }

                    // Extracted Entities
                    if (doc.entities.amounts.isNotEmpty() || doc.entities.dates.isNotEmpty() ||
                        doc.entities.emails.isNotEmpty() || doc.entities.ids.isNotEmpty() ||
                        doc.entities.phones.isNotEmpty()
                    ) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = ObsidianCard.copy(alpha = 0.82f),
                            border = BorderStroke(1.dp, glassBorderBrush),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    "Extracted Entities (Rust)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                EntityGroup("Amounts", doc.entities.amounts, CyberMint)
                                EntityGroup("Dates", doc.entities.dates, ElectricAzure)
                                EntityGroup("Emails", doc.entities.emails, AuroraViolet)
                                EntityGroup("IDs", doc.entities.ids, Color(0xFFFBBF24))
                                EntityGroup("Phones", doc.entities.phones, Color(0xFF34D399))
                            }
                        }
                    }

                    // OCR Text
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ObsidianCard.copy(alpha = 0.82f),
                        border = BorderStroke(1.dp, glassBorderBrush),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Extracted OCR Text",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = TextPrimary
                                )
                                if (doc.ocrText.isNotBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = ObsidianElevated,
                                        border = BorderStroke(
                                            1.dp,
                                            (if (copiedOcr) CyberMint else ElectricAzure).copy(alpha = 0.4f)
                                        ),
                                        modifier = Modifier.clickable {
                                            clipboardManager.setText(AnnotatedString(doc.ocrText))
                                            copiedOcr = true
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.ContentCopy,
                                                contentDescription = "Copy OCR",
                                                tint = if (copiedOcr) CyberMint else ElectricAzure,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                if (copiedOcr) "Copied" else "Copy",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (copiedOcr) CyberMint else ElectricAzure
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                doc.ocrText.ifBlank { "No text recognized." },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                                lineHeight = 19.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun MetadataPill(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Text(
            text = label,
            color = accent,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EntityGroup(
    label: String,
    values: List<String>,
    accent: Color
) {
    if (values.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted,
            fontWeight = FontWeight.Medium
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            values.forEach { value ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.11f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.32f))
                ) {
                    Text(
                        text = value,
                        color = TextPrimary,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}
