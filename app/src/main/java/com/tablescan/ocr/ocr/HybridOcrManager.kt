package com.tablescan.ocr.ocr

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.tablescan.ocr.data.AppSettings
import com.tablescan.ocr.data.OcrEngineMode
import com.tablescan.ocr.data.PendingImage
import com.tablescan.ocr.data.TableSheet
import com.tablescan.ocr.image.ImageProcessor
import java.util.UUID

data class OcrBatchResult(
    val sheets: List<TableSheet>,
    val engineUsed: String,
    val thumbnailPath: String?,
    val warningMessage: String? = null
)

class HybridOcrManager(private val context: Context) {

    private val tesseractEngine = TesseractOcrEngine(context)
    private val geminiEngine = GeminiOcrEngine()

    fun isNetworkAvailable(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    suspend fun testGeminiConnection(apiKey: String, model: String): Result<String> =
        geminiEngine.testConnection(apiKey, model)

    suspend fun processBatch(
        images: List<PendingImage>,
        settings: AppSettings,
        overrideMode: OcrEngineMode = settings.ocrMode,
        sheetLabelProvider: (Int) -> String,
        onProgress: (current: Int, total: Int, engineLabel: String) -> Unit,
        onPreparingOffline: () -> Unit
    ): OcrBatchResult {
        val useGemini = when (overrideMode) {
            OcrEngineMode.ONLINE -> true
            OcrEngineMode.OFFLINE -> false
            OcrEngineMode.HYBRID -> settings.geminiApiKey.isNotBlank() && isNetworkAvailable()
        }

        val sheets = mutableListOf<TableSheet>()
        var thumbPath: String? = null
        var fellBackToOffline = false
        var lastWarning: String? = null
        val usedEngines = mutableSetOf<String>()

        images.forEachIndexed { idx, pending ->
            val engineLabel = if (useGemini && !fellBackToOffline) "Gemini AI" else "Tesseract"
            onProgress(idx + 1, images.size, engineLabel)

            val bitmap = ImageProcessor.processForOcr(context, pending)
                ?: throw IllegalStateException("Failed to load image ${idx + 1}")

            try {
                if (idx == 0) {
                    thumbPath = ImageProcessor.saveThumbnail(context, bitmap)
                }

                val defaultSheetName = sheetLabelProvider(idx + 1)
                val sheet = if (useGemini && !fellBackToOffline) {
                    try {
                        val s = geminiEngine.recognizeTable(
                            bitmap = bitmap,
                            apiKey = settings.geminiApiKey,
                            model = settings.geminiModel,
                            sheetName = defaultSheetName
                        )
                        usedEngines.add("gemini")
                        s
                    } catch (e: Exception) {
                        if (overrideMode == OcrEngineMode.ONLINE) {
                            throw e
                        }
                        fellBackToOffline = true
                        lastWarning = e.message
                        onProgress(idx + 1, images.size, "Tesseract")
                        val offlineSheet = tesseractEngine.recognizeTable(
                            bitmap = bitmap,
                            preset = settings.offlineLangPreset,
                            sheetName = defaultSheetName,
                            onPreparing = onPreparingOffline
                        )
                        usedEngines.add("offline")
                        offlineSheet
                    }
                } else {
                    val offlineSheet = tesseractEngine.recognizeTable(
                        bitmap = bitmap,
                        preset = settings.offlineLangPreset,
                        sheetName = defaultSheetName,
                        onPreparing = onPreparingOffline
                    )
                    usedEngines.add("offline")
                    offlineSheet
                }

                sheets.add(sheet.copy(id = UUID.randomUUID().toString()))
            } finally {
                bitmap.recycle()
            }
        }

        val engineSummary = when {
            usedEngines.size > 1 -> "hybrid"
            usedEngines.contains("gemini") -> "gemini"
            else -> "offline"
        }

        return OcrBatchResult(
            sheets = sheets,
            engineUsed = engineSummary,
            thumbnailPath = thumbPath,
            warningMessage = lastWarning
        )
    }

    companion object {
        fun mergeSheetsIntoOne(sheets: List<TableSheet>, mergedName: String): TableSheet {
            if (sheets.isEmpty()) {
                return TableSheet(name = mergedName, headers = listOf("Column 1"), rows = emptyList())
            }
            if (sheets.size == 1) {
                return sheets.first().copy(name = mergedName)
            }

            val base = sheets.first().normalized()
            val maxCols = sheets.maxOf { it.columnCount }
            val mergedHeaders = if (base.headers.size < maxCols) {
                base.headers + List(maxCols - base.headers.size) { "C${base.headers.size + it + 1}" }
            } else {
                base.headers
            }
            val normFirstHeaders = mergedHeaders.map { it.trim().lowercase() }
            val allRows = mutableListOf<List<String>>()
            base.rows.forEach { r -> allRows.add(padRow(r, maxCols)) }

            for (sheet in sheets.drop(1)) {
                val s = sheet.normalized()
                val sameHeaders = s.headers.map { it.trim().lowercase() } == normFirstHeaders
                if (!sameHeaders && s.headers.any { it.isNotBlank() }) {
                    // Preserve differing header row as a separator row if columns don't match
                    allRows.add(padRow(s.headers, maxCols))
                }
                s.rows.forEach { r -> allRows.add(padRow(r, maxCols)) }
            }

            return TableSheet(
                name = mergedName,
                headers = mergedHeaders,
                rows = allRows,
                isRtl = base.isRtl,
                sourceEngine = base.sourceEngine
            ).normalized()
        }

        private fun padRow(row: List<String>, targetSize: Int): List<String> =
            if (row.size >= targetSize) row.take(targetSize)
            else row + List(targetSize - row.size) { "" }
    }
}
