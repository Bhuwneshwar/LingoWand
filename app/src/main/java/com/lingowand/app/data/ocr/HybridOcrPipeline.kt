package com.lingowand.app.data.ocr

import android.graphics.Bitmap
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.LanguageRegistry
import com.lingowand.app.data.ocr.preprocessing.ScriptClassifier
import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.HybridOcrResult
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.ocr.ImagePreprocessor
import com.lingowand.app.domain.ocr.OcrEngine
import com.lingowand.app.domain.ocr.OcrPipelineOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * End-to-end local OCR pipeline:
 * 1. Runs 14-stage preprocessing safely on background dispatchers.
 * 2. Selects only compatible, ready engines for the target script(s).
 * 3. Cross-validates multi-engine results and preserves all recognized text.
 * 4. Defensively handles OOM and recycles intermediate bitmaps.
 */
class HybridOcrPipeline(
    private val preprocessor: ImagePreprocessor,
    private val engines: List<OcrEngine>,
    private val dispatchers: AppDispatchers,
) {
    private val selector = OcrEngineSelector(engines)

    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        exifRotationDegrees: Int = 0,
        languageHints: List<String> = listOf("en"),
        preset: OcrAccuracyPreset = OcrAccuracyPreset.MAXIMUM_ACCURACY,
    ): OcrPipelineOutcome = withContext(dispatchers.default) {
        val selectedEngines = selector.selectEngines(languageHints, preset)
        if (selectedEngines.isEmpty()) {
            val primaryHint = languageHints.firstOrNull() ?: "en"
            val langName = LanguageRegistry.findByCode(primaryHint)?.displayName ?: primaryHint
            val compatible = selector.compatibleEngineNamesFor(primaryHint).joinToString(", ")
            return@withContext OcrPipelineOutcome.ModelRequired(
                languageCode = primaryHint,
                reason = if (compatible.isNotEmpty()) {
                    "No offline OCR model is installed for $langName yet. Compatible engines ($compatible) can be downloaded in Model Manager."
                } else {
                    "No offline OCR engine supports $langName yet."
                },
            )
        }

        val preprocessed = try {
            preprocessor.preprocess(bitmap, exifRotationDegrees, preset)
        } catch (oom: OutOfMemoryError) {
            releaseAllEngineResources()
            return@withContext OcrPipelineOutcome.Error(
                "Image is too large for available device memory. Try cropping or using a lower resolution image.",
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (ex: Exception) {
            return@withContext OcrPipelineOutcome.Error(
                ex.localizedMessage ?: "Failed to preprocess image for OCR.",
            )
        }

        try {
            val outputs = mutableListOf<EngineOcrOutput>()
            for (engine in selectedEngines) {
                try {
                    outputs += engine.recognize(preprocessed, languageHints)
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (oom: OutOfMemoryError) {
                    engine.releaseResources()
                } catch (_: Exception) {
                    // Preserve results from other compatible engines if one engine fails on an edge case.
                }
            }

            if (outputs.isEmpty()) {
                return@withContext OcrPipelineOutcome.Error("All compatible OCR engines failed on this image.")
            }

            val validated = OcrResultValidator.validate(outputs)
            val primary = validated.primaryOutput
            val detectedLangs = ScriptClassifier.detectLanguageCodes(primary.fullText)
                .ifEmpty { languageHints }

            OcrPipelineOutcome.Success(
                HybridOcrResult(
                    mergedText = primary.fullText,
                    blocks = primary.blocks,
                    primaryEngine = primary.engineId,
                    validationReport = validated.report,
                    qualityMetrics = preprocessed.qualityMetrics,
                    detectedLanguages = detectedLangs,
                ),
            )
        } finally {
            preprocessed.recycle()
        }
    }

    fun releaseAllEngineResources() {
        engines.forEach { it.releaseResources() }
    }
}
