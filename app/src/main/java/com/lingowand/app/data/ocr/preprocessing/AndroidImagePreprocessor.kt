package com.lingowand.app.data.ocr.preprocessing

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import com.lingowand.app.core.common.AppDispatchers
import com.lingowand.app.domain.models.ImageQualityMetrics
import com.lingowand.app.domain.models.OcrAccuracyPreset
import com.lingowand.app.domain.ocr.ImagePreprocessor
import com.lingowand.app.domain.ocr.PreprocessedImageBundle
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Android Bitmap preprocessing bridge executing the 14-stage OCR accuracy pipeline on a
 * background dispatcher with defensive OOM & resolution bounds for mid-range Android devices.
 */
class AndroidImagePreprocessor(
    private val dispatchers: AppDispatchers,
) : ImagePreprocessor {

    companion object {
        const val MAX_SAFE_DIMENSION = 2400
        const val MIN_UPSCALE_DIMENSION = 1100
        const val BLUR_VARIANCE_THRESHOLD = 95.0

        fun readExifRotationDegrees(inputStream: InputStream): Int =
            runCatching {
                val exif = ExifInterface(inputStream)
                when (
                    exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL,
                    )
                ) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
            }.getOrDefault(0)
    }

    override suspend fun preprocess(
        source: Bitmap,
        exifRotationDegrees: Int,
        preset: OcrAccuracyPreset,
    ): PreprocessedImageBundle = withContext(dispatchers.default) {
        val steps = mutableListOf<String>()
        val origW = source.width
        val origH = source.height

        // Step 1a: Defensive resize + EXIF orientation rotation.
        val orientedBitmap = rotateAndBoundBitmap(source, exifRotationDegrees)
        if (exifRotationDegrees != 0) {
            steps += "EXIF orientation (${exifRotationDegrees}°)"
        }

        var gray = bitmapToGray(orientedBitmap)
        if (orientedBitmap !== source) orientedBitmap.recycle()

        // Step 7: Upscaling for low-resolution / small text (bounded to MAX_SAFE_DIMENSION).
        var upscaleFactor = 1.0f
        val maxDim = max(gray.width, gray.height)
        val estimatedLineHeight = gray.estimateMedianTextLineHeight()
        if (preset == OcrAccuracyPreset.MAXIMUM_ACCURACY &&
            (maxDim < MIN_UPSCALE_DIMENSION || estimatedLineHeight < 18) &&
            maxDim < MAX_SAFE_DIMENSION
        ) {
            val targetFactor = if (estimatedLineHeight < 14) 2.0f else 1.5f
            val cappedFactor = targetFactor.coerceAtMost(MAX_SAFE_DIMENSION.toFloat() / maxDim)
            if (cappedFactor > 1.05f) {
                gray = gray.upscaleBilinear(
                    targetWidth = (gray.width * cappedFactor).roundToInt(),
                    targetHeight = (gray.height * cappedFactor).roundToInt(),
                )
                upscaleFactor = cappedFactor
                steps += "Upscaled %.2fx".format(cappedFactor)
            }
        }

        // Step 8: Blur detection on normalized spatial scale.
        val blurVariance = gray.computeLaplacianVariance()
        val isBlurry = blurVariance < BLUR_VARIANCE_THRESHOLD
        steps += "Blur check (var=%.1f)".format(blurVariance)

        // Step 2: Perspective correction (Max accuracy mode).
        var perspectiveCorrected = false
        if (preset == OcrAccuracyPreset.MAXIMUM_ACCURACY) {
            val (warped, applied) = gray.detectAndCorrectPerspective()
            gray = warped
            perspectiveCorrected = applied
            if (applied) steps += "Perspective correction"
        }

        // Step 3: Denoising.
        if (preset == OcrAccuracyPreset.MAXIMUM_ACCURACY) {
            gray = gray.denoiseEdgePreserving()
            steps += "Edge-preserving denoise"
        }

        // Step 9: Shadow & glare reduction.
        gray = gray.normalizeShadowAndGlare()
        steps += "Shadow & glare reduction"

        // Step 4: Local contrast enhancement (CLAHE).
        gray = gray.enhanceContrastClahe()
        steps += "CLAHE contrast enhancement"

        // Step 6: Sharpening (especially helpful on slightly soft/blurry captures).
        if (preset == OcrAccuracyPreset.MAXIMUM_ACCURACY || isBlurry) {
            gray = gray.sharpenUnsharpMask(if (isBlurry) 0.85f else 0.55f)
            steps += "Unsharp mask sharpening"
        }

        // Step 1b: Skew estimation & deskew rotation.
        val skewAngle = gray.estimateSkewAngleDegrees()
        if (skewAngle != 0f) {
            gray = gray.rotateBilinear(skewAngle)
            steps += "Deskew (%.1f°)".format(skewAngle)
        }

        // Step 5: Adaptive thresholding + dark-background inversion detection.
        val (binaryGray, darkInverted) = gray.adaptiveThresholdBradley()
        steps += if (darkInverted) "Adaptive threshold + dark-bg invert" else "Adaptive threshold"

        // Step 12: Multi-column gutter detection on binary image.
        val columnBounds = binaryGray.detectColumnBounds()
        if (columnBounds.size > 1) {
            steps += "Detected ${columnBounds.size} columns"
        }

        val enhancedBitmap = grayToBitmap(gray)
        val binaryBitmap = grayToBitmap(binaryGray)

        PreprocessedImageBundle(
            enhancedBitmap = enhancedBitmap,
            binaryBitmap = binaryBitmap,
            qualityMetrics = ImageQualityMetrics(
                originalWidth = origW,
                originalHeight = origH,
                processedWidth = gray.width,
                processedHeight = gray.height,
                blurLaplacianVariance = blurVariance,
                isBlurry = isBlurry,
                estimatedSkewDegrees = skewAngle,
                perspectiveCorrected = perspectiveCorrected,
                upscaleFactor = upscaleFactor,
                illuminationNormalized = true,
                darkBackgroundInverted = darkInverted,
                appliedSteps = steps,
            ),
            detectedColumnBounds = columnBounds,
        )
    }

    private fun rotateAndBoundBitmap(source: Bitmap, rotationDegrees: Int): Bitmap {
        val maxDim = max(source.width, source.height)
        val scale = if (maxDim > MAX_SAFE_DIMENSION) {
            MAX_SAFE_DIMENSION.toFloat() / maxDim
        } else {
            1f
        }
        if (rotationDegrees == 0 && scale == 1f) return source

        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotationDegrees != 0) postRotate(rotationDegrees.toFloat())
        }
        return Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
    }

    private fun bitmapToGray(bitmap: Bitmap): GrayImage {
        val w = bitmap.width
        val h = bitmap.height
        val argb = IntArray(w * h)
        bitmap.getPixels(argb, 0, w, 0, 0, w, h)
        val gray = IntArray(w * h)
        for (i in argb.indices) {
            val c = argb[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            gray[i] = (r * 77 + g * 150 + b * 29) shr 8
        }
        return GrayImage(w, h, gray)
    }

    private fun grayToBitmap(image: GrayImage): Bitmap {
        val pixels = IntArray(image.data.size) { i ->
            val v = image.data[i].coerceIn(0, 255)
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return Bitmap.createBitmap(pixels, image.width, image.height, Bitmap.Config.ARGB_8888)
    }
}
