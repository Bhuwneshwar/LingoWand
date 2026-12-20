package com.lingowand.app.features.voice

import android.app.Application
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

data class VoiceTranslateUiState(
    val sourceLanguageCode: String = "en",
    val targetLanguageCode: String = "hi",
    val transcriptText: String = "",
    val speechState: SpeechRecognitionState = SpeechRecognitionState(),
    val ttsState: TtsPlayerState = TtsPlayerState(),
    val isTranslating: Boolean = false,
    val translationOutcome: TranslationOutcome? = null,
    val isFavorite: Boolean = false,
    val lastSavedRecordId: String? = null,
)

class VoiceTranslateViewModel(
    application: Application,
    private val translationRepository: TranslationRepository,
    private val historyRepository: HistoryRepository,
    private val preferencesRepository: UserPreferencesRepository,
    private val ttsPlayer: OfflineTtsPlayer,
) : ViewModel() {

    private data class Draft(
        val sourceCode: String = "en",
        val targetCode: String? = null,
        val transcriptText: String = "",
        val isTranslating: Boolean = false,
        val outcome: TranslationOutcome? = null,
        val isFavorite: Boolean = false,
        val lastSavedRecordId: String? = null,
    )

    private val draft = MutableStateFlow(Draft())

    private val speechRecognizer = OfflineSpeechRecognizer(application) { finalTranscript ->
        draft.update { it.copy(transcriptText = finalTranscript, outcome = null) }
        translateCurrentTranscript()
    }

    val uiState: StateFlow<VoiceTranslateUiState> = combine(
        draft,
        speechRecognizer.state,
        ttsPlayer.state,
        preferencesRepository.preferences,
    ) { d, speech, tts, prefs ->
        VoiceTranslateUiState(
            sourceLanguageCode = d.sourceCode,
            targetLanguageCode = d.targetCode ?: prefs.defaultTargetLanguageCode,
            transcriptText = d.transcriptText,
            speechState = speech,
            ttsState = tts,
            isTranslating = d.isTranslating,
            translationOutcome = d.outcome,
            isFavorite = d.isFavorite,
            lastSavedRecordId = d.lastSavedRecordId,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = VoiceTranslateUiState(),
    )

    fun selectSourceLanguage(code: String) {
        if (code == Language.AUTO_DETECT_CODE) return
        draft.update { it.copy(sourceCode = code, outcome = null) }
    }

    fun selectTargetLanguage(code: String) {
        ttsPlayer.stop()
        draft.update { it.copy(targetCode = code, outcome = null) }
    }

    fun swapLanguages() {
        val st = uiState.value
        ttsPlayer.stop()
        draft.update {
            it.copy(
                sourceCode = st.targetLanguageCode,
                targetCode = st.sourceLanguageCode,
                outcome = null,
            )
        }
    }

    fun onTranscriptChanged(text: String) {
        draft.update { it.copy(transcriptText = text, outcome = null) }
    }

    fun toggleListening() {
        if (speechRecognizer.state.value.isListening) {
            speechRecognizer.stopListening()
        } else {
            ttsPlayer.stop()
            speechRecognizer.startListening(uiState.value.sourceLanguageCode)
        }
    }

    fun translateCurrentTranscript() {
        val st = uiState.value
        val text = st.transcriptText.trim()
        if (text.isEmpty()) return

        viewModelScope.launch {
            draft.update { it.copy(isTranslating = true) }
            val outcome = translationRepository.translateOffline(
                text = text,
                sourceLanguageCode = st.sourceLanguageCode,
                targetLanguageCode = st.targetLanguageCode,
                origin = TranslationOrigin.VOICE,
            )
            var savedId: String? = null
            if (outcome is TranslationOutcome.Success) {
                val shouldSave = preferencesRepository.preferences.first().autoSaveHistory
                if (shouldSave) {
                    val id = UUID.randomUUID().toString()
                    historyRepository.saveRecord(
                        TranslationRecord(
                            id = id,
                            sourceText = text,
                            translatedText = outcome.translatedText,
                            sourceLanguageCode = outcome.detectedSourceLanguageCode,
                            targetLanguageCode = st.targetLanguageCode,
                            timestampMillis = System.currentTimeMillis(),
                            origin = TranslationOrigin.VOICE,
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
                    isFavorite = false,
                )
            }
        }
    }

    fun playOrPauseTranslation() {
        val st = uiState.value
        val translated = (st.translationOutcome as? TranslationOutcome.Success)?.translatedText ?: return
        if (st.ttsState.status == TtsPlaybackStatus.PLAYING) {
            ttsPlayer.pause()
        } else {
            ttsPlayer.speakOrResume(translated, st.targetLanguageCode)
        }
    }

    fun stopPlayback() {
        ttsPlayer.stop()
    }

    fun toggleFavorite() {
        val id = draft.value.lastSavedRecordId ?: return
        viewModelScope.launch {
            historyRepository.toggleFavorite(id)
            draft.update { it.copy(isFavorite = !it.isFavorite) }
        }
    }

    override fun onCleared() {
        super.onCleared()
        speechRecognizer.release()
        ttsPlayer.stop()
    }

    companion object {
        fun factory(
            application: Application,
            translationRepository: TranslationRepository,
            historyRepository: HistoryRepository,
            preferencesRepository: UserPreferencesRepository,
            ttsPlayer: OfflineTtsPlayer,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                VoiceTranslateViewModel(
                    application = application,
                    translationRepository = translationRepository,
                    historyRepository = historyRepository,
                    preferencesRepository = preferencesRepository,
                    ttsPlayer = ttsPlayer,
                ) as T
        }
    }
}
