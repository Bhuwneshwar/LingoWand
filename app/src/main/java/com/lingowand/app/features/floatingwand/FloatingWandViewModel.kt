package com.lingowand.app.features.floatingwand

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.services.FloatingWandSessionState
import com.lingowand.app.services.FloatingWandStateRepository
import com.lingowand.app.services.WandCaptureMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

data class FloatingWandUiState(
    val overlayRunning: Boolean = false,
    val accessibilityEnabled: Boolean = false,
    val captureSessionActive: Boolean = false,
    val captureMode: WandCaptureMode = WandCaptureMode.SCREEN_READER_WITH_OCR_FALLBACK,
    val ocrLanguageHints: List<String> = listOf("en"),
    val targetLanguageCode: String = "hi",
)

class FloatingWandViewModel(
    private val wandStateRepository: FloatingWandStateRepository,
    preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    val uiState: StateFlow<FloatingWandUiState> = combine(
        wandStateRepository.state,
        preferencesRepository.preferences,
    ) { wand: FloatingWandSessionState, _ ->
        FloatingWandUiState(
            overlayRunning = wand.overlayRunning,
            accessibilityEnabled = wand.accessibilityEnabled,
            captureSessionActive = wand.captureSessionActive,
            captureMode = wand.captureMode,
            ocrLanguageHints = wand.ocrLanguageHints,
            targetLanguageCode = wand.targetLanguageCode,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = FloatingWandUiState(),
    )

    fun setCaptureMode(mode: WandCaptureMode) {
        wandStateRepository.setCaptureMode(mode)
    }

    fun toggleOcrLanguageHint(code: String) {
        val current = wandStateRepository.state.value.ocrLanguageHints
        val updated = if (code in current) {
            if (current.size > 1) current - code else current
        } else {
            current + code
        }
        wandStateRepository.setOcrLanguageHints(updated)
    }

    fun selectTargetLanguage(code: String) {
        wandStateRepository.setTargetLanguageCode(code)
    }

    companion object {
        fun factory(
            wandStateRepository: FloatingWandStateRepository,
            preferencesRepository: UserPreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                FloatingWandViewModel(
                    wandStateRepository = wandStateRepository,
                    preferencesRepository = preferencesRepository,
                ) as T
        }
    }
}
