package com.lingowand.app.features.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.ThemePreference
import com.lingowand.app.domain.models.UserPreferences
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SettingsViewModel(
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    val preferences: StateFlow<UserPreferences> = preferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = UserPreferences(),
        )

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { preferencesRepository.setThemePreference(theme) }
    }

    fun setOcrPreset(preset: OcrAccuracyPreset) {
        viewModelScope.launch { preferencesRepository.setOcrAccuracyPreset(preset) }
    }

    fun setAutoSaveHistory(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoSaveHistory(enabled) }
    }

    fun setFloatingWandEnabled(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setFloatingWandEnabled(enabled) }
    }

    companion object {
        fun factory(preferencesRepository: UserPreferencesRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    SettingsViewModel(preferencesRepository) as T
            }
    }
}
