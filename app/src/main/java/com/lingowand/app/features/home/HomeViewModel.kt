package com.lingowand.app.features.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.domain.models.Language
import com.lingowand.app.domain.models.LanguageModelInfo
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.repository.HistoryRepository
import com.lingowand.app.domain.repository.ModelRepository
import com.lingowand.app.domain.repository.TranslationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class HomeUiState(
    val quickInputText: String = "",
    val sourceLanguageCode: String = Language.AUTO_DETECT_CODE,
    val targetLanguageCode: String = "hi",
    val quickOutcome: TranslationOutcome? = null,
    val isTranslating: Boolean = false,
    val floatingWandEnabled: Boolean = false,
    val recentTranslations: List<TranslationRecord> = emptyList(),
    val models: List<LanguageModelInfo> = emptyList(),
) {
    val readyModelsCount: Int get() = models.count { it.isReadyOffline }
    val totalModelsCount: Int get() = models.size
}

class HomeViewModel(
    private val translationRepository: TranslationRepository,
    private val modelRepository: ModelRepository,
    private val historyRepository: HistoryRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private data class QuickInputState(
        val text: String = "",
        val sourceCode: String? = null,
        val targetCode: String? = null,
        val outcome: TranslationOutcome? = null,
        val isTranslating: Boolean = false,
    )

    private val quickInput = MutableStateFlow(QuickInputState())

    val uiState: StateFlow<HomeUiState> = combine(
        quickInput,
        preferencesRepository.preferences,
        historyRepository.records,
        modelRepository.models,
    ) { input, prefs, records, models ->
        HomeUiState(
            quickInputText = input.text,
            sourceLanguageCode = input.sourceCode ?: prefs.defaultSourceLanguageCode,
            targetLanguageCode = input.targetCode ?: prefs.defaultTargetLanguageCode,
            quickOutcome = input.outcome,
            isTranslating = input.isTranslating,
            floatingWandEnabled = prefs.floatingWandEnabled,
            recentTranslations = records.take(3),
            models = models,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HomeUiState(),
    )

    fun onQuickTextChanged(text: String) {
        quickInput.update { it.copy(text = text, outcome = null) }
    }

    fun onSourceLanguageSelected(code: String) {
        quickInput.update { it.copy(sourceCode = code, outcome = null) }
    }

    fun onTargetLanguageSelected(code: String) {
        quickInput.update { it.copy(targetCode = code, outcome = null) }
    }

    fun swapLanguages() {
        val current = uiState.value
        if (current.sourceLanguageCode == Language.AUTO_DETECT_CODE) return
        quickInput.update {
            it.copy(
                sourceCode = current.targetLanguageCode,
                targetCode = current.sourceLanguageCode,
                outcome = null,
            )
        }
    }

    fun translateQuickText() {
        val state = uiState.value
        if (state.quickInputText.isBlank()) return
        viewModelScope.launch {
            quickInput.update { it.copy(isTranslating = true) }
            val outcome = translationRepository.translateOffline(
                text = state.quickInputText,
                sourceLanguageCode = state.sourceLanguageCode,
                targetLanguageCode = state.targetLanguageCode,
            )
            quickInput.update { it.copy(isTranslating = false, outcome = outcome) }
        }
    }

    companion object {
        fun factory(
            translationRepository: TranslationRepository,
            modelRepository: ModelRepository,
            historyRepository: HistoryRepository,
            preferencesRepository: UserPreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                HomeViewModel(
                    translationRepository = translationRepository,
                    modelRepository = modelRepository,
                    historyRepository = historyRepository,
                    preferencesRepository = preferencesRepository,
                ) as T
        }
    }
}
