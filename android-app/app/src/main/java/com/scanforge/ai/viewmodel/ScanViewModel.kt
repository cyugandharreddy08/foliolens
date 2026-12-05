package com.scanforge.ai.viewmodel

import android.app.Application
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scanforge.ai.ocr.OcrAndPdfHelper
import com.scanforge.ai.rust.DocumentInput
import com.scanforge.ai.rust.DocumentRecord
import com.scanforge.ai.rust.EngineStats
import com.scanforge.ai.rust.FilterMode
import com.scanforge.ai.rust.RustBridge
import com.scanforge.ai.rust.SearchHit
import com.scanforge.ai.rust.SearchResponse
import com.scanforge.ai.rust.SortOrder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class PendingScan(
    val rawBitmap: Bitmap,
    val detectedQuad: FloatArray,
    val previewBitmap: Bitmap? = null,
    val filterMode: FilterMode = FilterMode.MAGIC_COLOR,
    val isCornersConfirmed: Boolean = false,
    val fallbackOcr: String = ""
)

data class LibraryUiState(
    val query: String = "",
    val selectedCategory: String = "All",
    val sortOrder: SortOrder = SortOrder.RELEVANCE,
    val hits: List<SearchHit> = emptyList(),
    val totalIndexed: Int = 0,
    val searchLatencyUs: Long = 0L,
    val stats: EngineStats = EngineStats(),
    val isProcessing: Boolean = false,
    val statusBanner: String? = null
)

class ScanViewModel(app: Application) : AndroidViewModel(app) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val scansDir = File(app.filesDir, "scans").apply { mkdirs() }
    private var sampleCounter = 0
    private var hasAutoScannedStorage = false

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _pendingScan = MutableStateFlow<PendingScan?>(null)
    val pendingScan: StateFlow<PendingScan?> = _pendingScan.asStateFlow()

    private data class PendingPageData(
        val bitmap: Bitmap,
        val fallbackOcr: String = ""
    )

    private val pendingPageEntries = mutableListOf<PendingPageData>()
    private val _pendingPages = MutableStateFlow<List<Bitmap>>(emptyList())
    val pendingPages: StateFlow<List<Bitmap>> = _pendingPages.asStateFlow()

    private val _selectedDoc = MutableStateFlow<DocumentRecord?>(null)
    val selectedDoc: StateFlow<DocumentRecord?> = _selectedDoc.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            val dbDir = File(getApplication<Application>().filesDir, "rust_db").apply { mkdirs() }
            RustBridge.initEngine(dbDir.absolutePath)
            refreshSearch()
        }
    }

    fun updateQuery(q: String) {
        _uiState.value = _uiState.value.copy(query = q)
        refreshSearch()
    }

    fun selectCategory(cat: String) {
        _uiState.value = _uiState.value.copy(selectedCategory = cat)
        refreshSearch()
    }

    fun selectSortOrder(order: SortOrder) {
        _uiState.value = _uiState.value.copy(sortOrder = order)
        refreshSearch()
    }

    fun clearBanner() {
        _uiState.value = _uiState.value.copy(statusBanner = null)
    }

    fun refreshSearch() {
        viewModelScope.launch(Dispatchers.IO) {
            val st = _uiState.value
            val respJson = RustBridge.searchDocuments(
                st.query,
                st.selectedCategory,
                st.sortOrder.id,
                1000
            )
            val statsJson = RustBridge.getEngineStats()
            val resp = runCatching { json.decodeFromString<SearchResponse>(respJson) }
                .getOrDefault(SearchResponse())
            val stats = runCatching { json.decodeFromString<EngineStats>(statsJson) }
                .getOrDefault(EngineStats())

            _uiState.value = _uiState.value.copy(
                hits = resp.hits,
                totalIndexed = resp.totalIndexed,
                searchLatencyUs = resp.latencyUs,
                stats = stats
            )
        }
    }

    fun prepareScan(bitmap: Bitmap, fallbackOcr: String = "", autoConfirm: Boolean = false) {
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.value = _uiState.value.copy(isProcessing = true)
            val rgba = RustBridge.bitmapToRgba(bitmap)
            val quad = RustBridge.detectQuad(rgba, bitmap.width, bitmap.height)
            if (autoConfirm) {
                val outW = 900
                val outH = 1200
                val warpedBytes = RustBridge.warpAndEnhance(
                    rgba,
                    bitmap.width,
                    bitmap.height,
                    quad,
                    outW,
                    outH,
                    FilterMode.MAGIC_COLOR.id
                )
                val preview = RustBridge.rgbaToBitmap(warpedBytes, outW, outH)
                _pendingScan.value = PendingScan(
                    rawBitmap = bitmap,
                    detectedQuad = quad,
                    previewBitmap = preview,
                    filterMode = FilterMode.MAGIC_COLOR,
                    isCornersConfirmed = true,
                    fallbackOcr = fallbackOcr
                )
            } else {
                _pendingScan.value = PendingScan(
                    rawBitmap = bitmap,
                    detectedQuad = quad,
                    previewBitmap = null,
                    filterMode = FilterMode.MAGIC_COLOR,
                    isCornersConfirmed = false,
                    fallbackOcr = fallbackOcr
                )
            }
            _uiState.value = _uiState.value.copy(isProcessing = false)
        }
    }

    fun updateCorner(index: Int, normX: Float, normY: Float) {
        val current = _pendingScan.value ?: return
        val updated = current.detectedQuad.copyOf()
        if (index in 0..3) {
            updated[index * 2] = normX.coerceIn(0f, 1f)
            updated[index * 2 + 1] = normY.coerceIn(0f, 1f)
            _pendingScan.value = current.copy(detectedQuad = updated)
        }
    }

    fun reDetectCorners() {
        val current = _pendingScan.value ?: return
        viewModelScope.launch(Dispatchers.Default) {
            val rgba = RustBridge.bitmapToRgba(current.rawBitmap)
            val quad = RustBridge.detectQuad(rgba, current.rawBitmap.width, current.rawBitmap.height)
            _pendingScan.value = current.copy(detectedQuad = quad)
        }
    }

    fun confirmCornersAndEnhance() {
        val current = _pendingScan.value ?: return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.value = _uiState.value.copy(isProcessing = true)
            val rgba = RustBridge.bitmapToRgba(current.rawBitmap)
            val outW = 900
            val outH = 1200
            val warpedBytes = RustBridge.warpAndEnhance(
                rgba,
                current.rawBitmap.width,
                current.rawBitmap.height,
                current.detectedQuad,
                outW,
                outH,
                current.filterMode.id
            )
            val preview = RustBridge.rgbaToBitmap(warpedBytes, outW, outH)
            _pendingScan.value = current.copy(
                previewBitmap = preview,
                isCornersConfirmed = true
            )
            _uiState.value = _uiState.value.copy(isProcessing = false)
        }
    }

    fun updatePendingFilter(filter: FilterMode) {
        val current = _pendingScan.value ?: return
        viewModelScope.launch(Dispatchers.Default) {
            _uiState.value = _uiState.value.copy(isProcessing = true)
            val rgba = RustBridge.bitmapToRgba(current.rawBitmap)
            val outW = 900
            val outH = 1200
            val warpedBytes = RustBridge.warpAndEnhance(
                rgba,
                current.rawBitmap.width,
                current.rawBitmap.height,
                current.detectedQuad,
                outW,
                outH,
                filter.id
            )
            val preview = RustBridge.rgbaToBitmap(warpedBytes, outW, outH)
            _pendingScan.value = current.copy(previewBitmap = preview, filterMode = filter)
            _uiState.value = _uiState.value.copy(isProcessing = false)
        }
    }

    fun addCurrentPageAndScanNext() {
        val current = _pendingScan.value ?: return
        val preview = current.previewBitmap ?: return
        pendingPageEntries.add(PendingPageData(preview, current.fallbackOcr))
        _pendingPages.value = pendingPageEntries.map { it.bitmap }
        _pendingScan.value = null
        _uiState.value = _uiState.value.copy(
            statusBanner = "Page ${pendingPageEntries.size} added • Scan next page"
        )
    }

    fun removePendingPage(index: Int) {
        if (index in pendingPageEntries.indices) {
            pendingPageEntries.removeAt(index)
            _pendingPages.value = pendingPageEntries.map { it.bitmap }
        }
    }

    fun discardPendingScan() {
        _pendingScan.value = null
    }

    fun discardPdfSession() {
        _pendingScan.value = null
        pendingPageEntries.clear()
        _pendingPages.value = emptyList()
    }

    fun commitMultiPagePdf(customTitle: String = "", onDone: (DocumentRecord?) -> Unit = {}) {
        val current = _pendingScan.value
        val currentPreview = if (current?.isCornersConfirmed == true) current.previewBitmap else null
        val pages = buildList {
            addAll(pendingPageEntries)
            if (currentPreview != null) {
                add(PendingPageData(currentPreview, current?.fallbackOcr.orEmpty()))
            }
        }
        if (pages.isEmpty()) return

        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                statusBanner = if (pages.size > 1) {
                    "Saving ${pages.size}-page PDF & running OCR..."
                } else {
                    "Running OCR & indexing..."
                }
            )
            val docId = UUID.randomUUID().toString()
            val savedPaths = mutableListOf<String>()
            val ocrParts = mutableListOf<String>()
            var totalBytes = 0L

            pages.forEachIndexed { idx, page ->
                val pageFile = File(scansDir, "${docId}_p${idx + 1}.png")
                FileOutputStream(pageFile).use { fos ->
                    page.bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
                }
                savedPaths.add(pageFile.absolutePath)
                totalBytes += pageFile.length()

                val mlKitText = OcrAndPdfHelper.recognizeText(page.bitmap)
                val pageOcr = mlKitText.ifBlank { page.fallbackOcr }.trim()
                if (pageOcr.isNotEmpty()) {
                    ocrParts.add(pageOcr)
                }
            }

            val combinedOcr = ocrParts.joinToString("\n\n")
            val inferredTitle = customTitle.trim().ifEmpty {
                combinedOcr.lineSequence().firstOrNull { it.isNotBlank() }?.take(42)?.trim()
                    ?: "Scanned Document"
            }

            // Export a multi-page PDF artifact for the committed session
            OcrAndPdfHelper.exportPdf(getApplication(), inferredTitle, savedPaths)

            val input = DocumentInput(
                id = docId,
                title = inferredTitle,
                category = null,
                tags = emptyList(),
                ocrText = combinedOcr,
                createdAtMs = System.currentTimeMillis(),
                pageCount = savedPaths.size,
                sizeBytes = totalBytes,
                thumbnailPath = savedPaths.first(),
                pagePaths = savedPaths
            )
            val upsertJson = RustBridge.upsertDocument(json.encodeToString(input))
            val savedRecord = runCatching {
                json.decodeFromString<DocumentRecord>(upsertJson)
            }.getOrNull()
            RustBridge.autoDiscoverCategories()

            pendingPageEntries.clear()
            _pendingPages.value = emptyList()
            _pendingScan.value = null
            _uiState.value = _uiState.value.copy(
                isProcessing = false,
                statusBanner = if (savedPaths.size > 1) {
                    "Saved ${savedPaths.size}-page PDF & categorized"
                } else {
                    "Scanned & dynamically categorized"
                }
            )
            refreshSearch()
            withContext(Dispatchers.Main) {
                onDone(savedRecord)
            }
        }
    }

    fun commitPendingScan(customTitle: String = "", onDone: (DocumentRecord?) -> Unit = {}) {
        commitMultiPagePdf(customTitle, onDone)
    }

    fun runQuickSampleScan(onDone: (DocumentRecord?) -> Unit = {}) {
        val (bmp, fallback) = OcrAndPdfHelper.generateSampleDocumentBitmap(sampleCounter++)
        prepareScan(bmp, fallback, autoConfirm = true)
        viewModelScope.launch(Dispatchers.Default) {
            // Wait briefly for prepareScan to finish if triggered directly
            while (_pendingScan.value?.isCornersConfirmed != true) {
                kotlinx.coroutines.delay(40)
            }
            commitPendingScan(onDone = onDone)
        }
    }

    fun openDocument(doc: DocumentRecord) {
        _selectedDoc.value = doc
    }

    fun closeDocument() {
        _selectedDoc.value = null
    }

    fun trainLocalMlFeedback(
        docId: String,
        newCategory: String,
        newTags: List<String>,
        newTitle: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val tagsJson = json.encodeToString(newTags)
            val updatedJson = RustBridge.trainFeedback(docId, newCategory, tagsJson, newTitle)
            val updated = runCatching { json.decodeFromString<DocumentRecord>(updatedJson) }.getOrNull()
            if (updated != null) {
                _selectedDoc.value = updated
                _uiState.value = _uiState.value.copy(
                    statusBanner = "Local ML model updated with '$newCategory'"
                )
                refreshSearch()
            }
        }
    }

    fun exportDocumentPdf(doc: DocumentRecord) {
        viewModelScope.launch(Dispatchers.IO) {
            val pdfFile = OcrAndPdfHelper.exportPdf(getApplication(), doc.title, doc.pagePaths)
            _uiState.value = _uiState.value.copy(
                statusBanner = if (pdfFile != null) {
                    "PDF exported: ${pdfFile.name}"
                } else {
                    "PDF export failed"
                }
            )
        }
    }

    fun deleteDocument(docId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            RustBridge.deleteDocument(docId)
            _selectedDoc.value = null
            _uiState.value = _uiState.value.copy(statusBanner = "Document deleted")
            refreshSearch()
        }
    }

    fun ingestExternalPages(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(isProcessing = true)
            val app = getApplication<Application>()
            val docId = UUID.randomUUID().toString()
            val savedPaths = mutableListOf<String>()
            val ocrBuilder = StringBuilder()
            var totalBytes = 0L

            uris.forEachIndexed { idx, uri ->
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        val bmp = BitmapFactory.decodeStream(stream)
                        if (bmp != null) {
                            val pageFile = File(scansDir, "${docId}_p${idx + 1}.png")
                            FileOutputStream(pageFile).use { fos ->
                                bmp.compress(Bitmap.CompressFormat.PNG, 95, fos)
                            }
                            savedPaths.add(pageFile.absolutePath)
                            totalBytes += pageFile.length()
                            val text = OcrAndPdfHelper.recognizeText(bmp)
                            if (text.isNotBlank()) {
                                ocrBuilder.appendLine(text)
                            }
                            bmp.recycle()
                        }
                    }
                }
            }

            if (savedPaths.isNotEmpty()) {
                val ocrText = ocrBuilder.toString().trim()
                val title = ocrText.lineSequence().firstOrNull { it.isNotBlank() }?.take(42)?.trim()
                    ?: "Scanned Document"
                val input = DocumentInput(
                    id = docId,
                    title = title,
                    category = null,
                    tags = emptyList(),
                    ocrText = ocrText,
                    createdAtMs = System.currentTimeMillis(),
                    pageCount = savedPaths.size,
                    sizeBytes = totalBytes,
                    thumbnailPath = savedPaths.first(),
                    pagePaths = savedPaths
                )
                RustBridge.upsertDocument(json.encodeToString(input))
                RustBridge.autoDiscoverCategories()
                _uiState.value = _uiState.value.copy(
                    isProcessing = false,
                    statusBanner = "ML Kit scanned & dynamically sorted (${savedPaths.size}p)"
                )
                refreshSearch()
            } else {
                _uiState.value = _uiState.value.copy(isProcessing = false)
            }
        }
    }

    /**
     * Automatically scans the ENTIRE device storage (images + PDFs) after storage permission is granted,
     * runs ML Kit OCR + Pretrained Universal Sentence Encoder classification,
     * skips already-indexed IDs for fast re-scans, emits live progress,
     * and indexes + sorts all readable documents in the Rust engine.
     */
    fun scanDeviceStorageAndSort(maxItems: Int = Int.MAX_VALUE, forceRescan: Boolean = false) {
        if (hasAutoScannedStorage && !forceRescan) return
        hasAutoScannedStorage = true
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                statusBanner = "Scanning device storage (images & PDFs)..."
            )

            val existingIds = runCatching {
                val respJson = RustBridge.searchDocuments("", "All", SortOrder.DATE_DESC.id, 100_000)
                json.decodeFromString<SearchResponse>(respJson).hits.map { it.doc.id }.toSet()
            }.getOrDefault(emptySet())

            var indexedCount = 0
            var skippedCount = 0
            var checked = 0

            // 1. Scan all device images via MediaStore.Images
            val imgProjection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.SIZE
            )
            val imgSort = "${MediaStore.Images.Media.DATE_ADDED} DESC"

            runCatching {
                app.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    imgProjection,
                    null,
                    null,
                    imgSort
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)
                    val totalImages = cursor.count

                    while (cursor.moveToNext() && checked < maxItems) {
                        checked++
                        val mediaId = cursor.getLong(idCol)
                        val docId = "media_$mediaId"
                        if (docId in existingIds) {
                            skippedCount++
                            continue
                        }

                        if (checked == 1 || checked % 5 == 0) {
                            _uiState.value = _uiState.value.copy(
                                statusBanner = "Scanning images ($checked/$totalImages) • $indexedCount indexed"
                            )
                        }

                        val displayName = cursor.getString(nameCol) ?: "Doc_$mediaId"
                        val dateSec = cursor.getLong(dateCol)
                        val sizeBytes = cursor.getLong(sizeCol)
                        val uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            mediaId
                        )

                        val bmp = decodeSampledBitmap(app, uri, maxDim = 1600) ?: continue
                        val ocrText = OcrAndPdfHelper.recognizeText(bmp)
                        if (ocrText.length >= 12) {
                            val pageFile = File(scansDir, "${docId}_p1.png")
                            if (!pageFile.exists()) {
                                FileOutputStream(pageFile).use { fos ->
                                    bmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
                                }
                            }
                            val input = DocumentInput(
                                id = docId,
                                title = displayName.substringBeforeLast('.').ifBlank { displayName },
                                category = null,
                                tags = emptyList(),
                                ocrText = ocrText,
                                createdAtMs = if (dateSec > 0) dateSec * 1000L else System.currentTimeMillis(),
                                pageCount = 1,
                                sizeBytes = sizeBytes.coerceAtLeast(pageFile.length()),
                                thumbnailPath = pageFile.absolutePath,
                                pagePaths = listOf(pageFile.absolutePath)
                            )
                            RustBridge.upsertDocument(json.encodeToString(input))
                            indexedCount++
                            if (indexedCount % 10 == 0) {
                                refreshSearch()
                            }
                        }
                        bmp.recycle()
                    }
                }
            }

            // 2. Scan all device PDFs via MediaStore.Files
            val pdfProjection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.DISPLAY_NAME,
                MediaStore.Files.FileColumns.DATE_ADDED,
                MediaStore.Files.FileColumns.SIZE
            )
            val pdfSelection = "${MediaStore.Files.FileColumns.MIME_TYPE} = ?"
            val pdfSelectionArgs = arrayOf("application/pdf")
            val pdfSort = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
            val filesUri = MediaStore.Files.getContentUri("external")

            runCatching {
                app.contentResolver.query(
                    filesUri,
                    pdfProjection,
                    pdfSelection,
                    pdfSelectionArgs,
                    pdfSort
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_ADDED)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.SIZE)
                    val totalPdfs = cursor.count
                    var pdfChecked = 0

                    while (cursor.moveToNext() && checked < maxItems) {
                        checked++
                        pdfChecked++
                        val mediaId = cursor.getLong(idCol)
                        val docId = "pdf_$mediaId"
                        if (docId in existingIds) {
                            skippedCount++
                            continue
                        }

                        _uiState.value = _uiState.value.copy(
                            statusBanner = "Scanning PDFs ($pdfChecked/$totalPdfs) • $indexedCount indexed"
                        )

                        val displayName = cursor.getString(nameCol) ?: "Document_$mediaId.pdf"
                        val dateSec = cursor.getLong(dateCol)
                        val sizeBytes = cursor.getLong(sizeCol)
                        val uri = ContentUris.withAppendedId(filesUri, mediaId)

                        val rendered = OcrAndPdfHelper.renderPdfFirstPageWithCount(app, uri) ?: continue
                        val (bmp, pdfPageCount) = rendered
                        val ocrText = OcrAndPdfHelper.recognizeText(bmp)
                        val cleanTitle = displayName.substringBeforeLast('.').ifBlank { displayName }
                        val effectiveOcr = ocrText.ifBlank { cleanTitle }

                        val pageFile = File(scansDir, "${docId}_p1.png")
                        if (!pageFile.exists()) {
                            FileOutputStream(pageFile).use { fos ->
                                bmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
                            }
                        }
                        bmp.recycle()

                        val input = DocumentInput(
                            id = docId,
                            title = cleanTitle,
                            category = null,
                            tags = listOf("pdf"),
                            ocrText = effectiveOcr,
                            createdAtMs = if (dateSec > 0) dateSec * 1000L else System.currentTimeMillis(),
                            pageCount = pdfPageCount.coerceAtLeast(1),
                            sizeBytes = sizeBytes.coerceAtLeast(pageFile.length()),
                            thumbnailPath = pageFile.absolutePath,
                            pagePaths = listOf(pageFile.absolutePath)
                        )
                        RustBridge.upsertDocument(json.encodeToString(input))
                        indexedCount++
                        if (indexedCount % 10 == 0) {
                            refreshSearch()
                        }
                    }
                }
            }

            if (indexedCount > 0) {
                _uiState.value = _uiState.value.copy(
                    statusBanner = "Discovering categories for $indexedCount new documents..."
                )
                RustBridge.autoDiscoverCategories()
            }

            _uiState.value = _uiState.value.copy(
                isProcessing = false,
                statusBanner = when {
                    indexedCount > 0 && skippedCount > 0 ->
                        "Indexed & categorized $indexedCount new ($skippedCount already indexed)"
                    indexedCount > 0 ->
                        "Auto-read & dynamically categorized $indexedCount documents"
                    skippedCount > 0 ->
                        "Storage up to date ($skippedCount documents indexed)"
                    else ->
                        "Storage connected • Ready to scan & sort"
                }
            )
            refreshSearch()
        }
    }

    private fun decodeSampledBitmap(app: Application, uri: Uri, maxDim: Int): Bitmap? = runCatching {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        app.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val w = boundsOpts.outWidth
        val h = boundsOpts.outHeight
        if (w <= 0 || h <= 0) return@runCatching null

        var sampleSize = 1
        while ((w / sampleSize) > maxDim || (h / sampleSize) > maxDim) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        app.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }.getOrNull()

    fun loadBitmap(path: String): Bitmap? = runCatching {
        BitmapFactory.decodeFile(path)
    }.getOrNull()
}
