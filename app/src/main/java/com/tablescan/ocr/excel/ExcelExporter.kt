package com.tablescan.ocr.excel

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.tablescan.ocr.data.ExcelExportOptions
import com.tablescan.ocr.data.MergeMode
import com.tablescan.ocr.data.TableDocument
import com.tablescan.ocr.data.TableSheet
import com.tablescan.ocr.ocr.HybridOcrManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min

object ExcelExporter {

    private const val XLSX_MIME =
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    suspend fun exportToAppFile(
        context: Context,
        document: TableDocument,
        options: ExcelExportOptions
    ): File = withContext(Dispatchers.IO) {
        val sheetsToWrite = when (options.mergeMode) {
            MergeMode.SINGLE_SHEET -> if (document.sheets.size > 1) {
                listOf(HybridOcrManager.mergeSheetsIntoOne(document.sheets, options.fileName.take(28).ifBlank { "Data" }))
            } else {
                document.sheets
            }
            MergeMode.SEPARATE_SHEETS -> document.sheets
        }.ifEmpty {
            listOf(TableSheet(name = "Sheet 1", headers = listOf("Column 1"), rows = emptyList(), isRtl = options.rtlSheets))
        }

        val exportDir = File(context.filesDir, "exports").apply { mkdirs() }
        val safeName = sanitizeFileName(options.fileName.ifBlank { document.title })
        val finalName = if (safeName.endsWith(".xlsx", ignoreCase = true)) safeName else "$safeName.xlsx"
        val outFile = File(exportDir, finalName)

        val uniqueNames = makeUniqueSheetNames(sheetsToWrite.map { it.name })

        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            writeEntry(zip, "[Content_Types].xml", buildContentTypesXml(sheetsToWrite.size))
            writeEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeEntry(zip, "xl/workbook.xml", buildWorkbookXml(uniqueNames))
            writeEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheetsToWrite.size))
            writeEntry(zip, "xl/styles.xml", buildStylesXml(options))

            sheetsToWrite.forEachIndexed { idx, sheet ->
                val xml = buildWorksheetXml(sheet.normalized(), options)
                writeEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", xml)
            }
        }

        outFile
    }

    suspend fun saveToDownloads(context: Context, sourceFile: File): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val displayName = sourceFile.name
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                        put(MediaStore.Downloads.MIME_TYPE, XLSX_MIME)
                        put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/TableScan")
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("Cannot create download entry")
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: throw IllegalStateException("Cannot write download file")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    "Downloads/TableScan/$displayName"
                } else {
                    @Suppress("DEPRECATION")
                    val dir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                        "TableScan"
                    ).apply { mkdirs() }
                    val dest = File(dir, displayName)
                    sourceFile.copyTo(dest, overwrite = true)
                    dest.absolutePath
                }
            }
        }

    fun getShareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun createShareIntent(context: Context, file: File): Intent {
        val uri = getShareUri(context, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = XLSX_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_TITLE, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun createOpenIntent(context: Context, file: File): Intent {
        val uri = getShareUri(context, file)
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, XLSX_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun writeEntry(zip: ZipOutputStream, path: String, content: String) {
        zip.putNextEntry(ZipEntry(path))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypesXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        for (i in 1..sheetCount) {
            append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun buildRootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun buildWorkbookXml(sheetNames: List<String>): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheets>""")
        sheetNames.forEachIndexed { idx, name ->
            append("""<sheet name="${xmlEscape(name)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
        }
        append("""</sheets>""")
        append("""</workbook>""")
    }

    private fun buildWorkbookRelsXml(sheetCount: Int): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        for (i in 1..sheetCount) {
            append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
        }
        append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        append("""</Relationships>""")
    }

    /**
     * Style indices:
     * 0 = plain default
     * 1 = header (emerald fill, bold white text, centered, borders)
     * 2 = normal text cell (white fill, thin border, wrap, RTL/LTR aligned)
     * 3 = zebra text cell (soft mint fill, thin border, wrap, RTL/LTR aligned)
     * 4 = normal number cell
     * 5 = zebra number cell
     */
    private fun buildStylesXml(options: ExcelExportOptions): String {
        val align = if (options.rtlSheets) "right" else "left"
        val readingOrder = if (options.rtlSheets) "2" else "1"
        val headerFillId = if (options.styledHeaders) "2" else "0"
        val headerFontId = if (options.styledHeaders) "1" else "2"
        val borderId = if (options.styledHeaders) "1" else "0"
        val zebraFillId = if (options.styledHeaders && options.zebraStriping) "3" else "0"

        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="11"/><name val="Calibri"/><color rgb="FF1E293B"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>
    <font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF0F172A"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F766E"/><bgColor indexed="64"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFF0FDFA"/><bgColor indexed="64"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FFCBD5E1"/></left>
      <right style="thin"><color rgb="FFCBD5E1"/></right>
      <top style="thin"><color rgb="FFCBD5E1"/></top>
      <bottom style="thin"><color rgb="FFCBD5E1"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="6">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="$headerFontId" fillId="$headerFillId" borderId="$borderId" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" wrapText="1" readingOrder="$readingOrder"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="$borderId" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="$align" vertical="center" wrapText="1" readingOrder="$readingOrder"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="$zebraFillId" borderId="$borderId" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="$align" vertical="center" wrapText="1" readingOrder="$readingOrder"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="$borderId" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" readingOrder="1"/>
    </xf>
    <xf numFmtId="0" fontId="0" fillId="$zebraFillId" borderId="$borderId" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1">
      <alignment horizontal="center" vertical="center" readingOrder="1"/>
    </xf>
  </cellXfs>
</styleSheet>"""
    }

    private fun buildWorksheetXml(sheet: TableSheet, options: ExcelExportOptions): String = buildString {
        val colCount = sheet.columnCount
        val useRtl = options.rtlSheets
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")

        // Sheet view (RTL + optional freeze header row)
        val rtlAttr = if (useRtl) """ rightToLeft="1"""" else ""
        append("""<sheetViews><sheetView workbookViewId="0"$rtlAttr>""")
        if (options.freezeHeader) {
            append("""<pane ySplit="1" topLeftCell="A2" activePane="bottomLeft" state="frozen"/>""")
        }
        append("""</sheetView></sheetViews>""")

        // Auto column widths
        if (options.autoColumnWidth) {
            append("""<cols>""")
            for (c in 0 until colCount) {
                var maxLen = displayLength(sheet.headers.getOrElse(c) { "" })
                for (r in sheet.rows) {
                    maxLen = max(maxLen, displayLength(r.getOrElse(c) { "" }))
                }
                val width = min(52.0, max(11.0, maxLen * 1.28 + 3.5))
                append("""<col min="${c + 1}" max="${c + 1}" width="${"%.1f".format(java.util.Locale.US, width)}" customWidth="1"/>""")
            }
            append("""</cols>""")
        }

        append("""<sheetData>""")

        // Header row (Row 1)
        val headerHeight = if (options.styledHeaders) """ ht="26" customHeight="1"""" else ""
        append("""<row r="1"$headerHeight>""")
        for (c in 0 until colCount) {
            val ref = "${colLetter(c)}1"
            val value = sheet.headers.getOrElse(c) { "" }
            append(inlineStringCell(ref, 1, value))
        }
        append("""</row>""")

        // Body rows
        sheet.rows.forEachIndexed { rIdx, row ->
            val excelRow = rIdx + 2
            val isZebra = options.zebraStriping && rIdx % 2 == 1
            append("""<row r="$excelRow" ht="21" customHeight="1">""")
            for (c in 0 until colCount) {
                val ref = "${colLetter(c)}$excelRow"
                val raw = row.getOrElse(c) { "" }.trim()
                val num = if (options.detectNumbers) parseExcelNumber(raw) else null
                if (num != null) {
                    val style = if (isZebra) 5 else 4
                    append("""<c r="$ref" s="$style" t="n"><v>$num</v></c>""")
                } else {
                    val style = if (isZebra) 3 else 2
                    append(inlineStringCell(ref, style, raw))
                }
            }
            append("""</row>""")
        }

        append("""</sheetData>""")
        append("""</worksheet>""")
    }

    private fun inlineStringCell(ref: String, style: Int, value: String): String {
        val escaped = xmlEscape(value)
        return """<c r="$ref" s="$style" t="inlineStr"><is><t xml:space="preserve">$escaped</t></is></c>"""
    }

    private fun parseExcelNumber(raw: String): String? {
        if (raw.isEmpty()) return null
        // Convert Arabic-Indic digits if present
        val normalized = raw
            .replace('\u0660', '0').replace('\u0661', '1').replace('\u0662', '2')
            .replace('\u0663', '3').replace('\u0664', '4').replace('\u0665', '5')
            .replace('\u0666', '6').replace('\u0667', '7').replace('\u0668', '8')
            .replace('\u0669', '9')
            .replace('\u066B', '.')
            .replace('\u066C', ',')
            .replace(" ", "")

        // Preserve IDs/phone numbers with leading zero like "0551234567"
        val digitsOnly = normalized.removePrefix("-").removePrefix("+")
        if (digitsOnly.length > 1 && digitsOnly.startsWith("0") && !digitsOnly.startsWith("0.") && !digitsOnly.startsWith("0,")) {
            return null
        }

        // Handle thousand/decimal separators safely
        val candidate = when {
            Regex("""^[+-]?\d{1,3}(,\d{3})+(\.\d+)?$""").matches(normalized) -> normalized.replace(",", "")
            Regex("""^[+-]?\d+,\d+$""").matches(normalized) -> normalized.replace(",", ".")
            Regex("""^[+-]?\d+(\.\d+)?$""").matches(normalized) -> normalized
            else -> return null
        }
        val d = candidate.toDoubleOrNull() ?: return null
        if (!d.isFinite() || candidate.replace(".", "").replace("-", "").length > 14) return null
        return candidate
    }

    private fun displayLength(text: String): Double {
        var total = 0.0
        for (ch in text) {
            total += if (ch in '\u0600'..'\u06FF') 1.15 else 1.0
        }
        return total
    }

    private fun colLetter(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.insert(0, ('A' + (i % 26)))
            i = (i / 26) - 1
        }
        return sb.toString()
    }

    private fun xmlEscape(text: String): String = buildString(text.length) {
        for (ch in text) {
            when (ch) {
                '&' -> append("&amp;")
                '<' -> append("&lt;")
                '>' -> append("&gt;")
                '"' -> append("&quot;")
                '\'' -> append("&apos;")
                else -> {
                    // Strip illegal XML 1.0 control characters
                    val code = ch.code
                    if (code == 0x9 || code == 0xA || code == 0xD || code >= 0x20) {
                        append(ch)
                    }
                }
            }
        }
    }

    private fun sanitizeFileName(raw: String): String =
        raw.trim()
            .replace(Regex("""[\\/:*?"<>|]"""), "_")
            .replace(Regex("""\s+"""), "_")
            .take(64)
            .ifBlank { "TableScan_${System.currentTimeMillis()}" }

    private fun makeUniqueSheetNames(rawNames: List<String>): List<String> {
        val used = mutableSetOf<String>()
        return rawNames.mapIndexed { idx, raw ->
            val cleaned = raw
                .replace(Regex("""[:\\/?*\[\]]"""), " ")
                .trim()
                .ifBlank { "Sheet ${idx + 1}" }
                .take(31)
            var candidate = cleaned
            var counter = 2
            while (!used.add(candidate.lowercase())) {
                val suffix = " ($counter)"
                candidate = cleaned.take(31 - suffix.length) + suffix
                counter++
            }
            candidate
        }
    }
}
