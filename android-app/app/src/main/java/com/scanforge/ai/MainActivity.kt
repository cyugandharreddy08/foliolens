package com.scanforge.ai

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import com.google.mlkit.vision.documentscanner.GmsDocumentScannerOptions
import com.google.mlkit.vision.documentscanner.GmsDocumentScanning
import com.google.mlkit.vision.documentscanner.GmsDocumentScanningResult
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.scanforge.ai.ota.OtaState
import com.scanforge.ai.ota.OtaUpdateManager
import kotlinx.coroutines.launch
import com.scanforge.ai.ui.components.FolioLogoIntroOverlay
import com.scanforge.ai.ui.screens.DocumentDetailScreen
import com.scanforge.ai.ui.screens.LibraryScreen
import com.scanforge.ai.ui.screens.MlInsightsScreen
import com.scanforge.ai.ui.screens.ScannerScreen
import com.scanforge.ai.ui.theme.ScanForgeTheme
import com.scanforge.ai.viewmodel.ScanViewModel

enum class ScreenRoute {
    LIBRARY,
    SCANNER,
    INSIGHTS
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            ScanForgeTheme {
                val vm: ScanViewModel = viewModel()
                val uiState by vm.uiState.collectAsState()
                val pendingScan by vm.pendingScan.collectAsState()
                val selectedDoc by vm.selectedDoc.collectAsState()
                var route by remember { mutableStateOf(ScreenRoute.LIBRARY) }
                val context = LocalContext.current
                val scope = rememberCoroutineScope()

                var otaState by remember { mutableStateOf<OtaState>(OtaState.UpToDate) }
                LaunchedEffect(Unit) {
                    otaState = OtaUpdateManager.checkForUpdate()
                }

                (otaState as? OtaState.UpdateRequired)?.let { req ->
                    AlertDialog(
                        onDismissRequest = {
                            if (!req.isForced) otaState = OtaState.UpToDate
                        },
                        properties = DialogProperties(
                            dismissOnBackPress = !req.isForced,
                            dismissOnClickOutside = !req.isForced
                        ),
                        title = {
                            Text(if (req.isForced) "Mandatory Update Required" else "Update Available")
                        },
                        text = {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    "FolioLens v${req.manifest.latestVersionName} is required to continue.",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                if (req.manifest.releaseNotes.isNotBlank()) {
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        req.manifest.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (req.isDownloading) {
                                    Spacer(Modifier.height(12.dp))
                                    LinearProgressIndicator(
                                        progress = { req.progress },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Downloading ${(req.progress * 100).toInt()}%...",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                                req.error?.let { err ->
                                    Spacer(Modifier.height(8.dp))
                                    Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        },
                        confirmButton = {
                            Button(
                                enabled = !req.isDownloading,
                                onClick = {
                                    scope.launch {
                                        otaState = req.copy(isDownloading = true, error = null)
                                        val res = OtaUpdateManager.downloadAndInstall(context, req.manifest) { p ->
                                            otaState = req.copy(isDownloading = true, progress = p)
                                        }
                                        res.onFailure { e ->
                                            otaState = req.copy(
                                                isDownloading = false,
                                                error = e.message ?: "Download failed"
                                            )
                                        }
                                    }
                                }
                            ) {
                                Text(if (req.isDownloading) "Downloading..." else "Update Now")
                            }
                        },
                        dismissButton = if (!req.isForced) {
                            {
                                TextButton(onClick = { otaState = OtaState.UpToDate }) {
                                    Text("Later")
                                }
                            }
                        } else null
                    )
                }

                val storagePermissions = remember {
                    when {
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU ->
                            arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                        Build.VERSION.SDK_INT <= Build.VERSION_CODES.Q ->
                            arrayOf(
                                Manifest.permission.READ_EXTERNAL_STORAGE,
                                Manifest.permission.WRITE_EXTERNAL_STORAGE
                            )
                        else ->
                            arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
                    }
                }

                var hasStoragePermission by remember {
                    mutableStateOf(
                        storagePermissions.all {
                            ContextCompat.checkSelfPermission(context, it) ==
                                PackageManager.PERMISSION_GRANTED
                        }
                    )
                }
                LaunchedEffect(hasStoragePermission) {
                    if (hasStoragePermission) {
                        vm.scanDeviceStorageAndSort()
                    }
                }
                var showStoragePrompt by remember { mutableStateOf(!hasStoragePermission) }

                val storagePermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    hasStoragePermission = results.values.all { it }
                    showStoragePrompt = false
                }

                if (showStoragePrompt && !hasStoragePermission) {
                    AlertDialog(
                        onDismissRequest = { showStoragePrompt = false },
                        title = { Text("Storage Access Required") },
                        text = {
                            Text(
                                "FolioLens needs access to your device storage and photos to import documents, save enhanced scans, and export PDFs."
                            )
                        },
                        confirmButton = {
                            Button(onClick = { storagePermLauncher.launch(storagePermissions) }) {
                                Text("Allow Access")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = { showStoragePrompt = false }) {
                                Text("Not Now")
                            }
                        }
                    )
                }

                val mlKitScannerLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.StartIntentSenderForResult()
                ) { result ->
                    if (result.resultCode == Activity.RESULT_OK) {
                        val scanResult = GmsDocumentScanningResult.fromActivityResultIntent(result.data)
                        val uris = scanResult?.pages?.map { it.imageUri }.orEmpty()
                        if (uris.isNotEmpty()) {
                            vm.ingestExternalPages(uris)
                        }
                    }
                }

                val launchSpecialistScanner: () -> Unit = {
                    val options = GmsDocumentScannerOptions.Builder()
                        .setGalleryImportAllowed(true)
                        .setPageLimit(20)
                        .setResultFormats(GmsDocumentScannerOptions.RESULT_FORMAT_JPEG)
                        .setScannerMode(GmsDocumentScannerOptions.SCANNER_MODE_FULL)
                        .build()
                    GmsDocumentScanning.getClient(options)
                        .getStartScanIntent(this@MainActivity)
                        .addOnSuccessListener { intentSender ->
                            mlKitScannerLauncher.launch(IntentSenderRequest.Builder(intentSender).build())
                        }
                        .addOnFailureListener {
                            // Fallback to built-in Rust CameraX + 4-Corner Adjuster
                            route = ScreenRoute.SCANNER
                        }
                }

                val galleryLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.GetContent()
                ) { uri ->
                    if (uri != null) {
                        val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            ImageDecoder.decodeBitmap(
                                ImageDecoder.createSource(context.contentResolver, uri)
                            ) { decoder, _, _ -> decoder.isMutableRequired = true }
                        } else {
                            @Suppress("DEPRECATION")
                            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                        }
                        vm.prepareScan(bmp)
                        route = ScreenRoute.SCANNER
                    }
                }

                val navKey = if (selectedDoc != null) "DETAIL_${selectedDoc!!.id}" else route.name
                var showLogoIntro by remember { mutableStateOf(true) }

                androidx.compose.foundation.layout.Box(modifier = Modifier.fillMaxSize()) {
                    AnimatedContent(
                    targetState = navKey,
                    transitionSpec = {
                        (fadeIn(tween(240)) + slideInHorizontally(
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                            initialOffsetX = { it / 10 }
                        ) + scaleIn(initialScale = 0.97f, animationSpec = tween(240))) togetherWith
                            (fadeOut(tween(180)) + slideOutHorizontally(
                                animationSpec = tween(180),
                                targetOffsetX = { -it / 12 }
                            ))
                    },
                    label = "ScreenNav"
                ) { key ->
                    when {
                        key.startsWith("DETAIL_") && selectedDoc != null -> {
                            DocumentDetailScreen(
                                doc = selectedDoc!!,
                                viewModel = vm,
                                onBack = { vm.closeDocument() }
                            )
                        }
                        key == ScreenRoute.SCANNER.name -> {
                            ScannerScreen(
                                pendingScan = pendingScan,
                                isProcessing = uiState.isProcessing,
                                viewModel = vm,
                                onClose = { route = ScreenRoute.LIBRARY }
                            )
                        }
                        key == ScreenRoute.INSIGHTS.name -> {
                            MlInsightsScreen(
                                state = uiState,
                                onBack = { route = ScreenRoute.LIBRARY }
                            )
                        }
                        else -> {
                            LibraryScreen(
                                state = uiState,
                                viewModel = vm,
                                onOpenScanner = launchSpecialistScanner,
                                onOpenInsights = { route = ScreenRoute.INSIGHTS },
                                onImportGallery = {
                                    if (!hasStoragePermission) {
                                        storagePermLauncher.launch(storagePermissions)
                                    } else {
                                        galleryLauncher.launch("image/*")
                                    }
                                },
                                onOpenDoc = { vm.openDocument(it) }
                            )
                        }
                    }
                    }

                    FolioLogoIntroOverlay(
                        visible = showLogoIntro,
                        onFinished = { showLogoIntro = false }
                    )
                }
            }
        }
    }
}
