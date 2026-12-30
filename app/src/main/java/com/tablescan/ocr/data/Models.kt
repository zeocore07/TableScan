package com.tablescan.ocr.data

import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class AppLanguage(val code: String, val isRtl: Boolean) {
    AR("ar", true),
    FR("fr", false),
    EN("en", false);

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code == code } ?: AR
    }
}

enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        fun fromKey(key: String?): ThemeMode =
            entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

enum class OcrEngineMode(val key: String) {
    HYBRID("hybrid"),
    OFFLINE("offline"),
    ONLINE("online");

    companion object {
        fun fromKey(key: String?): OcrEngineMode =
            entries.firstOrNull { it.key == key } ?: HYBRID
    }
}

enum class OfflineLangPreset(val tessCode: String) {
    AR_FR_EN("ara+fra+eng"),
    AR_ONLY("ara"),
    FR_EN("fra+eng");

    companion object {
        fun fromTessCode(code: String?): OfflineLangPreset =
            entries.firstOrNull { it.tessCode == code } ?: AR_FR_EN
    }
}

enum class MergeMode(val key: String) {
    SINGLE_SHEET("single"),
    SEPARATE_SHEETS("separate");

    companion object {
        fun fromKey(key: String?): MergeMode =
            entries.firstOrNull { it.key == key } ?: SINGLE_SHEET
    }
}

enum class ImageFilter(val key: String) {
    ORIGINAL("original"),
    ENHANCED("enhanced"),
    GRAYSCALE("grayscale"),
    BLACK_WHITE("bw")
}

data class NormalizedCropRect(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f
) {
    fun isFullImage(): Boolean =
        left <= 0.005f && top <= 0.005f && right >= 0.995f && bottom >= 0.995f

    fun clamped(): NormalizedCropRect {
        val l = left.coerceIn(0f, 0.9f)
        val t = top.coerceIn(0f, 0.9f)
        val r = right.coerceIn(l + 0.08f, 1f)
        val b = bottom.coerceIn(t + 0.08f, 1f)
        return NormalizedCropRect(l, t, r, b)
    }
}

data class PendingImage(
    val id: String = UUID.randomUUID().toString(),
    val uri: Uri,
    val rotationDegrees: Int = 0,
    val cropRect: NormalizedCropRect = NormalizedCropRect(),
    val filter: ImageFilter = ImageFilter.ENHANCED,
    val contrast: Float = 1.25f,
    val brightness: Float = 8f,
    val threshold: Int = 148
)

data class TableSheet(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val headers: List<String>,
    val rows: List<List<String>>,
    val isRtl: Boolean = true,
    val sourceEngine: String = "offline"
) {
    val columnCount: Int
        get() = maxOf(headers.size, rows.maxOfOrNull { it.size } ?: 0, 1)

    fun normalized(): TableSheet {
        val cols = columnCount
        val normHeaders = if (headers.size == cols) headers else headers + List(cols - headers.size) { "C${headers.size + it + 1}" }
        val normRows = rows.map { r ->
            if (r.size == cols) r else r + List(cols - r.size) { "" }
        }
        return copy(headers = normHeaders, rows = normRows)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("isRtl", isRtl)
        put("sourceEngine", sourceEngine)
        put("headers", JSONArray(headers))
        put("rows", JSONArray().apply {
            rows.forEach { row -> put(JSONArray(row)) }
        })
    }

    companion object {
        fun fromJson(obj: JSONObject): TableSheet {
            val hArr = obj.optJSONArray("headers") ?: JSONArray()
            val headers = List(hArr.length()) { hArr.optString(it, "") }
            val rArr = obj.optJSONArray("rows") ?: JSONArray()
            val rows = List(rArr.length()) { rIdx ->
                val rowArr = rArr.optJSONArray(rIdx) ?: JSONArray()
                List(rowArr.length()) { cIdx -> rowArr.optString(cIdx, "") }
            }
            return TableSheet(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Sheet 1"),
                headers = headers,
                rows = rows,
                isRtl = obj.optBoolean("isRtl", true),
                sourceEngine = obj.optString("sourceEngine", "offline")
            ).normalized()
        }
    }
}

data class TableDocument(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val sheets: List<TableSheet>,
    val engineUsed: String = "offline",
    val mergeMode: MergeMode = MergeMode.SEPARATE_SHEETS,
    val thumbnailPath: String? = null,
    val lastExportPath: String? = null
) {
    val totalRows: Int get() = sheets.sumOf { it.rows.size }
    val maxColumns: Int get() = sheets.maxOfOrNull { it.columnCount } ?: 0

    fun sheetsToJson(): String = JSONArray().apply {
        sheets.forEach { put(it.toJson()) }
    }.toString()

    companion object {
        fun sheetsFromJson(json: String): List<TableSheet> {
            return runCatching {
                val arr = JSONArray(json)
                List(arr.length()) { TableSheet.fromJson(arr.getJSONObject(it)) }
            }.getOrDefault(emptyList())
        }
    }
}

data class ExcelExportOptions(
    val fileName: String,
    val mergeMode: MergeMode = MergeMode.SEPARATE_SHEETS,
    val rtlSheets: Boolean = true,
    val styledHeaders: Boolean = true,
    val autoColumnWidth: Boolean = true,
    val detectNumbers: Boolean = true,
    val freezeHeader: Boolean = true,
    val zebraStriping: Boolean = true
)

data class AppSettings(
    val language: AppLanguage = AppLanguage.AR,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val ocrMode: OcrEngineMode = OcrEngineMode.HYBRID,
    val offlineLangPreset: OfflineLangPreset = OfflineLangPreset.AR_FR_EN,
    val geminiApiKey: String = "",
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val defaultMergeMode: MergeMode = MergeMode.SEPARATE_SHEETS,
    val excelRtl: Boolean = true,
    val excelStyledHeaders: Boolean = true,
    val excelAutoWidth: Boolean = true,
    val excelDetectNumbers: Boolean = true
) {
    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-helium"
        val AVAILABLE_GEMINI_MODELS = listOf(
            "gemini-helium",
            "gemini-3.5-flash-lite",
            "gemini-4-neon"
        )
    }
}
