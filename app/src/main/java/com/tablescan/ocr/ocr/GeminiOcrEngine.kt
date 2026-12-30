package com.tablescan.ocr.ocr

import android.graphics.Bitmap
import android.util.Base64
import com.tablescan.ocr.data.AppSettings
import com.tablescan.ocr.data.TableSheet
import com.tablescan.ocr.image.ImageProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

class GeminiOcrEngine {

    suspend fun recognizeTable(
        bitmap: Bitmap,
        apiKey: String,
        model: String,
        sheetName: String
    ): TableSheet = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        require(cleanKey.isNotBlank()) { "Gemini API key is empty" }
        val activeModel = model.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }

        val jpegBytes = ImageProcessor.toJpegBytes(bitmap, quality = 86)
        val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)

        val prompt = """
            Extract the printed table or structured list from this image into a clean spreadsheet table.
            The image may contain Arabic, French, and/or English text (often mixed in the same row).
            Rules:
            - Preserve exact spelling, diacritics/accents, currency symbols, dates, and numbers.
            - Align every value strictly into the right row and column.
            - Use empty string "" for blank cells.
            - If the table has a header row, put it in "headers". Otherwise create short descriptive headers in the dominant language of the table.
            - Set "isRtl" to true if the table's primary language is Arabic, otherwise false.
            - Return every data row in visual top-to-bottom order inside "rows".
        """.trimIndent()

        val schema = JSONObject().apply {
            put("type", "object")
            put("properties", JSONObject().apply {
                put("tableTitle", JSONObject().apply {
                    put("type", "string")
                    put("description", "Short descriptive title of the table if visible, else empty string")
                })
                put("isRtl", JSONObject().apply {
                    put("type", "boolean")
                    put("description", "True if primary text is Arabic/RTL")
                })
                put("headers", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().apply { put("type", "string") })
                })
                put("rows", JSONObject().apply {
                    put("type", "array")
                    put("items", JSONObject().apply {
                        put("type", "array")
                        put("items", JSONObject().apply { put("type", "string") })
                    })
                })
            })
            put("required", JSONArray(listOf("headers", "rows", "isRtl")))
        }

        val payload = JSONObject().apply {
            put("model", activeModel)
            put("store", false)
            put("input", JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", prompt)
                })
                put(JSONObject().apply {
                    put("type", "image")
                    put("data", base64Image)
                    put("mime_type", "image/jpeg")
                })
            })
            put("response_format", JSONObject().apply {
                put("type", "text")
                put("mime_type", "application/json")
                put("schema", schema)
            })
        }

        val rawResponse = postInteraction(cleanKey, payload)
        val outputText = extractOutputText(rawResponse)
        parseTableJson(outputText, sheetName)
    }

    suspend fun testConnection(apiKey: String, model: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanKey = apiKey.trim()
            require(cleanKey.isNotBlank()) { "API key is empty" }
            val activeModel = model.trim().ifBlank { AppSettings.DEFAULT_GEMINI_MODEL }

            val payload = JSONObject().apply {
                put("model", activeModel)
                put("store", false)
                put("input", "Reply with OK.")
            }
            val rawResponse = postInteraction(cleanKey, payload)
            extractOutputText(rawResponse).ifBlank { "OK" }
        }
    }

    private fun postInteraction(apiKey: String, payload: JSONObject): JSONObject {
        val url = URL("https://generativelanguage.googleapis.com/v1/interactions")
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 60_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }

        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
                writer.flush()
            }

            val status = conn.responseCode
            val stream = if (status in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.let {
                BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { reader -> reader.readText() }
            }.orEmpty()

            if (status !in 200..299) {
                val errMsg = parseErrorMessage(body, status)
                throw IllegalStateException(errMsg)
            }

            return JSONObject(body)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseErrorMessage(body: String, status: Int): String {
        val extracted = runCatching {
            val obj = JSONObject(body)
            obj.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() }
                ?: obj.optString("message").takeIf { it.isNotBlank() }
        }.getOrNull()
        return if (!extracted.isNullOrBlank()) {
            "HTTP $status: $extracted"
        } else {
            "HTTP $status"
        }
    }

    private fun extractOutputText(response: JSONObject): String {
        // Direct convenience field if present
        val direct = response.optString("output_text", "")
        if (direct.isNotBlank()) return direct

        // Standard Interactions API steps array
        val steps = response.optJSONArray("steps") ?: return ""
        val sb = StringBuilder()
        for (i in steps.length() - 1 downTo 0) {
            val step = steps.optJSONObject(i) ?: continue
            if (step.optString("type") == "model_output") {
                val contents = step.optJSONArray("content") ?: continue
                val stepText = StringBuilder()
                for (j in 0 until contents.length()) {
                    val item = contents.optJSONObject(j) ?: continue
                    if (item.optString("type") == "text") {
                        stepText.append(item.optString("text", ""))
                    }
                }
                if (stepText.isNotEmpty()) {
                    sb.insert(0, stepText)
                }
            } else if (sb.isNotEmpty()) {
                break
            }
        }
        return sb.toString()
    }

    private fun parseTableJson(rawText: String, fallbackSheetName: String): TableSheet {
        val cleaned = rawText
            .trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()

        val json = JSONObject(cleaned)
        val headersArr = json.optJSONArray("headers") ?: JSONArray()
        val headers = List(headersArr.length()) { headersArr.optString(it, "") }
        val rowsArr = json.optJSONArray("rows") ?: JSONArray()
        val rows = List(rowsArr.length()) { rIdx ->
            val row = rowsArr.optJSONArray(rIdx) ?: JSONArray()
            List(row.length()) { cIdx -> row.optString(cIdx, "") }
        }
        val title = json.optString("tableTitle", "").trim()
        val isRtl = json.optBoolean(
            "isRtl",
            TesseractOcrEngine.isMostlyArabic(headers.joinToString(" ") + " " + rows.flatten().joinToString(" "))
        )

        return TableSheet(
            name = title.ifBlank { fallbackSheetName }.take(28),
            headers = headers.ifEmpty { listOf(if (isRtl) "عمود 1" else "Column 1") },
            rows = rows.ifEmpty { listOf(List(maxOf(1, headers.size)) { "" }) },
            isRtl = isRtl,
            sourceEngine = "gemini"
        ).normalized()
    }
}
