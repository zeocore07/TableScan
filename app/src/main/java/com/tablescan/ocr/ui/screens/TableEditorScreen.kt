package com.tablescan.ocr.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatAlignLeft
import androidx.compose.material.icons.automirrored.filled.FormatAlignRight
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.ViewColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.tablescan.ocr.data.AppSettings
import com.tablescan.ocr.data.ExcelExportOptions
import com.tablescan.ocr.data.MergeMode
import com.tablescan.ocr.data.TableDocument
import com.tablescan.ocr.i18n.LocalAppStrings
import com.tablescan.ocr.ui.ExportResultState
import com.tablescan.ocr.ui.components.EngineBadge
import java.io.File

private data class CellRef(val row: Int, val col: Int, val currentValue: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TableEditorScreen(
    document: TableDocument?,
    activeSheetIndex: Int,
    settings: AppSettings,
    canUndo: Boolean,
    canRedo: Boolean,
    exportResult: ExportResultState?,
    onBack: () -> Unit,
    onSelectSheet: (Int) -> Unit,
    onRenameDocument: (String) -> Unit,
    onUpdateCell: (row: Int, col: Int, value: String) -> Unit,
    onUpdateHeader: (col: Int, header: String) -> Unit,
    onAddRow: (atIndex: Int?) -> Unit,
    onDeleteRow: (Int) -> Unit,
    onAddColumn: (String) -> Unit,
    onDeleteColumn: (Int) -> Unit,
    onToggleRtl: () -> Unit,
    onAddSheet: (name: String, defaultColName: String) -> Unit,
    onRenameSheet: (String) -> Unit,
    onDeleteSheet: () -> Unit,
    onMergeAllSheets: (String) -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onExportExcel: (ExcelExportOptions) -> Unit,
    onSaveToDownloads: (File) -> Unit,
    onShareFile: (File) -> Unit,
    onOpenFile: (File) -> Unit,
    onDismissExportResult: () -> Unit
) {
    val strings = LocalAppStrings.current
    if (document == null || document.sheets.isEmpty()) {
        onBack()
        return
    }

    val safeIndex = activeSheetIndex.coerceIn(0, document.sheets.lastIndex)
    val sheet = document.sheets[safeIndex].normalized()
    val horizontalScroll = rememberScrollState()

    var showSearch by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var editingCell by remember { mutableStateOf<CellRef?>(null) }
    var editingHeaderCol by remember { mutableStateOf<Pair<Int, String>?>(null) }
    var rowActionIndex by remember { mutableStateOf<Int?>(null) }
    var showRenameDoc by remember { mutableStateOf(false) }
    var showRenameSheet by remember { mutableStateOf(false) }
    var showExportDialog by remember { mutableStateOf(false) }
    var showSheetMenu by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                    }
                },
                title = {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { showRenameDoc = true }
                            .padding(end = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column {
                            Text(
                                document.title,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    strings.rowsColsBadge(sheet.rows.size, sheet.columnCount),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                EngineBadge(engine = document.engineUsed)
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = strings.undo)
                    }
                    IconButton(onClick = onRedo, enabled = canRedo) {
                        Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = strings.redo)
                    }
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Default.Search, contentDescription = strings.searchHint)
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                tonalElevation = 4.dp,
                shadowElevation = 6.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onAddRow(null) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.TableRows, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.addRow, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    }
                    OutlinedButton(
                        onClick = { onAddColumn(strings.columnDefault(sheet.columnCount + 1)) },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.ViewColumn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(strings.addColumn, maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    }
                    Spacer(Modifier.weight(1f))
                    Button(
                        onClick = { showExportDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.height(44.dp)
                    ) {
                        Icon(Icons.Default.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(strings.exportExcel, maxLines = 1)
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Optional search field
            if (showSearch) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(strings.searchHint) },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        IconButton(onClick = {
                            searchQuery = ""
                            showSearch = false
                        }) {
                            Icon(Icons.Default.Close, contentDescription = null)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }

            // Sheet Tabs + RTL toggle
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        itemsIndexed(document.sheets, key = { _, s -> s.id }) { idx, tabSheet ->
                            val selected = idx == safeIndex
                            FilterChip(
                                selected = selected,
                                onClick = { onSelectSheet(idx) },
                                label = {
                                    Text(
                                        tabSheet.name,
                                        maxLines = 1,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            )
                        }
                        item {
                            IconButton(
                                onClick = {
                                    onAddSheet(
                                        strings.sheetTab(document.sheets.size + 1),
                                        strings.columnDefault(1).replace("1", "").trim().ifBlank { "Col" }
                                    )
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Default.Add, contentDescription = strings.addSheet)
                            }
                        }
                    }

                    // Sheet direction toggle
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable(onClick = onToggleRtl),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                if (sheet.isRtl) Icons.AutoMirrored.Filled.FormatAlignRight
                                else Icons.AutoMirrored.Filled.FormatAlignLeft,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                if (sheet.isRtl) strings.rtlSheet else strings.ltrSheet,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Box {
                        IconButton(onClick = { showSheetMenu = true }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        DropdownMenu(
                            expanded = showSheetMenu,
                            onDismissRequest = { showSheetMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(strings.renameSheet) },
                                onClick = {
                                    showSheetMenu = false
                                    showRenameSheet = true
                                }
                            )
                            if (document.sheets.size > 1) {
                                DropdownMenuItem(
                                    text = { Text(strings.mergeAllSheets) },
                                    leadingIcon = { Icon(Icons.Default.CallMerge, contentDescription = null) },
                                    onClick = {
                                        showSheetMenu = false
                                        onMergeAllSheets(strings.sheetTab(1))
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text(strings.deleteSheet, color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    },
                                    onClick = {
                                        showSheetMenu = false
                                        onDeleteSheet()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Editable Spreadsheet Grid
            val gridDir = if (sheet.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
            val headerBg = MaterialTheme.colorScheme.primary
            val headerFg = MaterialTheme.colorScheme.onPrimary
            val borderColor = MaterialTheme.colorScheme.outlineVariant
            val zebraBg = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
            val highlightBg = Color(0xFFFEF08A)
            val queryLower = searchQuery.trim().lowercase()

            CompositionLocalProvider(LocalLayoutDirection provides gridDir) {
                val colWidth = 148.dp
                val indexWidth = 44.dp

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .horizontalScroll(horizontalScroll)
                ) {
                    // Pinned Header Row
                    Row(
                        modifier = Modifier
                            .background(headerBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(indexWidth)
                                .height(46.dp)
                                .border(0.5.dp, Color.White.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("#", color = headerFg, fontWeight = FontWeight.Bold)
                        }
                        sheet.headers.forEachIndexed { colIdx, header ->
                            Box(
                                modifier = Modifier
                                    .width(colWidth)
                                    .height(46.dp)
                                    .border(0.5.dp, Color.White.copy(alpha = 0.25f))
                                    .clickable { editingHeaderCol = colIdx to header }
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Text(
                                    text = header.ifBlank { strings.columnDefault(colIdx + 1) },
                                    color = headerFg,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    // Body Rows
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        itemsIndexed(sheet.rows) { rowIdx, row ->
                            val rowBg = if (rowIdx % 2 == 1) zebraBg else MaterialTheme.colorScheme.surface
                            Row(modifier = Modifier.background(rowBg)) {
                                Box(
                                    modifier = Modifier
                                        .width(indexWidth)
                                        .height(44.dp)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(0.5.dp, borderColor)
                                        .clickable { rowActionIndex = rowIdx },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        "${rowIdx + 1}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                sheet.headers.indices.forEach { colIdx ->
                                    val cellValue = row.getOrElse(colIdx) { "" }
                                    val matches = queryLower.isNotEmpty() && cellValue.lowercase().contains(queryLower)
                                    Box(
                                        modifier = Modifier
                                            .width(colWidth)
                                            .height(44.dp)
                                            .background(if (matches) highlightBg else Color.Transparent)
                                            .border(0.5.dp, borderColor)
                                            .clickable {
                                                editingCell = CellRef(rowIdx, colIdx, cellValue)
                                            }
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        Text(
                                            text = cellValue,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = if (matches) Color(0xFF0F172A) else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Edit cell dialog
    editingCell?.let { ref ->
        var text by remember(ref) { mutableStateOf(ref.currentValue) }
        AlertDialog(
            onDismissRequest = { editingCell = null },
            title = {
                Text("${strings.editCellTitle} (${ref.row + 1}, ${sheet.headers.getOrElse(ref.col) { ref.col + 1 }})")
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 4
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateCell(ref.row, ref.col, text)
                    editingCell = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingCell = null }) { Text(strings.cancel) }
            }
        )
    }

    // Edit/delete column header dialog
    editingHeaderCol?.let { (colIdx, headerVal) ->
        var text by remember(colIdx, headerVal) { mutableStateOf(headerVal) }
        AlertDialog(
            onDismissRequest = { editingHeaderCol = null },
            title = { Text(strings.colActionsTitle) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text(strings.columnHeaderLabel) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (sheet.columnCount > 1) {
                        OutlinedButton(
                            onClick = {
                                onDeleteColumn(colIdx)
                                editingHeaderCol = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(strings.deleteColumn, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateHeader(colIdx, text)
                    editingHeaderCol = null
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { editingHeaderCol = null }) { Text(strings.cancel) }
            }
        )
    }

    // Row actions dialog
    rowActionIndex?.let { rIdx ->
        AlertDialog(
            onDismissRequest = { rowActionIndex = null },
            title = { Text(strings.rowActionsTitle(rIdx + 1)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            onAddRow(rIdx)
                            rowActionIndex = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(strings.insertRowAbove) }
                    OutlinedButton(
                        onClick = {
                            onAddRow(rIdx + 1)
                            rowActionIndex = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(strings.insertRowBelow) }
                    OutlinedButton(
                        onClick = {
                            onDeleteRow(rIdx)
                            rowActionIndex = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(strings.deleteRow, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { rowActionIndex = null }) { Text(strings.close) }
            }
        )
    }

    // Rename document dialog
    if (showRenameDoc) {
        var title by remember { mutableStateOf(document.title) }
        AlertDialog(
            onDismissRequest = { showRenameDoc = false },
            title = { Text(strings.documentTitleHint) },
            text = {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameDocument(title)
                    showRenameDoc = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDoc = false }) { Text(strings.cancel) }
            }
        )
    }

    // Rename sheet dialog
    if (showRenameSheet) {
        var name by remember { mutableStateOf(sheet.name) }
        AlertDialog(
            onDismissRequest = { showRenameSheet = false },
            title = { Text(strings.renameSheet) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    onRenameSheet(name)
                    showRenameSheet = false
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showRenameSheet = false }) { Text(strings.cancel) }
            }
        )
    }

    // Export options dialog
    if (showExportDialog) {
        ExportOptionsDialog(
            document = document,
            settings = settings,
            defaultRtl = sheet.isRtl,
            onDismiss = { showExportDialog = false },
            onExport = { options ->
                showExportDialog = false
                onExportExcel(options)
            }
        )
    }

    // Export result action sheet dialog
    exportResult?.let { result ->
        AlertDialog(
            onDismissRequest = onDismissExportResult,
            title = { Text(strings.exportSuccess(result.file.name)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (result.savedToDownloadsPath != null) {
                        Text(
                            result.savedToDownloadsPath,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Button(
                        onClick = { onShareFile(result.file) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.shareFile)
                    }
                    OutlinedButton(
                        onClick = { onSaveToDownloads(result.file) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.saveToDownloads)
                    }
                    OutlinedButton(
                        onClick = { onOpenFile(result.file) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(strings.openFile)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissExportResult) { Text(strings.close) }
            }
        )
    }
}

@Composable
private fun ExportOptionsDialog(
    document: TableDocument,
    settings: AppSettings,
    defaultRtl: Boolean,
    onDismiss: () -> Unit,
    onExport: (ExcelExportOptions) -> Unit
) {
    val strings = LocalAppStrings.current
    var fileName by remember { mutableStateOf(document.title) }
    var mergeMode by remember { mutableStateOf(document.mergeMode) }
    var rtl by remember { mutableStateOf(defaultRtl && settings.excelRtl || defaultRtl) }
    var styled by remember { mutableStateOf(settings.excelStyledHeaders) }
    var autoWidth by remember { mutableStateOf(settings.excelAutoWidth) }
    var detectNumbers by remember { mutableStateOf(settings.excelDetectNumbers) }
    var freezeHeader by remember { mutableStateOf(true) }
    var zebra by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(strings.exportDialogTitle) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text(strings.fileNameLabel) },
                    suffix = { Text(".xlsx") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (document.sheets.size > 1) {
                    Text(strings.mergeChoiceTitle, style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = mergeMode == MergeMode.SINGLE_SHEET,
                            onClick = { mergeMode = MergeMode.SINGLE_SHEET },
                            label = { Text(strings.mergeSingleSheet, maxLines = 1) }
                        )
                        FilterChip(
                            selected = mergeMode == MergeMode.SEPARATE_SHEETS,
                            onClick = { mergeMode = MergeMode.SEPARATE_SHEETS },
                            label = { Text(strings.mergeSeparateSheets, maxLines = 1) }
                        )
                    }
                }

                CheckRow(strings.styledHeadersOpt, styled) { styled = it }
                CheckRow(strings.autoWidthOpt, autoWidth) { autoWidth = it }
                CheckRow(strings.rtlExcelOpt, rtl) { rtl = it }
                CheckRow(strings.detectNumbersOpt, detectNumbers) { detectNumbers = it }
                CheckRow(strings.freezeHeaderOpt, freezeHeader) { freezeHeader = it }
                CheckRow(strings.zebraOpt, zebra) { zebra = it }
            }
        },
        confirmButton = {
            Button(onClick = {
                onExport(
                    ExcelExportOptions(
                        fileName = fileName,
                        mergeMode = mergeMode,
                        rtlSheets = rtl,
                        styledHeaders = styled,
                        autoColumnWidth = autoWidth,
                        detectNumbers = detectNumbers,
                        freezeHeader = freezeHeader,
                        zebraStriping = zebra
                    )
                )
            }) { Text(strings.exportExcel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(strings.cancel) }
        }
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}
