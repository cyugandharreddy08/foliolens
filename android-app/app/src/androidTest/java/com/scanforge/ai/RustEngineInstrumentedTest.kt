package com.scanforge.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.scanforge.ai.rust.DocumentInput
import com.scanforge.ai.rust.FilterMode
import com.scanforge.ai.rust.RustBridge
import com.scanforge.ai.rust.SearchResponse
import com.scanforge.ai.rust.SortOrder
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RustEngineInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    @Test
    fun jniRustPipelineAndUiSmokeTest() {
        // 1. Verify Rust JNI image quad detection + warp
        val w = 100
        val h = 120
        val rgba = ByteArray(w * h * 4) { 240.toByte() }
        val quad = RustBridge.detectQuad(rgba, w, h)
        assertEquals(8, quad.size)

        val warped = RustBridge.warpAndEnhance(rgba, w, h, quad, 64, 80, FilterMode.MAGIC_COLOR.id)
        assertEquals(64 * 80 * 4, warped.size)

        // 2. Verify Rust local ML + hybrid search via JNI
        val doc = DocumentInput(
            id = "e2e-doc-1",
            title = "Emulator E2E Invoice",
            category = null,
            tags = emptyList(),
            ocrText = "Invoice INV-991 Total $250.00 due 2026-12-10",
            createdAtMs = System.currentTimeMillis(),
            pageCount = 1,
            sizeBytes = 1024,
            thumbnailPath = "",
            pagePaths = emptyList()
        )
        RustBridge.upsertDocument(json.encodeToString(doc))

        val searchJson = RustBridge.searchDocuments("invioce", "All", SortOrder.RELEVANCE.id, 10)
        val resp = json.decodeFromString<SearchResponse>(searchJson)
        assertTrue(resp.hits.any { it.doc.id == "e2e-doc-1" })

        // 3. Dismiss storage permission prompt if shown, verify Compose UI renders & sample scan works
        runCatching { composeRule.onNodeWithText("Not Now").performClick() }
        composeRule.onNodeWithText("FolioLens").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Quick Sample Scan").performClick()
    }
}
