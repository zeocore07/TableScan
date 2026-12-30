package com.tablescan.ocr.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Rect
import com.googlecode.tesseract.android.TessBaseAPI
import com.tablescan.ocr.data.OfflineLangPreset
import com.tablescan.ocr.data.TableSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class TesseractOcrEngine(private val context: Context) {

    private data class WordBox(
        val text: String,
        val rect: Rect,
        val confidence: Float
    ) {
        val centerX: Float get() = (rect.left + rect.right) / 2f
        val centerY: Float get() = (rect.top + rect.bottom) / 2f
        val height: Int get() = max(1, rect.height())
        val width: Int get() = max(1, rect.width())
    }

    suspend fun ensureTessDataReady(onStatus: (() -> Unit)? = null): File = withContext(Dispatchers.IO) {
        val dataRoot = File(context.filesDir, "tesseract")
        val tessDir = File(dataRoot, "tessdata").apply { mkdirs() }
        val langs = listOf("ara.traineddata", "fra.traineddata", "eng.traineddata")
        var copiedAny = false
        for (fileName in langs) {
            val outFile = File(tessDir, fileName)
            if (!outFile.exists() || outFile.length() < 10_000L) {
                if (!copiedAny) {
                    onStatus?.invoke()
                    copiedAny = true
                }
                context.assets.open("tessdata/$fileName").use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output)
                    }
                }
            }
        }
        dataRoot
    }

    suspend fun recognizeTable(
        bitmap: Bitmap,
        preset: OfflineLangPreset,
        sheetName: String,
        onPreparing: (() -> Unit)? = null
    ): TableSheet = withContext(Dispatchers.IO) {
        val dataRoot = ensureTessDataReady(onPreparing)
        val tess = TessBaseAPI()
        try {
            val initialized = tess.init(dataRoot.absolutePath, preset.tessCode, TessBaseAPI.OEM_LSTM_ONLY)
            if (!initialized) {
                // Fallback to default engine mode if LSTM init fails
                tess.init(dataRoot.absolutePath, preset.tessCode)
            }
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            tess.setVariable("preserve_interword_spaces", "1")
            tess.setImage(bitmap)

            // Trigger recognition
            val fullText = tess.utF8Text ?: ""
            val words = mutableListOf<WordBox>()
            val iterator = tess.resultIterator
            if (iterator != null) {
                iterator.begin()
                do {
                    val wordText = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)?.trim()
                    val rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    val conf = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    if (!wordText.isNullOrBlank() && rect != null && rect.width() > 2 && rect.height() > 2 && conf >= 18f) {
                        val cleaned = cleanArtifactTokens(wordText)
                        if (cleaned.isNotBlank()) {
                            words.add(WordBox(cleaned, rect, conf))
                        }
                    }
                } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
                iterator.delete()
            }

            if (words.isNotEmpty()) {
                reconstructTableFromWords(words, bitmap.width, sheetName)
            } else {
                reconstructTableFromPlainText(fullText, sheetName)
            }
        } finally {
            tess.recycle()
        }
    }

    private fun reconstructTableFromWords(
        words: List<WordBox>,
        imageWidth: Int,
        sheetName: String
    ): TableSheet {
        val isRtl = isMostlyArabic(words.joinToString(" ") { it.text })

        // Compute median word height for adaptive row tolerance
        val heights = words.map { it.height }.sorted()
        val medianH = heights[heights.size / 2].coerceIn(10, 120)
        val rowTolerance = max(8f, medianH * 0.58f)

        // 1. Group words into horizontal rows
        val sortedByY = words.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<WordBox>>()
        for (word in sortedByY) {
            val matchingRow = rows.lastOrNull { row ->
                val avgY = row.map { it.centerY }.average().toFloat()
                val verticalOverlap = min(word.rect.bottom, row.maxOf { it.rect.bottom }) -
                    max(word.rect.top, row.minOf { it.rect.top })
                abs(word.centerY - avgY) <= rowTolerance || verticalOverlap > medianH * 0.45f
            }
            if (matchingRow != null) {
                matchingRow.add(word)
            } else {
                rows.add(mutableListOf(word))
            }
        }

        // Remove noise single-punctuation rows
        val cleanRows = rows.filter { row ->
            row.any { w -> w.text.any { it.isLetterOrDigit() } }
        }
        if (cleanRows.isEmpty()) {
            return TableSheet(
                name = sheetName,
                headers = listOf(if (isRtl) "عمود 1" else "Column 1"),
                rows = listOf(listOf("")),
                isRtl = isRtl,
                sourceEngine = "offline"
            )
        }

        // 2. Detect table columns via horizontal occupancy histogram + gutter detection
        val bins = 200
        val safeW = max(1, imageWidth)
        val occupancy = IntArray(bins)
        for (row in cleanRows) {
            val covered = BooleanArray(bins)
            for (w in row) {
                val start = ((w.rect.left.toFloat() / safeW) * bins).toInt().coerceIn(0, bins - 1)
                val end = ((w.rect.right.toFloat() / safeW) * bins).toInt().coerceIn(start, bins - 1)
                for (b in start..end) covered[b] = true
            }
            for (b in 0 until bins) {
                if (covered[b]) occupancy[b]++
            }
        }

        val minRowSupport = max(1, (cleanRows.size * 0.14f).toInt())
        val active = BooleanArray(bins) { occupancy[it] >= minRowSupport }

        // Find contiguous column intervals separated by empty gutters
        val intervals = mutableListOf<IntRange>()
        var startBin = -1
        for (b in 0 until bins) {
            if (active[b]) {
                if (startBin == -1) startBin = b
            } else if (startBin != -1) {
                intervals.add(startBin until b)
                startBin = -1
            }
        }
        if (startBin != -1) intervals.add(startBin until bins)

        // Merge intervals separated by tiny gaps (normal word spacing within a cell)
        val mergedIntervals = mutableListOf<IntRange>()
        val minGutterBins = if (cleanRows.size >= 4) 3 else 4
        for (interval in intervals) {
            if (mergedIntervals.isEmpty()) {
                mergedIntervals.add(interval)
            } else {
                val prev = mergedIntervals.last()
                val gap = interval.first - prev.last - 1
                if (gap < minGutterBins) {
                    mergedIntervals[mergedIntervals.lastIndex] = prev.first..interval.last
                } else {
                    mergedIntervals.add(interval)
                }
            }
        }

        // Convert bin intervals to pixel boundaries; fall back to gap-based row splitting if <=1 column found
        val rawGrid: List<List<String>> = if (mergedIntervals.size >= 2) {
            val colRanges = mergedIntervals.map { r ->
                val pxStart = (r.first.toFloat() / bins) * safeW
                val pxEnd = ((r.last + 1).toFloat() / bins) * safeW
                pxStart..pxEnd
            }
            val orderedCols = if (isRtl) colRanges.reversed() else colRanges

            cleanRows.map { row ->
                val cells = Array(orderedCols.size) { mutableListOf<WordBox>() }
                for (w in row) {
                    var bestCol = 0
                    var bestDist = Float.MAX_VALUE
                    orderedCols.forEachIndexed { idx, range ->
                        val dist = when {
                            w.centerX in range -> 0f
                            w.centerX < range.start -> range.start - w.centerX
                            else -> w.centerX - range.endInclusive
                        }
                        if (dist < bestDist) {
                            bestDist = dist
                            bestCol = idx
                        }
                    }
                    cells[bestCol].add(w)
                }
                cells.map { cellWords -> joinCellWords(cellWords, isRtl) }
            }
        } else {
            // Fallback: split each row on horizontal gaps larger than 1.6x median word height
            val gapThreshold = max(18f, medianH * 1.45f)
            val splitRows = cleanRows.map { row ->
                val visual = row.sortedBy { it.rect.left }
                val chunks = mutableListOf<MutableList<WordBox>>()
                for (w in visual) {
                    val last = chunks.lastOrNull()
                    if (last == null) {
                        chunks.add(mutableListOf(w))
                    } else {
                        val gap = w.rect.left - last.last().rect.right
                        if (gap > gapThreshold) {
                            chunks.add(mutableListOf(w))
                        } else {
                            last.add(w)
                        }
                    }
                }
                val cellStrings = chunks.map { joinCellWords(it, isRtl) }
                if (isRtl) cellStrings.reversed() else cellStrings
            }
            val maxCols = splitRows.maxOfOrNull { it.size } ?: 1
            splitRows.map { r -> if (r.size < maxCols) r + List(maxCols - r.size) { "" } else r }
        }

        // Drop completely empty columns
        val colCount = rawGrid.maxOfOrNull { it.size } ?: 1
        val nonEmptyCols = (0 until colCount).filter { c -> rawGrid.any { it.getOrNull(c)?.isNotBlank() == true } }
        val compacted = if (nonEmptyCols.isEmpty()) {
            rawGrid
        } else {
            rawGrid.map { row -> nonEmptyCols.map { c -> row.getOrElse(c) { "" } } }
        }

        val finalCols = compacted.maxOfOrNull { it.size } ?: 1
        val headers: List<String>
        val body: List<List<String>>
        if (compacted.size >= 2) {
            headers = compacted.first().mapIndexed { idx, value ->
                value.ifBlank { if (isRtl) "عمود ${idx + 1}" else "Col ${idx + 1}" }
            }
            body = compacted.drop(1)
        } else {
            headers = List(finalCols) { idx -> if (isRtl) "عمود ${idx + 1}" else "Col ${idx + 1}" }
            body = compacted
        }

        return TableSheet(
            name = sheetName,
            headers = headers,
            rows = body.ifEmpty { listOf(List(finalCols) { "" }) },
            isRtl = isRtl,
            sourceEngine = "offline"
        ).normalized()
    }

    private fun joinCellWords(words: List<WordBox>, tableIsRtl: Boolean): String {
        if (words.isEmpty()) return ""
        val cellRtl = isMostlyArabic(words.joinToString(" ") { it.text }) || tableIsRtl
        val ordered = if (cellRtl) {
            words.sortedByDescending { it.rect.right }
        } else {
            words.sortedBy { it.rect.left }
        }
        return ordered.joinToString(" ") { it.text }.trim()
    }

    private fun reconstructTableFromPlainText(text: String, sheetName: String): TableSheet {
        val lines = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        val isRtl = isMostlyArabic(text)
        if (lines.isEmpty()) {
            return TableSheet(
                name = sheetName,
                headers = listOf(if (isRtl) "عمود 1" else "Column 1"),
                rows = emptyList(),
                isRtl = isRtl,
                sourceEngine = "offline"
            )
        }
        val parsed = lines.map { line ->
            line.split(Regex("\\t+|\\s{2,}|\\|+")).map { it.trim() }.filter { it.isNotBlank() }
        }.filter { it.isNotEmpty() }

        val maxCols = parsed.maxOfOrNull { it.size } ?: 1
        val normalized = parsed.map { r -> r + List(maxCols - r.size) { "" } }
        return if (normalized.size >= 2) {
            TableSheet(
                name = sheetName,
                headers = normalized.first(),
                rows = normalized.drop(1),
                isRtl = isRtl,
                sourceEngine = "offline"
            ).normalized()
        } else {
            TableSheet(
                name = sheetName,
                headers = List(maxCols) { if (isRtl) "عمود ${it + 1}" else "Col ${it + 1}" },
                rows = normalized,
                isRtl = isRtl,
                sourceEngine = "offline"
            ).normalized()
        }
    }

    private fun cleanArtifactTokens(token: String): String {
        // Drop standalone table border characters detected as OCR noise
        val stripped = token.replace(Regex("^[|\\[\\]{}_—–=+]+$"), "")
        return stripped.trim()
    }

    companion object {
        fun isMostlyArabic(text: String): Boolean {
            var ar = 0
            var lat = 0
            for (ch in text) {
                when {
                    ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\u08A0'..'\u08FF' -> ar++
                    ch in 'A'..'Z' || ch in 'a'..'z' -> lat++
                }
            }
            return ar > 0 && ar >= lat / 2
        }
    }
}
