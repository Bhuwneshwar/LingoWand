package com.lingowand.app.features.translator

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.domain.models.Language
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.repository.HistoryRepository
import com.lingowand.app.domain.repository.TranslationRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

data class TranslateUiState(
    val sourceText: String = "",
    val sourceLanguageCode: String = Language.AUTO_DETECT_CODE,
    val targetLanguageCode: String = "hi",
    val outcome: TranslationOutcome? = null,
    val isTranslating: Boolean = false,
    val isFavorite: Boolean = false,
    val lastSavedRecordId: String? = null,
)

class TranslateViewModel(
    private val translationRepository: TranslationRepository,
    private val historyRepository: HistoryRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private data class DraftState(
        val text: String = "",
        val sourceCode: String? = null,
        val targetCode: String? = null,
        val outcome: TranslationOutcome? = null,
        val isTranslating: Boolean = false,
        val isFavorite: Boolean = false,
        val lastSavedRecordId: String? = null,
    )

    private val draft = MutableStateFlow(DraftState())

    val uiState: StateFlow<TranslateUiState> = combine(
        draft,
        preferencesRepository.preferences,
    ) { d, prefs ->
        TranslateUiState(
            sourceText = d.text,
            sourceLanguageCode = d.sourceCode ?: prefs.defaultSourceLanguageCode,
            targetLanguageCode = d.targetCode ?: prefs.defaultTargetLanguageCode,
            outcome = d.outcome,
            isTranslating = d.isTranslating,
            isFavorite = d.isFavorite,
            lastSavedRecordId = d.lastSavedRecordId,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TranslateUiState(),
    )

    fun setInitialTextIfEmpty(text: String) {
        if (text.isNotBlank() && draft.value.text.isEmpty()) {
            draft.update { it.copy(text = text) }
        }
    }

    fun onTextChange(text: String) {
        draft.update { it.copy(text = text, outcome = null, lastSavedRecordId = null, isFavorite = false) }
    }

    fun clearText() {
        draft.update { it.copy(text = "", outcome = null, lastSavedRecordId = null, isFavorite = false) }
    }

    fun selectSourceLanguage(code: String) {
        draft.update { it.copy(sourceCode = code, outcome = null) }
    }

    fun selectTargetLanguage(code: String) {
        draft.update { it.copy(targetCode = code, outcome = null) }
    }

    fun swapLanguages() {
        val current = uiState.value
        if (current.sourceLanguageCode == Language.AUTO_DETECT_CODE) return
        val swappedText = (current.outcome as? TranslationOutcome.Success)?.translatedText ?: current.sourceText
        draft.update {
            it.copy(
                sourceCode = current.targetLanguageCode,
                targetCode = current.sourceLanguageCode,
                text = swappedText,
                outcome = null,
            )
        }
    }

    fun translate() {
        val current = uiState.value
        if (current.sourceText.isBlank()) return
        viewModelScope.launch {
            draft.update { it.copy(isTranslating = true) }
            val outcome = translationRepository.translateOffline(
                text = current.sourceText,
                sourceLanguageCode = current.sourceLanguageCode,
                targetLanguageCode = current.targetLanguageCode,
                origin = TranslationOrigin.TEXT,
            )
            var savedId: String? = null
            if (outcome is TranslationOutcome.Success) {
                val shouldSave = preferencesRepository.preferences.first().autoSaveHistory
                if (shouldSave) {
                    val id = UUID.randomUUID().toString()
                    historyRepository.saveRecord(
                        TranslationRecord(
                            id = id,
                            sourceText = current.sourceText,
                            translatedText = outcome.translatedText,
                            sourceLanguageCode = outcome.detectedSourceLanguageCode,
                            targetLanguageCode = current.targetLanguageCode,
                            timestampMillis = System.currentTimeMillis(),
                            origin = TranslationOrigin.TEXT,
                        ),
                    )
                    savedId = id
                }
            }
            draft.update {
                it.copy(
                    isTranslating = false,
                    outcome = outcome,
                    lastSavedRecordId = savedId,
                )
            }
        }
    }

    fun toggleFavorite() {
        val id = draft.value.lastSavedRecordId ?: return
        viewModelScope.launch {
            historyRepository.toggleFavorite(id)
            draft.update { it.copy(isFavorite = !it.isFavorite) }
        }
    }

    companion object {
        fun factory(
            translationRepository: TranslationRepository,
            historyRepository: HistoryRepository,
            preferencesRepository: UserPreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                TranslateViewModel(
                    translationRepository = translationRepository,
                    historyRepository = historyRepository,
                    preferencesRepository = preferencesRepository,
                ) as T
        }
    }
}
