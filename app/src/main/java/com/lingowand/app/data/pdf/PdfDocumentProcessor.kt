package com.lingowand.app.data.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.provider.OpenableColumns
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.data.ocr.HybridOcrPipeline
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.ocr.OcrPipelineOutcome
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.roundToInt

enum class PdfExtractionMethod(val label: String) {
    EMBEDDED_TEXT("Embedded PDF Text"),
    SCANNED_OCR("Scanned Page OCR"),
}

data class PdfDocumentSummary(
    val cachedFile: File,
    val displayName: String,
    val pageCount: Int,
)

sealed interface PdfPageExtractionOutcome {
    data class Success(
        val pageNumber: Int,
        val text: String,
        val method: PdfExtractionMethod,
    ) : PdfPageExtractionOutcome

    data class OcrModelRequired(
        val languageCode: String,
        val reason: String,
    ) : PdfPageExtractionOutcome

    data class Error(val message: String) : PdfPageExtractionOutcome
}

/**
 * Memory-safe PDF reader that streams pages via temp-file-backed PDFBox and falls back
 * to single-page PdfRenderer + HybridOcrPipeline for scanned PDF pages.
 */
class PdfDocumentProcessor(
    private val context: Context,
    private val ocrPipeline: HybridOcrPipeline,
    private val dispatchers: AppDispatchers,
) {
    companion object {
        private const val MAX_RENDER_DIMENSION = 1900
        private const val MIN_EMBEDDED_CHARS_THRESHOLD = 12
    }

    private val pdfBoxInitialized = AtomicBoolean(false)

    suspend fun openPdf(uri: Uri): Result<PdfDocumentSummary> = withContext(dispatchers.io) {
        runCatching {
            ensurePdfBoxInit()
            val displayName = resolveDisplayName(uri)
            val cacheDir = File(context.cacheDir, "pdfs").apply { mkdirs() }
            // Clear stale cached PDFs so storage stays clean.
            cacheDir.listFiles()?.forEach { it.delete() }
            val tempFile = File(cacheDir, "active_doc.pdf")

            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            } ?: error("Unable to open selected PDF.")

            val pageCount = PDDocument.load(tempFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                doc.numberOfPages
            }
            if (pageCount <= 0) error("PDF contains no readable pages.")

            PdfDocumentSummary(
                cachedFile = tempFile,
                displayName = displayName,
                pageCount = pageCount,
            )
        }
    }

    suspend fun extractPage(
        pdfFile: File,
        pageIndexZeroBased: Int,
        ocrLanguageHints: List<String>,
        preset: OcrAccuracyPreset,
    ): PdfPageExtractionOutcome = withContext(dispatchers.io) {
        ensurePdfBoxInit()
        val pageNumOneBased = pageIndexZeroBased + 1

        val embeddedRaw = runCatching {
            PDDocument.load(pdfFile, MemoryUsageSetting.setupTempFileOnly()).use { doc ->
                val stripper = PDFTextStripper().apply {
                    startPage = pageNumOneBased
                    endPage = pageNumOneBased
                    sortByPosition = true
                }
                stripper.getText(doc)
            }
        }.getOrDefault("")

        val normalizedEmbedded = PdfTextNormalizer.normalizeParagraphs(embeddedRaw)
        if (normalizedEmbedded.length >= MIN_EMBEDDED_CHARS_THRESHOLD) {
            return@withContext PdfPageExtractionOutcome.Success(
                pageNumber = pageNumOneBased,
                text = normalizedEmbedded,
                method = PdfExtractionMethod.EMBEDDED_TEXT,
            )
        }

        // Scanned page fallback: render ONLY this single page via PdfRenderer.
        val pfd = runCatching {
            android.os.ParcelFileDescriptor.open(
                pdfFile,
                android.os.ParcelFileDescriptor.MODE_READ_ONLY,
            )
        }.getOrElse { ex ->
            return@withContext PdfPageExtractionOutcome.Error(
                ex.localizedMessage ?: "Failed to open PDF page for OCR.",
            )
        }

        var pageBitmap: Bitmap? = null
        try {
            PdfRenderer(pfd).use { renderer ->
                if (pageIndexZeroBased !in 0 until renderer.pageCount) {
                    return@withContext PdfPageExtractionOutcome.Error("Page $pageNumOneBased out of range.")
                }
                renderer.openPage(pageIndexZeroBased).use { page ->
                    val scale = (MAX_RENDER_DIMENSION.toFloat() / max(page.width, page.height))
                        .coerceIn(1f, 2.5f)
                    val bmpW = (page.width * scale).roundToInt().coerceAtLeast(100)
                    val bmpH = (page.height * scale).roundToInt().coerceAtLeast(100)
                    val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    pageBitmap = bitmap
                }
            }

            val bmp = pageBitmap ?: return@withContext PdfPageExtractionOutcome.Error("Could not render PDF page.")
            when (val ocrOutcome = ocrPipeline.recognizeBitmap(bmp, 0, ocrLanguageHints, preset)) {
                is OcrPipelineOutcome.ModelRequired -> PdfPageExtractionOutcome.OcrModelRequired(
                    languageCode = ocrOutcome.languageCode,
                    reason = ocrOutcome.reason,
                )
                is OcrPipelineOutcome.Error -> PdfPageExtractionOutcome.Error(ocrOutcome.message)
                is OcrPipelineOutcome.Success -> PdfPageExtractionOutcome.Success(
                    pageNumber = pageNumOneBased,
                    text = ocrOutcome.result.mergedText,
                    method = PdfExtractionMethod.SCANNED_OCR,
                )
            }
        } catch (oom: OutOfMemoryError) {
            PdfPageExtractionOutcome.Error("Insufficient memory to render PDF page $pageNumOneBased.")
        } finally {
            pageBitmap?.let { if (!it.isRecycled) it.recycle() }
            runCatching { pfd.close() }
        }
    }

    private fun ensurePdfBoxInit() {
        if (pdfBoxInitialized.compareAndSet(false, true)) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    private fun resolveDisplayName(uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) return cursor.getString(idx) ?: "Document.pdf"
                }
            }
        return "Document.pdf"
    }
}
