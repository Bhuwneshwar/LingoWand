package com.lingowand.app.features.pdf

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.data.pdf.PdfDocumentProcessor
import com.lingowand.app.data.pdf.PdfDocumentSummary
import com.lingowand.app.data.pdf.PdfExtractionMethod
import com.lingowand.app.data.pdf.PdfPageExtractionOutcome
import com.lingowand.app.data.pdf.PdfTextNormalizer
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.models.TranslationRecord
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
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

data class PdfPageState(
    val pageNumber: Int,
    val originalText: String,
    val translatedText: String?,
    val method: PdfExtractionMethod,
)

data class PdfTranslateUiState(
    val documentName: String = "",
    val pageCount: Int = 0,
    val currentPageIndex: Int = 0,
    val ocrLanguageHints: List<String> = listOf("en"),
    val targetLanguageCode: String = "hi",
    val isBusy: Boolean = false,
    val progressLabel: String? = null,
    val pages: Map<Int, PdfPageState> = emptyMap(),
    val errorOutcome: TranslationOutcome? = null,
    val ocrModelRequiredReason: String? = null,
    val statusMessage: String? = null,
) {
    val currentPageState: PdfPageState?
        get() = pages[currentPageIndex]
}

class PdfTranslateViewModel(
    private val processor: PdfDocumentProcessor,
    private val translationRepository: TranslationRepository,
    private val historyRepository: HistoryRepository,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private data class InternalState(
        val summary: PdfDocumentSummary? = null,
        val currentPageIndex: Int = 0,
        val ocrLanguageHints: List<String> = listOf("en"),
        val targetLanguageCode: String? = null,
        val isBusy: Boolean = false,
        val progressLabel: String? = null,
        val pages: Map<Int, PdfPageState> = emptyMap(),
        val errorOutcome: TranslationOutcome? = null,
        val ocrModelRequiredReason: String? = null,
        val statusMessage: String? = null,
    )

    private val internal = MutableStateFlow(InternalState())
    private var activeJob: Job? = null

    val uiState: StateFlow<PdfTranslateUiState> = combine(
        internal,
        preferencesRepository.preferences,
    ) { st, prefs ->
        PdfTranslateUiState(
            documentName = st.summary?.displayName.orEmpty(),
            pageCount = st.summary?.pageCount ?: 0,
            currentPageIndex = st.currentPageIndex,
            ocrLanguageHints = st.ocrLanguageHints,
            targetLanguageCode = st.targetLanguageCode ?: prefs.defaultTargetLanguageCode,
            isBusy = st.isBusy,
            progressLabel = st.progressLabel,
            pages = st.pages,
            errorOutcome = st.errorOutcome,
            ocrModelRequiredReason = st.ocrModelRequiredReason,
            statusMessage = st.statusMessage,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = PdfTranslateUiState(),
    )

    fun importPdf(uri: Uri) {
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            internal.update {
                it.copy(
                    isBusy = true,
                    progressLabel = "Opening PDF...",
                    pages = emptyMap(),
                    errorOutcome = null,
                    ocrModelRequiredReason = null,
                    statusMessage = null,
                )
            }
            processor.openPdf(uri)
                .onSuccess { summary ->
                    internal.update {
                        it.copy(
                            summary = summary,
                            currentPageIndex = 0,
                            isBusy = false,
                            progressLabel = null,
                        )
                    }
                    loadAndTranslatePage(0)
                }
                .onFailure { ex ->
                    internal.update {
                        it.copy(
                            isBusy = false,
                            progressLabel = null,
                            statusMessage = ex.localizedMessage ?: "Failed to import PDF.",
                        )
                    }
                }
        }
    }

    fun goToPage(index: Int) {
        val count = internal.value.summary?.pageCount ?: return
        val clamped = index.coerceIn(0, count - 1)
        internal.update {
            it.copy(
                currentPageIndex = clamped,
                errorOutcome = null,
                ocrModelRequiredReason = null,
            )
        }
        if (internal.value.pages[clamped] == null) {
            loadAndTranslatePage(clamped)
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
        internal.update {
            it.copy(
                targetLanguageCode = code,
                pages = it.pages.mapValues { (_, p) -> p.copy(translatedText = null) },
                errorOutcome = null,
            )
        }
    }

    fun translateCurrentPage() {
        loadAndTranslatePage(internal.value.currentPageIndex)
    }

    fun translateAllPagesStreaming() {
        val summary = internal.value.summary ?: return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val targetCode = uiState.value.targetLanguageCode
            internal.update {
                it.copy(isBusy = true, errorOutcome = null, ocrModelRequiredReason = null, statusMessage = null)
            }
            for (idx in 0 until summary.pageCount) {
                if (!isActive) break
                internal.update {
                    it.copy(progressLabel = "Processing page ${idx + 1} of ${summary.pageCount}...")
                }
                val stopEarly = processSinglePage(
                    summary = summary,
                    pageIndex = idx,
                    targetCode = targetCode,
                    preset = prefs.ocrAccuracyPreset,
                    saveToHistory = false,
                )
                if (stopEarly) break
            }
            internal.update {
                it.copy(
                    isBusy = false,
                    progressLabel = null,
                    statusMessage = "Processed ${internal.value.pages.size} of ${summary.pageCount} pages.",
                )
            }
        }
    }

    fun cancelProcessing() {
        activeJob?.cancel()
        internal.update { it.copy(isBusy = false, progressLabel = null) }
    }

    fun buildExportContent(): String? {
        val state = uiState.value
        if (state.pages.isEmpty()) return null
        val orderedPages = state.pages.entries
            .sortedBy { it.key }
            .map { (_, p) ->
                p.pageNumber to (p.translatedText ?: p.originalText)
            }
        return PdfTextNormalizer.formatExportDocument(state.documentName, orderedPages)
    }

    fun exportToUri(context: Context, uri: Uri) {
        val content = buildExportContent() ?: return
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { writer ->
                    writer.write(content)
                } ?: error("Cannot write to selected file")
            }.onSuccess {
                internal.update { it.copy(statusMessage = "Translated text exported successfully.") }
            }.onFailure { ex ->
                internal.update { it.copy(statusMessage = ex.localizedMessage ?: "Export failed.") }
            }
        }
    }

    private fun loadAndTranslatePage(pageIndex: Int) {
        val summary = internal.value.summary ?: return
        activeJob?.cancel()
        activeJob = viewModelScope.launch {
            val prefs = preferencesRepository.preferences.first()
            val targetCode = uiState.value.targetLanguageCode
            internal.update {
                it.copy(
                    isBusy = true,
                    progressLabel = "Extracting page ${pageIndex + 1} of ${summary.pageCount}...",
                    errorOutcome = null,
                    ocrModelRequiredReason = null,
                    statusMessage = null,
                )
            }
            processSinglePage(
                summary = summary,
                pageIndex = pageIndex,
                targetCode = targetCode,
                preset = prefs.ocrAccuracyPreset,
                saveToHistory = prefs.autoSaveHistory,
            )
            internal.update { it.copy(isBusy = false, progressLabel = null) }
        }
    }

    /** Returns true if batch streaming should halt early (e.g. missing offline model). */
    private suspend fun processSinglePage(
        summary: PdfDocumentSummary,
        pageIndex: Int,
        targetCode: String,
        preset: com.lingowand.app.domain.models.OcrAccuracyPreset,
        saveToHistory: Boolean,
    ): Boolean {
        val hints = internal.value.ocrLanguageHints
        val cachedPage = internal.value.pages[pageIndex]

        val extractedText: String
        val method: PdfExtractionMethod
        if (cachedPage != null) {
            extractedText = cachedPage.originalText
            method = cachedPage.method
        } else {
            when (
                val extractOutcome = processor.extractPage(
                    pdfFile = summary.cachedFile,
                    pageIndexZeroBased = pageIndex,
                    ocrLanguageHints = hints,
                    preset = preset,
                )
            ) {
                is PdfPageExtractionOutcome.OcrModelRequired -> {
                    internal.update { it.copy(ocrModelRequiredReason = extractOutcome.reason) }
                    return true
                }

                is PdfPageExtractionOutcome.Error -> {
                    internal.update { it.copy(statusMessage = extractOutcome.message) }
                    return false
                }

                is PdfPageExtractionOutcome.Success -> {
                    extractedText = extractOutcome.text
                    method = extractOutcome.method
                }
            }
        }

        if (extractedText.isBlank()) {
            internal.update { st ->
                st.copy(
                    pages = st.pages + (
                        pageIndex to PdfPageState(
                            pageNumber = pageIndex + 1,
                            originalText = "",
                            translatedText = "",
                            method = method,
                        )
                    ),
                )
            }
            return false
        }

        val trOutcome = translationRepository.translateOffline(
            text = extractedText,
            sourceLanguageCode = "auto",
            targetLanguageCode = targetCode,
            origin = TranslationOrigin.PDF,
        )

        return when (trOutcome) {
            is TranslationOutcome.Success -> {
                internal.update { st ->
                    st.copy(
                        pages = st.pages + (
                            pageIndex to PdfPageState(
                                pageNumber = pageIndex + 1,
                                originalText = extractedText,
                                translatedText = trOutcome.translatedText,
                                method = method,
                            )
                        ),
                    )
                }
                if (saveToHistory) {
                    historyRepository.saveRecord(
                        TranslationRecord(
                            id = UUID.randomUUID().toString(),
                            sourceText = extractedText.take(1_500),
                            translatedText = trOutcome.translatedText.take(1_500),
                            sourceLanguageCode = trOutcome.detectedSourceLanguageCode,
                            targetLanguageCode = targetCode,
                            timestampMillis = System.currentTimeMillis(),
                            origin = TranslationOrigin.PDF,
                        ),
                    )
                }
                false
            }

            is TranslationOutcome.ModelUnavailable,
            is TranslationOutcome.UnsupportedPair -> {
                internal.update { st ->
                    st.copy(
                        pages = st.pages + (
                            pageIndex to PdfPageState(
                                pageNumber = pageIndex + 1,
                                originalText = extractedText,
                                translatedText = null,
                                method = method,
                            )
                        ),
                        errorOutcome = trOutcome,
                    )
                }
                true
            }

            is TranslationOutcome.Error -> {
                internal.update { st ->
                    st.copy(
                        pages = st.pages + (
                            pageIndex to PdfPageState(
                                pageNumber = pageIndex + 1,
                                originalText = extractedText,
                                translatedText = null,
                                method = method,
                            )
                        ),
                        errorOutcome = trOutcome,
                    )
                }
                false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        activeJob?.cancel()
        internal.value.summary?.cachedFile?.delete()
    }

    companion object {
        fun factory(
            processor: PdfDocumentProcessor,
            translationRepository: TranslationRepository,
            historyRepository: HistoryRepository,
            preferencesRepository: UserPreferencesRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PdfTranslateViewModel(
                    processor = processor,
                    translationRepository = translationRepository,
                    historyRepository = historyRepository,
                    preferencesRepository = preferencesRepository,
                ) as T
        }
    }
}
