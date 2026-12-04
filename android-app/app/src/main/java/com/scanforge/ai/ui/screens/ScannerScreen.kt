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
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CropFree
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.scanforge.ai.ocr.OcrAndPdfHelper
import com.scanforge.ai.rust.FilterMode
import com.scanforge.ai.viewmodel.PendingScan
import com.scanforge.ai.viewmodel.ScanViewModel
import kotlin.math.hypot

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        when {
                            pendingScan == null -> "FolioLens Scanner"
                            !pendingScan.isCornersConfirmed -> "Adjust 4 Corners"
                            else -> "Enhance & Review"
                        }
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        viewModel.discardPendingScan()
                        onClose()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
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
                            .background(Color.Black)
                    )
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Drag the 4 glowing corners to align with the document edges, then tap Enhance.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.reDetectCorners() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.CropFree, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Auto Detect")
                            }
                            Button(
                                onClick = { viewModel.confirmCornersAndEnhance() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Enhance Page")
                            }
                        }
                    }
                }
            } else if (pendingScan != null && pendingScan.previewBitmap != null) {
                // Step 2: Filter & Save Review
                Column(modifier = Modifier.fillMaxSize()) {
                    Crossfade(
                        targetState = pendingScan.previewBitmap,
                        animationSpec = tween(220),
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Color.Black),
                        label = "FilterCrossfade"
                    ) { bmp ->
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Enhanced Document Preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedTextField(
                            value = customTitle,
                            onValueChange = { customTitle = it },
                            label = { Text("Document Title (optional, auto-detected)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = pendingScan.filterMode == mode,
                                    onClick = { viewModel.updatePendingFilter(mode) },
                                    label = { Text(mode.label, maxLines = 1) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.discardPendingScan() },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Retake")
                            }
                            Button(
                                onClick = {
                                    viewModel.commitPendingScan(customTitle) {
                                        onClose()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Save & Train ML")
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

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 28.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = {
                            val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(0)
                            viewModel.prepareScan(bmp, fallback)
                        }
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text("Sample Doc")
                    }

                    FloatingActionButton(
                        onClick = {
                            val cap = imageCapture ?: return@FloatingActionButton
                            cap.takePicture(
                                ContextCompat.getMainExecutor(context),
                                object : ImageCapture.OnImageCapturedCallback() {
                                    override fun onCaptureSuccess(image: ImageProxy) {
                                        val bmp: Bitmap = image.toBitmap()
                                        image.close()
                                        viewModel.prepareScan(bmp)
                                    }

                                    override fun onError(exception: ImageCaptureException) {
                                        val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(0)
                                        viewModel.prepareScan(bmp, fallback)
                                    }
                                }
                            )
                        },
                        shape = CircleShape,
                        modifier = Modifier.size(68.dp)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = "Capture")
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Camera permission is required for live scanning.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { permLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Grant Camera Permission")
                    }
                    Spacer(Modifier.height(12.dp))
                    FilledTonalButton(onClick = {
                        val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(1)
                        viewModel.prepareScan(bmp, fallback)
                    }) {
                        Text("Use Sample Document Instead")
                    }
                }
            }

            if (isProcessing) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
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
            drawPath(path, color = Color(0x332DD4BF))
            drawPath(path, color = Color(0xFF2DD4BF), style = Stroke(width = 5f))

            pts.forEachIndexed { idx, p ->
                val isSelected = idx == activeCorner
                drawCircle(
                    color = if (isSelected) Color(0xFF38BDF8) else Color(0xFF2DD4BF),
                    radius = if (isSelected) 28f else 22f,
                    center = p
                )
                drawCircle(
                    color = Color.White,
                    radius = 10f,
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
        val cornerLen = 44f
        val bracketColor = Color(0xFF2DD4BF)
        val strokeW = 6f

        drawLine(bracketColor, Offset(left, top + cornerLen), Offset(left, top), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, top), Offset(left + cornerLen, top), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(right - cornerLen, top), Offset(right, top), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top), Offset(right, top + cornerLen), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom - cornerLen), Offset(right, bottom), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom), Offset(right - cornerLen, bottom), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + cornerLen, bottom), Offset(left, bottom), strokeW, StrokeCap.Round)
        drawLine(bracketColor, Offset(left, bottom), Offset(left, bottom - cornerLen), strokeW, StrokeCap.Round)

        val beamY = size.height * beamProgress
        drawLine(
            brush = Brush.horizontalGradient(
                listOf(Color.Transparent, Color(0xFF38BDF8), Color(0xFF2DD4BF), Color.Transparent),
                startX = left,
                endX = right
            ),
            start = Offset(left, beamY),
            end = Offset(right, beamY),
            strokeWidth = 5f
        )
    }
}
