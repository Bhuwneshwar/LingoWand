package com.lingowand.app.features.camera

import android.content.Context
import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.data.ocr.HybridOcrPipeline
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.OcrBlock
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
import com.lingowand.app.domain.ocr.OcrPipelineOutcome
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
import java.util.concurrent.atomic.AtomicBoolean

data class CameraTranslateUiState(
    val isFrozen: Boolean = false,
    val torchEnabled: Boolean = false,
    val zoomRatio: Float = 1f,
    val minZoom: Float = 1f,
    val maxZoom: Float = 4f,
    val ocrLanguageHints: List<String> = listOf("en"),
    val targetLanguageCode: String = "hi",
    val isAnalyzing: Boolean = false,
    val detectedBlocks: List<OcrBlock> = emptyList(),
    val frameWidth: Int = 1,
    val frameHeight: Int = 1,
    val extractedText: String = "",
    val detectedSourceCode: String? = null,
    val translationOutcome: TranslationOutcome? = null,
    val statusNotice: String? = null,
    val frozenFrame: Bitmap? = null,
)

class CameraTranslateViewModel(
    private val ocrPipeline: HybridOcrPipeline,
    private val translationRepository: TranslationRepository,
    private val historyRepository: HistoryRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private data class InternalState(
        val isFrozen: Boolean = false,
        val torchEnabled: Boolean = false,
        val zoomRatio: Float = 1f,
        val minZoom: Float = 1f,
        val maxZoom: Float = 4f,
        val ocrLanguageHints: List<String> = listOf("en"),
        val targetLanguageCode: String? = null,
        val isAnalyzing: Boolean = false,
        val detectedBlocks: List<OcrBlock> = emptyList(),
        val frameWidth: Int = 1,
        val frameHeight: Int = 1,
        val extractedText: String = "",
        val detectedSourceCode: String? = null,
        val translationOutcome: TranslationOutcome? = null,
        val statusNotice: String? = null,
        val frozenFrame: Bitmap? = null,
    )

    private val internal = MutableStateFlow(InternalState())
    private val processingLock = AtomicBoolean(false)
    private var lastProcessedMs = 0L

    val uiState: StateFlow<CameraTranslateUiState> = combine(
        internal,
        preferencesRepository.preferences,
    ) { st, prefs ->
        CameraTranslateUiState(
            isFrozen = st.isFrozen,
            torchEnabled = st.torchEnabled,
            zoomRatio = st.zoomRatio,
            minZoom = st.minZoom,
            maxZoom = st.maxZoom,
            ocrLanguageHints = st.ocrLanguageHints,
            targetLanguageCode = st.targetLanguageCode ?: prefs.defaultTargetLanguageCode,
            isAnalyzing = st.isAnalyzing,
            detectedBlocks = st.detectedBlocks,
            frameWidth = st.frameWidth,
            frameHeight = st.frameHeight,
            extractedText = st.extractedText,
            detectedSourceCode = st.detectedSourceCode,
            translationOutcome = st.translationOutcome,
            statusNotice = st.statusNotice,
            frozenFrame = st.frozenFrame,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = CameraTranslateUiState(),
    )

    fun onZoomBoundsChanged(minZoom: Float, maxZoom: Float) {
        internal.update {
            it.copy(
                minZoom = minZoom.coerceAtLeast(1f),
                maxZoom = maxZoom.coerceAtLeast(minZoom),
                zoomRatio = it.zoomRatio.coerceIn(minZoom, maxZoom),
            )
        }
    }

    fun onZoomChanged(ratio: Float) {
        internal.update {
            it.copy(zoomRatio = ratio.coerceIn(it.minZoom, it.maxZoom))
        }
    }

    fun toggleTorch() {
        internal.update { it.copy(torchEnabled = !it.torchEnabled) }
    }

    fun toggleFrozen() {
        val current = internal.value
        if (current.isFrozen) {
            val old = current.frozenFrame
            internal.update { it.copy(isFrozen = false, frozenFrame = null, statusNotice = null) }
            if (old != null && !old.isRecycled) old.recycle()
        } else {
            internal.update { it.copy(isFrozen = true) }
        }
    }

    fun toggleOcrLanguageHint(code: String) {
        val current = internal.value.ocrLanguageHints
        val updated = if (code in current) {
            if (current.size > 1) current - code else current
        } else {
            current + code
        }
        internal.update { it.copy(ocrLanguageHints = updated) }
    }

    fun selectTargetLanguage(code: String) {
        internal.update { it.copy(targetLanguageCode = code) }
    }

    fun onLiveBitmapAvailable(rotatedBitmap: Bitmap) {
        val st = internal.value
        val now = System.currentTimeMillis()
        if (st.isFrozen || now - lastProcessedMs < 900L || !processingLock.compareAndSet(false, true)) {
            if (!rotatedBitmap.isRecycled) rotatedBitmap.recycle()
            return
        }
        lastProcessedMs = now

        viewModelScope.launch {
            try {
                analyzeAndTranslate(rotatedBitmap, OcrAccuracyPreset.BALANCED, keepFrozenFrame = false)
            } finally {
                processingLock.set(false)
            }
        }
    }

    fun onCapturedSnapshot(context: Context, capturedBitmap: Bitmap) {
        viewModelScope.launch {
            internal.update { it.copy(isFrozen = true, statusNotice = "Analyzing captured frame...") }
            val previous = internal.value.frozenFrame
            if (previous != null && !previous.isRecycled && previous !== capturedBitmap) {
                previous.recycle()
            }
            internal.update { it.copy(frozenFrame = capturedBitmap) }

            val preset = preferencesRepository.preferences.first().ocrAccuracyPreset
            analyzeAndTranslate(capturedBitmap, preset, keepFrozenFrame = true)

            val ui = uiState.value
            val translated = (ui.translationOutcome as? TranslationOutcome.Success)?.translatedText.orEmpty()
            val src = ui.detectedSourceCode ?: ui.ocrLanguageHints.firstOrNull() ?: "auto"
            val saveRes = CameraViewfinderHelper.saveTranslatedSnapshot(
                context = context,
                frameBitmap = capturedBitmap,
                translatedText = translated,
                sourceCode = src,
                targetCode = ui.targetLanguageCode,
            )
            saveRes.onSuccess { msg ->
                val shouldSaveHistory = preferencesRepository.preferences.first().autoSaveHistory
                if (shouldSaveHistory && translated.isNotEmpty() && ui.extractedText.isNotEmpty()) {
                    historyRepository.saveRecord(
                        TranslationRecord(
                            id = UUID.randomUUID().toString(),
                            sourceText = ui.extractedText,
                            translatedText = translated,
                            sourceLanguageCode = src,
                            targetLanguageCode = ui.targetLanguageCode,
                            timestampMillis = System.currentTimeMillis(),
                            origin = TranslationOrigin.CAMERA_OCR,
                        ),
                    )
                }
                internal.update { it.copy(statusNotice = msg) }
            }.onFailure { err ->
                internal.update { it.copy(statusNotice = err.localizedMessage ?: "Failed to save image") }
            }
        }
    }

    private suspend fun analyzeAndTranslate(
        bitmap: Bitmap,
        preset: OcrAccuracyPreset,
        keepFrozenFrame: Boolean,
    ) {
        internal.update {
            it.copy(
                isAnalyzing = true,
                frameWidth = bitmap.width.coerceAtLeast(1),
                frameHeight = bitmap.height.coerceAtLeast(1),
            )
        }

        try {
            val hints = internal.value.ocrLanguageHints
            when (val ocrOutcome = ocrPipeline.recognizeBitmap(bitmap, 0, hints, preset)) {
                is OcrPipelineOutcome.ModelRequired -> {
                    internal.update {
                        it.copy(
                            isAnalyzing = false,
                            detectedBlocks = emptyList(),
                            extractedText = "",
                            translationOutcome = TranslationOutcome.ModelUnavailable(
                                sourceLanguageCode = ocrOutcome.languageCode,
                                targetLanguageCode = uiState.value.targetLanguageCode,
                                reason = ocrOutcome.reason,
                            ),
                        )
                    }
                }

                is OcrPipelineOutcome.Error -> {
                    internal.update {
                        it.copy(isAnalyzing = false, statusNotice = ocrOutcome.message)
                    }
                }

                is OcrPipelineOutcome.Success -> {
                    val result = ocrOutcome.result
                    val text = result.mergedText.trim()
                    if (text.isEmpty()) {
                        internal.update {
                            it.copy(
                                isAnalyzing = false,
                                detectedBlocks = emptyList(),
                                extractedText = "",
                            )
                        }
                        return
                    }

                    val targetCode = uiState.value.targetLanguageCode
                    val srcHint = result.detectedLanguages.firstOrNull() ?: hints.firstOrNull() ?: "auto"
                    val trOutcome = translationRepository.translateOffline(
                        text = text,
                        sourceLanguageCode = srcHint,
                        targetLanguageCode = targetCode,
                        origin = TranslationOrigin.CAMERA_OCR,
                    )
                    val resolvedSrc = (trOutcome as? TranslationOutcome.Success)?.detectedSourceLanguageCode
                        ?: srcHint
                    internal.update {
                        it.copy(
                            isAnalyzing = false,
                            detectedBlocks = result.blocks,
                            extractedText = text,
                            detectedSourceCode = resolvedSrc,
                            translationOutcome = trOutcome,
                        )
                    }
                }
            }
        } finally {
            if (!keepFrozenFrame && !bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        val bmp = internal.value.frozenFrame
        if (bmp != null && !bmp.isRecycled) bmp.recycle()
    }

    companion object {
        fun factory(
            ocrPipeline: HybridOcrPipeline,
            translationRepository: TranslationRepository,
            historyRepository: HistoryRepository,
            preferencesRepository: UserPreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                CameraTranslateViewModel(
                    ocrPipeline = ocrPipeline,
                    translationRepository = translationRepository,
                    historyRepository = historyRepository,
                    preferencesRepository = preferencesRepository,
                ) as T
        }
    }
}
