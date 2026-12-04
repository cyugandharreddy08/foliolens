package com.scanforge.ai.ml

import android.content.Context
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder.TextEmbedderOptions
import com.google.mlkit.nl.entityextraction.Entity
import com.google.mlkit.nl.entityextraction.EntityExtraction
import com.google.mlkit.nl.entityextraction.EntityExtractorOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.sqrt

/**
 * 100% Pretrained On-Device ML Pipeline:
 * - Semantic Embeddings & Zero-Shot Categorization: Google MediaPipe Universal Sentence Encoder (universal_sentence_encoder.tflite)
 * - Entity Extraction: Google ML Kit Entity Extraction
 */
class PretrainedMlHelper(private val context: Context) {
    private val embedder: TextEmbedder? by lazy {
        runCatching {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("universal_sentence_encoder.tflite")
                .build()
            val options = TextEmbedderOptions.builder()
                .setBaseOptions(baseOptions)
                .setL2Normalize(true)
                .build()
            TextEmbedder.createFromOptions(context, options)
        }.getOrNull()
    }

    private val entityExtractor by lazy {
        EntityExtraction.getClient(
            EntityExtractorOptions.Builder(EntityExtractorOptions.ENGLISH).build()
        )
    }

    private val categoryDescriptions = mapOf(
        "Receipts & Invoices" to "invoice receipt bill payment total amount due tax merchant store",
        "IDs & Cards" to "passport driver license national identity card birth date expiry",
        "Contracts & Legal" to "agreement contract terms conditions signature nda legal liability",
        "Notes & Whiteboard" to "meeting notes agenda todo lecture summary brainstorm action items",
        "Medical & Health" to "prescription patient diagnosis clinic doctor pharmacy lab report",
        "Academic & Books" to "chapter abstract theorem research paper university journal bibliography"
    )

    private val categoryEmbeddings: Map<String, FloatArray> by lazy {
        categoryDescriptions.mapValues { (_, desc) -> embed(desc) }
    }

    fun embed(text: String): FloatArray {
        val clean = text.trim().take(2000)
        if (clean.isEmpty()) return FloatArray(0)
        val raw = runCatching {
            embedder?.embed(clean)?.embeddingResult()?.embeddings()?.firstOrNull()?.floatEmbedding()
        }.getOrNull() ?: return FloatArray(0)
        return l2Normalize(raw)
    }

    fun classifyWithPretrainedEmbeddings(text: String): Pair<String, Float> {
        val docEmb = embed(text)
        if (docEmb.isEmpty()) return "General" to 0.5f
        var bestCat = "General"
        var bestSim = -1f
        for ((cat, catEmb) in categoryEmbeddings) {
            if (catEmb.size == docEmb.size) {
                val sim = dot(docEmb, catEmb)
                if (sim > bestSim) {
                    bestSim = sim
                    bestCat = cat
                }
            }
        }
        val confidence = ((bestSim + 1f) * 0.5f).coerceIn(0f, 0.99f)
        return bestCat to confidence
    }

    suspend fun extractEntities(text: String): Map<String, List<String>> =
        suspendCancellableCoroutine { cont ->
            if (text.isBlank()) {
                cont.resume(emptyMap())
                return@suspendCancellableCoroutine
            }
            entityExtractor.downloadModelIfNeeded()
                .addOnSuccessListener {
                    entityExtractor.annotate(text.take(4000))
                        .addOnSuccessListener { annotations ->
                            val dates = mutableListOf<String>()
                            val amounts = mutableListOf<String>()
                            val emails = mutableListOf<String>()
                            val phones = mutableListOf<String>()
                            for (ann in annotations) {
                                val raw = ann.annotatedText
                                for (entity in ann.entities) {
                                    when (entity.type) {
                                        Entity.TYPE_DATE_TIME -> if (raw !in dates) dates.add(raw)
                                        Entity.TYPE_MONEY -> if (raw !in amounts) amounts.add(raw)
                                        Entity.TYPE_EMAIL -> if (raw !in emails) emails.add(raw)
                                        Entity.TYPE_PHONE -> if (raw !in phones) phones.add(raw)
                                    }
                                }
                            }
                            if (cont.isActive) {
                                cont.resume(
                                    mapOf(
                                        "dates" to dates,
                                        "amounts" to amounts,
                                        "emails" to emails,
                                        "phones" to phones
                                    )
                                )
                            }
                        }
                        .addOnFailureListener {
                            if (cont.isActive) cont.resume(emptyMap())
                        }
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(emptyMap())
                }
        }

    private fun dot(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) s += a[i] * b[i]
        return s
    }

    private fun l2Normalize(v: FloatArray): FloatArray {
        var normSq = 0f
        for (x in v) normSq += x * x
        val norm = sqrt(normSq)
        if (norm < 1e-6f) return v
        return FloatArray(v.size) { i -> v[i] / norm }
    }
}
