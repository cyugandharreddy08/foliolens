package com.scanforge.ai.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import java.io.FileOutputStream
import kotlin.coroutines.resume

object OcrAndPdfHelper {
    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun recognizeText(bitmap: Bitmap): String = suspendCancellableCoroutine { cont ->
        try {
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    if (cont.isActive) cont.resume(result.text.trim())
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume("")
                }
        } catch (_: Throwable) {
            if (cont.isActive) cont.resume("")
        }
    }

    fun exportPdf(context: Context, title: String, pagePaths: List<String>): File? {
        if (pagePaths.isEmpty()) return null
        val pdf = PdfDocument()
        try {
            pagePaths.forEachIndexed { idx, path ->
                val bmp = BitmapFactory.decodeFile(path) ?: return@forEachIndexed
                val pageInfo = PdfDocument.PageInfo.Builder(bmp.width, bmp.height, idx + 1).create()
                val page = pdf.startPage(pageInfo)
                page.canvas.drawBitmap(bmp, 0f, 0f, null)
                pdf.finishPage(page)
                bmp.recycle()
            }
            val outDir = File(context.filesDir, "exports").apply { mkdirs() }
            val safeName = title.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40).ifEmpty { "Scan" }
            val outFile = File(outDir, "${safeName}_${System.currentTimeMillis()}.pdf")
            FileOutputStream(outFile).use { pdf.writeTo(it) }
            return outFile
        } finally {
            pdf.close()
        }
    }

    /**
     * Renders page 1 of a PDF [uri] via [PdfRenderer] on a white background for OCR & thumbnailing.
     * Returns a pair of (rendered Bitmap, total pageCount), or null if unreadable/encrypted.
     */
    fun renderPdfFirstPageWithCount(
        context: Context,
        uri: Uri,
        maxDim: Int = 1400
    ): Pair<Bitmap, Int>? = runCatching {
        context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            PdfRenderer(pfd).use { renderer ->
                val totalPages = renderer.pageCount
                if (totalPages <= 0) return@use null
                renderer.openPage(0).use { page ->
                    val maxSide = maxOf(page.width, page.height).coerceAtLeast(1)
                    val scale = (maxDim.toFloat() / maxSide.toFloat()).coerceIn(0.5f, 2.5f)
                    val targetW = (page.width * scale).toInt().coerceAtLeast(1)
                    val targetH = (page.height * scale).toInt().coerceAtLeast(1)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    bmp.eraseColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bmp to totalPages
                }
            }
        }
    }.getOrNull()

    fun renderPdfFirstPage(context: Context, uri: Uri, maxDim: Int = 1400): Bitmap? =
        renderPdfFirstPageWithCount(context, uri, maxDim)?.first

    /**
     * Generates a synthetic realistic document bitmap for instant offline/emulator testing
     * when no physical camera is pointed at paper.
     */
    fun generateSampleDocumentBitmap(kind: Int): Pair<Bitmap, String> {
        val w = 900
        val h = 1200
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        // Dark desk background around angled white paper
        canvas.drawColor(Color.rgb(42, 46, 54))
        val paperPaint = Paint().apply { color = Color.rgb(248, 247, 242) }
        canvas.drawRect(80f, 90f, 820f, 1110f, paperPaint)

        val titlePaint = Paint().apply {
            color = Color.rgb(20, 30, 50)
            textSize = 42f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.rgb(45, 50, 60)
            textSize = 28f
            isAntiAlias = true
        }

        val lines = when (kind % 3) {
            0 -> listOf(
                "ACME CLOUD SYSTEMS INC.",
                "INVOICE #INV-2026-4092",
                "Date: 2026-12-04",
                "Bill To: engineering@scanforge.ai",
                "----------------------------------",
                "GPU Inference Cluster       \$340.00",
                "Vector Storage Tier         \$89.50",
                "Tax (GST 10%)               \$42.95",
                "TOTAL AMOUNT DUE:          \$472.45",
                "Status: PAID via Corporate Card"
            )
            1 -> listOf(
                "NON-DISCLOSURE AGREEMENT",
                "Contract Ref: NDA-2026-881",
                "Effective Date: 2026-11-15",
                "Between ScanForge Labs and Partner",
                "----------------------------------",
                "1. Confidential Information Clause",
                "2. Mutual Liability & Term (3 Years)",
                "3. Governing Law & Jurisdiction",
                "Authorized Signature: ___________",
                "Contact: legal@scanforge.ai"
            )
            else -> listOf(
                "RUST SYSTEMS ARCHITECTURE NOTES",
                "Lecture 12 - Zero-Copy JNI & SIMD",
                "Date: 2026-12-01",
                "----------------------------------",
                "- Homography 3x3 DLT perspective",
                "- Bradley-Roth O(1) binarization",
                "- Hybrid BM25 + 256d Cosine RRF",
                "- Incremental Rocchio ML Classifier",
                "Action Items: Benchmark latency < 1ms"
            )
        }

        lines.forEachIndexed { idx, line ->
            val y = 180f + idx * 65f
            canvas.drawText(line, 130f, y, if (idx == 0) titlePaint else bodyPaint)
        }

        val ocrFallback = lines.joinToString("\n")
        return bmp to ocrFallback
    }
}
