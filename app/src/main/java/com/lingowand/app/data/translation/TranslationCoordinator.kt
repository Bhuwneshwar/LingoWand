package com.lingowand.app.data.translation

import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.domain.models.Language
import com.lingowand.app.domain.models.TranslationOrigin
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.repository.TranslationRepository
import com.lingowand.app.domain.translation.OfflineLanguageIdentifier
import com.lingowand.app.domain.translation.OfflineTranslationEngine
import kotlinx.coroutines.withContext

/**
 * Coordinates offline language identification and engine-verified translation.
 * Guarantees no fake translations are produced when a model is absent or unsupported.
 */
class TranslationCoordinator(
    private val languageIdentifier: OfflineLanguageIdentifier,
    private val engines: List<OfflineTranslationEngine>,
    private val dispatchers: AppDispatchers,
) : TranslationRepository {

    override suspend fun translateOffline(
        text: String,
        sourceLanguageCode: String,
        targetLanguageCode: String,
        origin: TranslationOrigin,
    ): TranslationOutcome = withContext(dispatchers.default) {
        if (text.isBlank()) {
            return@withContext TranslationOutcome.Error("Enter text to translate.")
        }

        val resolvedSource = if (sourceLanguageCode == Language.AUTO_DETECT_CODE) {
            detectLanguageOffline(text) ?: return@withContext TranslationOutcome.Error(
                "Could not identify source language offline. Please select the source language manually.",
            )
        } else {
            sourceLanguageCode
        }

        val srcLang = LanguageRegistry.findByCode(resolvedSource)
        val dstLang = LanguageRegistry.findByCode(targetLanguageCode)
        if (srcLang == null || dstLang == null) {
            return@withContext TranslationOutcome.UnsupportedPair(
                sourceLanguageCode = resolvedSource,
                targetLanguageCode = targetLanguageCode,
                reason = "Unknown language selection ($resolvedSource → $targetLanguageCode).",
            )
        }

        if (resolvedSource == targetLanguageCode) {
            return@withContext TranslationOutcome.Success(
                translatedText = text,
                detectedSourceLanguageCode = resolvedSource,
                engineName = "Identity",
            )
        }

        val compatibleEngine = engines.firstOrNull {
            it.supportsPair(resolvedSource, targetLanguageCode)
        } ?: return@withContext TranslationOutcome.UnsupportedPair(
            sourceLanguageCode = resolvedSource,
            targetLanguageCode = targetLanguageCode,
            reason = "${srcLang.displayName} → ${dstLang.displayName} is not supported by installed offline translation engines yet. Alternative downloadable NMT models are needed for this pair.",
        )

        val ready = compatibleEngine.isPairAvailableOffline(resolvedSource, targetLanguageCode)
        if (!ready) {
            return@withContext TranslationOutcome.ModelUnavailable(
                sourceLanguageCode = resolvedSource,
                targetLanguageCode = targetLanguageCode,
                reason = "Download the offline translation model(s) for ${srcLang.displayName} → ${dstLang.displayName} in Model Manager first.",
            )
        }

        compatibleEngine.translate(
            text = text,
            sourceCode = resolvedSource,
            targetCode = targetLanguageCode,
        )
    }

    override suspend fun detectLanguageOffline(text: String): String? =
        languageIdentifier.identifyLanguage(text)
}
