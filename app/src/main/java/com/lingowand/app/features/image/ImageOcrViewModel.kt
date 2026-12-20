package com.lingowand.app.features.image

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.data.ocr.HybridOcrPipeline
import com.lingowand.app.data.ocr.ImageBitmapLoader
import com.lingowand.app.domain.models.HybridOcrResult
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.models.UncertainWord
import com.lingowand.app.domain.ocr.OcrPipelineOutcome
import com.lingowand.app.domain.repository.HistoryRepository
import com.lingowand.app.domain.repository.TranslationRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class ImageOcrUiState(
    val selectedImageUri: Uri? = null,
    val previewBitmap: Bitmap? = null,
    val ocrLanguageHints: List<String> = listOf("en"),
    val targetLanguageCode: String = "hi",
    val ocrPreset: OcrAccuracyPreset = OcrAccuracyPreset.MAXIMUM_ACCURACY,
    val isRunningOcr: Boolean = false,
    val ocrOutcome: OcrPipelineOutcome? = null,
    val editedText: String = "",
    val selectedBlockIds: Set<String> = emptySet(),
    val isTranslating: Boolean = false,
    val translationOutcome: TranslationOutcome? = null,
    val isFavorite: Boolean = false,
    val lastSavedRecordId: String? = null,
    val errorMessage: String? = null,
) {
    val hybridResult: HybridOcrResult?
        get() = (ocrOutcome as? OcrPipelineOutcome.Success)?.result

    val textQueuedForTranslation: String
        get() {
            val result = hybridResult ?: return editedText
            return ImageOcrRegionHelper.textForSelectedBlocks(
                blocks = result.blocks,
                selectedBlockIds = selectedBlockIds,
                fallbackFullText = editedText,
            )
        }
}

class ImageOcrViewModel(
    private val bitmapLoader: ImageBitmapLoader,
    private val ocrPipeline: HybridOcrPipeline,
    private val translationRepository: TranslationRepository,
    private val historyRepository: HistoryRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private data class InternalState(
        val selectedImageUri: Uri? = null,
        val previewBitmap: Bitmap? = null,
        val exifRotationDegrees: Int = 0,
        val ocrLanguageHints: List<String> = listOf("en"),
        val targetLanguageCode: String? = null,
        val isRunningOcr: Boolean = false,
        val ocrOutcome: OcrPipelineOutcome? = null,
        val editedText: String = "",
        val selectedBlockIds: Set<String> = emptySet(),
        val isTranslating: Boolean = false,
        val translationOutcome: TranslationOutcome? = null,
        val isFavorite: Boolean = false,
        val lastSavedRecordId: String? = null,
        val errorMessage: String? = null,
    )

    private val internal = MutableStateFlow(InternalState())
    private var activeOcrJob: Job? = null

    val uiState: StateFlow<ImageOcrUiState> = combine(
        internal,
        preferencesRepository.preferences,
    ) { st, prefs ->
        ImageOcrUiState(
            selectedImageUri = st.selectedImageUri,
            previewBitmap = st.previewBitmap,
            ocrLanguageHints = st.ocrLanguageHints,
            targetLanguageCode = st.targetLanguageCode ?: prefs.defaultTargetLanguageCode,
            ocrPreset = prefs.ocrAccuracyPreset,
            isRunningOcr = st.isRunningOcr,
            ocrOutcome = st.ocrOutcome,
            editedText = st.editedText,
            selectedBlockIds = st.selectedBlockIds,
            isTranslating = st.isTranslating,
            translationOutcome = st.translationOutcome,
            isFavorite = st.isFavorite,
            lastSavedRecordId = st.lastSavedRecordId,
            errorMessage = st.errorMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ImageOcrUiState(),
    )

    fun createCameraCaptureFile(): File = bitmapLoader.createCameraCaptureFile()

    fun onImageSelected(uri: Uri) {
        activeOcrJob?.cancel()
        viewModelScope.launch {
            internal.update {
                it.copy(
                    selectedImageUri = uri,
                    isRunningOcr = true,
                    ocrOutcome = null,
                    translationOutcome = null,
                    errorMessage = null,
                    lastSavedRecordId = null,
                    isFavorite = false,
                )
            }
            val decoded = bitmapLoader.loadSafely(uri)
            if (decoded == null) {
                internal.update {
                    it.copy(
                        isRunningOcr = false,
                        errorMessage = "Could not decode image safely. Try selecting another image.",
                    )
                }
                return@launch
            }
            val previousBitmap = internal.value.previewBitmap
            internal.update {
                it.copy(
                    previewBitmap = decoded.bitmap,
                    exifRotationDegrees = decoded.exifRotationDegrees,
                )
            }
            if (previousBitmap != null && previousBitmap !== decoded.bitmap && !previousBitmap.isRecycled) {
                previousBitmap.recycle()
            }
            runOcrOnLoadedBitmap()
        }
    }

    fun toggleOcrLanguageHint(languageCode: String) {
        val current = internal.value.ocrLanguageHints
        val updated = if (languageCode in current) {
            if (current.size > 1) current - languageCode else current
        } else {
            current + languageCode
        }
        internal.update {
            it.copy(
                ocrLanguageHints = updated,
                translationOutcome = null,
            )
        }
        if (internal.value.previewBitmap != null) {
            runOcrOnLoadedBitmap()
        }
    }

    fun rerunOcr() {
        if (internal.value.previewBitmap != null) {
            runOcrOnLoadedBitmap()
        }
    }

    fun cancelOcr() {
        activeOcrJob?.cancel()
        internal.update { it.copy(isRunningOcr = false) }
    }

    fun selectTargetLanguage(code: String) {
        internal.update { it.copy(targetLanguageCode = code, translationOutcome = null) }
    }

    fun onEditedTextChange(text: String) {
        internal.update {
            it.copy(
                editedText = text,
                translationOutcome = null,
                lastSavedRecordId = null,
                isFavorite = false,
            )
        }
    }

    fun toggleBlockSelection(blockId: String) {
        internal.update { state ->
            val updated = if (blockId in state.selectedBlockIds) {
                state.selectedBlockIds - blockId
            } else {
                state.selectedBlockIds + blockId
            }
            state.copy(selectedBlockIds = updated, translationOutcome = null)
        }
    }

    fun selectAllBlocks() {
        val blocks = (internal.value.ocrOutcome as? OcrPipelineOutcome.Success)?.result?.blocks.orEmpty()
        internal.update {
            it.copy(
                selectedBlockIds = blocks.map { blk -> blk.id }.toSet(),
                translationOutcome = null,
            )
        }
    }

    fun clearBlockSelection() {
        internal.update { it.copy(selectedBlockIds = emptySet(), translationOutcome = null) }
    }

    fun applyUncertainAlternative(uncertainWord: UncertainWord, replacement: String) {
        internal.update { state ->
            state.copy(
                editedText = ImageOcrRegionHelper.replaceUncertainToken(
                    text = state.editedText,
                    targetWord = uncertainWord.word,
                    replacement = replacement,
                ),
                translationOutcome = null,
            )
        }
    }

    fun translateRecognizedText() {
        val currentUi = uiState.value
        val textToTranslate = currentUi.textQueuedForTranslation.trim()
        if (textToTranslate.isEmpty()) return

        val detectedSource = currentUi.hybridResult?.detectedLanguages?.firstOrNull()
            ?: currentUi.ocrLanguageHints.firstOrNull()
            ?: "auto"

        viewModelScope.launch {
            internal.update { it.copy(isTranslating = true) }
            val outcome = translationRepository.translateOffline(
                text = textToTranslate,
                sourceLanguageCode = detectedSource,
                targetLanguageCode = currentUi.targetLanguageCode,
                origin = TranslationOrigin.IMAGE_OCR,
            )
            var savedId: String? = null
            if (outcome is TranslationOutcome.Success) {
                val shouldSave = preferencesRepository.preferences.first().autoSaveHistory
                if (shouldSave) {
                    val id = UUID.randomUUID().toString()
                    historyRepository.saveRecord(
                        TranslationRecord(
                            id = id,
                            sourceText = textToTranslate,
                            translatedText = outcome.translatedText,
                            sourceLanguageCode = outcome.detectedSourceLanguageCode,
                            targetLanguageCode = currentUi.targetLanguageCode,
                            timestampMillis = System.currentTimeMillis(),
                            origin = TranslationOrigin.IMAGE_OCR,
                        ),
                    )
                    savedId = id
                }
            }
            internal.update {
                it.copy(
                    isTranslating = false,
                    translationOutcome = outcome,
                    lastSavedRecordId = savedId,
                    isFavorite = false,
                )
            }
        }
    }

    fun toggleFavorite() {
        val id = internal.value.lastSavedRecordId ?: return
        viewModelScope.launch {
            historyRepository.toggleFavorite(id)
            internal.update { it.copy(isFavorite = !it.isFavorite) }
        }
    }

    fun clearImage() {
        activeOcrJob?.cancel()
        val prev = internal.value.previewBitmap
        internal.value = InternalState(
            ocrLanguageHints = internal.value.ocrLanguageHints,
            targetLanguageCode = internal.value.targetLanguageCode,
        )
        if (prev != null && !prev.isRecycled) prev.recycle()
    }

    private fun runOcrOnLoadedBitmap() {
        val st = internal.value
        val bitmap = st.previewBitmap ?: return
        activeOcrJob?.cancel()
        activeOcrJob = viewModelScope.launch {
            val preset = preferencesRepository.preferences.first().ocrAccuracyPreset
            internal.update {
                it.copy(
                    isRunningOcr = true,
                    ocrOutcome = null,
                    errorMessage = null,
                )
            }
            val outcome = ocrPipeline.recognizeBitmap(
                bitmap = bitmap,
                exifRotationDegrees = st.exifRotationDegrees,
                languageHints = st.ocrLanguageHints,
                preset = preset,
            )
            val recognizedText = (outcome as? OcrPipelineOutcome.Success)?.result?.mergedText.orEmpty()
            val allBlockIds = (outcome as? OcrPipelineOutcome.Success)
                ?.result
                ?.blocks
                ?.map { it.id }
                ?.toSet()
                ?: emptySet()

            internal.update {
                it.copy(
                    isRunningOcr = false,
                    ocrOutcome = outcome,
                    editedText = recognizedText,
                    selectedBlockIds = allBlockIds,
                )
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeOcrJob?.cancel()
        val bmp = internal.value.previewBitmap
        if (bmp != null && !bmp.isRecycled) bmp.recycle()
    }

    companion object {
        fun factory(
            bitmapLoader: ImageBitmapLoader,
            ocrPipeline: HybridOcrPipeline,
            translationRepository: TranslationRepository,
            historyRepository: HistoryRepository,
            preferencesRepository: UserPreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                ImageOcrViewModel(
                    bitmapLoader = bitmapLoader,
                    ocrPipeline = ocrPipeline,
                    translationRepository = translationRepository,
                    historyRepository = historyRepository,
                    preferencesRepository = preferencesRepository,
                ) as T
        }
    }
}
