package com.tablescan.ocr.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

class ArchiveRepository(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {

    private val _documents = MutableStateFlow<List<TableDocument>>(emptyList())
    val documents: StateFlow<List<TableDocument>> = _documents.asStateFlow()

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_DOCS (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL,
                sheets_json TEXT NOT NULL,
                engine_used TEXT NOT NULL,
                merge_mode TEXT NOT NULL,
                thumbnail_path TEXT,
                last_export_path TEXT
            )
            """.trimIndent()
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Initial version
    }

    suspend fun refresh() = withContext(Dispatchers.IO) {
        _documents.value = queryAll()
    }

    private fun queryAll(): List<TableDocument> {
        val list = mutableListOf<TableDocument>()
        readableDatabase.query(
            TABLE_DOCS,
            null,
            null,
            null,
            null,
            null,
            "updated_at DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val id = cursor.getString(cursor.getColumnIndexOrThrow("id"))
                val title = cursor.getString(cursor.getColumnIndexOrThrow("title"))
                val createdAt = cursor.getLong(cursor.getColumnIndexOrThrow("created_at"))
                val updatedAt = cursor.getLong(cursor.getColumnIndexOrThrow("updated_at"))
                val sheetsJson = cursor.getString(cursor.getColumnIndexOrThrow("sheets_json"))
                val engineUsed = cursor.getString(cursor.getColumnIndexOrThrow("engine_used"))
                val mergeMode = MergeMode.fromKey(cursor.getString(cursor.getColumnIndexOrThrow("merge_mode")))
                val thumb = cursor.getString(cursor.getColumnIndexOrThrow("thumbnail_path"))
                val exportPath = cursor.getString(cursor.getColumnIndexOrThrow("last_export_path"))
                list.add(
                    TableDocument(
                        id = id,
                        title = title,
                        createdAt = createdAt,
                        updatedAt = updatedAt,
                        sheets = TableDocument.sheetsFromJson(sheetsJson),
                        engineUsed = engineUsed,
                        mergeMode = mergeMode,
                        thumbnailPath = thumb,
                        lastExportPath = exportPath
                    )
                )
            }
        }
        return list
    }

    suspend fun save(document: TableDocument) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val values = ContentValues().apply {
            put("id", document.id)
            put("title", document.title.ifBlank { "Table" })
            put("created_at", document.createdAt)
            put("updated_at", now)
            put("sheets_json", document.sheetsToJson())
            put("engine_used", document.engineUsed)
            put("merge_mode", document.mergeMode.key)
            put("thumbnail_path", document.thumbnailPath)
            put("last_export_path", document.lastExportPath)
        }
        writableDatabase.insertWithOnConflict(TABLE_DOCS, null, values, SQLiteDatabase.CONFLICT_REPLACE)
        _documents.value = queryAll()
    }

    suspend fun delete(document: TableDocument) = withContext(Dispatchers.IO) {
        writableDatabase.delete(TABLE_DOCS, "id = ?", arrayOf(document.id))
        document.thumbnailPath?.let { path -> runCatching { File(path).delete() } }
        _documents.value = queryAll()
    }

    suspend fun getById(id: String): TableDocument? = withContext(Dispatchers.IO) {
        _documents.value.firstOrNull { it.id == id } ?: queryAll().firstOrNull { it.id == id }
    }

    companion object {
        private const val DB_NAME = "tablescan_archive.db"
        private const val DB_VERSION = 1
        private const val TABLE_DOCS = "documents"
    }
}
