package com.lingowand.app

import com.lingowand.app.data.ocr.OcrEngineSelector
import com.lingowand.app.data.ocr.OcrQualityMetrics
import com.lingowand.app.data.ocr.OcrResultValidator
import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.OcrBlock
import com.lingowand.app.domain.models.OcrEngineId
import com.lingowand.app.domain.models.OcrLine
import com.lingowand.app.domain.models.OcrWord
import com.lingowand.app.domain.models.ScriptFamily
import com.lingowand.app.domain.ocr.OcrCapabilities
import com.lingowand.app.domain.ocr.OcrEngine
import com.lingowand.app.domain.ocr.PreprocessedImageBundle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrValidationAndMetricsTest {

    private class FakeOcrEngine(
        override val engineId: OcrEngineId,
        private val langs: Set<String>,
        private val ready: Boolean,
        private val rank: Int,
    ) : OcrEngine {
        override fun capabilities() = OcrCapabilities(
            engineId = engineId,
            supportedScripts = ScriptFamily.entries.toSet(),
            supportedLanguageCodes = langs,
            supportsConfidenceScores = true,
            priorityRank = rank,
        )

        override suspend fun isReadyFor(languageCode: String) = ready && languageCode in langs

        override suspend fun recognize(
            preprocessed: PreprocessedImageBundle,
            languageHints: List<String>,
        ): EngineOcrOutput = throw UnsupportedOperationException()

        override fun releaseResources() = Unit
    }

    @Test
    fun routesOdiaExclusivelyToCompatibleReadyEngine() = runTest {
        val paddle = FakeOcrEngine(OcrEngineId.PADDLE_OCR, setOf("en", "hi"), ready = true, rank = 1)
        val mlkit = FakeOcrEngine(OcrEngineId.ML_KIT_V2, setOf("en", "hi"), ready = true, rank = 2)
        val tess = FakeOcrEngine(OcrEngineId.TESSERACT, setOf("en", "hi", "bn", "or"), ready = true, rank = 3)

        val selector = OcrEngineSelector(listOf(paddle, mlkit, tess))
        val odiaSelected = selector.selectEngines(listOf("or"), OcrAccuracyPreset.MAXIMUM_ACCURACY)
        assertEquals(listOf(OcrEngineId.TESSERACT), odiaSelected.map { it.engineId })

        val enMaxSelected = selector.selectEngines(listOf("en"), OcrAccuracyPreset.MAXIMUM_ACCURACY)
        assertEquals(listOf(OcrEngineId.PADDLE_OCR, OcrEngineId.ML_KIT_V2), enMaxSelected.map { it.engineId })

        val enBalanced = selector.selectEngines(listOf("en"), OcrAccuracyPreset.BALANCED)
        assertEquals(listOf(OcrEngineId.PADDLE_OCR), enBalanced.map { it.engineId })
    }

    @Test
    fun validatorFlagsCrossEngineDisagreementsAndLowConfidenceWords() {
        val box = OcrBoundingBox(0, 0, 50, 20)
        val primary = EngineOcrOutput(
            engineId = OcrEngineId.PADDLE_OCR,
            engineVersion = "5.0",
            blocks = listOf(
                OcrBlock(
                    id = "b0",
                    text = "Offline trnslator works",
                    lines = listOf(
                        OcrLine(
                            text = "Offline trnslator works",
                            words = listOf(
                                OcrWord("Offline", box, 0.96f),
                                OcrWord("trnslator", box, 0.58f),
                                OcrWord("works", box, 0.93f),
                            ),
                            box = box,
                            confidence = 0.82f,
                            detectedScript = ScriptFamily.LATIN,
                        ),
                    ),
                    box = box,
                    columnIndex = 0,
                    readingOrder = 0,
                    confidence = 0.82f,
                    detectedScript = ScriptFamily.LATIN,
                ),
            ),
            fullText = "Offline trnslator works",
            meanConfidence = 0.82f,
            processingTimeMs = 15,
        )
        val secondary = EngineOcrOutput(
            engineId = OcrEngineId.ML_KIT_V2,
            engineVersion = "16.0.1",
            blocks = emptyList(),
            fullText = "Offline translator works",
            meanConfidence = null,
            processingTimeMs = 20,
        )

        val validated = OcrResultValidator.validate(listOf(primary, secondary))
        assertNotNull(validated.report.agreementRatio)
        assertTrue(validated.report.uncertainWords.any { it.word == "trnslator" && "translator" in it.alternatives })

        val singleOnly = OcrResultValidator.validate(listOf(primary))
        assertNull(singleOnly.report.agreementRatio)
    }

    @Test
    fun computesExactCerAndWerAgainstGroundTruth() {
        assertEquals(0.0, OcrQualityMetrics.computeCer("hello world", "hello world"), 1e-6)
        assertEquals(0.0, OcrQualityMetrics.computeWer("hello world", "hello world"), 1e-6)

        // 1 character substitution out of 5 chars ("hello" -> "hallo") => CER = 0.2
        assertEquals(0.2, OcrQualityMetrics.computeCer("hello", "hallo"), 1e-6)
        // 1 wrong word out of 2 ("hello world" -> "hallo world") => WER = 0.5
        assertEquals(0.5, OcrQualityMetrics.computeWer("hello world", "hallo world"), 1e-6)
    }
}
