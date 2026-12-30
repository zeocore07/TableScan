package com.tablescan.ocr.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.tablescan.ocr.data.AppSettings
import com.tablescan.ocr.data.ArchiveRepository
import com.tablescan.ocr.data.ExcelExportOptions
import com.tablescan.ocr.data.MergeMode
import com.tablescan.ocr.data.OcrEngineMode
import com.tablescan.ocr.data.PendingImage
import com.tablescan.ocr.data.SettingsRepository
import com.tablescan.ocr.data.TableDocument
import com.tablescan.ocr.data.TableSheet
import com.tablescan.ocr.excel.ExcelExporter
import com.tablescan.ocr.i18n.stringsFor
import com.tablescan.ocr.ocr.HybridOcrManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed class AppRoute {
    data object ScanHome : AppRoute()
    data object Archive : AppRoute()
    data object Settings : AppRoute()
    data class ImageEditor(val startIndex: Int = 0) : AppRoute()
    data object TableEditor : AppRoute()
}

data class OcrProgressState(
    val active: Boolean = false,
    val current: Int = 0,
    val total: Int = 0,
    val engineLabel: String = "",
    val preparingOffline: Boolean = false
)

data class ExportResultState(
    val file: File,
    val savedToDownloadsPath: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val settingsRepo = SettingsRepository(application)
    val archiveRepo = ArchiveRepository(application)
    private val ocrManager = HybridOcrManager(application)

    val settings: StateFlow<AppSettings> = settingsRepo.settings
    val archivedDocuments: StateFlow<List<TableDocument>> = archiveRepo.documents

    private val _route = MutableStateFlow<AppRoute>(AppRoute.ScanHome)
    val route: StateFlow<AppRoute> = _route.asStateFlow()

    private val _pendingImages = MutableStateFlow<List<PendingImage>>(emptyList())
    val pendingImages: StateFlow<List<PendingImage>> = _pendingImages.asStateFlow()

    private val _pendingMergeMode = MutableStateFlow(settingsRepo.settings.value.defaultMergeMode)
    val pendingMergeMode: StateFlow<MergeMode> = _pendingMergeMode.asStateFlow()

    private val _ocrProgress = MutableStateFlow(OcrProgressState())
    val ocrProgress: StateFlow<OcrProgressState> = _ocrProgress.asStateFlow()

    private val _ocrError = MutableStateFlow<String?>(null)
    val ocrError: StateFlow<String?> = _ocrError.asStateFlow()

    private val _activeDocument = MutableStateFlow<TableDocument?>(null)
    val activeDocument: StateFlow<TableDocument?> = _activeDocument.asStateFlow()

    private val _activeSheetIndex = MutableStateFlow(0)
    val activeSheetIndex: StateFlow<Int> = _activeSheetIndex.asStateFlow()

    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()

    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _exportResult = MutableStateFlow<ExportResultState?>(null)
    val exportResult: StateFlow<ExportResultState?> = _exportResult.asStateFlow()

    private val undoStack = ArrayDeque<TableDocument>()
    private val redoStack = ArrayDeque<TableDocument>()

    init {
        viewModelScope.launch {
            archiveRepo.refresh()
        }
    }

    fun navigate(route: AppRoute) {
        _route.value = route
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(message: String) {
        _snackbarMessage.value = message
    }

    fun clearOcrError() {
        _ocrError.value = null
    }

    fun clearExportResult() {
        _exportResult.value = null
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsRepo.update(transform)
        _pendingMergeMode.value = settingsRepo.settings.value.defaultMergeMode
    }

    fun setPendingMergeMode(mode: MergeMode) {
        _pendingMergeMode.value = mode
    }

    fun addPendingImages(uris: List<Uri>, openEditorImmediately: Boolean = false) {
        if (uris.isEmpty()) return
        val startIdx = _pendingImages.value.size
        val newItems = uris.map { PendingImage(uri = it) }
        _pendingImages.value = _pendingImages.value + newItems
        if (openEditorImmediately) {
            _route.value = AppRoute.ImageEditor(startIdx)
        }
    }

    fun updatePendingImage(id: String, transform: (PendingImage) -> PendingImage) {
        _pendingImages.value = _pendingImages.value.map { if (it.id == id) transform(it) else it }
    }

    fun removePendingImage(id: String) {
        _pendingImages.value = _pendingImages.value.filterNot { it.id == id }
    }

    fun clearPendingImages() {
        _pendingImages.value = emptyList()
    }

    fun startOcr(overrideMode: OcrEngineMode? = null) {
        val images = _pendingImages.value
        if (images.isEmpty()) return
        val currentSettings = settings.value
        val strings = stringsFor(currentSettings.language)
        val mergeMode = _pendingMergeMode.value

        viewModelScope.launch {
            _ocrError.value = null
            _ocrProgress.value = OcrProgressState(active = true, current = 1, total = images.size)
            try {
                val batch = ocrManager.processBatch(
                    images = images,
                    settings = currentSettings,
                    overrideMode = overrideMode ?: currentSettings.ocrMode,
                    sheetLabelProvider = { i -> strings.sheetTab(i) },
                    onProgress = { cur, total, engine ->
                        _ocrProgress.value = OcrProgressState(
                            active = true,
                            current = cur,
                            total = total,
                            engineLabel = engine,
                            preparingOffline = false
                        )
                    },
                    onPreparingOffline = {
                        _ocrProgress.value = _ocrProgress.value.copy(preparingOffline = true)
                    }
                )

                val dateLabel = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
                val firstTitle = batch.sheets.firstOrNull()?.name?.takeIf {
                    it.isNotBlank() && !it.startsWith("صفحة") && !it.startsWith("Page")
                } ?: "${strings.appName} $dateLabel"

                val finalSheets = if (mergeMode == MergeMode.SINGLE_SHEET && batch.sheets.size > 1) {
                    listOf(HybridOcrManager.mergeSheetsIntoOne(batch.sheets, strings.sheetTab(1)))
                } else {
                    batch.sheets
                }

                val doc = TableDocument(
                    id = UUID.randomUUID().toString(),
                    title = firstTitle,
                    sheets = finalSheets,
                    engineUsed = batch.engineUsed,
                    mergeMode = mergeMode,
                    thumbnailPath = batch.thumbnailPath
                )

                archiveRepo.save(doc)
                loadDocumentIntoEditor(doc)
                _pendingImages.value = emptyList()
                _route.value = AppRoute.TableEditor

                if (!batch.warningMessage.isNullOrBlank()) {
                    _snackbarMessage.value = "Gemini → Tesseract (${batch.warningMessage.take(60)})"
                }
            } catch (e: Exception) {
                _ocrError.value = e.message ?: strings.noTableFound
            } finally {
                _ocrProgress.value = OcrProgressState(active = false)
            }
        }
    }

    fun openArchivedDocument(doc: TableDocument) {
        loadDocumentIntoEditor(doc)
        _route.value = AppRoute.TableEditor
    }

    fun duplicateDocument(doc: TableDocument) {
        viewModelScope.launch {
            val copy = doc.copy(
                id = UUID.randomUUID().toString(),
                title = "${doc.title} (2)",
                createdAt = System.currentTimeMillis(),
                updatedAt = System.currentTimeMillis(),
                lastExportPath = null
            )
            archiveRepo.save(copy)
        }
    }

    fun deleteArchivedDocument(doc: TableDocument) {
        viewModelScope.launch {
            archiveRepo.delete(doc)
            if (_activeDocument.value?.id == doc.id) {
                _activeDocument.value = null
            }
        }
    }

    private fun loadDocumentIntoEditor(doc: TableDocument) {
        undoStack.clear()
        redoStack.clear()
        _canUndo.value = false
        _canRedo.value = false
        _activeDocument.value = doc
        _activeSheetIndex.value = 0
    }

    fun selectSheet(index: Int) {
        val doc = _activeDocument.value ?: return
        _activeSheetIndex.value = index.coerceIn(0, (doc.sheets.size - 1).coerceAtLeast(0))
    }

    private fun mutateActiveDocument(recordUndo: Boolean = true, transform: (TableDocument) -> TableDocument) {
        val current = _activeDocument.value ?: return
        if (recordUndo) {
            undoStack.addLast(current)
            if (undoStack.size > 30) undoStack.removeFirst()
            redoStack.clear()
            _canUndo.value = undoStack.isNotEmpty()
            _canRedo.value = false
        }
        val updated = transform(current).copy(updatedAt = System.currentTimeMillis())
        _activeDocument.value = updated
        viewModelScope.launch {
            archiveRepo.save(updated)
        }
    }

    fun undo() {
        val current = _activeDocument.value ?: return
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(current)
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
        _activeDocument.value = prev
        _activeSheetIndex.value = _activeSheetIndex.value.coerceIn(0, (prev.sheets.size - 1).coerceAtLeast(0))
        viewModelScope.launch { archiveRepo.save(prev) }
    }

    fun redo() {
        val current = _activeDocument.value ?: return
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(current)
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
        _activeDocument.value = next
        _activeSheetIndex.value = _activeSheetIndex.value.coerceIn(0, (next.sheets.size - 1).coerceAtLeast(0))
        viewModelScope.launch { archiveRepo.save(next) }
    }

    fun renameDocument(newTitle: String) {
        mutateActiveDocument(recordUndo = false) { it.copy(title = newTitle.trim().ifBlank { it.title }) }
    }

    private fun mutateActiveSheet(transform: (TableSheet) -> TableSheet) {
        val idx = _activeSheetIndex.value
        mutateActiveDocument { doc ->
            val updatedSheets = doc.sheets.mapIndexed { i, sheet ->
                if (i == idx) transform(sheet.normalized()).normalized() else sheet
            }
            doc.copy(sheets = updatedSheets)
        }
    }

    fun updateCell(rowIndex: Int, colIndex: Int, newValue: String) {
        mutateActiveSheet { sheet ->
            val newRows = sheet.rows.mapIndexed { r, row ->
                if (r == rowIndex) row.mapIndexed { c, v -> if (c == colIndex) newValue else v } else row
            }
            sheet.copy(rows = newRows)
        }
    }

    fun updateHeader(colIndex: Int, newHeader: String) {
        mutateActiveSheet { sheet ->
            val newHeaders = sheet.headers.mapIndexed { c, h -> if (c == colIndex) newHeader else h }
            sheet.copy(headers = newHeaders)
        }
    }

    fun addRow(atIndex: Int? = null) {
        mutateActiveSheet { sheet ->
            val emptyRow = List(sheet.columnCount) { "" }
            val mutable = sheet.rows.toMutableList()
            val insertAt = (atIndex ?: mutable.size).coerceIn(0, mutable.size)
            mutable.add(insertAt, emptyRow)
            sheet.copy(rows = mutable)
        }
    }

    fun deleteRow(rowIndex: Int) {
        mutateActiveSheet { sheet ->
            if (rowIndex !in sheet.rows.indices) sheet
            else sheet.copy(rows = sheet.rows.filterIndexed { i, _ -> i != rowIndex })
        }
    }

    fun addColumn(defaultHeader: String) {
        mutateActiveSheet { sheet ->
            val newHeaders = sheet.headers + defaultHeader
            val newRows = sheet.rows.map { it + "" }
            sheet.copy(headers = newHeaders, rows = newRows)
        }
    }

    fun deleteColumn(colIndex: Int) {
        mutateActiveSheet { sheet ->
            if (sheet.columnCount <= 1 || colIndex !in sheet.headers.indices) sheet
            else sheet.copy(
                headers = sheet.headers.filterIndexed { i, _ -> i != colIndex },
                rows = sheet.rows.map { row -> row.filterIndexed { i, _ -> i != colIndex } }
            )
        }
    }

    fun toggleSheetRtl() {
        mutateActiveSheet { sheet -> sheet.copy(isRtl = !sheet.isRtl) }
    }

    fun addNewSheet(name: String, defaultColName: String) {
        mutateActiveDocument { doc ->
            val isRtl = settings.value.language.isRtl
            val sheet = TableSheet(
                name = name,
                headers = listOf("$defaultColName 1", "$defaultColName 2", "$defaultColName 3"),
                rows = listOf(listOf("", "", "")),
                isRtl = isRtl,
                sourceEngine = "manual"
            )
            _activeSheetIndex.value = doc.sheets.size
            doc.copy(sheets = doc.sheets + sheet)
        }
    }

    fun renameActiveSheet(newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        mutateActiveSheet { it.copy(name = trimmed.take(31)) }
    }

    fun deleteActiveSheet() {
        val idx = _activeSheetIndex.value
        mutateActiveDocument { doc ->
            if (doc.sheets.size <= 1) doc
            else {
                val updated = doc.sheets.filterIndexed { i, _ -> i != idx }
                _activeSheetIndex.value = idx.coerceIn(0, updated.lastIndex)
                doc.copy(sheets = updated)
            }
        }
    }

    fun mergeAllSheets(mergedName: String) {
        mutateActiveDocument { doc ->
            if (doc.sheets.size <= 1) doc
            else {
                val merged = HybridOcrManager.mergeSheetsIntoOne(doc.sheets, mergedName)
                _activeSheetIndex.value = 0
                doc.copy(sheets = listOf(merged), mergeMode = MergeMode.SINGLE_SHEET)
            }
        }
    }

    fun exportExcel(
        document: TableDocument,
        options: ExcelExportOptions,
        saveToDownloadsAlso: Boolean = false
    ) {
        val strings = stringsFor(settings.value.language)
        viewModelScope.launch {
            runCatching {
                val file = ExcelExporter.exportToAppFile(getApplication(), document, options)
                val updatedDoc = document.copy(lastExportPath = file.absolutePath, mergeMode = options.mergeMode)
                archiveRepo.save(updatedDoc)
                if (_activeDocument.value?.id == document.id) {
                    _activeDocument.value = updatedDoc
                }
                val dlPath = if (saveToDownloadsAlso) {
                    ExcelExporter.saveToDownloads(getApplication(), file).getOrNull()
                } else null
                _exportResult.value = ExportResultState(file = file, savedToDownloadsPath = dlPath)
                _snackbarMessage.value = if (dlPath != null) {
                    strings.exportSavedDownloads(file.name)
                } else {
                    strings.exportSuccess(file.name)
                }
            }.onFailure { err ->
                _snackbarMessage.value = strings.exportFailed(err.message ?: "error")
            }
        }
    }

    fun saveExportToDownloads(file: File) {
        val strings = stringsFor(settings.value.language)
        viewModelScope.launch {
            val res = ExcelExporter.saveToDownloads(getApplication(), file)
            res.onSuccess {
                _exportResult.value = ExportResultState(file = file, savedToDownloadsPath = it)
                _snackbarMessage.value = strings.exportSavedDownloads(file.name)
            }.onFailure { err ->
                _snackbarMessage.value = strings.exportFailed(err.message ?: "error")
            }
        }
    }

    suspend fun testGemini(apiKey: String, model: String): Result<String> =
        ocrManager.testGeminiConnection(apiKey, model)

    fun isOnlineReady(): Boolean =
        settings.value.geminiApiKey.isNotBlank() && ocrManager.isNetworkAvailable()

    fun isNetworkConnected(): Boolean = ocrManager.isNetworkAvailable()
}
