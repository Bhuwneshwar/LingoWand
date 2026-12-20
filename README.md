# LingoWand — Privacy-Focused Offline Android Translator

LingoWand is an offline-first Android translator built with **Kotlin**, **Jetpack Compose**, **Material 3**, **Clean Architecture + MVVM**, **Room**, and **DataStore**.

## Key Features
- **Offline Text Translator**: On-device ML Kit translation + Language ID, paragraph-preserving text chunking, swap, copy, share, and Room history/favorites.
- **Hybrid Multi-Engine OCR & Image Translator**:
  - 14-stage preprocessing pipeline (EXIF orientation, deskew, perspective correction, edge-preserving denoise, shadow/glare normalization, CLAHE contrast, Bradley adaptive thresholding with dark-background inversion, unsharp mask sharpening, bounded upscaling, Laplacian blur detection, column gutter detection, and reading-order reconstruction).
  - Script-aware routing across **PaddleOCR ONNX Runtime**, **Google ML Kit Text Recognition v2**, and **Tesseract4Android** (`eng`, `hin`, `ben`, `ori`).
  - Side-by-side image & editable OCR output, interactive bounding-box region selection, and uncertain-word correction chips.
- **Floating Magic Wand (`🪄`)**: Draggable `WindowManager` overlay with region selection, on-demand **Accessibility Screen Reader** (no screen recording, skips password fields), and optional 1-tap Image OCR fallback (`MediaProjection`).
- **Live CameraX Translator**: Real-time camera preview, tap-to-focus, zoom, torch, text-region boxes, and saving annotated translated snapshots.
- **Streaming PDF Translator**: Memory-safe page-by-page embedded text extraction (`PdfBox-Android`) with single-page `PdfRenderer` OCR fallback for scanned PDFs and `.txt` export.
- **Offline Voice & Dictionary**: On-device `SpeechRecognizer` (where supported), sentence-resumable Play/Pause offline TTS, and Room-backed dictionary/phrasebook for English, Hindi, Bengali, and Odia.
- **Offline Model Manager**: Resumable downloads, pause/resume/cancel, SHA-256 integrity checks, and local storage management.

## Documentation
- [Project & App Context Summary](docs/PROJECT_CONTEXT.md)

## Build & Test (Termux + Ubuntu Proot)
```bash
./build.sh test --offline      # Run JVM unit tests (36 tests)
./build.sh --offline           # Build & verify debug APK
./build.sh release --offline   # Build, sign & verify release APK
```
