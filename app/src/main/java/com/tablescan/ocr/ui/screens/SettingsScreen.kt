package com.tablescan.ocr.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.tablescan.ocr.data.AppLanguage
import com.tablescan.ocr.data.AppSettings
import com.tablescan.ocr.data.MergeMode
import com.tablescan.ocr.data.OcrEngineMode
import com.tablescan.ocr.data.OfflineLangPreset
import com.tablescan.ocr.data.ThemeMode
import com.tablescan.ocr.i18n.LocalAppStrings
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    settings: AppSettings,
    onUpdateSettings: ((AppSettings) -> AppSettings) -> Unit,
    onTestGemini: suspend (String, String) -> Result<String>,
    modifier: Modifier = Modifier
) {
    val strings = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var apiKeyDraft by remember(settings.geminiApiKey) { mutableStateOf(settings.geminiApiKey) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var testStatus by remember { mutableStateOf<Pair<Boolean, String>?>(null) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(strings.settingsTitle, style = MaterialTheme.typography.headlineSmall)
        }

        // Language & Theme
        item {
            SettingsCard(title = strings.sectionAppearance, icon = Icons.Default.Language) {
                Text(strings.appLanguageLabel, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppLanguage.AR to "العربية",
                        AppLanguage.FR to "Français",
                        AppLanguage.EN to "English"
                    ).forEach { (lang, label) ->
                        FilterChip(
                            selected = settings.language == lang,
                            onClick = { onUpdateSettings { it.copy(language = lang) } },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(strings.themeLabel, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ThemeMode.SYSTEM to strings.themeSystem,
                        ThemeMode.LIGHT to strings.themeLight,
                        ThemeMode.DARK to strings.themeDark
                    ).forEach { (mode, label) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                            label = { Text(label) }
                        )
                    }
                }
            }
        }

        // OCR Engine & Offline Languages
        item {
            SettingsCard(title = strings.sectionOcr, icon = Icons.Default.AutoAwesome) {
                Text(strings.defaultOcrMode, style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val modes = listOf(
                        OcrEngineMode.HYBRID to strings.modeHybrid,
                        OcrEngineMode.OFFLINE to strings.modeOffline,
                        OcrEngineMode.ONLINE to strings.modeOnline
                    )
                    items(modes) { (mode, label) ->
                        FilterChip(
                            selected = settings.ocrMode == mode,
                            onClick = { onUpdateSettings { it.copy(ocrMode = mode) } },
                            label = { Text(label) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(strings.offlineLanguagesLabel, style = MaterialTheme.typography.labelLarge)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf(
                        OfflineLangPreset.AR_FR_EN to strings.offlineArFrEn,
                        OfflineLangPreset.AR_ONLY to strings.offlineArOnly,
                        OfflineLangPreset.FR_EN to strings.offlineFrEn
                    ).forEach { (preset, label) ->
                        FilterChip(
                            selected = settings.offlineLangPreset == preset,
                            onClick = { onUpdateSettings { it.copy(offlineLangPreset = preset) } },
                            label = { Text(label) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        // Gemini AI API Key & Model
        item {
            SettingsCard(title = strings.geminiSectionTitle, icon = Icons.Default.AutoAwesome) {
                OutlinedTextField(
                    value = apiKeyDraft,
                    onValueChange = {
                        apiKeyDraft = it
                        onUpdateSettings { s -> s.copy(geminiApiKey = it.trim()) }
                    },
                    label = { Text(strings.geminiApiKeyLabel) },
                    placeholder = { Text(strings.geminiApiKeyHint) },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(
                                if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    strings.geminiKeyNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(strings.geminiModelLabel, style = MaterialTheme.typography.labelLarge)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppSettings.AVAILABLE_GEMINI_MODELS) { model ->
                        FilterChip(
                            selected = settings.geminiModel == model,
                            onClick = { onUpdateSettings { it.copy(geminiModel = model) } },
                            label = { Text(model, maxLines = 1) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        testing = true
                        testStatus = null
                        scope.launch {
                            val res = onTestGemini(apiKeyDraft, settings.geminiModel)
                            testing = false
                            testStatus = res.fold(
                                onSuccess = { true to strings.connectionSuccess },
                                onFailure = { false to strings.connectionFailed(it.message ?: "error") }
                            )
                        }
                    },
                    enabled = !testing && apiKeyDraft.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (testing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text(strings.testingConnection)
                    } else {
                        Text(strings.testConnection)
                    }
                }

                testStatus?.let { (ok, message) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            if (ok) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = if (ok) Color(0xFF107C41) else MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (ok) Color(0xFF107C41) else MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        // Excel Export Defaults
        item {
            SettingsCard(title = strings.sectionExcelDefaults, icon = Icons.Default.TableChart) {
                Text(strings.defaultMergeModeLabel, style = MaterialTheme.typography.labelLarge)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.defaultMergeMode == MergeMode.SINGLE_SHEET,
                        onClick = { onUpdateSettings { it.copy(defaultMergeMode = MergeMode.SINGLE_SHEET) } },
                        label = { Text(strings.mergeSingleSheet, maxLines = 1) }
                    )
                    FilterChip(
                        selected = settings.defaultMergeMode == MergeMode.SEPARATE_SHEETS,
                        onClick = { onUpdateSettings { it.copy(defaultMergeMode = MergeMode.SEPARATE_SHEETS) } },
                        label = { Text(strings.mergeSeparateSheets, maxLines = 1) }
                    )
                }

                SwitchRow(strings.rtlExcelOpt, settings.excelRtl) { v ->
                    onUpdateSettings { it.copy(excelRtl = v) }
                }
                SwitchRow(strings.styledHeadersOpt, settings.excelStyledHeaders) { v ->
                    onUpdateSettings { it.copy(excelStyledHeaders = v) }
                }
                SwitchRow(strings.autoWidthOpt, settings.excelAutoWidth) { v ->
                    onUpdateSettings { it.copy(excelAutoWidth = v) }
                }
                SwitchRow(strings.detectNumbersOpt, settings.excelDetectNumbers) { v ->
                    onUpdateSettings { it.copy(excelDetectNumbers = v) }
                }
            }
        }

        // About
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(strings.aboutTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            strings.aboutSubtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
