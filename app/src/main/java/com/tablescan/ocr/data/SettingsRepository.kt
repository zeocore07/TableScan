package com.tablescan.ocr.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class SettingsRepository(context: Context) {
    private val prefs: SharedPreferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val secretPrefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            SECRET_PREFS_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        context.getSharedPreferences(SECRET_PREFS_FALLBACK_NAME, Context.MODE_PRIVATE)
    }

    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings = AppSettings(
        language = AppLanguage.fromCode(prefs.getString(KEY_LANG, AppLanguage.AR.code)),
        themeMode = ThemeMode.fromKey(prefs.getString(KEY_THEME, ThemeMode.SYSTEM.key)),
        ocrMode = OcrEngineMode.fromKey(prefs.getString(KEY_OCR_MODE, OcrEngineMode.HYBRID.key)),
        offlineLangPreset = OfflineLangPreset.fromTessCode(
            prefs.getString(KEY_OFFLINE_LANG, OfflineLangPreset.AR_FR_EN.tessCode)
        ),
        geminiApiKey = secretPrefs.getString(KEY_GEMINI_KEY, "") ?: "",
        geminiModel = prefs.getString(KEY_GEMINI_MODEL, AppSettings.DEFAULT_GEMINI_MODEL)
            ?.takeIf { it.isNotBlank() } ?: AppSettings.DEFAULT_GEMINI_MODEL,
        defaultMergeMode = MergeMode.fromKey(prefs.getString(KEY_MERGE_MODE, MergeMode.SEPARATE_SHEETS.key)),
        excelRtl = prefs.getBoolean(KEY_EXCEL_RTL, true),
        excelStyledHeaders = prefs.getBoolean(KEY_EXCEL_STYLED, true),
        excelAutoWidth = prefs.getBoolean(KEY_EXCEL_AUTOWIDTH, true),
        excelDetectNumbers = prefs.getBoolean(KEY_EXCEL_NUMBERS, true)
    )

    fun update(transform: (AppSettings) -> AppSettings) {
        val updated = transform(_settings.value)
        prefs.edit()
            .putString(KEY_LANG, updated.language.code)
            .putString(KEY_THEME, updated.themeMode.key)
            .putString(KEY_OCR_MODE, updated.ocrMode.key)
            .putString(KEY_OFFLINE_LANG, updated.offlineLangPreset.tessCode)
            .putString(KEY_GEMINI_MODEL, updated.geminiModel.ifBlank { AppSettings.DEFAULT_GEMINI_MODEL })
            .putString(KEY_MERGE_MODE, updated.defaultMergeMode.key)
            .putBoolean(KEY_EXCEL_RTL, updated.excelRtl)
            .putBoolean(KEY_EXCEL_STYLED, updated.excelStyledHeaders)
            .putBoolean(KEY_EXCEL_AUTOWIDTH, updated.excelAutoWidth)
            .putBoolean(KEY_EXCEL_NUMBERS, updated.excelDetectNumbers)
            .apply()
        secretPrefs.edit()
            .putString(KEY_GEMINI_KEY, updated.geminiApiKey.trim())
            .apply()
        _settings.value = updated
    }

    companion object {
        private const val PREFS_NAME = "tablescan_settings"
        private const val SECRET_PREFS_NAME = "tablescan_secrets"
        private const val SECRET_PREFS_FALLBACK_NAME = "tablescan_secrets_fb"
        private const val KEY_LANG = "lang"
        private const val KEY_THEME = "theme"
        private const val KEY_OCR_MODE = "ocr_mode"
        private const val KEY_OFFLINE_LANG = "offline_lang"
        private const val KEY_GEMINI_KEY = "gemini_api_key"
        private const val KEY_GEMINI_MODEL = "gemini_model"
        private const val KEY_MERGE_MODE = "merge_mode"
        private const val KEY_EXCEL_RTL = "excel_rtl"
        private const val KEY_EXCEL_STYLED = "excel_styled"
        private const val KEY_EXCEL_AUTOWIDTH = "excel_autowidth"
        private const val KEY_EXCEL_NUMBERS = "excel_numbers"
    }
}
