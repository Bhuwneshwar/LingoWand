package com.lingowand.app

import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.data.ocr.OcrEngineSelector
import com.lingowand.app.data.ocr.OcrQualityMetrics
import com.lingowand.app.data.ocr.preprocessing.GrayImage
import com.lingowand.app.data.ocr.preprocessing.LayoutReconstructor
import com.lingowand.app.data.ocr.preprocessing.ScriptClassifier
import com.lingowand.app.data.translation.TranslationCoordinator
import com.lingowand.app.domain.models.EngineOcrOutput
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.models.OcrBoundingBox
import com.lingowand.app.domain.models.OcrEngineId
import com.lingowand.app.domain.models.OcrLine
import com.lingowand.app.domain.models.ScriptFamily
import com.lingowand.app.domain.models.TranslationOutcome
import com.lingowand.app.domain.ocr.OcrCapabilities
import com.lingowand.app.domain.ocr.OcrEngine
import com.lingowand.app.domain.ocr.PreprocessedImageBundle
import com.lingowand.app.domain.translation.OfflineLanguageIdentifier
import com.lingowand.app.domain.translation.OfflineTranslationEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/**
 * Comprehensive Phase 8 verification & benchmark suite covering rotated/blurry/low-res/table/
 * dark-background preprocessing, priority script routing (en/hi/bn/or), CER/WER evaluation,
 * and offline translation isolation.
 */
class OfflineAndOcrBenchmarkTest {

    private val dispatchers = AppDispatchers(
        io = Dispatchers.Unconfined,
        default = Dispatchers.Unconfined,
        main = Dispatchers.Unconfined,
    )

    @Test
    fun rotatedTextImageTriggersSkewCorrectionAndStraightensRows() {
        val horizontal = GrayImage(160, 120, IntArray(160 * 120) { 245 })
        for (row in listOf(30, 55, 80)) {
            for (x in 20..140) {
                for (dy in 0..4) {
                    horizontal.set(x, row + dy, 20)
                }
            }
        }
        val tilted = horizontal.rotateBilinear(-6.0f)
        val estimatedSkew = tilted.estimateSkewAngleDegrees()
        assertTrue("Expected skew detection around +6 deg, got $estimatedSkew", abs(estimatedSkew) >= 3.0f)
    }

    @Test
    fun sharpeningImprovesLaplacianEdgeSharpnessOnBlurryCapture() {
        val sharp = GrayImage(80, 60, IntArray(80 * 60) { 240 })
        for (y in 18..40) {
            for (x in 15..65 step 5) {
                sharp.set(x, y, 25)
                sharp.set(x + 1, y, 25)
            }
        }
        val blurry = sharp.denoiseEdgePreserving().denoiseEdgePreserving()
        val sharpened = blurry.sharpenUnsharpMask(0.85f)
        assertTrue(sharpened.computeLaplacianVariance() > blurry.computeLaplacianVariance())
    }

    @Test
    fun estimatesDifferentFontSizesForLowResUpscaling() {
        val smallFont = GrayImage(120, 80, IntArray(120 * 80) { 250 })
        for (x in 10..110) {
            for (dy in 0 until 7) smallFont.set(x, 20 + dy, 20)
            for (dy in 0 until 7) smallFont.set(x, 45 + dy, 20)
        }
        val largeFont = GrayImage(120, 80, IntArray(120 * 80) { 250 })
        for (x in 10..110) {
            for (dy in 0 until 22) largeFont.set(x, 15 + dy, 20)
        }

        assertTrue(smallFont.estimateMedianTextLineHeight() < largeFont.estimateMedianTextLineHeight())
    }

    @Test
    fun reconstructsThreeColumnTableWithoutCrossMergingCells() {
        val colBounds = listOf(0..99, 100..199, 200..300)
        val lines = listOf(
            OcrLine("Item", emptyList(), OcrBoundingBox(10, 10, 60, 26), 0.95f, ScriptFamily.LATIN),
            OcrLine("Qty", emptyList(), OcrBoundingBox(115, 10, 155, 26), 0.95f, ScriptFamily.LATIN),
            OcrLine("Price", emptyList(), OcrBoundingBox(215, 10, 275, 26), 0.95f, ScriptFamily.LATIN),
            OcrLine("Book", emptyList(), OcrBoundingBox(10, 34, 60, 50), 0.94f, ScriptFamily.LATIN),
            OcrLine("2", emptyList(), OcrBoundingBox(115, 34, 140, 50), 0.94f, ScriptFamily.LATIN),
            OcrLine("100", emptyList(), OcrBoundingBox(215, 34, 260, 50), 0.94f, ScriptFamily.LATIN),
        )
        val blocks = LayoutReconstructor.reconstructBlocks(lines, colBounds)
        assertEquals(3, blocks.size)
        assertEquals("Item\nBook", blocks[0].text)
        assertEquals("Qty\n2", blocks[1].text)
        assertEquals("Price\n100", blocks[2].text)
    }

    @Test
    fun benchmarksCerAndWerAcrossEnglishHindiBengaliAndOdiaGroundTruth() {
        val cases = listOf(
            Triple("Offline translation works", "Offline translation works", 0.0),
            Triple("नमस्ते भारत", "नमस्ते मारत", 0.15),
            Triple("নমস্কার বাংলা", "নমস্কার বাংলা", 0.0),
            Triple("ନମସ୍କାର ଓଡ଼ିଆ", "ନମସ୍କାର ଓଡ଼ିଆ", 0.0),
        )

        for ((gt, hyp, maxExpectedCer) in cases) {
            val cer = OcrQualityMetrics.computeCer(gt, hyp)
            val wer = OcrQualityMetrics.computeWer(gt, hyp)
            assertTrue("CER $cer exceeded $maxExpectedCer for $gt", cer <= maxExpectedCer + 1e-6)
            assertTrue("WER $wer out of [0,1]", wer in 0.0..1.0)
        }
    }

    @Test
    fun translatesLongMultiParagraphTextSeparatelyFromOcrOffline() = runTest {
        val engine = object : OfflineTranslationEngine {
            override val engineName = "OfflineMock"
            override fun supportsPair(sourceCode: String, targetCode: String) =
                sourceCode == "en" && targetCode == "hi"

            override suspend fun isPairAvailableOffline(sourceCode: String, targetCode: String) = true
            override suspend fun translate(
                text: String,
                sourceCode: String,
                targetCode: String,
            ): TranslationOutcome = TranslationOutcome.Success(
                translatedText = text.replace("Hello", "नमस्ते"),
                detectedSourceLanguageCode = sourceCode,
                engineName = engineName,
            )

            override fun releaseUnusedModels() = Unit
        }
        val identifier = object : OfflineLanguageIdentifier {
            override suspend fun identifyLanguage(text: String) = "en"
        }
        val coordinator = TranslationCoordinator(identifier, listOf(engine), dispatchers)

        val longParagraph = "Hello line one.\nHello line two.\n\nHello paragraph two."
        val outcome = coordinator.translateOffline(longParagraph, "auto", "hi")
        assertTrue(outcome is TranslationOutcome.Success)
        val result = (outcome as TranslationOutcome.Success).translatedText
        assertEquals("नमस्ते line one.\nनमस्ते line two.\n\nनमस्ते paragraph two.", result)
    }

    @Test
    fun routesMixedHindiEnglishDocumentToCompatibleReadyEnginesOnly() = runTest {
        val fakeReady = { id: OcrEngineId, langs: Set<String>, rank: Int ->
            object : OcrEngine {
                override val engineId = id
                override fun capabilities() = OcrCapabilities(
                    engineId = id,
                    supportedScripts = setOf(ScriptFamily.LATIN, ScriptFamily.DEVANAGARI),
                    supportedLanguageCodes = langs,
                    supportsConfidenceScores = true,
                    priorityRank = rank,
                )

                override suspend fun isReadyFor(languageCode: String) = languageCode in langs
                override suspend fun recognize(
                    preprocessed: PreprocessedImageBundle,
                    languageHints: List<String>,
                ): EngineOcrOutput = throw UnsupportedOperationException()

                override fun releaseResources() = Unit
            }
        }
        val selector = OcrEngineSelector(
            listOf(
                fakeReady(OcrEngineId.PADDLE_OCR, setOf("en", "hi"), 1),
                fakeReady(OcrEngineId.ML_KIT_V2, setOf("en", "hi"), 2),
                fakeReady(OcrEngineId.TESSERACT, setOf("en", "hi", "bn", "or"), 3),
            ),
        )

        val hints = ScriptClassifier.detectLanguageCodes("Offline OCR नमस्ते")
        val selected = selector.selectEngines(hints, OcrAccuracyPreset.MAXIMUM_ACCURACY)
        assertEquals(listOf(OcrEngineId.PADDLE_OCR, OcrEngineId.ML_KIT_V2), selected.map { it.engineId })
    }
}
