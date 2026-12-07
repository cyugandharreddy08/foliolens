package com.scanforge.ai.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.scanforge.ai.ocr.OcrAndPdfHelper
import com.scanforge.ai.rust.FilterMode
import com.scanforge.ai.ui.components.GlassSurface
import com.scanforge.ai.ui.theme.FolioBrushes
import com.scanforge.ai.viewmodel.PendingScan
import com.scanforge.ai.viewmodel.ScanViewModel
import kotlin.math.hypot

private val ScanCanvas = Color(0xFF070B12)
private val ScanCard = Color(0xFF0F172A)
private val ScanElevated = Color(0xFF162033)
private val ScanMint = Color(0xFF00F5D4)
private val ScanAzure = Color(0xFF38BDF8)
private val ScanTextPrimary = Color(0xFFF8FAFC)
private val ScanTextMuted = Color(0xFF94A3B8)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScannerScreen(
    pendingScan: PendingScan?,
    isProcessing: Boolean,
    viewModel: ScanViewModel,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val pendingPages by viewModel.pendingPages.collectAsState()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var customTitle by remember { mutableStateOf("") }

    val glassBorder = Brush.linearGradient(
        listOf(
            ScanMint.copy(alpha = 0.36f),
            ScanAzure.copy(alpha = 0.24f),
            Color.White.copy(alpha = 0.08f)
        )
    )

    Scaffold(
        containerColor = ScanCanvas,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = ScanCanvas.copy(alpha = 0.92f),
                    titleContentColor = ScanTextPrimary
                ),
                title = {
                    Column {
                        Text(
                            text = when {
                                pendingScan == null -> "FolioLens Scanner"
                                !pendingScan.isCornersConfirmed -> "Adjust 4 Corners"
                                else -> "Enhance & Review"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = ScanTextPrimary
                        )
                        val subtitle = when {
                            pendingScan == null && pendingPages.isNotEmpty() ->
                                "Scanning Page ${pendingPages.size + 1} • ${pendingPages.size} page${if (pendingPages.size > 1) "s" else ""} in PDF"
                            pendingScan == null ->
                                "Align document within the cyber-mint frame"
                            !pendingScan.isCornersConfirmed ->
                                "Page ${pendingPages.size + 1} • Drag glowing corners"
                            else ->
                                "${pendingPages.size + 1} page${if (pendingPages.isNotEmpty()) "s" else ""} in PDF session"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = ScanMint
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.discardPdfSession()
                        onClose()
                    }) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = ScanTextPrimary
                        )
                    }
                },
                actions = {
                    if (pendingScan == null && pendingPages.isNotEmpty()) {
                        Surface(
                            shape = CircleShape,
                            color = ScanMint.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ScanMint.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .padding(end = 10.dp)
                                .clickable {
                                    viewModel.commitMultiPagePdf(customTitle) {
                                        onClose()
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Default.PictureAsPdf,
                                    contentDescription = null,
                                    tint = ScanMint,
                                    modifier = Modifier.size(15.dp)
                                )
                                Text(
                                    text = "Save (${pendingPages.size})",
                                    color = ScanMint,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(ScanCanvas)
                .padding(padding)
        ) {
            if (pendingScan != null && !pendingScan.isCornersConfirmed) {
                // Step 1: Interactive 4-Corner Adjustment on Raw Photo
                Column(modifier = Modifier.fillMaxSize()) {
                    CornerAdjusterView(
                        bitmap = pendingScan.rawBitmap,
                        quad = pendingScan.detectedQuad,
                        onCornerMoved = { idx, nx, ny -> viewModel.updateCorner(idx, nx, ny) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Color(0xFF04070C))
                    )
                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = ScanCard.copy(alpha = 0.92f),
                        border = BorderStroke(1.dp, glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "Drag the 4 glowing corners to align with the document edges, then tap Enhance Page.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ScanTextMuted
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.reDetectCorners() },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, ScanAzure.copy(alpha = 0.45f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ScanAzure),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Default.CropFree, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Auto Detect", fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = { viewModel.confirmCornersAndEnhance() },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = ScanCanvas
                                    ),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brush.horizontalGradient(listOf(ScanMint, ScanAzure)))
                                ) {
                                    Icon(Icons.Default.Check, contentDescription = null, tint = ScanCanvas, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Enhance Page", fontWeight = FontWeight.Bold, color = ScanCanvas)
                                }
                            }
                        }
                    }
                }
            } else if (pendingScan != null && pendingScan.previewBitmap != null) {
                // Step 2: Filter, Multi-Page Filmstrip & Save PDF Review
                val totalPages = pendingPages.size + 1
                Column(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Color(0xFF04070C))
                    ) {
                        Crossfade(
                            targetState = pendingScan.previewBitmap,
                            animationSpec = tween(220),
                            modifier = Modifier.fillMaxSize(),
                            label = "FilterCrossfade"
                        ) { bmp ->
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Enhanced Document Preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Surface(
                            shape = CircleShape,
                            color = ScanCanvas.copy(alpha = 0.84f),
                            border = BorderStroke(1.dp, ScanMint.copy(alpha = 0.48f)),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(12.dp)
                        ) {
                            Text(
                                text = "P$totalPages • ${pendingScan.filterMode.label}",
                                color = ScanMint,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                        color = ScanCard.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, glassBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .animateContentSize()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            // Pages Filmstrip + Prominent "+ Add Page" Button
                            PagesFilmstrip(
                                committedPages = pendingPages,
                                currentPreview = pendingScan.previewBitmap,
                                onRemoveCommittedPage = { idx -> viewModel.removePendingPage(idx) },
                                onAddPage = { viewModel.addCurrentPageAndScanNext() }
                            )

                            OutlinedTextField(
                                value = customTitle,
                                onValueChange = { customTitle = it },
                                label = { Text("Document Title (optional, auto-detected)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = ScanMint,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.14f),
                                    focusedLabelColor = ScanMint,
                                    unfocusedLabelColor = ScanTextMuted,
                                    focusedTextColor = ScanTextPrimary,
                                    unfocusedTextColor = ScanTextPrimary,
                                    cursorColor = ScanMint,
                                    focusedContainerColor = ScanCanvas.copy(alpha = 0.55f),
                                    unfocusedContainerColor = ScanCanvas.copy(alpha = 0.4f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                FilterMode.entries.forEach { mode ->
                                    val selected = pendingScan.filterMode == mode
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (selected) ScanMint.copy(alpha = 0.16f) else ScanElevated.copy(alpha = 0.7f),
                                        border = BorderStroke(
                                            1.dp,
                                            if (selected) ScanMint else Color.White.copy(alpha = 0.10f)
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { viewModel.updatePendingFilter(mode) }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = mode.label,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                                color = if (selected) ScanMint else ScanTextMuted
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.discardPendingScan() },
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ScanTextPrimary),
                                    modifier = Modifier
                                        .weight(0.9f)
                                        .height(48.dp)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(5.dp))
                                    Text("Retake", fontWeight = FontWeight.SemiBold)
                                }
                                Button(
                                    onClick = {
                                        viewModel.commitMultiPagePdf(customTitle) {
                                            onClose()
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.Transparent,
                                        contentColor = ScanCanvas
                                    ),
                                    contentPadding = PaddingValues(0.dp),
                                    modifier = Modifier
                                        .weight(1.4f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Brush.horizontalGradient(listOf(ScanMint, ScanAzure)))
                                ) {
                                    Icon(Icons.Default.PictureAsPdf, contentDescription = null, tint = ScanCanvas, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = "Save PDF ($totalPages ${if (totalPages == 1) "page" else "pages"})",
                                        fontWeight = FontWeight.Bold,
                                        color = ScanCanvas,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            } else if (hasPermission) {
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val capture = ImageCapture.Builder()
                                .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                                .build()
                            imageCapture = capture
                            try {
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(
                                    lifecycleOwner,
                                    CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    capture
                                )
                            } catch (_: Exception) {
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )

                ScannerOverlayAnimation(modifier = Modifier.fillMaxSize())

                if (pendingPages.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = ScanCard.copy(alpha = 0.86f),
                        border = BorderStroke(1.dp, glassBorder),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "PDF Session (${pendingPages.size}p)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = ScanMint
                            )
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f, fill = false)
                            ) {
                                itemsIndexed(pendingPages) { idx, bmp ->
                                    Box(
                                        modifier = Modifier
                                            .size(width = 28.dp, height = 36.dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .border(1.dp, ScanAzure.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                                    ) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = "Page ${idx + 1}",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Obsidian Glassmorphic Capture Dock
                GlassSurface(
                    shape = CircleShape,
                    borderBrush = FolioBrushes.GlassSpecularBorder,
                    fillBrush = FolioBrushes.GlassPillFill,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp, start = 16.dp, end = 16.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = ScanElevated,
                            border = BorderStroke(1.dp, ScanAzure.copy(alpha = 0.45f)),
                            modifier = Modifier.clickable {
                                val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(pendingPages.size)
                                viewModel.prepareScan(bmp, fallback)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = ScanAzure,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Sample Doc",
                                    color = ScanTextPrimary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(ScanMint, ScanAzure)))
                                .border(3.dp, Color.White.copy(alpha = 0.35f), CircleShape)
                                .clickable {
                                    val cap = imageCapture ?: return@clickable
                                    cap.takePicture(
                                        ContextCompat.getMainExecutor(context),
                                        object : ImageCapture.OnImageCapturedCallback() {
                                            override fun onCaptureSuccess(image: ImageProxy) {
                                                val bmp: Bitmap = image.toBitmap()
                                                image.close()
                                                viewModel.prepareScan(bmp)
                                            }

                                            override fun onError(exception: ImageCaptureException) {
                                                val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(pendingPages.size)
                                                viewModel.prepareScan(bmp, fallback)
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.CameraAlt,
                                contentDescription = "Capture",
                                tint = ScanCanvas,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = ScanCard.copy(alpha = 0.88f),
                        border = BorderStroke(1.dp, glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                "Camera Permission Required",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = ScanTextPrimary
                            )
                            Text(
                                "Allow camera access for live document scanning, or test multi-page PDF scanning with sample documents.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ScanTextMuted
                            )
                            Button(
                                onClick = { permLauncher.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color.Transparent,
                                    contentColor = ScanCanvas
                                ),
                                contentPadding = PaddingValues(0.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Brush.horizontalGradient(listOf(ScanMint, ScanAzure)))
                            ) {
                                Text("Grant Camera Permission", fontWeight = FontWeight.Bold, color = ScanCanvas)
                            }
                            OutlinedButton(
                                onClick = {
                                    val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(pendingPages.size + 1)
                                    viewModel.prepareScan(bmp, fallback)
                                },
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, ScanAzure.copy(alpha = 0.45f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ScanAzure),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                            ) {
                                Text("Use Sample Document Instead", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = isProcessing,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(180))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ScanCanvas.copy(alpha = 0.72f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = ScanCard.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, glassBorder)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 28.dp, vertical = 22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            CircularProgressIndicator(color = ScanMint, strokeWidth = 3.dp)
                            Text(
                                "Processing Document...",
                                style = MaterialTheme.typography.labelMedium,
                                color = ScanTextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PagesFilmstrip(
    committedPages: List<Bitmap>,
    currentPreview: Bitmap,
    onRemoveCommittedPage: (Int) -> Unit,
    onAddPage: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Pages Filmstrip (${committedPages.size + 1})",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = ScanTextPrimary
            )
            Text(
                text = "Tap + to scan next page into same PDF",
                style = MaterialTheme.typography.labelSmall,
                color = ScanTextMuted
            )
        }

        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            itemsIndexed(committedPages) { idx, pageBmp ->
                Box(
                    modifier = Modifier
                        .size(width = 56.dp, height = 74.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ScanElevated)
                        .border(1.dp, ScanAzure.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                ) {
                    Image(
                        bitmap = pageBmp.asImageBitmap(),
                        contentDescription = "Page ${idx + 1}",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(3.dp)
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(ScanCanvas.copy(alpha = 0.85f))
                            .clickable { onRemoveCommittedPage(idx) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Remove Page ${idx + 1}",
                            tint = Color(0xFFFB7185),
                            modifier = Modifier.size(11.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(ScanCanvas.copy(alpha = 0.80f))
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "P${idx + 1}",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ScanAzure
                        )
                    }
                }
            }

            // Current Enhanced Page
            item {
                val currentIdx = committedPages.size + 1
                Box(
                    modifier = Modifier
                        .size(width = 56.dp, height = 74.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ScanElevated)
                        .border(2.dp, ScanMint, RoundedCornerShape(10.dp))
                ) {
                    Image(
                        bitmap = currentPreview.asImageBitmap(),
                        contentDescription = "Page $currentIdx",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(ScanCanvas.copy(alpha = 0.84f))
                            .padding(vertical = 2.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "P$currentIdx",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ScanMint
                        )
                    }
                }
            }

            // Prominent "+ Add Page" Button
            item {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ScanMint.copy(alpha = 0.12f),
                    border = BorderStroke(1.5.dp, Brush.linearGradient(listOf(ScanMint, ScanAzure))),
                    modifier = Modifier
                        .size(width = 64.dp, height = 74.dp)
                        .clickable { onAddPage() }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(26.dp)
                                .clip(CircleShape)
                                .background(Brush.linearGradient(listOf(ScanMint, ScanAzure))),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.Add,
                                contentDescription = "Add Page",
                                tint = ScanCanvas,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Add Page",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = ScanMint,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CornerAdjusterView(
    bitmap: Bitmap,
    quad: FloatArray,
    onCornerMoved: (Int, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeCorner by remember { mutableIntStateOf(-1) }
    val currentQuad by rememberUpdatedState(quad)

    Box(
        modifier = modifier.onSizeChanged { boxSize = it },
        contentAlignment = Alignment.Center
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Raw Document",
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(bitmap) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            if (boxSize.width == 0 || boxSize.height == 0) return@detectDragGestures
                            val rect = fittedImageRect(
                                bitmap.width.toFloat(),
                                bitmap.height.toFloat(),
                                boxSize.width.toFloat(),
                                boxSize.height.toFloat()
                            )
                            var bestIdx = -1
                            var bestDist = Float.MAX_VALUE
                            for (i in 0..3) {
                                val cx = rect.left + currentQuad[i * 2] * rect.width
                                val cy = rect.top + currentQuad[i * 2 + 1] * rect.height
                                val d = hypot(offset.x - cx, offset.y - cy)
                                if (d < bestDist && d < 110f) {
                                    bestDist = d
                                    bestIdx = i
                                }
                            }
                            activeCorner = bestIdx
                        },
                        onDragEnd = { activeCorner = -1 },
                        onDragCancel = { activeCorner = -1 },
                        onDrag = { change, _ ->
                            val idx = activeCorner
                            if (idx !in 0..3 || boxSize.width == 0 || boxSize.height == 0) return@detectDragGestures
                            change.consume()
                            val rect = fittedImageRect(
                                bitmap.width.toFloat(),
                                bitmap.height.toFloat(),
                                boxSize.width.toFloat(),
                                boxSize.height.toFloat()
                            )
                            val nx = ((change.position.x - rect.left) / rect.width).coerceIn(0f, 1f)
                            val ny = ((change.position.y - rect.top) / rect.height).coerceIn(0f, 1f)
                            onCornerMoved(idx, nx, ny)
                        }
                    )
                }
        ) {
            if (size.width <= 0f || size.height <= 0f) return@Canvas
            val rect = fittedImageRect(
                bitmap.width.toFloat(),
                bitmap.height.toFloat(),
                size.width,
                size.height
            )
            val pts = (0..3).map { i ->
                Offset(
                    rect.left + quad[i * 2] * rect.width,
                    rect.top + quad[i * 2 + 1] * rect.height
                )
            }

            val path = Path().apply {
                moveTo(pts[0].x, pts[0].y)
                lineTo(pts[1].x, pts[1].y)
                lineTo(pts[2].x, pts[2].y)
                lineTo(pts[3].x, pts[3].y)
                close()
            }
            drawPath(path, color = ScanMint.copy(alpha = 0.16f))
            drawPath(path, color = ScanMint, style = Stroke(width = 5f))

            pts.forEachIndexed { idx, p ->
                val isSelected = idx == activeCorner
                drawCircle(
                    color = (if (isSelected) ScanAzure else ScanMint).copy(alpha = 0.28f),
                    radius = if (isSelected) 38f else 30f,
                    center = p
                )
                drawCircle(
                    color = if (isSelected) ScanAzure else ScanMint,
                    radius = if (isSelected) 24f else 19f,
                    center = p
                )
                drawCircle(
                    color = Color.White,
                    radius = 8f,
                    center = p
                )
            }
        }
    }
}

private data class FittedRect(val left: Float, val top: Float, val width: Float, val height: Float)

private fun fittedImageRect(imgW: Float, imgH: Float, boxW: Float, boxH: Float): FittedRect {
    val scale = minOf(boxW / imgW, boxH / imgH)
    val w = imgW * scale
    val h = imgH * scale
    val left = (boxW - w) / 2f
    val top = (boxH - h) / 2f
    return FittedRect(left, top, w, h)
}

@Composable
private fun ScannerOverlayAnimation(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "LaserScan")
    val beamProgress by transition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.80f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "BeamY"
    )

    Canvas(modifier = modifier) {
        val left = size.width * 0.10f
        val right = size.width * 0.90f
        val top = size.height * 0.12f
        val bottom = size.height * 0.82f
        val cornerLen = 46f
        val strokeW = 6f

        drawLine(ScanMint, Offset(left, top + cornerLen), Offset(left, top), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(left, top), Offset(left + cornerLen, top), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(right - cornerLen, top), Offset(right, top), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(right, top), Offset(right, top + cornerLen), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(left + cornerLen, bottom), Offset(left, bottom), strokeW, StrokeCap.Round)
        drawLine(ScanMint, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeW, StrokeCap.Round)

        val beamY = size.height * beamProgress
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, ScanAzure, ScanMint, Color.Transparent),
                startX = left,
                endX = right
            ),
            start = Offset(left, beamY),
            end = Offset(right, beamY),
            strokeWidth = 5f
        )
    }
}
