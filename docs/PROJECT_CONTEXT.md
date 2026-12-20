# LingoWand — Project & App Context Summary

## 1. Project Overview
- **App Name**: LingoWand (`res/values/strings.xml`, `BuildConfig.APP_DISPLAY_NAME`)
- **Application ID**: `com.lingowand.app`
- **Version**: `1.0.0` (`versionCode = 1`)
- **SDK Targets**: `minSdk = 26`, `compileSdk = 36`, `targetSdk = 36`, `buildToolsVersion = "36.0.0"`
- **Tech Stack**: Kotlin, Jetpack Compose (BOM `2025.02.00`), Material 3, Navigation Compose (`2.8.9`), Coroutines & `StateFlow`, Room (`2.8.5` with KSP `2.3.15`), Jetpack DataStore Preferences (`1.1.3`), Google ML Kit (`translate:17.0.3`, `language-id:17.0.6`, `text-recognition:16.0.1`, `text-recognition-devanagari:16.0.1`), ONNX Runtime Android (`1.22.0`), Tesseract4Android (`4.9.0`), CameraX (`1.7.0`), PdfBox-Android (`2.0.27.0`), ExifInterface (`1.3.7`).
- **Architecture**: Clean Architecture + MVVM with typed application-scoped DI (`AppContainer` in `LingoWandApp.kt`).

---

## 2. Package & Directory Structure
```text
app/src/main/java/com/lingowand/app/
├── LingoWandApp.kt                   # Application + AppContainer DI + onTrimMemory resource release
├── MainActivity.kt                   # Edge-to-edge single-activity Compose host
├── core/
│   ├── common/                       # AppDispatchers, LanguageRegistry, TextChunker, TaskExtensions
│   ├── database/                     # LingoWandDatabase (v2 + MIGRATION_1_2), EntitiesAndDaos
│   ├── modelmanager/                 # ModelCatalog, ManagedModelRepository, IntegrityVerifier (SHA-256)
│   ├── permissions/                  # OverlayPermissionHelper
│   └── preferences/                  # UserPreferencesRepository (DataStore)
├── domain/
│   ├── models/                       # Language, ScriptFamily, OcrModels, TranslationModels, ModelModels, DictionaryModels, UserPreferences
│   ├── ocr/                          # ImagePreprocessor, OcrEngine, OcrCapabilities, PreprocessedImageBundle
│   ├── repository/                   # TranslationRepository, ModelRepository, HistoryRepository
│   └── translation/                  # OfflineLanguageIdentifier, OfflineTranslationEngine
├── data/
│   ├── ocr/
│   │   ├── mlkit/                    # MlKitOcrEngine (Latin & Devanagari bundled v2)
│   │   ├── paddle/                   # PaddleOcrOnnxEngine (PP-OCRv5 en + PP-OCRv3 hi DBNet & CTC)
│   │   ├── tesseract/                # TesseractOcrEngine (TessBaseAPI OEM_LSTM_ONLY for eng/hin/ben/ori)
│   │   ├── preprocessing/            # GrayImage (14-stage CV), LayoutReconstructor, ScriptClassifier, AndroidImagePreprocessor
│   │   ├── HybridOcrPipeline.kt      # Preprocessor -> selector -> validator -> OOM cleanup
│   │   ├── ImageBitmapLoader.kt      # EXIF-aware bounded BitmapFactory loader
│   │   ├── OcrEngineSelector.kt      # Script/language capability routing
│   │   ├── OcrQualityMetrics.kt      # Levenshtein CER & WER calculations
│   │   └── OcrResultValidator.kt     # Cross-engine Needleman-Wunsch alignment & uncertain-word flags
│   ├── pdf/                          # PdfDocumentProcessor, PdfTextNormalizer
│   ├── repository/                   # RoomHistoryRepository, RoomDictionaryRepository, DictionarySeeder
│   └── translation/                  # MlKitLanguageIdentifier, MlKitTranslationEngine, TranslationCoordinator
├── features/
│   ├── home/                         # HomeScreen, HomeViewModel
│   ├── translator/                   # TranslateScreen, TranslateViewModel, LanguageSelectorSheet
│   ├── image/                        # ImageOcrScreen, ImageOcrViewModel, ImageOcrRegionHelper
│   ├── camera/                       # CameraTranslateScreen, CameraTranslateViewModel, CameraViewfinderHelper
│   ├── floatingwand/                 # FloatingWandSettingsScreen, FloatingWandViewModel, MediaProjectionConsentActivity
│   ├── pdf/                          # PdfTranslateScreen, PdfTranslateViewModel
│   ├── voice/                        # VoiceTranslateScreen, VoiceTranslateViewModel, OfflineSpeechRecognizer, OfflineTtsPlayer, TtsSentenceSplitter
│   ├── dictionary/                   # DictionaryScreen, DictionaryViewModel
│   ├── history/                      # HistoryScreen, HistoryViewModel
│   ├── modelmanager/                 # ModelManagerScreen, ModelManagerViewModel
│   └── settings/                     # SettingsScreen, SettingsViewModel, PrivacySettingsScreen
├── services/
│   ├── FloatingOverlayService.kt     # WindowManager floating wand + region selector + translator panel
│   ├── FloatingOverlayState.kt       # WandCaptureMode, ScreenRegionCropMath, FloatingWandStateRepository
│   ├── LingoWandAccessibilityService.kt # On-demand UI text reader (skips isPassword & own overlay)
│   ├── ScreenTextExtractor.kt        # Pure-Kotlin node filter, region overlap & reading-order sorter
│   └── ScreenCaptureService.kt       # Optional MediaProjection foreground service for image OCR fallback
└── ui/
    ├── components/                   # CommonComponents
    ├── navigation/                   # LingoWandDestinations, LingoWandAppShell (5 bottom tabs + sub-routes)
    └── theme/                        # Color, Type, Theme (Material 3 Light/Dark/System)
```

---

## 3. Core Pipelines & Design Decisions

### Offline Language & Translation Engine
- **Language Registry (`LanguageRegistry.kt`)**: Priority support for English (`en`), Hindi (`hi`), Bengali (`bn`), and Odia (`or`), plus Spanish, French, German, and Tamil.
- **Honest Capability Tracking**: Google ML Kit Translation supports `en`, `hi`, `bn`, `es`, `fr`, `de`, `ta`, and does **not** cover Odia (`or`). `TranslationCoordinator` checks compatibility and local model availability before translating and returns explicit `TranslationOutcome.ModelUnavailable` or `UnsupportedPair` rather than fabricating translations.
- **Long Text**: `TextChunker.segmentParagraphs` breaks long inputs along paragraph, sentence, and whitespace bounds while preserving line breaks and paragraph order.

### Hybrid Multi-Engine OCR & 14-Stage Preprocessing
1. **Preprocessing (`GrayImage.kt`, `AndroidImagePreprocessor.kt`)**: EXIF rotation, bounded decoding (`MAX_SAFE_DIMENSION = 2400`), adaptive upscaling for small text, Laplacian blur variance check, quadrilateral perspective correction, edge-preserving 3x3 denoising, integral-image shadow & glare normalization, tile-based CLAHE contrast enhancement, unsharp mask sharpening, projection-profile deskew rotation, Bradley adaptive thresholding with dark-background inversion, and vertical-gutter column detection.
2. **Layout & Script Reconstruction (`LayoutReconstructor.kt`, `ScriptClassifier`)**: Separates multi-column documents by detected gutters, groups paragraphs by spacing/indent, restores column-major reading order, and detects mixed scripts (`Latin`, `Devanagari`, `Bengali`, `Odia`).
3. **Engine Routing (`OcrEngineSelector.kt`)**:
   - **Primary**: `PaddleOcrOnnxEngine` (PP-OCRv5 for English; PP-OCRv3 for Hindi).
   - **Secondary**: `MlKitOcrEngine` (bundled Latin & Devanagari v2).
   - **Fallback / Indic**: `TesseractOcrEngine` (`eng`, `hin`, `ben`, `ori` `tessdata_best`).
4. **Validation (`OcrResultValidator.kt`)**: Aligns multi-engine outputs when `MAXIMUM_ACCURACY` runs 2 compatible engines, flags disagreements & low-confidence words as `UncertainWord`, and never fabricates confidence scores (`null` when an engine does not expose them).

### Floating Magic Wand (`🪄`)
- **Primary Mode**: On-demand `LingoWandAccessibilityService` extracts visible UI text directly from active windows when the user taps `🪄` (no screen-recording prompt, no background event logging, skips `isPassword == true` and LingoWand's own windows).
- **Region Selection**: Dragging a box on screen filters `AccessibilityNodeInfo` screen bounds via `ScreenTextExtractor`.
- **Optional Image OCR Fallback**: If a region/screen contains 0 readable text nodes (e.g., an image or canvas), the floating panel offers a 1-tap **Scan with Image OCR** button using user-consented `MediaProjection` (`ScreenCaptureService`) while respecting OS `FLAG_SECURE` restrictions.

### Live CameraX, Streaming PDF, Voice & Dictionary
- **Live Camera (`CameraTranslateScreen`)**: CameraX `Preview` + throttled `ImageAnalysis` + `ImageCapture`, live region overlays, tap-to-focus, zoom slider, torch toggle, pause/freeze, and saving annotated snapshots to `Pictures/LingoWand`.
- **PDF Translator (`PdfDocumentProcessor`)**: Temp-file-backed `PDDocument` (`MemoryUsageSetting.setupTempFileOnly()`) extracts embedded text page-by-page; pages without embedded text render one page at a time via `PdfRenderer` into `HybridOcrPipeline` and recycle bitmaps immediately; supports streaming batch translation and `.txt` export.
- **Voice & Dictionary**: On-device `SpeechRecognizer` (API 31+ where supported, `EXTRA_PREFER_OFFLINE` fallback), sentence-sequenced Play/Pause/Resume offline `TextToSpeech` (`!isNetworkConnectionRequired`), and Room-backed `DictionaryEntry` starter lexicon + custom vocabulary saving.

---

## 4. Persistence & Permissions
- **Room Database (`lingowand_local.db`, v2)**: `translation_history`, `installed_models`, `dictionary_entries` (`MIGRATION_1_2` preserves existing history).
- **DataStore (`lingowand_preferences`)**: Theme (`SYSTEM`/`LIGHT`/`DARK`), default source/target languages, `OcrAccuracyPreset`, floating wand flag, auto-save history flag.
- **Declared Permissions (`AndroidManifest.xml`)**:
  - `INTERNET` / `ACCESS_NETWORK_STATE`: Used only for user-initiated model downloads in `ModelManager`.
  - `CAMERA`: Document scanning & Live CameraX Translator.
  - `RECORD_AUDIO`: Voice Translator microphone input.
  - `SYSTEM_ALERT_WINDOW`, `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_SPECIAL_USE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION`, `POST_NOTIFICATIONS`: Floating Magic Wand overlay & explicit user-consented Image OCR fallback.
  - `BIND_ACCESSIBILITY_SERVICE`: On-demand screen text extraction when tapping the wand.

---

## 5. Build & Verification Status
- **Build Toolchain**: Termux + Ubuntu proot (`JAVA_HOME` OpenJDK 21, Android SDK `/root/android-sdk`, `gradle-9.4.1`, native ARM64 `aapt2` override in `gradle.properties` & `build.sh`).
- **Unit Tests (`./build.sh test --offline`)**: 36/36 tests passing across 13 suites (`DictionaryAndVoiceHelperTest`, `FloatingWandRegionMathTest`, `ImageOcrRegionHelperTest`, `ImagePreprocessingTest`, `IntegrityVerifierTest`, `LanguageRegistryTest`, `LayoutAndScriptTest`, `OcrValidationAndMetricsTest`, `OfflineAndOcrBenchmarkTest`, `OfflineTranslationRepositoryTest`, `PdfTextNormalizerTest`, `ScreenTextExtractorTest`, `TextChunkerTest`).
- **Instrumentation Build (`./build.sh androidtest`)**: `assembleDebugAndroidTest` compiles `LingoWandInstrumentationTest`.
- **APKs**: Debug (`app-debug.apk`) and Release (`app-release-signed.apk`) built and verified with `apksigner` (`v1.0.0` published on GitHub Releases).
