package com.lingowand.app.domain.models

/**
 * Categories of downloadable or bundled offline AI models.
 */
enum class ModelCategory(val label: String) {
    OCR_DETECTION("OCR Text Detection"),
    OCR_RECOGNITION("OCR Recognition"),
    TESSERACT_DATA("Tesseract Tessdata"),
    TRANSLATION("Offline Translation"),
    LANGUAGE_ID("Language Identification"),
}

/**
 * Installation and download lifecycle state of an offline model package.
 */
sealed interface ModelInstallState {
    data object Bundled : ModelInstallState
    data object NotInstalled : ModelInstallState
    data class Downloading(val progressFraction: Float) : ModelInstallState
    data class Paused(val progressFraction: Float) : ModelInstallState
    data object Installed : ModelInstallState
    data class Failed(val reason: String) : ModelInstallState
}

/**
 * Metadata and runtime status for an offline OCR or translation model.
 */
data class LanguageModelInfo(
    val id: String,
    val name: String,
    val engineLabel: String,
    val category: ModelCategory,
    val supportedLanguageCodes: List<String>,
    val version: String,
    val sizeBytes: Long,
    val sha256: String?,
    val state: ModelInstallState,
) {
    val isReadyOffline: Boolean
        get() = state is ModelInstallState.Bundled || state is ModelInstallState.Installed
}
