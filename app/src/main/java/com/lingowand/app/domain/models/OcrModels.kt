package com.lingowand.app.domain.models

enum class OcrEngineId(val displayName: String) {
    PADDLE_OCR("PaddleOCR ONNX"),
    ML_KIT_V2("ML Kit Text Recognition v2"),
    TESSERACT("Tesseract OCR"),
}

data class OcrBoundingBox(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

data class OcrWord(
    val text: String,
    val box: OcrBoundingBox,
    val confidence: Float?,
)

data class OcrLine(
    val text: String,
    val words: List<OcrWord>,
    val box: OcrBoundingBox,
    val confidence: Float?,
    val detectedScript: ScriptFamily,
)

data class OcrBlock(
    val id: String,
    val text: String,
    val lines: List<OcrLine>,
    val box: OcrBoundingBox,
    val columnIndex: Int,
    val readingOrder: Int,
    val confidence: Float?,
    val detectedScript: ScriptFamily,
)

data class UncertainWord(
    val word: String,
    val blockId: String,
    val primaryEngine: OcrEngineId,
    val secondaryEngine: OcrEngineId?,
    val alternatives: List<String>,
    val confidence: Float?,
    val reason: String,
)

data class EngineOcrOutput(
    val engineId: OcrEngineId,
    val engineVersion: String,
    val blocks: List<OcrBlock>,
    val fullText: String,
    val meanConfidence: Float?,
    val processingTimeMs: Long,
)

data class ImageQualityMetrics(
    val originalWidth: Int,
    val originalHeight: Int,
    val processedWidth: Int,
    val processedHeight: Int,
    val blurLaplacianVariance: Double,
    val isBlurry: Boolean,
    val estimatedSkewDegrees: Float,
    val perspectiveCorrected: Boolean,
    val upscaleFactor: Float,
    val illuminationNormalized: Boolean,
    val darkBackgroundInverted: Boolean,
    val appliedSteps: List<String>,
)

data class OcrValidationReport(
    val agreementRatio: Float?,
    val uncertainWords: List<UncertainWord>,
    val engineOutputs: List<EngineOcrOutput>,
    val notes: List<String>,
)

data class HybridOcrResult(
    val mergedText: String,
    val blocks: List<OcrBlock>,
    val primaryEngine: OcrEngineId,
    val validationReport: OcrValidationReport,
    val qualityMetrics: ImageQualityMetrics,
    val detectedLanguages: List<String>,
)
