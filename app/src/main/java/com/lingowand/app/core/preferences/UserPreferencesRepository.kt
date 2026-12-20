package com.lingowand.app.core.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.lingowand.app.domain.models.Language
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.ThemePreference
import com.lingowand.app.domain.models.UserPreferences
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.lingoWandDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lingowand_preferences",
)

/**
 * Local DataStore-backed user preferences repository.
 */
class UserPreferencesRepository(context: Context) {

    private val dataStore = context.lingoWandDataStore

    private object Keys {
        val THEME = stringPreferencesKey("theme_preference")
        val DEFAULT_SOURCE_LANG = stringPreferencesKey("default_source_language")
        val DEFAULT_TARGET_LANG = stringPreferencesKey("default_target_language")
        val OCR_PRESET = stringPreferencesKey("ocr_accuracy_preset")
        val FLOATING_WAND_ENABLED = booleanPreferencesKey("floating_wand_enabled")
        val AUTO_SAVE_HISTORY = booleanPreferencesKey("auto_save_history")
    }

    val preferences: Flow<UserPreferences> = dataStore.data.map { prefs ->
        UserPreferences(
            themePreference = prefs[Keys.THEME]
                ?.let { raw -> ThemePreference.entries.firstOrNull { it.name == raw } }
                ?: ThemePreference.SYSTEM,
            defaultSourceLanguageCode = prefs[Keys.DEFAULT_SOURCE_LANG]
                ?: Language.AUTO_DETECT_CODE,
            defaultTargetLanguageCode = prefs[Keys.DEFAULT_TARGET_LANG] ?: "hi",
            ocrAccuracyPreset = prefs[Keys.OCR_PRESET]
                ?.let { raw -> OcrAccuracyPreset.entries.firstOrNull { it.name == raw } }
                ?: OcrAccuracyPreset.MAXIMUM_ACCURACY,
            floatingWandEnabled = prefs[Keys.FLOATING_WAND_ENABLED] ?: false,
            autoSaveHistory = prefs[Keys.AUTO_SAVE_HISTORY] ?: true,
        )
    }

    suspend fun setThemePreference(theme: ThemePreference) {
        dataStore.edit { it[Keys.THEME] = theme.name }
    }

    suspend fun setDefaultLanguagePair(sourceCode: String, targetCode: String) {
        dataStore.edit {
            it[Keys.DEFAULT_SOURCE_LANG] = sourceCode
            it[Keys.DEFAULT_TARGET_LANG] = targetCode
        }
    }

    suspend fun setOcrAccuracyPreset(preset: OcrAccuracyPreset) {
        dataStore.edit { it[Keys.OCR_PRESET] = preset.name }
    }

    suspend fun setFloatingWandEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.FLOATING_WAND_ENABLED] = enabled }
    }

    suspend fun setAutoSaveHistory(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_SAVE_HISTORY] = enabled }
    }
}
