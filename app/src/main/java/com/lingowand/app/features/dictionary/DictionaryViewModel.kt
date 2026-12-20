package com.lingowand.app.features.dictionary

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.data.repository.DictionaryRepository
import com.lingowand.app.domain.models.DictionaryEntry
import com.lingowand.app.features.voice.OfflineTtsPlayer
import com.lingowand.app.features.voice.TtsPlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class DictionaryFilter(val label: String) {
    ALL("All"),
    WORDS("Words"),
    PHRASES("Phrases"),
    SAVED("Saved"),
}

data class DictionaryUiState(
    val query: String = "",
    val filter: DictionaryFilter = DictionaryFilter.ALL,
    val entries: List<DictionaryEntry> = emptyList(),
    val ttsState: TtsPlayerState = TtsPlayerState(),
)

object DictionarySearchHelper {
    fun filterEntries(
        all: List<DictionaryEntry>,
        query: String,
        filter: DictionaryFilter,
    ): List<DictionaryEntry> {
        val q = query.trim()
        return all.filter { entry ->
            val matchesFilter = when (filter) {
                DictionaryFilter.ALL -> true
                DictionaryFilter.WORDS -> !entry.isPhrase
                DictionaryFilter.PHRASES -> entry.isPhrase
                DictionaryFilter.SAVED -> entry.isSaved
            }
            val matchesQuery = q.isEmpty() ||
                entry.word.contains(q, ignoreCase = true) ||
                entry.definition.contains(q, ignoreCase = true) ||
                entry.hindiTranslation.contains(q, ignoreCase = true) ||
                entry.bengaliTranslation.contains(q, ignoreCase = true) ||
                entry.odiaTranslation.contains(q, ignoreCase = true) ||
                entry.category.contains(q, ignoreCase = true)
            matchesFilter && matchesQuery
        }
    }
}

class DictionaryViewModel(
    private val repository: DictionaryRepository,
    private val ttsPlayer: OfflineTtsPlayer,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(DictionaryFilter.ALL)

    val uiState: StateFlow<DictionaryUiState> = combine(
        query,
        filter,
        repository.entries,
        ttsPlayer.state,
    ) { q, f, allEntries, tts ->
        DictionaryUiState(
            query = q,
            filter = f,
            entries = DictionarySearchHelper.filterEntries(allEntries, q, f),
            ttsState = tts,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = DictionaryUiState(),
    )

    fun onQueryChanged(value: String) {
        query.value = value
    }

    fun onFilterChanged(newFilter: DictionaryFilter) {
        filter.value = newFilter
    }

    fun toggleSaved(entryId: String) {
        viewModelScope.launch { repository.toggleSaved(entryId) }
    }

    fun addCustomWord(word: String, definition: String, hindi: String, bengali: String, odia: String) {
        viewModelScope.launch {
            repository.addCustomVocabulary(word, definition, hindi, bengali, odia)
        }
    }

    fun pronounce(text: String, languageCode: String = "en") {
        ttsPlayer.speakOrResume(text, languageCode)
    }

    override fun onCleared() {
        super.onCleared()
        ttsPlayer.stop()
    }

    companion object {
        fun factory(
            repository: DictionaryRepository,
            ttsPlayer: OfflineTtsPlayer,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                DictionaryViewModel(repository, ttsPlayer) as T
        }
    }
}
