package com.lingowand.app.domain.models

/**
 * Source feature that produced a translation record.
 */
enum class TranslationOrigin(val label: String) {
    TEXT("Text"),
    IMAGE_OCR("Image OCR"),
    CAMERA_OCR("Live Camera"),
    FLOATING_WAND("Floating Wand"),
    PDF("PDF"),
    VOICE("Voice"),
}

/**
 * Local translation record stored strictly on-device.
 */
data class TranslationRecord(
    val id: String,
    val sourceText: String,
    val translatedText: String,
    val sourceLanguageCode: String,
    val targetLanguageCode: String,
    val timestampMillis: Long,
    val isFavorite: Boolean = false,
    val origin: TranslationOrigin = TranslationOrigin.TEXT,
)

/**
 * Explicit outcome for offline translation requests so UI never shows fake
 * translations when a model is absent or a language pair is unsupported.
 */
sealed interface TranslationOutcome {
    data class Success(
        val translatedText: String,
        val detectedSourceLanguageCode: String,
        val engineName: String,
    ) : TranslationOutcome

    data class ModelUnavailable(
        val sourceLanguageCode: String,
        val targetLanguageCode: String,
        val reason: String,
    ) : TranslationOutcome

    data class UnsupportedPair(
        val sourceLanguageCode: String,
        val targetLanguageCode: String,
        val reason: String,
    ) : TranslationOutcome

    data class Error(val message: String) : TranslationOutcome
}
