package com.tablescan.ocr

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tablescan.ocr.data.ExcelExportOptions
import com.tablescan.ocr.data.OcrEngineMode
import com.tablescan.ocr.data.ThemeMode
import com.tablescan.ocr.excel.ExcelExporter
import com.tablescan.ocr.i18n.LocalAppStrings
import com.tablescan.ocr.i18n.stringsFor
import com.tablescan.ocr.ui.AppRoute
import com.tablescan.ocr.ui.MainViewModel
import com.tablescan.ocr.ui.components.OcrProgressOverlay
import com.tablescan.ocr.ui.screens.ArchiveScreen
import com.tablescan.ocr.ui.screens.ImageEditorScreen
import com.tablescan.ocr.ui.screens.ScanHomeScreen
import com.tablescan.ocr.ui.screens.SettingsScreen
import com.tablescan.ocr.ui.screens.TableEditorScreen
import com.tablescan.ocr.ui.theme.TableScanTheme
import kotlinx.coroutines.launch
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TableScanApp()
        }
    }
}

@Composable
fun TableScanApp(vm: MainViewModel = viewModel()) {
    val settings by vm.settings.collectAsState()
    val route by vm.route.collectAsState()
    val pendingImages by vm.pendingImages.collectAsState()
    val pendingMergeMode by vm.pendingMergeMode.collectAsState()
    val archivedDocs by vm.archivedDocuments.collectAsState()
    val ocrProgress by vm.ocrProgress.collectAsState()
    val ocrError by vm.ocrError.collectAsState()
    val activeDocument by vm.activeDocument.collectAsState()
    val activeSheetIndex by vm.activeSheetIndex.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    val snackbarMessage by vm.snackbarMessage.collectAsState()
    val exportResult by vm.exportResult.collectAsState()

    val strings = remember(settings.language) { stringsFor(settings.language) }
    val layoutDir = if (settings.language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    val darkTheme = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(snackbarMessage) {
        snackbarMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            vm.clearSnackbar()
        }
    }

    var cameraUri by remember { mutableStateOf<Uri?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = cameraUri
        if (success && uri != null) {
            vm.addPendingImages(listOf(uri), openEditorImmediately = true)
        }
    }

    fun launchCameraInternal() {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        cameraUri = uri
        cameraLauncher.launch(uri)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchCameraInternal()
        } else {
            vm.showMessage(strings.cameraPermissionDenied)
        }
    }

    fun startCamera() {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            launchCameraInternal()
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            // Take persistable read permission if supported
            uris.forEach { uri ->
                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
            vm.addPendingImages(uris, openEditorImmediately = false)
        }
    }

    fun shareFile(file: File) {
        runCatching {
            val intent = ExcelExporter.createShareIntent(context, file)
            context.startActivity(Intent.createChooser(intent, strings.shareFile))
        }.onFailure {
            vm.showMessage(strings.exportFailed(it.message ?: ""))
        }
    }

    fun openFile(file: File) {
        runCatching {
            val intent = ExcelExporter.createOpenIntent(context, file)
            context.startActivity(intent)
        }.onFailure {
            vm.showMessage(strings.noAppToOpen)
        }
    }

    val showBottomBar = route is AppRoute.ScanHome || route is AppRoute.Archive || route is AppRoute.Settings

    CompositionLocalProvider(
        LocalAppStrings provides strings,
        LocalLayoutDirection provides layoutDir
    ) {
        TableScanTheme(darkTheme = darkTheme) {
            Box(modifier = Modifier.fillMaxSize()) {
                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    bottomBar = {
                        if (showBottomBar) {
                            NavigationBar {
                                NavigationBarItem(
                                    selected = route is AppRoute.ScanHome,
                                    onClick = { vm.navigate(AppRoute.ScanHome) },
                                    icon = { Icon(Icons.Default.DocumentScanner, contentDescription = null) },
                                    label = { Text(strings.navScan) }
                                )
                                NavigationBarItem(
                                    selected = route is AppRoute.Archive,
                                    onClick = { vm.navigate(AppRoute.Archive) },
                                    icon = { Icon(Icons.Default.History, contentDescription = null) },
                                    label = { Text(strings.navArchive) }
                                )
                                NavigationBarItem(
                                    selected = route is AppRoute.Settings,
                                    onClick = { vm.navigate(AppRoute.Settings) },
                                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                                    label = { Text(strings.navSettings) }
                                )
                            }
                        }
                    }
                ) { padding ->
                    when (val r = route) {
                        is AppRoute.ScanHome -> ScanHomeScreen(
                            settings = settings,
                            pendingImages = pendingImages,
                            pendingMergeMode = pendingMergeMode,
                            recentDocs = archivedDocs,
                            onTakePhoto = { startCamera() },
                            onPickGallery = {
                                galleryLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            onSelectOcrMode = { mode -> vm.updateSettings { it.copy(ocrMode = mode) } },
                            onSelectMergeMode = { vm.setPendingMergeMode(it) },
                            onEditPending = { idx -> vm.navigate(AppRoute.ImageEditor(idx)) },
                            onRemovePending = { vm.removePendingImage(it) },
                            onClearPending = { vm.clearPendingImages() },
                            onStartOcr = { vm.startOcr() },
                            onOpenDoc = { vm.openArchivedDocument(it) },
                            onViewAllArchive = { vm.navigate(AppRoute.Archive) },
                            onGoToSettings = { vm.navigate(AppRoute.Settings) },
                            modifier = Modifier.padding(padding)
                        )

                        is AppRoute.Archive -> ArchiveScreen(
                            documents = archivedDocs,
                            onOpenDoc = { vm.openArchivedDocument(it) },
                            onQuickShare = { doc ->
                                scope.launch {
                                    runCatching {
                                        val file = ExcelExporter.exportToAppFile(
                                            context = context,
                                            document = doc,
                                            options = ExcelExportOptions(
                                                fileName = doc.title,
                                                mergeMode = doc.mergeMode,
                                                rtlSheets = settings.excelRtl,
                                                styledHeaders = settings.excelStyledHeaders,
                                                autoColumnWidth = settings.excelAutoWidth,
                                                detectNumbers = settings.excelDetectNumbers
                                            )
                                        )
                                        shareFile(file)
                                    }.onFailure { err ->
                                        vm.showMessage(strings.exportFailed(err.message ?: "error"))
                                    }
                                }
                            },
                            onDuplicate = { vm.duplicateDocument(it) },
                            onDelete = { vm.deleteArchivedDocument(it) },
                            modifier = Modifier.padding(padding)
                        )

                        is AppRoute.Settings -> SettingsScreen(
                            settings = settings,
                            onUpdateSettings = { vm.updateSettings(it) },
                            onTestGemini = { key, model -> vm.testGemini(key, model) },
                            modifier = Modifier.padding(padding)
                        )

                        is AppRoute.ImageEditor -> ImageEditorScreen(
                            images = pendingImages,
                            initialIndex = r.startIndex,
                            onUpdateImage = { id, fn -> vm.updatePendingImage(id, fn) },
                            onDeleteImage = { id -> vm.removePendingImage(id) },
                            onExtractNow = { vm.startOcr() },
                            onBack = { vm.navigate(AppRoute.ScanHome) }
                        )

                        is AppRoute.TableEditor -> TableEditorScreen(
                            document = activeDocument,
                            activeSheetIndex = activeSheetIndex,
                            settings = settings,
                            canUndo = canUndo,
                            canRedo = canRedo,
                            exportResult = exportResult,
                            onBack = { vm.navigate(AppRoute.ScanHome) },
                            onSelectSheet = { vm.selectSheet(it) },
                            onRenameDocument = { vm.renameDocument(it) },
                            onUpdateCell = { row, col, valText -> vm.updateCell(row, col, valText) },
                            onUpdateHeader = { col, header -> vm.updateHeader(col, header) },
                            onAddRow = { vm.addRow(it) },
                            onDeleteRow = { vm.deleteRow(it) },
                            onAddColumn = { vm.addColumn(it) },
                            onDeleteColumn = { vm.deleteColumn(it) },
                            onToggleRtl = { vm.toggleSheetRtl() },
                            onAddSheet = { name, colPrefix -> vm.addNewSheet(name, colPrefix) },
                            onRenameSheet = { vm.renameActiveSheet(it) },
                            onDeleteSheet = { vm.deleteActiveSheet() },
                            onMergeAllSheets = { vm.mergeAllSheets(it) },
                            onUndo = { vm.undo() },
                            onRedo = { vm.redo() },
                            onExportExcel = { options ->
                                activeDocument?.let { vm.exportExcel(it, options) }
                            },
                            onSaveToDownloads = { vm.saveExportToDownloads(it) },
                            onShareFile = { shareFile(it) },
                            onOpenFile = { openFile(it) },
                            onDismissExportResult = { vm.clearExportResult() }
                        )
                    }
                }

                // Fullscreen OCR Progress Overlay
                OcrProgressOverlay(state = ocrProgress)

                // OCR Error Dialog with instant retry-offline button
                ocrError?.let { err ->
                    AlertDialog(
                        onDismissRequest = { vm.clearOcrError() },
                        title = { Text(strings.ocrErrorTitle) },
                        text = { Text(err) },
                        confirmButton = {
                            Button(onClick = {
                                vm.clearOcrError()
                                vm.startOcr(overrideMode = OcrEngineMode.OFFLINE)
                            }) { Text(strings.retryOffline) }
                        },
                        dismissButton = {
                            TextButton(onClick = { vm.clearOcrError() }) { Text(strings.ok) }
                        }
                    )
                }
            }
        }
    }
}
