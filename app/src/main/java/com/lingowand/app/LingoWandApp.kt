package com.lingowand.app

import android.app.Application
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.core.database.LingoWandDatabase
import com.lingowand.app.core.modelmanager.ManagedModelRepository
import com.lingowand.app.core.preferences.UserPreferencesRepository
import com.lingowand.app.data.ocr.HybridOcrPipeline
import com.lingowand.app.data.ocr.ImageBitmapLoader
import com.lingowand.app.data.ocr.mlkit.MlKitOcrEngine
import com.lingowand.app.data.ocr.paddle.PaddleOcrOnnxEngine
import com.lingowand.app.data.ocr.preprocessing.AndroidImagePreprocessor
import com.lingowand.app.data.ocr.tesseract.TesseractOcrEngine
import com.lingowand.app.data.pdf.PdfDocumentProcessor
import com.lingowand.app.data.repository.DictionaryRepository
import com.lingowand.app.data.repository.RoomDictionaryRepository
import com.lingowand.app.data.repository.RoomHistoryRepository
import com.lingowand.app.data.translation.MlKitLanguageIdentifier
import com.lingowand.app.data.translation.MlKitTranslationEngine
import com.lingowand.app.data.translation.TranslationCoordinator
import com.lingowand.app.domain.repository.HistoryRepository
import com.lingowand.app.domain.repository.ModelRepository
import com.lingowand.app.domain.repository.TranslationRepository
import com.lingowand.app.features.voice.OfflineTtsPlayer
import com.lingowand.app.services.FloatingWandStateRepository

/**
 * Typed dependency container scoped to the Application lifecycle.
 */
class AppContainer(application: Application) {
    val dispatchers = AppDispatchers()
    val database: LingoWandDatabase = LingoWandDatabase.build(application)
    val preferencesRepository = UserPreferencesRepository(application)
    val floatingWandStateRepository = FloatingWandStateRepository()

    private val managedModelRepository = ManagedModelRepository(
        context = application,
        installedModelDao = database.installedModelDao(),
        dispatchers = dispatchers,
    )
    val modelRepository: ModelRepository = managedModelRepository

    val application: Application = application
    val historyRepository: HistoryRepository = RoomHistoryRepository(
        dao = database.translationHistoryDao(),
        dispatchers = dispatchers,
    )
    val dictionaryRepository: DictionaryRepository = RoomDictionaryRepository(
        dao = database.dictionaryDao(),
        dispatchers = dispatchers,
    )
    val offlineTtsPlayer: OfflineTtsPlayer by lazy { OfflineTtsPlayer(application) }

    val languageIdentifier = MlKitLanguageIdentifier(dispatchers = dispatchers)
    val mlKitTranslationEngine = MlKitTranslationEngine(dispatchers = dispatchers)
    val translationRepository: TranslationRepository = TranslationCoordinator(
        languageIdentifier = languageIdentifier,
        engines = listOf(mlKitTranslationEngine),
        dispatchers = dispatchers,
    )

    val imageBitmapLoader = ImageBitmapLoader(
        context = application,
        dispatchers = dispatchers,
    )
    val imagePreprocessor = AndroidImagePreprocessor(dispatchers = dispatchers)
    val paddleOcrEngine = PaddleOcrOnnxEngine(
        modelsRootDir = managedModelRepository.modelsRootDir,
        dispatchers = dispatchers,
    )
    val mlKitOcrEngine = MlKitOcrEngine(dispatchers = dispatchers)
    val tesseractOcrEngine = TesseractOcrEngine(
        modelsRootDir = managedModelRepository.modelsRootDir,
        dispatchers = dispatchers,
    )
    val hybridOcrPipeline = HybridOcrPipeline(
        preprocessor = imagePreprocessor,
        engines = listOf(paddleOcrEngine, mlKitOcrEngine, tesseractOcrEngine),
        dispatchers = dispatchers,
    )
    val pdfDocumentProcessor = PdfDocumentProcessor(
        context = application,
        ocrPipeline = hybridOcrPipeline,
        dispatchers = dispatchers,
    )
}

class LingoWandApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) {
            container.mlKitTranslationEngine.releaseUnusedModels()
            container.hybridOcrPipeline.releaseAllEngineResources()
        }
    }
}
