package com.scanforge.ai.viewmodel

import android.app.Application
import android.content.ContentUris
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.scanforge.ai.ml.PretrainedMlHelper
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
    private val pretrainedMl by lazy { PretrainedMlHelper(app) }
    private var sampleCounter = 0
    private var hasAutoScannedStorage = false

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val _pendingScan = MutableStateFlow<PendingScan?>(null)
    val pendingScan: StateFlow<PendingScan?> = _pendingScan.asStateFlow()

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
                100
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

    fun discardPendingScan() {
        _pendingScan.value = null
    }

    fun commitPendingScan(customTitle: String = "", onDone: (DocumentRecord?) -> Unit = {}) {
        val pending = _pendingScan.value ?: return
        val preview = pending.previewBitmap ?: return
        viewModelScope.launch(Dispatchers.IO) {
            _uiState.value = _uiState.value.copy(isProcessing = true)
            val docId = UUID.randomUUID().toString()
            val pageFile = File(scansDir, "${docId}_p1.png")
            FileOutputStream(pageFile).use { fos ->
                preview.compress(Bitmap.CompressFormat.PNG, 95, fos)
            }

            val mlKitText = OcrAndPdfHelper.recognizeText(preview)
            val ocrText = mlKitText.ifBlank { pending.fallbackOcr }
            val inferredTitle = customTitle.trim().ifEmpty {
                ocrText.lineSequence().firstOrNull { it.isNotBlank() }?.take(42)?.trim()
                    ?: "Scanned Document"
            }

            val combined = "$inferredTitle $ocrText"
            val (pretrainedCat, _) = pretrainedMl.classifyWithPretrainedEmbeddings(combined)
            val pretrainedEmb = pretrainedMl.embed(combined).toList()

            val input = DocumentInput(
                id = docId,
                title = inferredTitle,
                category = pretrainedCat.takeIf { it != "General" },
                tags = emptyList(),
                ocrText = ocrText,
                createdAtMs = System.currentTimeMillis(),
                pageCount = 1,
                sizeBytes = pageFile.length(),
                thumbnailPath = pageFile.absolutePath,
                pagePaths = listOf(pageFile.absolutePath),
                embedding = pretrainedEmb
            )
            val recordJson = RustBridge.upsertDocument(json.encodeToString(input))
            val record = runCatching { json.decodeFromString<DocumentRecord>(recordJson) }.getOrNull()

            _pendingScan.value = null
            _uiState.value = _uiState.value.copy(
                isProcessing = false,
                statusBanner = record?.let { "Indexed & trained ML as '${it.category}'" }
            )
            refreshSearch()
            withContext(Dispatchers.Main) {
                onDone(record)
            }
        }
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
                val combined = "$title $ocrText"
                val (pretrainedCat, _) = pretrainedMl.classifyWithPretrainedEmbeddings(combined)
                val pretrainedEmb = pretrainedMl.embed(combined).toList()
                val input = DocumentInput(
                    id = docId,
                    title = title,
                    category = pretrainedCat.takeIf { it != "General" },
                    tags = emptyList(),
                    ocrText = ocrText,
                    createdAtMs = System.currentTimeMillis(),
                    pageCount = savedPaths.size,
                    sizeBytes = totalBytes,
                    thumbnailPath = savedPaths.first(),
                    pagePaths = savedPaths,
                    embedding = pretrainedEmb
                )
                val recordJson = RustBridge.upsertDocument(json.encodeToString(input))
                val record = runCatching { json.decodeFromString<DocumentRecord>(recordJson) }.getOrNull()
                _uiState.value = _uiState.value.copy(
                    isProcessing = false,
                    statusBanner = record?.let { "ML Kit + Rust indexed '${it.category}' (${it.pageCount}p)" }
                )
                refreshSearch()
            } else {
                _uiState.value = _uiState.value.copy(isProcessing = false)
            }
        }
    }

    /**
     * Automatically scans device storage images after storage permission is granted,
     * runs ML Kit OCR + Pretrained Universal Sentence Encoder classification,
     * and indexes + sorts all readable documents in the Rust engine.
     */
    fun scanDeviceStorageAndSort(maxItems: Int = 25) {
        if (hasAutoScannedStorage) return
        hasAutoScannedStorage = true
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            _uiState.value = _uiState.value.copy(
                isProcessing = true,
                statusBanner = "Reading & auto-sorting device documents..."
            )
            val projection = arrayOf(
                MediaStore.Images.Media._ID,
                MediaStore.Images.Media.DISPLAY_NAME,
                MediaStore.Images.Media.DATE_ADDED,
                MediaStore.Images.Media.SIZE
            )
            val sortOrder = "${MediaStore.Images.Media.DATE_ADDED} DESC"
            var indexedCount = 0

            runCatching {
                app.contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    projection,
                    null,
                    null,
                    sortOrder
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME)
                    val dateCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
                    val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.SIZE)

                    var checked = 0
                    while (cursor.moveToNext() && checked < maxItems) {
                        checked++
                        val mediaId = cursor.getLong(idCol)
                        val displayName = cursor.getString(nameCol) ?: "Doc_$mediaId"
                        val dateSec = cursor.getLong(dateCol)
                        val sizeBytes = cursor.getLong(sizeCol)
                        val docId = "media_$mediaId"

                        val uri = ContentUris.withAppendedId(
                            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                            mediaId
                        )

                        val bmp = app.contentResolver.openInputStream(uri)?.use { stream ->
                            val opts = BitmapFactory.Options().apply { inSampleSize = 2 }
                            BitmapFactory.decodeStream(stream, null, opts)
                        } ?: continue

                        val ocrText = OcrAndPdfHelper.recognizeText(bmp)
                        if (ocrText.length >= 12) {
                            val pageFile = File(scansDir, "${docId}_p1.png")
                            if (!pageFile.exists()) {
                                FileOutputStream(pageFile).use { fos ->
                                    bmp.compress(Bitmap.CompressFormat.PNG, 90, fos)
                                }
                            }
                            val combined = "$displayName $ocrText"
                            val (cat, _) = pretrainedMl.classifyWithPretrainedEmbeddings(combined)
                            val emb = pretrainedMl.embed(combined).toList()
                            val input = DocumentInput(
                                id = docId,
                                title = displayName.substringBeforeLast('.').ifBlank { displayName },
                                category = cat.takeIf { it != "General" },
                                tags = emptyList(),
                                ocrText = ocrText,
                                createdAtMs = if (dateSec > 0) dateSec * 1000L else System.currentTimeMillis(),
                                pageCount = 1,
                                sizeBytes = sizeBytes.coerceAtLeast(pageFile.length()),
                                thumbnailPath = pageFile.absolutePath,
                                pagePaths = listOf(pageFile.absolutePath),
                                embedding = emb
                            )
                            RustBridge.upsertDocument(json.encodeToString(input))
                            indexedCount++
                        }
                        bmp.recycle()
                    }
                }
            }

            _uiState.value = _uiState.value.copy(
                isProcessing = false,
                statusBanner = if (indexedCount > 0) {
                    "Auto-read & sorted $indexedCount device documents"
                } else {
                    "Storage connected • Ready to scan & sort"
                }
            )
            refreshSearch()
        }
    }

    fun loadBitmap(path: String): Bitmap? = runCatching {
        BitmapFactory.decodeFile(path)
    }.getOrNull()
}
