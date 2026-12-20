package com.lingowand.app.core.modelmanager

import com.lingowand.app.domain.models.LanguageModelInfo
import com.lingowand.app.domain.models.ModelCategory
import com.lingowand.app.domain.models.ModelInstallState

data class RemoteFileSpec(
    val url: String,
    val fileName: String,
    val relativeDir: String,
)

/**
 * Specification of how each offline model is sourced and stored.
 */
sealed interface ModelSourceSpec {
    data object Bundled : ModelSourceSpec
    data class MlKitTranslation(val languageTag: String) : ModelSourceSpec
    data class DirectDownload(val file: RemoteFileSpec) : ModelSourceSpec
    data class MultiFileDownload(val files: List<RemoteFileSpec>) : ModelSourceSpec
}

data class CatalogEntry(
    val info: LanguageModelInfo,
    val source: ModelSourceSpec,
)

object ModelCatalog {

    val entries: List<CatalogEntry> = listOf(
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-langid-bundled",
                name = "On-Device Language Identification",
                engineLabel = "ML Kit",
                category = ModelCategory.LANGUAGE_ID,
                supportedLanguageCodes = listOf("en", "hi", "bn", "es", "fr", "de", "ta"),
                version = "17.0.6",
                sizeBytes = 1_200_000L,
                sha256 = null,
                state = ModelInstallState.Bundled,
            ),
            source = ModelSourceSpec.Bundled,
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-ocr-latin-devanagari-bundled",
                name = "ML Kit Text Recognition v2 (Latin & Devanagari)",
                engineLabel = "ML Kit v2",
                category = ModelCategory.OCR_RECOGNITION,
                supportedLanguageCodes = listOf("en", "hi", "es", "fr", "de"),
                version = "16.0.1",
                sizeBytes = 9_800_000L,
                sha256 = null,
                state = ModelInstallState.Bundled,
            ),
            source = ModelSourceSpec.Bundled,
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "paddle-ppocrv5-en",
                name = "PaddleOCR PP-OCRv5 English Pack (Det + Rec)",
                engineLabel = "PaddleOCR ONNX",
                category = ModelCategory.OCR_RECOGNITION,
                supportedLanguageCodes = listOf("en"),
                version = "5.0.0",
                sizeBytes = 12_800_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MultiFileDownload(
                files = listOf(
                    RemoteFileSpec(
                        url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/detection/v5/det.onnx",
                        fileName = "det_v5.onnx",
                        relativeDir = "paddle/v5",
                    ),
                    RemoteFileSpec(
                        url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/english/rec.onnx",
                        fileName = "rec.onnx",
                        relativeDir = "paddle/en",
                    ),
                    RemoteFileSpec(
                        url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/english/dict.txt",
                        fileName = "dict.txt",
                        relativeDir = "paddle/en",
                    ),
                ),
            ),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "paddle-ppocrv3-hi",
                name = "PaddleOCR Devanagari Pack (Hindi)",
                engineLabel = "PaddleOCR ONNX",
                category = ModelCategory.OCR_RECOGNITION,
                supportedLanguageCodes = listOf("hi"),
                version = "3.0.0",
                sizeBytes = 11_500_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MultiFileDownload(
                files = listOf(
                    RemoteFileSpec(
                        url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/detection/v3/det.onnx",
                        fileName = "det_v3.onnx",
                        relativeDir = "paddle/v3",
                    ),
                    RemoteFileSpec(
                        url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/hindi/rec.onnx",
                        fileName = "rec.onnx",
                        relativeDir = "paddle/hi",
                    ),
                    RemoteFileSpec(
                        url = "https://huggingface.co/monkt/paddleocr-onnx/resolve/main/languages/hindi/dict.txt",
                        fileName = "dict.txt",
                        relativeDir = "paddle/hi",
                    ),
                ),
            ),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-translate-hi",
                name = "Hindi Offline Translation Model",
                engineLabel = "ML Kit Translate",
                category = ModelCategory.TRANSLATION,
                supportedLanguageCodes = listOf("hi"),
                version = "17.0.3",
                sizeBytes = 31_000_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MlKitTranslation("hi"),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-translate-bn",
                name = "Bengali Offline Translation Model",
                engineLabel = "ML Kit Translate",
                category = ModelCategory.TRANSLATION,
                supportedLanguageCodes = listOf("bn"),
                version = "17.0.3",
                sizeBytes = 32_500_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MlKitTranslation("bn"),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-translate-es",
                name = "Spanish Offline Translation Model",
                engineLabel = "ML Kit Translate",
                category = ModelCategory.TRANSLATION,
                supportedLanguageCodes = listOf("es"),
                version = "17.0.3",
                sizeBytes = 30_000_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MlKitTranslation("es"),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-translate-fr",
                name = "French Offline Translation Model",
                engineLabel = "ML Kit Translate",
                category = ModelCategory.TRANSLATION,
                supportedLanguageCodes = listOf("fr"),
                version = "17.0.3",
                sizeBytes = 30_500_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MlKitTranslation("fr"),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-translate-de",
                name = "German Offline Translation Model",
                engineLabel = "ML Kit Translate",
                category = ModelCategory.TRANSLATION,
                supportedLanguageCodes = listOf("de"),
                version = "17.0.3",
                sizeBytes = 31_200_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MlKitTranslation("de"),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "mlkit-translate-ta",
                name = "Tamil Offline Translation Model",
                engineLabel = "ML Kit Translate",
                category = ModelCategory.TRANSLATION,
                supportedLanguageCodes = listOf("ta"),
                version = "17.0.3",
                sizeBytes = 32_000_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.MlKitTranslation("ta"),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "tesseract-ori-best",
                name = "Tesseract Odia (ori) Best Traineddata",
                engineLabel = "Tesseract OCR",
                category = ModelCategory.TESSERACT_DATA,
                supportedLanguageCodes = listOf("or"),
                version = "4.1.0",
                sizeBytes = 1_300_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.DirectDownload(
                RemoteFileSpec(
                    url = "https://github.com/tesseract-ocr/tessdata_best/raw/main/ori.traineddata",
                    fileName = "ori.traineddata",
                    relativeDir = "tessdata",
                ),
            ),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "tesseract-ben-best",
                name = "Tesseract Bengali (ben) Best Traineddata",
                engineLabel = "Tesseract OCR",
                category = ModelCategory.TESSERACT_DATA,
                supportedLanguageCodes = listOf("bn"),
                version = "4.1.0",
                sizeBytes = 2_600_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.DirectDownload(
                RemoteFileSpec(
                    url = "https://github.com/tesseract-ocr/tessdata_best/raw/main/ben.traineddata",
                    fileName = "ben.traineddata",
                    relativeDir = "tessdata",
                ),
            ),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "tesseract-hin-best",
                name = "Tesseract Hindi (hin) Best Traineddata",
                engineLabel = "Tesseract OCR",
                category = ModelCategory.TESSERACT_DATA,
                supportedLanguageCodes = listOf("hi"),
                version = "4.1.0",
                sizeBytes = 2_300_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.DirectDownload(
                RemoteFileSpec(
                    url = "https://github.com/tesseract-ocr/tessdata_best/raw/main/hin.traineddata",
                    fileName = "hin.traineddata",
                    relativeDir = "tessdata",
                ),
            ),
        ),
        CatalogEntry(
            info = LanguageModelInfo(
                id = "tesseract-eng-best",
                name = "Tesseract English (eng) Best Traineddata",
                engineLabel = "Tesseract OCR",
                category = ModelCategory.TESSERACT_DATA,
                supportedLanguageCodes = listOf("en"),
                version = "4.1.0",
                sizeBytes = 15_400_000L,
                sha256 = null,
                state = ModelInstallState.NotInstalled,
            ),
            source = ModelSourceSpec.DirectDownload(
                RemoteFileSpec(
                    url = "https://github.com/tesseract-ocr/tessdata_best/raw/main/eng.traineddata",
                    fileName = "eng.traineddata",
                    relativeDir = "tessdata",
                ),
            ),
        ),
    )

    fun findEntry(modelId: String): CatalogEntry? = entries.firstOrNull { it.info.id == modelId }
}
