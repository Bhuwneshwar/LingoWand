package com.lingowand.app.features.modelmanager

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.domain.models.LanguageModelInfo
import com.lingowand.app.domain.repository.ModelRepository
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ModelManagerUiState(
    val models: List<LanguageModelInfo> = emptyList(),
) {
    val totalInstalledBytes: Long
        get() = models.filter { it.isReadyOffline }.sumOf { it.sizeBytes }
}

class ModelManagerViewModel(
    private val modelRepository: ModelRepository,
) : ViewModel() {

    val uiState: StateFlow<ModelManagerUiState> = modelRepository.models
        .map { ModelManagerUiState(models = it) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = ModelManagerUiState(),
        )

    fun refresh() {
        viewModelScope.launch { modelRepository.refreshCatalog() }
    }

    fun download(modelId: String) {
        viewModelScope.launch { modelRepository.downloadModel(modelId) }
    }

    fun pause(modelId: String) {
        viewModelScope.launch { modelRepository.pauseDownload(modelId) }
    }

    fun cancel(modelId: String) {
        viewModelScope.launch { modelRepository.cancelDownload(modelId) }
    }

    fun delete(modelId: String) {
        viewModelScope.launch { modelRepository.deleteModel(modelId) }
    }

    companion object {
        fun factory(modelRepository: ModelRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T =
                    ModelManagerViewModel(modelRepository) as T
            }
    }
}
