package com.scanforge.ai.rust

import android.graphics.Bitmap
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.nio.ByteBuffer

object RustBridge {
    init {
        System.loadLibrary("scanforge_core")
    }

    external fun initEngine(dataDir: String): String
    external fun detectQuad(rgba: ByteArray, width: Int, height: Int): FloatArray
    external fun warpAndEnhance(
        rgba: ByteArray,
        srcW: Int,
        srcH: Int,
        quadCoords: FloatArray,
        outW: Int,
        outH: Int,
        filterMode: Int
    ): ByteArray

    external fun upsertDocument(docJson: String): String
    external fun trainFeedback(
        docId: String,
        category: String,
        tagsJson: String,
        newTitle: String
    ): String

    external fun deleteDocument(docId: String): Boolean
    external fun searchDocuments(
        query: String,
        category: String,
        sortOrder: Int,
        limit: Int
    ): String

    external fun predictCategory(text: String): String
    external fun getEngineStats(): String
    external fun autoDiscoverCategories(): String

    fun bitmapToRgba(bitmap: Bitmap): ByteArray {
        val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        val buf = ByteBuffer.allocate(argb.byteCount)
        argb.copyPixelsToBuffer(buf)
        return buf.array()
    }

    fun rgbaToBitmap(rgba: ByteArray, width: Int, height: Int): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.copyPixelsFromBuffer(ByteBuffer.wrap(rgba))
        return bmp
    }
}

enum class FilterMode(val id: Int, val label: String) {
    ORIGINAL(0, "Original"),
    MAGIC_COLOR(1, "Magic Color"),
    BINARIZE(2, "B&W Scan"),
    GRAYSCALE(3, "Grayscale")
}

enum class SortOrder(val id: Int, val label: String) {
    RELEVANCE(0, "Relevance"),
    DATE_DESC(1, "Newest"),
    DATE_ASC(2, "Oldest"),
    TITLE_ASC(3, "Name A-Z"),
    CATEGORY_ASC(4, "Category"),
    PAGES_DESC(5, "Most Pages")
}

@Serializable
data class ExtractedEntities(
    val dates: List<String> = emptyList(),
    val amounts: List<String> = emptyList(),
    val emails: List<String> = emptyList(),
    val phones: List<String> = emptyList(),
    val ids: List<String> = emptyList()
)

@Serializable
data class DocumentInput(
    val id: String,
    val title: String,
    val category: String? = null,
    val tags: List<String> = emptyList(),
    @SerialName("ocr_text") val ocrText: String,
    @SerialName("created_at_ms") val createdAtMs: Long,
    @SerialName("page_count") val pageCount: Int,
    @SerialName("size_bytes") val sizeBytes: Long,
    @SerialName("thumbnail_path") val thumbnailPath: String,
    @SerialName("page_paths") val pagePaths: List<String>,
    val embedding: List<Float> = emptyList()
)

@Serializable
data class DocumentRecord(
    val id: String,
    val title: String,
    val category: String,
    @SerialName("category_confidence") val categoryConfidence: Float = 0f,
    val tags: List<String> = emptyList(),
    @SerialName("ocr_text") val ocrText: String = "",
    val summary: String = "",
    val entities: ExtractedEntities = ExtractedEntities(),
    @SerialName("created_at_ms") val createdAtMs: Long = 0L,
    @SerialName("updated_at_ms") val updatedAtMs: Long = 0L,
    @SerialName("page_count") val pageCount: Int = 1,
    @SerialName("size_bytes") val sizeBytes: Long = 0L,
    @SerialName("thumbnail_path") val thumbnailPath: String = "",
    @SerialName("page_paths") val pagePaths: List<String> = emptyList()
)

@Serializable
data class SearchHit(
    val doc: DocumentRecord,
    val score: Float = 0f,
    @SerialName("match_snippet") val matchSnippet: String = ""
)

@Serializable
data class SearchResponse(
    val hits: List<SearchHit> = emptyList(),
    @SerialName("total_indexed") val totalIndexed: Int = 0,
    @SerialName("latency_us") val latencyUs: Long = 0L
)

@Serializable
data class CategoryPrediction(
    val category: String = "General",
    val confidence: Float = 0f,
    @SerialName("runner_up") val runnerUp: String? = null,
    @SerialName("suggested_tags") val suggestedTags: List<String> = emptyList()
)

@Serializable
data class EngineStats(
    @SerialName("total_docs") val totalDocs: Int = 0,
    @SerialName("total_terms") val totalTerms: Int = 0,
    @SerialName("total_trained_docs") val totalTrainedDocs: Int = 0,
    @SerialName("user_feedback_count") val userFeedbackCount: Int = 0,
    val categories: List<List<kotlinx.serialization.json.JsonElement>> = emptyList()
)
