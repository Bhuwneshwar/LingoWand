package com.lingowand.app.data.ocr.tesseract

import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.common.LanguageRegistry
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
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Fallback OCR engine backed by Tesseract4Android using downloaded `tessdata_best` models.
 * Essential for Bengali (`ben`) and Odia (`ori`), and acts as an independent cross-check for English/Hindi.
 */
class TesseractOcrEngine(
    private val modelsRootDir: File,
    private val dispatchers: AppDispatchers,
) : OcrEngine {

    override val engineId: OcrEngineId = OcrEngineId.TESSERACT

    override fun capabilities(): OcrCapabilities = OcrCapabilities(
        engineId = engineId,
        supportedScripts = setOf(
            ScriptFamily.LATIN,
            ScriptFamily.DEVANAGARI,
            ScriptFamily.BENGALI,
            ScriptFamily.ODIA,
        ),
        supportedLanguageCodes = setOf("en", "hi", "bn", "or"),
        supportsConfidenceScores = true,
        priorityRank = 3,
    )

    override suspend fun isReadyFor(languageCode: String): Boolean = withContext(dispatchers.io) {
        val tessCode = LanguageRegistry.findByCode(languageCode)?.tesseractCode ?: return@withContext false
        traineddataFile(tessCode).let { it.exists() && it.length() > 0L }
    }

    override suspend fun recognize(
        preprocessed: PreprocessedImageBundle,
        languageHints: List<String>,
    ): EngineOcrOutput = withContext(dispatchers.io) {
        val startMs = System.currentTimeMillis()
        val installedTessCodes = languageHints
            .mapNotNull { LanguageRegistry.findByCode(it)?.tesseractCode }
            .distinct()
            .filter { traineddataFile(it).let { f -> f.exists() && f.length() > 0L } }

        if (installedTessCodes.isEmpty()) {
            return@withContext EngineOcrOutput(
                engineId = engineId,
                engineVersion = "4.9.0",
                blocks = emptyList(),
                fullText = "",
                meanConfidence = null,
                processingTimeMs = System.currentTimeMillis() - startMs,
            )
        }

        val tessLangArg = installedTessCodes.joinToString("+")
        val tess = TessBaseAPI()
        try {
            val initialized = tess.init(
                modelsRootDir.absolutePath,
                tessLangArg,
                TessBaseAPI.OEM_LSTM_ONLY,
            )
            if (!initialized) {
                throw IllegalStateException("Failed to initialize Tesseract for $tessLangArg")
            }

            tess.pageSegMode = TessBaseAPI.PageSegMode.PSM_AUTO
            tess.setImage(preprocessed.binaryBitmap)

            val rawText = tess.utF8Text.orEmpty().trim()
            val meanConf = (tess.meanConfidence() / 100f).coerceIn(0f, 1f)

            val lines = extractLinesFromIterator(tess)
            val blocks = if (lines.isNotEmpty()) {
                LayoutReconstructor.reconstructBlocks(lines, preprocessed.detectedColumnBounds)
            } else if (rawText.isNotEmpty()) {
                val fallbackLines = rawText.lines().filter { it.isNotBlank() }.mapIndexed { idx, line ->
                    OcrLine(
                        text = line,
                        words = emptyList(),
                        box = OcrBoundingBox(0, idx * 24, preprocessed.binaryBitmap.width, (idx + 1) * 24),
                        confidence = meanConf,
                        detectedScript = ScriptClassifier.classify(line),
                    )
                }
                LayoutReconstructor.reconstructBlocks(fallbackLines, preprocessed.detectedColumnBounds)
            } else {
                emptyList()
            }

            val finalText = if (blocks.isNotEmpty()) {
                blocks.joinToString("\n\n") { it.text }
            } else {
                rawText
            }

            EngineOcrOutput(
                engineId = engineId,
                engineVersion = "4.9.0 ($tessLangArg)",
                blocks = blocks,
                fullText = finalText,
                meanConfidence = if (finalText.isNotEmpty()) meanConf else null,
                processingTimeMs = System.currentTimeMillis() - startMs,
            )
        } finally {
            tess.recycle()
        }
    }

    override fun releaseResources() {
        // Tesseract instances are scoped per call and recycled immediately in finally.
    }

    private fun extractLinesFromIterator(tess: TessBaseAPI): List<OcrLine> {
        val iterator = tess.resultIterator ?: return emptyList()
        val lines = mutableListOf<OcrLine>()
        try {
            iterator.begin()
            var currentWords = mutableListOf<OcrWord>()
            var currentLineText = StringBuilder()

            do {
                val wordText = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD).orEmpty().trim()
                if (wordText.isNotEmpty()) {
                    val rect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    val conf = (iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD) / 100f).coerceIn(0f, 1f)
                    currentWords += OcrWord(
                        text = wordText,
                        box = OcrBoundingBox(rect.left, rect.top, rect.right, rect.bottom),
                        confidence = conf,
                    )
                    if (currentLineText.isNotEmpty()) currentLineText.append(' ')
                    currentLineText.append(wordText)
                }

                if (iterator.isAtFinalElement(
                        TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE,
                        TessBaseAPI.PageIteratorLevel.RIL_WORD,
                    )
                ) {
                    val text = currentLineText.toString().trim()
                    if (text.isNotEmpty() && currentWords.isNotEmpty()) {
                        val lineRect = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                        val avgConf = currentWords.mapNotNull { it.confidence }.average().toFloat()
                        lines += OcrLine(
                            text = text,
                            words = currentWords,
                            box = OcrBoundingBox(lineRect.left, lineRect.top, lineRect.right, lineRect.bottom),
                            confidence = avgConf,
                            detectedScript = ScriptClassifier.classify(text),
                        )
                    }
                    currentWords = mutableListOf()
                    currentLineText = StringBuilder()
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } finally {
            iterator.delete()
        }
        return lines
    }

    private fun traineddataFile(tessCode: String): File =
        File(File(modelsRootDir, "tessdata"), "$tessCode.traineddata")
}
