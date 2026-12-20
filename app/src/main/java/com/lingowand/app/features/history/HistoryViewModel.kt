package com.lingowand.app.features.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.repository.HistoryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HistoryUiState(
    val query: String = "",
    val favoritesOnly: Boolean = false,
    val records: List<TranslationRecord> = emptyList(),
)

class HistoryViewModel(
    private val historyRepository: HistoryRepository,
) : ViewModel() {

    private val query = MutableStateFlow("")
    private val favoritesOnly = MutableStateFlow(false)

    val uiState: StateFlow<HistoryUiState> = combine(
        query,
        favoritesOnly,
        historyRepository.records,
    ) { q, favOnly, allRecords ->
        val filtered = allRecords.filter { record ->
            val matchesFav = !favOnly || record.isFavorite
            val matchesQuery = q.isBlank() ||
                record.sourceText.contains(q, ignoreCase = true) ||
                record.translatedText.contains(q, ignoreCase = true)
            matchesFav && matchesQuery
        }
        HistoryUiState(query = q, favoritesOnly = favOnly, records = filtered)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = HistoryUiState(),
    )

    fun onQueryChanged(value: String) {
        query.value = value
    }

    fun setFavoritesOnly(value: Boolean) {
        favoritesOnly.value = value
    }

    fun toggleFavorite(recordId: String) {
        viewModelScope.launch { historyRepository.toggleFavorite(recordId) }
    }

    fun deleteRecord(recordId: String) {
        viewModelScope.launch { historyRepository.deleteRecord(recordId) }
    }

    fun clearAll() {
        viewModelScope.launch { historyRepository.clearAll() }
    }

    companion object {
        fun factory(historyRepository: HistoryRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    HistoryViewModel(historyRepository) as T
            }
    }
}
