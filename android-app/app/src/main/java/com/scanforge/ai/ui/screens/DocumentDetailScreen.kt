package com.scanforge.ai.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.scanforge.ai.rust.DocumentRecord
import com.scanforge.ai.viewmodel.ScanViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DocumentDetailScreen(
    doc: DocumentRecord,
    viewModel: ScanViewModel,
    onBack: () -> Unit
) {
    var titleText by remember(doc.id) { mutableStateOf(doc.title) }
    var categoryText by remember(doc.id) { mutableStateOf(doc.category) }
    var tagsText by remember(doc.id) { mutableStateOf(doc.tags.joinToString(", ")) }
    val bmp = remember(doc.thumbnailPath) { viewModel.loadBitmap(doc.thumbnailPath) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Document Details", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { viewModel.exportDocumentPdf(doc) }) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = "Export PDF")
                    }
                    IconButton(onClick = { viewModel.deleteDocument(doc.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete")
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = doc.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black)
                )
            }

            // Local ML Feedback Card
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            Icons.Default.Psychology,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            "Train Local ML Model (User-Data Fed)",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    OutlinedTextField(
                        value = titleText,
                        onValueChange = { titleText = it },
                        label = { Text("Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = categoryText,
                        onValueChange = { categoryText = it },
                        label = { Text("Category (type any custom category)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tagsText,
                        onValueChange = { tagsText = it },
                        label = { Text("Tags (comma separated)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            val tags = tagsText.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            viewModel.trainLocalMlFeedback(doc.id, categoryText, tags, titleText)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save & Reinforce Local ML")
                    }
                }
            }

            // Extracted Entities
            if (doc.entities.amounts.isNotEmpty() || doc.entities.dates.isNotEmpty() ||
                doc.entities.emails.isNotEmpty() || doc.entities.ids.isNotEmpty()
            ) {
                Card(shape = RoundedCornerShape(16.dp)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("Extracted Entities (Rust)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                        if (doc.entities.amounts.isNotEmpty()) Text("Amounts: ${doc.entities.amounts.joinToString()}")
                        if (doc.entities.dates.isNotEmpty()) Text("Dates: ${doc.entities.dates.joinToString()}")
                        if (doc.entities.emails.isNotEmpty()) Text("Emails: ${doc.entities.emails.joinToString()}")
                        if (doc.entities.ids.isNotEmpty()) Text("IDs: ${doc.entities.ids.joinToString()}")
                    }
                }
            }

            // OCR Text
            Card(shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Extracted OCR Text", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        doc.ocrText.ifBlank { "No text recognized." },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
