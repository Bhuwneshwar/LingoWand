package com.lingowand.app.data.ocr.mlkit

import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.awaitTask
import com.lingowand.app.data.ocr.preprocessing.LayoutReconstructor
import com.lingowand.app.data.ocr.preprocessing.ScriptClassifier
import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.OcrEngineId
import com.lingowand.app.domain.models.OcrLine
import com.lingowand.app.domain.models.OcrWord
import com.lingowand.app.domain.models.ScriptFamily
import com.lingowand.app.domain.ocr.OcrCapabilities
import com.lingowand.app.domain.ocr.OcrEngine
import com.lingowand.app.domain.ocr.PreprocessedImageBundle
import kotlinx.coroutines.withContext

/**
 * Secondary OCR engine using bundled Google ML Kit Text Recognition v2 (Latin & Devanagari).
 */
class MlKitOcrEngine(
    private val dispatchers: AppDispatchers,
) : OcrEngine {

    override val engineId: OcrEngineId = OcrEngineId.ML_KIT_V2

    private var latinClient: TextRecognizer? = null
    private var devanagariClient: TextRecognizer? = null

    override fun capabilities(): OcrCapabilities = OcrCapabilities(
        engineId = engineId,
        supportedScripts = setOf(ScriptFamily.LATIN, ScriptFamily.DEVANAGARI),
        supportedLanguageCodes = setOf("en", "hi", "es", "fr", "de"),
        supportsConfidenceScores = true,
        priorityRank = 2,
    )

    override suspend fun isReadyFor(languageCode: String): Boolean =
        languageCode in capabilities().supportedLanguageCodes

    override suspend fun recognize(
        preprocessed: PreprocessedImageBundle,
        languageHints: List<String>,
    ): EngineOcrOutput = withContext(dispatchers.default) {
        val startMs = System.currentTimeMillis()
        val useDevanagari = languageHints.any { it.equals("hi", ignoreCase = true) }
        val recognizer = getRecognizer(useDevanagari)

        val inputImage = InputImage.fromBitmap(preprocessed.enhancedBitmap, 0)
        val visionText: Text = recognizer.process(inputImage).awaitTask()

        val extractedLines = mutableListOf<OcrLine>()
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val box = line.boundingBox ?: continue
                val words = line.elements.mapNotNull { el ->
                    val elBox = el.boundingBox ?: return@mapNotNull null
                    val rawConf = el.confidence
                    val validConf = if (rawConf in 0f..1f) rawConf else null
                    OcrWord(
                        text = el.text,
                        box = OcrBoundingBox(elBox.left, elBox.top, elBox.right, elBox.bottom),
                        confidence = validConf,
                    )
                }
                val lineConfs = words.mapNotNull { it.confidence }
                val lineRawConf = line.confidence
                val lineConf = when {
                    lineRawConf in 0f..1f -> lineRawConf
                    lineConfs.isNotEmpty() -> lineConfs.average().toFloat()
                    else -> null
                }
                extractedLines += OcrLine(
                    text = line.text,
                    words = words,
                    box = OcrBoundingBox(box.left, box.top, box.right, box.bottom),
                    confidence = lineConf,
                    detectedScript = ScriptClassifier.classify(line.text),
                )
            }
        }

        val reconstructedBlocks = LayoutReconstructor.reconstructBlocks(
            lines = extractedLines,
            columnBounds = preprocessed.detectedColumnBounds,
        )
        val fullText = reconstructedBlocks.joinToString("\n\n") { it.text }
        val allConfs = extractedLines.mapNotNull { it.confidence }

        EngineOcrOutput(
            engineId = engineId,
            engineVersion = "16.0.1",
            blocks = reconstructedBlocks,
            fullText = fullText,
            meanConfidence = if (allConfs.isNotEmpty()) allConfs.average().toFloat() else null,
            processingTimeMs = System.currentTimeMillis() - startMs,
        )
    }

    override fun releaseResources() {
        latinClient?.close()
        latinClient = null
        devanagariClient?.close()
        devanagariClient = null
    }

    @Synchronized
    private fun getRecognizer(devanagari: Boolean): TextRecognizer {
        return if (devanagari) {
            devanagariClient ?: TextRecognition.getClient(
                DevanagariTextRecognizerOptions.Builder().build(),
            ).also { devanagariClient = it }
        } else {
            latinClient ?: TextRecognition.getClient(
                TextRecognizerOptions.DEFAULT_OPTIONS,
            ).also { latinClient = it }
        }
    }
}
