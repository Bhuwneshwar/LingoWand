package com.lingowand.app.domain.ocr

import android.graphics.Bitmap
import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.HybridOcrResult
import com.lingowand.app.domain.models.ImageQualityMetrics
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.OcrEngineId
import com.lingowand.app.domain.models.ScriptFamily

/**
 * Explicit capability declaration for an OCR engine so the selector never routes
 * unsupported scripts or unavailable models blindly.
 */
data class OcrCapabilities(
    val engineId: OcrEngineId,
    val supportedScripts: Set<ScriptFamily>,
    val supportedLanguageCodes: Set<String>,
    val supportsConfidenceScores: Boolean,
    val priorityRank: Int,
)

/**
 * Multi-variant preprocessed image outputs tailored to different OCR backends:
 * - [enhancedColorOrGray] preserves smooth anti-aliased strokes for neural detectors (PaddleOCR / ML Kit)
 * - [adaptiveBinary] provides deskewed, illumination-normalized, adaptive-thresholded imagery for Tesseract
 */
data class PreprocessedImageBundle(
    val enhancedBitmap: Bitmap,
    val binaryBitmap: Bitmap,
    val qualityMetrics: ImageQualityMetrics,
    val detectedColumnBounds: List<IntRange>,
) {
    fun recycle() {
        if (!enhancedBitmap.isRecycled) enhancedBitmap.recycle()
        if (!binaryBitmap.isRecycled && binaryBitmap !== enhancedBitmap) binaryBitmap.recycle()
    }
}

interface ImagePreprocessor {
    suspend fun preprocess(
        source: Bitmap,
        exifRotationDegrees: Int,
        preset: OcrAccuracyPreset,
    ): PreprocessedImageBundle
}

interface OcrEngine {
    val engineId: OcrEngineId
    fun capabilities(): OcrCapabilities
    suspend fun isReadyFor(languageCode: String): Boolean
    suspend fun recognize(
        preprocessed: PreprocessedImageBundle,
        languageHints: List<String>,
    ): EngineOcrOutput
    fun releaseResources()
}

sealed interface OcrPipelineOutcome {
    data class Success(val result: HybridOcrResult) : OcrPipelineOutcome
    data class ModelRequired(
        val languageCode: String,
        val reason: String,
    ) : OcrPipelineOutcome
    data class Error(val message: String) : OcrPipelineOutcome
}
