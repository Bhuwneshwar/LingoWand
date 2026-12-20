package com.lingowand.app.data.ocr

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.data.ocr.preprocessing.AndroidImagePreprocessor
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

data class DecodedImageResult(
    val bitmap: Bitmap,
    val exifRotationDegrees: Int,
)

/**
 * Memory-safe image decoder that reads EXIF rotation and subsamples oversized images
 * defensively to avoid OutOfMemoryError on mid-range Android devices.
 */
class ImageBitmapLoader(
    private val context: Context,
    private val dispatchers: AppDispatchers,
) {
    companion object {
        private const val MAX_DECODE_DIMENSION = 2400
    }

    suspend fun loadSafely(uri: Uri): DecodedImageResult? = withContext(dispatchers.io) {
        val resolver = context.contentResolver
        val exifDegrees = resolver.openInputStream(uri)?.use { stream ->
            AndroidImagePreprocessor.readExifRotationDegrees(stream)
        } ?: 0

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null

        var sampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_DECODE_DIMENSION)
        repeat(3) {
            try {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                }
                val bmp = resolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)
                }
                if (bmp != null) {
                    return@withContext DecodedImageResult(bmp, exifDegrees)
                }
            } catch (_: OutOfMemoryError) {
                sampleSize *= 2
            }
        }
        null
    }

    fun createCameraCaptureFile(): File {
        val dir = File(context.cacheDir, "captures").apply { mkdirs() }
        return File(dir, "scan_${System.currentTimeMillis()}.jpg")
    }

    private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
        var sample = 1
        val largest = max(width, height)
        while (largest / sample > maxDim * 1.5f) {
            sample *= 2
        }
        return sample
    }
}
